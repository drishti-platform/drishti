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

"""Did you know: Home's fact of the day (core/fact_view.py, routes/home_routes.py). The server works the facts out (its home_fact table, tested in
FactServiceTest and HomeFactTableTest); the console dresses the rows, links them and draws the tile, and hides it when no fact holds or the
server cannot be reached. The console computes no figure and parses no expression."""
from pathlib import Path

import pytest

from core import fact_view

ROW = {"ID": "book-over-limit-desk-within", "PACK": "market-risk", "DOMAIN": "Market risk",
       "TEXT": "BOOK-COMM-1 is at **259%** of its VaR limit, while its desk, Commodities, is within its own.",
       "WHY": "The book's VaR is 6.5m against a limit of 2.5m.", "CAPTION": "Share of the VaR limit used, 2026-09-30", "PICTURE_KIND": "bars",
       "PICTURE": [{"LABEL": "BOOK-COMM-1", "VALUE": 2.586, "DISPLAY": "259%", "TONE": "alert", "WIDTH": 100.0},
                   {"LABEL": "Commodities", "VALUE": 0.76, "DISPLAY": "76%", "TONE": "base", "WIDTH": 29.4}],
       "OPEN": "VAR NODE MGMT~BOOK-COMM-1", "WHAT": "VaR limit", "KNOWLEDGE": "risk.md#market-risk-a-worked-example-on-the-demo-data"}


def test_a_home_fact_row_is_dressed_for_the_tile_and_linked():
    class Lib:
        by_file = {Path("/docs/knowledge/risk.md"): "knowledge-risk"}
    out = fact_view.present({"date": "2026-09-30", "facts": [ROW]}, None, Lib())
    f = out["facts"][0]
    assert out["date"] == "2026-09-30" and f["id"] == "book-over-limit-desk-within" and f["text"].startswith("BOOK-COMM-1 is at **259%**")
    assert [b["display"] for b in f["picture"]["bars"]] == ["259%", "76%"] and f["picture"]["bars"][0]["width"] == 100.0
    assert f["picture"]["caption"].endswith("2026-09-30")
    assert f["href"].startswith("/go?q=VAR%20NODE%20MGMT~BOOK-COMM-1") and f["whatHref"] == "/what?q=VaR%20limit"
    assert f["knowledgeHref"] == "/help/knowledge-risk#market-risk-a-worked-example-on-the-demo-data"


def test_share_and_line_pictures_and_a_row_without_one():
    share = fact_view.picture({"PICTURE_KIND": "share", "CAPTION": "c", "PICTURE": [{"LABEL": "of X", "RATIO": 0.2345, "DISPLAY": "23.45%"}]})
    assert share == {"type": "share", "ratio": 0.2345, "display": "23.45%", "label": "of X", "caption": "c"}
    line = fact_view.picture({"PICTURE_KIND": "line", "PICTURE": [{"VALUES": [1, 2], "LABELS": ["a", "b"], "MARK": 1}]})
    assert line["values"] == [1, 2] and line["mark"] == 1
    assert fact_view.picture({"PICTURE": []}) is None


def test_rotation_links_and_the_fallback_to_the_glossary():
    class Glossary:
        def find(self, term):
            return type("E", (), {"page": "x.md", "anchor": "4-y"})() if term == "NAV" else None

    class Lib:
        by_file = {Path("/docs/knowledge/x.md"): "knowledge-x"}
    f = fact_view.links({"id": "a", "command": "EXP NS-X", "what": "NAV", "knowledge": ""}, Glossary(), Lib())
    assert f["href"] == "/go?q=EXP%20NS-X%20%3CGO%3E" and f["knowledgeHref"] == "/help/knowledge-x#4-y"
    assert "knowledgeHref" not in fact_view.links({"id": "a", "command": "X", "what": "", "knowledge": ""}, None, Lib())


def test_home_draws_the_skeleton_tile(client, with_packs):
    with_packs("market-risk", "funds")
    html = client.get("/?home=none").text
    assert "data-dyk" in html and "lp-home has-dyk" in html and "/static/js/drishti_dyk.js" in html


def test_the_route_gives_the_servers_facts_with_links(client, backend, monkeypatch):
    async def send(method, path, ident=None, **kw):
        assert (method, path) == ("GET", "/homes/facts")
        assert kw["params"] == {"asOf": "2026-09-30"}                  # the person's selected business date, as before
        return {"date": "2026-09-30", "facts": [ROW]}
    monkeypatch.setattr(backend, "_send", send)
    d = client.get("/api/home/fact").json()
    assert d["date"] == "2026-09-30" and [f["id"] for f in d["facts"]] == ["book-over-limit-desk-within"]
    assert d["facts"][0]["href"].startswith("/go?q=VAR%20NODE") and client.get("/api/home/fact").headers["cache-control"] == "no-store"


def test_no_fact_holds_or_no_answer_the_answer_is_empty_and_the_tile_hides(client, backend, monkeypatch):
    async def none(method, path, ident=None, **kw):
        return {"date": "2026-09-30", "facts": []}
    monkeypatch.setattr(backend, "_send", none)
    assert client.get("/api/home/fact").json() == {"date": "2026-09-30", "facts": []}

    async def refused(method, path, ident=None, **kw):
        from core.backend import BackendError
        raise BackendError(503, "DRS-503", "down")
    monkeypatch.setattr(backend, "_send", refused)
    assert client.get("/api/home/fact").json() == {"date": None, "facts": []}
    js = (Path(__file__).resolve().parents[1] / "web" / "static" / "js" / "drishti_dyk.js").read_text()
    assert "if (!facts.length) { hide(); return; }" in js and ".catch(hide)" in js and "/api/home/fact'" in js


def test_facts_switched_off_draw_no_tile(client, with_packs, monkeypatch):
    with_packs("market-risk")
    settings = client.app.state.settings
    real = settings.get
    monkeypatch.setattr(settings, "get", lambda k, d=None: False if k == "ui.facts.enabled" else real(k, d))
    assert "data-dyk" not in client.get("/?home=none").text


def test_home_draws_the_quick_cards_of_the_packs_on(client, with_packs):
    """A card opens a command, and a pack's commands exist in the console only while the module that owns them is loaded: this needs the built
    module packages (``python tools/drishti.py build modules``). In a checkout that was never built the cards are rightly absent; it was
    red there on develop, which is the test's missing prerequisite, not a fault of the page."""
    if not list((Path(__file__).resolve().parents[2] / "modules").glob("*.dmod")):
        pytest.skip("needs the built module packages: python tools/drishti.py build modules")
    with_packs("market-data", "funds")
    html = client.get("/?home=none").text
    assert 'data-home-card="CRV CRV-USD-OIS"' in html and 'data-home-card="FUND SPY"' in html and 'data-home-card="DATAMAP"' in html
    assert 'data-home-card="USEQ AAPL"' not in html                       # us-equities is off


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
