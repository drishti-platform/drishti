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
"""The visual snapshots of the admin group (snapshot_pages.py GROUPS; docs/architecture/TEST_HARNESS.md, "The visual snapshots"): each page
at 1366 and 1920 px, dark and light, against its golden image, on the lane's common server over the shared lake (the pristine phase). Skipped
when Playwright, Chromium, the built server jar or a JDK is missing, and off Linux."""
import pytest

import rupaka_assets
from snapshot_pages import run_group
from test_page_walk_browser import stack  # noqa: F401 - the walk's stack: the lane's common server
from test_workbench_browser import browser  # noqa: F401 - the fixture

#: the pristine phase (test_page_walk_browser.py): first, on the lane's common server, before any test saved anything there
pytestmark = [*[pytest.mark.pristine, pytest.mark.needs_jar], pytest.mark.needs_dmod]


@pytest.mark.spread
@pytest.mark.parametrize("width,theme", [(w, t) for w in (1366, 1920) for t in ("dark", "light")])   # one test per capture combination: each well under the 120 s limit
def test_the_admin_pages_look_as_approved(stack, browser, request, tmp_path, width, theme):  # noqa: F811 - the fixtures imported above
    if not rupaka_assets.served():
        pytest.skip("the admin goldens are drawn with the rupaka module installed (its BI settings tab is in the Admin menu): run with APP_TEST_RUPAKA")
    run_group("admin", stack, browser, request, tmp_path, width, theme)


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
