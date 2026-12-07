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

"""The module model in the console (routes/module_word_routes.py, core/module_pending.py, the switcher, My modules, Admin -> Modules tabs and the Shell's
first run): the word MODULE and where each answer goes, ON and OFF sent to the server (MM11), My modules over the server's
``mine``, the command catalogue, the landing addresses (``/home/<id>``, ``/view/<kind>``), the Admin tabs with the honest unavailable parts, and the
module events of the audit log. A stand-in server answers; the server's own rules are ModuleWordControllerTest and ModuleWordTest (Java)."""
import json
from urllib.parse import quote, unquote

import pytest
from conftest import BackendError

from core import edition, module_pending

MINE = {"modules": [{"id": "geography", "title": "Geography", "domain": "geography", "landing": "/home/geography"}], "off": [], "lenses": [],
        "mine": [{"id": "geography", "title": "Geography", "about": "Countries and cities", "family": "cross-domain", "landing": "/home/geography",
                  "active": True, "pinned": False, "requires": []},
                 {"id": "energy", "title": "Energy markets", "about": "", "family": "energy", "landing": "/home/energy", "active": False, "pinned": False,
                  "requires": ["geography"]}],
        "selfService": True}


def _word(backend, monkeypatch, answer):
    seen = []

    async def module_word(text, ident=None):
        seen.append(text)
        if isinstance(answer, Exception):
            raise answer
        return answer
    monkeypatch.setattr(backend, "module_word", module_word, raising=False)
    return seen


def _go(client, text):
    r = client.get("/go", params={"q": text + " <GO>"}, follow_redirects=False)
    assert r.status_code == 303, r.text
    return unquote(r.headers["location"])


def test_the_console_knows_the_word_and_its_page():
    assert "MODULE" in edition.WORDS and edition.WORD_PATHS["MODULE"] == ("/modules",)


def test_the_word_alone_opens_my_modules(client, backend, monkeypatch):
    seen = _word(backend, monkeypatch, {"kind": "mine", "address": "/modules", "text": "My modules", "data": ["geography"], "bar": False})
    assert _go(client, "MODULE") == "/modules"
    assert _go(client, "module") == "/modules"
    assert seen == ["MODULE", "module"]


def test_a_module_opens_its_landing_or_my_modules_marked_when_it_is_not_in_your_drishti(client, backend, monkeypatch):
    _word(backend, monkeypatch, {"kind": "landing", "module": "geography", "address": "/home/geography", "text": "Geography", "bar": False})
    assert _go(client, "MODULE geography") == "/home/geography"
    _word(backend, monkeypatch, {"kind": "landing", "module": "energy", "address": "/home/energy", "text": "Energy", "bar": True})
    assert _go(client, "MODULE energy") == "/modules?open=energy"
    _word(backend, monkeypatch, {"kind": "landing", "module": "noland", "address": None, "text": "No landing", "bar": False})
    assert _go(client, "MODULE noland") == "/modules?open=noland"


def test_the_commands_go_to_the_catalogue_page(client, backend, monkeypatch):
    _word(backend, monkeypatch, {"kind": "commands", "module": "geography", "address": None, "text": "Geography: commands", "data": {}, "bar": False})
    assert _go(client, "MODULE geography COMMANDS") == "/modules/geography/commands"


def test_one_refusal_sentence_is_said_on_the_command_line(client, backend, monkeypatch):
    _word(backend, monkeypatch, {"kind": "refused", "module": "x", "address": None, "text": 'There is no module "x" for you', "bar": False})
    assert _go(client, "MODULE x") == '/t?error=There is no module "x" for you'


@pytest.mark.parametrize("typed", ["MODULE geography ON", "module geography off"])
def test_on_and_off_go_to_the_server_and_come_back_to_my_modules_with_its_sentence(client, backend, monkeypatch, typed):
    seen = _word(backend, monkeypatch, {"kind": "changed", "module": "geography", "address": None, "text": "Geography is out of your Drishti", "data": ["geography"], "bar": False})
    where = _go(client, typed)
    assert where == "/modules?said=Geography is out of your Drishti"
    assert seen == [typed]


def test_the_switch_puts_the_persons_own_activation_to_the_server(client, backend, monkeypatch):
    sent = []

    async def switch(module, active, ident=None):
        sent.append((module, active))
        return {"mine": MINE["mine"], "text": "Energy markets is now in your Drishti", "changed": [module]}
    monkeypatch.setattr(backend, "module_switch", switch, raising=False)
    h = {"Origin": "http://testserver"}
    r = client.put("/api/modules/mine/energy", json={"active": True}, headers=h)
    assert r.status_code == 200 and r.json()["text"].endswith("in your Drishti") and sent == [("energy", True)]

    async def refused(module, active, ident=None):
        raise BackendError(400, "DRS-5001", "Geography is part of this application and stays on")
    monkeypatch.setattr(backend, "module_switch", refused, raising=False)
    no = client.put("/api/modules/mine/geography", json={"active": False}, headers=h)
    assert no.status_code == 400 and "stays on" in no.json()["detail"]


def test_a_server_without_the_word_says_so(client, backend, monkeypatch):
    _word(backend, monkeypatch, BackendError(404, "DRS-4040", "not found"))
    assert "does not know the module word" in _go(client, "MODULE")


def test_my_modules_page_carries_the_servers_mine_and_the_switches_are_on(client, backend, monkeypatch):
    async def mine(ident=None):
        return MINE
    monkeypatch.setattr(backend, "modules_mine", mine, raising=False)
    page = client.get("/modules?open=energy").text
    assert "data-my-modules" in page and 'data-state="ready"' in page and 'data-focus="energy"' in page
    assert "data-switch-note" not in page and "Not available on this server yet" not in page
    assert "Geography is out of your Drishti" in client.get("/modules?said=Geography is out of your Drishti").text
    mounted = json.loads(page.split('data-mine="', 1)[1].split('"', 1)[0].replace("&#34;", '"').replace("&amp;", "&"))
    assert [m["id"] for m in mounted] == ["geography", "energy"]
    assert "drishti_modules.js" in page and "drishti_modules-page.js" in page


def test_my_modules_says_so_when_the_server_does_not_publish_mine(client, backend):
    page = client.get("/modules").text            # the stand-in answers {"items": []}: a server before the module model
    assert 'data-state="unavailable"' in page


def test_the_switcher_is_in_the_bar_and_asks_for_the_modules_when_it_opens(client, backend, monkeypatch):
    page = client.get("/t").text
    assert "data-module-switcher" in page and "drishti_module-switcher.js" in page
    lenses = json.loads(page.split('data-lenses="', 1)[1].split('"', 1)[0].replace("&#34;", '"'))
    assert isinstance(lenses, list)

    async def mine(ident=None):
        return MINE
    monkeypatch.setattr(backend, "modules_mine", mine, raising=False)
    got = client.get("/api/modules/mine")
    assert got.status_code == 200 and [m["id"] for m in got.json()["mine"]] == ["geography", "energy"] and got.json()["selfService"] is True
    async def old(ident=None):
        return {"items": []}
    monkeypatch.setattr(backend, "modules_mine", old, raising=False)
    gone = client.get("/api/modules/mine")
    assert gone.status_code == 404 and "not available on this server yet" in gone.json()["detail"]


def test_the_json_word_passes_on_and_off_and_the_rest(client, backend, monkeypatch):
    seen = _word(backend, monkeypatch, {"kind": "mine", "text": "My modules", "address": "/modules", "data": [], "bar": False})
    h = {"Origin": "http://testserver"}
    r = client.post("/api/modules/word", json={"text": "MODULE geography ON"}, headers=h)
    assert r.status_code == 200 and seen == ["MODULE geography ON"]
    seen.clear()
    ok = client.post("/api/modules/word", json={"text": "MODULE"}, headers=h)
    assert ok.status_code == 200 and ok.json()["kind"] == "mine" and seen == ["MODULE"]


def test_the_command_catalogue_page_lists_each_section(client, backend, monkeypatch):
    async def commands(module, ident=None):
        return {"module": module, "title": "Geography", "functions": [{"word": "GEOC", "example": "GEOC CA"}], "cli": [], "api": [{"path": "/api/v1/geography"}]}
    monkeypatch.setattr(backend, "module_commands", commands, raising=False)
    page = client.get("/modules/geography/commands").text
    assert 'data-module-commands="geography"' in page and 'data-commands-section="functions"' in page and "GEOC CA" in page
    assert page.count("data-commands-section=") == 3


def test_a_catalogue_of_a_module_you_may_not_use_is_the_not_found_page(client, backend, monkeypatch):
    async def commands(module, ident=None):
        raise BackendError(404, "DRS-1025", 'There is no module "x" for you')
    monkeypatch.setattr(backend, "module_commands", commands, raising=False)
    assert client.get("/modules/x/commands").status_code == 404


def test_a_sutra_landing_goes_to_the_kinds_word(client, backend):
    r = client.get("/view/trade", follow_redirects=False)
    assert r.status_code == 303 and r.headers["location"] == "/go?q=TRD"
    nope = client.get("/view/nothing", follow_redirects=False)
    assert unquote(nope.headers["location"]) == '/t?error=There is no page for "nothing" here'


def test_a_home_landing_asks_the_server_for_that_home(client, backend, monkeypatch):
    asked = []
    real = backend._send

    async def send(method, path, ident=None, **kw):
        if path == "/homes/view":
            asked.append(kw.get("params"))
            return {"home": "geography", "title": "Geography", "view": {}}
        return await real(method, path, ident, **kw)
    monkeypatch.setattr(backend, "_send", send)
    r = client.get("/home/geography")
    assert r.status_code == 200 and asked == [{"home": "geography"}]


def test_admin_modules_has_four_tabs_and_says_what_is_not_built(client):
    page = client.get("/admin/modules").text
    for tab, label in (("installed", "Installed"), ("available", "Available"), ("access", "Access"), ("activity", "Activity")):
        assert f'data-tab-panel="{tab}" data-tab-label="{label}"' in page, tab
    assert page.count("data-pending=") == 2 and 'data-pending-state="unavailable"' in page
    assert "GET /api/v1/admin/modules/available" in page and "GET /api/v1/admin/modules/access" in page
    assert "data-nodestrip" in page and "drishti_modules.js" in page


def test_admin_modules_draws_the_available_and_access_tabs_when_the_server_answers(client, backend, monkeypatch):
    import server_answers
    real = backend.admin

    async def admin(method, path, ident, body=None, **params):
        if path == "/modules/available":
            return {"available": [{"id": "retail", "title": "Retail sales", "about": "Sales", "family": "retail", "version": "0.1.0", "origin": "first-party",
                                   "requires": ["geography"], "dataSources": ["synthetic"], "landing": "home:retail"}]}
        if path == "/modules/access":
            return {"roles": ["analyst", "contractor"], "modules": [{"id": "geography", "policy": "on", "entitled": ["analyst"], "denied": ["contractor"]}]}
        return await real(method, path, ident, body, **params)
    monkeypatch.setattr(backend, "admin", admin)
    page = client.get("/admin/modules").text
    assert 'data-available="retail"' in page and "geography" in page.split('data-available="retail"', 1)[1].split("</tr>")[0]
    row = page.split('data-access="geography"', 1)[1].split("</tr>")[0]
    assert 'data-role="analyst" data-state="granted"' in row and 'data-role="contractor" data-state="denied"' in row
    assert "data-pending=" not in page


def test_the_activity_tab_lists_only_module_events(client, backend, monkeypatch):
    real = backend.admin

    async def admin(method, path, ident, body=None, **params):
        if path == "/audit":
            return [{"at": "2026-12-06T15:00:00Z", "actor": "ash", "action": "module-switch", "subject": "module/banking", "detail": "off | testing | switch ledger"},
                    {"at": "2026-12-06T14:00:00Z", "actor": "ash", "action": "login", "subject": "ash", "detail": ""}]
        return await real(method, path, ident, body, **params)
    monkeypatch.setattr(backend, "admin", admin)
    page = client.get("/admin/modules?tab=activity").text
    table = page.split("data-activity-table", 1)[1].split("</table>")[0]
    assert "module-switch" in table and "banking" in table and "login" not in table
    assert 'data-active="activity"' in page


def test_the_drawers_switch_goes_to_the_server_with_its_reason_and_only_for_administrators(client, backend, monkeypatch):
    sent = []
    real = backend.admin

    async def admin(method, path, ident, body=None, **params):
        if path == "/modules" and method == "POST":
            sent.append(body)
            return {"id": body["module"], "enabled": body["enabled"], "on": body["enabled"], "switchSource": "switch ledger"}
        return await real(method, path, ident, body, **params)
    monkeypatch.setattr(backend, "admin", admin)
    h = {"Origin": "http://testserver"}
    r = client.post("/admin/api/modules/switch", json={"module": "trading", "enabled": False, "reason": "moves"}, headers=h)
    assert r.status_code == 200 and sent == [{"module": "trading", "enabled": False, "reason": "moves"}] and r.json()["on"] is False


def test_the_setup_page_says_place_is_real_and_the_rest_waits(client):
    page = client.get("/admin/modules/setup").text
    assert 'data-modules-setup' in page and "Step 1: place modules" in page
    steps = json.loads(page.split('data-steps="', 1)[1].split('"', 1)[0].replace("&#34;", '"'))
    assert [(s["id"], s["state"]) for s in steps] == [("place", "done"), ("add", "unavailable"), ("grant", "unavailable"), ("check", "unavailable")]
    assert page.count('data-pending-state="unavailable"') == 3


def test_the_empty_home_carries_the_first_run_only_when_no_module_is_there(client, backend, monkeypatch):
    async def empty(ident=None):
        return {"modules": [], "off": [], "lenses": [], "mine": [], "selfService": True}
    monkeypatch.setattr(backend, "modules_mine", empty, raising=False)
    page = client.get("/?home=none").text
    assert "data-first-run-json" in page and "drishti_first-run.js" in page
    first = json.loads(page.split('data-first-run-json="', 1)[1].split('"', 1)[0].replace("&#34;", '"'))
    assert first["admin"] is True and [i["id"] for i in first["items"]] == ["place", "add", "grant", "check"]
    assert [i.get("unavailable", False) for i in first["items"]] == [False, True, True, True]

    async def some(ident=None):
        return MINE
    monkeypatch.setattr(backend, "modules_mine", some, raising=False)
    assert "data-first-run-json" not in client.get("/?home=none").text


def test_every_pending_part_names_its_work_package_and_endpoint():
    for p in module_pending.PENDING.values():
        assert p.work.startswith("MM") and p.endpoint.split(" ", 1)[0] in ("GET", "POST", "PUT") and "/api/v1/" in p.endpoint and p.needs


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
