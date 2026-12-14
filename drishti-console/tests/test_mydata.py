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
"""My data and the Add data drawer (docs/guides/DATA_GUIDE.md "Declared tables"; routes/mydata_routes.py, static/js/drishti_adddata.js, drishti_mydata.js; i10b u1): the page is a
shell the script fills; the same-origin pass-through reaches the server's preview endpoints and nothing else, as the signed-in person, with the query a call may carry;
the server's refusals come back in its words; the drawer has its four steps built from Elements; the page is in the sitemap and every sheet obeys the tokens."""
import re
from pathlib import Path

import pytest

from core.backend import BackendError

WEB = Path(__file__).resolve().parent.parent / "web"


class Server:
    """The server's declared-table endpoints as the console reaches them: records each call, answers canned words."""

    def __init__(self, backend, monkeypatch):
        self.calls = []
        self.streamed = []
        self.refuse = None
        orig = backend._send

        async def send(method, path, ident=None, **kw):
            if path.startswith(("/sources", "/tables/external", "/uploads")):
                self.calls.append((method, path, kw.get("params"), kw.get("json")))
                if method == "POST" and path == "/uploads":
                    self.streamed.append(b"".join([c async for c in kw["content"]]))             # the body arrives as chunks, never as one buffer
                    return {"name": kw["params"]["file"], "root": "personal", "path": kw["params"]["file"]}
                if self.refuse:
                    raise BackendError(*self.refuse)
                return {"roots": [{"name": "files", "description": "Reference files"}]} if path == "/sources/roots" else {"ok": path}
            return await orig(method, path, ident, **kw)

        monkeypatch.setattr(backend, "_send", send)


@pytest.fixture()
def server(backend, monkeypatch):
    return Server(backend, monkeypatch)


def test_the_page_is_a_shell_with_the_list_the_add_button_and_both_scripts(client):
    r = client.get("/data/mine")
    assert r.status_code == 200 and "<title>My data" in r.text
    for hook in ("data-mydata", "data-add-data", "data-tables", "data-rows", "data-msg"):
        assert hook in r.text, hook
    assert re.findall(r"/static/js/drishti_([a-z-]+)\.js", r.text)[-2:] == ["adddata", "mydata"] and "/static/css/drishti_adddata.css" in r.text
    assert 'role="status"' in r.text and "<style" not in r.text and " onclick=" not in r.text        # the strict policy: no inline script or style or handler


def test_the_page_is_in_the_sitemap_next_to_export_data(client):
    page = client.get("/data/mine").text
    assert 'href="/data/mine"' in page and ">My data<" in page


@pytest.mark.parametrize("method, path, to", [
    ("GET", "roots", "/sources/roots"), ("POST", "inspect", "/sources/inspect"), ("GET", "tables", "/tables/external"), ("POST", "tables", "/tables/external"),
    ("GET", "tables/sales/preview", "/tables/external/sales/preview"), ("POST", "tables/sales/refresh", "/tables/external/sales/refresh"),
    ("DELETE", "tables/sales", "/tables/external/sales")])
def test_the_pass_through_reaches_the_servers_declared_table_endpoints(client, server, method, path, to):
    r = client.request(method, "/data/mine/api/" + path, json={"root": "files", "path": "sales.csv"} if method == "POST" and not path.endswith("refresh") else None)
    assert r.status_code == 200 and server.calls[-1][0] == method and server.calls[-1][1] == to
    assert r.headers["cache-control"] == "no-store"


def test_a_call_carries_only_the_query_it_may_and_the_body_it_was_given(client, server):
    client.post("/data/mine/api/tables/sales/refresh", params={"scope": "shared", "accept": "true", "evil": "1"})
    assert server.calls[-1][2] == {"scope": "shared", "accept": "true"}
    body = {"name": "sales", "root": "files", "path": "sales.csv", "scope": "personal", "types": {"qty": "string"}, "replace": False}
    client.post("/data/mine/api/tables", json=body)
    assert server.calls[-1][3] == body


def test_a_file_from_the_persons_computer_is_streamed_on_to_their_upload_space(client, server):
    r = client.post("/data/mine/api/uploads?file=sales%20Q3.csv", content=b"desk,qty\nA,1\n", headers={"Content-Type": "application/octet-stream"})
    assert r.status_code == 200 and r.json()["root"] == "personal" and r.headers["cache-control"] == "no-store"
    assert server.calls[-1][:3] == ("POST", "/uploads", {"file": "sales Q3.csv"}) and server.streamed == [b"desk,qty\nA,1\n"]
    assert client.post("/data/mine/api/uploads?file=a.csv", json={"a": 1}).status_code == 415                      # not as a form or JSON: raw bytes only
    for bad in ("", "a/b.csv", "..%2Fx.csv", "a%5Cb.csv"):
        assert client.post("/data/mine/api/uploads?file=" + bad, content=b"x", headers={"Content-Type": "application/octet-stream"}).status_code == 400, bad
    assert len(server.streamed) == 1


def test_the_list_and_the_delete_of_uploads_pass_through_and_nothing_else_does(client, server):
    assert client.get("/data/mine/api/uploads").status_code == 200 and server.calls[-1][:2] == ("GET", "/uploads")
    assert client.delete("/data/mine/api/uploads/sales%20Q3.csv", params={"force": "true", "evil": "1"}).status_code == 200
    assert server.calls[-1][:3] == ("DELETE", "/uploads/sales%20Q3.csv", {"force": "true"})
    for method, path in (("DELETE", "uploads"), ("GET", "uploads/a.csv"), ("POST", "uploads/a.csv"), ("DELETE", "uploads/a/b.csv")):
        n = len(server.calls)
        assert client.request(method, "/data/mine/api/" + path).status_code in (404, 405) and len(server.calls) == n


@pytest.mark.parametrize("method, path", [
    ("GET", "admin/roots"), ("POST", "roots"), ("GET", "tables/sales/refresh"), ("DELETE", "tables"), ("GET", "tables/../x"), ("GET", "tables/a b/preview"),
    ("POST", "tables/sales/drop"), ("GET", "tables/sales/preview/extra"), ("GET", "tables/.hidden/preview")])
def test_any_other_call_is_a_404_and_reaches_no_server(client, server, method, path):
    r = client.request(method, "/data/mine/api/" + path)
    assert r.status_code == 404 and not server.calls


def test_the_servers_refusal_comes_back_in_its_words_with_its_status(client, server):
    server.refuse = (403, "DRS-4030", "you may not declare tables under the root 'files'")
    r = client.post("/data/mine/api/inspect", json={"root": "files", "path": "a.csv"})
    assert r.status_code == 403 and r.json() == {"code": "DRS-4030", "detail": "you may not declare tables under the root 'files'"}
    assert client.post("/data/mine/api/tables", content=b"{not json", headers={"content-type": "application/json"}).status_code in (400, 422)


def test_the_drawer_is_one_component_of_four_steps_built_from_elements():
    js = (WEB / "static" / "js" / "drishti_adddata.js").read_text(encoding="utf-8")
    assert js.count("function build()") == 1 and "D.addData = " in js
    for step in ("source", "types", "name", "done"):
        assert f"'{step}'" in js
    for word in ("openDrawer", "selectElement", "I.button(", "ButtonGroup"):
        assert word in js, word
    assert "/data/mine/api/" in js and "/api/v1" not in js and "<script" not in js and "innerHTML" not in js        # only the pass-through; text, never markup


def test_the_shared_choice_is_offered_to_an_administrator_only():
    js = (WEB / "static" / "js" / "drishti_adddata.js").read_text(encoding="utf-8")
    assert "if (state.admin) { buttons.push(" in js and "Personal (only you)" in js
    assert "personal" in js.split("var buttons")[1].split("mode: 'single'")[1][:40]               # personal is the default


def test_the_drawer_is_a_full_screen_sheet_on_a_phone_and_keeps_focus_visible():
    css = (WEB / "static" / "css" / "drishti_adddata.css").read_text(encoding="utf-8")
    assert re.search(r"@media \(max-width: 640px\)\s*\{\s*\.ad \{ width: 100vw", css) and ":focus-visible" in css
    assert not re.search(r"#[0-9a-fA-F]{3,8}\b|rgba?\(", css)                                       # every colour is a token, so Simple and Simple dark both draw it


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
