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

"""Wave C acceptance (ARCHITECTURE.md §28 section 12.2, 2.4.0): a Power BI author builds the parity task list (docs/architecture/ARCHITECTURE.md §28 section 11.1, gaps 6 to 8 and 13) in BI
Studio, in Chromium over the real server and console (tests/rupaka_report_stack.py, security on, the small lake of trade valuations), and never opens the YAML tab:

* a P&L matrix by desk and portfolio across currencies, with subtotals at every level, opening at the first level, a colour scale on MTM and icons on
  Notional (conditional formatting depth, matrix depth);
* an MTM chart in small multiples by currency, with a subtitle, a border and no gridlines (format pane depth), a tooltip page over its bars and, through Edit
  interactions, no effect on the matrix;
* a KPI card, a currency slicer in a sync group with the one on a second page, and the shipped Corporate theme (themes as items);
* then the report is viewed: the matrix opens and closes level by level and is coloured, the small multiples are drawn, a selection filters the card but not
  the matrix, the tooltip page opens over a bar filtered to it, and a choice in one slicer of the sync group holds on the other page;
* and a theme is made in the theme designer, saved and published, and offered by the report designer's theme picker.

Skipped when Playwright, Chromium or the built server jar is missing, or a scratch port is in use. Never run with pytest -n (the ports are fixed)."""
import testenv  # noqa: E402 - a missing artefact fails in a drill, skips elsewhere (tools/testenv.py)
import os

import pytest
import rupaka_assets as RA

pytest.importorskip("playwright.sync_api", reason="needs Playwright (pip install playwright)")
from playwright.sync_api import expect, sync_playwright  # noqa: E402

import rupaka_report_stack  # noqa: E402
from rupaka_report_helpers import CHART, card_value, clean, control_values, pick_in_control, row_settled, settled, sign_in, signed_in_name  # noqa: E402
from rupaka_report_stack import trade  # noqa: E402
import select_helpers  # noqa: E402
from browser_harness import unique  # noqa: E402
from select_helpers import has_option

pytestmark = RA.requires_rupaka_pages     # the module's pages are the rupaka console part's (tests/rupaka_assets.py)

DAY = "2026-10-08"
STATE = {}

# Where the bar of a category is, in whichever small chart has one (a small multiple without the category has no bar there).
MARK = """([vis, category]) => {
  const el = document.querySelector('[data-visual="' + vis + '"] :is(.bi-chart, .dv-report-chart, .dv-chart)');
  const c = echarts.getInstanceByDom(el), o = c.getOption();
  for (let k = 0; k < o.series.length; k++) {
    const axis = o.xAxis[o.series[k].xAxisIndex || 0];
    const i = (axis.data || []).indexOf(category);
    if (i < 0) { continue; }
    const lay = c.getModel().getSeriesByIndex(k).getData().getItemLayout(i);
    if (!lay || !isFinite(lay.x) || !isFinite(lay.y) || !lay.height) { continue; }
    const r = el.getBoundingClientRect();
    return { x: r.left + lay.x + lay.width / 2, y: r.top + lay.y + lay.height / 2 };
  }
  return null;
}"""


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


def day_trades():
    return [trade(DAY, i) for i in range(60)]


def model(page):
    return page.evaluate("window.Drishti.bi.design.model")


def designed(page):
    """Every visual on the designer's canvas has answered (or says what it still needs)."""
    page.wait_for_function("() => !document.querySelector('.bi-dvis.bi-vis-busy') && [...document.querySelectorAll('.bi-dvis')].every(v => v.querySelector('.bi-vis-ms') || v.querySelector('.bi-dropnote') "
                           "|| v.querySelector('.bi-vis-error') || v.classList.contains('bi-vis-failed'))", timeout=60000)


def deselect(page):
    """Nothing selected (Escape, with the focus off any field): the next type chosen in Visualizations adds a visual, and Format shows the page and the report."""
    page.click("[data-studio] [data-title]")
    page.keyboard.press("Escape")
    page.wait_for_function("() => window.Drishti.bi.design.selected === null")


def add(page, vtype):
    """A new visual of a type from the Visualizations pane, then its Build tab."""
    deselect(page)
    before = len(model(page)["pages"])
    page.click(f'[data-types] [data-type="{vtype}"]')
    page.wait_for_function("(t) => { const v = window.Drishti.bi.design.sel(); return v && v.type === t; }", arg=vtype)
    assert len(model(page)["pages"]) == before
    page.click("[data-ptab='build']")


def fill(page, sel, value):
    page.fill(sel, value)
    page.locator(sel).press("Tab")


def test_a_power_bi_author_builds_the_desk_pack_without_yaml(stack, browser):
    page = sign_in(browser, "wes")
    page.goto(rupaka_report_stack.CONSOLE_URL + "/bi/designer")
    page.wait_for_function(has_option("[data-new-dataset]", "mq:test-trades-basic@1"))
    page.select_option("[data-new-dataset]", "mq:test-trades-basic@1")
    page.fill("[data-new-title]", "Desk pack")
    page.click("[data-new] button[type=submit]")
    page.wait_for_selector("[data-design-root][data-ready=yes]", timeout=60000)
    STATE["report"] = page.url.rsplit("/", 1)[1]
    # BI Studio: the item is open in the tabs and listed in the Explorer
    expect(page.locator(f'[data-dd-doc="{STATE["report"]}"]')).to_have_count(1)
    expect(page.locator(f'[data-object="{STATE["report"]}"]')).to_have_count(1)

    # 1. the P&L matrix: desk and portfolio down, currency across, MTM and Notional; subtotals at every level, opening at the first level
    add(page, "matrix")
    for well, item in (("rows", "trade.DESK"), ("rows", "trade.PORTFOLIO"), ("columns", "trade.CURRENCY"), ("values", "MTM"), ("values", "Notional")):
        page.select_option(f'[data-add="{well}"]', item)
    page.click("[data-ptab='format']")
    page.check("[data-format-subtotals]")
    fill(page, "[data-format-expand-to]", "0")                                   # the first level only: the desks
    page.select_option("[data-add-rule-kind]", "gradient")                         # a colour scale on MTM
    page.click("[data-add-rule]")
    page.select_option("[data-add-rule-kind]", "icons")                            # icons on Notional
    page.click("[data-add-rule]")
    page.select_option('[data-rule="1"] [data-rule-apply]', "Notional")
    m = model(page)["pages"][0]["visuals"][0]
    assert m["type"] == "matrix" and m["format"]["subtotals"] is True and m["format"]["expandTo"] == 0
    assert [r["type"] for r in m["format"]["rules"]] == ["gradient", "icons"] and m["format"]["rules"][1]["apply"] == "Notional"
    designed(page)
    matrix = page.locator('[data-visual="matrix-1"]')
    expect(matrix.locator("tr.dv-group")).to_have_count(3)                    # a subtotal line per desk
    assert matrix.locator(".dv-cell-heat").count() > 0 and matrix.locator(".dv-ic").count() > 0

    # 2. the MTM chart in small multiples by currency, formatted, with a tooltip page, and leaving the matrix alone
    add(page, "column")
    for well, item in (("axis", "trade.DESK"), ("values", "MTM"), ("split", "trade.CURRENCY")):
        page.select_option(f'[data-add="{well}"]', item)
    page.click("[data-ptab='format']")
    fill(page, "[data-format-multiples-columns]", "3")
    fill(page, "[data-format-subtitle]", "By desk, one chart per currency")
    page.check("[data-format-border]")
    page.uncheck("[data-format-value-axis-gridlines]")
    page.click("[data-new-tooltip-page]")
    page.select_option('[data-interaction="matrix-1"]', "none")
    m = model(page)
    col = next(v for v in m["pages"][0]["visuals"] if v["id"] == "column-1")
    assert col["wells"]["split"] == ["trade.CURRENCY"] and col["format"]["multiples"] == {"columns": 3} and col["format"]["border"] is True
    assert col["format"]["valueAxis"] == {"gridlines": False} and col["tooltip"] == "tip1"
    assert m["pages"][0]["interactions"] == {"column-1": {"matrix-1": "none"}}
    assert any(p["id"] == "tip1" and p.get("tooltip") for p in m["pages"])
    designed(page)
    expect(page.locator('[data-visual="column-1"] :is(.bi-chart, .dv-report-chart, .dv-chart)[data-multiples="3"]')).to_have_count(1)
    expect(page.locator('[data-visual="column-1"] [data-subtitle]')).to_have_text("By desk, one chart per currency")

    # 3. a KPI card and a currency slicer in a sync group
    add(page, "card")
    page.select_option('[data-add="values"]', "Trades")
    add(page, "slicer")
    page.select_option('[data-add="field"]', "trade.CURRENCY")
    page.click("[data-ptab='format']")
    fill(page, "[data-format-sync-group]", "ccy")

    # 4. the report's theme: the shipped Corporate one
    deselect(page)
    page.click("[data-ptab='format']")
    page.wait_for_function(select_helpers.has_option("[data-report-theme]", "corporate"))
    page.select_option("[data-report-theme]", "corporate")
    page.wait_for_function("() => window.Drishti.bi.design.theme && window.Drishti.bi.design.theme.name === 'corporate'")
    assert model(page)["theme"] == {"use": "corporate"}

    # 5. the tooltip page gets a card; a second page gets a slicer of the same sync group and a card
    page.click('[data-ptabs] [data-page="tip1"]')
    add(page, "card")
    page.select_option('[data-add="values"]', "Trades")
    page.click("[data-add-page]")
    second = model(page)["pages"][-1]["id"]
    add(page, "slicer")
    page.select_option('[data-add="field"]', "trade.CURRENCY")
    page.click("[data-ptab='format']")
    fill(page, "[data-format-sync-group]", "ccy")
    add(page, "card")
    page.select_option('[data-add="values"]', "MTM")
    STATE["second"] = second

    # the server's Check in the Studio's Problems: no error; then Save. The YAML tab was never opened.
    page.click('[data-dd-dock-tab="problems"]')
    page.wait_for_function("() => { const p = document.querySelector('[data-dd-dock-pane=\"problems\"]'); return p && /no problems|0 errors/i.test(p.textContent); }", timeout=60000)
    page.click("[data-save]")
    expect(page.locator("[data-status]")).to_have_text("Saved", timeout=60000)
    assert page.evaluate("document.querySelector('[data-tab=\"yaml\"]').getAttribute('aria-selected')") == "false"
    clean(page)


def test_the_viewer_draws_the_desk_pack(stack, browser):
    page = sign_in(browser, "wes")
    page.goto(f"{rupaka_report_stack.CONSOLE_URL}/bi/r/{STATE['report']}")
    page.wait_for_selector("[data-ready=yes]", timeout=60000)
    settled(page)
    rows = day_trades()
    assert page.locator("[data-report]").get_attribute("data-theme-name") == "corporate"
    # the matrix: three desks, opened one level; Close all closes the portfolios, Open all opens them; coloured and with icons
    matrix = page.locator('[data-visual="matrix-1"]')
    expect(matrix.locator("tr.dv-group")).to_have_count(3)
    expect(matrix.locator("tbody tr:not(.dv-group)")).to_have_count(len({(t["desk"], t["book"]) for t in rows}))          # the Sutra pivot opens at least one level (Rachana: expand 1 or more), so the portfolios show; Close all shuts them
    matrix.get_by_role("button", name="Open all").click()
    expect(matrix.locator("tbody tr:not(.dv-group)")).to_have_count(len({(t["desk"], t["book"]) for t in rows}))
    assert matrix.locator(".dv-cell-heat").count() > 0 and matrix.locator(".dv-ic").count() > 0          # coloured and with icons, while the portfolios show
    matrix.get_by_role("button", name="Close all").click()
    expect(matrix.locator("tbody tr:not(.dv-group)")).to_have_count(0)
    # the small multiples: one small chart per currency
    expect(page.locator('[data-visual="column-1"] :is(.bi-chart, .dv-report-chart, .dv-chart)[data-multiples="3"]')).to_have_count(1)
    assert card_value(page, "card-1") == len(rows)
    # a selection on the chart filters the card, and (Edit interactions: none) not the matrix
    page.locator('[data-visual="column-1"] :is(.bi-chart, .dv-report-chart, .dv-chart)').scroll_into_view_if_needed()
    at = page.evaluate(MARK, ["column-1", "DESK-FX"])
    assert at, page.evaluate(CHART, "column-1")
    page.mouse.move(at["x"], at["y"])
    page.mouse.click(at["x"], at["y"])                                             # a tap on the bar selects it and opens its tooltip page as a card (Elements' markCard); hovering alone opens nothing
    tip = page.locator('.dv-card[data-card="tip1"]')
    expect(tip).to_be_visible(timeout=60000)
    page.wait_for_function("() => { const c = document.querySelector('.dv-card[data-card=\"tip1\"] .dv-card-body'); return c && !c.hasAttribute('aria-busy') && c.textContent.trim() !== ''; }", timeout=60000)
    fx = len([t for t in rows if t["desk"] == "DESK-FX"])
    assert str(fx) in tip.locator(".dv-card-body").inner_text().replace(",", "")        # the server's number for this desk
    expect(tip.locator('[data-card-action="close"]')).to_have_count(1)
    expect(page.locator('[data-chip="selection"]')).to_have_count(1)
    page.keyboard.press("Escape")                                                  # Escape closes the card and keeps the selection
    expect(tip).to_have_count(0, timeout=60000)
    settled(page)
    assert card_value(page, "card-1") == len([t for t in rows if t["desk"] == "DESK-FX"])
    expect(matrix.locator("tr.dv-group")).to_have_count(3)
    # a slicer's choice holds on the other page through its sync group
    page.keyboard.press("Escape")
    ctl = page.locator("[data-controls] [data-ctl]")                                # the slicer is a control of the page's controls row (A9b)
    expect(ctl).to_have_count(1)
    cid = ctl.first.get_attribute("data-ctl")
    pick_in_control(page, cid, "USD")
    row_settled(page)
    page.click(f'[data-pages] [data-page="{STATE["second"]}"]')
    row_settled(page)
    expect(ctl).to_have_count(1)
    assert ctl.first.get_attribute("data-ctl") == cid                                # a sync group is ONE control on both pages
    assert control_values(page, cid) == ["USD"]
    usd = sum(t["mtm"] for t in rows if t["currency"] == "USD")
    assert card_value(page, "card-1") == usd
    # the tooltip page is no tab
    expect(page.locator('[data-pages] [data-page="tip1"]')).to_have_count(0)
    clean(page)


def test_a_theme_is_made_published_and_offered_to_reports(stack, browser):
    # the desk's shared workspace (the setting up, not the authoring): a theme made in the Studio goes there, so it can be published for others
    s, ws = rupaka_report_stack.api("POST", "/bi/workspaces", signed_in_name("wes"), ["bi-writer"], {"name": unique(None, "Desk themes"), "description": "the desk's look"})
    assert s in (200, 201), ws
    s, _ = rupaka_report_stack.api("PUT", "/bi/workspaces/" + ws["id"], signed_in_name("wes"), ["bi-writer"], {"reviewRequired": False})
    assert s == 200
    page = sign_in(browser, "wes")
    # the theme is made in THIS workspace: /bi/design/theme/new picks the first shared workspace the user can write, and on the shared lane stack
    # that is any earlier test's (one that requires review answers "Proposed for review", not "Published")
    s, made = rupaka_report_stack.api("POST", "/bi/workspaces/" + ws["id"] + "/items", signed_in_name("wes"), ["bi-writer"], {"kind": "theme", "title": "My theme", "description": "", "body": 'rachana: 1\ntheme: my-theme\ntitle: My theme\npalette: ["#1f4e79", "#2e75b6", "#9dc3e6"]\n'})
    assert s in (200, 201), made
    page.goto(rupaka_report_stack.CONSOLE_URL + "/bi/design/theme/" + made["id"])
    page.wait_for_selector("[data-theme-root][data-ready=yes]", timeout=60000)
    fill(page, "[data-theme-key]", "desk-blue")
    fill(page, "[data-theme-title]", "Desk blue")
    page.locator('[data-theme-palette-list] .di-repeat-item[data-index="0"] input[data-theme-colour]').evaluate("(el) => { el.value = '#0b3d91'; el.dispatchEvent(new Event('change')); }")
    page.click("[data-theme-palette-list] > button[data-act=add]")                 # the series colours are the theme Form's repeatable rows
    page.click('[data-theme-family="matrix"] > summary')
    page.check('[data-theme-family="matrix"] [data-format-row-banding]')
    expect(page.locator("[data-theme-valid]")).to_have_text("The theme is valid.", timeout=60000)
    expect(page.locator('[data-theme-preview] [data-theme-sample="column"] :is(.bi-chart, .dv-report-chart, .dv-chart)')).to_have_count(1)
    # the theme's YAML is the Studio shell's YAML panel (the kit's YamlPane), both ways: the visual side's edits are in it; an edit of the
    # YAML, read after a pause, shows in the form; a line that does not read keeps the theme as it was
    yaml_text = "() => document.querySelector('[data-theme-yaml] .CodeMirror').CodeMirror.getValue()"
    page.wait_for_function(f"() => ({yaml_text})().includes('theme: desk-blue') && ({yaml_text})().includes('title: Desk blue')")
    edit = """([a, b]) => { const cm = document.querySelector('[data-theme-yaml] .CodeMirror').CodeMirror, t = cm.getValue();
      cm.replaceRange(t.replace(a, b), { line: 0, ch: 0 }, { line: cm.lastLine(), ch: cm.getLine(cm.lastLine()).length }, 'paste'); }"""
    page.evaluate(edit, ["title: Desk blue", "title: Desk navy"])
    page.wait_for_function("() => document.querySelector('[data-theme-title] input, input[data-theme-title]').value === 'Desk navy'", timeout=60000)
    page.evaluate(edit, ["title: Desk navy", "title: [Desk navy"])
    expect(page.locator("[data-theme-yaml][data-dd-problem]")).to_have_count(1, timeout=60000)
    page.evaluate(edit, ["title: [Desk navy", "title: Desk blue"])
    page.wait_for_function("() => document.querySelector('[data-theme-title] input, input[data-theme-title]').value === 'Desk blue'", timeout=60000)
    page.click("[data-save]")
    expect(page.locator("[data-status]")).to_have_text("Saved", timeout=60000)
    page.click("[data-publish]")
    expect(page.locator(".bi-studio .bi-near").filter(has_text="Published: reports that name desk-blue")).to_have_count(1, timeout=60000)
    # the report designer's theme picker offers it
    page.goto(f"{rupaka_report_stack.CONSOLE_URL}/bi/design/{STATE['report']}")
    page.wait_for_selector("[data-design-root][data-ready=yes]", timeout=60000)
    deselect(page)
    page.click("[data-ptab='format']")
    page.wait_for_function(select_helpers.has_option("[data-report-theme]", "desk-blue"), timeout=60000)
    clean(page)


def test_an_author_finds_a_fragment_previews_and_inserts_it(stack, browser):
    """A13 (layout A): search in Fields, the card in Properties with its description and a painted preview, Insert, and the check line says there is no problem within two seconds; the page draws the fragment's rows."""
    page = sign_in(browser, "wes", next_path=f"/bi/studio/{STATE['report']}")
    page.wait_for_selector("#studio[data-ready=yes]", timeout=60000)
    page.fill("[data-rs=frag-search]", "data table")
    page.locator("[data-rs=palette] .di-nav-row", has_text="data-table").first.click()
    expect(page.locator("[data-rs=frag-card] [data-rs=frag-description]")).not_to_be_empty()
    page.wait_for_function("() => (document.querySelector('[data-rs=frag-preview] elements-view')?.shadowRoot?.textContent || '').trim().length > 20", timeout=15000)
    page.locator("[data-rs=frag-insert]").click()
    expect(page.locator("[data-rs=insert-check]")).to_contain_text("no problem found", timeout=2000)
    page.wait_for_function("() => document.querySelector('rachana-view elements-view')?.shadowRoot?.querySelector('table') !== null", timeout=15000)
    clean(page)


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
