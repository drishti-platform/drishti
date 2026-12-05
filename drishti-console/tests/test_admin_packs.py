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

"""Admin → Packs in the console: Deploy archive, history with Roll back, and the Data source panel (same-origin JSON that the server checks)."""
from core.backend import BackendError

HISTORY = {"history": [{"at": "2026-10-05T10:00:00Z", "action": "deploy", "pack": "trading", "version": "1.1.0", "previous": "1.0.0", "by": "ann",
                        "detail": "from trading-1.1.0.tar.gz"}],
           "kept": {"trading": [{"version": "1.0.0", "keptAt": "2026-10-05T10:00:00Z"}, {"version": "shipped", "keptAt": None, "shippedVersion": "0.9.0"}]}}


def with_admin(backend, monkeypatch, calls, extra=None):
    async def admin(method, path, ident, body=None, timeout=None, **params):
        calls.append((method, path, body, params))
        if extra:
            hit = extra(method, path, body, params)
            if hit is not None:
                return hit
        if path == "/packs":
            return [{"name": "trading", "title": "Trading", "description": "", "version": "1.1.0", "loaded": True, "added": False, "enabled": True,
                     "extends": [], "requiredBy": [], "kinds": ["trade"], "connectors": ["lake"], "mnemonics": ["TRD"]}]
        if path == "/registry":
            return {"url": "", "configured": False, "packs": []}
        if path == "/packs/history":
            return HISTORY
        return {"note": "ok", "restarting": False}
    monkeypatch.setattr(backend, "admin", admin)


def test_the_page_offers_deploy_history_rollback_and_the_data_source(client, backend, monkeypatch):
    with_admin(backend, monkeypatch, [])
    page = client.get("/admin/packs").text
    for text in ("Deploy an archive", "data-deploy", 'data-max-mb="50"', "pack only, never data", "History and roll back", "data-rollback", "Roll back to this",
                 "shipped with the server (0.9.0)", "data-datasource", "data-ds-dialog", "drishti_admin-packs.js", "drishti_admin-packs.css",
                 "from trading-1.1.0.tar.gz", "Admin &rarr; Connectors"):
        assert text in page, text
    assert 'aria-labelledby="dsTitle"' in page and 'role="status"' in page                      # the dialog is named; messages are announced


def test_an_upload_is_sent_on_as_raw_bytes_with_its_headers(client, backend, monkeypatch):
    sent = {}

    async def upload(path, ident, data, headers, timeout=120.0):
        sent.update(path=path, data=data, headers=headers)
        return {"ok": True, "uploadId": "u1", "checks": [], "pack": "trading", "version": "1.1.0"}
    monkeypatch.setattr(backend, "admin_upload", upload, raising=False)
    r = client.post("/admin/api/packs/deploy", content=b"ARCHIVE-BYTES", headers={"content-type": "application/octet-stream", "X-Drishti-Filename": "t.tar.gz",
                                                                                   "X-Drishti-Signature": "c2ln", "X-Drishti-Publisher": "acme"})
    assert r.status_code == 200 and r.json()["uploadId"] == "u1"
    assert sent["path"] == "/packs/deploy" and sent["data"] == b"ARCHIVE-BYTES"
    assert sent["headers"] == {"X-Drishti-Filename": "t.tar.gz", "X-Drishti-Signature": "c2ln", "X-Drishti-Publisher": "acme"}


def test_an_upload_must_be_octet_stream_non_empty_and_within_the_limit(client, backend, monkeypatch):
    async def upload(path, ident, data, headers, timeout=120.0):
        raise AssertionError("must not reach the server")
    monkeypatch.setattr(backend, "admin_upload", upload, raising=False)
    assert client.post("/admin/api/packs/deploy", json={"a": 1}).status_code == 415
    assert client.post("/admin/api/packs/deploy", content=b"", headers={"content-type": "application/octet-stream"}).status_code == 400
    client.app.state.pack_upload_limit = 1024
    try:
        r = client.post("/admin/api/packs/deploy", content=b"x" * 2048, headers={"content-type": "application/octet-stream"})
    finally:
        client.app.state.pack_upload_limit = 50 * 1048576
    assert r.status_code == 413 and r.json()["code"] == "DRS-5005" and "too large" in r.json()["detail"]


def test_a_server_refusal_reaches_the_page_as_a_problem(client, backend, monkeypatch):
    async def upload(path, ident, data, headers, timeout=120.0):
        raise BackendError(413, "DRS-5005", "the archive is larger than 50 MB")
    monkeypatch.setattr(backend, "admin_upload", upload, raising=False)
    r = client.post("/admin/api/packs/deploy", content=b"x", headers={"content-type": "application/octet-stream"})
    assert r.status_code == 413 and "larger than 50 MB" in r.json()["detail"]


def test_confirm_discard_history_and_rollback_are_forwarded(client, backend, monkeypatch):
    calls = []
    with_admin(backend, monkeypatch, calls)
    assert client.post("/admin/api/packs/deploy/u1", json={"acceptBreaking": True}).status_code == 200
    assert client.post("/admin/api/packs/deploy/u2", json={}).status_code == 200
    assert client.delete("/admin/api/packs/deploy/u1").status_code == 200
    assert client.get("/admin/api/packs/history", params={"pack": "trading"}).json()["history"][0]["action"] == "deploy"
    assert client.post("/admin/api/packs/trading/rollback", json={"version": "1.0.0"}).status_code == 200
    assert client.post("/admin/api/packs/trading/rollback", json={}).status_code == 200
    by = {(m, p): (b, q) for m, p, b, q in calls}
    assert by[("POST", "/packs/deploy/u1")][1]["acceptBreaking"] == "true"
    assert by[("POST", "/packs/deploy/u2")][1]["acceptBreaking"] == "false"
    assert ("DELETE", "/packs/deploy/u1") in by
    assert by[("GET", "/packs/history")][1] == {"limit": 100, "pack": "trading"}
    rollbacks = [q for m, p, b, q in calls if p == "/packs/trading/rollback"]
    assert rollbacks == [{"version": "1.0.0"}, {}]


def test_the_data_source_is_a_read_only_view_and_the_edit_routes_are_gone(client, backend, monkeypatch):
    calls = []
    with_admin(backend, monkeypatch, calls)
    assert client.get("/admin/api/packs/trading/datasource").status_code == 200
    assert [(m, p) for m, p, b, q in calls if "datasource" in p] == [("GET", "/packs/trading/datasource")]
    page = client.get("/admin/packs").text
    for gone in ("data-ds-save", "data-ds-test", "data-ds-reset", "Test connection", "Save and apply"):
        assert gone not in page, gone                                                # connectors are changed in Admin -> Connectors
    assert client.put("/admin/api/packs/trading/datasource", json={"connectors": {}}).status_code in (404, 405)
    assert client.delete("/admin/api/packs/trading/datasource").status_code in (404, 405)
    assert client.post("/admin/api/packs/trading/datasource/test", json={}).status_code in (404, 405)


def test_deploy_routes_do_not_shadow_the_existing_pack_actions(client, backend, monkeypatch):
    calls = []
    with_admin(backend, monkeypatch, calls)
    client.post("/admin/api/packs/trading", json={"enabled": False})            # the switch
    client.post("/admin/api/packs/genomics/load")                               # the load
    assert [(m, p) for m, p, b, q in calls] == [("PUT", "/packs/trading"), ("POST", "/packs/genomics/load")]


def test_the_packs_list_shows_sutra_problems_connectors_the_change_time_and_polls(client, backend, monkeypatch):
    def extra(method, path, body, params):
        if path == "/packs":
            return [{"name": "trading", "title": "Trading", "description": "", "version": "1.1.0", "loaded": True, "added": False, "enabled": True, "extends": ["core"],
                     "requiredBy": ["credit"], "kinds": ["trade"], "connectors": ["lake", "trading-store"], "mnemonics": ["TRD"], "updatedAt": "2026-10-05T10:00:00Z",
                     "updatedBy": "files on disk", "sutraProblems": ["sutras/trade.v1.sutra.yaml:7:3 DRS-2010 missing 'id' in title"]}]
        return None
    with_admin(backend, monkeypatch, [], extra)
    page = client.get("/admin/packs").text
    assert "1 Sutra problem" in page and "sutras/trade.v1.sutra.yaml:7:3 DRS-2010" in page            # file and line, on the row itself
    assert ">trading-store<" in page                                                                    # a connector the pack names by template or route
    assert "2026-10-05 06:00 New York" in page and "files on disk" in page                                      # Changed is filled after a deploy
    assert "Needed by credit: switch those off first" in page and 'data-needed-note' in page          # visible text, not only a tooltip
    assert 'data-watch="/admin/api/packs/stamp"' in page and "drishti_admin-watch.js" in page
    assert "data-ask-dialog" in page                                                                   # Switch off, Unload and Load use the styled dialog


def test_the_stamp_digest_moves_when_a_pack_changes(client, backend, monkeypatch):
    state = {"enabled": True}

    def extra(method, path, body, params):
        if path == "/packs":
            return [{"name": "trading", "version": "1.1.0", "loaded": True, "enabled": state["enabled"], "problem": None, "sutraProblems": [], "updatedAt": None}]
        return None
    with_admin(backend, monkeypatch, [], extra)
    a = client.get("/admin/api/packs/stamp").json()
    assert a["rows"][0]["name"] == "trading" and len(a["stamp"]) == 40
    state["enabled"] = False
    assert client.get("/admin/api/packs/stamp").json()["stamp"] != a["stamp"]


def test_a_non_admin_is_told_the_power_that_page_needs(client, backend, monkeypatch):
    from core.backend import BackendError

    async def admin(method, path, ident, body=None, timeout=None, **params):
        raise BackendError(403, "DRS-5002", "not an administrator")
    monkeypatch.setattr(backend, "admin", admin)
    r = client.get("/admin/packs")
    assert r.status_code == 403


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['module', 'module_genomics']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
