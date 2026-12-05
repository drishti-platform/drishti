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

"""The scenario matrix in the console (SMAT, plugins/banking/routes/smat_routes.py; VAR_GUIDE.md section 3.9): the command and its spaced forms, the
page and its JSON, Arrow, CSV and Arrow file read from the server as the person, gaps said in the export (never zeros), the links on the
entity pages and the VaR page offered only where the word is (Drishti Risk; not Drishti Finance, DRS-4023; a lens hides nothing), FUNC and the
type-ahead. The server's own logic (the values against the stored vectors, PV to P&L, ranks, gaps, masks) is VarMatrixApiTest's."""
from __future__ import annotations

import server_answers
import io

import pytest
from fastapi.testclient import TestClient

from conftest import CONSOLE
from core import arrow_answer
from core.app import create_app
from core.auth import Identity
from core.config import load_settings
from plugins.banking.routes.smat_routes import smat_command
import engine_fakes  # noqa: E402

RISK_ABOUT = {"product": "Drishti Risk", "tagline": "VaR and exposure from your own pricing data",
              "edition": {"name": "drishti.risk", "title": "Drishti Risk"}}
FINANCE_ABOUT = {"product": "Drishti Finance", "tagline": "Companies", "edition": {"name": "drishti.finance", "title": "Drishti Finance"}}

#: a matrix as the server answers it: three dates, the oldest a gap (refused), a trade's P&L vector
ANSWER = {
    "id": "T1", "scope": "TRD:T1", "kind": "trade", "label": "T1", "entity": "T1", "supplied": False, "currency": "USD", "days": 3, "asked": 3,
    "maxDays": 60, "confidence": 0.99, "esConfidence": 0.975, "horizon": 1, "window": "all", "by": "scenario",
    "labels": {"var": "VaR 99% 1-day", "es": "ES 97.5% 1-day", "basePv": "Base PV"},
    "dates": [
        {"date": "2026-09-28", "source": "engine", "gap": "DRS-5203 the VaR inputs of 2026-09-28 are not loaded: 2 batch ids", "code": "DRS-5203",
         "scenarios": 0},
        {"date": "2026-09-29", "source": "lake", "gap": None, "scenarios": 2, "var": 800.0, "es": 800.0, "k": 1, "esCount": 1,
         "varScenario": "2026-08-31", "basePv": 1000.0, "tail": [{"scenario": "2026-08-31", "rank": 1, "pnl": -800.0}],
         "batch": "B-2026-09-29-01", "link": "/v/pnl-vector/PNL-T1-HS-20"},
        {"date": "2026-09-30", "source": "open", "gap": None, "scenarios": 2, "var": 1000.0, "es": 1000.0, "k": 1, "esCount": 1,
         "varScenario": "2026-08-31", "basePv": 1000.0, "tail": [{"scenario": "2026-08-31", "rank": 1, "pnl": -1000.0}]},
    ],
    "rows": [
        {"scenario": "2026-08-31", "2026-09-28": None, "2026-09-29": -800.0, "2026-09-30": -1000.0},
        {"scenario": "2026-09-01", "2026-09-28": None, "2026-09-29": 160.0, "2026-09-30": 200.0},
    ],
}


@pytest.mark.parametrize("typed, where", [
    ("SMAT", "/smat"),
    ("SMAT T1", "/smat?id=T1"),
    ("SMAT T1 30 <GO>", "/smat?id=T1&days=30"),
    ("smat POS-BOOK-1~SEC-A 5", "/smat?id=POS-BOOK-1~SEC-A&days=5"),
    ("SMAT DESK:RATES 20", "/smat?id=DESK%3ARATES&days=20"),
    ("SMAT DESK RATES", "/smat?id=DESK%3ARATES"),
    ("SMAT BOOK BOOK-RATES-1 30", "/smat?id=BOOK%3ABOOK-RATES-1&days=30"),
    ("SMAT POS POS-BOOK-1~SEC-A", "/smat?id=POS-BOOK-1~SEC-A"),
    ("SMAT TRD MX-20000274 10", "/smat?id=MX-20000274&days=10"),
    ("SMAT BANK", "/smat?id=BANK"),
    ("SMAT DESK RATES 20 IN EUR", "/smat?id=DESK%3ARATES&days=20&ccy=EUR"),
    ("SMAT PNL-T1-HS-509", "/smat?id=PNL-T1-HS-509"),
    ("VAR BANK", None),
])
def test_the_command_and_its_spaced_forms(typed, where):
    assert smat_command(typed.split()) == where


def _app(backend, monkeypatch, about=None, roles=("*",)):
    app = create_app(load_settings(CONSOLE / "config"))
    app.state.backend = backend
    if about:
        assert server_answers.follow(app, about)

    async def current(cookie, _backend):
        return Identity(user=cookie or "alice", display="Alice", desk="Risk", roles=roles, admin=bool({"*", "admin"} & set(roles)))

    monkeypatch.setattr(app.state.auth, "current", current)
    c = TestClient(app)
    c.cookies.set(app.state.auth.cookie, "alice")
    return app, c


def _var(backend, monkeypatch, sent: list):
    """The stand-in server's VaR engine: the matrix above, as JSON, or as the server's Arrow stream when asked for it (the console passes
    the server's bytes through and writes no Arrow of its own)."""
    async def var(method, path, ident, body=None, raw=False, accept="", **params):
        sent.append((method, path, getattr(ident, "user", None), accept, dict(params)))
        if path in ("/matrix.csv", "/matrix.jsonl"):          # the files the server makes (VarMatrixExport.java); the console passes them on
            ext = path.rsplit(".", 1)[1]
            media = "text/csv; charset=utf-8" if ext == "csv" else "application/x-ndjson; charset=utf-8"
            return f"made by the server,{ext}\n".encode(), {"content-type": media, "content-disposition": f'attachment; filename="scenario-matrix-TRD-T1-2026-09-30.{ext}"'}
        if path != "/matrix":
            return {}
        if raw and arrow_answer.MEDIA in (accept or ""):
            from arrow_server_stream import server_stream
            return server_stream(ANSWER, "records", "rows"), {"content-type": arrow_answer.MEDIA}
        if raw:
            import json
            return json.dumps(ANSWER).encode(), {"content-type": "application/json"}
        return ANSWER

    engine_fakes.patch(monkeypatch, backend, var=var)


def test_the_command_and_the_page(backend, monkeypatch):
    sent: list = []
    _var(backend, monkeypatch, sent)
    app, c = _app(backend, monkeypatch, RISK_ABOUT)
    r = c.get("/go", params={"q": "SMAT T1 3 <GO>"}, follow_redirects=False)
    assert r.status_code == 303 and r.headers["location"] == "/smat?id=T1&days=3"
    page = c.get("/smat?id=T1&days=3").text
    assert 'data-smat data-target="T1" data-days="3"' in page and "drishti_scenario-matrix.js" in page and "Arrow.es2015.min.js" in page
    assert "Only tail scenarios" in page and "Change vs day before" in page and 'data-sm-csv' in page
    js = c.get("/static/js/drishti_scenario-matrix.js").text                  # the matrix itself is the module's API: /m/banking/api/var/matrix
    assert "/m/banking/api/var/matrix?" in js and "/api/smat/matrix.csv" in js and "/api/smat/matrix.arrow" in js


def test_the_csv_and_json_lines_are_the_servers_files_passed_on_and_arrow_is_the_servers_stream(backend, monkeypatch):
    sent: list = []
    _var(backend, monkeypatch, sent)
    app, c = _app(backend, monkeypatch, RISK_ABOUT)
    for ext, media in (("csv", "text/csv"), ("jsonl", "application/x-ndjson")):
        r = c.get(f"/api/smat/matrix.{ext}", params={"id": "T1", "days": "3", "evil": "x"})
        assert r.status_code == 200 and r.headers["content-type"].startswith(media)
        assert f"scenario-matrix-TRD-T1-2026-09-30.{ext}" in r.headers["content-disposition"] and r.headers["cache-control"] == "no-store"
        assert r.text == f"made by the server,{ext}\n"                                  # nothing shaped here
        call = [x for x in sent if x[1] == f"/matrix.{ext}"][-1]
        assert call[2] == "alice" and call[4] == {"id": "T1", "days": "3"}               # as the person; only the page's parameters go on
    f = c.get("/api/smat/matrix.arrow", params={"id": "T1"})
    assert f.headers["content-type"].startswith(arrow_answer.MEDIA) and ".arrow" in f.headers["content-disposition"]
    assert arrow_answer.decode(f.content)["rows"] == ANSWER["rows"]


def test_drishti_finance_has_no_scenario_matrix(backend, monkeypatch):
    _var(backend, monkeypatch, [])
    app, c = _app(backend, monkeypatch, FINANCE_ABOUT)
    for path in ("/smat?id=T1", "/api/smat/matrix?id=T1", "/api/smat/matrix.csv?id=T1", "/api/smat/matrix.arrow?id=T1"):
        r = c.get(path)
        assert r.status_code == 404, path
    assert "SMAT is not part of" in c.get("/api/smat/matrix?id=T1").json()["detail"]
    r = c.get("/go", params={"q": "SMAT T1 <GO>"}, follow_redirects=False)
    assert r.status_code == 303 and "DRS-4023" in r.headers["location"]
    assert not [s for s in c.get("/api/search", params={"in": "command", "q": "SMAT T1"}).json()["items"] if s.get("mnemonic") == "SMAT"]
    assert "data-smat-link" not in c.get("/v/trade/IRS-48213").text                  # no link that would only answer DRS-4023


def test_the_links_follow_the_distribution_and_the_word_switch(backend, monkeypatch):
    app, c = _app(backend, monkeypatch, RISK_ABOUT)
    view = c.get("/v/trade/IRS-48213").text
    assert 'data-smat-link href="/smat?id=IRS-48213"' in view
    assert "drishti_smat-link.js" in c.get("/var?scope=DESK:RATES").text                      # the VaR page's link, added to its header strip
    s = [x for x in c.get("/api/search", params={"in": "command", "q": "SMAT DESK RATES 20"}).json()["items"] if x.get("mnemonic") == "SMAT"]
    assert s and s[0]["href"] == "/smat?id=DESK%3ARATES&days=20"
    # the same instance with the word switched off (a site's drishti.edition-spec.commands.words.SMAT: off): no link, no script, the word refused
    app.state.editions.instance.spec["commands"]["words"]["SMAT"] = False
    assert "data-smat-link" not in c.get("/v/trade/IRS-48213").text
    assert "drishti_smat-link.js" not in c.get("/var?scope=DESK:RATES").text
    assert c.get("/smat?id=T1").status_code == 404


def test_func_lists_smat_with_the_market_risk_pack_where_the_word_is(backend, monkeypatch):
    async def functions(ident=None):
        return {"packs": [{"name": "market-risk", "title": "Market risk", "on": True,
                           "commands": [{"code": "VRES", "label": "VaR result", "kind": "var-result", "example": "VRES DESK:RATES"}]}]}

    monkeypatch.setattr(backend, "functions", functions, raising=False)
    app, c = _app(backend, monkeypatch, RISK_ABOUT, roles=("viewer",))
    page = c.get("/func").text
    assert 'data-command="SMAT"' in page and "SMAT DESK:RATES 20" in page
    app2, c2 = _app(backend, monkeypatch, FINANCE_ABOUT, roles=("viewer",))
    assert 'data-command="SMAT"' not in c2.get("/func").text


def test_a_lens_hides_no_scenario_matrix(backend, monkeypatch):
    """A lens is a workspace (ADMIN_GUIDE.md 12): inside the Market or World lens the link and the page stay."""
    from test_edition import _app as edition_app, _client as edition_client

    app = edition_app(backend, monkeypatch)
    server_answers.follow(app, {"product": "Drishti", "edition": None, "lenses": ["risk", "market", "world"]})
    alice = edition_client(app, "alice")
    for lens in ("market", "world", "risk"):
        assert alice.post(f"/lens/{lens}", follow_redirects=False).status_code == 303
        assert "data-smat-link" in alice.get("/v/trade/IRS-48213").text and alice.get("/smat?id=T1").status_code == 200, lens


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['module', 'module_banking']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
