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

"""The layout grid (RACHANA_REFERENCE.md 13) and the designer's Outline mode (RACHANA_REFERENCE.md 3.31) in a real browser, a real server behind:

* a screen with areas, a split (dragged, kept for the reader after a reload), tabs, a sticky header and user-can-arrange (a panel
  dragged to another area and resized, kept; Reset layout gives the author's); a flow screen with collapsible sections (kept);
* Outline on the page: reorder, nest (it becomes a child that opens on a click), un-nest, add a section, the live preview in place;
* a phone (one column, the phone order, no sideways scroll) and two themes; the screenshots (docs/guides/img/designer/)."""
import json
import os
from pathlib import Path

import pytest

from test_workbench_browser import browser, wait  # noqa: F401
from wb_live import _stack, post
from docshots import docs_img
from member_desk import KIND, PAGE, designs  # noqa: F401 - the neutral page and its designs fixture

IMG = docs_img("guides/img/designer")                 # docs/guides/img/designer only when DRISHTI_SHOTS is set (docshots.py)
BOOK = PAGE                                           # the page the designs open on: an index of the us-equities pack, its members the table
#: the page customizations are the (signed-out) user's, so server-wide on the lane's server: the serial group (TEST_HARNESS.md, "Lane servers")
pytestmark = [*[pytest.mark.serial, pytest.mark.needs_jar], pytest.mark.needs_dmod]


@pytest.fixture(scope="module")
def stack(tmp_path_factory):
    old = os.environ.get("DRISHTI_UI_DESIGNER")
    os.environ["DRISHTI_UI_DESIGNER"] = "true"             # read when the console's settings load: this console only
    try:
        yield from (str(s) for s in _stack(tmp_path_factory, {}, own_console=True))
    finally:
        if old is None:
            os.environ.pop("DRISHTI_UI_DESIGNER", None)
        else:
            os.environ["DRISHTI_UI_DESIGNER"] = old


def page_in(browser, theme, size):
    pg = browser.new_page(viewport=size)
    pg.add_init_script("document.addEventListener('DOMContentLoaded', () => document.documentElement.setAttribute('data-theme', '%s'))" % theme)
    return pg


TABLE = """  - id: members
    kind: table
    title: Members
    rows: $.ROWS
    columns:
      - { label: Ticker, bind: "@.TICKER" }
      - { label: Company, bind: "@.NAME" }
      - { label: Revenue, bind: "@.REVENUE", fmt: compact }
"""
METRICS = """  - { id: count, kind: metric, title: "Member count", value: $.MEMBERS, fmt: amount0, area: head, span: 4 }
  - { id: divisions, kind: metric, title: "SIC divisions", value: "size(group($.ROWS, 'SECTOR'))", fmt: amount0, area: head, span: 4 }
  - { id: revenue, kind: metric, title: "Members' revenue", value: "sum($.ROWS[?@.CURRENCY == 'USD'], 'REVENUE')", fmt: compact, area: head, span: 4 }
"""
AREAS = """rachana: 1.2
sutra: qa-member-grid
version: 1
match: { kind: index-membership }
title: { pill: Index, id: $.INDEX }
layout:
  areas: ["head head", "members detail"]
  columns: [7, 5]
  split: { between: [members, detail] }
  tabs: [detail]
  sticky: head
  user-can-arrange: true
  phone: [head, detail, members]
panels:
""" + METRICS + TABLE.replace("    rows:", "    area: members\n    rows:") + """  - { id: about, kind: kv, title: The index, area: detail, columns: [ { label: Name, bind: $.NAME }, { label: Members, bind: $.MEMBERS, fmt: amount0 } ] }
  - { id: spread, kind: kv, title: Its spread, area: detail, collapsible: true, columns: [ { label: Divisions, bind: "size(group($.ROWS, 'SECTOR'))" } ] }
"""
SECTIONS = """rachana: 1.2
sutra: qa-member-sections
version: 1
match: { kind: index-membership }
title: { pill: Index, id: $.INDEX }
layout:
  sections:
    - { id: summary, title: Summary }
    - { id: details, title: Index details, collapsed: true }
panels:
  - { id: count, kind: metric, title: "Member count", value: $.MEMBERS, fmt: amount0, section: summary, span: 6 }
  - { id: divisions, kind: metric, title: "SIC divisions", value: "size(group($.ROWS, 'SECTOR'))", fmt: amount0, section: summary, span: 6 }
  - { id: about, kind: kv, title: The index, section: details, collapsible: true, columns: [ { label: Members, bind: $.MEMBERS } ] }
""" + TABLE

# The page as the Outline test edits it: three metrics and a table written out (Outline lists a fragment as one item and does not nest under it)
OUTLINE = """rachana: 1.2
sutra: qa-member-outline
version: 1
match: { kind: index-membership }
title: { pill: Index, id: $.INDEX }
panels:
  - { id: count, kind: metric, title: "Member count", value: $.MEMBERS, fmt: amount0, span: 4 }
  - { id: divisions, kind: metric, title: "SIC divisions", value: "size(group($.ROWS, 'SECTOR'))", fmt: amount0, span: 4 }
  - { id: revenue, kind: metric, title: "Members' revenue", value: "sum($.ROWS[?@.CURRENCY == 'USD'], 'REVENUE')", fmt: compact, span: 4 }
""" + TABLE + """  - { id: by-sector, kind: hbar, title: Revenue by SIC division, rows: "group($.ROWS, 'SECTOR', 'REVENUE')", fmt: compact }
"""


def design(pg, base, text, designs):
    r = post(pg, base + "/build/designs", {"name": "", "kind": KIND, "sutra": text})
    assert r["http"] == 201, r
    designs.append(r["id"])
    return base + BOOK + "?design=" + r["id"]


def no_sideways(pg):
    return pg.evaluate("document.documentElement.scrollWidth <= window.innerWidth + 1")


@pytest.mark.parametrize("theme", ["dark", "light"])
def test_areas_split_tabs_and_arrange(browser, stack, theme, designs):
    pg = page_in(browser, theme, {"width": 1440, "height": 950})
    url = design(pg, stack, AREAS, designs)
    pg.request.delete(stack + "/me/arrange/qa-member-grid", headers={"Origin": stack})      # each theme starts from the author's layout
    pg.goto(url)
    wait(pg, "document.querySelector('[data-sgrid][data-sg-ready] [data-sg-split]')")
    # the picture: head across, members left of detail; detail shows tabs
    box = {n: pg.locator(f'[data-sg-area="{n}"]').bounding_box() for n in ("head", "members", "detail")}
    assert box["head"]["width"] > box["members"]["width"] + box["detail"]["width"] - 40 and box["members"]["x"] < box["detail"]["x"]
    assert pg.locator("#p-about").is_visible() and not pg.locator("#p-spread").is_visible()
    pg.click('[data-sg-tab="spread"]')
    assert pg.locator("#p-spread").is_visible() and not pg.locator("#p-about").is_visible()
    pg.click('[data-sg-fold-panel="spread"]')
    wait(pg, "document.querySelector('#p-spread.sg-folded')")
    # the split: drag the divider to the right, the members area grows, kept after a reload
    before = box["members"]["width"]
    pg.evaluate("document.querySelector('[data-sgrid]').removeAttribute('data-sg-saved')")
    s = pg.locator("[data-sg-split]").bounding_box()
    pg.mouse.move(s["x"] + s["width"] / 2, s["y"] + 20)
    pg.mouse.down()
    pg.mouse.move(s["x"] + 160, s["y"] + 20, steps=8)
    pg.mouse.up()
    wait(pg, "document.querySelector('[data-sgrid][data-sg-saved]')")
    grown = pg.locator('[data-sg-area="members"]').bounding_box()["width"]
    assert grown > before + 80
    if theme == "dark":
        pg.screenshot(path=str(IMG / "layout-grid.jpg"), type="jpeg", quality=80, full_page=False)
    pg.reload()
    wait(pg, "document.querySelector('[data-sgrid][data-sg-ready]')")
    assert abs(pg.locator('[data-sg-area="members"]').bounding_box()["width"] - grown) < 30
    assert pg.locator("#p-spread.sg-folded").count() == 1
    # user-can-arrange: drag the book panel into the members area, make it narrower; kept; Reset gives the author's layout
    pg.evaluate("document.querySelector('[data-sgrid]').removeAttribute('data-sg-saved')")
    pg.locator('#p-about [data-sg-handle]').drag_to(pg.locator("#p-members"), target_position={"x": 80, "y": 14})
    wait(pg, "document.querySelector('[data-sg-area=\"members\"] #p-about')")
    g = pg.locator("#p-about [data-sg-grip]")
    g.focus()
    pg.wait_for_timeout(300)
    pg.evaluate("document.querySelector('[data-sgrid]').removeAttribute('data-sg-saved')")
    for _ in range(4):
        pg.keyboard.press("ArrowLeft")
    wait(pg, "document.querySelector('#p-about.c-span-8') && document.querySelector('[data-sgrid][data-sg-saved]')")
    pg.reload()
    wait(pg, "document.querySelector('[data-sgrid][data-sg-ready]')")
    assert pg.locator('[data-sg-area="members"] #p-about.c-span-8').count() == 1
    with pg.expect_navigation():
        pg.click("[data-sg-reset]")
    wait(pg, "document.querySelector('[data-sgrid][data-sg-ready]')")
    assert pg.locator('[data-sg-area="detail"] #p-about').count() == 1 and pg.locator("#p-spread.sg-folded").count() == 0
    pg.close()


def test_sections_and_a_phone(browser, stack, designs):
    pg = page_in(browser, "light", {"width": 1280, "height": 900})
    url = design(pg, stack, SECTIONS, designs)
    pg.goto(url)
    wait(pg, "document.querySelector('[data-sgrid][data-sg-ready]')")
    assert pg.locator('[data-sg-in="summary"]').is_visible() and not pg.locator('[data-sg-in="details"]').is_visible()
    assert pg.locator(".sg-top #p-members").count() == 1
    pg.evaluate("document.querySelector('[data-sgrid]').removeAttribute('data-sg-saved')")
    pg.click('[data-sg-fold="details"]')
    wait(pg, "document.querySelector('[data-sg-in=\"details\"]:not([hidden])') && document.querySelector('[data-sgrid][data-sg-saved]')")
    pg.reload()
    wait(pg, "document.querySelector('[data-sgrid][data-sg-ready]')")
    assert pg.locator('[data-sg-in="details"]').is_visible()
    pg.close()
    # a phone: one column in the phone order, 16 px gutters, no sideways scroll
    ph = page_in(browser, "dark", {"width": 390, "height": 844})
    ph.goto(design(ph, stack, AREAS, designs))
    wait(ph, "document.querySelector('[data-sgrid][data-sg-ready]')")
    assert no_sideways(ph)
    y = {pid: ph.locator(f"#p-{pid}").bounding_box()["y"] for pid in ("count", "about", "members")}
    assert y["count"] < y["about"] < y["members"]                          # head, detail, members: the phone order
    left = ph.locator("#p-members").bounding_box()["x"]
    assert 12 <= left <= 20
    ph.close()


def test_outline_reorder_nest_unnest_and_add_a_section(browser, stack, designs):
    pg = page_in(browser, "dark", {"width": 1500, "height": 950})
    made = post(pg, stack + "/build/designs", {"name": "", "kind": KIND, "sutra": OUTLINE})
    assert made["http"] == 201, made
    designs.append(made["id"])
    pg.goto(stack + "/designer/outline?kind=index-membership&id=SP500&design=" + made["id"])
    wait(pg, "document.querySelector('[data-ol-rev]')")
    titles = lambda: pg.evaluate("[...document.querySelectorAll('[data-ol-panel] .dt-oname')].map(t => t.textContent)")  # noqa: E731
    first = titles()
    assert first[:4] == ["Member count", "SIC divisions", "Members' revenue", "Members"]
    assert pg.locator('[data-ol-panel="members"] .dt-odetail').inner_text().startswith("A table of")
    # reorder: drag the third metric above the first (its row's top edge: before it; its middle would be into it, which only a table takes)
    rev = pg.get_attribute("[data-outline]", "data-ol-rev")
    pg.locator('[data-ol-panel="revenue"] .dt-oname').drag_to(pg.locator('[data-ol-panel="count"]'), target_position={"x": 40, "y": 2})
    wait(pg, f"document.querySelector('[data-outline]').getAttribute('data-ol-rev') !== '{rev}'")
    assert titles()[:3] == ["Members' revenue", "Member count", "SIC divisions"]
    # nest: drop the 7-day metric on the members table's "opens on a click" line, say where, Make it so
    rev = pg.get_attribute("[data-outline]", "data-ol-rev")
    pg.locator('[data-ol-panel="count"] .dt-oname').drag_to(pg.locator('[data-ol-nest="members"]'))
    pg.select_option("[data-ol-place]", "detail-below")
    pg.click("[data-ol-nest-apply]")
    wait(pg, f"document.querySelector('[data-outline]').getAttribute('data-ol-rev') !== '{rev}' && document.querySelector('[data-ol-child=\"count\"]')")
    assert "opens below the table" in pg.locator('[data-ol-child="count"] .dt-odetail').inner_text()
    # the live preview: a click on a member opens it below the table
    fr = pg.frame_locator("[data-ol-preview]")
    wait(pg, "!!(document.querySelector('[data-ol-preview]').contentWindow.Drishti && document.querySelector('[data-ol-preview]').contentWindow.Drishti.wire && document.querySelector('[data-ol-preview]').contentDocument.querySelector('#p-members tbody tr[data-ev]'))")
    fr.locator("#p-members tbody tr[data-ev] td:nth-child(3)").first.click()
    wait(pg, "[...document.querySelector('[data-ol-preview]').contentDocument.querySelectorAll('[data-panel=\"count\"]')].some(e => e.offsetParent)")
    pg.evaluate("window.scrollTo(0, 0)")
    pg.screenshot(path=str(IMG / "outline.jpg"), type="jpeg", quality=80, full_page=False)
    # un-nest: pick the child, press Un-nest; it is back on the page
    rev = pg.get_attribute("[data-outline]", "data-ol-rev")
    pg.click('[data-ol-child="count"] .dt-oname')
    pg.click("[data-ol-unnest]")
    wait(pg, f"document.querySelector('[data-outline]').getAttribute('data-ol-rev') !== '{rev}' && document.querySelector('[data-ol-panel=\"count\"]')")
    assert pg.locator('[data-ol-child="count"]').count() == 0
    # add a section, then move a panel into it from its settings
    rev = pg.get_attribute("[data-outline]", "data-ol-rev")
    pg.once("dialog", lambda d: d.accept("Risk"))
    pg.click("[data-ol-add-section]")
    wait(pg, f"document.querySelector('[data-outline]').getAttribute('data-ol-rev') !== '{rev}' && document.querySelector('[data-ol-sec=\"risk\"]')")
    rev = pg.get_attribute("[data-outline]", "data-ol-rev")
    pg.locator('[data-ol-panel="divisions"] .dt-oname').click()
    pg.select_option("[data-ol-set-section]", "risk")
    wait(pg, f"document.querySelector('[data-outline]').getAttribute('data-ol-rev') !== '{rev}' && document.querySelector('[data-ol-panel=\"divisions\"][data-ol-in=\"risk\"]')")
    wait(pg, "!!document.querySelector('[data-ol-preview]').contentDocument.querySelector('[data-sg-section=\"risk\"] #p-divisions')")
    doc = pg.locator("[data-ol-sutra]").text_content()
    assert "sections:" in doc and "section: risk" in doc
    # the outline's keys: Alt+Down moves the picked panel below its neighbour
    before, rev = titles(), pg.get_attribute("[data-outline]", "data-ol-rev")
    pg.locator('[data-ol-panel] .dt-oname').first.click()
    pg.keyboard.press("Alt+ArrowDown")
    wait(pg, f"document.querySelector('[data-outline]').getAttribute('data-ol-rev') !== '{rev}'")
    assert titles()[:2] == [before[1], before[0]], (before, titles())
    assert json.loads(json.dumps(pg.evaluate("document.documentElement.scrollWidth <= window.innerWidth + 1")))
    pg.click("[data-ol-cancel]")
    pg.wait_for_load_state()
    pg.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
