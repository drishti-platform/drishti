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

"""The Ask entry, Keep and Save as Sutra on the console (routes/genui_routes.py, core/genui.py, core/search.py; GenUI design 4.1, 4.2, D4 = B, D9, D11, D13): the
command bar offers ``ask <question>`` only while the server answers ``GET /genui/ask`` (GenUI and the model on): when either is off there is no ``ask`` row, no
hint, no page, no route; ``/go`` does not treat the words as a command. The page asks the server as the person and passes on each outcome (published and
fallback open the board in place; declined, ask, refused and switched-off carry the server's words); Save as Sutra is the server's proposal with evidence, answered
202, never a save; a second person cannot open the board. The browser behaviour is in test_genui_ask_browser.py (unrun until the drill)."""
import html
import json
from pathlib import Path

import pytest

from core.backend import BackendError

BOARD = "k3J9xQmZ2vLw8RaT5uYbNc"
OTHER = "aaaaaaaaaaaaaaaaaaaaaa"
SUTRA = "rachana: 1.2\nsutra: desk-var\nversion: 1\ndoc:\n  summary: s\n  description: d\n"
GOT = {"board": BOARD, "version": 1, "kept": False, "name": "desk-var", "fragments": [], "tables": ["var_by_desk"], "sutra_hash": "9f3ca71e0000", "expires_minutes": 1400,
       "updated_at": "2026-12-03T09:50:00Z", "sutra": SUTRA, "question": "VaR by desk", "versions": [{"version": 1}]}
VIEW = {"title": {"pill": "Board", "id": "desk-var"}, "panels": [], "layout": {}}
QUESTION = "VaR by desk for the last 10 days vs limit"


def serve(backend, monkeypatch, calls, ask_on=True, answer=None, author=True):
    """The server with GenUI on and, when ``ask_on``, the model on (``GET /genui/ask`` answers; with it off the route is absent: 404)."""
    answer = answer or {"outcome": "published", "message": "Here is the view.", "rounds": 3, "checks": 1, "board": BOARD, "version": 1, "url": "https://server/genui/boards/" + BOARD}

    async def send(method, path, ident=None, **kw):
        calls.append((method, path, kw.get("json"), ident))
        if path == "/genui/tables":
            return {"tables": [], "more": False}
        if path == "/genui/ask" and method == "GET":
            if not ask_on:
                raise BackendError(404, "DRS-404", "not found")
            return {"available": True, "max_question": 400}
        if path == "/genui/ask" and method == "POST":
            if not ask_on:
                raise BackendError(404, "DRS-404", "not found")
            return answer
        if path.startswith("/genui/boards/"):
            bid, _, tail = path[len("/genui/boards/"):].partition("/")
            if bid != BOARD:
                raise BackendError(404, "DRS-404", "board not found")
            if tail == "save":
                if not author:
                    raise BackendError(403, "DRS-4003", "ana is not a Sutra author")
                return {"proposal": {"id": "P-7", "name": "desk-var", "version": 1, "status": "pending"}, "board": bid}
            if tail == "view":
                return VIEW
            if tail == "version":
                return {"version": 1}
            return GOT
        return {"unread": 0} if path.endswith("/count") else {"items": []}
    monkeypatch.setattr(backend, "_send", send, raising=False)


@pytest.fixture(autouse=True)
def _fresh_switch(client):
    client.app.state.genui_switch = {}
    client.app.state.genui_ask_switch = {}
    yield
    client.app.state.genui_switch = {}
    client.app.state.genui_ask_switch = {}


def bar(client, q):
    return client.get("/api/search", params={"in": "command", "q": q}).json()["items"]


def test_ask_available_the_bar_offers_one_ask_row_that_opens_the_view(client, backend, monkeypatch):
    serve(backend, monkeypatch, [])
    client.get("/reports")                                                    # any signed-in page: the console learns the switch
    rows = bar(client, "ask " + QUESTION)
    assert rows and rows[0]["mnemonic"] == "ASK" and rows[0]["href"].startswith("/genui/ask?q=") and "limit" in rows[0]["href"]
    assert bar(client, "ask")[0]["complete"] == "ask"                         # the bare word: the hint to finish
    r = client.get("/go", params={"q": "ask " + QUESTION + " <GO>"}, follow_redirects=False)
    assert r.status_code == 303 and r.headers["location"].startswith("/genui/ask?q=VaR")


@pytest.mark.parametrize("ask_on", [False])
def test_ask_off_the_bar_offers_nothing_and_there_is_no_page_or_route(client, backend, monkeypatch, ask_on):
    serve(backend, monkeypatch, [], ask_on=ask_on)                            # GenUI on (My boards exists), the model off: no Ask
    client.get("/reports")
    assert all(s.get("mnemonic") != "ASK" and "genui/ask" not in json.dumps(s) for s in bar(client, "ask " + QUESTION))
    assert all(s.get("mnemonic") != "ASK" for s in bar(client, "ask"))
    assert client.get("/genui/ask", params={"q": QUESTION}).status_code == 404
    assert client.post("/api/genui/ask", json={"question": QUESTION}).status_code == 404
    r = client.get("/go", params={"q": "ask hello"}, follow_redirects=False)
    assert "/genui/ask" not in r.headers.get("location", "")


def test_genui_off_as_shipped_there_is_no_ask_at_all(client):
    assert client.get("/genui/ask", params={"q": QUESTION}).status_code == 404
    assert client.post("/api/genui/ask", json={"question": QUESTION}).status_code == 404
    assert all(s.get("mnemonic") != "ASK" for s in bar(client, "ask hello"))


def test_the_ask_page_carries_the_question_and_only_the_page_script(client, backend, monkeypatch):
    serve(backend, monkeypatch, [])
    page = client.get("/genui/ask", params={"q": "  VaR   by desk  <b>x</b>"})
    assert page.status_code == 200 and 'data-genui-ask="VaR by desk &lt;b&gt;x&lt;/b&gt;"' in page.text and "<b>x</b>" not in page.text   # text, never markup
    assert "/static/js/drishti_genui-ask.js" in page.text
    assert "data-genui-empty" in client.get("/genui/ask").text                # no question: how to ask
    assert "data-genui-ask=\"" in client.get("/genui/ask", params={"q": "x" * 900}).text and len(html.unescape(client.get("/genui/ask", params={"q": "x" * 900}).text.split('data-genui-ask="')[1].split('"')[0])) == 400


def test_a_published_answer_is_the_boards_console_address_never_the_servers(client, backend, monkeypatch):
    calls = []
    serve(backend, monkeypatch, calls)
    r = client.post("/api/genui/ask", json={"question": QUESTION})
    assert r.status_code == 200 and r.json() == {"outcome": "published", "message": "Here is the view.", "rounds": 3, "checks": 1, "board": BOARD, "url": f"/genui/boards/{BOARD}"}
    asked = [c for c in calls if c[0] == "POST" and c[1] == "/genui/ask"]
    assert asked[0][2] == {"question": QUESTION} and asked[0][3] is not None   # as the signed-in person
    assert client.post("/api/genui/ask", json={"question": ""}).status_code == 400
    assert client.post("/api/genui/ask", json={"question": "x" * 401}).status_code == 400


@pytest.mark.parametrize("outcome,message", [("declined", "I can't show that from the data available to you."), ("ask", "Which desk table do you mean: var_by_desk or limit_use?"),
                                              ("refused", "Today's cost cap is reached."), ("switched-off", "Ask is switched off on this server: no model is configured.")])
def test_every_other_outcome_carries_the_servers_words(client, backend, monkeypatch, outcome, message):
    serve(backend, monkeypatch, [], answer={"outcome": outcome, "message": message, "rounds": 2, "checks": 0})
    got = client.post("/api/genui/ask", json={"question": QUESTION}).json()
    assert got["outcome"] == outcome and got["message"] == message and got["board"] == "" and got["url"] == ""


def test_fallback_is_a_board_and_an_unknown_ending_is_a_decline(client, backend, monkeypatch):
    serve(backend, monkeypatch, [], answer={"outcome": "fallback", "message": "A plain table.", "board": BOARD})
    got = client.post("/api/genui/ask", json={"question": QUESTION}).json()
    assert got["outcome"] == "fallback" and got["url"] == f"/genui/boards/{BOARD}"
    serve(backend, monkeypatch, [], answer={"outcome": "<script>", "message": "raw"})
    assert client.post("/api/genui/ask", json={"question": QUESTION}).json()["outcome"] == "declined"
    serve(backend, monkeypatch, [], answer={"outcome": "published", "message": "x", "board": "not an id"})        # a board that is not one: never opened
    assert client.post("/api/genui/ask", json={"question": QUESTION}).json()["url"] == ""


def test_a_server_refusal_is_passed_on_in_its_words(client, backend, monkeypatch):
    async def send(method, path, ident=None, **kw):
        if path == "/genui/ask" and method == "GET" or path == "/genui/tables":
            return {"available": True}
        raise BackendError(429, "DRS-429", "too many questions: wait a minute")
    monkeypatch.setattr(backend, "_send", send, raising=False)
    r = client.post("/api/genui/ask", json={"question": QUESTION})
    assert r.status_code == 429 and "wait a minute" in r.json()["detail"]


def test_the_board_page_offers_save_and_keep_still_reaches_the_server(client, backend, monkeypatch):
    calls = []
    serve(backend, monkeypatch, calls)
    page = client.get(f"/genui/boards/{BOARD}")
    d = json.loads(html.unescape(page.text.split('id="genui-board-data" data-board="')[1].split('"')[0]))
    assert d["save"] is True and d["question"] == "VaR by desk"
    async def keep(method, path, ident=None, **kw):
        calls.append((method, path, kw.get("json"), ident))
        return {**GOT, "version": 2, "kept": True} if method == "PUT" else GOT if path == f"/genui/boards/{BOARD}" else {"tables": []}
    monkeypatch.setattr(backend, "_send", keep, raising=False)
    k = client.post(f"/api/genui/boards/{BOARD}/keep")
    assert k.status_code == 200 and k.json()["kept"] is True


def test_save_as_sutra_proposes_through_the_server_and_nothing_goes_live(client, backend, monkeypatch):
    calls = []
    serve(backend, monkeypatch, calls)
    r = client.post(f"/api/genui/boards/{BOARD}/save", json={"note": "for the desk heads"})
    assert r.status_code == 202 and r.json() == {"id": BOARD, "proposal": "P-7", "name": "desk-var", "version": 1, "status": "pending", "approvals": "/approvals"}
    sent = [c for c in calls if c[1] == f"/genui/boards/{BOARD}/save"]
    assert len(sent) == 1 and sent[0][0] == "POST" and sent[0][2] == {"note": "for the desk heads"} and sent[0][3] is not None
    assert not [c for c in calls if c[0] == "PUT" or c[1].startswith("/sutras")]          # the console writes no Sutra: the server's proposal is the one way


def test_save_by_someone_without_the_author_right_says_so(client, backend, monkeypatch):
    serve(backend, monkeypatch, [], author=False)
    r = client.post(f"/api/genui/boards/{BOARD}/save")
    assert r.status_code == 403 and "not a Sutra author" in r.json()["detail"]


def test_a_second_user_cannot_open_or_save_the_board(client, backend, monkeypatch):
    serve(backend, monkeypatch, [])                                            # the server answers 404 DRS-404 for anyone else's board
    assert client.get(f"/genui/boards/{OTHER}").status_code == 404
    r = client.post(f"/api/genui/boards/{OTHER}/save")
    assert r.status_code == 404 and r.json()["code"] == "DRS-404"
    assert client.post("/api/genui/boards/short/save").status_code == 404


def test_the_banner_offers_save_and_the_ask_script_is_text_only():
    root = Path(__file__).resolve().parent.parent / "web"
    bundle = (root / "static/elements/drishti-insight/drishti_insight.js").read_text(encoding="utf-8")
    assert "Save as Sutra" in bundle and "Proposed" in bundle
    js = (root / "static/js/drishti_genui-ask.js").read_text(encoding="utf-8")
    assert "innerHTML" not in js and "location.replace" in js and "textContent" in js
    text = (root / "templates/genui/ask.html").read_text(encoding="utf-8")
    assert "<script>" not in text and "onclick=" not in text and "style=" not in text


# ---- the GenUI gate (i9c): M8 and M9 ----------------------------------------------------------------------------------------

def test_one_persons_401_or_403_is_not_kept_as_the_servers_answer(client, backend, monkeypatch):
    for status in (401, 403):
        async def send(method, path, ident=None, **kw):
            if path == "/genui/tables":
                return {"tables": []}
            raise BackendError(status, "DRS-4001", "this person's session lapsed")
        monkeypatch.setattr(backend, "_send", send, raising=False)
        client.app.state.genui_ask_switch = {}
        assert all(s.get("mnemonic") != "ASK" for s in bar(client, "ask hello"))          # not offered to this person ...
        assert client.app.state.genui_ask_switch == {}                                    # ... and nothing about the server was kept for everyone
        assert client.post("/api/genui/ask", json={"question": QUESTION}).status_code == 404
        assert client.app.state.genui_ask_switch == {}
    async def tables_401(method, path, ident=None, **kw):
        raise BackendError(401, "DRS-4001", "this person's session lapsed")
    monkeypatch.setattr(backend, "_send", tables_401, raising=False)
    client.app.state.genui_switch = {}
    client.get("/genui/ask", params={"q": QUESTION})
    assert client.app.state.genui_switch == {}


def test_a_link_never_spends_a_model_call_it_shows_the_question_and_an_ask_button(client, backend, monkeypatch):
    calls = []
    serve(backend, monkeypatch, calls)
    page = client.get("/genui/ask", params={"q": QUESTION})
    assert page.status_code == 200 and "data-genui-go" in page.text and "data-genui-auto" not in page.text
    r = client.get("/go", params={"q": "ask " + QUESTION}, follow_redirects=False)
    assert r.status_code == 303 and r.headers["location"].startswith("/genui/ask?q=")
    assert not [c for c in calls if c[0] == "POST"], "no GET may ask the server's model"


def test_the_command_bars_post_opens_the_ask_page_already_running(client, backend, monkeypatch):
    serve(backend, monkeypatch, [])
    page = client.post("/genui/ask", data={"question": "  " + QUESTION + "  "})
    assert page.status_code == 200 and 'data-genui-auto="1"' in page.text and html.escape(QUESTION) in page.text.replace("&#x27;", "'")
    assert "data-genui-go" not in page.text
    assert client.post("/genui/ask", data={"question": ""}).status_code in (200, 303)


def test_a_post_with_ask_off_falls_back_to_the_command_line(client, backend, monkeypatch):
    serve(backend, monkeypatch, [], ask_on=False)
    r = client.post("/genui/ask", data={"question": QUESTION}, follow_redirects=False)
    assert r.status_code == 303 and r.headers["location"].startswith("/go?q=")


def test_the_scripts_ask_only_on_a_gesture():
    root = Path(__file__).resolve().parent.parent / "web"
    ask = (root / "static/js/drishti_genui-ask.js").read_text(encoding="utf-8")
    assert "data-genui-auto" in ask and "data-genui-go" in ask and "addEventListener('click'" in ask
    command = (root / "static/js/drishti_command.js").read_text(encoding="utf-8")
    assert "/genui/ask" in command and "method = 'post'" in command


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
