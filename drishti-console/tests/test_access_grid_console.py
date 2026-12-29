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
"""The access grid's console cells (Banking's tests/access/access_grid.tsv, module console-pages): for a role the server limits or refuses, every
way out of the console (the JSON API, a panel's file, a view's live stream, Ask, a module's API that reads official records) passes the
server's refusal on with its code and words, never a blank page and never data of its own; print has no route of its own (the browser prints
the page). Table driven: one row per cell, one stand-in server for all of them."""
import json

import pytest

from core.backend import BackendError
from module_api_fake import Calls, Upstream, host_reports

WORDS = {"limited": "your view of var records is limited to some of them", "none": "you may not open desk entities"}
CODE = "DRS-403"


def refuse(backend, monkeypatch, role):
    """The stand-in server refuses everything this role asks, as the server does: 403 with its words."""
    def no(*a, **kw):
        raise BackendError(403, CODE, WORDS[role])

    async def send(method, path, ident=None, **kw):
        if path == "/genui/ask" and method == "GET" or path == "/genui/tables":
            return {"available": True}
        no()

    async def view(*a, **kw):
        no()

    async def stream(*a, **kw):
        no()
        yield None                                                  # an async generator, as the real stream is

    monkeypatch.setattr(backend, "_send", send, raising=False)
    monkeypatch.setattr(backend, "view", view, raising=False)
    monkeypatch.setattr(backend, "raw", view, raising=False)
    monkeypatch.setattr(backend, "stream", stream, raising=False)


def refused(r, role):
    assert r.status_code == 403, (r.status_code, r.text[:300])
    assert WORDS[role] in r.text and CODE in r.text, r.text[:300]


def json_api(client, role):
    for path in ("/api/view/desk/DESK-X", "/api/raw/desk/DESK-X"):
        refused(client.get(path), role)


def file_export(client, role):
    for path in ("/export/desk/DESK-X/var.csv", "/export/desk/DESK-X/var.jsonl", "/export/desk/DESK-X.json"):
        refused(client.get(path), role)


def print_pdf(client, role):
    paths = [getattr(r, "path", "") for r in client.app.routes]
    own = [p for p in paths if ("print" in p.lower() or p.lower().endswith(".pdf")) and not p.startswith("/help/")]
    assert own == [], f"a print or PDF route of the console's own: {own}; the grid's print cells read it"
    json_api(client, role)                                          # print is the page's: what the page reads is refused


def live_stream(client, role):
    r = client.get("/api/stream/desk/DESK-X")
    assert r.status_code == 200 and "event: gone" in r.text, r.text[:300]
    gone = json.loads(r.text.split("event: gone\ndata: ")[1].split("\n")[0])
    assert gone == {"code": CODE, "detail": WORDS[role]}


def ask_ai(client, role):
    refused(client.post("/api/genui/ask", json={"question": "What is the VaR of desk X?"}), role)


def official(client, role, backend, monkeypatch, tmp_path):
    host_reports(client.app, monkeypatch, tmp_path)
    body = json.dumps({"code": CODE, "detail": WORDS[role]}).encode()
    Calls(backend, monkeypatch, answer=lambda m, p: Upstream(body, status=403))
    refused(client.get("/m/reports/api/scope", params={"scope": "BANK"}), role)


WAYS = {"json-api": json_api, "file-export": file_export, "print-pdf": print_pdf, "live-stream": live_stream, "ask-ai": ask_ai}
CELLS = [f"console-pages.{w}.{r}" for w in (*WAYS, "official") for r in ("limited", "none")]


@pytest.mark.parametrize("cell", CELLS)
def test_the_access_grids_console_cells(cell, client, backend, monkeypatch, tmp_path):
    _, way, role = cell.split(".")
    refuse(backend, monkeypatch, role)
    if way == "official":
        official(client, role, backend, monkeypatch, tmp_path)
    else:
        WAYS[way](client, role)


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
