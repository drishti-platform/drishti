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

"""Admin -> Users, the row actions: edit, reset password, disable and enable, delete, and the reader's own account. Runs Chromium through
Playwright against a console with a stand-in server; skipped when Playwright or its Chromium is missing."""
import pytest

pytest.importorskip("playwright.sync_api", reason="needs Playwright (pip install playwright)")

from test_admin_forms_browser import console  # noqa: E402,F401 - the console with a stand-in server
from test_live_tabs_browser import browser  # noqa: E402,F401 - the shared browser fixture


def _person(name, **more):
    return {"username": name, "displayName": name.title(), "desk": "Rates", "email": f"{name}@desk.test", "roles": ["risk"],
            "enabled": True, "mustChangePassword": False, "locked": False, "lastLoginAt": None, **more}


@pytest.fixture
def people(browser, console):  # noqa: F811
    """The Users page with one other person and the reader's own account; the stand-in's users are put back after."""
    url, backend = console
    page = browser.new_page()
    page.goto(url + "/admin/users")
    me = page.locator("[data-admin]").get_attribute("data-me")
    backend.users = {me: _person(me, roles=["admin"]), "grace": _person("grace")}       # on the instance, over the class's
    page.goto(url + "/admin/users")
    yield page, backend, me, url
    del backend.users
    page.close()


def _sent(backend, method, path):
    return [c[3] for c in backend.calls if c[0] == "admin" and c[1] == method and c[2] == path]


def _said(page, words):
    page.wait_for_function("(w) => document.querySelector('[data-msg]').textContent.includes(w)", arg=words)


def test_editing_a_user_shows_its_values_and_saves_them(people):
    page, backend, _, _ = people
    page.click("tr[data-user='grace'] [data-edit]")
    dlg = page.locator("[data-dialog]")
    assert dlg.locator("[name=username]").input_value() == "grace"
    assert dlg.locator("[name=username]").get_attribute("readonly") is not None
    assert dlg.locator("[name=displayName]").input_value() == "Grace"
    assert dlg.locator("[name=roles][value=risk]").is_checked()
    dlg.locator("[name=displayName]").fill("Grace H")
    dlg.locator("button[type=submit]").click()
    _said(page, "Saved grace.")
    body = _sent(backend, "PUT", "/users/grace")[-1]
    assert body["displayName"] == "Grace H" and body["roles"] == ["risk"] and body["enabled"] is True


def test_resetting_a_password_sends_what_was_typed(people):
    page, backend, _, _ = people
    page.once("dialog", lambda d: d.accept("correct-horse-42"))
    page.click("tr[data-user='grace'] [data-reset]")
    _said(page, "Password reset for grace.")
    assert _sent(backend, "POST", "/users/grace/password")[-1] == {"password": "correct-horse-42"}


def test_disable_and_enable_say_what_was_done(people):
    page, backend, _, url = people
    page.click("tr[data-user='grace'] [data-toggle]")
    _said(page, "Disabled grace.")
    assert _sent(backend, "POST", "/users/grace/enabled")[-1] == {"enabled": False}
    backend.users["grace"]["enabled"] = False
    page.goto(url + "/admin/users")
    assert "disabled" in page.locator("tr[data-user='grace']").inner_text()
    page.click("tr[data-user='grace'] [data-toggle]")
    _said(page, "Enabled grace.")
    assert _sent(backend, "POST", "/users/grace/enabled")[-1] == {"enabled": True}


def test_your_own_account_cannot_be_deleted(people):
    page, backend, me, _ = people
    own = page.locator(f"tr[data-user='{me}'] [data-delete]")
    assert own.is_disabled() and own.get_attribute("title") == "You cannot delete yourself"
    page.once("dialog", lambda d: d.accept())
    page.click("tr[data-user='grace'] [data-delete]")
    _said(page, "Deleted grace.")
    assert [c[2] for c in backend.calls if c[0] == "admin" and c[1] == "DELETE"][-1] == "/users/grace"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
