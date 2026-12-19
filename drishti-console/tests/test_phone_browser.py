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

"""The phone display and the lens menus' phone form in a real browser (docs/guides/BUILD_GUIDE.md, LX1 option C), at 390 px and 1280 px, in the
dark (terminal) and light themes:

* a phone gets the phone page (must, then glance in its compact form, More on this page, On desktop) without scrolling sideways, each
  control at least 44 px; a More row loads its panel in place, Show all brings the whole panel, Show everything the whole page;
* the desktop is unchanged: every panel, no phone page.

The risk pages on a phone (the VaR page) are the banking application's tests.

DRISHTI_PHONE_SHOTS=<folder> also saves the screenshots the user guide shows. Skipped when Playwright or its Chromium is missing."""
import os
import threading
import time
from pathlib import Path

import pytest

pytest.importorskip("playwright.sync_api", reason="needs Playwright (pip install playwright)")

from conftest import CONSOLE  # noqa: E402
from test_live_tabs_browser import TickingBackend, _free_port, browser, console_url  # noqa: E402,F401 - the shared browser fixtures

PAGE = "/v/sutra/all-panels-showcase"
THEMES = ("terminal", "light")
SHOTS = os.environ.get("DRISHTI_PHONE_SHOTS")

# the page scrolling sideways, and the phone page's own controls smaller than a finger
AUDIT = r"""() => {
  const d = document.documentElement, out = [];
  if (d.scrollWidth > d.clientWidth + 1) out.push('scrolls sideways: ' + d.scrollWidth + ' in ' + d.clientWidth);
  for (const e of document.querySelectorAll('.ph-row, .ph-all, .ph-btn, .ph-why summary')) {
    const r = e.getBoundingClientRect();
    if (r.width && r.height && getComputedStyle(e).visibility !== 'hidden' && Math.min(r.width, r.height) < 43.5) out.push('small: ' + e.className + ' ' + Math.round(r.width) + 'x' + Math.round(r.height));
  }
  return out;
}"""


def _context(browser, width, theme):
    phone = width < 640
    ctx = browser.new_context(viewport={"width": width, "height": 844 if phone else 900}, is_mobile=phone, has_touch=phone)
    ctx.add_init_script(f"try {{ localStorage.setItem('drishti.theme', '{theme}'); }} catch (e) {{}}")
    return ctx


def _open(page, url):
    """Opens a page as a first visit does: drishti_phone.js learns the screen and, on an entity page drawn for another class, draws it once more."""
    page.goto(url, wait_until="load")
    page.wait_for_timeout(400)
    page.wait_for_load_state("load")


def _shot(page, name):
    if SHOTS:
        Path(SHOTS).mkdir(parents=True, exist_ok=True)
        page.screenshot(path=str(Path(SHOTS) / f"{name}.png"), full_page=False)


@pytest.mark.parametrize("theme", THEMES)
def test_a_phone_gets_the_phone_page_and_loads_more_in_place(browser, console_url, theme):
    ctx = _context(browser, 390, theme)
    page = ctx.new_page()
    try:
        _open(page, console_url + PAGE)
        assert page.locator("[data-phone-page='phone']").count() == 1, "the phone page was not drawn"
        assert page.locator("#p-terms").is_visible()                             # must
        assert page.locator("#p-coupons[data-phone-compact]").count() == 1      # glance, compact
        assert page.locator("#p-grid").count() == 0 and page.locator("#p-built").count() == 0   # desk and more are not sent
        assert page.locator(".ph-spark").count() >= 1                            # a chart at a glance is a sparkline
        problems = page.evaluate(AUDIT)
        assert not problems, problems
        _shot(page, f"01-phone-page-{theme}")
        page.locator("#p-pnl").scroll_into_view_if_needed()                     # a glance chart and a glance table
        _shot(page, f"02-glance-{theme}")
        page.locator(".ph-more").scroll_into_view_if_needed()
        _shot(page, f"03-more-on-this-page-{theme}")
        page.locator("[data-phone-load='built']").click()
        page.locator(".ph-more #p-built").wait_for(state="visible")
        assert page.locator("[data-phone-load='built']").count() == 0
        rows = page.locator("#p-coupons tbody tr").count()
        page.locator("[data-phone-all='coupons']").click()
        page.locator("#p-coupons:not([data-phone-compact])").wait_for(state="attached")
        assert page.locator("#p-coupons tbody tr").count() > rows
        assert not page.evaluate(AUDIT)
        page.locator("[data-phone-everything]").click()
        page.wait_for_load_state("load")
        page.locator("[data-phone-back]").wait_for(state="visible")
        assert page.locator("#p-grid").count() == 1                              # everything, for the session
        page.locator("[data-phone-back]").click()
        page.wait_for_load_state("load")
        page.locator("[data-phone-page='phone']").wait_for(state="attached")
    finally:
        ctx.close()


@pytest.mark.parametrize("theme", THEMES)
def test_the_desktop_page_is_unchanged(browser, console_url, theme):
    ctx = _context(browser, 1280, theme)
    page = ctx.new_page()
    try:
        _open(page, console_url + PAGE)
        assert page.locator("[data-phone-page]").count() == 0
        for pid in ("terms", "versions", "grid", "built", "note"):
            assert page.locator(f"#p-{pid}").count() == 1, pid
        assert page.locator("[data-phone-compact]").count() == 0
        assert page.evaluate("document.documentElement.scrollWidth <= document.documentElement.clientWidth + 1")
    finally:
        ctx.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]


def test_a_bare_grid_gets_an_export_row_in_the_phone_sheet(browser, console_url):
    """A grid drawn with chrome:false has its toolbar hidden on a phone: the sheet lists Export to Excel, and a tap clicks the grid's own
    export-xlsx toolbar action (the stand-in toolbar here records it; the real grid's download is tested in test_pivot_functions_browser)."""
    ctx = _context(browser, 390, "light")
    page = ctx.new_page()
    try:
        _open(page, console_url + PAGE)
        page.evaluate("""() => { const h = document.createElement('div'); h.className = 'dg'; h.innerHTML = '<div class="dg-root dg-bare"><div class="dg-toolbar"></div><div role="grid" aria-label="Positions" style="height:20px">x</div></div>';
          window.__acts = []; h.querySelector('.dg-toolbar').addEventListener('click', (e) => { const a = e.target.closest('[data-act]'); if (a) { window.__acts.push(a.dataset.act); } });
          document.querySelector('[data-phone-page]').before(h); }""")
        row = page.locator("[data-phone-export]", has_text="Positions")            # the page's own bare grid is listed too: rows are named when there are several
        row.wait_for(state="attached")
        assert "Export to Excel" in row.text_content()
        row.click()
        assert page.evaluate("window.__acts") == ["export-xlsx"]
    finally:
        ctx.close()
