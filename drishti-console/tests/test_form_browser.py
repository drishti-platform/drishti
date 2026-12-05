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

"""Query by form in a real browser (Chromium): FORM trading, the criteria, the results, the key cell to the view and Alt+Left back with the
criteria kept; a regex and its refusal; the controls that change with the operator; a phone (390 px, 44 px targets); keyboard only.
The console runs in-process against a stand-in server; skipped when Playwright's Chromium is missing."""
import testenv  # noqa: E402 - a missing artefact fails in a drill, skips elsewhere (tools/testenv.py)
import threading
import time

import pytest

from conftest import CONSOLE
from form_backend import FormBackend

sync_api = pytest.importorskip("playwright.sync_api", reason="needs Playwright (pip install playwright)")

from test_live_tabs_browser import _free_port  # noqa: E402


def keys_ready(page):
    """The form's own key bindings and toggle are in place (drishti_form.js registers 'form.fold' with the toggle's click): Alt+F and the toggle before that do nothing."""
    page.wait_for_function("() => !!(window.Drishti && window.Drishti.keys && window.Drishti.keys.list().some((k) => k.id === 'form.fold'))")


def wait_rows(page, n):
    """The records grid of a result holds n rows (it reads them from the live set after the page has loaded)."""
    page.wait_for_selector(".rc-host[data-records-ready] .dg-row[data-key]")
    page.wait_for_function("(n) => document.querySelectorAll('.rc-host .dg-row[data-key]').length === n", arg=n)


def open_record(page, key):
    """Opens a result's row in the panel and follows Open to the record's page."""
    wait_rows(page, page.locator(".rc-host .dg-row[data-key]").count() or 1)
    page.locator(f".rc-host .dg-row[data-key='{key}'] .dg-cell").nth(1).click()
    page.click(".dg-live-panel a[data-link=Open]")


@pytest.fixture(scope="module")
def be():
    return FormBackend()


@pytest.fixture(scope="module")
def url(be):
    import uvicorn

    from core.app import create_app
    from core.config import load_settings

    app = create_app(load_settings(CONSOLE / "config"))
    app.state.backend = be
    port = _free_port()
    server = uvicorn.Server(uvicorn.Config(app, host="127.0.0.1", port=port, log_level="warning", timeout_graceful_shutdown=2))
    thread = threading.Thread(target=server.run, daemon=True)
    thread.start()
    deadline = time.monotonic() + 15
    while not server.started and time.monotonic() < deadline:
        time.sleep(0.05)
    assert server.started
    yield f"http://127.0.0.1:{port}"
    server.should_exit = True
    thread.join(10)


@pytest.fixture(scope="module")
def browser():
    with sync_api.sync_playwright() as p:
        try:
            b = p.chromium.launch()
        except Exception as e:  # noqa: BLE001
            testenv.missing(f"needs Playwright's Chromium: {str(e).splitlines()[0]}")
        yield b
        b.close()


@pytest.fixture
def page(browser, url):
    ctx = browser.new_context(viewport={"width": 1280, "height": 900}, bypass_csp=True)
    pg = ctx.new_page()
    yield pg
    ctx.close()


def test_from_the_command_line_to_the_view_and_back_with_the_criteria_kept(page, url, be):
    page.goto(url + "/t", wait_until="load")
    page.fill("#cmdInput", "FORM trading")
    page.press("#cmdInput", "Enter")
    page.wait_for_url("**/form/trading")
    assert page.locator("h1").inner_text().startswith("Trading")
    page.locator('[name="op.mtm"]').select_option("between")
    page.fill('[name="v.mtm"]', "1m")
    page.fill('[name="v2.mtm"]', "5m")
    page.check('[name="v.book"][value="BOOK-FI-1"]')
    page.fill('[name="v.counterparty.name"]', "Meridian")
    page.select_option('[name="op.counterparty.name"]', "contains")
    page.click(".qf-go")
    page.wait_for_selector("[data-qf-command]")
    assert "mtm >= 1m and mtm <= 5m" in page.inner_text("[data-qf-command]")
    assert "v.mtm=1m" in page.url and "v2.mtm=5m" in page.url and "run=1" in page.url                # the criteria are in the address
    wait_rows(page, 2)                                                                                 # the records grid (the live engine's set), not a table of the form's own
    assert page.locator(".rc-host .dg-live-btn[data-act=chart]").count() == 1 and page.locator("table.tbl").count() == 0
    open_record(page, "IRS-48213")
    page.wait_for_url("**/v/trade/IRS-48213")
    page.keyboard.press("Alt+ArrowLeft")                                                               # back to the form
    page.wait_for_url("**/form/trading?**")
    assert page.input_value('[name="v.mtm"]') == "1m" and page.input_value('[name="v2.mtm"]') == "5m"
    assert page.is_checked('[name="v.book"][value="BOOK-FI-1"]') and not page.is_checked('[name="v.book"][value="BOOK-FI-2"]')
    assert page.input_value('[name="v.counterparty.name"]') == "Meridian"
    wait_rows(page, 2)                                                                                   # and the results are there again


def test_the_second_box_follows_the_operator_and_a_date_becomes_relative(page, url):
    page.goto(url + "/form/trading", wait_until="load")
    assert not page.locator('[name="v2.mtm"]').is_visible()
    page.select_option('[name="op.mtm"]', "between")
    assert page.locator('[name="v2.mtm"]').is_visible()
    page.select_option('[name="op.mtm"]', ">")
    assert not page.locator('[name="v2.mtm"]').is_visible()
    box = page.locator('.qf-field[data-field="maturityDate"]')                                         # drishti-inputs' Form: a fieldset per field
    picker, rel = box.locator('[data-path$=".v"]'), box.locator('[data-path$=".vrel"]')         # the date picker, or words for a relative range
    assert picker.is_visible() and not rel.is_visible()
    page.select_option('[name="op.maturityDate"]', "relative")
    assert not picker.is_visible() and rel.is_visible()
    rel.locator("input").click()
    assert "last 5 business days" in page.locator(".di-combo-pop").inner_text()                         # the presets are offered as suggestions
    page.keyboard.press("Escape")
    page.select_option('[name="op.maturityDate"]', "between")
    assert picker.is_visible() and not rel.is_visible() and box.locator('[data-path$=".v2"]').is_visible()
    picker.locator("input").first.fill("2031-06-30")
    picker.locator("input").first.press("Enter")
    assert page.locator('input[type=hidden][name="v.maturityDate"]').input_value() == "2031-06-30"     # the form sends the ISO date, under the address's name


def test_a_regex_runs_and_an_unsafe_one_is_refused_with_its_code(page, url, be):
    page.goto(url + "/form/trading", wait_until="load")
    page.select_option('[name="op.counterparty.name"]', "regex")
    page.fill('[name="v.counterparty.name"]', "^Mer.*n")
    page.press('[name="v.counterparty.name"]', "Enter")
    page.wait_for_selector("[data-qf-command]")
    assert "matches(counterparty.name, '^Mer.*n')" in page.inner_text("[data-qf-command]")
    keys_ready(page)
    page.keyboard.press("Alt+f")                                                                       # the results folded the form; Alt+F shows it
    page.fill('[name="v.counterparty.name"]', "(?=x)y")
    page.press('[name="v.counterparty.name"]', "Enter")
    page.wait_for_selector("[data-qf-error]")
    assert "DRS-4010" in page.inner_text("[data-qf-error]") and page.locator("[data-qf-command]").count() == 0


def test_the_command_can_be_copied_and_the_search_saved(page, url, be):
    page.context.grant_permissions(["clipboard-read", "clipboard-write"], origin=url)
    page.goto(url + "/form/trading?kind=trade&op.mtm=%3E&v.mtm=1m&run=1", wait_until="load")
    page.click("[data-qf-copy]")
    assert page.evaluate("navigator.clipboard.readText()") == page.inner_text("[data-qf-command]")
    page.fill("#qfName", "Big trades")
    page.click("[data-qf-save] button")
    page.wait_for_function("document.querySelector('[data-qf-saved]').textContent.startsWith('Saved')")
    assert be.saved[0]["name"] == "Big trades" and be.saved[0]["path"].startswith("/form/trading?kind=trade")
    page.goto(url + "/form/trading", wait_until="load")
    assert page.locator(".qf-saved a", has_text="Big trades").count() == 1


def test_keyboard_only(page, url):
    page.goto(url + "/form/trading", wait_until="load")
    page.focus('[name="v.tradeId"]')
    page.keyboard.type("IRS-48213 IRS-47102")
    page.keyboard.press("Tab")                                                                           # on to the next control, in reading order
    assert page.evaluate("document.activeElement.closest('.di-form-field').querySelector('.di-names [name]').name") == "op.counterparty.name"   # its Select
    page.keyboard.press("Escape")                                                                        # Esc clears every field
    assert page.input_value('[name="v.tradeId"]') == ""
    page.fill('[name="v.mtm"]', "250k")
    page.press('[name="v.mtm"]', "Enter")                                                                # Enter searches
    page.wait_for_selector("[data-qf-command]")
    assert "mtm = 250k" in page.inner_text("[data-qf-command]") or "mtm" in page.inner_text("[data-qf-command]")


def test_on_a_phone_every_control_is_a_44px_target(browser, url):
    ctx = browser.new_context(viewport={"width": 390, "height": 844}, has_touch=True, is_mobile=True, bypass_csp=True)
    pg = ctx.new_page()
    pg.goto(url + "/form/trading?kind=trade&op.mtm=%3E&v.mtm=1m&run=1", wait_until="load")
    assert pg.evaluate("document.documentElement.scrollWidth <= window.innerWidth + 1")                  # nothing runs off the screen
    small = pg.evaluate("""() => [...document.querySelectorAll('.qf select, .qf input[type=text], .qf input[type=search], .qf textarea, .qf-actions .btn')]
        .filter(e => e.offsetParent && e.getBoundingClientRect().height < 43.5).map(e => e.name || e.className)""")
    assert small == []
    cols = pg.evaluate("[...new Set([...document.querySelectorAll('.qf-field')].map(e => Math.round(e.getBoundingClientRect().left)))].length")
    assert cols == 1                                                                                     # one column
    ctx.close()


def test_the_form_folds_to_one_line_of_criteria_and_back(page, url):
    page.goto(url + "/form/trading", wait_until="load")
    page.select_option('[name="op.mtm"]', ">")
    page.fill('[name="v.mtm"]', "1m")
    page.fill('[name="v.tradeId"]', "IRS-48213")
    page.click(".qf-go")                                                                                 # results arrive: the form folds itself
    page.wait_for_selector("[data-qf-command]")
    assert not page.locator("#qfBody").is_visible() and page.locator("[data-qf-summary]").is_visible()
    assert page.get_attribute("[data-qf-toggle]", "aria-expanded") == "false" and page.get_attribute("[data-qf-toggle]", "aria-controls") == "qfBody"
    assert "Show form" in page.inner_text("[data-qf-toggle]")
    line = page.inner_text("[data-qf-summary]")
    assert "Mark to market > 1m" in line and "1m" in line and "IRS-48213" in line
    keys_ready(page)
    page.click("[data-qf-toggle]")                                                                       # the button shows it, criteria kept
    assert page.locator("#qfBody").is_visible() and "form=shown" in page.url
    assert page.get_attribute("[data-qf-toggle]", "aria-expanded") == "true" and "Hide form" in page.inner_text("[data-qf-toggle]")
    assert page.input_value('[name="v.mtm"]') == "1m"
    keys_ready(page)
    page.keyboard.press("Alt+f")                                                                         # the key hides it
    assert not page.locator("#qfBody").is_visible() and "form=hidden" in page.url
    page.click("[data-qf-summary]")                                                                      # the summary shows it
    assert page.locator("#qfBody").is_visible() and page.input_value('[name="v.tradeId"]') == "IRS-48213"
    keys_ready(page)
    page.keyboard.press("Alt+f")
    page.reload(wait_until="load")                                                                       # the address carries the state
    assert not page.locator("#qfBody").is_visible()
    page.goto(url + "/form/trading?kind=trade&op.mtm=%3E&v.mtm=1m&run=1&form=shown", wait_until="load")
    assert page.locator("#qfBody").is_visible()
    open_record(page, "IRS-48213")
    page.wait_for_url("**/v/trade/IRS-48213")
    page.keyboard.press("Alt+ArrowLeft")                                                                 # back from a result: the criteria are kept
    page.wait_for_url("**/form/trading?**")
    assert page.locator("#qfBody").is_visible()                                                          # as it was left (shown)
    keys_ready(page)
    page.keyboard.press("Alt+f")
    page.click("[data-qf-summary]")
    assert page.input_value('[name="v.mtm"]') == "1m"


def test_the_form_stays_open_when_the_person_kept_it_open_and_on_a_phone_the_toggle_is_44px(browser, url):
    ctx = browser.new_context(viewport={"width": 390, "height": 844}, has_touch=True, is_mobile=True, bypass_csp=True)
    pg = ctx.new_page()
    pg.goto(url + "/form/trading?kind=trade&op.mtm=%3E&v.mtm=1m&run=1", wait_until="load")
    assert not pg.locator("#qfBody").is_visible()
    for sel in ("[data-qf-toggle]", "[data-qf-summary]"):
        assert pg.locator(sel).bounding_box()["height"] >= 43.5
    assert pg.evaluate("document.documentElement.scrollWidth <= window.innerWidth + 1")
    keys_ready(pg)
    pg.tap("[data-qf-toggle]")                                                                           # shown by hand: kept open on the next search in this tab
    assert pg.locator("#qfBody").is_visible()
    pg.tap(".qf-go")
    pg.wait_for_selector("[data-qf-command]")
    assert pg.locator("#qfBody").is_visible() and "form=shown" in pg.url
    ctx.close()


def test_an_enum_with_many_values_is_one_dropdown_with_search_and_the_url_stays_the_same(page, url, be):
    page.goto(url + "/form/trading", wait_until="load")
    box = page.locator(".qf-field .di-multiselect").first                                # drishti-inputs' multi-select
    assert page.locator(".qf-field .di-multiselect").count() == 1                        # nine values: a multi-select; the book (three) stays a row of checkboxes
    assert page.locator('[name="v.book"]').count() == 3 and page.locator(".qf-field input[name='v.book']").first.is_visible()
    field = box.locator("input[role=combobox]")
    chips = lambda: box.locator(".di-chip-label").all_inner_texts()                     # noqa: E731
    assert chips() == [] and field.get_attribute("placeholder") == "Any" and page.locator(".di-ms-pop").count() == 0
    field.focus()
    page.keyboard.press("ArrowDown")                                                     # opens by keyboard; the field keeps the focus
    assert field.get_attribute("aria-expanded") == "true" and page.evaluate("document.activeElement.getAttribute('role')") == "combobox"
    page.keyboard.type("bond")                                                           # type to filter
    assert page.locator(".di-ms-pop .di-option .di-option-label").all_inner_texts() == ["BOND", "PUTTABLE_BOND"]
    page.keyboard.press("Enter")                                                         # picks the active option; the list stays open
    assert chips() == ["BOND"]
    page.locator(".di-ms-pop [data-act='all']").click()                                  # only the options the search matches
    assert chips() == ["BOND", "PUTTABLE_BOND"]
    field.fill("")
    page.keyboard.press("Escape")                                                        # Esc closes the list; the focus stays in the field
    assert field.get_attribute("aria-expanded") == "false" and page.evaluate("document.activeElement.getAttribute('role')") == "combobox"
    page.keyboard.type("repo")
    page.keyboard.press("Enter")
    page.keyboard.press("Escape")
    assert chips() == ["BOND", "PUTTABLE_BOND", "REPO"]
    assert sorted(page.eval_on_selector_all("input[type=hidden][name='v.productType']", "els => els.map(e => e.value)")) == ["BOND", "PUTTABLE_BOND", "REPO"]
    page.get_by_role("button", name="Search", exact=True).first.click()
    page.wait_for_url("**/form/trading?**")
    assert "v.productType=BOND" in page.url and "v.productType=PUTTABLE_BOND" in page.url and "v.productType=REPO" in page.url        # the criteria encoding is unchanged
    page.locator(".qf-toggle").click()                                                                                                   # the criteria fold away after a search
    box = page.locator(".qf-field .di-multiselect").first
    assert box.locator(".di-chip-label").all_inner_texts() == ["BOND", "PUTTABLE_BOND", "REPO"]                                          # and the page comes back as chosen
    box.locator("input[role=combobox]").click()                                         # its field (a click on a chip's x would remove it)
    page.locator(".di-ms-pop [data-act='clear']").click()
    assert box.locator(".di-chip").count() == 0


def test_the_dropdown_has_finger_sized_rows_on_a_phone(browser, url):
    ctx = browser.new_context(viewport={"width": 390, "height": 844}, has_touch=True, is_mobile=True, bypass_csp=True)
    pg = ctx.new_page()
    pg.goto(url + "/form/trading", wait_until="load")
    pg.locator(".qf-field .di-multiselect .di-ms-control").tap()
    pg.wait_for_selector(".di-ms-pop .di-option")
    small = pg.evaluate("[...document.querySelectorAll('.di-ms-pop .di-option, .di-ms-pop .di-btn, .qf-field .di-multiselect .di-ms-control')].filter(e => e.offsetParent && e.getBoundingClientRect().height < 43.5).length")
    assert small == 0
    assert pg.evaluate("document.documentElement.scrollWidth <= window.innerWidth + 1")
    ctx.close()


def test_the_forms_and_reports_icons_in_the_top_bar_open_the_forms_home_and_a_kind_opens_its_form(page, url, be):
    page.goto(url + "/t", wait_until="load")
    views = page.locator('.tbar-menu-btn', has_text="Views")
    assert page.locator('.tbar-menu-btn[aria-label^="Forms"]').count() == 0 and page.locator('.tbar-menu-btn[aria-label^="Reports"]').count() == 0
    views.click()
    assert page.locator('.mega-item[href="/reports"]').count() == 1                                 # Reports is an entry of Views too
    page.click('.mega-item[href="/forms"]')
    page.wait_for_url("**/forms")
    assert "active" in page.locator('.tbar-menu-btn', has_text="Views").get_attribute("class")         # Views is lit on the forms home
    page.fill("[data-forms-filter]", "zzz")
    assert page.locator("[data-forms-none]").is_visible() and not page.locator("[data-forms-pack]").first.is_visible()
    page.fill("[data-forms-filter]", "trade")
    page.click('a.qh-kind[href="/form/trading?kind=trade"]')
    page.wait_for_url("**/form/trading?kind=trade")
    assert "active" in page.locator('.tbar-menu-btn', has_text="Views").get_attribute("class")          # and on a form
    page.goto(url + "/forms", wait_until="load")
    assert "Trading" in page.locator("[data-forms-recent-list]").inner_text()                             # the form just opened is a recent form
    page.goto(url + "/reports", wait_until="load")
    assert "active" in page.locator('.tbar-menu-btn', has_text="Views").get_attribute("class")          # Views is lit on the reports page


def test_the_forms_home_and_the_icons_fit_a_laptop_and_a_phone(browser, url):
    ctx = browser.new_context(viewport={"width": 1280, "height": 800}, bypass_csp=True)
    pg = ctx.new_page()
    pg.goto(url + "/t", wait_until="load")
    pg.goto(url + "/forms", wait_until="load")                                       # Views → Forms, the forms home
    assert pg.evaluate("document.documentElement.scrollWidth <= document.documentElement.clientWidth")
    assert pg.evaluate("document.querySelector('.tbar-row1').getBoundingClientRect().height") < 70      # one row: no worse than before
    ctx.close()
    ctx = browser.new_context(viewport={"width": 390, "height": 780}, is_mobile=True, has_touch=True, bypass_csp=True)
    ph = ctx.new_page()
    ph.goto(url + "/forms", wait_until="load")
    assert ph.evaluate("document.documentElement.scrollWidth <= document.documentElement.clientWidth")
    for sel in ("a.qh-kind", "[data-forms-filter]"):
        assert ph.locator(sel).first.bounding_box()["height"] >= 43.5, sel
    ctx.close()


def test_endur_and_comswap_offer_only_their_sub_types_and_find_only_endur_swaps(page, url, be):
    """The production-shaped trade form: ticking ENDUR and ComSwap (a long list, so a drop-down) leaves the two ComSwap sub types in the
    sub type drop-down, and the results are Endur ComSwap trades only, with their source system in a column."""
    be.systems = True
    try:
        page.goto(url + "/form/trading", wait_until="load")
        page.locator('input[name="v.SOURCE_SYSTEM"][value="ENDUR"]').check()
        types = page.locator('.qf-field[data-field="PRODUCT_SUB_TYPE"] .di-multiselect')
        assert types.count() == 1                                                          # the sub type list is a multi-select that depends on the product
        product = page.locator('.qf-field[data-field="PRODUCT_TYPE"] .di-multiselect')
        product.locator("input[role=combobox]").fill("ComSwap")
        page.locator(".di-ms-pop .di-option", has_text="ComSwap").first.click()
        product.locator("input[role=combobox]").press("Escape")
        types.locator(".di-ms-control").click()                                            # the sub type's multi-select offers only what applies
        assert sorted(page.locator(".di-ms-pop .di-option .di-option-label").all_inner_texts()) == ["ENGY-B-SWAP", "ENGY-SWAP"]
        page.keyboard.press("Escape")
        page.get_by_role("button", name="Search", exact=True).first.click()
        page.wait_for_url("**/form/trading?**")
        assert "v.SOURCE_SYSTEM=ENDUR" in page.url and "v.PRODUCT_TYPE=ComSwap" in page.url
        assert "SOURCE_SYSTEM = 'ENDUR'" in be.asked[-1] and "PRODUCT_TYPE = 'ComSwap'" in be.asked[-1]
        wait_rows(page, 2)
        page.wait_for_selector(".rc-host .dg-row[data-key] [data-c='2']")
        rows = page.eval_on_selector_all(".rc-host .dg-row[data-key]", """els => els.map(r => [r.querySelector("[data-c='1']"), r.querySelector("[data-c='2']")].map(c => c ? c.innerText.trim() : null))""")
        assert len(rows) == 2 and all(r == ["ENDUR", "ComSwap"] for r in rows)
    finally:
        be.systems = False


@pytest.mark.parametrize("theme", ["dark", "light"])
def test_the_criteria_use_the_width_with_each_label_on_its_control(page, url, theme):
    """The groups span the page, their fields sit several to a row, a label sits on its control and no field box is a tall empty box."""
    from form_layout import assert_columns_layout
    page.goto(url + "/form/trading", wait_until="load")
    page.evaluate(f"document.documentElement.setAttribute('data-theme', '{theme}')")
    page.locator(".qf-fields-host .di-form-body").wait_for()
    m = assert_columns_layout(page, ".qf-fields-host", min_per_row=2)
    assert len(m["groups"]) >= 3


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
