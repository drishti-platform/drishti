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
"""The access grid's report cells (Banking's tests/access/access_grid.tsv, module rupaka-reports) on the lane's one shared server: a report over a
table with a masked column, asked by every way out that is not the report page itself (its files, its print, Flight's model form, what Ask reads,
a kept run shared with the reader, governance) as a reader without the raw power (masked) and as a reader without BI (closed). Each way is asked
by a reader with the raw power first: that answer must hold the masked values, or the check proves nothing. Table driven: one row per cell."""
from __future__ import annotations

import json
import os
import re
import zlib
from pathlib import Path

import pytest

import rupaka_assets as RA
import rupaka_report_stack as RS

# the BI items (/api/v1/bi/items) are the rupaka module's routes: the file runs where the module is (the Rupaka-ON group), deselected elsewhere
pytestmark = RA.requires_rupaka_pages

TABLE = "bi.access_grid_trade"
MODEL = "access-grid-trades"
REPORT = "file:report:access-grid"
PAGE, VISUAL = "main", "rows"
#: the roles: raw (the control), masked (BI, no raw power), closed (no BI power), a masked author (owns a draft model, no raw power)
ROLES = {"ag-raw": {"kinds": ["*"], "raw": True, "bi": ["bi"]}, "ag-masked": {"kinds": ["*"], "raw": False, "bi": ["bi"]},
         "ag-closed": {"kinds": ["*"], "raw": False, "bi": []}, "ag-masked-author": {"kinds": ["*"], "raw": False, "bi": ["bi", "bi-author"]}}
PEOPLE = {"ag-rita": "ag-raw", "ag-ann": "ag-masked", "ag-nobi": "ag-closed", "ag-mara": "ag-masked-author"}
ROLE_OF = {"limited": "ag-ann", "none": "ag-nobi"}
CELLS = tuple(f"rupaka-reports.{w}.{r}" for w in ("file-export", "print-pdf", "flight", "ask-ai", "official", "admin") for r in ("limited", "none"))
# the access grid file: DRISHTI_TEST_ACCESS_GRID (the drill names it: a home copy has no sibling folders), else the application's checkout beside this repository
GRID = Path(os.environ.get("DRISHTI_TEST_ACCESS_GRID") or Path(__file__).resolve().parents[3] / "drishti-banking" / "tests" / "access" / "access_grid.tsv")

TABLE_YAML = """rachana: 3
table: bi.access_grid_trade
version: 1.0.0
title: "Access grid: trade"
description: The fixture valuations with the book masked for readers without the raw power (the access grid's report cells).
from: { kind: trade-valuation, connector: test-valuations }
keys: [VALUATION_ID]
columns:
  VALUATION_ID: { path: "$.VALUATION_ID", type: string, role: key, key: true }
  DESK:         { path: "$.DESK", type: string }
  PORTFOLIO:    { path: "$.PORTFOLIO", type: string, masked: true }
  MTM:          { path: "$.MTM", type: decimal, format: signed0 }
"""
MODEL_YAML = """rachana: 3
model: {name}
version: 1.0.0
title: "Access grid trades"
description: "The access grid's model: one table whose book is masked."
tables:
  trade: {{ table: bi.access_grid_trade, role: fact }}
measures:
  Trades: {{ expr: count(trade), description: Number of trades. }}
"""
REPORT_YAML = """rachana: 2
report: access-grid
version: 1
title: Access grid
description: The trades of each book, for the access grid's report cells.
model: access-grid-trades@1
pages:
  - id: main
    title: Books
    visuals:
      - { id: rows, type: table, title: Trades by book, at: { x: 0, y: 0, w: 12, h: 6 }, wells: { columns: [trade.PORTFOLIO, trade.DESK, Trades] } }
"""


class GridStack(RS.ReportStack):
    def prepare(self, work: Path) -> None:
        (work / "config" / "tables" / "bi" / "access_grid_trade.table.yaml").write_text(TABLE_YAML, encoding="utf-8")
        (work / "config" / "tables" / "bi" / f"{MODEL}.model.yaml").write_text(MODEL_YAML.format(name=MODEL), encoding="utf-8")
        reports = work / "config" / "rupaka" / "reports"
        reports.mkdir(parents=True, exist_ok=True)
        (reports / "access-grid.report.yaml").write_text(REPORT_YAML, encoding="utf-8")


def ask(user: str, method: str, path: str, body=None) -> tuple[int, str]:
    """The server's API as ``user`` (their one role): (status, the answer as text; a PDF's compressed streams inflated)."""
    import urllib.error
    import urllib.request
    from core.auth import mint_token

    req = urllib.request.Request(RS.SERVER + "/api/v1" + path, None if body is None else json.dumps(body).encode(),
                                 {"Authorization": "Bearer " + mint_token(user, [PEOPLE[user]], RS.SECRET, 300), "Content-Type": "application/json"},
                                 method=method)
    try:
        with urllib.request.urlopen(req, timeout=120) as r:
            return r.status, _text(r.read())
    except urllib.error.HTTPError as e:
        return e.code, _text(e.read())


def _text(raw: bytes) -> str:
    if not raw.startswith(b"%PDF"):
        return raw.decode("utf-8", "replace")
    out = [raw.decode("latin-1")]
    for m in re.finditer(rb"stream\r?\n(.*?)\r?\nendstream", raw, re.S):
        try:
            out.append(zlib.decompress(m.group(1)).decode("latin-1"))
        except zlib.error:
            pass
    return "\n".join(out)


@pytest.fixture(scope="module")
def stack(tmp_path_factory):
    s = GridStack(tmp_path_factory).start()
    s._served([REPORT])                                          # the report folder is watched too: served within a moment
    for role, body in ROLES.items():
        st, r = RS.admin("PUT", f"/admin/role-definitions/{role}", body)
        assert st == 200, r
    for user, role in PEOPLE.items():
        st, r = RS.admin("POST", "/admin/users", {"username": user, "displayName": user, "email": f"{user}@desk.test", "roles": [role],
                                                  "password": RS.PASSWORD, "mustChangePassword": False})
        assert st in (200, 201, 409), r
    st, a = RS.api("POST", "/bi/mq", "ag-rita", ["ag-raw"], {"mq": 1, "model": MODEL, "select": {"fields": ["trade.PORTFOLIO"], "measures": ["Trades"]}})
    assert st == 200 and a["rows"], a
    books = sorted({str(r[0]) for r in a["rows"] if r[0]})
    st, masked = RS.api("POST", "/bi/mq", "ag-ann", ["ag-masked"], {"mq": 1, "model": MODEL, "select": {"fields": ["trade.PORTFOLIO"], "measures": ["Trades"]}})
    assert st == 200 and not set(books) & {str(r[0]) for r in masked["rows"]}, ("the screen's own answer must already be masked", masked)
    yield {"books": books, "work": Path(s.work)}
    s.close()


def _secret(books: list[str]) -> re.Pattern:
    return re.compile("|".join(re.escape(b) for b in books))


# -- the ways: each returns [(what, the raw reader's answer, the asked reader's answer)] -------------------------------------------------------------------

def _export(user: str, fmts: tuple[str, ...]) -> list:
    target = {"type": "report", "id": REPORT, "page": PAGE, "visual": VISUAL, "date": ""}
    return [(f"/export/{f}", ask("ag-rita", "POST", f"/export/{f}", target), ask(user, "POST", f"/export/{f}", target)) for f in fmts]


def file_export(user: str, books) -> list:
    """The report's files (the console's /dist/bi/<report>.<format> is this request, made as the signed-in reader)."""
    return _export(user, ("csv", "jsonl", "xlsx"))


def print_pdf(user: str, books) -> list:
    return _export(user, ("pdf",))


def flight(user: str, st_) -> list:
    """Flight's model form, as a client reads it: an API token of the reader's own, the lane's TLS port."""
    fl = pytest.importorskip("pyarrow.flight")
    st, out = RS.admin("GET", "/admin/data-out")
    port = out.get("service", {}).get("port") if st == 200 else None
    assert port and out["service"].get("tls"), ("the lane's Flight service", st, out)
    ca = (st_["work"] / "flight-tls" / "ca.pem").read_bytes()
    client = fl.FlightClient(f"grpc+tls://127.0.0.1:{port}", tls_root_certs=ca)
    ticket = fl.Ticket(json.dumps({"form": "model", "request": {"model": MODEL, "query": {"mq": 1, "select": {"fields": ["trade.PORTFOLIO"],
                                                                                                                 "measures": ["Trades"]}}}}).encode())

    def read(who: str) -> tuple[int, str]:
        st, made = ask(who, "POST", "/me/tokens", {"name": "access-grid", "days": 1, "scopes": ["data:read"]})
        if st != 201:
            return st, made
        token = json.loads(made)["secret"]                      # the token itself, shown once
        try:
            opts = fl.FlightCallOptions(headers=[(b"authorization", ("Bearer " + token).encode())])
            return 200, client.do_get(ticket, opts).read_all().to_pandas().to_csv()
        except fl.FlightError as e:
            return 403, str(e)

    return [("Flight model form", read("ag-rita"), read(user))]


def ask_ai(user: str, books) -> list:
    """What Ask reads to answer, as the asker: its describe step's tables and a table's description. Neither holds a value for anybody (the control
    is that the raw reader's answer names the table), so what Ask is handed of a report is its tables' names and columns, never a book."""
    return [(p, ask("ag-rita", "GET", p), ask(user, "GET", p)) for p in ("/genui/tables", f"/genui/tables/{TABLE}")]


def official(user: str, books) -> list:
    """A kept run of the report's visual, shared with the reader: its stored answer and its file."""
    import time
    st, made = ask("ag-rita", "POST", "/bi/runs", {"source": {"type": "report", "id": REPORT, "page": PAGE, "visual": VISUAL}, "options": {"wait": 0}})
    assert st in (200, 202), made
    run = (json.loads(made).get("run") or json.loads(made))["id"]
    deadline = time.monotonic() + 60
    while json.loads(ask("ag-rita", "GET", f"/bi/runs/{run}")[1]).get("state") not in ("done", "DONE", "reused", "REUSED"):
        assert time.monotonic() < deadline, ask("ag-rita", "GET", f"/bi/runs/{run}")
        time.sleep(0.5)   # wait-ok: polling the run's state, a deadline not a pause
    kept = ask("ag-rita", "POST", f"/bi/runs/{run}/keep", {"days": 1})
    assert kept[0] == 200, kept
    st, shared = ask("ag-rita", "POST", f"/bi/runs/{run}/share", {"to": [user]})
    assert st == 200, shared
    out = []
    for method, path, body in (("GET", f"/bi/runs/{run}/result", None), ("POST", f"/bi/runs/{run}/export", {"format": "csv"})):
        out.append((path, ask("ag-rita", method, path, body), ask(user, method, path, body)))
    return out


def admin(user: str, books) -> list:
    """Governance: the runs of everybody and a model's preview as another role. A masked author previews their own draft model as the raw role: the
    preview must not hand them the values their own role masks."""
    out = [("/bi/admin/runs", ask("ag-rita", "GET", "/bi/admin/runs"), ask(user, "GET", "/bi/admin/runs"))]
    name = f"access-grid-draft-{user}"
    st, saved = ask("ag-mara", "POST", "/tables/editor/save", {"kind": "model", "workspace": "me", "yaml": MODEL_YAML.format(name=name)})
    assert st in (200, 201), saved
    ref = json.loads(saved).get("id") or name
    body = {"role": "ag-raw", "query": {"select": {"fields": ["trade.PORTFOLIO"], "measures": ["Trades"]}}}
    raw = ask("ag-rita", "POST", "/bi/mq", {"mq": 1, "model": MODEL, **body["query"]})    # the control: what the raw role reads of the same question
    path = f"/bi/models/{ref}/preview-as"
    out.append((path + " (the masked author's own draft)", raw, ask("ag-mara", "POST", path, body)))
    out.append((path + " (the asked reader)", raw, ask(user, "POST", path, body)))
    return out


WAYS = {"file-export": file_export, "print-pdf": print_pdf, "flight": flight, "ask-ai": ask_ai, "official": official, "admin": admin}


def test_the_access_grid_names_this_file_for_its_report_cells():
    if not GRID.is_file():
        pytest.skip("the access grid's repository (drishti-banking) is not beside this one and DRISHTI_TEST_ACCESS_GRID names none")
    named = sorted(line.split("\t")[0] for line in GRID.read_text(encoding="utf-8").splitlines()
                   if "test_access_grid_rupaka.py#test_the_access_grids_rupaka_cells" in line)
    assert named == sorted(CELLS)


@pytest.mark.parametrize("cell", CELLS)
def test_the_access_grids_rupaka_cells(stack, cell):
    _, way, role = cell.split(".")
    user = ROLE_OF[role]
    secret = _secret(stack["books"])
    told, raws = [], []
    for what, (s_raw, t_raw), (status, text) in WAYS[way](user, stack):
        raws.append(f"{what}: {s_raw} {t_raw[:400]}")
        told.append(bool(secret.search(t_raw)) or way == "ask-ai" and TABLE.split(".")[1] in t_raw)
        assert not secret.search(text), f"{cell}: {what} tells {user} a masked book: {status} {text[:600]}"
        if role == "none" and way != "ask-ai" and "masked author" not in what:      # no BI power: every BI door is shut (Ask is not BI)
            assert status >= 400, f"{cell}: {what}: {status} {text[:600]}"
    assert any(told), f"{cell}: the raw reader's answers hold no book, so the check proves nothing: {raws}"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
