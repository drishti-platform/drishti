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
"""Look up live in the console (routes/lookup_routes.py) over a stand-in server: the LOOKUP word, the offer on a not-held page with the
notice acknowledged before the first lookup, the server's words when a lookup is not offered or fails, and the page opened when it is held."""
from conftest import CONSOLE, FakeBackend
from fastapi.testclient import TestClient

from core.app import create_app
from core.backend import BackendError
from core.config import load_settings

NOTICE = "Looking QUOTE-TSLA up sends TSLA to query1.finance.yahoo.com (Yahoo Finance)."


class LookupBackend(FakeBackend):
    def __init__(self, offered=True, why="", answer=None, no_lookup=False):
        super().__init__()
        self.offered, self.why, self.answer, self.no_lookup = offered, why, answer or {"status": "ok", "fetched": True}, no_lookup
        self.posted = []

    async def _send(self, method, path, ident=None, **kw):
        bare = path.partition("?")[0]
        if method == "GET" and bare == "/lookup/offer":
            p = kw.get("params") or {}
            if self.no_lookup:
                return {"lookup": False, "why": "live lookup is off on this site"}
            return {"lookup": True, "offered": self.offered, "kind": p.get("kind") or "quote", "id": p.get("id"), "why": self.why, "notice": NOTICE}
        if method == "POST" and bare.startswith("/lookup/"):
            self.posted.append(bare)
            if isinstance(self.answer, BackendError):
                raise self.answer
            return self.answer
        return await super()._send(method, path, ident, **kw)

    async def view(self, kind, id_, ident=None, **kw):
        raise BackendError(404, "DRS-1001", f"no {kind} {id_} is held. Live lookup: not asked yet.")


def _client(be):
    app = create_app(load_settings(CONSOLE / "config"))
    app.state.backend = be
    return TestClient(app)


def test_the_lookup_word_opens_the_offer_with_the_notice_and_the_acknowledgement():
    c = _client(LookupBackend())
    r = c.get("/go", params={"q": "LOOKUP QUOTE-TSLA <GO>"}, follow_redirects=False)
    assert r.status_code == 303 and r.headers["location"] == "/lookup?id=QUOTE-TSLA"
    html = c.get("/lookup?id=QUOTE-TSLA").text
    assert "Your typed name leaves the site." in html and NOTICE in html
    assert "data-lookup-ack" in html and "Look up live" in html
    assert 'action="/lookup/quote/QUOTE-TSLA"' in html


def test_a_not_held_page_offers_the_lookup_and_a_kind_without_one_offers_nothing():
    html = _client(LookupBackend()).get("/v/quote/QUOTE-TSLA").text
    assert "data-lookup-offer" in html and NOTICE in html
    c = _client(LookupBackend(no_lookup=True))
    html = c.get("/v/quote/QUOTE-TSLA").text
    assert "data-lookup-offer" not in html and "data-lookup-why" not in html
    assert "live lookup is off on this site" in c.get("/lookup?id=QUOTE-TSLA").text      # the word says why, in the server's words


def test_not_offered_is_said_in_the_servers_words_and_nothing_is_posted():
    be = LookupBackend(offered=False, why="Live lookup needs the permission data:lookup.")
    c = _client(be)
    html = c.get("/lookup?id=QUOTE-TSLA").text
    assert "Live lookup needs the permission data:lookup." in html and "data-lookup-go" not in html
    html = c.post("/lookup/quote/QUOTE-TSLA", content="ack=1", headers={"content-type": "application/x-www-form-urlencoded"}).text
    assert "Live lookup needs the permission data:lookup." in html and be.posted == []
    html = _client(LookupBackend(offered=False, why="This site runs offline (DRISHTI_OFFLINE): nothing is fetched.")).get("/v/quote/QUOTE-X").text
    assert "data-lookup-why" in html and "runs offline" in html


def test_the_first_lookup_needs_the_box_ticked_then_opens_the_page():
    be = LookupBackend()
    c = _client(be)
    html = c.post("/lookup/quote/QUOTE-TSLA", content="", headers={"content-type": "application/x-www-form-urlencoded"}).text
    assert "Tick the box" in html and be.posted == []
    r = c.post("/lookup/quote/QUOTE-TSLA", content="ack=1", headers={"content-type": "application/x-www-form-urlencoded"}, follow_redirects=False)
    assert r.status_code == 303 and r.headers["location"] == "/v/quote/QUOTE-TSLA"
    assert be.posted == ["/lookup/quote/QUOTE-TSLA"]


def test_a_failed_or_refused_lookup_is_shown_in_the_servers_words():
    c = _client(LookupBackend(answer={"status": "failed", "why": "HTTP 503 from query1.finance.yahoo.com"}))
    html = c.post("/lookup/quote/QUOTE-BUSY", content="ack=1", headers={"content-type": "application/x-www-form-urlencoded"}).text
    assert "HTTP 503 from query1.finance.yahoo.com" in html
    c = _client(LookupBackend(answer=BackendError(403, "DRS-4003", "at most 10 lookups a minute for one person")))
    r = c.post("/lookup/quote/QUOTE-TSLA", content="ack=1", headers={"content-type": "application/x-www-form-urlencoded"})
    assert r.status_code == 403 and "at most 10 lookups a minute" in r.text


def test_an_id_that_is_not_one_is_refused_before_the_server_is_asked():
    be = LookupBackend()
    r = _client(be).post("/lookup/quote/%3Cscript%3E", content="ack=1", headers={"content-type": "application/x-www-form-urlencoded"})
    assert r.status_code == 400 and be.posted == []


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
