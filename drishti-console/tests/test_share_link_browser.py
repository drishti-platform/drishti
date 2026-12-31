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

"""A pinned link opened signed out, in a real browser against a real server with sign-in on (ARCHITECTURE.md §31, build step 1): the
sign-in page keeps the link, signing in lands on the pinned date with the as-shared banner, the reader's own saved date is not
touched, and the next page they open is their own (live).

Skipped when Playwright, Chromium, the built server jar or a JDK is missing (wb_live.py)."""
from datetime import datetime, timezone

from test_workbench_browser import browser, page, wait  # noqa: F401 - fixtures and helpers
from wb_live import live_auth_console  # noqa: F401 - the fixture
import pytest

pytestmark = [pytest.mark.needs_jar, pytest.mark.needs_dmod]

# a business date the shared lake holds the counterparty on (its newest) and a known-at after the lake was loaded (the lake's rows are known from when it was built,
# so a known-at before that finds no source): the link is pinned to both
ASOF = "2026-11-06"
KNOWN_AT = datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:00Z")
LINK = f"/v/counterparty/CP-ALDERSHOT?asOf={ASOF}&knownAt={KNOWN_AT}&gen=1742"


def test_a_pinned_link_survives_sign_in_and_leaves_the_readers_date_alone(live_auth_console, page):
    base = str(live_auth_console)
    page.context.clear_cookies(name="drishti_session")         # a reader who is signed out (the lane's worker is signed in as its desk user)
    page.goto(base + LINK)
    page.locator("input[name=user]").wait_for()
    assert page.url.startswith(base + "/login?next=") and f"asOf%3D{ASOF}" in page.url          # the whole link rides along
    page.fill("input[name=user]", "drishti-dev-admin")
    page.fill("input[name=password]", "drishti-dev-admin123")
    page.click("form button[type=submit], form input[type=submit]")
    page.wait_for_url(lambda u: "/v/counterparty/CP-ALDERSHOT" in u)
    assert f"asOf={ASOF}" in page.url and f"knownAt={KNOWN_AT}" in page.url
    banner = page.locator(".pin-banner")
    banner.wait_for()
    assert ASOF in banner.inner_text() and "Go live" in banner.inner_text()
    names = {c["name"] for c in page.context.cookies()}
    assert "drishti_asof" not in names and "drishti_knownat" not in names                           # the pin set nothing saved
    page.goto(base + "/v/counterparty/CP-ALDERSHOT")                                                          # the reader's own page: live
    page.locator(".vtitle .vid").wait_for()
    assert page.locator(".pin-banner").count() == 0


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
