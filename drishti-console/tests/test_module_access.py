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

"""Admin -> Modules -> Access, built on the server's one Admin API (routes/module_admin_routes.py, static/js/drishti_admin-modules-access.js), and the
live ``modules`` event that makes a person's lists follow a grant, a deny or an activation without waiting for ``ui.user_cache_seconds``. A stand-in
server answers; the server's own rules are ModuleSwitchApiTest and ModuleAccessViewTest (Java)."""
from pathlib import Path

import pytest
from conftest import BackendError

STATIC = Path(__file__).resolve().parent.parent / "web" / "static" / "js"
ACCESS = {"roles": ["admin", "analyst", "trader"], "modules": [
    {"id": "aml", "entitled": ["analyst"], "denied": ["trader"], "everyone": False, "rows": True, "policy": "on", "dependents": []},
    {"id": "geography", "entitled": [], "denied": [], "everyone": True, "rows": True, "policy": "always", "dependents": ["aml"]},
    {"id": "sample", "entitled": [], "denied": [], "everyone": False, "rows": False, "policy": "off", "dependents": []}]}


def _serve(backend, monkeypatch, sent=None, refuse=None):
    real = backend.admin

    async def admin(method, path, ident, body=None, **params):
        if path == "/modules/access" and method == "GET":
            return ACCESS
        if path == "/modules" and method == "POST" and body.get("grantee"):
            if refuse:
                raise refuse
            if sent is not None:
                sent.append(body)
            return {"id": body["module"], "grantee": body["grantee"], "access": "granted" if body["enabled"] else "denied", "rows": [body["module"]]}
        return await real(method, path, ident, body, **params)
    monkeypatch.setattr(backend, "admin", admin)


def test_the_access_tab_draws_what_the_server_answers_and_no_stub(client, backend, monkeypatch):
    _serve(backend, monkeypatch)
    page = client.get("/admin/modules?tab=access").text
    panel = page[page.index('data-tab-panel="access"'):page.index('data-tab-panel="activity"')]
    assert "data-access-table" in panel and "data-pending=" not in panel and "data-access-form" in panel
    row = page[page.index('<tr data-access="aml"'):]
    row = row[:row.index("</tr>")]
    assert 'data-role="analyst" data-state="granted"' in row and 'data-role="trader" data-state="denied"' in row and 'data-role="admin" data-state="none"' in row
    assert 'data-everyone data-state="none"' in row and "no rows" not in row
    geo = page[page.index('<tr data-access="geography"'):]
    geo = geo[:geo.index("</tr>")]
    assert 'data-everyone data-state="granted"' in geo and 'data-dependents="aml"' in geo
    sample = page[page.index('<tr data-access="sample"'):]
    assert "no rows: the default decides" in sample[:sample.index("</tr>")]
    assert "drishti_admin-modules-access.js" in page


def test_a_required_module_says_which_rows_it_ignores(client, backend, monkeypatch):
    """Owner 2026-12-07: required = always active and entitled for everyone; the Access tab names each deny row that overrides."""
    req = {"roles": ["analyst"], "modules": [{"id": "risk", "entitled": [], "denied": ["analyst"], "everyone": False, "rows": True, "policy": "always",
                                              "dependents": [], "required": True, "requiredBy": "Drishti Banking", "ignored": ["role:analyst (denied to the role)"]}]}
    real = backend.admin

    async def admin(method, path, ident, body=None, **params):
        return req if path == "/modules/access" and method == "GET" else await real(method, path, ident, body, **params)
    monkeypatch.setattr(backend, "admin", admin)
    page = client.get("/admin/modules?tab=access").text
    row = page[page.index('<tr data-access="risk"'):]
    row = row[:row.index("</tr>")]
    assert "part of Drishti Banking, always on and for everyone" in row and "ignored: role:analyst (denied to the role)" in row


def test_an_older_server_still_says_the_part_is_not_available(client):
    page = client.get("/admin/modules?tab=access").text                  # the stand-in answers 404 for it
    panel = page[page.index('data-tab-panel="access"'):page.index('data-tab-panel="activity"')]
    assert "data-access-table" not in panel and 'data-pending-state="unavailable"' in panel


def test_a_grant_or_deny_goes_to_the_one_admin_api_with_its_reason_and_forgets_every_persons_answer(client, backend, monkeypatch):
    sent, forgot = [], []
    _serve(backend, monkeypatch, sent)
    packs = client.app.state.packs
    monkeypatch.setattr(packs, "forget_all", lambda: forgot.append(True))
    h = {"Origin": "http://testserver"}
    r = client.post("/admin/api/modules/access", json={"module": "aml", "grantee": "role:analyst", "enabled": False, "reason": "audit finding"}, headers=h)
    assert r.status_code == 200 and r.json()["access"] == "denied"
    assert sent == [{"module": "aml", "enabled": False, "reason": "audit finding", "grantee": "role:analyst"}] and forgot == [True]
    r = client.post("/admin/api/modules/access", json={"module": "aml", "grantee": "role:*", "enabled": True, "reason": "everyone"}, headers=h)
    assert r.status_code == 200 and sent[-1]["grantee"] == "role:*"


def test_a_grantee_that_is_not_a_role_is_refused_before_the_server_is_asked(client, backend, monkeypatch):
    sent = []
    _serve(backend, monkeypatch, sent)
    r = client.post("/admin/api/modules/access", json={"module": "aml", "grantee": "user:ann", "enabled": True, "reason": "x"}, headers={"Origin": "http://testserver"})
    assert r.status_code == 400 and sent == []


def test_the_servers_refusal_reaches_the_form_in_its_words(client, backend, monkeypatch):
    _serve(backend, monkeypatch, refuse=BackendError(400, "DRS-5001", "a module switch needs a reason (at most 500 characters)"))
    r = client.post("/admin/api/modules/access", json={"module": "aml", "grantee": "role:analyst", "enabled": True, "reason": ""}, headers={"Origin": "http://testserver"})
    assert r.status_code == 400 and "needs a reason" in r.json()["detail"]


def test_the_refresh_forgets_only_the_callers_own_answer(client, monkeypatch):
    seen = []
    monkeypatch.setattr(client.app.state.packs, "forget", lambda ident=None: seen.append(getattr(ident, "user", None)))
    r = client.post("/api/modules/refresh", headers={"Origin": "http://testserver"})
    assert r.status_code == 200 and r.json() == {"refreshed": True} and len(seen) == 1 and seen[0]


def test_the_page_follows_the_servers_modules_event():
    alerts = (STATIC / "drishti_alerts.js").read_text(encoding="utf-8")
    hub = (STATIC / "drishti_live-hub.js").read_text(encoding="utf-8")
    assert "modules: onModules" in alerts and "/api/modules/refresh" in alerts and "'modules'" in hub
    assert "data-modules-keep" in alerts                                   # the Access form keeps the page: no reload under the administrator's hands


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
