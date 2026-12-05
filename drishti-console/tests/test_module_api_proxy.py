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

"""The module API proxy (core/module_api.py, KERNEL_AND_MODULES.md section 9.5), table driven: what a module declares under ``api:`` passes, as the
person, with its method, query, JSON body and the answer's media type streamed back; everything else is 404 at the console before the server
is asked. One table for the generic rules (a synthetic module) and one for banking's declared endpoints (modules/banking/console/plugin.yaml),
checked against the controllers' own mappings so a declared line cannot point at a path the server does not have."""
from __future__ import annotations

import re

import pytest
import yaml

from core import module_api
from core.auth import Identity
from core.backend import BackendError
from module_api_fake import REPO, Calls, Upstream, host, module_folder

PLUGIN = """format: 2
title: Things
routes:
  - {id: home, path: /, page: home.html, title: Things}
api:
  prefix: stuff
  limits: {timeout: 30, max-body: 64}
  proxy:
    - GET /items
    - GET /items/{id}
    - GET /items/{id}/sheet.xlsx
    - POST /items
    - DELETE /items/{id}
    - {method: GET, path: /slow, timeout: 120}
"""


@pytest.fixture
def things(client, backend, monkeypatch, tmp_path):
    """The module ``things`` hosted, its calls recorded."""
    host(client.app, monkeypatch, tmp_path, module_folder(tmp_path, "things", PLUGIN))
    calls = Calls(backend, monkeypatch)
    calls.client = client
    return calls


# ---- what the console sends to the server: method, path, query, body --------------------------------------------------------------------
@pytest.mark.parametrize("method, url, body, upstream", [
    ("GET", "/m/things/api/items", None, ("GET", "/stuff/items")),
    ("GET", "/m/things/api/items/A-1", None, ("GET", "/stuff/items/A-1")),
    ("GET", "/m/things/api/items/A-1/sheet.xlsx", None, ("GET", "/stuff/items/A-1/sheet.xlsx")),
    ("GET", "/m/things/api/items/DESK%3ARATES", None, ("GET", "/stuff/items/DESK%3ARATES")),
    ("POST", "/m/things/api/items", {"name": "x"}, ("POST", "/stuff/items")),
    ("DELETE", "/m/things/api/items/A-1", None, ("DELETE", "/stuff/items/A-1")),
    ("GET", "/m/things/api/slow", None, ("GET", "/stuff/slow")),
])
def test_a_declared_endpoint_is_forwarded_as_the_person(things, method, url, body, upstream):
    r = things.client.request(method, url, json=body) if body is not None else things.client.request(method, url)
    assert r.status_code == 200 and r.json() == {"ok": 1}
    got_method, path, user, _params, content, headers, _timeout = things.last()
    assert (got_method, path) == upstream and user                      # the person's identity, never the console's own
    assert headers["Drishti-Module"] == "things" and headers["X-Request-Id"]
    assert (content is not None) == (body is not None)


@pytest.mark.parametrize("method, url", [
    ("GET", "/m/things/api/other"),                 # not declared
    ("POST", "/m/things/api/items/A-1"),            # declared for GET only... and DELETE
    ("PUT", "/m/things/api/items"),                 # no PUT declared
    ("DELETE", "/m/things/api/items"),              # DELETE needs the id
    ("GET", "/m/things/api/items/A-1/extra"),       # a deeper path is another endpoint
    ("GET", "/m/things/api/"),
    ("GET", "/m/things/api/items//sheet.xlsx"),
])
def test_what_is_not_declared_is_404_here_and_the_server_is_never_asked(things, method, url):
    r = things.client.request(method, url, json={} if method != "GET" else None) if method != "GET" else things.client.get(url)
    assert r.status_code == 404, r.text
    assert things.sent == []


def test_the_path_cannot_climb_out_of_the_prefix():
    api = module_api.parse("things", yaml.safe_load(PLUGIN)["api"])
    assert module_api._upstream_path(api, "items/A-1") == "/stuff/items/A-1"
    for bad in ("", "items/../admin", "items/./x", "items//x", "..", "items/\x00"):
        assert module_api._upstream_path(api, bad) is None, bad
    assert api.match("GET", "items/..") is not None                   # a segment, said to the server quoted ...
    assert module_api._upstream_path(api, "items/..") is None         # ... and never sent as a climb


def test_the_query_is_passed_whole_with_a_repeated_parameter_kept_and_the_accept_header(things):
    things.client.get("/m/things/api/items?scope=DESK:RATES&override=a%3D1&override=b%3D2&asOf=2026-09-30",
                      headers={"Accept": "application/vnd.apache.arrow.stream"})
    _m, _p, _u, params, _c, headers, timeout = things.last()
    assert params == [("scope", "DESK:RATES"), ("override", "a=1"), ("override", "b=2"), ("asOf", "2026-09-30")]
    assert headers["Accept"] == "application/vnd.apache.arrow.stream" and timeout == 30.0
    things.client.get("/m/things/api/slow")
    assert things.last()[6] == 120.0                                    # an endpoint's own timeout


# ---- writes: the same-origin check, JSON only, a size limit ---------------------------------------------------------------------------
@pytest.mark.parametrize("method, url", [("POST", "/m/things/api/items"), ("DELETE", "/m/things/api/items/A-1")])
def test_a_write_from_another_site_is_refused_before_anything_is_sent(things, method, url):
    r = things.client.request(method, url, json={}, headers={"Origin": "https://evil.example"})
    assert r.status_code == 403 and r.json()["code"] == "DRS-5002"
    assert things.sent == []
    ok = things.client.request(method, url, json={}, headers={"Origin": "http://testserver"})
    assert ok.status_code == 200


def test_a_body_is_json_and_small(things):
    assert things.client.post("/m/things/api/items", content=b"a=1", headers={"Content-Type": "text/plain"}).status_code == 415
    assert things.client.post("/m/things/api/items", content=b"a=1", headers={"Content-Type": "application/x-www-form-urlencoded"}).status_code == 415
    big = things.client.post("/m/things/api/items", json={"x": "y" * 200})
    assert big.status_code == 413 and big.json()["code"] == "DRS-5005"
    assert things.sent == []
    assert things.client.post("/m/things/api/items").status_code == 200         # no body at all is fine (a DELETE-like POST)
    assert things.last()[4] is None


# ---- the answer: streamed with its status and media type ------------------------------------------------------------------------------
@pytest.mark.parametrize("media, body, extra", [
    ("application/json", b'{"a": [1, 2, 3]}', {}),
    ("application/vnd.apache.arrow.stream", b"ARROW1\x00\x01\x02" * 9, {}),
    ("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", b"PK\x03\x04" + b"x" * 90, {"content_disposition": 'attachment; filename="a.xlsx"'}),
    ("text/csv", b"a,b\n1,2\n" * 5, {"content_disposition": 'attachment; filename="a.csv"'}),
    ("application/jsonl", b'{"a":1}\n{"a":2}\n', {}),
])
def test_the_answer_is_streamed_back_with_its_media_type_and_file_name(things, media, body, extra):
    made = Upstream(body, media=media, **extra)
    things.answer = lambda m, p: made
    r = things.client.get("/m/things/api/items/A-1/sheet.xlsx")
    assert r.status_code == 200 and r.content == body
    assert r.headers["content-type"].split(";")[0] == media
    assert r.headers.get("content-disposition") == extra.get("content_disposition")
    assert r.headers["cache-control"] == "no-store" and made.closed


def test_a_refusal_keeps_the_servers_code_and_a_busy_one_its_retry_after(things):
    err = BackendError(409, "DRS-4091", "changed since")
    things.answer = lambda m, p: err
    r = things.client.delete("/m/things/api/items/A-1")
    assert r.status_code == 409 and r.json() == {"code": "DRS-4091", "detail": "changed since"}
    busy = BackendError(503, "DRS-9501", "the server is busy")
    busy.retry_after, busy.extra = "17", {"busy": True, "title": "Busy", "because": "a load", "retryAfterSeconds": 17}
    things.answer = lambda m, p: busy
    r = things.client.get("/m/things/api/items")
    assert r.status_code == 503 and r.headers["retry-after"] == "17" and r.json()["busy"] is True
    gone = BackendError(503, "DRS-5003", "backend unreachable")
    things.answer = lambda m, p: gone
    assert things.client.get("/m/things/api/items").status_code == 503


def test_no_content_stays_no_content(things):
    things.answer = lambda m, p: Upstream(b"", status=204)
    r = things.client.delete("/m/things/api/items/A-1")
    assert r.status_code == 204 and r.content == b""


def test_nothing_of_a_person_is_kept_between_calls(client, backend, things, monkeypatch):
    async def current(cookie, _backend):
        return Identity(user=cookie, display=cookie, desk="Risk", roles=("*",), admin=True)
    monkeypatch.setattr(client.app.state.auth, "current", current)
    for who in ("alice", "bob", "alice"):
        client.cookies.set(client.app.state.auth.cookie, who)
        assert client.get("/m/things/api/items").status_code == 200
    assert [s[2] for s in things.sent] == ["alice", "bob", "alice"]


def test_a_module_that_is_not_here_has_no_api(client, backend, monkeypatch, tmp_path):
    host(client.app, monkeypatch, tmp_path, module_folder(tmp_path, "things", PLUGIN))
    calls = Calls(backend, monkeypatch)
    r = client.get("/m/nothing/api/items")
    assert r.status_code == 404 and r.json()["code"] == "DRS-1025" and calls.sent == []


def test_a_module_without_an_api_block_passes_nothing(client, backend, monkeypatch, tmp_path):
    host(client.app, monkeypatch, tmp_path, module_folder(tmp_path, "quiet", "format: 2\ntitle: Quiet\nroutes: []\n"))
    calls = Calls(backend, monkeypatch)
    assert client.get("/m/quiet/api/items").status_code == 404 and calls.sent == []


# ---- the declaration itself ----------------------------------------------------------------------------------------------------------------
@pytest.mark.parametrize("raw, why", [
    ({"proxy": ["FETCH /x"]}, "the method is one of"),
    ({"proxy": ["GET x"]}, "a path of plain segments"),
    ({"proxy": ["GET /a/../b"]}, "a path of plain segments"),
    ({"proxy": ["GET /a?b=1"]}, "a path of plain segments"),
    ({"proxy": ["GET"]}, "not 'METHOD /path'"),
    ({"proxy": ["GET /a", "GET /a"]}, "declared twice"),
    ({"proxy": ["GET /a/{x}", "GET /a/{y}"]}, "declared twice"),
    ({"proxy": [{"method": "GET", "path": "/a", "timeout": "soon"}]}, "timeout is a number"),
    ({"prefix": "Bad Prefix", "proxy": []}, "api.prefix"),
    ({"proxy": "GET /a"}, "must be a list"),
])
def test_a_bad_declaration_is_refused_whole_with_the_reason(raw, why):
    assert any(why in p for p in module_api.problems("things", raw)), module_api.problems("things", raw)


def test_a_module_with_a_bad_api_block_is_not_hosted(client, tmp_path, monkeypatch):
    from core.module_parts import ModuleParts
    parts = ModuleParts(tmp_path / "parts", REPO / "drishti-console" / "web", 1e9)
    folder = module_folder(tmp_path, "badapi", "format: 2\ntitle: B\napi:\n  proxy: ['GET /a/../b']\n")
    found, refused = {}, {}
    parts._read("badapi", folder, "server", found, refused)
    assert not found and "badapi" in refused and any("plain segments" in p for p in refused["badapi"])


# ---- banking: the declared endpoints -----------------------------------------------------------------------------------------------------
BANKING = yaml.safe_load((REPO / "modules" / "banking" / "console" / "plugin.yaml").read_text(encoding="utf-8"))["api"]
RISK = module_api.parse("banking", BANKING)


@pytest.mark.parametrize("method, rest, server", [
    ("GET", "var/scope", "/risk/var/scope"),
    ("GET", "var/scope/contributions", "/risk/var/scope/contributions"),
    ("GET", "var/hints", "/risk/var/hints"),
    ("GET", "var/captures/CAP-1/csv", "/risk/var/captures/CAP-1/csv"),
    ("GET", "var/captures/CAP-1/jsonl", "/risk/var/captures/CAP-1/jsonl"),
    ("POST", "var/captures", "/risk/var/captures"),
    ("POST", "var/what-if", "/risk/var/what-if"),
    ("POST", "var/basket/sheet.xlsx", "/risk/var/basket/sheet.xlsx"),
    ("POST", "var/baskets", "/risk/var/baskets"),
    ("DELETE", "var/baskets/alice/my-basket", "/risk/var/baskets/alice/my-basket"),
    ("GET", "var/explain.xlsx", "/risk/var/explain.xlsx"),
    ("GET", "var/matrix", "/risk/var/matrix"),
    ("POST", "var/intraday/streams/pv-topic/apply", "/risk/var/intraday/streams/pv-topic/apply"),
    ("GET", "var/stress-window/proposals/SWP-12", "/risk/var/stress-window/proposals/SWP-12"),
    ("POST", "var/stress-window/proposals", "/risk/var/stress-window/proposals"),
    ("GET", "var/system-baskets/fields", "/risk/var/system-baskets/fields"),
    ("POST", "var/system-baskets/SB-1/retire", "/risk/var/system-baskets/SB-1/retire"),
    ("GET", "var/backtesting", "/risk/var/backtesting"),
    ("GET", "var/statistics", "/risk/var/statistics"),
    ("POST", "var/reports/annual-report-var/runs", "/risk/var/reports/annual-report-var/runs"),
    ("GET", "var/reports/annual-report-var/runs/FY2026/file", "/risk/var/reports/annual-report-var/runs/FY2026/file"),
    ("POST", "var/reports/annual-report-var/runs/FY2026/narrative", "/risk/var/reports/annual-report-var/runs/FY2026/narrative"),
    ("GET", "exposure/scope/profile", "/risk/exposure/scope/profile"),
    ("GET", "exposure/captures/CAP-1/csv", "/risk/exposure/captures/CAP-1/csv"),
    ("POST", "exposure/predeal", "/risk/exposure/predeal"),
    ("GET", "frtb/sa", "/risk/frtb/sa"),
    ("GET", "frtb/sa/explain", "/risk/frtb/sa/explain"),
    ("GET", "frtb/playground.xlsx", "/risk/frtb/playground.xlsx"),
    ("GET", "frtb/playground/template", "/risk/frtb/playground/template"),
    ("POST", "frtb/playground/recipes", "/risk/frtb/playground/recipes"),
    ("GET", "frtb/playground/recipes/FR-AB12CD34-1", "/risk/frtb/playground/recipes/FR-AB12CD34-1"),
    ("GET", "sensitivities", "/risk/sensitivities"),
    ("GET", "simm", "/risk/simm"),
    ("GET", "simm/netting-sets", "/risk/simm/netting-sets"),
    ("GET", "simm/playground.xlsx", "/risk/simm/playground.xlsx"),
    ("POST", "simm/playground/recipes", "/risk/simm/playground/recipes"),
    ("GET", "mr/versions", "/risk/mr/versions"),
    ("POST", "mr/headline", "/risk/mr/headline"),
    ("POST", "mr/what-if", "/risk/mr/what-if"),
])
def test_banking_declares_the_endpoints_its_pages_call(method, rest, server):
    assert RISK.match(method, rest) is not None, f"{method} {rest} is not declared"
    assert module_api._upstream_path(RISK, rest) == server


@pytest.mark.parametrize("method, rest", [
    ("POST", "var/scope"), ("DELETE", "var/captures/CAP-1"), ("GET", "var/shards"), ("POST", "var/reload"), ("POST", "var/official"),
    ("GET", "var/admin/baskets"), ("POST", "var/partials"), ("POST", "exposure/reload"), ("POST", "var/shards/drain"),
    ("POST", "var/official/synthetic-history"), ("GET", "var/playground"),
    ("POST", "var/reports/annual-report-var/runs/FY2026/signoff"),            # sign-offs are made in the one Approvals queue
    ("GET", "var/reports/Annual_Report/runs/FY2026"),                          # a report's id and a period are held to their grammar
    ("GET", "var/reports/annual-report-var/runs/last-year"),
    ("GET", "var/reports/annual-report-var/runs/FY2026/file/x"),
])
def test_banking_does_not_declare_what_its_pages_never_call(method, rest):
    assert RISK.match(method, rest) is None


def _controllers() -> list[tuple[str, re.Pattern]]:
    """Every mapping of banking's controllers: (method, full path from /api/v1 as a pattern), read from the Java sources."""
    out = []
    for f in sorted((REPO / "modules" / "banking" / "java").rglob("*Controller.java")):
        text = f.read_text(encoding="utf-8")
        base = re.search(r'@RequestMapping\(\s*"([^"]*)"', text)
        base = base.group(1) if base else ""
        for verb, arg in re.findall(r'@(Get|Post|Put|Delete)Mapping(?:\(\s*(?:value\s*=\s*)?"([^"]*)"[^)]*\)|(?:\(\s*\))?(?=\s))', text):
            full = arg if arg.startswith("/api/v1") else base + arg
            out.append((verb.upper(), re.compile("^" + re.sub(r"\\{\w+\\}", "[^/]+", re.escape(full)) + "$")))
    return out


@pytest.mark.skipif(not (REPO / "modules" / "banking" / "java").is_dir(), reason="the module's sources are not here")
def test_every_declared_line_is_an_endpoint_the_server_has():
    controllers = _controllers()
    assert len(controllers) > 80, "the controllers' mappings were not read"
    missing = []
    for rule in RISK.rules:
        shown = re.sub(r"{\w+}", "x", rule.path)
        if not any(v == rule.method and rx.match("/api/v1/risk" + shown) for v, rx in controllers):
            missing.append(f"{rule.method} {rule.path}")
    assert not missing, "declared in modules/banking/console/plugin.yaml but not mapped by a banking controller: " + ", ".join(missing)


def test_banking_holds_a_report_period_and_a_narrative_to_their_grammar_and_size(client, backend, monkeypatch, tmp_path):
    host(client.app, monkeypatch, tmp_path, REPO / "modules" / "banking")
    calls = Calls(backend, monkeypatch)
    ok = "/m/banking/api/var/reports/annual-report-var/runs/FY2026Q1"
    assert client.get(ok).status_code == 200 and client.get(ok.replace("FY2026Q1", "2026-01-01..2026-03-31")).status_code == 200
    assert client.get(ok.replace("FY2026Q1", "fy2026")).status_code == 200
    n = len(calls.sent)
    assert client.get(ok.replace("FY2026Q1", "tomorrow")).status_code == 404 and client.get(ok.replace("annual-report-var", "A..B")).status_code == 404
    assert client.post(ok + "/narrative", json={"version": 2, "narrative": "the year in words"}).status_code == 200
    assert client.post(ok + "/narrative", json={"narrative": "x" * 20000}).status_code == 413
    assert len(calls.sent) == n + 1                                         # nothing of the refused ones reached the server


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['module', 'module_banking']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
