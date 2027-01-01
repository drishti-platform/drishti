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

"""Links to addresses the server closes to the person are drawn disabled with its words (core/closed_links.py; the server's DoorGate)."""
import json
import shutil
import subprocess
from pathlib import Path


from core import closed_links as cl

CLOSED = [{"address": "/live/trade", "prefix": False, "reason": "you may not read trades: ask your administrator"},
          {"address": "/bi/", "prefix": True, "reason": "needs the bi power"}]


def test_a_link_to_a_closed_address_becomes_a_disabled_span_with_the_servers_words():
    page = ('<nav><a class="mega-item" href="/live/trade"><i></i> Trade blotter</a><a href="/live/trades">Positions</a></nav>'
            '<p><a class="btn btn-primary" href="/drishti/bi/catalogue?kind=report">Open catalogue</a> <a href="/home">Home</a></p>')
    out = cl.disable(page, CLOSED, "/drishti")
    assert '<span class="link-off mega-item" aria-disabled="true" data-why="you may not read trades: ask your administrator"' in out
    assert "<i></i> Trade blotter</span>" in out and '<a href="/live/trades">Positions</a>' in out, "an exact address closes only itself"
    assert 'data-why="needs the bi power"' in out and ">Open catalogue</span>" in out, "a prefix closes all under it, BASE and query aside"
    assert '<a href="/home">Home</a>' in out


VECTORS = Path(__file__).resolve().parents[2] / "kernel" / "drishti-identity" / "src" / "test" / "resources" / "doors" / "closed-address-vectors.json"


def test_the_shared_cases_of_a_closed_address_hold_here_and_in_the_page_script():
    """One table of cases for the server (DoorGate.Closed.covers, ModuleDoorsTest), this module and drishti_closed-links.js."""
    cases = json.loads(VECTORS.read_text(encoding="utf-8"))["vectors"]
    for v in cases:
        assert cl.covers({"address": v["address"], "prefix": v["prefix"]}, v["href"]) is v["covers"], v
    node = shutil.which("node")
    assert node, "node is needed for the page script's half of the shared cases (the drill's path carries it)"
    js = Path(__file__).resolve().parents[1] / "web" / "static" / "js" / "drishti_closed-links.js"
    prog = ("const m=require(process.argv[1]);const cs=JSON.parse(require('fs').readFileSync(process.argv[2],'utf8')).vectors;"
            "const bad=cs.filter(v=>m.covers({address:v.address,prefix:v.prefix},v.href)!==v.covers);console.log(JSON.stringify(bad));")
    out = subprocess.run([node, "-e", prog, str(js), str(VECTORS)], capture_output=True, text=True, timeout=60)
    assert out.returncode == 0 and json.loads(out.stdout) == [], out.stdout + out.stderr


def test_a_closed_door_address_with_a_query_closes_that_door_only():
    closed = [{"address": "/doors/open?module=sa_ccr_py&kind=menu&id=SA-CCR%20trades", "prefix": False, "reason": "you may not open TRADES records"}]
    page = ('<a href="/doors/open?module=sa_ccr_py&amp;kind=menu&amp;id=SA-CCR%20trades">Trades</a>'
            '<a href="/doors/open?module=sa_ccr_py&amp;kind=menu&amp;id=SA-CCR%20netting%20sets">Netting sets</a>')
    out = cl.disable(page, closed)
    assert 'data-why="you may not open TRADES records"' in out and ">Trades</span>" in out
    assert 'href="/doors/open?module=sa_ccr_py&amp;kind=menu&amp;id=SA-CCR%20netting%20sets"' in out, "another door of /doors/open stays a link"


def test_nothing_closed_leaves_the_page_as_it_is():
    page = '<a href="/bi/catalogue">x</a>'
    assert cl.disable(page, [], "") is page
    assert not cl.covers({"address": "/bi/", "prefix": True}, "/bin/x") and cl.covers({"address": "/bi/", "prefix": True}, "/bi")
    assert cl.why(CLOSED, "https://elsewhere/bi/x") == "", "only the console's own paths"


def test_every_page_render_draws_the_servers_closed_addresses_disabled(client, backend, monkeypatch):
    """The render() hook (routes/common.py): the person's answer says /help is closed to them; every link to it on the page they open is
    drawn disabled with the server's words, and the page's length follows."""
    before = backend.me_console

    async def closing(ident=None, etag=None):
        status, doc = await before(ident, None)
        return status, {**doc, "closed": [{"address": "/help", "prefix": True, "reason": "help is closed to you here"}], "stamp": "closed-test"}

    monkeypatch.setattr(backend, "me_console", closing)
    r = client.get("/", headers={"Accept-Encoding": "identity"})     # the length as written (compressed, an answer has none)
    assert r.status_code == 200
    assert 'data-why="help is closed to you here"' in r.text and 'href="/help' not in r.text
    assert int(r.headers["content-length"]) == len(r.content)


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
