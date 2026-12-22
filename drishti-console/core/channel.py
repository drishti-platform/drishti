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

"""One live channel: everything live one caller needs on ONE connection (docs/guides/INTEGRATION_GUIDE.md, build step 4).

Extracted from the console's ``/api/channel`` so the embed stream (``/embed/v2/channel``) runs the very same logic. The class
knows no cookies, requests or session: the identity it runs as, the callable that turns an upstream event into what the
browser wants, the subscription limit and the ``who`` fingerprint are all passed in; the owner of a channel is the user plus
the host application (empty for the console), so one caller can never add to another's channel.
"""
from __future__ import annotations

import asyncio
import contextlib
import json
import re
import secrets
import time
from typing import AsyncIterator, Awaitable, Callable
from urllib.parse import quote

from core import controls, live_rate, request_context, servers
from core.backend import BackendError
from core.mq_feed import MQ, MqFeed

Render = Callable[[str, str], str]      # (event, data) -> data as the caller wants it (panel patches as HTML)
RESUME_TRIES = 12                       # with several servers: how many times in a row a broken upstream is opened again
RESUME_BACKOFF = 1.0                    # seconds before the first try, growing by this much per try (at most 5 s)
MQ_LIMIT = 500                          # standing queries one channel carries at most (the server's own caps: 100 a person, 500 a server)
_LATEST = object()                      # a queued event whose data is the newest in its slot (latest wins)


_HOLDER = re.compile(r"sq-([A-Za-z0-9._-]+)-[0-9a-f]{16}")


def raw_view(event: str, data: str) -> str:
    """A ``vm:`` subscription's event (a page the client-side renderer draws): frames as the server sent them, every panel patch a panel (JSON),
    no HTML; the opening ``view`` reduced to its generation, as the console's own view: subscriptions get it."""
    if event == "view":
        try:
            return json.dumps({"generation": (json.loads(data).get("provenance") or {}).get("generation")})
        except (ValueError, AttributeError):
            return data
    return data


async def _renamed(stream, names: dict[str, str]):
    """An upstream stream with some of its event names changed."""
    async for event, data in stream:
        yield names.get(event, event), data


def holder(ids: str) -> str | None:
    """The cluster node that holds a standing query, from its id (``sq-<node>-<16 hex>``, as a BI run's ``r-<node>-...``); None for an id
    that names none (one server, or a server older than 2.6.7)."""
    m = _HOLDER.fullmatch((ids or "").split(",")[0].strip())
    return m.group(1) if m else None


class ChannelSession:
    """The subscriptions of one open channel and the SSE text they produce, built for ``identity``."""

    def __init__(self, backend, identity, render: Render, *, limit: int, who: str = "", app: str = "",
                 registry: dict | None = None, queue_size: int = 2000, watchdog_seconds: float = 5.0, cid_suffix: str = "",
                 every_ms: int = live_rate.DEFAULT):
        self.scope = request_context.snapshot()                    # the opening request's server, pin, lens, share, date: every task runs in it
        self.server = self.scope[servers.CURRENT]
        if isinstance(backend, servers.Switch):
            backend = backend._target()                            # this server's client, whatever context later calls run in
        self.backend, self.me, self.render = backend, identity, render
        self.limit, self.who, self.app = limit, who, app
        self.every_ms = live_rate.bounded(every_ms)                 # a live table is pushed conflated: the newest row per key each interval (the redraw rule's one value)
        self.registry = registry if registry is not None else {}
        self.cid = secrets.token_urlsafe(12) + cid_suffix          # names the worker that holds it (core/channel_relay.suffix)
        self.user = identity.user if identity is not None else ""
        self.queue: asyncio.Queue = asyncio.Queue(maxsize=queue_size)
        self.tasks: dict[str, asyncio.Task] = {}
        self.opened: dict[str, list] = {}          # subscription -> its upstream HTTP responses, closed to end it
        self.feeds: dict[str | None, MqFeed] = {}  # the standing queries (mq:<id>), one upstream stream per node that holds them
        self.latest: dict[tuple[str, str], str] = {}  # (subscription, event) -> its newest data not yet sent: a slow browser gets the newest
        self.forget = False                        # at sign-out the standing queries are ended on the server too
        self.stopping = asyncio.Event()
        self.ended = False
        self.last_pull = time.monotonic()
        self.watchdog_seconds = watchdog_seconds

    # -- who may change it ------------------------------------------------------------------------------------------
    def owned_by(self, user: str, app: str = "", server: str | None = None) -> bool:
        """The caller's user and host application, on the caller's server (the current request's when not named)."""
        return self.user == user and self.app == app and self.server == (servers.current() if server is None else server)

    def change(self, add=(), remove=()) -> None:
        """Adds and removes subscriptions ({"add": [...], "remove": [...]} of a POST), within the limit."""
        for sub in list(remove or [])[:self.limit]:
            self.remove(str(sub))
        for sub in list(add or [])[:self.limit * 2]:
            self.add(str(sub))

    # -- subscriptions ----------------------------------------------------------------------------------------------
    def add(self, sub: str) -> None:
        if not sub or sub in self.tasks or self.ended:
            return
        if sub.startswith(MQ) and len(sub) > len(MQ):     # a standing query: on the person's one stream of them, outside live.max_subscriptions
            self._add_mq(sub[len(MQ):])
            return
        if len(self.tasks) >= self.limit:             # say so: a view that silently never ticks looks broken
            with contextlib.suppress(asyncio.QueueFull):
                self.queue.put_nowait((sub, "gone", json.dumps({"code": "DRS-5003", "detail": f"this browser already follows {self.limit} "
                                                                "live subscriptions (live.max_subscriptions): close some tabs or panes"})))
            return
        self.tasks[sub] = self._detached(self._pump(sub))

    def _add_mq(self, sid: str) -> None:
        if sum(len(f.ids) for f in self.feeds.values()) >= MQ_LIMIT:
            with contextlib.suppress(asyncio.QueueFull):
                self.queue.put_nowait((MQ + sid, "gone", json.dumps({"subscription": sid, "code": "DRS-5003", "detail": f"this browser already follows "
                                                                     f"{MQ_LIMIT} live queries: close some tabs or pages"})))
            return
        node = holder(sid)
        feed = self.feeds.get(node)
        if feed is None:
            feed = self.feeds[node] = MqFeed(self, node)
        feed.add(sid)

    def rights_changed(self) -> None:
        """The person's roles changed (the session re-check re-minted the identity): the standing queries' streams are opened again with them."""
        for f in self.feeds.values():
            f.reopen()

    def live(self) -> bool:
        return not self.stopping.is_set() and not self.ended

    def detached(self, coro):
        return self._detached(coro)

    async def offer(self, key: str, event: str, data: str, fold: bool = False) -> None:
        """Queues one event for the browser. ``fold``: only the newest of its kind for that key waits (a slow browser is sent the newest
        answer, never a backlog); memory is one slot per key and event."""
        if self.ended:
            return
        if fold:
            slot = (key, event)
            waiting = slot in self.latest
            self.latest[slot] = data
            if waiting:
                return
            data = _LATEST
        await self.queue.put((key, event, data))

    def remove(self, sub: str) -> None:
        if sub.startswith(MQ) and len(sub) > len(MQ):
            feed = self.feeds.get(holder(sub[len(MQ):]))
            if feed is not None:
                feed.remove(sub[len(MQ):])
            return
        task = self.tasks.pop(sub, None)
        if task is not None:
            self._detached(self._close_sub(sub, task))

    def end(self, forget: bool = False) -> None:
        """Ends the channel; ``forget`` (sign-out): its standing queries are ended on the server too, not left to close when idle."""
        self.forget = self.forget or forget
        if not self.ended:
            self.ended = True
            self._detached(self._stop())

    def _open(self, sub: str, responses: list):
        """The upstream stream of one subscription and whether it is a view (its events are rendered); ``(None, False)`` for an unknown one."""
        if sub.startswith(("view:", "vm:")) and "/" in sub:
            # view:kind/id?ctl.leg=L2: the stream is built with the reader's controls. vm: is the same stream for a page the client-side
            # renderer draws (INTEGRATION_GUIDE.md 16): its panel patches stay panels (JSON), with no HTML; view: gets the console's HTML
            base, ctl = controls.split_subscription(sub)
            kind, _, id_ = base.partition(":")[2].partition("/")
            more = {"controls": ctl} if ctl else {}
            return self.backend.stream(kind, id_, self.me, opened=responses, **more), ("vm" if sub.startswith("vm:") else True)
        if sub == "alerts":
            return self.backend.sse("/alerts/stream", self.me, opened=responses), False
        if sub.startswith("bilive:"):                        # Rupaka phase 5: a report's live tables changed (tick), how they are doing (status); no data
            return self.backend.sse(f"/bi/reports/{quote(sub[7:], safe='')}/live", self.me, opened=responses), False
        if sub == "biruns":                                   # BI runs (ARCHITECTURE.md §28 3.5): the person's runs as they change (hello, run, status); no data
            return self.backend.sse("/bi/runs/events", self.me, opened=responses), False
        if sub.startswith("monitor:"):
            return self.backend.sse(f"/me/monitors/{quote(sub[8:])}/stream", self.me, opened=responses), False
        if sub.startswith("pivotlive:") and len(sub) > 10:     # a live pivot (rupaka/PIVOT.md 25): answer, patch, reshape, status, ended, on
            lid, _, node = sub[10:].partition("@")              # the node that holds it (pivotlive:<id>@<node>)
            stream = self.backend.sse(f"/pivot/live/{quote(lid, safe='')}/events", self.me, opened=responses, **({"node": node} if node else {}))
            return _renamed(stream, {"error": "failed"}), False       # an EventSource's own "error" is its connection's: the stream's is "failed"
        if sub.startswith("live:") and len(sub) > 5:            # a live table's changes (the Data Protocol's minimal SSE form: msg, gap), live:<table>[~<filter>]
            table, _, filt = sub[5:].partition("~")             # a FORM's result follows its filter: the filter tree, base64url JSON
            if filt:
                import base64
                try:
                    tree = json.loads(base64.urlsafe_b64decode(filt + "=" * (-len(filt) % 4)).decode("utf-8"))
                except ValueError:
                    return None, False
                return self.backend.sse_post("/rdp/changes", self.me, {"table": table, "filter": tree, "conflate": {"everyMs": self.every_ms}}, opened=responses), False
            return self.backend.sse(f"/rdp/changes?table={quote(table, safe='')}&everyMs={self.every_ms}", self.me, opened=responses), False
        if sub.startswith("compute:") and len(sub) > 8:        # a computed panel's request (DATA_ARCHITECTURE.md): progress, state, done,
            return self.backend.sse(f"/compute/requests/{quote(sub[8:], safe='')}/stream", self.me, opened=responses), False   # failed, updated
        return None, False

    def _pool(self):
        """The console's server pool when it has several servers (``backend.urls``), else None."""
        pool = getattr(self.backend, "_servers", None)
        return pool if pool is not None and getattr(pool, "enabled", False) else None

    def _live(self, sub: str) -> bool:
        return not self.stopping.is_set() and not self.ended and sub in self.tasks

    async def _server_gone(self, responses: list) -> bool:
        """True when the server the last upstream response came from no longer answers its health check (it was stopped)."""
        pool = self._pool()
        if pool is None or not responses:
            return False
        try:
            u = responses[-1].request.url
            await pool.probe(f"{u.scheme}://{u.netloc.decode()}")
            return False
        except Exception:  # noqa: BLE001 - any failure: the server is gone
            return True

    async def _pump(self, sub: str) -> None:
        """Pumps one subscription. With several servers (CLUSTER_GUIDE.md 11.1) an upstream that breaks or ends because its server stopped is
        opened again on the next server (the pool has set the stopped one aside by then), up to RESUME_TRIES times in a row, so an open page
        keeps ticking through a failover; without a pool, or after that, the browser is told the stream is gone."""
        responses = self.opened.setdefault(sub, [])
        tries = 0
        while True:
            upstream, is_view = self._open(sub, responses)
            if upstream is None:
                return
            try:
                async for event, data in upstream:
                    tries = 0
                    await self.queue.put((sub, event, raw_view(event, data) if is_view == "vm" else self.render(event, data) if is_view else data))
                if not (self._live(sub) and tries < RESUME_TRIES and await self._server_gone(responses)):
                    return                                         # ended by the server (nothing more to stream) or by us
            except BackendError as e:
                if not (self._pool() is not None and e.status in (502, 503) and self._live(sub) and tries < RESUME_TRIES):
                    await self.queue.put((sub, "gone", json.dumps({"code": e.code, "detail": e.detail})))
                    return
            except Exception as e:  # noqa: BLE001 - one broken subscription must not end the others (nor a closed channel)
                if not self.stopping.is_set() and sub in self.tasks:
                    await self.queue.put((sub, "gone", json.dumps({"code": "DRS-5003", "detail": str(e)})))
                return
            tries += 1
            await asyncio.sleep(min(RESUME_BACKOFF * tries, 5.0))   # the pool's health check sets the stopped server aside meanwhile
            if not self._live(sub):
                return

    async def _close_sub(self, sub: str, task) -> None:
        for r in list(self.opened.pop(sub, [])):
            try:
                await r.aclose()                        # the pump's pending read fails and it returns
            except Exception:  # noqa: BLE001 - already closed
                pass
        await asyncio.sleep(0.5)
        if task is not None:
            task.cancel()                               # still opening its request

    async def _stop(self) -> None:
        """Ends every upstream stream by closing its response (never by cancelling a reading task: see _detached)."""
        self.stopping.set()
        self.registry.pop(self.cid, None)
        await asyncio.gather(*(self._close_sub(s, t) for s, t in list(self.tasks.items())),
                             *(f.close(forget=self.forget) for f in list(self.feeds.values())), return_exceptions=True)

    def _detached(self, coro):
        # Upstream work runs in tasks with a fresh context holding the opening request's scope (core/request_context.py) and
        # nothing else. Anything started from the request's own context inherits Starlette's (anyio's) cancel scope, which,
        # once the request has ended, cancels every await in it for good: the streams' clean-up never completed and their
        # connections to the server stayed open (the console ran out of connections, and the UI froze). Ending a channel
        # therefore closes the responses from a detached task too.
        return request_context.run_in(self.scope, coro)

    async def _watchdog(self) -> None:
        # Starlette may stop reading this stream when the browser goes away without closing it. A live channel is read
        # at least every two seconds; one nobody has read for five has lost its reader.
        while not self.ended:
            await asyncio.sleep(1.0)
            if time.monotonic() - self.last_pull > self.watchdog_seconds:
                self.end()

    # -- the stream -------------------------------------------------------------------------------------------------
    async def events(self, asked: list[str], is_disconnected: Callable[[], Awaitable[bool]]) -> AsyncIterator[str]:
        """The SSE text of the channel: a ``channel`` event first, then every subscription's events, a comment every ~15 s."""
        for x in asked:
            self.add(x)
        self.registry[self.cid] = {"server": self.server, "user": self.user, "app": self.app, "add": self.add, "remove": self.remove, "session": self}
        self._detached(self._watchdog())
        try:
            yield f"event: channel\ndata: {json.dumps({'ch': '', 'd': {'id': self.cid, 'subs': asked, 'who': self.who}})}\n\n"
            idle = 0
            checked = time.monotonic()
            while True:
                self.last_pull = time.monotonic()
                if time.monotonic() - checked > 1.0:                # busy or quiet: notice a closed tab within a second
                    checked = time.monotonic()
                    if await is_disconnected():
                        break
                current = list(self.tasks.values()) + [f.task for f in self.feeds.values() if f.task is not None]
                if self.ended and self.queue.empty():
                    yield "event: end\ndata: {}\n\n"                # ended from outside (an embed token that ran out)
                    break
                if current and self.queue.empty() and all(t.done() for t in current):
                    yield "event: end\ndata: {}\n\n"                # every subscription has ended: say so, and close
                    break
                try:
                    sub, event, data = await asyncio.wait_for(self.queue.get(), timeout=2.0)
                    idle = 0
                except asyncio.TimeoutError:
                    if await is_disconnected():
                        break
                    idle += 1
                    if idle % 7 == 0:                               # a comment every ~15 s keeps proxies from closing it
                        yield ": hb\n\n"
                    continue
                if data is _LATEST:
                    data = self.latest.pop((sub, event), None)
                    if data is None:
                        continue
                try:
                    body = json.loads(data)
                except (TypeError, ValueError):
                    body = data
                yield f"event: {event}\ndata: {json.dumps({'ch': sub, 'd': body}, ensure_ascii=False)}\n\n"
        finally:
            self.end()
