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

"""Rupaka phase 3 in Chromium, over the real server and console (tests/rupaka_report_stack.py: ports 18990 and 17990, security on, a small file lake read through the
connector the shipped sample dataset ``trades-basic`` names; two business days of 60 trades with figures this test computes for itself): the sample report
"Trades overview" is opened and its cards, bar, line, table and slicer add up; clicking a bar filters (or highlights) the rest; drill-down, show-the-rows and
show-as-table; the page tabs and a bookmark; the keyboard; a phone (390 px); and the designer: drag a field to make a visual, change a well, add a filter, check,
save, undo and redo, the YAML tab both ways, moving and resizing from the keyboard.

Skipped when Playwright, Chromium or the built server jar is missing, or a scratch port is in use. Never run with pytest -n (the ports are fixed)."""
import testenv  # noqa: E402 - a missing artefact fails in a drill, skips elsewhere (tools/testenv.py)
import json
import re

import pytest
import rupaka_assets as RA

pytest.importorskip("playwright.sync_api", reason="needs Playwright (pip install playwright)")
from playwright.sync_api import expect, sync_playwright  # noqa: E402

import rupaka_report_stack  # noqa: E402
from rupaka_report_helpers import card_number, card_value, chart, clean, click_mark, control, control_options, control_values, open_report, pick_in_control, row_settled, settled, sign_in, figure, table_rows  # noqa: E402
from rupaka_report_stack import trade  # noqa: E402
from select_helpers import has_option

pytestmark = RA.requires_rupaka_pages     # the module's pages are the rupaka console part's (tests/rupaka_assets.py)

REPORT = rupaka_report_stack.REPORT
DAY = "2026-10-08"


@pytest.fixture(scope="module")
def stack(tmp_path_factory):
    s = rupaka_report_stack.ReportStack(tmp_path_factory).start()
    yield s
    s.close()


@pytest.fixture(scope="module")
def browser(stack):
    with sync_playwright() as p:
        try:
            b = p.chromium.launch()
        except Exception as e:  # noqa: BLE001
            testenv.missing(f"needs Playwright's Chromium: {str(e)[:100]}")
        yield b
        b.close()


def day_trades(day=DAY):
    return [trade(day, i) for i in range(60)]


def by(key, measure, rows=None):
    out = {}
    for t in rows or day_trades():
        out[t[key]] = out.get(t[key], 0) + t[measure]
    return out


# ---- the viewer -------------------------------------------------------------------------------------------------------------

# What sticks out past the right edge (named in a failure, to say where to look).
WIDE = """() => [...document.querySelectorAll('body *')].filter(e => e.getBoundingClientRect().right > document.documentElement.clientWidth + 1
  && !e.closest('[hidden]') && getComputedStyle(e).position !== 'fixed'
  && !(e.parentElement && e.parentElement.closest('*') && (function (p) { for (; p && p !== document.body; p = p.parentElement) { if (/auto|scroll|hidden/.test(getComputedStyle(p).overflowX)) return true; } return false; })(e.parentElement))).slice(0, 6)
  .map(e => e.tagName.toLowerCase() + '.' + String(e.className).trim().split(/\\s+/)[0] + ' ' + Math.round(e.getBoundingClientRect().right))"""

def test_the_overview_opens_and_every_figure_adds_up(stack, browser):
    page = sign_in(browser, "rita")
    open_report(page, REPORT)
    settled(page)
    rows = day_trades()
    assert card_value(page, "trades") == 60
    assert card_value(page, "notional") == sum(t["notional"] for t in rows)
    assert card_value(page, "mtm") == sum(t["mtm"] for t in rows)
    assert card_number(page, "average") == pytest.approx(sum(t["mtm"] for t in rows) / 60)
    bar = chart(page, "by-desk")
    want = by("desk", "mtm")
    assert dict(zip(bar["categories"], bar["series"][0]["values"])) == want
    assert list(bar["series"][0]["values"]) == sorted(want.values(), reverse=True)                   # ranked by the measure, largest first
    assert chart(page, "by-date")["categories"] == [DAY]
    table = page.locator('[data-visual="rows"] table.dv-tbl tbody tr')                              # the table, drawn by the Sutra painter
    expect(table).to_have_count(3)
    assert [r[0] for r in table_rows(page, "rows")] == sorted(want)
    assert control_options(page, OVERVIEW_CCY) == sorted({t["currency"] for t in rows})              # the slicer is a control of the page's controls row (A9b)
    expect(page.locator('[data-visual="currency"]')).to_have_count(0)                                # and no frame of the grid
    foot = page.locator('[data-visual="by-desk"] .bi-vis-foot').inner_text()
    assert re.search(r"3 rows · [\d.]+ ms|3 rows · from the cache", foot) and "columns" in foot          # the query time and the layer are under every visual
    clean(page)


def test_clicking_a_bar_filters_the_other_visuals_and_clearing_restores_them(stack, browser):
    page = sign_in(browser, "rita")
    open_report(page, REPORT)
    settled(page)
    fx = [t for t in day_trades() if t["desk"] == "DESK-FX"]
    click_mark(page, "by-desk", "DESK-FX")
    expect(page.locator('[data-chip="selection"]')).to_contain_text("DESK-FX")
    settled(page)
    assert card_value(page, "trades") == 20
    assert card_value(page, "mtm") == sum(t["mtm"] for t in fx)
    assert card_value(page, "notional") == sum(t["notional"] for t in fx)
    expect(page.locator('[data-visual="rows"] table.dv-tbl tbody tr')).to_have_count(1)
    bar = chart(page, "by-desk")
    assert bar["series"][0]["opacity"].count(0.35) == 2 and bar["series"][0]["opacity"].count(1) == 1       # the other bars are dimmed, the chosen one is not
    page.click('[data-visual="by-desk"] [data-act="clear"]')
    settled(page)
    assert card_value(page, "trades") == 60
    expect(page.locator('[data-chip="selection"]')).to_have_count(0)
    clean(page)


def test_a_mark_can_also_highlight_instead_of_filtering(stack, browser):
    page = sign_in(browser, "rita")
    open_report(page, REPORT)
    settled(page)
    bodies = []
    page.on("request", lambda r: bodies.append(r.post_data) if "/reports/" in r.url and r.method == "POST" else None)
    page.select_option("[data-mode]", "highlight")
    click_mark(page, "by-desk", "DESK-FX")
    page.wait_for_function("() => document.querySelector('[data-chip=selection]')")
    page.wait_for_timeout(800)
    asked = [json.loads(b) for b in bodies if b]
    assert asked and all(a["state"]["selections"][0]["highlight"] is True for a in asked)                # the state says highlight, not filter
    assert card_value(page, "trades") == 60 or card_value(page, "trades") == 20                          # a card cannot draw a highlight: it is filtered
    assert chart(page, "by-date")["series"][0]["values"] != []
    clean(page)


def test_drill_down_follows_the_hierarchy_and_up_comes_back(stack, browser):
    page = sign_in(browser, "rita")
    open_report(page, REPORT)
    settled(page)
    expect(page.locator('[data-visual="by-desk"] [data-act="drill-down"]')).to_be_disabled()           # nothing chosen yet
    click_mark(page, "by-desk", "DESK-FI")
    page.click('[data-visual="by-desk"] [data-act="drill-down"]')
    page.wait_for_function("() => document.querySelector('[data-visual=by-desk] .bi-vis-title').textContent.includes('DESK-FI')")
    settled(page)
    bar = chart(page, "by-desk")
    fi = [t for t in day_trades() if t["desk"] == "DESK-FI"]
    assert dict(zip(bar["categories"], bar["series"][0]["values"])) == by("book", "mtm", fi)               # books of that desk only
    expect(page.locator('[data-visual="by-desk"] [data-act="drill-down"]')).to_be_disabled()              # the hierarchy has no more levels
    page.click('[data-visual="by-desk"] [data-act="drill-up"]')
    settled(page)
    assert set(chart(page, "by-desk")["categories"]) == {"DESK-FX", "DESK-FI", "DESK-EQD"}
    clean(page)


#: the control id of the overview's currency slicer (the report's Sutra control: <page>_<slicer>)
OVERVIEW_CCY = "overview_currency"


def test_a_slicer_filters_the_page_and_reset_clears_it(stack, browser):
    page = sign_in(browser, "rita")
    open_report(page, REPORT)
    row_settled(page)
    pick_in_control(page, OVERVIEW_CCY, "USD")
    row_settled(page)
    assert card_value(page, "trades") == 20
    usd = [t for t in day_trades() if t["currency"] == "USD"]
    assert card_value(page, "notional") == sum(t["notional"] for t in usd)
    assert set(chart(page, "by-desk")["categories"]) == {t["desk"] for t in usd}
    expect(page.locator('[data-chip="slicer"]')).to_contain_text("USD")
    assert control_values(page, OVERVIEW_CCY) == ["USD"]
    assert len(control_options(page, OVERVIEW_CCY)) == 3                                                # a slicer lists every value, not only the chosen
    page.click("[data-reset]")
    row_settled(page)
    assert card_value(page, "trades") == 60
    assert control_values(page, OVERVIEW_CCY) == []                                                     # Reset: the row shows the server's (empty) choice
    expect(page.locator('[data-chip="slicer"]')).to_have_count(0)
    clean(page)


# ---- the controls row (A9b): a pick -> Elements' bind -> the page route -> the server's slicers -> every question ---------------------------------------------

CONTROLS_ROW = """\
report: controls-row
model: test-trades-basic@1
bookmarks:
  - { name: USD only, page: main, slicers: { cur-main: [USD] } }
pages:
  - id: main
    title: Main
    visuals:
      - { id: cur-main, type: slicer, title: Currency, at: { x: 0, y: 0, w: 12, h: 2 }, wells: { field: [trade.CURRENCY] }, format: { syncGroup: ccy } }
      - { id: trades, type: card, title: Trades, at: { x: 0, y: 2, w: 4, h: 2 }, wells: { values: [Trades] } }
      - { id: by-desk, type: bar, title: By desk, at: { x: 4, y: 2, w: 8, h: 4 }, wells: { axis: [trade.DESK], values: [Trades] } }
  - id: second
    title: Second
    visuals:
      - { id: cur-second, type: slicer, title: Currency, at: { x: 0, y: 0, w: 4, h: 2 }, wells: { field: [trade.CURRENCY] }, format: { syncGroup: ccy } }
      - { id: trades-2, type: card, title: Trades, at: { x: 4, y: 0, w: 4, h: 2 }, wells: { values: [Trades] } }
  - id: detail
    title: Desk detail
    drillthrough: { fields: [trade.DESK] }
    visuals:
      - { id: trades-3, type: card, title: Trades, at: { x: 0, y: 0, w: 4, h: 2 }, wells: { values: [Trades] } }
"""
#: the one control of the sync group ccy (the first slicer's control id, on both pages)
CCY = "main_cur_main"
_ROW = {}


def controls_report(page):
    """The controls-row report, made once per run in wes's workspace (shared reading: rita reads the same item as its author here)."""
    if "id" not in _ROW:
        page.goto(rupaka_report_stack.CONSOLE_URL + "/bi/designer")
        made = page.evaluate("""async (body) => { const r = await fetch('/bi/api/workspaces/me/items', {method: 'POST', headers: {'Content-Type': 'application/json'},
            body: JSON.stringify({kind: 'report', title: 'Controls row', description: '', body})}); return await r.json(); }""", CONTROLS_ROW)
        _ROW["id"] = made["id"]
    return _ROW["id"]


def test_the_slicers_are_one_controls_row_a_sync_group_holds_across_pages_and_a_drill_through_keeps_them(stack, browser):
    page = sign_in(browser, "wes")
    rid = controls_report(page)
    open_report(page, rid)
    row_settled(page)
    rows = day_trades()
    asked = []
    page.on("request", lambda r: asked.append((r.url, r.post_data)) if r.method == "POST" and "/pages/" in r.url else None)
    expect(page.locator(".bi-vis-slicer, [data-visual='cur-main']")).to_have_count(0)                      # no slicer frame on the grid
    assert page.evaluate("getComputedStyle(document.querySelector('[data-visual=\"trades\"]')).gridRowStart") == "1"     # the slicer's rows are dropped
    pick_in_control(page, CCY, "USD")
    row_settled(page)
    assert page.evaluate("(c) => document.querySelector('[data-controls] [data-ctl=\"' + c + '\"]').contains(document.activeElement)", CCY)     # the row was reconciled in place: focus kept
    usd = [t for t in rows if t["currency"] == "USD"]
    assert card_value(page, "trades") == len(usd)
    body = json.loads([b for u, b in asked if u.endswith("/pages/main/view")][-1])
    assert body["panels"] == [] and body["controls"] == {CCY: "USD"}                                  # the pick went to the page route: the controls row only
    # a sync group is one control: the second page shows the choice and is asked under it
    page.click('[data-pages] [data-page="second"]')
    row_settled(page)
    assert control_values(page, CCY) == ["USD"]
    assert card_value(page, "trades-2") == len(usd)
    page.click('[data-pages] [data-page="main"]')
    row_settled(page)
    # a slicer then a drill-through: the carried desk and the slicer's choice both hold on the target page
    click_mark(page, "by-desk", "DESK-FX")
    page.click('[data-visual="by-desk"] [data-act="drill-through"][data-page="detail"]')
    page.wait_for_url("**/detail?carry=*")
    row_settled(page)
    expect(page.locator('[data-chip="carry"]')).to_contain_text("DESK-FX")
    expect(page.locator('[data-chip="slicer"]')).to_contain_text("USD")
    assert card_value(page, "trades-3") == len([t for t in usd if t["desk"] == "DESK-FX"])
    clean(page)


def test_a_bookmark_and_reset_go_through_the_page_route_and_the_row_shows_the_servers_values(stack, browser):
    page = sign_in(browser, "wes")
    rid = controls_report(page)
    open_report(page, rid)
    row_settled(page)
    rows = day_trades()
    assert card_value(page, "trades") == len(rows)
    pick_in_control(page, CCY, "EUR")
    row_settled(page)
    page.click("[data-bookmarks]")
    page.click('[role=menuitemradio][data-bookmark="USD only"]')
    row_settled(page)
    assert control_values(page, CCY) == ["USD"]                                                       # the bookmark's choice, as the server answered it (not EUR + USD)
    assert card_value(page, "trades") == len([t for t in rows if t["currency"] == "USD"])
    expect(page.locator('[data-chip="slicer"]')).to_have_text(re.compile(r"Currency: USD$"))
    page.click("[data-reset]")
    row_settled(page)
    assert control_values(page, CCY) == []
    expect(page.locator('[data-visual="trades"]')).not_to_contain_text("DRS-9083")                   # no replaced question's error: the newest answer is the one drawn
    assert card_value(page, "trades") == len(rows)
    clean(page)


def test_a_slicer_and_a_cross_filter_hold_together_and_the_alert_and_export_carry_the_servers_slicers(stack, browser):
    page = sign_in(browser, "wes")
    rid = controls_report(page)
    open_report(page, rid)
    row_settled(page)
    rows = day_trades()
    pick_in_control(page, CCY, "GBP")
    row_settled(page)
    gbp = [t for t in rows if t["currency"] == "GBP"]
    desk = sorted({t["desk"] for t in gbp})[0]
    assert set(chart(page, "by-desk")["categories"]) == {t["desk"] for t in gbp}                     # the bar is asked under the slicer
    click_mark(page, "by-desk", desk)
    row_settled(page)
    assert card_value(page, "trades") == len([t for t in gbp if t["desk"] == desk])                    # the slicer and the selection both narrow the card
    expect(page.locator('[data-chip="selection"]')).to_contain_text(desk)
    assert control_values(page, CCY) == ["GBP"]
    st = page.evaluate("window.Drishti.bi.reportView.state()")                                       # what export and subscribe send: the server's slicers (the sync group set both)
    assert st["slicers"] == {"cur-main": ["GBP"], "cur-second": ["GBP"]}, st
    with page.expect_navigation(url=re.compile(r"/alerts/new\?")):
        page.click('[data-visual="trades"] [data-act="alert-me"]')
    from urllib.parse import parse_qs, urlparse
    carried = json.loads(parse_qs(urlparse(page.url).query)["state"][0])
    assert carried["slicers"] == {"cur-main": ["GBP"], "cur-second": ["GBP"]} and carried["selections"][0]["values"] == [desk], carried
    page.go_back()
    clean(page)



def test_show_the_rows_and_show_as_a_table(stack, browser):
    page = sign_in(browser, "rita")
    open_report(page, REPORT)
    settled(page)
    click_mark(page, "by-desk", "DESK-EQD")
    expect(page.locator('[data-chip="selection"]')).to_contain_text("DESK-EQD")                      # the selection is made and the visuals answered it
    settled(page)
    page.click('[data-visual="by-desk"] [data-act="rows"]')
    page.wait_for_selector('[data-visual="by-desk"] .dg-row')
    expect(page.locator('[data-visual="by-desk"] [aria-rowcount="21"]')).to_have_count(1)                # the 20 trades of that desk (and the heading), every column of the table
    head = page.locator('[data-visual="by-desk"] .dg-hcell .dg-hlabel').all_inner_texts()
    page.eval_on_selector('[data-visual="by-desk"] .dg-scroll', "e => { e.scrollLeft = e.scrollWidth; }")    # the grid draws the columns in view
    page.evaluate("() => new Promise((r) => requestAnimationFrame(() => requestAnimationFrame(r)))")       # its next frame, drawn after the scroll
    head += page.locator('[data-visual="by-desk"] .dg-hcell .dg-hlabel').all_inner_texts()
    assert "TRADE_ID" in " ".join(head) and "DESK" in " ".join(head) and "MTM_IN_MILLIONS" in " ".join(head)
    page.click('[data-visual="by-desk"] [data-act="rows"]')
    page.wait_for_selector('[data-visual="by-desk"] :is(.bi-chart, .dv-report-chart, .dv-chart)')
    page.click('[data-visual="by-date"] [data-act="as-table"]')
    expect(page.locator('[data-visual="by-date"] .dg-row')).to_have_count(1)
    page.click('[data-visual="by-date"] [data-act="as-table"]')
    page.wait_for_selector('[data-visual="by-date"] :is(.bi-chart, .dv-report-chart, .dv-chart)')
    clean(page)


def test_the_page_tabs_the_matrix_with_subtotals_and_a_bookmark(stack, browser):
    page = sign_in(browser, "rita")
    open_report(page, REPORT)
    settled(page)
    page.click('[data-pages] [data-page="products"]')
    page.wait_for_url("**/products")
    settled(page)
    rows = day_trades()
    donut = chart(page, "share")
    assert round(sum(donut["series"][0]["values"])) == sum(t["notional"] for t in rows)
    matrix = page.locator('[data-visual="matrix"]')
    expect(matrix.locator("table.dv-tbl tbody tr")).to_have_count(3)
    total = matrix.locator("table.dv-tbl tfoot tr.dv-total")                                           # the Sutra matrix's grand-total line: Trades and MTM for each currency, then the row total
    assert total.locator("td").first.inner_text() == "20"
    cells = [figure(c.inner_text()) for c in total.locator("td").all()]
    assert int(cells[-1]) == sum(t["mtm"] for t in rows)                                                  # the grand total is the sum of the rows
    page.go_back()
    page.wait_for_selector('[data-visual="by-desk"] :is(.bi-chart, .dv-report-chart, .dv-chart)')
    page.click("[data-bookmarks]")                                                                        # the star: one menu of the report's bookmarks
    page.click('[role=menuitemradio][data-bookmark="FX desk only"]')
    settled(page)
    assert card_value(page, "trades") == 20
    expect(page.locator('[data-chip="carry"]')).to_contain_text("DESK-FX")
    clean(page)


def test_the_keyboard_selects_a_mark_clears_it_and_switches_to_the_table(stack, browser):
    page = sign_in(browser, "rita")
    open_report(page, REPORT)
    settled(page)
    page.locator('[data-visual="by-desk"] :is(.bi-chart, .dv-report-chart, .dv-chart)').focus()
    page.keyboard.press("ArrowDown")
    first = chart(page, "by-desk")["categories"][0]
    page.keyboard.press("Enter")
    expect(page.locator('[data-chip="selection"]')).to_contain_text(first)
    page.locator('[data-visual="by-desk"]').focus()
    page.keyboard.press("Escape")
    expect(page.locator('[data-chip="selection"]')).to_have_count(0)
    page.keyboard.press("t")
    page.wait_for_selector('[data-visual="by-desk"] .dg-row')
    page.locator('[data-visual="rows"] .dv-tbl-scroll').focus()                                           # the grid by the keyboard: the first row, Enter
    page.keyboard.press("ArrowDown")
    page.keyboard.press("Enter")
    expect(page.locator('[data-chip="selection"]')).to_have_count(1)                                       # a table row selects too
    clean(page)


def test_a_phone_shows_one_column_without_sideways_scroll_and_finger_sized_buttons(stack, browser):
    page = sign_in(browser, "rita", viewport={"width": 390, "height": 844}, has_touch=True, is_mobile=True)
    open_report(page, REPORT)
    settled(page)
    assert page.evaluate("document.documentElement.scrollWidth <= window.innerWidth + 1"), ("the page scrolls sideways", page.evaluate(WIDE))
    xs = page.evaluate("[...document.querySelectorAll('.bi-vis')].map(v => Math.round(v.getBoundingClientRect().left))")
    assert len(set(xs)) == 1, xs                                                                         # one column
    ys = page.evaluate("[...document.querySelectorAll('.bi-vis')].map(v => Math.round(v.getBoundingClientRect().top))")
    assert ys == sorted(ys)                                                                              # in reading order
    for sel in ('[data-visual="by-desk"] .bi-vis-btn', "[data-reset]:not([hidden])", "[data-pages] a"):
        for el in page.locator(sel).all():
            if el.is_visible():
                assert el.bounding_box()["height"] >= 43, (sel, el.bounding_box())
    click_mark(page, "by-desk", "DESK-FX", tap=True)
    expect(page.locator('[data-chip="selection"]')).to_have_count(1)
    clean(page)


def test_a_missing_report_says_so_with_its_code(stack, browser):
    page = sign_in(browser, "ann")
    open_report(page, REPORT)
    settled(page)
    page.goto(rupaka_report_stack.CONSOLE_URL + "/bi/r/file:report:no-such-report")
    expect(page.locator("[data-msg]")).to_contain_text("DRS-9001")


# ---- the designer -----------------------------------------------------------------------------------------------------------

def new_draft(page):
    page.goto(rupaka_report_stack.CONSOLE_URL + "/bi/designer")
    page.wait_for_function(has_option("[data-new-dataset]", "mq:test-trades-basic@1"))
    page.select_option("[data-new-dataset]", "mq:test-trades-basic@1")
    page.fill("[data-new-title]", "Designer test")
    page.click("[data-new] button[type=submit]")
    page.wait_for_selector("[data-design-root][data-ready=yes]", timeout=30000)
    # the Fields pane is still: the line naming the reports the model affects lands after ready and moves the list down a row, so a
    # drag started before it picked the field above (Notional for MTM: the flake of 2026-10-24)
    page.wait_for_selector(".bi-pane-fields[data-fields-settled=yes]")
    return page.url.rsplit("/", 1)[1]


def model(page):
    return page.evaluate("window.Drishti.bi.design.model")


def test_designer_drag_a_field_makes_the_best_visual_and_another_field_improves_it(stack, browser):
    page = sign_in(browser, "wes")
    new_draft(page)
    expect(page.locator("[data-canvas-empty]")).to_be_visible()
    page.drag_and_drop('[data-field="MTM"]', "[data-canvas-grid]", target_position={"x": 80, "y": 40})
    page.wait_for_selector('.bi-dvis[data-type="card"]')
    page.wait_for_selector('.bi-dvis .dv-metric-value')
    assert card_value(page, "card-1") == sum(t["mtm"] for t in day_trades())                              # real data while designing
    expect(page.locator("[data-canvas-empty]")).to_be_hidden()
    page.drag_and_drop('[data-field="trade.DESK"]', ".bi-dvis")                                           # a category with the measure: a bar
    page.wait_for_selector('.bi-dvis[data-type="bar"]')
    settled_design(page)
    page.wait_for_function("() => { const el = document.querySelector('.bi-dvis :is(.bi-chart, .dv-report-chart, .dv-chart)'); return !!el && !!window.echarts && !!echarts.getInstanceByDom(el); }", timeout=30000)          # the Sutra painter draws its chart after the frame settles
    bar = page.evaluate("(() => { const c = echarts.getInstanceByDom(document.querySelector('.bi-dvis :is(.bi-chart, .dv-report-chart, .dv-chart)')); return c.getOption().yAxis[0].data; })()")
    assert sorted(bar) == ["DESK-EQD", "DESK-FI", "DESK-FX"]
    assert re.search(r"\d+ ms|from the cache", page.locator(".bi-dvis .bi-vis-foot").inner_text())         # the query time is shown on the visual
    assert model(page)["pages"][0]["visuals"][0]["wells"] == {"axis": ["trade.DESK"], "values": ["MTM"]}
    clean(page)


def settled_design(page):
    page.wait_for_function("() => !document.querySelector('.bi-dvis.bi-vis-busy') && [...document.querySelectorAll('.bi-dvis')].every(v => v.querySelector('.bi-vis-ms') || v.querySelector('.bi-dropnote') || v.querySelector('.bi-vis-error') || v.classList.contains('bi-vis-failed') || v.querySelector('.bi-text,.bi-button,.bi-picture'))", timeout=30000)


def test_designer_change_a_well_set_a_filter_check_save_and_reload(stack, browser):
    page = sign_in(browser, "wes")
    draft = new_draft(page)
    page.drag_and_drop('[data-field="trade.DESK"]', "[data-canvas-grid]", target_position={"x": 60, "y": 40})
    page.wait_for_selector('.bi-dvis[data-type="table"]')
    page.click('[data-types] [data-type="bar"]')                                                              # change the visual's type: the fields follow
    settled_design(page)
    page.select_option('[data-add="values"]', "Notional")                                                  # a well, by the select (no dragging)
    settled_design(page)
    assert model(page)["pages"][0]["visuals"][0]["wells"]["values"] == ["Notional"]
    page.select_option('[data-add="values"]', "Trades")
    settled_design(page)
    assert model(page)["pages"][0]["visuals"][0]["wells"]["values"] == ["Notional", "Trades"]
    page.click('[data-remove="Trades"]')
    assert model(page)["pages"][0]["visuals"][0]["wells"]["values"] == ["Notional"]
    # a page filter: currency is one of USD
    page.click('[data-scope="page"] [data-add-filter]')
    page.select_option('[data-filter-editor] [name="field"]', "trade.CURRENCY")
    page.fill('[data-filter-editor] [name="values"]', "USD")
    page.click('[data-filter-editor] button[type=submit]')
    settled_design(page)
    assert model(page)["pages"][0]["filters"] == [{"field": "trade.CURRENCY", "op": "in", "values": ["USD"]}]
    usd = [t for t in day_trades() if t["currency"] == "USD"]
    page.wait_for_function("() => { const el = document.querySelector('.bi-dvis :is(.bi-chart, .dv-report-chart, .dv-chart)'); return !!el && !!window.echarts && !!echarts.getInstanceByDom(el); }", timeout=30000)          # the Sutra painter draws its chart after the frame settles
    bar = page.evaluate("(() => { const c = echarts.getInstanceByDom(document.querySelector('.bi-dvis :is(.bi-chart, .dv-report-chart, .dv-chart)')); return [c.getOption().yAxis[0].data, c.getOption().series[0].data.map(d => d.value)]; })()")
    assert dict(zip(*bar)) == by("desk", "notional", usd)                                                  # the filter reached the data
    page.click("[data-check]")
    page.wait_for_selector("[data-check-list] li")
    assert "no title and no alt text" in page.locator("[data-check-list]").inner_text()                    # a basic accessibility check
    page.click("[data-ptab='format']")
    page.fill("[data-format-title]", "Notional by desk, USD")
    page.press("[data-format-title]", "Enter")
    page.click("[data-save]")
    expect(page.locator("[data-status]")).to_have_text("Saved")
    page.goto(rupaka_report_stack.CONSOLE_URL + "/bi/design/" + draft)
    page.wait_for_selector("[data-design-root][data-ready=yes]")
    saved = model(page)["pages"][0]
    model_id = saved["visuals"][0]["id"]
    assert model_id == "bar-1"                                                                            # changing the type renamed the visual too
    assert saved["filters"][0]["values"] == ["USD"] and saved["visuals"][0]["title"] == "Notional by desk, USD"
    page.goto(f"{rupaka_report_stack.CONSOLE_URL}/bi/r/{draft}")                                                              # and the viewer draws the saved draft
    page.wait_for_selector("[data-ready=yes]")
    settled(page)
    drawn = chart(page, model_id)
    assert dict(zip(drawn["categories"], drawn["series"][0]["values"])) == by("desk", "notional", usd)
    clean(page)


def test_designer_undo_redo_and_the_yaml_tab_work_both_ways(stack, browser):
    page = sign_in(browser, "wes")
    new_draft(page)
    page.drag_and_drop('[data-field="Trades"]', "[data-canvas-grid]", target_position={"x": 40, "y": 30})
    page.wait_for_selector('.bi-dvis[data-type="card"]')
    page.click("[data-undo]")
    expect(page.locator(".bi-dvis")).to_have_count(0)
    page.click("[data-redo]")
    expect(page.locator(".bi-dvis")).to_have_count(1)
    page.keyboard.press("Control+z")
    expect(page.locator(".bi-dvis")).to_have_count(0)
    page.keyboard.press("Control+y")
    expect(page.locator(".bi-dvis")).to_have_count(1)
    # canvas to YAML
    page.click('[data-tab="yaml"]')
    page.wait_for_function("() => document.querySelector('.CodeMirror').CodeMirror.getValue().includes('values:')")
    text = page.evaluate("document.querySelector('.CodeMirror').CodeMirror.getValue()")
    assert "type: card" in text and "wells: { values: [Trades] }" in text
    # YAML to canvas: a second visual typed in the text appears on the canvas, and Undo takes it away again
    edited = text.replace("    visuals:\n", "    visuals:\n      - id: typed\n        type: card\n        title: Typed in YAML\n        at: { x: 6, y: 0, w: 3, h: 2 }\n        wells: { values: [MTM] }\n", 1) if "    visuals:\n" in text else text
    page.evaluate("t => document.querySelector('.CodeMirror').CodeMirror.setValue(t)", edited)
    page.wait_for_function("() => window.Drishti.bi.design.model.pages[0].visuals.length === 2", timeout=10000)
    page.click('[data-tab="canvas"]')
    expect(page.locator('.bi-dvis[data-visual="typed"]')).to_be_visible()
    # a mistake in the YAML is reported with its code and does not change the canvas
    page.click('[data-tab="yaml"]')
    page.evaluate("t => document.querySelector('.CodeMirror').CodeMirror.setValue(t)", edited.replace("values: [MTM]", "values: [Nonsense]"))
    page.wait_for_selector('[data-yaml-problems] [data-code="DRS-9031"]')
    page.click('[data-tab="canvas"]')
    expect(page.locator(".bi-dvis")).to_have_count(2)
    clean(page)


def test_designer_move_resize_duplicate_and_delete_from_the_keyboard(stack, browser):
    page = sign_in(browser, "wes")
    new_draft(page)
    page.drag_and_drop('[data-field="Notional"]', "[data-canvas-grid]", target_position={"x": 20, "y": 20})
    page.wait_for_selector('.bi-dvis[data-type="card"]')
    box = page.locator(".bi-dvis").first
    at0 = model(page)["pages"][0]["visuals"][0]["at"]
    box.focus()
    page.keyboard.press("ArrowRight")
    page.keyboard.press("ArrowDown")
    page.keyboard.press("Shift+ArrowRight")
    page.keyboard.press("Shift+ArrowDown")
    at = model(page)["pages"][0]["visuals"][0]["at"]
    assert (at["x"], at["y"], at["w"], at["h"]) == (at0["x"] + 1, at0["y"] + 1, at0["w"] + 1, at0["h"] + 1)
    page.keyboard.press("Control+d")
    expect(page.locator(".bi-dvis")).to_have_count(2)
    ids = [v["id"] for v in model(page)["pages"][0]["visuals"]]
    assert len(set(ids)) == 2
    xs = page.evaluate("window.Drishti.bi.design.model.pages[0].visuals.map(v => [v.at.x, v.at.y, v.at.w, v.at.h])")
    a, b = xs
    assert not (a[0] < b[0] + b[2] and b[0] < a[0] + a[2] and a[1] < b[1] + b[3] and b[1] < a[1] + a[3]), "the copy overlaps the original"     # the grid settles
    page.keyboard.press("Delete")
    expect(page.locator(".bi-dvis")).to_have_count(1)
    clean(page)


def test_designer_resize_with_the_pointer_snaps_to_the_grid(stack, browser):
    page = sign_in(browser, "wes")
    new_draft(page)
    page.drag_and_drop('[data-field="Notional"]', "[data-canvas-grid]", target_position={"x": 20, "y": 20})
    page.wait_for_selector('.bi-dvis[data-type="card"]')
    handle = page.locator(".bi-dvis [data-dd-edge=se]").first                          # the layout canvas's corner (drishti-designer)
    hb = handle.bounding_box()
    grid = page.locator("[data-canvas-grid]").bounding_box()
    step = (grid["width"] - 11 * 10) / 12 + 10
    page.mouse.move(hb["x"] + 8, hb["y"] + 8)
    page.mouse.down()
    page.mouse.move(hb["x"] + 8 + 2 * step, hb["y"] + 8 + 66 * 2, steps=6)
    page.mouse.up()
    at = model(page)["pages"][0]["visuals"][0]["at"]
    assert at["w"] == 5 and at["h"] == 4, at                                                               # 3 wide and 2 high grew by 2 columns and 2 rows
    handle = page.locator(".bi-dvis .bi-dhandle").first                                                    # and the header moves it
    bb = handle.bounding_box()
    page.mouse.move(bb["x"] + 30, bb["y"] + 10)
    page.mouse.down()
    page.mouse.move(bb["x"] + 30 + 3 * step, bb["y"] + 10, steps=6)
    page.mouse.up()
    assert model(page)["pages"][0]["visuals"][0]["at"]["x"] >= 3
    clean(page)


def test_designer_pages_the_report_settings_and_a_drillthrough_target(stack, browser):
    page = sign_in(browser, "wes")
    new_draft(page)
    page.click("[data-add-page]")
    expect(page.locator("[data-ptabs] [role=tab]")).to_have_count(2)
    page.click("[data-ptab='format']")
    page.fill("input[data-page-title]", "Detail")
    page.press("input[data-page-title]", "Enter")
    page.select_option("[data-page-drill]", "trade.DESK")
    m = model(page)
    assert m["pages"][1]["title"] == "Detail" and m["pages"][1]["drillthrough"] == {"fields": ["trade.DESK"]}
    page.select_option("[data-theme-palette]", "colour-blind")
    assert model(page)["theme"] == {"palette": "colour-blind"}
    page.fill("[data-bookmark-name]", "Start")
    page.click("[data-add-bookmark]")
    assert model(page)["bookmarks"] == [{"name": "Start", "page": "page2"}]
    page.click("[data-delete-page]")
    page.click("[data-confirm-go]")                                                                          # the styled confirm, not a browser dialog
    expect(page.locator("[data-ptabs] [role=tab]")).to_have_count(1)
    clean(page)


def test_a_shipped_report_opens_read_only_and_can_be_saved_as_a_copy(stack, browser):
    page = sign_in(browser, "wes")
    page.goto(f"{rupaka_report_stack.CONSOLE_URL}/bi/design/{REPORT}")
    page.wait_for_selector("[data-design-root][data-ready=yes]", timeout=30000)
    expect(page.locator("[data-readonly]")).to_be_visible()
    expect(page.locator("[data-save]")).to_be_disabled()
    settled_design(page)
    assert page.locator(".bi-dvis").count() == 8                                                           # the whole first page, with data
    page.click("[data-save-copy]")
    page.click("[data-ask-go]")                                                                            # the copy asks which workspace first
    page.wait_for_url("**/bi/design/bi-**")
    page.wait_for_selector("[data-design-root][data-ready=yes]")
    expect(page.locator("[data-readonly]")).to_be_hidden()
    assert "(copy)" in page.locator("[data-title]").inner_text()
    clean(page)


EVERY_TYPE = """rachana: 1
report: every-type
model: test-trades-basic@1
theme: colour-blind
pages:
  - id: all
    title: Every visual
    visuals:
      - { id: bar, type: bar, title: Bar, at: { x: 0, y: 0, w: 4, h: 4 }, wells: { axis: [trade.DESK], values: [MTM] } }
      - { id: column, type: column, title: Column, at: { x: 4, y: 0, w: 4, h: 4 }, wells: { axis: [trade.DESK], legend: [trade.CURRENCY], values: [Notional] }, format: { stacked: true, labels: true } }
      - { id: line, type: line, title: Line, at: { x: 8, y: 0, w: 4, h: 4 }, wells: { axis: [trade.TRADE_DATE], values: [Notional] } }
      - { id: area, type: area, title: Area, at: { x: 0, y: 4, w: 4, h: 4 }, wells: { axis: [trade.TRADE_DATE], values: [Notional] } }
      - { id: combo, type: combo, title: Combo, at: { x: 4, y: 4, w: 4, h: 4 }, wells: { axis: [trade.DESK], values: [Notional], secondary: [MTM] } }
      - { id: scatter, type: scatter, title: Scatter, at: { x: 8, y: 4, w: 4, h: 4 }, wells: { details: [trade.PORTFOLIO], x: [Notional], y: [MTM], size: [Trades] } }
      - { id: pie, type: pie, title: Pie, at: { x: 0, y: 8, w: 3, h: 4 }, wells: { axis: [trade.PRODUCT_TYPE], values: [Notional] } }
      - { id: donut, type: donut, title: Donut, at: { x: 3, y: 8, w: 3, h: 4 }, wells: { axis: [trade.PRODUCT_TYPE], values: [Notional] } }
      - { id: waterfall, type: waterfall, title: Waterfall, at: { x: 6, y: 8, w: 3, h: 4 }, wells: { axis: [trade.DESK], values: [MTM] } }
      - { id: treemap, type: treemap, title: Treemap, at: { x: 9, y: 8, w: 3, h: 4 }, wells: { axis: [trade.DESK, trade.PORTFOLIO], values: [Notional] } }
      - { id: heatmap, type: heatmap, title: Heatmap, at: { x: 0, y: 12, w: 4, h: 4 }, wells: { axis: [trade.DESK], legend: [trade.CURRENCY], values: [Trades] } }
      - { id: card, type: card, title: Card, at: { x: 4, y: 12, w: 2, h: 2 }, wells: { values: [MTM] } }
      - { id: multi, type: multirow-card, title: Multi-row card, at: { x: 6, y: 12, w: 3, h: 3 }, wells: { axis: [trade.DESK], values: [Trades, MTM] } }
      - { id: kpi, type: kpi, title: KPI, at: { x: 9, y: 12, w: 3, h: 3 }, wells: { values: [MTM], target: [Notional] } }
      - { id: gauge, type: gauge, title: Gauge, at: { x: 4, y: 14, w: 2, h: 3 }, wells: { values: [Trades] }, format: { max: 100 } }
      - { id: table, type: table, title: Table, at: { x: 0, y: 16, w: 4, h: 4 }, wells: { columns: [trade.TRADE_ID, trade.DESK, MTM] }, limit: 5 }
      - { id: matrix, type: matrix, title: Matrix, at: { x: 4, y: 17, w: 4, h: 4 }, wells: { rows: [trade.DESK, trade.PORTFOLIO], columns: [trade.CURRENCY], values: [Trades] }, format: { subtotals: true } }
      - { id: s-list, type: slicer, title: List slicer, at: { x: 8, y: 15, w: 2, h: 4 }, wells: { field: [trade.CURRENCY] } }
      - { id: s-drop, type: slicer, title: Dropdown slicer, at: { x: 10, y: 15, w: 2, h: 2 }, wells: { field: [trade.DESK] }, format: { mode: dropdown } }
      - { id: s-range, type: slicer, title: Range slicer, at: { x: 10, y: 17, w: 2, h: 2 }, wells: { field: [trade.NOTIONAL] }, format: { mode: range } }
      - { id: text, type: text, at: { x: 0, y: 20, w: 4, h: 1 }, text: A text visual, format: { size: heading } }
      - { id: image, type: image, at: { x: 4, y: 21, w: 2, h: 2 }, src: /static/img/drishti_icon.png, alt: The Drishti eye }
      - { id: button, type: button, at: { x: 6, y: 21, w: 3, h: 1 }, text: Go to the first page, action: { navigate: all } }
"""


def test_every_visual_type_draws_with_data(stack, browser):
    page = sign_in(browser, "wes")
    page.goto(rupaka_report_stack.CONSOLE_URL + "/bi/designer")
    made = page.evaluate("""async (body) => { const r = await fetch('/bi/api/workspaces/me/items', {method: 'POST', headers: {'Content-Type': 'application/json'},
        body: JSON.stringify({kind: 'report', title: 'Every visual', description: '', body})}); return await r.json(); }""", EVERY_TYPE)
    open_report(page, made["id"])
    settled(page)
    failed = page.evaluate("[...document.querySelectorAll('.bi-vis-failed')].map(v => v.getAttribute('data-visual') + ': ' + v.textContent.slice(0, 160))")
    assert failed == [], failed
    rows = day_trades()
    desks = sorted({t["desk"] for t in rows})
    for vis in ("bar", "column", "line", "area", "combo", "scatter", "pie", "donut", "waterfall", "treemap", "heatmap"):
        assert page.locator(f'[data-visual="{vis}"] :is(.bi-chart, .dv-report-chart, .dv-chart)').count() == 1, vis                 # an ECharts canvas for every chart
    assert sorted(chart(page, "bar")["categories"]) == desks
    col = chart(page, "column")                                                                    # one series per currency, stacked
    assert len(col["series"]) == 3 and sum(sum(v for v in s["values"] if v) for s in col["series"]) == sum(t["notional"] for t in rows)
    combo = chart(page, "combo")
    assert [s["type"] for s in combo["series"]] == ["bar", "line"]                                 # columns and a line on the second axis
    assert len(chart(page, "waterfall")["series"][0]["values"]) == len(desks) + 1                  # a step per desk and the total
    assert card_value(page, "card") == sum(t["mtm"] for t in rows)
    gauge = page.locator('[data-visual="gauge"] [role=meter]')                                      # the Sutra gauge: a meter, no chart canvas
    assert gauge.count() == 1 and gauge.get_attribute("aria-valuenow") == "60"
    kpi = page.locator('[data-visual="kpi"]')                                                       # the KPI says how it stands against its target: the Sutra metric's delta (its sign) and its target line
    assert re.fullmatch(r"[−+-]\d+(\.\d+)?%", kpi.locator(".dv-metric-delta").inner_text().strip()) and "vs target" in kpi.inner_text()
    assert page.locator('[data-visual="multi"] table.dv-tbl tbody tr').count() == 3
    assert page.locator('[data-visual="table"] table.dv-tbl tbody tr').count() == 5                         # 5 rows (the heading is the head)
    matrix = page.locator('[data-visual="matrix"]')
    expect(matrix.locator("tbody tr.dv-group")).to_have_count(3)                                      # a subtotal per desk, collapsible
    matrix.locator('button.dv-twisty[aria-label="Close DESK-FX"]').click()
    expect(matrix.locator("tbody tr", has_text="BOOK-FX")).to_have_count(0)
    matrix.locator('button.dv-twisty[aria-label="Open DESK-FX"]').click()
    expect(matrix.locator("tbody tr", has_text="BOOK-FX")).to_have_count(1)
    assert control_options(page, "all_s_list") == sorted({t["currency"] for t in rows})             # the slicers are controls of the page's row (A9b)
    assert control_options(page, "all_s_drop") == desks                                             # a dropdown slicer is the same multi-select
    assert page.locator('[data-visual^="s-"]').count() == 0
    control(page, "all_s_range").locator('[data-end="from"]').fill("3000000")
    control(page, "all_s_range").locator('[data-end="from"]').press("Tab")
    page.wait_for_function("() => [...document.querySelectorAll('[data-chip=slicer]')].some(c => c.textContent.includes('3000000'))", timeout=30000)
    row_settled(page)
    assert card_value(page, "card") == sum(t["mtm"] for t in rows if t["notional"] >= 3000000)      # a range slicer filters like any other
    assert page.locator('[data-visual="text"] .dv-md :is(h1, h2, h3, h4, h5, h6)').inner_text() == "A text visual"       # a text of size heading is a heading of the Sutra markdown
    assert page.locator('[data-visual="image"] img').get_attribute("alt") == "The Drishti eye"
    page.click('[data-visual="button"] button')
    assert page.url.endswith("/all")
    expect(page.locator("[data-chip]")).to_have_count(1)
    clean(page)


def test_designer_filters_advanced_and_top_n_the_suggestions_and_conditional_colours(stack, browser):
    page = sign_in(browser, "wes")
    new_draft(page)
    page.drag_and_drop('[data-field="trade.DESK"]', "[data-canvas-grid]", target_position={"x": 60, "y": 40})
    page.wait_for_selector('.bi-dvis[data-type="table"]')
    page.drag_and_drop('[data-field="MTM"]', ".bi-dvis")
    page.wait_for_selector('.bi-dvis[data-type="bar"]')
    settled_design(page)
    # an advanced filter on the visual: notional at least 3,000,000
    page.click('[data-scope="visual"] [data-add-filter]')
    page.select_option('[data-filter-editor] [name="field"]', "trade.NOTIONAL")
    page.select_option('[data-filter-editor] [name="mode"]', "advanced")
    page.select_option('[data-filter-editor] [name="op"]', "ge")
    page.fill('[data-filter-editor] [name="v1"]', "3000000")
    page.click('[data-filter-editor] button[type=submit]')
    settled_design(page)
    assert model(page)["pages"][0]["visuals"][0]["filters"] == [{"field": "trade.NOTIONAL", "op": "ge", "values": [3000000]}]
    big = [t for t in day_trades() if t["notional"] >= 3000000]
    page.wait_for_function("() => { const el = document.querySelector('.bi-dvis :is(.bi-chart, .dv-report-chart, .dv-chart)'); return !!el && !!window.echarts && !!echarts.getInstanceByDom(el); }", timeout=30000)          # the Sutra painter draws its chart after the frame settles
    got = page.evaluate("(() => { const o = echarts.getInstanceByDom(document.querySelector('.bi-dvis :is(.bi-chart, .dv-report-chart, .dv-chart)')).getOption(); return [o.yAxis[0].data, o.series[0].data.map(d => d.value)]; })()")
    assert dict(zip(*got)) == by("desk", "mtm", big)
    # top 2 desks by notional, on the report: the pick-from-the-data list is there too
    page.click('[data-scope="report"] [data-add-filter]')
    page.select_option('[data-filter-editor] [name="field"]', "trade.DESK")
    page.click("[data-load-values]")
    page.wait_for_selector("[data-pick-value]")
    assert page.locator("[data-pick-value]").count() == 3
    page.select_option('[data-filter-editor] [name="mode"]', "top")
    page.fill('[data-filter-editor] [name="n"]', "2")
    page.click('[data-filter-editor] button[type=submit]')
    settled_design(page)
    assert model(page)["filters"] == [{"field": "trade.DESK", "op": "top", "n": 2, "by": "Notional", "dir": "desc"}]
    page.wait_for_function("() => { const el = document.querySelector('.bi-dvis :is(.bi-chart, .dv-report-chart, .dv-chart)'); return !!el && !!window.echarts && !!echarts.getInstanceByDom(el); }", timeout=30000)          # the Sutra painter draws its chart after the frame settles
    got = page.evaluate("(() => { const o = echarts.getInstanceByDom(document.querySelector('.bi-dvis :is(.bi-chart, .dv-report-chart, .dv-chart)')).getOption(); return o.yAxis[0].data; })()")
    top2 = sorted(by("desk", "notional").items(), key=lambda kv: -kv[1])[:2]
    assert sorted(got) == sorted(k for k, _ in top2) or sorted(got) == sorted({t["desk"] for t in big} & {k for k, _ in top2})
    # the filter is edited and removed again
    page.click('[data-scope="report"] [data-remove-filter]')
    assert "filters" not in model(page)
    # conditional formatting on the measure (2.4.0: the rules editor of the generated Format pane)
    page.click("[data-ptab='format']")
    page.select_option("[data-add-rule-kind]", "rule")
    page.click("[data-add-rule]")
    rule = model(page)["pages"][0]["visuals"][0]["format"]["rules"][0]
    assert rule["type"] == "rule" and rule["apply"] == "MTM" and rule["op"] == "lt"
    # the YAML tab offers what fits the cursor
    page.click('[data-tab="yaml"]')
    page.evaluate("""() => { const cm = document.querySelector('.CodeMirror').CodeMirror; cm.focus(); const n = cm.lineCount(); cm.setCursor({line: n - 1, ch: 0}); cm.replaceRange('      - { type: ', {line: n - 1, ch: cm.getLine(n - 1).length}); cm.setCursor({line: cm.lineCount() - 1, ch: 100}); }""")
    page.keyboard.press("Control+Space")                                                   # the editor's completion (drishti-inputs' CodeEditor)
    page.wait_for_function("() => [...document.querySelectorAll('.di-complete-pop .di-option-label')].some(b => b.textContent === 'waterfall')", timeout=10000)
    clean(page)


@pytest.mark.parametrize("width,height", [(390, 844), (2560, 1440)])
def test_the_viewer_and_the_designer_do_not_scroll_sideways_on_a_phone_or_a_wide_screen(stack, browser, width, height):
    page = sign_in(browser, "wes", viewport={"width": width, "height": height})
    for path in (f"/bi/r/{REPORT}", f"/bi/design/{REPORT}", "/bi/designer"):
        page.goto(rupaka_report_stack.CONSOLE_URL + path)
        page.wait_for_selector("[data-ready=yes], [data-design-start]", timeout=30000)
        page.wait_for_timeout(1200)
        assert page.evaluate("document.documentElement.scrollWidth <= window.innerWidth + 1"), (f"{path} scrolls sideways at {width}", page.evaluate(WIDE))
    clean(page)


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
