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
"""Admin → Lakes → Maintain through the console's API is the SERVER's lake maintenance (``/api/v1/admin/lakes/maintenance``): the console
runs no maintenance, keeps no schedule and writes no Delta log, so each route passes its request to the server as the signed-in administrator
and gives the server's answer, status and refusal (code and words) back as they are; a person who is no administrator never reaches the
server. A stand-in server answers; the engine, the YAML, the ownership rule and the runs are the server's (kernel tests, tools/lake/test_maintapi.py).

    python3 -m pytest drishti-console/tests/test_admin_lake_maintain.py -q
"""
import ast
import re
from pathlib import Path

import pytest

from core.backend import BackendError

CONSOLE = Path(__file__).resolve().parents[1]
BASE = "/admin/api/lakes/maintain"
SEL = {"/srv/lakes/demo": ["trading/trade"]}

#: console route -> (server method, server path, request body, the status the console answers with)
ROUTES = [
    ("get", "", None, "GET", "/lakes/maintenance", None, 200),
    ("post", "/command", {"tables": SEL, "dryRun": True}, "POST", "/lakes/maintenance/command", {"tables": SEL, "dryRun": True}, 200),
    ("post", "/runs", {"tables": SEL, "dryRun": True}, "POST", "/lakes/maintenance/runs", {"tables": SEL, "dryRun": True}, 202),
    ("get", "/runs/r1", None, "GET", "/lakes/maintenance/runs/r1", None, 200),
    ("post", "/runs/r1/cancel", {}, "POST", "/lakes/maintenance/runs/r1/cancel", {}, 200),
    ("put", "/settings", {"tables": SEL, "settings": {"vacuum-hours": "24"}}, "PUT", "/lakes/maintenance/settings", {"tables": SEL, "settings": {"vacuum-hours": "24"}}, 200),
    ("post", "/schedules", {"name": "nightly", "tables": SEL, "days": ["mon"], "at": "02:30"}, "POST", "/lakes/maintenance/schedules",
     {"name": "nightly", "tables": SEL, "days": ["mon"], "at": "02:30"}, 201),
    ("post", "/schedules/pause", {"root": "/srv/lakes/demo", "name": "nightly", "paused": True}, "POST", "/lakes/maintenance/schedules/pause",
     {"root": "/srv/lakes/demo", "name": "nightly", "paused": True}, 200),
    ("post", "/schedules/delete", {"root": "/srv/lakes/demo", "name": "nightly"}, "POST", "/lakes/maintenance/schedules/delete",
     {"root": "/srv/lakes/demo", "name": "nightly"}, 200),
]


def serving(backend, monkeypatch, calls, refuse=None):
    async def admin(method, path, ident, body=None, timeout=None, headers=None, **params):
        if path.startswith("/lakes/maintenance"):
            calls.append((method, path, body, ident.user))
            if refuse is not None:
                raise refuse
            return {"id": "r1", "state": "running", "tables": [], "from": "the server"}
        return {}
    monkeypatch.setattr(backend, "admin", admin)


@pytest.mark.parametrize("verb,path,body,method,server,sent,status", ROUTES)
def test_every_maintenance_route_is_the_servers_call_as_the_signed_in_administrator(client, backend, monkeypatch, verb, path, body, method, server, sent, status):
    calls = []
    serving(backend, monkeypatch, calls)
    r = getattr(client, verb)(BASE + path, **({"json": body} if body is not None else {}))
    assert r.status_code == status, r.text
    assert r.json()["from"] == "the server"
    assert calls == [(method, server, sent, "ash")]


@pytest.mark.parametrize("status,code,detail", [(403, "DRS-5002", "maintained by its publisher"), (404, "DRS-5061", "no such maintenance run"),
                                                (409, "DRS-5060", "a maintenance run is already going on this lake"),
                                                (400, "DRS-5001", "choose tables under the lake roots this server serves"),
                                                (503, "DRS-5062", "lake maintenance is off: no usable Python")])
def test_the_servers_refusal_comes_back_with_its_status_code_and_words(client, backend, monkeypatch, status, code, detail):
    serving(backend, monkeypatch, [], refuse=BackendError(status, code, detail))
    r = client.post(BASE + "/runs", json={"tables": SEL})
    assert r.status_code == status and r.json()["code"] == code and detail in r.json()["detail"]


def test_a_malformed_request_is_the_consoles_own_400_and_a_person_who_is_no_administrator_never_reaches_the_server(client, backend, monkeypatch):
    calls = []
    serving(backend, monkeypatch, calls)
    assert client.post(BASE + "/runs/r1/cancel", json=[1]).status_code == 400
    assert calls == []
    from core.auth import Identity
    from routes import lake_maint_routes
    monkeypatch.setattr(lake_maint_routes, "ident", lambda request: Identity("tia", "tia", "", ("trader",)))
    for verb, path, body, *_ in ROUTES:
        r = getattr(client, verb)(BASE + path, **({"json": body} if body is not None else {}))
        assert r.status_code in (403, 400), (path, r.status_code)
    assert calls == []


def test_the_lakes_page_offers_maintenance_when_the_server_answers_it(client, backend, monkeypatch):
    over = {"tables": [{"root": "/srv/lakes/demo", "table": "trading/trade", "lake": "demo", "name": "trading.trade", "domain": "trading", "format": "delta",
                        "owned": True, "owner": {"pack": "trading"}, "reason": None, "settings": {"keep-business-days": None, "target-file-mb": 128, "checkpoint": True,
                                                                                                  "vacuum-hours": 168, "own": []},
                        "files": 6, "size": "1.0 MB", "bytes": 1 << 20, "error": None}],
            "schedules": [], "history": [], "configFile": "/srv/data/lakes/lake-maintenance.yaml", "historyFile": "/srv/data/lakes/maintenance-history.jsonl",
            "zone": "America/New_York", "vacuumSafeHours": 168, "defaults": {"target-file-mb": 128}, "running": []}
    table = {"lake": "demo", "root": "/srv/lakes/demo", "name": "trading.trade", "kind": "trade", "location": "/srv/lakes/demo/trading/trade", "format": "delta",
             "how": "configured", "domain": "trading", "folder": "trade", "rows": 5, "files": 6, "bytes": 1 << 20, "dates": 1, "latestDate": "2026-10-16"}

    async def admin(method, path, ident, body=None, **kw):
        return over if path == "/lakes/maintenance" else {"tables": [table]} if path == "/lakes/tables" else {}
    monkeypatch.setattr(backend, "admin", admin)
    page = client.get("/admin/lakes").text
    for text in ("data-maint", "Maintain now", "drishti_admin-lake-maintain.js", "/srv/data/lakes/lake-maintenance.yaml"):
        assert text in page, text


def test_no_console_code_runs_lake_maintenance_or_touches_a_table_log():
    """One way: the server maintains the lakes. The console has no maintenance module, imports none of the tools' lake engine, names no
    Delta log folder and no maintenance file of its own."""
    assert not (CONSOLE / "core" / "lake_maint.py").exists()
    forbidden = re.compile(r"_delta_log|lake-maintenance\.yaml|maintenance-history|maintconfig|maintschedule|import maintain\b|tools_dir.*lake|\"lake\" / \"maintain")
    bad = []
    for path in sorted(CONSOLE.rglob("*.py")):
        rel = path.relative_to(CONSOLE).as_posix()
        if rel.startswith(("tests/", "web/")):
            continue
        tree = ast.parse(path.read_text(encoding="utf-8"))
        docs = {id(n.body[0].value) for n in ast.walk(tree) if isinstance(n, (ast.Module, ast.ClassDef, ast.FunctionDef, ast.AsyncFunctionDef)) and n.body
                and isinstance(n.body[0], ast.Expr) and isinstance(n.body[0].value, ast.Constant) and isinstance(n.body[0].value.value, str)}
        for node in ast.walk(tree):
            if isinstance(node, ast.Constant) and isinstance(node.value, str) and id(node) not in docs and forbidden.search(node.value):
                bad.append(f"{rel}:{node.lineno}: {node.value[:80]}")
            if isinstance(node, (ast.Import, ast.ImportFrom)):
                names = [a.name for a in node.names] + [getattr(node, "module", None) or ""]
                if any(n.split(".")[-1] in ("lake_maint", "maintconfig", "maintschedule", "maintain") or n.endswith("lake_maint") for n in names):
                    bad.append(f"{rel}:{node.lineno}: imports lake maintenance")
    assert not bad, "lake maintenance and table logs are the server's:\n  " + "\n  ".join(bad)


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
