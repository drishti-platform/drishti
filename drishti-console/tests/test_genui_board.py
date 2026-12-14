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

"""The board page and My boards (routes/genui_routes.py, core/genui.py, drishti-insight's GeneratedBanner; GenUI design 4.1 to 4.5, D8, D13 and the
addendum): off as shipped there is no route, link or menu item; on, the page carries the server's ViewModel as the reader, the banner's words,
the Sutra text and the table names; Keep and Delete reach the server's one way; a board that is not the person's looks exactly like one that never
was; the raw data asks the server for each table's schema *as the person* (their columns, their masks). The browser behaviour is in
test_genui_board_browser.py (unrun until the drill)."""
import html
import json

import pytest

from core.backend import BackendError

BOARD = "k3J9xQmZ2vLw8RaT5uYbNc"
OTHER = "aaaaaaaaaaaaaaaaaaaaaa"
SUTRA = "rachana: 1.2\nsutra: desk-var\nversion: 1\ndata: { var: { source: { table: var_by_desk } } }\n"
VIEW = {"title": {"pill": "Board", "id": "desk-var"}, "panels": [{"id": "t", "kind": "table", "title": "VaR by desk"}], "layout": {}}
GOT = {"board": BOARD, "version": 2, "url": "https://x/genui/boards/" + BOARD, "expires_minutes": 1380, "expires_at": "2026-12-04T09:00:00Z", "kept": False, "name": "desk-var",
       "fragments": [], "tables": ["var_by_desk", "limits"], "sutra_hash": "9f3ca71e0000", "created_at": "2026-12-03T09:41:00Z", "updated_at": "2026-12-03T09:50:00Z",
       "sutra": SUTRA, "question": "VaR by desk for the last 10 days vs limit", "versions": [{"version": 1}, {"version": 2}]}
SCHEMA = {"name": "var_by_desk", "title": "VaR by desk", "key": ["DESK"], "columns": [{"name": "DESK", "type": "string"}, {"name": "VAR", "type": "decimal", "masked": True}]}


def serve(backend, monkeypatch, calls, mine=(BOARD,), view=VIEW, view_error=None, tables=("var_by_desk",)):
    """The server with GenUI on: the boards the person owns (``mine``), everything else is 404 DRS-404 like the server's own answer."""
    async def send(method, path, ident=None, **kw):
        calls.append((method, path, kw.get("json"), kw.get("params"), ident))
        if path == "/genui/tables":
            return {"tables": [], "more": False}
        if path == "/genui/boards" and method == "GET":
            return {"boards": [{k: v for k, v in GOT.items() if k not in ("sutra", "question", "versions")}], "count": 1}
        if path.startswith("/genui/boards/") and path.endswith("/version"):
            if path.split("/")[3] not in mine:
                raise BackendError(404, "DRS-404", "board not found")
            return {"version": 2}
        if path.startswith("/genui/boards/"):
            rest = path[len("/genui/boards/"):]
            bid, _, tail = rest.partition("/")
            if bid not in mine:
                raise BackendError(404, "DRS-404", "board not found")
            if tail == "view":
                if view_error:
                    raise view_error
                return view
            if method == "GET":
                return GOT
            if method == "PUT":
                return {**GOT, "version": 3, "kept": True}
            if method == "DELETE":
                return {"board": bid, "deleted": True}
        if path.startswith("/rdp/tables/") and path.endswith("/query"):
            return {"columns": [{"name": "DESK"}], "values": [["RATES"]], "total": 1}
        if path.startswith("/rdp/tables/"):
            name = path.rsplit("/", 1)[1]
            if name in tables:
                return SCHEMA
            raise BackendError(404, "rdp.table.unknown", f"no table '{name}'")
        return {"unread": 0} if path.endswith("/count") else {"items": []}
    monkeypatch.setattr(backend, "_send", send, raising=False)


@pytest.fixture(autouse=True)
def _fresh_switch(client):
    client.app.state.genui_switch = {}
    yield
    client.app.state.genui_switch = {}


def carried(page):
    return json.loads(html.unescape(page.text.split('id="genui-board-data" data-board="')[1].split('"')[0]))


def test_off_as_shipped_there_is_no_route_link_or_menu_item(client):
    for path in ("/genui/boards", f"/genui/boards/{BOARD}", f"/api/genui/boards/{BOARD}", f"/api/genui/boards/{BOARD}/version", f"/api/genui/boards/{BOARD}/raw"):
        assert client.get(path).status_code == 404, path
    assert client.delete(f"/api/genui/boards/{BOARD}").status_code == 404
    assert client.post(f"/api/genui/boards/{BOARD}/keep").status_code == 404
    assert "/genui/boards" not in client.get("/reports").text            # no My boards in any menu


def test_on_the_menu_offers_my_boards_and_the_list_opens(client, backend, monkeypatch):
    serve(backend, monkeypatch, [])
    assert 'href="/genui/boards"' in client.get("/reports").text
    page = client.get("/genui/boards")
    assert page.status_code == 200 and "data-genui-list" in page.text and f'data-genui-row="{BOARD}"' in page.text
    assert "desk-var" in page.text and "expires in 23 h" in page.text and "var_by_desk, limits" in page.text and f"/genui/boards/{BOARD}" in page.text


def test_the_page_carries_the_view_as_the_reader_the_banners_words_and_the_sutra(client, backend, monkeypatch):
    calls = []
    serve(backend, monkeypatch, calls)
    page = client.get(f"/genui/boards/{BOARD}")
    assert page.status_code == 200 and f'data-genui-board="{BOARD}"' in page.text
    assert "/static/js/drishti_genui-board.js" in page.text and "/static/css/drishti_generated.css" in page.text
    d = carried(page)
    assert d["view"] == VIEW and d["failure"] is None and d["sutra"] == SUTRA and d["question"] == GOT["question"]
    assert d["tables"] == ["var_by_desk", "limits"] and d["version"] == 2 and d["kept"] is False and d["expires"] == "expires in 23 h"
    assert d["when"].startswith("2026-12-03") and d["hash"] == "9f3ca71e0000"
    paths = [c[1] for c in calls if c[1].startswith("/genui/boards/")]
    assert paths == [f"/genui/boards/{BOARD}", f"/genui/boards/{BOARD}/view"]          # the server's summary, then its ViewModel for this reader
    assert len({id(c[4]) for c in calls if c[1].startswith("/genui/boards/")}) == 1 and calls[-1][4] is not None   # every call as the same signed-in person


def test_a_board_the_server_cannot_draw_still_opens_with_its_sutra(client, backend, monkeypatch):
    serve(backend, monkeypatch, [], view_error=BackendError(422, "RGK-111", "the table limits is not offered to you"))
    d = carried(client.get(f"/genui/boards/{BOARD}"))
    assert d["view"] is None and d["failure"]["code"] == "RGK-111" and d["sutra"] == SUTRA


def test_a_second_user_gets_not_found_exactly_as_for_a_board_that_never_was(client, backend, monkeypatch):
    serve(backend, monkeypatch, [], mine=())                                 # the server answers 404 DRS-404 for another user's board
    theirs = client.get(f"/genui/boards/{BOARD}")
    never = client.get(f"/genui/boards/{OTHER}")
    assert theirs.status_code == never.status_code == 404
    assert "desk-var" not in theirs.text and "VaR by desk" not in theirs.text and "9f3ca71e" not in theirs.text      # nothing of the board (the page's own address is echoed, as for any 404)
    assert theirs.text.replace(BOARD, "X") == never.text.replace(OTHER, "X")                                        # the same page: nothing says "exists but not yours"
    assert client.get("/genui/boards/not an id").status_code == 404 and client.get("/genui/boards/short").status_code == 404
    for path in (f"/api/genui/boards/{BOARD}", f"/api/genui/boards/{BOARD}/version", f"/api/genui/boards/{BOARD}/raw"):
        a, b = client.get(path), client.get(path.replace(BOARD, OTHER))
        assert a.status_code == b.status_code == 404 and a.json()["code"] == b.json()["code"] == "DRS-404", path
    assert client.delete(f"/api/genui/boards/{BOARD}").status_code == 404
    assert client.post(f"/api/genui/boards/{BOARD}/keep").status_code == 404


def test_the_version_is_all_the_live_update_asks(client, backend, monkeypatch):
    serve(backend, monkeypatch, [])
    got = client.get(f"/api/genui/boards/{BOARD}/version").json()
    assert got == {"id": BOARD, "version": 2}
    again = client.get(f"/api/genui/boards/{BOARD}").json()
    assert again["view"] == VIEW and again["version"] == 2 and again["sutra"] == SUTRA


def test_keep_publishes_the_same_sutra_with_keep_and_delete_reaches_the_server(client, backend, monkeypatch):
    calls = []
    serve(backend, monkeypatch, calls)
    k = client.post(f"/api/genui/boards/{BOARD}/keep")
    assert k.status_code == 200 and k.json() == {"id": BOARD, "version": 3, "kept": True}
    put = [c for c in calls if c[0] == "PUT"][0]
    assert put[1] == f"/genui/boards/{BOARD}" and put[2] == {"sutra": SUTRA, "question": GOT["question"], "keep": True}
    d = client.delete(f"/api/genui/boards/{BOARD}")
    assert d.status_code == 200 and d.json() == {"id": BOARD, "deleted": True} and ("DELETE", f"/genui/boards/{BOARD}") in [(c[0], c[1]) for c in calls]


def test_the_raw_data_is_each_tables_schema_as_the_person_and_a_refused_table_says_so(client, backend, monkeypatch):
    calls = []
    serve(backend, monkeypatch, calls)                                        # limits is not a table this reader may open: the server says 404
    got = client.get(f"/api/genui/boards/{BOARD}/raw").json()
    by = {t["table"]: t for t in got["tables"]}
    assert by["var_by_desk"]["spec"]["table"] == "var_by_desk" and [c["field"] for c in by["var_by_desk"]["spec"]["columns"]] == ["DESK", "VAR"]
    assert by["limits"] == {"table": "limits", "error": "not available to you"} and "spec" not in by["limits"]
    asked = [c for c in calls if c[1].startswith("/rdp/tables/")]
    assert [c[1] for c in asked] == ["/rdp/tables/var_by_desk", "/rdp/tables/limits"] and all(c[4] is not None for c in asked)


def test_the_grid_reads_raw_rows_through_the_kernels_rdp_route(client, backend, monkeypatch):
    serve(backend, monkeypatch, [])
    r = client.post("/api/rdp/tables/var_by_desk/query", json={"limit": 10})        # a kernel route: no module owns /api/rdp
    assert r.status_code == 200 and r.json()["values"] == [["RATES"]]


def test_the_banner_is_one_elements_component_and_nothing_here_draws_a_view():
    from pathlib import Path
    root = Path(__file__).resolve().parent.parent / "web"
    bundle = (root / "static/elements/drishti-insight/drishti_insight.js").read_text(encoding="utf-8")
    assert "class GeneratedBanner" in bundle and "Generated; not reviewed" in bundle and "Show Sutra" in bundle
    js = (root / "static/js/drishti_genui-board.js").read_text(encoding="utf-8")
    assert "GeneratedBanner" in js and "views_core.paint" in js and "CodeEditor" in js and "records.mount" in js and "innerHTML" not in js
    for t in ("board.html", "boards.html"):
        text = (root / "templates/genui" / t).read_text(encoding="utf-8")
        assert "<script>" not in text and "onclick=" not in text and "style=" not in text          # strict CSP: no inline script or style


def test_a_board_fires_no_event_and_host_run_stays_a_no_op():
    """GenUI gate L4: boards have no event route, so the wiring's raw-payload rule is out of reach of user-written Sutras."""
    from pathlib import Path
    js = (Path(__file__).resolve().parent.parent / "web/static/js/drishti_genui-board.js").read_text(encoding="utf-8")
    assert "D.hostOptions({})" in js and "actions" not in js.split("D.hostOptions(", 1)[1].split(")", 1)[0]   # no host action: run runs none
    for word in ("/events", "/fire", "fireEvent", "onEvent"):
        assert word not in js


def test_a_server_error_on_the_probe_does_not_switch_genui_off(client, backend, monkeypatch):
    """The server answered GET /genui/tables with a 500 (i9c QA: a table with no dataset): the routes exist, so the menu keeps My boards and the
    list opens; a 404 alone means off, and a 503 (unreachable) before any answer is no fact."""
    serve(backend, monkeypatch, [])
    inner = backend._send

    async def broken(method, path, ident=None, **kw):
        if path == "/genui/tables":
            raise BackendError(500, "DRS-5003", "/genui/tables: 500")
        return await inner(method, path, ident, **kw)
    monkeypatch.setattr(backend, "_send", broken, raising=False)
    client.app.state.genui_switch = {}
    assert 'href="/genui/boards"' in client.get("/reports").text
    assert client.get("/genui/boards").status_code == 200
    assert all(v[1] for v in client.app.state.genui_switch.values())     # kept as on for a TTL, then asked again


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
