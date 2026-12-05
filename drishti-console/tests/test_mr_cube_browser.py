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

"""The MR cube in a real browser (docs/guides/bi/README.md section 29; docs/architecture/LENSES.md section 6.4), over the market-risk pack's committed VaR data
from the cached demo lake (built once per run), served by its Delta connector, the demo connector off:

- ``MCUBE <GO>`` opens the Pivot's preset mr, the pivot screen on source var with the MR lens: the landing view (desks by risk class), the headline strip, the
  slider and the tabs; no second grid, no script error;
- every cell's VaR shown is the VaR engine's for the cell's scope (``/m/banking/api/var/scope``) to the cent, and a total is never a sum: the desks'
  VaRs add up to more than the bank's, and the grand total's diversification is the difference;
- a cell clicked fills the rail with its tail (the histogram, V and E) and its provenance names its scope; its trades are listed
  (drill-through) and a desk opens by its books, each the engine's VaR;
- tab B's components add up to the bank's VaR; the lens's 10-day button asks again and the bank's VaR becomes the 10-day figure;
- at 390 px the page has no sideways scroll and the headline is on screen; the lens draws in the dark and the light theme.

Skipped when Playwright, Chromium, the built server jar or a JDK is missing."""
import json
import urllib.parse

import pytest

from test_var_explorer_browser import shot
from risk_elements import chart, chart_ready, grid_ready, grid_rows
from test_workbench_browser import browser, wait  # noqa: F401 - fixtures and helpers
from var_stack import shared_lake, var_data, var_server

#: the market-risk pack's VaR tables and the Murex trades: the cached lake (tools/drillkit/lake_cache.py), built once per run and source hash
VAR_DATA = var_data("trades/murex")


@pytest.fixture(scope="module")
def stack(tmp_path_factory):
    """The lane's common server over the shared lake, which it only reads (the MR cube is on by default: config/engines/mr-cube.yaml)."""
    lake = shared_lake(tmp_path_factory)
    yield from var_server(tmp_path_factory, lake, shared=True)


def fetch(pg, method, path, body=None):
    """The console's own same-origin API, from the page, as the signed-in person."""
    return pg.evaluate("""async ([m, p, b]) => { const o = {method: m, credentials: 'same-origin', headers: {'Accept': 'application/json'}};
        if (b !== null) { o.headers['Content-Type'] = 'application/json'; o.body = JSON.stringify(b); }
        const r = await fetch(p, o); const t = await r.text(); return {status: r.status, body: t ? JSON.parse(t) : null}; }""",
                       [method, path, body])


def scope_var(pg, scope):
    """The VaR explorer's figure for a scope: money in whole units (the cube's cells are to the cent, so they agree within half a unit)."""
    r = fetch(pg, "GET", "/m/banking/api/var/scope?scope=" + urllib.parse.quote(scope))
    assert r["status"] == 200, (scope, r)
    return r["body"]["var"]


def opened(pg):
    """Waits for the MR cube's landing: the grid's cells and the headline's VaR drawn."""
    wait(pg, "document.querySelectorAll('[data-pv-grid] .dg-cell[data-cell]').length > 0", 120)
    wait(pg, "!!document.querySelector('[data-mr-tiles] .mr-tile .mr-tv')", 120)


def view(pg):
    return pg.evaluate("window.Drishti.PivotScreen.view()")


def grand(answer):
    row = [r for r in answer["rows"] if r["kind"] == "grand"][0]
    col = answer["columns"][-1]
    return row, answer["cells"][row["key"] + "|" + col["key"]], col


def open_cube(browser, base, size=None):
    pg = browser.new_page(viewport=size or {"width": 1600, "height": 1000})
    pg.errors = []
    pg.on("pageerror", lambda e: pg.errors.append(str(e)))
    pg.goto(base + "/go?q=" + urllib.parse.quote("MCUBE <GO>"))
    assert "/pivot?preset=mr" in pg.url                                          # the MR cube is the Pivot's preset mr
    opened(pg)
    return pg


def test_mcube_opens_the_pivot_screen_with_the_mr_lens_and_every_cell_is_the_engines_var(stack, browser):
    pg = open_cube(browser, str(stack))
    assert pg.locator('[data-pivot-screen][data-lens="mr"][data-source="var"]').count() == 1
    assert pg.locator("[data-mr-tab]").count() == 3 and pg.locator("[data-mr-slider]").count() == 1
    v = view(pg)
    assert v["source"] == "var" and v["columns"] == ["RISK_CLASS"] and v["rows"][0].endswith(".DESK")
    a = fetch(pg, "POST", "/api/pivot/query", {"view": v})["body"]
    checked = 0
    for c in a["cells"].values():
        val = c["values"].get("VaR")
        if c.get("scope") and val is not None and checked < 10:
            assert abs(val - scope_var(pg, c["scope"])) <= 0.5, c["scope"]
            checked += 1
    assert checked >= 4
    row, total, col = grand(a)
    assert abs(total["values"]["VaR"] - scope_var(pg, "BANK")) <= 0.5
    desks = sum(a["cells"][r["key"] + "|" + col["key"]]["values"]["VaR"] for r in a["rows"] if r["kind"] == "node")
    assert desks > total["values"]["VaR"], "a total is the union's VaR, never the sum of its rows"
    assert abs(row["diversification"]["VaR"] - (desks - total["values"]["VaR"])) < 0.05
    headline = pg.locator("[data-mr-tiles] .mr-tile").first.locator(".mr-tv").text_content()
    assert headline.replace(",", "").strip() == f"{total['values']['VaR']:.0f}"
    shot(pg, "mr-cube-landing")
    assert not pg.errors, pg.errors
    pg.close()


def test_the_fields_the_view_picker_a_hierarchy_as_one_chip_var_per_cell_and_the_panes(stack, browser):
    """bi/README.md section 2 on the real cube: it opens as the View picker in front of the compact line; MGMT is one chip; the Rows picker
    lists each hierarchy once with its level columns under More fields; VaR's ▾ says it is computed per cell and offers the VaR options,
    never a function; a ready-made view opens; \\ opens the panes."""
    pg = open_cube(browser, str(stack))
    assert pg.evaluate("window.Drishti.PivotScreen.mode()") == "views"
    assert pg.locator("[data-pv-grid] .dg-viewbtn").count() == 1 and pg.locator("[data-pv-grid] .dg-fields").count() == 0
    assert pg.locator(".dg-zone[data-well='rows'] .dg-hchip[data-hier='MGMT']").count() == 1
    assert pg.locator("[data-pv-headline] [data-mr-tiles]").count() == 1                         # the headline figures on the title's line
    shot(pg, "mr-cube-fields-landing")
    pg.locator("[data-pv-title]").click()
    pg.keyboard.press("r")
    pick = pg.locator(".di-fp-pop")
    pick.wait_for()
    assert pick.locator(".di-fp-item[data-key='h:MGMT']").count() == 1
    assert pick.locator(".di-fp-item[data-key='MGMT.DESK']").count() == 0                       # a level only under its hierarchy
    assert any(g.startswith("▸More fields") for g in pick.locator(".di-fp-group").all_text_contents())
    shot(pg, "mr-cube-rows-picker")
    pg.keyboard.press("Escape")
    pg.click(".dg-zone[data-well='values'] .dg-vchip[data-field='m:var'] .dg-chip-menu")
    assert "computed per cell by the var engine" in pg.locator(".dg-menu .dg-menu-note").text_content().lower()
    assert pg.locator(".dg-menu [data-action^='agg:']").count() == 0                             # VaR is never summed: no function
    assert pg.locator(".dg-menu [data-action='opt:horizon:10d']").count() == 1
    shot(pg, "mr-cube-var-menu")
    pg.keyboard.press("Escape")
    pg.locator("[data-pv-title]").click()
    pg.keyboard.press("Shift+V")
    pg.wait_for_selector(".dg-views-pop .di-option")
    assert pg.locator(".dg-views-pop .di-option", has_text="By book").count() == 1
    shot(pg, "mr-cube-view-picker")
    pg.locator(".dg-views-pop .di-option", has_text="By book").click()
    wait(pg, "window.Drishti.PivotScreen.view().rows.join() === 'MGMT.DESK,MGMT.BOOK'", 60)
    opened(pg)
    assert pg.locator(".dg-hchip[data-hier='MGMT'] .dg-chip-label").text_content() == "Desk › Book"
    pg.locator("[data-pv-title]").click()
    pg.keyboard.press("\\")
    pg.wait_for_selector("[data-pv-grid] .dg-fieldpane")
    shot(pg, "mr-cube-panes")
    assert not pg.errors, pg.errors
    pg.close()


def test_the_doors_open_the_same_preset_the_var_explorer_link_and_the_older_address(stack, browser):
    """One grid, several doors: the VaR explorer's MR cube link opens its scope in the preset, and /mcube (the older address) lands on it too."""
    base = str(stack)
    pg = browser.new_page(viewport={"width": 1600, "height": 1000})
    pg.errors = []
    pg.on("pageerror", lambda e: pg.errors.append(str(e)))
    pg.goto(base + "/var?scope=BANK")
    pg.locator("[data-vx-cube]").click()
    pg.wait_for_url("**/pivot?preset=mr**")
    opened(pg)
    v = view(pg)
    assert v["source"] == "var" and (v.get("options") or {}).get("scope") == "BANK"
    assert pg.locator("[data-pv-title]").text_content().strip().endswith("MR cube")             # the source's title, "VaR · MR cube"
    pg.goto(base + "/mcube")
    pg.wait_for_url("**/pivot?preset=mr**")
    opened(pg)
    assert not pg.errors, pg.errors
    pg.close()


def test_a_cell_fills_the_rail_lists_its_trades_and_a_desk_opens_by_its_books(stack, browser):
    pg = open_cube(browser, str(stack))
    first = pg.locator("[data-pv-grid] .dg-cell[data-cell]").first
    key = first.get_attribute("data-cell")
    first.click()
    wait(pg, chart_ready("[data-mr-tail]"), 60)
    tail = chart(pg, "[data-mr-tail]")
    assert tail["kind"] == "risk.pnl-distribution" and tail["figures"]["computedHere"] is False    # the server's bins, VaR and ES
    wait(pg, "!!document.querySelector('[data-pv-grid] [data-pv-pop]')", 30)
    a = fetch(pg, "POST", "/api/pivot/query", {"view": view(pg)})["body"]
    cell = a["cells"][key]
    if cell.get("scope"):
        assert cell["scope"] in pg.locator("[data-pv-pop]").text_content()
    rows = fetch(pg, "POST", "/api/pivot/rows", {"view": view(pg), "coords": cell["coords"], "limit": 20})
    assert rows["status"] == 200 and rows["body"]["columns"][0] == "TRADE_ID" and rows["body"]["total"] == cell["members"]
    v = view(pg)
    desk_dim = v["rows"][0]
    desk = [r for r in a["rows"] if r["kind"] == "node"][0]
    opened_desk = fetch(pg, "POST", "/api/pivot/expand", {"view": v, "axis": "rows", "path": [[desk_dim, desk["value"]]], "by": v["rows"][1]})
    assert opened_desk["status"] == 200
    b = opened_desk["body"]
    books = [r for r in b["rows"] if r["depth"] == 2]
    assert books
    gcol = b["columns"][-1]["key"]
    for r in books[:4]:
        c = b["cells"][r["key"] + "|" + gcol]
        assert abs(c["values"]["VaR"] - scope_var(pg, c["scope"])) <= 0.5, c["scope"]
    shot(pg, "mr-cube-cell")
    assert not pg.errors, pg.errors
    pg.close()


def test_tab_b_components_add_up_and_the_10_day_lens_asks_again(stack, browser):
    pg = open_cube(browser, str(stack))
    pg.click('[data-mr-tab="tail"]')
    wait(pg, grid_ready("[data-mr-comp]") + " && " + chart_ready("[data-mr-waterfall]"), 120)
    assert pg.locator(".pv-main").is_hidden()
    v = view(pg)
    comp = dict(v, columns=[], rows=v["rows"][:1], values=[{"measure": "comp_var()", "as": "Comp"}, {"measure": "var()", "as": "VaR"}], expanded=[])
    a = fetch(pg, "POST", "/api/pivot/query", {"view": comp})["body"]
    row, total, col = grand(a)
    parts = sum(a["cells"][r["key"] + "|" + col["key"]]["values"]["Comp"] for r in a["rows"] if r["kind"] == "node")
    assert abs(parts - total["values"]["VaR"]) < 0.05, "component VaR adds up to the total"
    shown = grid_rows(pg, "[data-mr-comp]")                               # the grid shows the server's figures: its total row is the grand total
    assert shown[-1]["data"]["total"] and abs(shown[-1]["data"]["standalone"] - total["values"]["VaR"]) < 0.005
    assert len(shown) - 1 == sum(1 for r in a["rows"] if r["kind"] in ("node", "others"))
    shot(pg, "mr-cube-tab-b")
    pg.click('[data-mr-tab="pivot"]')
    one_day = fetch(pg, "POST", "/m/banking/api/mr/headline", {"view": view(pg)})["body"]["var"]      # the lens's own 1-day figure, to the cent
    pg.click('[data-mr-seg="horizon"] button[data-v="10d"]')
    wait(pg, "(window.Drishti.PivotScreen.view().options || {}).horizon === '10d'", 60)
    wait(pg, "!!document.querySelector('[data-mr-tiles] .mr-tile .mr-tv')", 60)
    ten = fetch(pg, "POST", "/m/banking/api/mr/headline", {"view": view(pg)})["body"]
    assert abs(ten["var"] - one_day * 10 ** 0.5) <= 1e-9 * abs(ten["var"]), (ten["var"], one_day)          # √10 of the same 1-day figure
    assert not pg.errors, pg.errors
    pg.close()


def test_on_a_phone_and_in_the_dark_and_light_themes(stack, browser):
    pg = open_cube(browser, str(stack), {"width": 390, "height": 844})
    assert pg.evaluate("document.documentElement.scrollWidth <= window.innerWidth + 1")
    box = pg.locator("[data-mr-tiles] .mr-tile").first.bounding_box()
    assert box and box["x"] >= 0 and box["x"] + box["width"] <= 391
    shot(pg, "mr-cube-phone")
    seen = []
    for theme in ("terminal", "light"):
        pg.evaluate(f"document.documentElement.setAttribute('data-theme', '{theme}')")
        colours = pg.evaluate("""() => { const t = getComputedStyle(document.querySelector('[data-mr-tiles] .mr-tile'));
            const v = getComputedStyle(document.querySelector('[data-mr-tiles] .mr-tv'));
            return [t.backgroundColor, v.color, t.borderTopColor]; }""")
        assert all(c and c != "rgba(0, 0, 0, 0)" for c in colours), (theme, colours)
        assert colours[0] != colours[1], (theme, colours)
        seen.append(json.dumps(colours))
        assert pg.evaluate("document.documentElement.scrollWidth <= window.innerWidth + 1"), theme
    assert seen[0] != seen[1], "the lens follows the theme"
    assert not pg.errors, pg.errors
    pg.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['module', 'module_banking']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
