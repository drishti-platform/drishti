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

"""Admin → Jobs: the Admin menu's entry and /admin/jobs, which opens the core's generated Jobs application (/genui/apps/jobs)."""
from types import SimpleNamespace


def test_admin_jobs_opens_the_cores_jobs_application(client):
    r = client.get("/admin/jobs", follow_redirects=False)
    assert r.status_code == 303 and r.headers["location"] == "/genui/apps/jobs"


def test_a_non_administrator_is_refused_in_words(client, monkeypatch):
    monkeypatch.setattr("routes.admin_routes.ident", lambda request: SimpleNamespace(is_admin=False))
    r = client.get("/admin/jobs", follow_redirects=False)
    assert r.status_code == 403 and "Only administrators can see and run the scheduled jobs." in r.text


def test_the_admin_menu_offers_jobs_while_genui_is_on(client, monkeypatch):
    assert 'href="/admin/jobs"' not in client.get("/admin/caches").text, "GenUI off as shipped: no entry"
    monkeypatch.setattr("core.genui.is_on", lambda request: True)
    assert 'href="/admin/jobs"' in client.get("/admin/caches").text


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
