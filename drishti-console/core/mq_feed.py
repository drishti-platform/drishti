# Project Drishti · Any data. Any domain. One grammar.
#
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
# All rights reserved.
#
# PROPRIETARY AND CONFIDENTIAL.
#
# This file is the confidential and proprietary property of Ashutosh Sinha.
# Unauthorised copying, use, modification, distribution or disclosure of this
# file, via any medium, is strictly prohibited except with the express prior
# written permission of the copyright holder.
#
# See the LICENSE file in the root of this repository for the full terms.


"""One upstream stream of standing queries per person (docs/guides/API_REFERENCE.md, "Standing queries"; LIVE_REPORTS_AND_BOARDS.md).

A page of forty live visuals follows forty standing queries; the browser's one channel (core/channel.py) carries their ``mq:<id>`` keys, and this
feed carries them all to the server on ONE ``GET /api/v1/bi/mq/stream`` per node that holds them (normally one: every console worker prefers the
same first server). The stream opens with up to ``FIRST_IDS`` ids; the rest, and every later add or remove, go to the open stream by
``POST /api/v1/bi/mq/stream/{stream}`` without reopening it. Each event is routed by its ``subscription`` to its key. A stream that breaks is
opened again with the whole set and ``fresh=true`` (the current answers, whole), with a back-off, ``RESUME_TRIES`` times in a row; an id the
server no longer holds arrives as ``gone`` (DRS-9180) and the browser subscribes again. Nothing here holds data but the newest pending event
per key (the channel's latest-wins slots).
"""
from __future__ import annotations

import asyncio
import contextlib
import json
from urllib.parse import quote

from core.backend import BackendError

MQ = "mq:"
FIRST_IDS = 50          # the ids named in the opening request (a URL stays short); the others are added at once
ADD_BATCH = 200         # the ids one change adds at most (a larger set is added in turns)
RESUME_TRIES = 12       # a broken stream is opened again this many times in a row, then its visuals are told it is gone
RESUME_BACKOFF = 1.0    # seconds before the first try, growing by this much per try (at most 5 s)


def _body(data: str):
    try:
        return json.loads(data)
    except (TypeError, ValueError):
        return None


class MqFeed:
    """The standing queries of one channel held by one node (``node`` None: the session's server), on one upstream stream."""

    def __init__(self, session, node: str | None):
        self.session, self.node = session, node
        self.ids: set[str] = set()            # what the page follows
        self.on_server: set[str] = set()      # what the open stream carries
        self.stream: str | None = None        # the open stream's id (its first status names it)
        self.responses: list = []             # the open upstream response, closed to end or reopen it
        self.task: asyncio.Task | None = None
        self.syncer: asyncio.Task | None = None
        self.dirty = asyncio.Event()
        self.reopening = False
        self.fresh = False

    # -- what the page follows -------------------------------------------------------------------------------------
    def add(self, sid: str) -> None:
        self.ids.add(sid)
        self._kick()

    def remove(self, sid: str) -> None:
        self.ids.discard(sid)
        self._kick()

    def _kick(self) -> None:
        if self.task is None or self.task.done():
            if self.ids and self.session.live():
                self.task = self.session.detached(self._run())
        else:
            self.dirty.set()

    def reopen(self) -> None:
        """Opens the stream again as the session is now (its identity re-minted with new roles): ids the person no longer holds answer gone."""
        self.reopening = True
        self._close_responses()

    async def close(self, forget: bool = False) -> None:
        """Ends the upstream stream; with ``forget`` (sign-out) the subscriptions are ended on the server too, else they close when idle."""
        ids, self.ids = sorted(self.ids | self.on_server), set()
        self._close_responses()
        await asyncio.sleep(0.5)                                     # the reading task ends on its closed response; then it is cancelled
        for t in (self.syncer, self.task):
            if t is not None:
                t.cancel()
        if forget and ids:
            async def drop(sid):
                with contextlib.suppress(Exception):
                    await asyncio.wait_for(self.session.backend.bi("DELETE", f"/mq/subscribe/{quote(sid, safe='')}", self.session.me,
                                                                   **({"node": self.node} if self.node else {})), 3.0)
            await asyncio.gather(*(drop(s) for s in ids))

    def _close_responses(self) -> None:
        for r in list(self.responses):
            self.responses.remove(r)
            self.session.detached(_aclose(r))

    # -- the upstream ----------------------------------------------------------------------------------------------
    async def _gone_all(self, code: str, detail: str) -> None:
        for sid in sorted(self.ids):
            await self.session.offer(MQ + sid, "gone", json.dumps({"subscription": sid, "code": code, "detail": detail}))
        self.ids.clear()

    async def _run(self) -> None:
        tries = 0
        while self.ids and self.session.live():
            self.stream, self.on_server = None, set()
            first = sorted(self.ids)[:FIRST_IDS]
            path = "/bi/mq/stream?ids=" + quote(",".join(first), safe="") + ("&fresh=true" if self.fresh else "")
            kw = {"node": self.node} if self.node else {}
            try:
                async for event, data in self.session.backend.sse(path, self.session.me, opened=self.responses, **kw):
                    tries = 0
                    body = _body(data)
                    if not isinstance(body, dict):
                        continue
                    if event == "status" and "stream" in body:          # the stream's own first word: its id and what it carries
                        self.stream, self.on_server = str(body["stream"]), set(body.get("subscriptions") or [])
                        self.syncer = self.session.detached(self._sync_loop(self.stream))
                        continue
                    sid = body.get("subscription")
                    if not sid:
                        continue
                    if event == "gone":
                        self.ids.discard(sid)
                        self.on_server.discard(sid)
                    folds = event in ("answer", "status") and "diff" not in body     # a difference never folds: each one counts
                    await self.session.offer(MQ + sid, event, data, fold=folds)
            except BackendError as e:
                if e.status == 404 or e.code == "DRS-9180":                # none of them is held any more (the server restarted)
                    await self._gone_all(e.code, e.detail)
                    return
                if not self.reopening and tries >= RESUME_TRIES:
                    await self._gone_all(e.code, e.detail)
                    return
            except asyncio.CancelledError:
                raise
            except Exception as e:  # noqa: BLE001 - a broken or closed upstream: opened again below
                if not self.session.live():
                    return
                if not self.reopening and tries >= RESUME_TRIES:
                    await self._gone_all("DRS-5003", str(e) or type(e).__name__)
                    return
            finally:
                if self.syncer is not None:
                    self.syncer.cancel()
                    self.syncer = None
                self._close_responses()
            if not self.session.live() or not self.ids:
                return
            self.fresh = True                                           # opened again: the current answers, whole
            if self.reopening:
                self.reopening = False
                tries = 0
                continue
            tries += 1
            await asyncio.sleep(min(RESUME_BACKOFF * tries, 5.0))

    async def _sync_loop(self, stream: str) -> None:
        """Brings the open stream to what the page follows, one change at a time, whenever that moves."""
        while self.stream == stream and self.session.live():
            self.dirty.clear()
            add = sorted(self.ids - self.on_server)[:ADD_BATCH]
            remove = sorted(self.on_server - self.ids)
            if add or remove:
                try:
                    got = await self.session.backend.bi("POST", f"/mq/stream/{quote(stream, safe='')}", self.session.me, {"add": add, "remove": remove},
                                                        **({"node": self.node} if self.node else {}))
                except BackendError as e:
                    if e.status == 404:                                  # the stream ended, or this node does not hold it: open it again
                        self.reopen()
                        return
                    await asyncio.sleep(1.0)
                    self.dirty.set()
                    continue
                self.on_server = set((got or {}).get("subscriptions") or [])
                for g in (got or {}).get("gone") or []:
                    sid = str(g.get("subscription", ""))
                    self.ids.discard(sid)
                    await self.session.offer(MQ + sid, "gone", json.dumps(g))
                if self.ids - self.on_server - {str(g.get("subscription", "")) for g in (got or {}).get("gone") or []}:
                    continue                                             # more to add than one change carries
            await self.dirty.wait()


async def _aclose(r) -> None:
    with contextlib.suppress(Exception):
        await r.aclose()
