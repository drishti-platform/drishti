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

"""The phone top bar (360, 390 and 412 px wide, a touch device) on a few pages, a BI page and the terminal among them: one slim 52 px row (menu, title with the as-of line,
live chip, more); the menu and more buttons open a sheet that lies inside the screen, every item at least 44 px tall; one sheet at a time; the buttons say
whether they are expanded and have names; Tab stays inside the open sheet; Escape and a tap on the scrim close it and give the focus back to the button; the page does
not scroll sideways; and on a wide screen the desktop bar is drawn and the phone row is not. Skipped when Playwright or its Chromium is not installed."""
import pytest

pytest.importorskip("playwright.sync_api", reason="needs Playwright (pip install playwright)")

from test_live_tabs_browser import browser, console_url  # noqa: E402,F401 - the shared browser fixtures

WIDTHS = (360, 390, 412)
# /forms is not here: the stand-in server has no forms (the page answers 500); the real-server phone sweep is test_phone_pages_browser.py
PAGES = ("/t", "/reports", "/bi/catalogue", "/bi/r/file:report:counterparty-risk", "/bi/r/file:report:desk-wall", "/admin/users", "/help")

STATE = r"""(name) => {
  const b = document.querySelector('[data-phone-sheet="' + name + '"]'), s = document.getElementById(b.getAttribute('aria-controls')), doc = document.documentElement;
  const r = s.getBoundingClientRect(), items = [...s.querySelectorAll('a.tbp-item, button.tbp-item, .tbp-act')].filter(e => e.getBoundingClientRect().width);
  return {open: !s.hidden, expanded: b.getAttribute('aria-expanded'), label: b.getAttribute('aria-label') || '', left: r.left, right: r.right, top: r.top, bottom: r.bottom,
          vw: doc.clientWidth, vh: window.innerHeight, sw: doc.scrollWidth, items: items.length, inside: s.contains(document.activeElement),
          small: items.map(e => [(e.textContent || '').trim().slice(0, 24), e.getBoundingClientRect().height]).filter(x => x[1] < 43.5)};
}"""
BAR = "() => { const r = document.querySelector('[data-phone-bar]').getBoundingClientRect(); return [r.height, document.querySelector('.tbar-row1').getBoundingClientRect().height]; }"


@pytest.mark.spread
@pytest.mark.parametrize("url", PAGES)
@pytest.mark.parametrize("width", WIDTHS)
def test_phone_top_bar_sheets(browser, console_url, width, url):
    ctx = browser.new_context(viewport={"width": width, "height": 780}, is_mobile=True, has_touch=True, device_scale_factor=2)
    ctx.add_cookies([{"name": "drishti-device", "value": "phone", "url": console_url}])      # the phone is known: the page is not drawn again for it
    page = ctx.new_page()
    problems = []
    try:
        page.goto(console_url + url, wait_until="load")
        page.wait_for_selector("[data-phone-bar]", state="visible", timeout=15000)
        bar_h, row1_h = page.evaluate(BAR)
        if abs(bar_h - 52) > 1 or row1_h:
            problems.append(f"{url} @ {width}: phone row {bar_h} px high, desktop row {row1_h} px (want 52 and hidden)")
        chip = page.evaluate("() => { const c = document.querySelector('[data-phone-live]'), r = c.getBoundingClientRect(); return [r.height, c.getAttribute('aria-label'), c.textContent.trim(), c.tagName]; }")
        if chip[0] < 43.5 or chip[3] != "A" or chip[2] not in ("Live", "Paused") or not chip[1]:
            problems.append(f"{url} @ {width}: the live chip is {chip}")
        for name in ("nav", "more"):
            where = f"{url} @ {width} px, {name} sheet"
            page.tap(f'[data-phone-sheet="{name}"]')
            page.wait_for_function("(n) => !document.getElementById(document.querySelector('[data-phone-sheet=\"' + n + '\"]').getAttribute('aria-controls')).hidden", arg=name, timeout=3000)
            s = page.evaluate(STATE, name)
            if not s["label"]:
                problems.append(f"{where}: its button has no name")
            if s["expanded"] != "true" or not s["items"] or not s["inside"]:
                problems.append(f"{where}: expanded={s['expanded']}, items={s['items']}, focus inside={s['inside']}")
            if s["left"] < -1 or s["right"] > s["vw"] + 1 or s["bottom"] > s["vh"] + 1:
                problems.append(f"{where}: sheet {s['left']:.0f}..{s['right']:.0f} x {s['top']:.0f}..{s['bottom']:.0f} outside the {s['vw']} x {s['vh']} screen")
            if s["sw"] > s["vw"] + 1:
                problems.append(f"{where}: page scrolls sideways ({s['sw']} in {s['vw']})")
            if s["small"]:
                problems.append(f"{where}: items under 44 px: {s['small'][:3]}")
            for _ in range(s["items"] + 3):                    # Tab never leaves the sheet
                page.keyboard.press("Tab")
            if not page.evaluate(STATE, name)["inside"] and not page.evaluate(f"document.activeElement === document.querySelector('[data-phone-sheet=\"{name}\"]')"):
                problems.append(f"{where}: Tab left the sheet")
            page.keyboard.press("Escape")
            if page.evaluate(STATE, name)["open"]:
                problems.append(f"{where}: Escape did not close it")
            if not page.evaluate(f"document.activeElement === document.querySelector('[data-phone-sheet=\"{name}\"]')"):
                problems.append(f"{where}: focus did not return to the button")
            page.tap(f'[data-phone-sheet="{name}"]')
            page.touchscreen.tap(width - 4, 760)                # the scrim, under the bar
            if page.evaluate(STATE, name)["open"]:
                problems.append(f"{where}: a tap on the scrim did not close it")
        page.tap('[data-phone-sheet="nav"]')                    # one sheet at a time
        page.tap('[data-phone-sheet="more"]')
        if page.evaluate(STATE, "nav")["open"] or not page.evaluate(STATE, "more")["open"]:
            problems.append(f"{url} @ {width}: two sheets open, or the second did not")
    finally:
        ctx.close()
    assert not problems, "\n".join(problems)


@pytest.mark.spread
def test_wide_screen_keeps_the_desktop_bar(browser, console_url):
    ctx = browser.new_context(viewport={"width": 1280, "height": 800})
    page = ctx.new_page()
    try:
        page.goto(console_url + "/t", wait_until="load")
        page.wait_for_selector(".tbar-row1", state="visible", timeout=15000)
        assert not page.is_visible("[data-phone-bar]")
        assert not page.is_visible("#tbpNav")
    finally:
        ctx.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]


TRADE = "1000015"     # the demo trade the Functions page uses as the TRD example


@pytest.mark.needs_dmod
@pytest.mark.spread
def test_phone_command_button_runs_a_command_and_the_desktop_line_still_does(browser, console_url):
    """Below 640 px the command line is not in the bar: the > button opens a sheet that holds the one command form (same ids, same /go); typing
    `TRD <id>` and Enter opens the trade; the form goes back to the bar when the sheet closes; the desktop bar's own line runs the same command."""
    ctx = browser.new_context(viewport={"width": 390, "height": 844}, is_mobile=True, has_touch=True)
    ctx.add_cookies([{"name": "drishti-device", "value": "phone", "url": console_url}])
    page = ctx.new_page()
    try:
        page.goto(console_url + "/t", wait_until="load")
        page.wait_for_selector("[data-phone-bar]", state="visible", timeout=15000)
        btn = page.locator('[data-phone-sheet="cmd"]')
        assert btn.get_attribute("aria-label") == "Command" and btn.bounding_box()["width"] >= 43.5 and btn.bounding_box()["height"] >= 43.5
        assert not page.is_visible("#cmdInput")
        btn.tap()
        page.wait_for_selector("#tbpCmd #cmdInput", state="visible", timeout=3000)
        assert page.evaluate("document.activeElement.id") == "cmdInput", "the input has the focus"
        assert page.locator("#cmdInput").count() == 1 and page.locator("form.cmd").count() == 1, "one command form, never a copy"
        page.keyboard.press("Escape")                                     # closes, and the form goes home
        assert page.locator("#tbpCmd").is_hidden() and page.locator(".tbar-find form.cmd #cmdInput").count() == 1
        btn.tap()
        page.touchscreen.tap(380, 800)                                    # the scrim
        assert page.locator("#tbpCmd").is_hidden()
        btn.tap()
        page.locator("#cmdInput").fill("TRD")                             # Tab completes a suggestion; the sheet's Tab ring must not also move the focus
        page.wait_for_selector("#cmdList li", state="visible", timeout=5000)
        page.keyboard.press("Tab")
        assert page.evaluate("document.activeElement.id") == "cmdInput"
        page.locator("#cmdInput").fill(f"TRD {TRADE}")
        page.keyboard.press("Enter")
        page.wait_for_url(lambda u: "/go" not in u and TRADE in u, timeout=15000)
    finally:
        ctx.close()
    ctx = browser.new_context(viewport={"width": 1280, "height": 800})
    page = ctx.new_page()
    try:
        page.goto(console_url + "/t", wait_until="load")
        page.wait_for_selector(".tbar-row1 #cmdInput", state="visible", timeout=15000)
        assert not page.is_visible("[data-phone-bar]")
        page.locator("#cmdInput").fill(f"TRD {TRADE}")
        page.keyboard.press("Enter")
        page.wait_for_url(lambda u: "/go" not in u and TRADE in u, timeout=15000)
    finally:
        ctx.close()
