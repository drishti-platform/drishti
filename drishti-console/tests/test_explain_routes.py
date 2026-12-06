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
"""One Explain for every number (docs/architecture/THIN_CONSOLE_DESIGN.md section 8.3) in the console: the proxy passes the request to the
server as the person, the page renders the request it was given (a pivot cell's view too), F1 has the guide's section. The risk pages'
words and panels (VAR EXPLAIN, the VaR and exposure pages) are the banking application's tests."""
from __future__ import annotations

import json
from pathlib import Path

from conftest import CONSOLE

WEB = Path(__file__).resolve().parents[1] / "web"








def test_the_proxy_asks_the_server_as_the_person(client, backend, monkeypatch):
    seen = []

    async def explain(verb, path, ident, body=None, **params):
        seen.append((verb, path, params, body))
        return {"kind": "var", "title": "VaR 99%, 1 day", "text": "1,234"}
    monkeypatch.setattr(backend, "explain_number", explain, raising=False)
    r = client.get("/api/explain?kind=var&measure=es&scope=BANK&part=preview&tab=why")
    assert r.status_code == 200 and r.headers["cache-control"] == "no-store"
    assert seen[-1] == ("GET", "", {"kind": "var", "measure": "es", "scope": "BANK", "part": "preview"}, None)   # tab is the page's own
    assert client.get("/api/explain/kinds").status_code == 200 and seen[-1][1] == "/kinds"
    body = {"kind": "pivot", "view": {"source": "trade"}, "by": "DESK"}
    r = client.post("/api/explain", json=body)
    assert r.status_code == 200 and seen[-1][0] == "POST" and seen[-1][3] == body
    assert client.post("/api/explain", json=[1, 2]).status_code == 400


def test_the_page_renders_the_request_it_was_given(client):
    html = client.get("/explain?kind=var&measure=var&scope=DESK:RATES&from=2026-09-29&tab=why").text
    assert "data-explain-page" in html and "data-dx-grid" in html and "data-dx-print" in html and "data-dx-back" in html
    req = json.loads(html.split('data-explain-request="')[1].split('"')[0].replace("&#34;", '"').replace("&quot;", '"'))
    assert req == {"kind": "var", "measure": "var", "scope": "DESK:RATES", "from": "2026-09-29"}
    assert 'data-explain-tab="why"' in html
    assert 'data-screen="explain"' in html


def test_the_page_carries_a_pivot_cells_view_sent_in_the_body(client):
    """Open as a page from a pivot cell: the view the drawer posted rides along as one JSON parameter, and the page asks with it."""
    import html as htmllib
    import urllib.parse
    view = {"source": "trade", "rows": ["DESK"], "values": ["sum(MTM)"], "filters": {"BOOK": ["B & C"]}}
    body = {"view": view, "from": {"DESK": "FX"}, "to": {"DESK": "RATES"}, "by": "BOOK"}
    page = client.get("/explain?" + urllib.parse.urlencode({"kind": "pivot", "measure": "cell", "tab": "why", "body": json.dumps(body)}))
    assert page.status_code == 200
    req = json.loads(htmllib.unescape(page.text.split('data-explain-request="')[1].split('"')[0]))
    assert req == {"kind": "pivot", "measure": "cell", "body": body}
    js = (CONSOLE / "web/static/elements/drishti-insight/src/drishti_insight-explain.js").read_text(encoding="utf-8")
    assert 'if (req.body) q.set("body", JSON.stringify(req.body));' in js        # the drawer's link carries it
    for bad in ("[1, 2]", "not json"):
        assert client.get("/explain?" + urllib.parse.urlencode({"kind": "pivot", "body": bad})).status_code == 400


def test_f1_has_the_explain_section(client):
    r = client.get("/help/context/explain", follow_redirects=False)
    assert r.status_code == 303 and r.headers["location"].endswith("bi-pivot#20-why-did-it-move-explain-the-difference")




# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
