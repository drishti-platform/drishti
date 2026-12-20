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

"""The pivot screen's Why, What-if and Functions cards (rupaka/PIVOT.md) in a real browser against a stand-in engine: each button (and its
key, W, I, U) opens its card, and the card fills with the engine's answer (Why asks the one Explain), the cells a what-if changes, the list of
functions. The cards' script finds the screen by its root attribute; a script that misses it exits silently and the buttons do nothing, so
every test here clicks and asserts the card's content, never only that the page loaded."""
import testenv  # noqa: E402 - a missing artefact fails in a drill, skips elsewhere (tools/testenv.py)
import pytest

pytest.importorskip("playwright")
from playwright import sync_api  # noqa: E402

import select_helpers  # noqa: E402
from pivot_screen_backend import PivotBackend  # noqa: E402
from table_chart_backend import serve  # noqa: E402


@pytest.fixture(scope="module")
def stack():
    url, backend, stop = serve(PivotBackend())
    yield url, backend
    stop()


@pytest.fixture(scope="module")
def browser(stack):
    with sync_api.sync_playwright() as p:
        try:
            b = p.chromium.launch()
        except Exception as e:  # noqa: BLE001
            testenv.missing(f"needs Playwright's Chromium: {str(e).splitlines()[0]}")
        yield b
        b.close()


@pytest.fixture
def page(stack, browser):
    ctx = browser.new_context(viewport={"width": 1440, "height": 900}, bypass_csp=True)
    pg = ctx.new_page()
    pg.errors = []
    pg.on("pageerror", lambda e: pg.errors.append(str(e)))
    pg.goto(stack[0] + "/pivot?source=trade", wait_until="load")
    pg.wait_for_selector("[data-pv-grid] .dg-cell[data-cell]")
    yield pg
    ctx.close()


def _card(page, which):
    return page.locator(f"section[data-pf-card='{which}']")


def _explained(page):
    page.wait_for_function("() => { const d = document.querySelector('[data-explain-drawer]'); return d && !d.hidden && d.dataset.state === 'ready'; }")
    return page.locator("[data-explain-drawer]")


def test_why_opens_its_card_and_asks_the_one_explain(stack, page):
    """The card chooses the two cells or dates and the split; Explain › opens the one Explain at Why it moved (kind pivot, the view in
    the body): the card draws nothing of its own."""
    page.click("[data-pf-open='explain']")
    card = _card(page, "explain")
    card.wait_for(state="visible")
    assert select_helpers.values(page, "[data-pf-by]")                 # the split-by list filled from the view and the catalogue
    page.click("[data-pf-explain]")
    drawer = _explained(page)
    assert drawer.get_attribute("data-tab") == "why"
    assert "Rates minus FX is 30" in drawer.text_content()
    sent = [b for k, b in stack[1].asked if k == "explain" and b.get("part") == "why"][-1]
    assert sent["kind"] == "pivot" and sent["measure"] == "cell" and sent["part"] == "why" and sent["view"]["source"] == "trade"
    # Open as a page: the view sent in the body rides along, and the page asks the server with it (all four parts)
    href = drawer.locator("[data-dx-page]").get_attribute("href")
    assert "body=" in href
    n = len(stack[1].asked)
    page.goto(stack[0] + href)
    page.wait_for_function("() => { const r = document.querySelector('[data-explain-page]'); return r && r.dataset.state === 'ready'; }")
    full = [b for k, b in stack[1].asked[n:] if k == "explain"][-1]
    assert full["part"] == "all" and full["kind"] == "pivot" and full["view"] == sent["view"] and full["from"] == sent["from"] and full["by"] == sent["by"]
    assert not page.errors, page.errors


def test_a_link_in_the_workbook_tab_is_visibly_a_link(page):
    """A link inside an Explain panel is underlined in the theme's link colour (it was navy with no underline and read as plain text)."""
    page.click("[data-pf-open='explain']")
    page.click("[data-pf-explain]")
    drawer = _explained(page)
    drawer.locator("[data-dx-tab='workbook']").click()
    link = drawer.locator("a.dx-wb").first
    link.wait_for(state="visible")
    style = link.evaluate("e => { const c = getComputedStyle(e); return [c.textDecorationLine, c.color]; }")
    assert "underline" in style[0], style
    assert style[1] != page.evaluate("getComputedStyle(document.body).color"), style    # the link colour, not the body's text colour
    assert not page.errors, page.errors


def test_what_if_opens_its_card_and_lists_the_cells_it_changes(page):
    page.click("[data-pf-open='whatif']")
    _card(page, "whatif").wait_for(state="visible")
    page.fill("[data-pf-exclude]", "DESK=Rates")
    page.click("[data-pf-whatif]")
    page.wait_for_selector("[data-pf-whatif-result] table")
    text = page.locator("[data-pf-whatif-result]").text_content()
    assert "2 cell(s) change" in text and "DESK=Rates" in text
    assert not page.errors, page.errors


def test_functions_opens_its_card_and_lists_the_functions(page):
    page.click("[data-pf-open='functions']")
    _card(page, "functions").wait_for(state="visible")
    page.wait_for_selector("[data-pf-list] table")
    assert "u.wret" in page.locator("[data-pf-list]").text_content()
    assert "formula" in page.locator("[data-pf-langs]").text_content()
    assert not page.errors, page.errors


def test_the_keys_open_the_cards_one_at_a_time(page):
    for key, which in (("w", "explain"), ("i", "whatif"), ("u", "functions")):
        page.evaluate("() => document.activeElement && document.activeElement.blur()")  # an open card focuses its first field; keys type there
        page.keyboard.press(key)
        _card(page, which).wait_for(state="visible")
        others = [w for w in ("explain", "whatif", "functions") if w != which]
        assert all(_card(page, w).is_hidden() for w in others)
    assert not page.errors, page.errors


def test_why_splits_by_any_field_of_the_source(stack, page):
    """Split by offers every field of the source (the catalogue the field picker reads), the view's own rows first, not only the view's
    rows and columns; the field chosen is the one sent (the CLI and the API accept any field too)."""
    page.click("[data-pf-open='explain']")
    _card(page, "explain").wait_for(state="visible")
    options = select_helpers.labels(page, "[data-pf-by]")
    assert options[0] == "DESK", options                                  # the view's row first
    assert {"CURRENCY", "PRODUCT", "TRADE_DATE", "NOTIONAL", "PNL"} <= set(options), options
    page.select_option("[data-pf-by]", "PRODUCT")
    page.click("[data-pf-explain]")
    _explained(page)
    sent = [b for k, b in stack[1].asked if k == "explain" and b.get("part") == "why"][-1]
    assert sent["by"] == "PRODUCT"
    assert not page.errors, page.errors


def test_the_playground_shows_the_states_and_small_figures_unrounded(page):
    """Tutorial 7, step 12: each state as the engine words it ([Σ=… n=…, Σ=… n=…]), and a figure such as 0.007 or 0.006429 as it is,
    never rounded to 0.01."""
    page.click("[data-pf-open='functions']")
    _card(page, "functions").wait_for(state="visible")
    page.click("[data-pf-check]")
    page.wait_for_selector("[data-pf-check-result] table")
    text = page.locator("[data-pf-check-result]").text_content()
    assert "[Σ=0.036 n=2, Σ=4.0 n=2]" in text and "@" not in text
    assert "0.006429" in text and "0.007" in text and "0.01 " not in text
    assert not page.errors, page.errors


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]


def _explain_tabs(page, stack, workbook, snapshot=False):
    """Open the Explain drawer on Why it moved and say which tabs it shows."""
    stack[1].workbook = workbook
    page.evaluate("() => { const s = window.Drishti.snapshots; s.items.length = 0; }")
    if snapshot:
        page.evaluate("() => window.Drishti.snapshots.items.push({id: 's1', title: 'a chart', note: 'kept', at: 'now'})")
    page.click("[data-pf-open='explain']")
    _card(page, "explain").wait_for(state="visible")
    page.click("[data-pf-explain]")
    drawer = _explained(page)
    page.wait_for_timeout(300)   # wait-ok: the workbook part is asked beside the first one, and a tab that stays hidden gives no signal to wait for
    return drawer, drawer.locator("[data-dx-tab='workbook']").is_visible()


def test_the_workbook_tab_shows_with_items_and_hides_when_empty(stack, page):
    try:
        assert _explain_tabs(page, stack, True)[1], "workbook items: the tab is shown"
        page.reload(wait_until="load")
        page.wait_for_selector("[data-pv-grid] .dg-cell[data-cell]")
        drawer, shown = _explain_tabs(page, stack, False)
        assert not shown, "no workbook items and no snapshots: the tab is hidden"
        assert drawer.locator("[data-dx-tab='formula']").is_visible()
        page.reload(wait_until="load")
        page.wait_for_selector("[data-pv-grid] .dg-cell[data-cell]")
        assert _explain_tabs(page, stack, False, snapshot=True)[1], "a kept chart snapshot keeps the tab"
    finally:
        stack[1].workbook = True


def test_a_click_on_the_toolbars_export_xlsx_action_downloads_the_workbook(page):
    """The phone sheet's Export row (drishti_phone.js) clicks this action in the grid's own toolbar path: the real grid exports its workbook."""
    with page.expect_download() as d:
        page.evaluate("""() => { const bar = document.querySelector('[data-pv-grid] .dg-toolbar');
          const b = document.createElement('button'); b.type = 'button'; b.hidden = true; b.setAttribute('data-act', 'export-xlsx'); bar.appendChild(b); b.click(); b.remove(); }""")
    assert d.value.suggested_filename.endswith(".xlsx")
