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

"""The application screens (routes/genui_app_routes.py, core/genui_apps.py; mock-ups shell A and review A): off as shipped nothing exists; on, the list,
the shell with the pages down the left and the "not reviewed" banner, and the review page. The rights are the server's: a person without
``genui:code`` or ``genui:code-approve`` sees the server's refusal in its words, the author sees the four-eyes display with no Approve button, and a
version with code that the server gives no code report for cannot be approved from the page. No screen loads the code-panel host."""
import json
from pathlib import Path

import pytest

from core import genui_apps
from core.backend import BackendError

APP = "limit-breaches"
OLD = "a" * 64
NEW = "b" * 64
BUNDLE_OLD = "sha256:" + "1" * 64
BUNDLE_NEW = "sha256:" + "2" * 64
ROOT = Path(__file__).resolve().parents[1]

APP_YAML = "rachana: 1.10\napp: limit-breaches\ntitle: Limit breach follow-up\npages:\n  breaches: { sutra: breaches@1, title: Breaches }\n"
PAGE_OLD = "rachana: 1.10\nsutra: breaches\napp: limit-breaches\npanels:\n  - { id: list, kind: table, title: Open breaches }\n"


def page_new(code=True):
    text = PAGE_OLD.replace("title: Open breaches", "title: \"Open breaches, newest first\"")   # quoted: a comma ends a flow value
    if code:
        text += ("  - id: curve\n    kind: code\n    title: Curve what-if\n    why: People drag points on a curve before proposing it\n"
                 f"    bundle: \"{BUNDLE_NEW}\"\n    reads: {{ pts: curve }}\n    emits: {{ moved: {{ x: number }} }}\n    alt: A table of the curve\n")
    return text


def cap(code, bundle=None, actions=("record-explanation",), tables=("var_limits",)):
    return {"name": APP, "level": "1.12", "title": "Limit breach follow-up", "requires": [], "tables": list(tables), "actions": list(actions),
            "layers": ["sutra", "code"] if code else ["sutra"], "kinds": [], "pages": [{"id": "breaches", "sutra": "breaches@1", "file": "pages/breaches.sutra.yaml"}],
            "code": [{"file": "pages/breaches.sutra.yaml", "panel": "curve", "bundle": bundle, "why": "People drag points on a curve before proposing it"}] if code else []}


def version(state="proposed", author="m.lind", code=True, hash_=NEW, files=None):
    return {"app": APP, "version": hash_, "base": OLD, "state": state, "author": author, "note": "Follow up on limit breaches", "created_at": "2026-12-28T16:00:00Z",
            "proposed_by": author if state != "draft" else None, "proposed_at": "2026-12-28T16:10:00Z", "capability": cap(code, BUNDLE_NEW),
            "files": files or {"limit-breaches.app.yaml": APP_YAML, "pages/breaches.sutra.yaml": page_new(code), "tests/walk.scenario.yaml": "steps: []\n"}}


BASE_VERSION = {"app": APP, "version": OLD, "state": "approved", "author": "m.lind", "capability": cap(False),
                "files": {"limit-breaches.app.yaml": APP_YAML, "pages/breaches.sutra.yaml": PAGE_OLD}}
DIFF = {"app": APP, "from": OLD, "to": NEW, "widens": True,
        "capability": {"actions": {"added": [], "removed": []}, "tables": {"added": ["limit_history"], "removed": []}, "code": {"added": ["curve"], "removed": []},
                       "layers": {"added": ["code"], "removed": []}},
        "files": {"added": [], "removed": [], "changed": [{"file": "pages/breaches.sutra.yaml", "diff": {"rows": [
            {"op": "same", "left": "panels:", "right": "panels:"}, {"op": "changed", "left": "title: Open breaches", "right": "title: <b>Open breaches, newest first</b>"}]}}]}}
REPORT = {"panels": [{"file": "pages/breaches.sutra.yaml", "panel": "curve", "script": "drishti.render('<img src=x>');\n",
                      "report": {"ok": True, "problems": [], "checker": "rachana-check-code/1"}}]}


def serve(backend, monkeypatch, calls, v=None, report=REPORT, decide_error=None, view=None):
    v = v or version()

    async def send(method, path, ident=None, **kw):
        calls.append((method, path, kw.get("json"), ident))
        if path == "/genui/tables":
            return {"tables": [], "more": False}
        if path == "/genui/apps" and method == "GET":
            return {"apps": [{"app": APP, "approved": OLD, "versions": [{"version": NEW, "state": v["state"], "author": v["author"]}]}], "count": 1}
        if path == "/genui/actions":
            return {"actions": [{"id": "record-explanation", "title": "Record a breach explanation"}]}
        if path == "/genui/apps/check":
            return {"ok": True, "problems": [], "compiled": False, "compiled_note": "the host's checks only"}
        if path.endswith("/diff"):
            return DIFF
        if path.endswith("/code"):
            if report is None:
                raise BackendError(404, "DRS-404", "not found")
            return report if NEW in path else {"panels": []}
        if "/pages/" in path and path.endswith("/view"):
            if view is None:
                raise BackendError(404, "DRS-404", "not found")
            return view
        if method in ("POST", "DELETE"):
            if decide_error:
                raise decide_error
            return {**v, "state": "approved"}
        if path == f"/genui/apps/{APP}":
            return BASE_VERSION
        if path == f"/genui/apps/{APP}/versions/{OLD}":
            return BASE_VERSION
        if path == f"/genui/apps/{APP}/versions/{NEW}":
            return v
        if path.startswith("/genui/apps/"):
            raise BackendError(404, "DRS-404", "application not found")
        return {"unread": 0} if path.endswith("/count") else {"items": []}
    monkeypatch.setattr(backend, "_send", send, raising=False)


@pytest.fixture(autouse=True)
def _fresh_switch(client):
    client.app.state.genui_switch = {}
    yield
    client.app.state.genui_switch = {}


def review(client):
    return client.get(f"/genui/apps/{APP}/review/{NEW}")


def test_off_as_shipped_there_is_no_route_or_menu_item(client):
    for path in ("/genui/apps", f"/genui/apps/{APP}", f"/genui/apps/{APP}/review/{NEW}"):
        assert client.get(path).status_code == 404, path
    assert client.post(f"/api/genui/apps/{APP}/versions/{NEW}/approve", json={}).status_code == 404
    assert client.delete(f"/api/genui/apps/{APP}/versions/{NEW}").status_code == 404
    assert 'href="/genui/apps"' not in client.get("/reports").text


def test_the_list_offers_a_review_of_what_waits_and_the_menu_has_it(client, backend, monkeypatch):
    serve(backend, monkeypatch, [])
    page = client.get("/genui/apps")
    assert page.status_code == 200 and f"/genui/apps/{APP}/review/{NEW}" in page.text and f'href="/genui/apps/{APP}"' in page.text
    assert 'href="/genui/apps"' in client.get("/reports").text


def test_the_shell_lists_the_pages_and_says_when_the_server_draws_none(client, backend, monkeypatch):
    serve(backend, monkeypatch, [])
    page = client.get(f"/genui/apps/{APP}")
    assert page.status_code == 200 and 'class="ga-nav-i ga-on" aria-current="page"' in page.text and "Breaches" in page.text
    assert "data-genui-unreviewed" not in page.text                       # the approved application carries no banner
    assert "nothing is drawn" in page.text and "data-genui-page-host" not in page.text
    assert client.get(f"/genui/apps/{APP}/pages/nope").status_code == 404
    assert client.get("/genui/apps/no-such-app").status_code == 404 and client.get("/genui/apps/Bad_Name").status_code == 404


def test_names_and_hashes_are_matched_before_any_server_call_whoever_handed_them(client, backend, monkeypatch):
    from routes import genui_app_routes as r
    for bad in ("..", "%2e%2e", "a/../b", "Bad_Name", ""):
        with pytest.raises(ValueError):
            r._app(bad)
    with pytest.raises(ValueError):
        r._app(APP, "../" + "a" * 61)
    assert r._app(APP, NEW) == f"/genui/apps/{APP}/versions/{NEW}" and r._hash("..") is None and r._hash(NEW) == NEW
    calls = []
    serve(backend, monkeypatch, calls)
    global DIFF
    saved = DIFF
    DIFF = {**saved, "from": "../../admin"}                                 # a server answer naming no version is never followed
    try:
        assert review(client).status_code == 200
    finally:
        DIFF = saved
    assert all(".." not in path for _, path, _, _ in calls)


def test_a_preview_of_a_proposal_is_marked_not_reviewed_and_carries_only_the_servers_view(client, backend, monkeypatch):
    serve(backend, monkeypatch, [], view={"panels": [], "layout": {}})
    page = client.get(f"/genui/apps/{APP}?version={NEW}")
    assert "data-genui-unreviewed" in page.text and f"/genui/apps/{APP}/review/{NEW}" in page.text and "data-genui-page-host" in page.text


def test_the_review_shows_changes_first_the_why_the_bundle_the_static_report_and_the_script_escaped(client, backend, monkeypatch):
    serve(backend, monkeypatch, [])
    text = review(client).text
    assert "NEW</b> This version newly asks to: read the table limit_history." in text
    assert "Record a breach explanation" in text                          # the action by its title, unchanged
    assert "People drag points on a curve before proposing it" in text and BUNDLE_NEW in text and "Safety check passed" in text
    assert "&lt;img src=x&gt;" in text and "<img src=x>" not in text and "<b>Open breaches" not in text
    assert "Changed panel: Open breaches, newest first" in text and "New panel: Curve what-if (custom code)" in text
    assert "the host&#39;s checks only" in text and "1 (not run by this page)" in text
    assert text.index("What it may do") < text.index("Custom code") < text.index("What changed") < text.index("Decision")


def test_a_second_person_is_offered_approve_and_reject(client, backend, monkeypatch):
    serve(backend, monkeypatch, [])
    text = review(client).text
    assert 'data-genui-act="approve">' in text and 'data-genui-act="reject"' in text and "data-genui-four-eyes" not in text


def test_four_eyes_the_author_gets_no_approve_button_and_is_told_why(client, backend, monkeypatch):
    calls = []
    serve(backend, monkeypatch, calls)
    client.get(f"/genui/apps/{APP}/review/{NEW}")
    me = calls[-1][3].user
    serve(backend, monkeypatch, [], v=version(author=me))
    text = review(client).text
    assert "data-genui-four-eyes" in text and 'data-genui-act="approve"' not in text and 'data-genui-act="reject"' not in text
    assert 'data-genui-act="withdraw"' in text


def test_a_code_version_without_a_code_report_cannot_be_approved_from_the_page(client, backend, monkeypatch):
    serve(backend, monkeypatch, [], report=None)
    text = review(client).text
    assert "data-genui-no-report" in text and 'data-genui-act="approve" disabled' in text


def test_a_version_without_code_needs_no_report(client, backend, monkeypatch):
    serve(backend, monkeypatch, [], v=version(code=False), report=None)
    text = review(client).text
    assert "data-genui-code" not in text and 'data-genui-act="approve">' in text


@pytest.mark.parametrize("code, words", [("DRS-403", "it is approved by a code approver (permission genui:code-approve)"),
                                         ("RGK-214", "proposing it needs the permission genui:code"),
                                         ("DRS-4003", "four eyes")])
def test_the_servers_refusal_of_a_right_comes_back_as_it_was_said(client, backend, monkeypatch, code, words):
    serve(backend, monkeypatch, [], decide_error=BackendError(403, code, words))
    got = client.post(f"/api/genui/apps/{APP}/versions/{NEW}/approve", json={"comment": "ok"})
    assert got.status_code == 403 and got.json() == {"code": code, "detail": words}


def test_decisions_are_forwarded_as_the_person_with_their_words(client, backend, monkeypatch):
    calls = []
    serve(backend, monkeypatch, calls)
    assert client.post(f"/api/genui/apps/{APP}/versions/{NEW}/reject", json={"comment": "  "}).status_code == 400
    assert not [c for c in calls if c[0] == "POST" and c[1].endswith("/reject")]
    assert client.post(f"/api/genui/apps/{APP}/versions/{NEW}/reject", json={"comment": "no"}).status_code == 200
    assert client.post(f"/api/genui/apps/{APP}/versions/{NEW}/propose", json={"comment": "look"}).status_code == 200
    assert client.delete(f"/api/genui/apps/{APP}/versions/{NEW}").status_code == 200
    sent = {(c[0], c[1].rsplit("/", 1)[1]): c[2] for c in calls if c[0] in ("POST", "DELETE")}
    assert sent[("POST", "reject")] == {"comment": "no"} and sent[("POST", "propose")] == {"note": "look"}
    assert all(c[3] is not None for c in calls if c[0] in ("POST", "DELETE"))
    assert client.post(f"/api/genui/apps/{APP}/versions/{NEW}/retire", json={}).status_code == 404


def test_no_application_screen_loads_the_code_panel_host():
    for name in ("web/templates/genui/app.html", "web/templates/genui/review.html", "web/static/js/drishti_genui-app.js"):
        body = (ROOT / name).read_text(encoding="utf-8")
        assert "drishti-sandbox" not in body and "DrishtiSandbox" not in body and "genui/sandbox" not in body, name


def test_the_decision_rules_drawn():
    mine = {"state": "proposed", "author": "A.Person", "proposed_by": "a.person"}
    assert genui_apps.decision(mine, "a.person", True, False)["may_approve"] is False
    assert genui_apps.decision(mine, "a.person", False, False)["may_approve"] is True       # sign-in off, no code: one person may
    assert genui_apps.decision(mine, "a.person", False, True)["may_approve"] is False       # code: always two
    assert genui_apps.decision(mine, "b", True, True)["may_approve"] is True
    draft = genui_apps.decision({"state": "draft", "author": "b"}, "b", True, False)
    assert draft["may_propose"] and draft["may_delete"] and not draft["may_approve"]


def test_the_lines_around_a_change_only_are_kept():
    rows = [{"op": "same", "left": str(i), "right": str(i)} for i in range(20)]
    rows[10] = {"op": "changed", "left": "10", "right": "x"}
    got = genui_apps.line_rows({"diff": {"rows": rows}})
    assert [r["left"] for r in got] == ["\u2026", "7", "8", "9", "10", "11", "12", "13"]
    assert genui_apps.line_rows({"diff": {}}) == [] and genui_apps.load_yaml("a: [") == {} and json.dumps(got)


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
