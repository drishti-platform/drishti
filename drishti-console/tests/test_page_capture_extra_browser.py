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


"""Extra captures for the shadow-render harness (i9d lane D3): the pages the page walk never opens because they answer an error or need another
person's state (not found, a missing view, sign-in, GenUI's pages). Opens each address once on the walk's server; the capture hook
(page_capture, DRISHTI_TEST_PAGE_CAPTURE_DIR) records what the console draws. Asserts nothing about the pages: with no capture variable set it only
checks that each address answers. Run it after the page walk, into the same folder:

    DRISHTI_TEST_PAGE_CAPTURE_DIR=<folder> pytest drishti-console/tests/test_page_capture_extra_browser.py"""
import os

import pytest

from page_walk import new_page
from test_page_walk_browser import browser, stack  # noqa: F401 - the walk's fixtures

pytestmark = [pytest.mark.browser, pytest.mark.pristine]

ADDRESSES = ["/no-such-page-d3", "/t/trade/NO-SUCH-TRADE-D3", "/login", "/embed/sign-in", "/genui/ask", "/genui/boards", "/bi/denied", "/admin/no-such-d3",
             "/t/var-no-such-d3"]


@pytest.mark.skipif(not os.environ.get("DRISHTI_TEST_PAGE_CAPTURE_DIR"), reason="a capture run: DRISHTI_TEST_PAGE_CAPTURE_DIR names the folder")
def test_the_pages_the_walk_never_opens_are_captured(stack, browser):
    base = str(stack)
    pg = new_page(browser)
    try:
        for href in ADDRESSES:
            resp = pg.goto(base + href, wait_until="load", timeout=60000)
            assert resp is not None, href
    finally:
        pg.context.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
