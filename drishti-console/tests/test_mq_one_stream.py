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


"""One live stream of standing queries per person (docs/guides/API_REFERENCE.md, "Standing queries"): a page's forty live visuals ride ONE
upstream stream, changed while it stays open; two people never share one; a subscription refused mid-stream reaches its visual as ``gone``;
a slow browser is sent the newest answer, never a backlog; a broken stream is opened again with the whole set and ``fresh=true``; at sign-out
the person's subscriptions are ended on the server."""
from __future__ import annotations

import asyncio
import json
from types import SimpleNamespace

import httpx

from core import mq_feed
from core.channel import ChannelSession


class Server:
    """A server's standing-query streams: one GET per open stream, POST changes it, DELETE ends a subscription; ``push`` sends an event."""

    def __init__(self, refuse=()):
        self.opens, self.posts, self.deletes = [], [], []
        self.refuse = set(refuse)
        self.streams: dict[str, dict] = {}

    async def sse(self, path, ident=None, opened=None, node=None):
        ids = [x for x in path.split("ids=")[1].split("&")[0].replace("%2C", ",").split(",") if x]
        sid = f"st_{len(self.opens) + 1}"
        q: asyncio.Queue = asyncio.Queue()
        self.opens.append({"path": path, "who": getattr(ident, "user", None), "roles": tuple(getattr(ident, "roles", ())), "stream": sid})
        held = [i for i in ids if i not in self.refuse]
        self.streams[sid] = {"ids": set(held), "q": q}
        if opened is not None:                            # closing the response breaks the read, as an HTTP stream's does
            opened.append(SimpleNamespace(aclose=lambda: _put(q, "break")))
        yield "status", json.dumps({"subscriptions": held, "stream": sid})
        for i in ids:
            if i in self.refuse:
                yield "gone", json.dumps({"subscription": i, "code": "DRS-9180", "detail": "you hold no standing query"})
        while True:
            item = await q.get()
            if item == "break":
                raise httpx.ReadError("the node went away")
            if item == "end":
                return
            yield item

    async def bi(self, method, path, ident, body=None, wait=None, node=None, **params):
        if method == "DELETE":
            self.deletes.append(path.rsplit("/", 1)[1])
            return None
        sid = path.rsplit("/", 1)[1]
        self.posts.append(body)
        s = self.streams[sid]
        gone = [{"subscription": i, "code": "DRS-9180", "detail": "not yours"} for i in body["add"] if i in self.refuse]
        s["ids"] |= {i for i in body["add"] if i not in self.refuse}
        s["ids"] -= set(body["remove"])
        return {"stream": sid, "subscriptions": sorted(s["ids"]), "gone": gone}

    def push(self, stream, event, body):
        self.streams[stream]["q"].put_nowait((event, json.dumps(body)))


async def _put(q, item):
    q.put_nowait(item)


def person(user="rita", roles=("risk",)):
    return SimpleNamespace(user=user, roles=roles)


async def settle(n=20):
    for _ in range(n):
        await asyncio.sleep(0.01)


async def read(session, count, timeout=3.0):
    """``count`` browser events (after the channel's own first one) as (key, event, data)."""
    out = []
    agen = _AGENS.get(id(session))
    if agen is None:                                  # one browser stream per channel, read in turns
        agen = _AGENS[id(session)] = session.events([], _never)
        await agen.__anext__()                        # the channel's own first event

    async def go():
        while True:
            chunk = await agen.__anext__()
            if chunk.startswith(":"):
                continue
            head, data = chunk.split("\n")[0], json.loads(chunk.split("\n")[1][6:])
            out.append((data["ch"], head[7:], data["d"]))
            if len(out) >= count:
                return
    try:
        await asyncio.wait_for(go(), timeout)
    except asyncio.TimeoutError:
        pass
    return out


_AGENS: dict = {}


async def _never():
    return False


def test_forty_live_visuals_ride_one_upstream_stream_changed_while_it_stays_open():
    async def go():
        server = Server()
        s = ChannelSession(server, person(), lambda e, d: d, limit=4)
        for i in range(40):
            s.add(f"mq:sq_{i:02d}")
        await settle()
        assert len(server.opens) == 1 and server.posts == [], "one GET carries the forty"
        for i in range(40, 60):
            s.add(f"mq:sq_{i}")
        s.remove("mq:sq_00")
        await settle()
        assert len(server.opens) == 1, "added and removed while it stays open"
        assert server.streams["st_1"]["ids"] == {f"sq_{i:02d}" for i in range(1, 60)}
        for i in range(1, 60):
            server.push("st_1", "answer", {"subscription": f"sq_{i:02d}", "rows": [[i]]})
        got = await read(s, 59)
        s.end()
        await settle()
        return got
    got = asyncio.run(go())
    assert sorted(k for k, _, _ in got) == sorted(f"mq:sq_{i:02d}" for i in range(1, 60)), "every visual updated, each on its own key"
    assert all(e == "answer" for _, e, _ in got)


def test_two_people_never_share_a_stream_and_nobody_changes_anothers_channel():
    async def go():
        server = Server()
        a = ChannelSession(server, person("rita", ("risk",)), lambda e, d: d, limit=4)
        b = ChannelSession(server, person("hana", ("desk-head",)), lambda e, d: d, limit=4)
        a.add("mq:sq_r")
        b.add("mq:sq_h")
        await settle()
        a.end()
        b.end()
        await settle()
        return server, a, b
    server, a, b = asyncio.run(go())
    assert [(o["who"], o["roles"]) for o in server.opens] == [("rita", ("risk",)), ("hana", ("desk-head",))]
    assert a.owned_by("rita", "", a.server) and not a.owned_by("hana", "", a.server)


def test_a_subscription_refused_mid_stream_and_a_role_change_reach_the_visual_as_gone_and_reopen_as_the_person_is_now():
    async def go():
        server = Server()
        s = ChannelSession(server, person(), lambda e, d: d, limit=4)
        s.add("mq:sq_a")
        s.add("mq:sq_b")
        await settle()
        server.push("st_1", "gone", {"subscription": "sq_b", "code": "DRS-9151", "detail": "you may no longer read the model"})
        got = await read(s, 1)
        s.me = person(roles=("limited",))
        server.refuse.add("sq_a")                    # asked under the old roles
        s.rights_changed()
        got += await read(s, 1)
        s.end()
        await settle()
        return server, got
    server, got = asyncio.run(go())
    assert got[0] == ("mq:sq_b", "gone", {"subscription": "sq_b", "code": "DRS-9151", "detail": "you may no longer read the model"})
    assert len(server.opens) == 2 and server.opens[1]["roles"] == ("limited",) and "fresh=true" in server.opens[1]["path"]
    assert got[1][0] == "mq:sq_a" and got[1][1] == "gone" and got[1][2]["code"] == "DRS-9180"


def test_a_slow_browser_is_sent_the_newest_answer_never_a_backlog_and_a_difference_is_never_folded():
    async def go():
        server = Server()
        s = ChannelSession(server, person(), lambda e, d: d, limit=4)
        s.add("mq:sq_a")
        s.add("mq:sq_d")
        await settle()
        for i in range(500):
            server.push("st_1", "answer", {"subscription": "sq_a", "rows": [[i]]})
        for i in range(3):
            server.push("st_1", "answer", {"subscription": "sq_d", "diff": {"upsert": [[i]], "delete": []}})
        await settle(40)
        pending = (s.queue.qsize(), len(s.latest))
        got = await read(s, 4)
        s.end()
        await settle()
        return pending, got
    pending, got = asyncio.run(go())
    assert pending == (4, 1), "one slot for the 500 answers of one visual, every difference kept"
    assert [d.get("rows") for k, _, d in got if k == "mq:sq_a"] == [[[499]]]
    assert [d["diff"]["upsert"] for k, _, d in got if k == "mq:sq_d"] == [[[0]], [[1]], [[2]]]


def test_a_broken_stream_is_opened_again_with_the_whole_set_and_fresh_answers_and_sign_out_ends_the_subscriptions(monkeypatch):
    monkeypatch.setattr(mq_feed, "RESUME_BACKOFF", 0.01)

    async def go():
        server = Server()
        s = ChannelSession(server, person(), lambda e, d: d, limit=4)
        for i in range(60):
            s.add(f"mq:sq_{i:02d}")
        await settle()
        server.streams["st_1"]["q"].put_nowait("break")
        await settle(40)
        s.end(forget=True)
        await settle(80)
        return server
    server = asyncio.run(go())
    assert len(server.opens) == 2 and "fresh=true" in server.opens[1]["path"] and "fresh" not in server.opens[0]["path"]
    assert server.streams["st_2"]["ids"] == {f"sq_{i:02d}" for i in range(60)}, "the whole set: 50 opened, the rest added"
    assert sorted(server.deletes) == sorted(f"sq_{i:02d}" for i in range(60))


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
