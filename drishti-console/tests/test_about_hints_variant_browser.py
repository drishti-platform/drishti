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

"""About this page on a table's headers (split from test_about_hints_browser.py, whose other tests read the lane's common server): the
variant pages are the example genomics pack's (examples/packs, a fixture), so this file keeps a server of its own with that pack on and the
genomics module off (as in ExplainAboutTest; the module, which reads variant from the genomics lake, would answer variant first and hold none
of these records): a start-time setting no profile holds (own-browser-servers.txt). Skipped when Playwright, Chromium, the built server jar
or a JDK is missing (wb_live.py)."""
import pytest

from test_about_hints_browser import open_view  # noqa: F401 - helpers
from test_workbench_browser import browser, page, wait  # noqa: F401 - fixtures and helpers
from wb_live import ROOT, _stack


@pytest.fixture(scope="module")
def live_console(tmp_path_factory):
    """A server with the market-risk pack and the example genomics fixture pack, the genomics module off, and a console in front of it."""
    yield from _stack(tmp_path_factory, {"DRISHTI_PACKS": "market-risk,genomics-fixture", "DRISHTI_PACKS_EXTRA_DIRS": str(ROOT / "examples" / "packs"),
                                         "DRISHTI_MODULES_GENOMICS_ENABLED": "false"})


def test_table_headers_with_an_entry_get_hints(live_console, page):
    open_view(page, live_console, "/v/variant/VRNT-APOE-E4")
    th = page.locator("section[data-panel='evidence'] thead th.about-gloss", has_text="Review stars")
    assert th.get_attribute("tabindex") == "0"
    th.focus()
    tip = page.locator("#aboutTip")
    tip.wait_for()
    text = tip.inner_text()          # the wording is the genomics pack's (about.yaml); the test checks the entry, not its prose
    assert "Review stars" in text and "review status" in text and "Unit: stars" in text


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['module', 'module_genomics']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
