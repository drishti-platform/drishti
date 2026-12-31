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

"""Sutra Next events and children in a real browser (RACHANA_REFERENCE.md 7, 8), on a member desk over the stock index-membership kind
(member_desk.py, /v/index-membership/SP500 with a design): before a click the right column says what to do; clicking a member fills the company,
its latest year and its revenue by year (the us-company record, another kind) and opens the member's financials under the row, and only those
panels move (the members table is the same element); a new click replaces the children; Enter on a focused row does what a click does; on a phone
the children open under the row without the page scrolling sideways. Two themes.

Skipped when Playwright, Chromium, the built server jar or a JDK is missing (wb_live.py). Every wait is wb_live.BROWSER_WAIT_MS."""
import os

import pytest

from test_workbench_browser import browser, wait  # noqa: F401 - fixtures and helpers
from wb_live import _stack
from member_desk import desk_sutra, desk_url, designs, make_design  # noqa: F401 - the desk and its designs fixture

pytestmark = [pytest.mark.needs_jar, pytest.mark.needs_dmod]


@pytest.fixture(scope="module")
def stack(tmp_path_factory):
    old = os.environ.get("DRISHTI_UI_DESIGNER")
    os.environ["DRISHTI_UI_DESIGNER"] = "true"             # read when the console's settings load: a design opens on its page only then
    try:
        yield from (str(s) for s in _stack(tmp_path_factory, {}, own_console=True))
    finally:
        if old is None:
            os.environ.pop("DRISHTI_UI_DESIGNER", None)
        else:
            os.environ["DRISHTI_UI_DESIGNER"] = old


def open_desk(browser, base, theme, size, designs):
    pg = browser.new_page(viewport=size)
    pg.add_init_script("document.addEventListener('DOMContentLoaded', () => { document.documentElement.setAttribute('data-theme', '%s');"
                       " window.__wire = []; document.addEventListener('drishti:wire', e => window.__wire.push(e.detail)); })" % theme)
    pg.goto(base + "/t")
    designs.append(make_design(pg, base, desk_sutra()))
    pg.goto(desk_url(base, designs[-1]))
    wait(pg, "document.querySelectorAll('#p-members tr[data-ev]').length > 1")
    return pg


def cell(pg, row):
    """The second cell of a member row: the first is the member's link, which opens the company instead of picking it."""
    return pg.locator("#p-members tbody tr[data-ev]").nth(row).locator("td").nth(1)


def member(pg, row):
    return pg.evaluate("i => document.querySelectorAll('#p-members tbody tr[data-ev]')[i].cells[0].textContent.trim()", row)


def test_a_click_fills_the_listeners_and_the_row_and_a_new_click_replaces_them(stack, browser, designs):
    pg = open_desk(browser, str(stack), "terminal", {"width": 1500, "height": 950}, designs)
    for p in ("company", "facts", "history"):
        assert pg.locator(f"#p-{p} .pnl-wait").count() == 1, p
    assert pg.locator("#p-financials").count() == 0                                # children are lazy
    pg.evaluate("document.getElementById('p-members').__mark = 1")
    first = member(pg, 0)
    cell(pg, 0).click()
    wait(pg, "document.querySelector('tr.wire-kids #p-financials') && window.__wire.length === 1")
    assert pg.evaluate("document.getElementById('p-members').__mark") == 1         # the clicked table was not redrawn
    assert sorted(pg.evaluate("window.__wire[0].panels")) == ["company", "facts", "history"]
    assert pg.locator("#p-facts .pnl-wait").count() == 0
    assert pg.locator("#p-company dd").first.inner_text().strip()
    assert pg.locator("#p-history .bars li").count() > 0
    assert pg.locator("#p-financials h3").inner_text() == f"Financials of {first}"
    assert pg.locator("tr.wire-kids #p-financials tbody tr").count() > 0
    assert pg.locator("#p-members tbody tr[aria-selected='true']").count() == 1

    second = member(pg, 1)
    pg.locator("#p-members tbody tr[data-ev]").nth(1).focus()
    pg.keyboard.press("Enter")
    wait(pg, "window.__wire.length === 2")
    wait(pg, f"(document.querySelector('#p-financials h3') || {{}}).textContent === 'Financials of {second}'")
    assert pg.locator("tr.wire-kids").count() == 1                            # replaced, not added
    assert pg.evaluate("document.querySelectorAll('#p-members tbody tr[data-ev]')[1].getAttribute('aria-selected')") == "true"
    pg.close()


PLACE = """place => {
  const sec = document.getElementById('p-members'), html = document.getElementById('p-facts').outerHTML.replace(/p-facts/g, 'p-kid1').replace(/h-facts/g, 'h-kid1');
  window.Drishti.wire.close('members');
  window.Drishti.wire.open(sec, null, { parent: 'members', group: 0, place, show: 'on-select', hidden: false,
    panels: [{ id: 'kid1', title: 'One', html }, { id: 'kid2', title: 'Two', html: html.replace(/kid1/g, 'kid2') }] });
  const box = document.querySelector('[data-wire-kids="members"]'), r = box.getBoundingClientRect(), s = sec.getBoundingClientRect();
  return { place: box.dataset.place, right: r.left >= s.right - 1, below: r.top >= s.bottom - 1, tabs: box.querySelectorAll('[role=tab]').length,
           shown: [...box.querySelectorAll('[role=tabpanel]')].filter(p => !p.hidden).length, sheet: getComputedStyle(box).position,
           wide: document.documentElement.scrollWidth <= window.innerWidth + 1 };
}"""


def test_children_open_beside_below_and_as_tabs_and_as_a_sheet_on_a_phone(stack, browser, designs):
    pg = open_desk(browser, str(stack), "blue", {"width": 1500, "height": 950}, designs)
    right = pg.evaluate(PLACE, "detail-right")
    assert right["place"] == "detail-right" and right["right"] and pg.locator(".wire-split #p-members").count() == 1
    below = pg.evaluate(PLACE, "detail-below")
    assert below["below"] and pg.locator(".wire-split").count() == 0          # closing the beside pane unwraps the split
    tabs = pg.evaluate(PLACE, "tabs")
    assert tabs["tabs"] == 2 and tabs["shown"] == 1
    pg.locator("[data-wire-kids='members'] [role=tab]").nth(1).click()
    assert pg.evaluate("[...document.querySelectorAll('[data-wire-kids=members] [role=tabpanel]')].map(p => p.hidden)") == [True, False]
    pg.set_viewport_size({"width": 390, "height": 844})
    sheet = pg.evaluate(PLACE, "detail-right")
    assert sheet["sheet"] == "fixed" and sheet["wide"]
    pg.locator("[data-wire-kids='members'] .wire-back").click()
    assert pg.locator("[data-wire-kids='members']").count() == 0
    pg.close()


def test_on_a_phone_in_the_light_theme_the_financials_open_under_the_row(stack, browser, designs):
    pg = open_desk(browser, str(stack), "light", {"width": 390, "height": 844}, designs)
    assert pg.evaluate("document.documentElement.getAttribute('data-theme')") == "light"
    cell(pg, 0).click()
    wait(pg, "document.querySelector('tr.wire-kids #p-financials tbody tr')")
    assert pg.evaluate("document.documentElement.scrollWidth <= window.innerWidth + 1"), "the page scrolls sideways"
    accent = pg.evaluate("getComputedStyle(document.querySelector('tr.wire-kids > td')).borderLeftColor")
    assert accent and accent != "rgba(0, 0, 0, 0)"
    assert pg.locator("#p-facts .pnl-wait").count() == 0
    pg.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
