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

"""Admin → Configuration (2.9.11.e; core/config_editor.py): every setting in three tiers with search, the value in effect and its source,
secrets never shown, and changes proposed through four eyes (never live): the stand-in below keeps the server's proposals as the server
does (SettingProposals.java: never your own, one open change per key)."""
from __future__ import annotations

import re

import pytest
from fastapi.testclient import TestClient

from conftest import CONSOLE
from core import config_editor
from core.app import create_app
from core.auth import Identity
from core.backend import BackendError
from core.config import load_settings

PATHS = {"roots": [{"name": "data", "path": "/srv/drishti/data", "from": "drishti.data.dir (systemEnvironment)", "exists": True},
                   {"name": "lakes", "path": "/srv/drishti/config/lakes", "from": "default under config", "exists": False}],
         "anchored": [{"key": "drishti.collab.dir", "path": "/srv/drishti/collab", "from": "(application.local.yaml)"}]}
SERVER = {"settings": [
    {"key": "drishti.module.banking.var.confidence", "value": "0.975", "origin": "file", "source": "application.local.yaml", "secret": False},
    {"key": "drishti.security.secret", "value": "••••", "origin": "env", "source": "DRISHTI_TOKEN_SECRET", "secret": True},
    {"key": "drishti.lenses", "value": "risk,world", "origin": "env", "source": "DRISHTI_LENSES", "secret": False},
]}


@pytest.fixture
def editor(backend, monkeypatch, tmp_path):
    """A console whose people are told apart by a cookie (alice and li administrators, vic a viewer), the server's proposals kept here."""
    app = create_app(load_settings(CONSOLE / "config"))
    app.state.backend = backend
    app.state.written = tmp_path
    kept: list[dict] = []
    original = backend.admin

    async def admin(method, path, ident, body=None, **params):
        if path == "/settings":
            return SERVER
        if path == "/settings/paths":
            return PATHS
        if path == "/settings/secret-keys":             # the server's rule, for the console's own keys (keys only)
            return {"secret": [k for k in body["keys"] if "secret" in k or "token" in k]}
        if path == "/settings/proposals" and method == "GET":
            return {"proposals": list(reversed(kept))}
        if path == "/settings/proposals" and method == "POST":
            if "secret" in body["key"]:                  # the server refuses a secret
                raise BackendError(400, "DRS-5001", "a secret is never proposed here")
            if any(p["key"] == body["key"] and p["state"] == "proposed" for p in kept):
                raise BackendError(409, "DRS-2006", "already waiting")
            kept.append({**body, "id": f"SP-{len(kept) + 1}", "proposedBy": ident.user, "state": "proposed", "applied": False})
            return kept[-1]
        if path in ("/settings/proposals/overrides/reset", "/settings/proposals/overrides/restore"):
            app.state.override_calls.append((path.rsplit("/", 1)[1], dict(body)))
            return {"id": "SP-9", "kind": path.rsplit("/", 1)[1], "state": "proposed", "applied": False, "key": body["key"]}
        if path.startswith("/settings/proposals/overrides/history"):
            return {"history": [{"id": "7", "value": "TRD", "reset": False, "version": 1, "actor": "li", "at": "2026-12-02T00:00:00Z"}]}
        m = re.fullmatch(r"/settings/proposals/([\w-]+)/(\w+)", path)
        if m:
            p = next(x for x in kept if x["id"] == m.group(1))
            verb = m.group(2)
            if verb in ("approve", "reject") and p["proposedBy"] == ident.user:
                raise BackendError(403, "DRS-2007", "four eyes: a second administrator decides your proposal")
            p["state"] = {"approve": "approved", "reject": "rejected", "withdraw": "withdrawn"}[verb]
            p["applied"] = verb == "approve"                    # an approval is an override row on the server
            return dict(p)
        return await original(method, path, ident, body, **params)

    monkeypatch.setattr(backend, "admin", admin)

    async def current(cookie, _backend):
        who = cookie or "alice"
        return Identity(user=who, display=who.title(), desk="Ops", roles=("viewer",) if who == "vic" else ("admin",), admin=who != "vic")

    monkeypatch.setattr(app.state.auth, "current", current)
    app.state.kept = kept
    app.state.override_calls = []
    return app


def _as(app, who="alice"):
    c = TestClient(app)
    c.cookies.set(app.state.auth.cookie, who)
    return c


def _keys(page: str) -> list[str]:
    return re.findall(r'<tr data-key="([^"]+)"', page)


def test_everyday_is_the_first_tier_and_small(editor):
    page = _as(editor).get("/admin/configuration").text
    keys = _keys(page)
    assert "drishti.lenses" in keys and "drishti.module.banking.var.confidence" in keys and "features.build" in keys and len(keys) <= 25
    counts = dict(re.findall(r'data-tier="(\w+)"[^>]*>[^<]*<small>([\d,]+)</small>', page))
    assert int(counts["everyday"]) == len(keys) and int(counts["admin"]) > 1000 and int(counts["expert"]) > 100
    assert not [k for k in keys if "branding" in k or "ui-kit" in k]


def test_each_row_shows_its_value_in_effect_and_where_it_came_from(editor):
    page = _as(editor).get("/admin/configuration", params={"q": "drishti.module.banking.var.confidence"}).text
    row = re.search(r'<tr data-key="drishti.module.banking.var.confidence".*?</tr>', page, re.S).group(0)
    assert "<code>0.975</code>" in row and "file: application.local.yaml" in row and "data-propose" in row and "everyday" in row


def test_search_finds_across_every_tier_and_secrets_are_never_shown(editor):
    c = _as(editor)
    every = c.get("/admin/configuration", params={"tier": "all", "q": "security secret"}).text
    row = re.search(r'<tr data-key="drishti.security.secret".*?</tr>', every, re.S).group(0)
    assert "••••" in row and "data-propose" not in row and 'data-value=""' in row
    expert = c.get("/admin/configuration", params={"tier": "expert", "q": "pool"}).text
    assert "drishti.db.pool.size" in _keys(expert) and "cfe-tier-admin" not in expert and "cfe-tier-everyday" not in expert
    assert "drishti.branding.product" in _keys(c.get("/admin/configuration", params={"tier": "admin", "q": "branding product"}).text)
    assert "0 settings" in c.get("/admin/configuration", params={"q": "no-such-setting-anywhere"}).text


def test_a_change_is_a_proposal_never_a_live_write(editor):
    alice = _as(editor)
    r = alice.post("/admin/configuration/propose", json={"key": "drishti.module.banking.var.confidence", "area": "engines", "value": "0.99",
                                                         "was": "0.975", "reason": "the board asked"})
    assert r.status_code == 200 and r.json()["state"] == "proposed"
    assert not list(editor.state.written.iterdir())               # nothing written by the console
    again = alice.post("/admin/configuration/propose", json={"key": "drishti.module.banking.var.confidence", "area": "engines", "value": "0.95", "reason": "x"})
    assert again.status_code == 409
    secret = alice.post("/admin/configuration/propose", json={"key": "auth.session_secret", "area": "console", "value": "x", "reason": "x"})
    assert secret.status_code == 400 and not any(p["key"] == "auth.session_secret" for p in editor.state.kept)


def test_four_eyes_the_proposer_withdraws_another_administrator_decides(editor):
    alice, li = _as(editor), _as(editor, "li")
    pid = alice.post("/admin/configuration/propose", json={"key": "ui.placeholder", "area": "console", "value": "TRD …",
                                                           "reason": "shorter"}).json()["id"]
    mine = alice.get("/admin/configuration").text
    item = re.search(rf'<li data-proposal="{pid}">.*?</li>', mine, re.S).group(0)
    assert 'data-decide="withdraw"' in item and 'data-decide="approve"' not in item
    theirs = re.search(rf'<li data-proposal="{pid}">.*?</li>', li.get("/admin/configuration").text, re.S).group(0)
    assert 'data-decide="approve"' in theirs and 'data-decide="reject"' in theirs
    assert alice.post(f"/admin/configuration/proposals/{pid}/approve", json={}).status_code == 403
    done = li.post(f"/admin/configuration/proposals/{pid}/approve", json={"comment": "fine"})
    assert done.status_code == 200 and done.json()["applied"] is True                               # the server wrote its row
    assert not list(editor.state.written.iterdir()), "the console writes no settings file"
    assert "Nothing is waiting" in li.get("/admin/configuration").text


def test_a_viewer_may_not_open_or_propose(editor):
    vic = _as(editor, "vic")
    assert vic.get("/admin/configuration").status_code == 403
    assert vic.post("/admin/configuration/propose", json={"key": "drishti.lenses", "area": "server", "value": "risk", "reason": "x"}).status_code == 403


def test_the_resolved_paths_show_each_root_and_where_it_came_from(editor):
    page = _as(editor).get("/admin/configuration").text
    assert "Resolved paths" in page and 'data-root="data"' in page and "/srv/drishti/data" in page
    assert "drishti.data.dir (systemEnvironment)" in page and "not there" in page   # the lakes folder named but absent
    assert 'data-path-key="drishti.collab.dir"' in page and "/srv/drishti/collab" in page


def test_reset_and_restore_go_to_the_server_and_an_overridden_row_offers_them(editor):
    alice = _as(editor)
    assert alice.post("/admin/configuration/overrides/reset", json={"area": "console", "key": "ui.placeholder", "reason": "back"}).json()["state"] == "proposed"
    assert alice.get("/admin/api/configuration/overrides/history", params={"area": "console", "key": "ui.placeholder"}).json()["history"][0]["id"] == "7"
    assert alice.post("/admin/configuration/overrides/restore", json={"area": "console", "key": "ui.placeholder", "revision": "7", "reason": "first was better"}).json()["kind"] == "restore"
    assert editor.state.override_calls == [("reset", {"area": "console", "key": "ui.placeholder", "revision": "", "reason": "back"}),
                                           ("restore", {"area": "console", "key": "ui.placeholder", "revision": "7", "reason": "first was better"})]
    assert alice.post("/admin/configuration/overrides/explode", json={}).status_code == 404
    vic = _as(editor, "vic")
    assert vic.post("/admin/configuration/overrides/reset", json={"area": "console", "key": "x"}).status_code == 403
    assert not list(editor.state.written.iterdir())


def test_a_row_replaces_the_files_value_in_memory_below_the_launch_settings(tmp_path, monkeypatch):
    cfg = tmp_path / "config"
    cfg.mkdir()
    (cfg / "application.yaml").write_text("ui:\n  placeholder: SEARCH\n  desk: Ops\nlimit: 10\n", encoding="utf-8")
    (cfg / "application.local.yaml").write_text("ui:\n  desk: Credit\n", encoding="utf-8")
    monkeypatch.delenv("DRISHTI_SITE_DIR", raising=False)
    monkeypatch.setenv("DRISHTI_CONSOLE__LIMIT", "99")
    before = {f.name: f.read_text() for f in cfg.iterdir()}
    st = load_settings(cfg)
    assert st.rows({"ui.placeholder": "TRD …", "ui.desk": "Rates", "limit": "5"}) is True
    assert st.get("ui.placeholder") == "TRD …" and st.get("ui.desk") == "Rates"           # file ⊕ row
    assert st.get("limit") == 99                                                          # the environment stays above the row
    assert st.rows({"ui.placeholder": "TRD …", "ui.desk": "Rates", "limit": "5"}) is False   # unchanged
    st.rows({})                                                                           # reset: the file's values again
    assert st.get("ui.placeholder") == "SEARCH" and st.get("ui.desk") == "Credit"
    assert st.rows({"limit2": "[1, 2]"}) and st.get("limit2") == [1, 2]                   # a row reads as YAML would
    assert {f.name: f.read_text() for f in cfg.iterdir()} == before, "no file was written"


def test_the_effective_origin_says_override_for_a_row(tmp_path, monkeypatch):
    from core.settings_page import console_effective
    cfg = tmp_path / "config"
    cfg.mkdir()
    (cfg / "application.yaml").write_text("ui:\n  placeholder: SEARCH\n", encoding="utf-8")
    monkeypatch.delenv("DRISHTI_SITE_DIR", raising=False)
    st = load_settings(cfg)
    st.rows({"ui.placeholder": "TRD"})
    got = console_effective(st, cfg, environ={})["ui.placeholder"]
    assert got["origin"] == "override" and got["value"] == "TRD"


def test_follow_applies_the_servers_rows_and_a_withdrawn_row_goes_back(monkeypatch):
    from core.edition import Editions
    st = load_settings(CONSOLE / "config")
    ed = Editions(st, CONSOLE)
    ed.follow({"digest": "d1", "distribution": {}, "modules": [], "engines": [], "settings-overrides": {"ui.placeholder": "TRD"}})
    assert st.get("ui.placeholder") == "TRD"
    ed.follow({"digest": "d2", "distribution": {}, "modules": [], "engines": [], "settings-overrides": {}})
    assert st.get("ui.placeholder") != "TRD"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
