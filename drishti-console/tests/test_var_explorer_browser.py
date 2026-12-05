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

"""The VaR explorer in a real browser (modules/banking/guides/VAR_GUIDE.md section 3), over the market-risk pack's committed VaR
data built into a scratch lake (lake demo --only market-risk/<the VaR kinds>) and served by its Delta connector, the demo connector OFF:

- VAR DESK DESK-RATES <GO> opens the explorer on the desk; the bank, a division, the desk, a book, a position and a trade each move every
  panel in place (no page load), drilled from the tree, the breadcrumb and the contributions; a desk is painted within the target and
  the time is printed (-s shows it);
- the three tabs: the P&L path's charts and ranked table, the history with its backtest (a replay until a node has two official
  end-of-day captures: the server captures the newest date when it starts), the contributions adding up to the VaR, by position and
  by trade;
- the official end-of-day record of the newest date: every node of both hierarchies, captured at start;
- the system basket and position pages: Drishti's derived positions (the var-positions connector) with the engine's figures computed as
  the page opens;
- "Construct your basket", one sheet: "+ basket" on a contribution row and on a tree row and a hint each land in their kind's column,
  columns pasted from Excel fill downward (a leading "-" takes away), every cell checked by the server (an id that is not live said in
  words on its cell), the basket's VaR the engine's own for the scope the server composed, Start from the whole bank flagging the +
  rows, Remove the not found, Download as .xlsx, Open without saving, saved as the sheet's lists, reopened in a fresh browser into the
  sheet column by column, edited (Save keeps the name as version 2), a system basket's Edit a copy, deleted through the confirm dialog;
  elsewhere no Basket in the top bar and Alt+B does nothing, the explorer opens the sheet with the basket kept;
- the pre-deal what-if under the sheet: a copy of a booked trade, unwound, before and after by the server's VaR engine (the compute workers off);
- an id that is not a live trade (VAR TRD 10000000) says so, never a VaR of 0 that looks computed;
- a trade page's Risk group (risk-links@1): its P&L vector and its VaR one click away, and why it has no exposure.

Screenshots go to DRISHTI_VAR_SHOTS when it names a folder. Skipped when Playwright, Chromium, the built server jar or a JDK is missing."""
import os
import time
import urllib.error
import urllib.parse
import json
import urllib.request
from pathlib import Path

import pytest


from test_workbench_browser import browser, wait  # noqa: F401 - fixtures and helpers
from select_helpers import choose, labels  # <drishti-select>: drishti-inputs' Select

ROOT = Path(__file__).resolve().parents[2]
#: the trade-grain files share one own server, on one worker (trade_grain_stack.GROUP, wb_live.own_group_stack)
pytestmark = pytest.mark.xdist_group("own-trade-grain")
VAR_DATA = ",".join([f"market-risk/{k}" for k in ("scenario-pv", "fx-scenario", "scenario-set", "var-limit")] + ["core/desk", "core/book", "core/legal-entity"] + ["trades/murex"])
SHOTS = os.environ.get("DRISHTI_VAR_SHOTS")
#: the time from a click on a desk to its painted panels (the product owner's target is 300 ms on the demo data); generous here, as the
#: suite runs beside builds: the measured time is printed and kept in the docs
PAINT_BUDGET_MS = int(os.environ.get("DRISHTI_VAR_PAINT_BUDGET_MS", "1500"))


@pytest.fixture(scope="module")
def stack(tmp_path_factory):
    """The cached VaR demo lake (built once per source hash by the Java loader; read-only, the server writes its own folders)."""
    import var_stack
    yield from var_stack.var_server(tmp_path_factory, var_stack.shared_lake(tmp_path_factory), shared=True,
                                    DRISHTI_MODULE_BANKING_VAR_WINDOW="all")  # the lane's var-all server: the full 509-scenario set the figures below are written for


@pytest.fixture(scope="module")
def trade_stack(request, tmp_path_factory):
    """A small trade-grain date (trade_grain_stack: a copy of the shared lake in the cache's own folder): the engine's trade paths, on the
    own server the trade-grain files share (one start for the group, on one worker)."""
    from trade_grain_stack import trade_grain_server
    yield from trade_grain_server(request, tmp_path_factory)


def _engine_ready(base, seconds=120, opener=None):
    """Waits until the engine answers the bank's VaR: the Delta connector comes up a moment after the server, and until then every VaR
    request answers "no P&L vectors", which a page would draw as its error, not as the figures the tests look for. ``opener``: a signed-in
    one (a console with sign-in on answers 401 to an anonymous ask)."""
    deadline = time.monotonic() + seconds
    while True:
        try:
            with (opener.open if opener else urllib.request.urlopen)(base + "/m/banking/api/var/scope?scope=BANK", timeout=10) as r:
                if r.status == 200:
                    return
        except (urllib.error.URLError, OSError):
            pass
        if time.monotonic() > deadline:
            pytest.fail(f"the VaR engine did not answer within {seconds} s")
        time.sleep(1)


def shot(pg, name):
    if SHOTS:
        Path(SHOTS).mkdir(parents=True, exist_ok=True)
        pg.screenshot(path=str(Path(SHOTS) / f"{name}.png"), full_page=True)


#: the rows a <drishti-grid> under a host holds (it draws only those in view: counted from its model)
ROWS_JS = "((document.querySelector('{0} drishti-grid') || {{}}).grid ? document.querySelector('{0} drishti-grid').grid.model.rowCount() : 0)"


def rows(pg, host):
    return pg.evaluate(ROWS_JS.format(host))


def bars(pg, host):
    """The first series of the <drishti-chart> under a host, as drawn (its values: a bar's height, a bin's count)."""
    wait(pg, "!!(document.querySelector('%s drishti-chart') || {}).chart && !!document.querySelector('%s drishti-chart').chart.built" % (host, host))
    return pg.evaluate("document.querySelector('%s drishti-chart').chart.built.option.series[0].data"
                       ".map((d) => Array.isArray(d.value) ? d.value[d.value.length - 1] : (d && d.value !== undefined ? d.value : d))" % host)


def painted(pg, scope):
    wait(pg, "document.querySelector('[data-var]').dataset.painted === %r" % scope)
    return int(pg.get_attribute("[data-var]", "data-paint-ms"))


def open_var(browser, base, path, size=None):
    pg = browser.new_page(viewport=size or {"width": 1600, "height": 1000})
    pg.goto(base + path)
    return pg


def tree_go(pg, scope):
    """A scope from the tree: its row when the tree shows it, else the tree's breadcrumb up to it (the tree shows only the chosen scope)."""
    row = pg.locator('.vx-tree .dg-row[data-scope="%s"]' % scope)
    if row.count():
        row.click()
    else:
        pg.locator('[data-vx-tree-crumb] a[href="?scope=%s"]' % urllib.parse.quote(scope, safe="~")).click()


def test_the_command_opens_the_desk_and_a_drill_from_bank_to_trade_stays_in_place(trade_stack, browser):
    pg = open_var(browser, str(trade_stack), "/go?q=" + "VAR DESK DESK-RATES <GO>".replace(" ", "+"))
    assert "/var?scope=DESK%3ADESK-RATES" in pg.url or "/var?scope=DESK:DESK-RATES" in pg.url
    painted(pg, "DESK:DESK-RATES")
    assert pg.locator(".vx-tile").count() == 6
    assert pg.locator(".vx-crumb .cur").inner_text().startswith("Rates")
    pg.evaluate("window.__marker = 1")                                       # survives only while the page is not reloaded
    # the tree shows only the chosen scope: the desk and its books, a breadcrumb up (VAR_GUIDE.md 3.2)
    wait(pg, "document.querySelectorAll('.vx-tree .dg-row[data-scope]').length > 1 && !document.querySelector('[data-vx-tree-crumb]').hidden")

    tree_go(pg, "NODE:MGMT~BANK")
    painted(pg, "NODE:MGMT~BANK")
    bank_var = pg.locator('.vx-tile[data-tile="0"] .v').inner_text()
    # a desk the page has not fetched ahead (the bank's children are its divisions): the whole round trip
    tree_go(pg, "NODE:MGMT~DESK-INFL")
    cold = painted(pg, "NODE:MGMT~DESK-INFL")
    tree_go(pg, "NODE:MGMT~DIV-MARKETS")
    painted(pg, "NODE:MGMT~DIV-MARKETS")
    # the desk, timed from the click (its children were fetched ahead while the division was read)
    pg.wait_for_timeout(300)
    ms = []
    for _ in range(3):
        tree_go(pg, "NODE:MGMT~DESK-COMM")
        ms.append(painted(pg, "NODE:MGMT~DESK-COMM"))
        tree_go(pg, "NODE:MGMT~DIV-MARKETS")
        painted(pg, "NODE:MGMT~DIV-MARKETS")
    tree_go(pg, "NODE:MGMT~DESK-RATES")
    first = painted(pg, "NODE:MGMT~DESK-RATES")
    print(f"\nVaR explorer, click to painted for a desk: not fetched ahead {cold} ms; fetched ahead (DESK-RATES) {first} ms; "
          f"again {ms} ms")
    assert min(ms) <= PAINT_BUDGET_MS and first <= PAINT_BUDGET_MS and cold <= PAINT_BUDGET_MS * 2
    assert pg.locator('.vx-tile[data-tile="0"] .v').inner_text() != bank_var
    shot(pg, "explorer-desk-path")

    # contributions: the desk's books add up to its VaR; drill into the first book, its first position, its first trade
    pg.locator('.vx-tab[data-tab="contrib"]').click()
    wait(pg, "document.querySelectorAll('[data-vx-ctable] .dg-row[data-scope]').length > 0")
    book = pg.locator("[data-vx-ctable] .dg-row[data-scope]").first.get_attribute("data-scope")
    assert book.startswith("NODE:MGMT~BOOK-")
    shot(pg, "explorer-desk-contributions")
    pg.locator("[data-vx-ctable] .dg-row[data-scope]").first.click()
    painted(pg, book)
    wait(pg, "document.querySelectorAll('[data-vx-ctable] .dg-row[data-scope^=\"POS:\"]').length > 0")
    pos = pg.locator('[data-vx-ctable] .dg-row[data-scope^="POS:"]').first.get_attribute("data-scope")
    assert pg.locator('[data-vx-ctable] .dg-row[data-scope^="POS:"] .vx-chip').first.inner_text() in ("LONG", "SHORT")
    pg.locator('[data-vx-ctable] .dg-row[data-scope^="POS:"]').first.click()
    painted(pg, pos)
    assert "BOOK-" in pg.locator(".vx-crumb").inner_text()
    wait(pg, "document.querySelectorAll('[data-vx-ctable] .dg-row[data-scope^=\"TRD:\"]').length > 0")
    trd = pg.locator('[data-vx-ctable] .dg-row[data-scope^="TRD:"]').first.get_attribute("data-scope")
    pg.locator('[data-vx-ctable] .dg-row[data-scope^="TRD:"]').first.click()
    painted(pg, trd)
    shot(pg, "explorer-trade")
    # the breadcrumb goes back up; the browser's Back too; never a page load
    pg.locator(".vx-crumb a").first.click()
    painted(pg, "NODE:MGMT~BANK")
    pg.go_back()
    painted(pg, trd)
    assert pg.evaluate("window.__marker") == 1
    pg.close()


def test_the_limit_letters_tree_a_letter_its_desk_and_a_trade(trade_stack, browser):
    """2.9.5 (modules/banking/guides/VAR_GUIDE.md section 15.14): the selector lists the date's hierarchies by title (the pack's MGMT, LEGAL and LL);
    LL is kept in the link; a letter carries its limit bar; a drill from the letter to its desk node to a position and a trade stays in
    place; LL:<letter> in the scope box is the letter's node."""
    pg = open_var(browser, str(trade_stack), "/var?scope=BANK")
    painted(pg, "BANK")
    wait(pg, "(document.querySelector('[data-vx-hierarchy]').component || {options: []}).options.length >= 3")
    titles = labels(pg, "[data-vx-hierarchy]")
    assert {"Management", "Legal entities", "Limit letters"} <= set(titles)
    choose(pg, "[data-vx-hierarchy]", "LL")
    wait(pg, "document.querySelectorAll('.vx-tree .dg-row[data-scope^=\"NODE:LL~LL-\"]').length > 3")
    assert "hierarchy=LL" in pg.url
    letter = pg.locator('.vx-tree .dg-row[data-scope^="NODE:LL~LL-"]').first.get_attribute("data-scope")
    assert "/" not in letter
    assert pg.locator('.vx-tree .dg-row[data-scope="%s"] .dg-cell[aria-colindex="4"] .dt-bar' % letter).count() + \
        pg.locator('.vx-tree .dg-row[data-scope="%s"] .dg-cell[aria-colindex="4"] *' % letter).count() > 0
    pg.locator('.vx-tree .dg-row[data-scope="%s"]' % letter).click()
    painted(pg, letter)
    shot(pg, "explorer-limit-letter")
    pg.locator('.vx-tab[data-tab="contrib"]').click()
    wait(pg, "document.querySelectorAll('[data-vx-ctable] .dg-row[data-scope]').length > 0")
    desk = pg.locator("[data-vx-ctable] .dg-row[data-scope]").first.get_attribute("data-scope")
    assert desk.startswith(letter + "/DESK-")
    pg.locator("[data-vx-ctable] .dg-row[data-scope]").first.click()
    painted(pg, desk)
    wait(pg, "document.querySelectorAll('[data-vx-ctable] .dg-row[data-scope^=\"POS:\"]').length > 0")
    pos = pg.locator('[data-vx-ctable] .dg-row[data-scope^="POS:"]').first.get_attribute("data-scope")
    pg.locator('[data-vx-ctable] .dg-row[data-scope^="POS:"]').first.click()
    painted(pg, pos)
    wait(pg, "document.querySelectorAll('[data-vx-ctable] .dg-row[data-scope^=\"TRD:\"]').length > 0")
    trd = pg.locator('[data-vx-ctable] .dg-row[data-scope^="TRD:"]').first.get_attribute("data-scope")
    pg.locator('[data-vx-ctable] .dg-row[data-scope^="TRD:"]').first.click()
    painted(pg, trd)
    pg.close()
    # the scope word: LL:<letter> is the letter's node (its VaR the tree's)
    word = "LL:" + letter.split("~", 1)[1]
    pg = open_var(browser, str(trade_stack), "/var?scope=" + word)
    painted(pg, word)
    assert pg.locator('.vx-tile[data-tile="0"] .v').inner_text()
    pg.close()


def test_the_tabs_path_history_and_contributions(trade_stack, browser):
    pg = open_var(browser, str(trade_stack), "/var?scope=DESK:DESK-FX")
    painted(pg, "DESK:DESK-FX")
    assert len([c for c in bars(pg, "[data-vx-histo]") if c]) > 10                        # the server's bins with a count
    assert len(bars(pg, "[data-vx-tail]")) == 25
    assert len(bars(pg, "[data-vx-series]")) == 509
    assert rows(pg, "[data-vx-pathtable]") == 60
    assert pg.locator("[data-vx-pathtable] .dg-row.vx-hl .dg-cell").first.inner_text() == "6"   # the VaR scenario
    pg.locator("[data-vx-more]").click()
    wait(pg, "%s === 120" % ROWS_JS.format("[data-vx-pathtable]"))
    pg.locator("[data-vx-pathtable] .dg-row .dg-cell").first.click()                        # the worst scenario's contributors
    wait(pg, "document.querySelector('[data-vx-drill]') && !document.querySelector('[data-vx-drill]').hidden"
             " && document.querySelectorAll('[data-vx-drill] .dg-row').length > 0")
    pg.locator('.vx-tab[data-tab="hist"]').click()
    wait(pg, "document.querySelector('[data-var]').dataset.tabPainted === 'hist'")
    assert rows(pg, "[data-vx-histtable]") >= 200                                           # today's members over 250 scenario days
    assert "Replay" in pg.locator("[data-vx-hist-note]").inner_text()                       # one official date so far: no official series
    wait(pg, "!!(document.querySelector('[data-vx-hline] drishti-chart') || {}).chart && !!document.querySelector('[data-vx-hline] drishti-chart').chart.built")
    assert pg.evaluate("document.querySelector('[data-vx-hline] drishti-chart').chart.built.option.series"
                       ".filter((x) => x.name === '−VaR' || x.name === '−ES').length") == 2
    shot(pg, "explorer-history")
    pg.locator('.vx-tab[data-tab="contrib"]').click()
    wait(pg, "document.querySelector('[data-var]').dataset.tabPainted === 'contrib'")
    total = pg.evaluate("Number(document.querySelector('[data-vx-ctotal] [data-sum-component]').textContent.replace(/,/g, ''))")
    var = pg.evaluate("window.Drishti.VarExplorer.state.head.var")
    assert abs(total - var) <= rows(pg, "[data-vx-ctable]")                                # rounded each: within a unit a row
    pg.locator('.vx-segb[data-by="trade"]').click()
    wait(pg, "document.querySelectorAll('[data-vx-ctable] .dg-row[data-scope^=\"TRD:\"]').length > 0")
    pg.close()


def sheet_live(pg):
    """Waits until the sheet shows the server's answer for what it holds now (its lists)."""
    wait(pg, "(() => { const l = document.querySelector('[data-vb-live]'); return l && l.dataset.sig === window.Drishti.VarBasket.signature()"
             " && !l.classList.contains('computing'); })()", 60)


def type_and_pick(pg, text, expect=None):
    """Types into the sheet's type-ahead, waits for the engine's hints, picks the first with Enter (after ArrowDown and ArrowUp)."""
    pg.locator("[data-vb-find]").fill("")
    pg.locator("[data-vb-find]").type(text, delay=15)
    wait(pg, "document.querySelector('[data-vb-hints]').dataset.q === %r && document.querySelectorAll('[data-vb-hint]').length > 0" % text, 30)
    first = pg.locator("[data-vb-hint]").first
    if expect:
        assert expect in first.inner_text(), first.inner_text()
    pg.locator("[data-vb-find]").press("ArrowDown")
    pg.locator("[data-vb-find]").press("ArrowUp")
    scope = first.get_attribute("data-vb-hint")
    pg.locator("[data-vb-find]").press("Enter")
    return scope


def cell(pg, key, row):
    return pg.locator(f'[data-vb-cell="{key}:{row}"]')


def paste(pg, text):
    """Pastes Excel's text into the sheet at its selected cell, as Ctrl+V does."""
    pg.evaluate("""(t) => { const dt = new DataTransfer(); dt.setData('text/plain', t);
        document.querySelector('[data-vb-sheet]').dispatchEvent(new ClipboardEvent('paste', {clipboardData: dt, bubbles: true, cancelable: true})); }""", text)


def test_construct_your_basket_sheet_paste_checks_save_reopen_edit_and_delete(trade_stack, browser, request):
    from browser_harness import unique
    name = unique(request, "rates-mix")                                       # the basket's name, this test's own
    pg = open_var(browser, str(trade_stack), "/var?scope=BOOK:BOOK-RATES-1")
    pg.evaluate("localStorage.removeItem(window.Drishti.key('drishti.varBasket2'))")
    pg.reload()
    painted(pg, "BOOK:BOOK-RATES-1")
    assert pg.locator("[data-vx-basket]").is_hidden()                       # a node, an empty sheet: no strip
    # "+ basket" on a contribution row: the sheet opens with the position in its column
    pg.locator('.vx-tab[data-tab="contrib"]').click()
    wait(pg, "document.querySelectorAll('[data-vx-ctable] .dg-row[data-scope^=\"POS:\"]').length > 1")
    pos = pg.locator('[data-vx-ctable] .dg-row[data-scope^="POS:"]').first.get_attribute("data-scope")
    pg.locator(f'[data-vx-ctable] .dg-row[data-scope="{pos}"] [data-vx-add]').click()
    wait(pg, "!document.querySelector('[data-vx-basket]').hidden && !!document.querySelector('[data-vb-cell=\"POS:0\"]')"
             " && document.querySelector('[data-vb-cell=\"POS:0\"]').textContent === %r" % pos[4:])
    assert pg.evaluate("document.querySelector('[data-var]').dataset.painted") == "BOOK:BOOK-RATES-1"   # the row's click did not drill
    assert pg.locator("[data-basket-count]").inner_text() == "1"
    assert "Construct your basket" in pg.locator("[data-var-basket]").inner_text()
    assert "unsaved basket" in pg.locator("[data-vb-state]").inner_text()
    # the type-ahead: a system basket lands in the System basket column
    port = type_and_pick(pg, "pf-usd", expect="PORT")
    assert port == "PORT:PF-USD-RATES"
    wait(pg, "(document.querySelector('[data-vb-cell=\"PORT:0\"]') || {}).textContent === 'PF-USD-RATES'")
    # "+ basket" on a tree row: the FX desk lands in the Desk column
    pg.locator('[data-vx-tree-crumb] a[href="?scope=NODE%3AMGMT~BANK"]').click()     # up to the bank: the whole tree (it shows only the chosen scope)
    painted(pg, "NODE:MGMT~BANK")
    wait(pg, "!!document.querySelector('.vx-tree .dg-row[data-scope=\"NODE:MGMT~DESK-FX\"]')")
    pg.locator('.vx-tree .dg-row[data-scope="NODE:MGMT~DESK-FX"] [data-vx-add]').click(force=True)
    wait(pg, "(document.querySelector('[data-vb-cell=\"DESK:0\"]') || {}).textContent === 'DESK-FX'")
    # columns pasted from Excel: three trades of the portfolio (the third taken away by its leading "-") and one that is not live
    trades = pg.evaluate("fetch('/m/banking/api/var/scope/contributions?scope=PORT:PF-USD-RATES&by=trade').then(r => r.json()).then(d => d.rows.slice(0, 3).map(r => r.key))")
    cell(pg, "TRD", 0).click()
    paste(pg, f"{trades[0]}\n{trades[1]}\n-{trades[2]}\n10000000\n")
    sheet_live(pg)
    assert [cell(pg, "TRD", r).inner_text() for r in range(4)] == [trades[0], trades[1], "-" + trades[2], "10000000"]
    # every cell checked by the server: found, or not found with the reason in words
    assert "okc" in cell(pg, "TRD", 0).get_attribute("class") and "okc" in cell(pg, "PORT", 0).get_attribute("class")
    assert "badc" in cell(pg, "TRD", 3).get_attribute("class")
    assert "TRD:10000000 is not a live trade" in cell(pg, "TRD", 3).get_attribute("title")
    checks = pg.locator("[data-vb-checks]").inner_text()
    assert "1 not found" in checks and "TRD:10000000 is not a live trade" in checks, checks
    # the figures are the engine's: the same VaR as the scope the server composed
    scope = pg.evaluate("window.Drishti.VarBasket.compose()")
    assert scope.endswith(" - TRD:" + trades[2]) and "PORT:PF-USD-RATES" in scope, scope
    sel_var = float(pg.get_attribute("[data-vb-live]", "data-var"))
    head = pg.evaluate("(s) => fetch('/m/banking/api/var/scope?scope=' + encodeURIComponent(s)).then(r => r.json())", scope)
    assert sel_var > 0 and sel_var == head["var"]
    live = pg.locator("[data-vb-live]").inner_text()
    assert "VAR" in live.upper() and "SUM OF THE PARTS" in live.upper() and "DIVERSIFICATION" in live.upper(), live
    shot(pg, "basket-sheet")
    # Start from the whole bank: the + rows add nothing, said so; untick
    pg.check("[data-vb-bank]")
    sheet_live(pg)
    assert "warnc" in cell(pg, "PORT", 0).get_attribute("class")
    assert "adds nothing" in cell(pg, "PORT", 0).get_attribute("title")
    pg.uncheck("[data-vb-bank]")
    sheet_live(pg)
    assert float(pg.get_attribute("[data-vb-live]", "data-var")) == sel_var
    # Remove the not found: the figures stay
    pg.locator("[data-vb-remove-missing]").click()
    sheet_live(pg)
    assert float(pg.get_attribute("[data-vb-live]", "data-var")) == sel_var
    assert "not found" not in pg.locator("[data-vb-checks]").inner_text()
    # Download as .xlsx: the server's workbook
    with pg.expect_download() as dl:
        pg.locator("[data-vb-xlsx]").click()
    assert dl.value.suggested_filename.endswith(".xlsx")
    # open without saving: the explorer on the ad-hoc scope
    pg.locator("[data-vb-open]").click()
    wait(pg, "window.Drishti.VarExplorer.state.head && window.Drishti.VarExplorer.state.head.kind === 'adhoc'"
             " && document.querySelector('[data-var]').dataset.painted === window.Drishti.VarBasket.compose()", 60)
    assert pg.evaluate("window.Drishti.VarExplorer.state.head.var") == sel_var
    assert "unsaved basket" in pg.locator(".vx-crumb").inner_text()
    # save: a basket kept as the sheet's lists; the explorer moves to it
    pg.locator("[data-vb-name]").fill(name)
    pg.locator("[data-vb-save]").click()
    wait(pg, "document.querySelector('[data-var]').dataset.saved && (document.querySelector('[data-var]').dataset.painted || '').indexOf('BASKET:') === 0", 60)
    basket = pg.get_attribute("[data-var]", "data-saved")
    assert basket.endswith("/" + name)
    assert pg.evaluate("window.Drishti.VarExplorer.state.head.var") == sel_var
    assert "saved basket · " + basket in pg.locator("[data-vb-state]").inner_text()
    kept = pg.evaluate("(id) => fetch('/m/banking/api/var/baskets/' + id).then(r => r.json())", basket)
    assert kept["sheet"]["TRD"][:2] == trades[:2] and kept["version"] == 1
    wait(pg, "document.querySelectorAll('[data-vx-baskets-mine] [data-vx-edit=\"BASKET:%s\"]').length > 0" % basket)
    wait(pg, "document.querySelector('[data-vx-basket]').hidden")            # 2.9.11.b: saved, the sheet collapses
    # the saved basket is in My baskets (the toolbar's drop-down), its name with its buttons after it, the scope on the page chosen
    pg.locator('[data-vx-pick="mine"] [data-vx-pick-btn]').click()
    row = pg.locator("[data-vx-baskets-mine] .vx-opt", has=pg.locator(f'[data-vx-edit="BASKET:{basket}"]'))
    assert row.locator(".lbl").is_visible() and name in row.locator(".lbl").inner_text()
    assert row.get_attribute("aria-selected") == "true"
    shot(pg, "basket-saved")
    pg.keyboard.press("Escape")
    # captured, and the capture reopened with its numbers
    pg.locator('.vx-tab[data-tab="captures"]').click()
    pg.locator("[data-vx-cap-note]").fill("before the unwind")
    pg.locator("[data-vx-capture]").click()
    wait(pg, "document.querySelector('[data-var]').dataset.lastCapture && document.querySelectorAll('[data-vx-captable] .dg-row[data-capture]').length > 0")
    cap = pg.get_attribute("[data-var]", "data-last-capture")
    pg.locator(f'[data-vx-captable] .dg-row[data-capture="{cap}"] button', has_text="Reopen").click()
    wait(pg, "document.querySelector('[data-vx-compare]').dataset.reopened === %r" % cap)
    assert float(pg.get_attribute("[data-vx-compare]", "data-var")) == sel_var
    pg.close()

    # a fresh browser (nothing kept): opening the basket loads it back into the sheet, column by column
    ctx = browser.new_context(viewport={"width": 1600, "height": 1000})
    pg = ctx.new_page()
    pg.goto(str(trade_stack) + "/go?q=" + f"VAR SCOPE {basket} <GO>".replace(" ", "+"))
    wait(pg, "window.Drishti.VarExplorer && window.Drishti.VarExplorer.state.head && window.Drishti.VarExplorer.state.head.kind === 'basket'", 60)
    wait(pg, "window.Drishti.VarBasket.state.saved && window.Drishti.VarBasket.state.saved.id === %r && window.Drishti.VarBasket.parts() === 6" % basket)
    assert pg.locator("[data-vx-basket]").is_hidden()                       # loaded; the sheet waits for the link
    pg.locator("[data-vx-basket-open]").click()
    wait(pg, "!document.querySelector('[data-vx-basket]').hidden && !!document.querySelector('[data-vb-cell=\"TRD:2\"]')")
    sheet_live(pg)
    assert cell(pg, "TRD", 2).inner_text() == "-" + trades[2] and cell(pg, "PORT", 0).inner_text() == "PF-USD-RATES"
    assert "saved basket · " + basket in pg.locator("[data-vb-state]").inner_text()
    assert pg.locator("[data-vb-name]").input_value() == name
    # the sheet's saved-basket picker (drishti-inputs' Select, searchable) asks the server when it opens: the basket is listed
    pg.locator("[data-vb-pick] .di-select-control").click()
    wait(pg, "document.querySelector('[data-vb-pick]').component.options.some(o => o.value === 'BASKET:%s')" % basket)
    assert pg.evaluate("document.activeElement.classList.contains('di-select-search')")
    pg.keyboard.press("Escape")
    assert pg.evaluate("document.querySelector('[data-vb-pick]').value") is None      # opening one does not change the sheet
    # Edit: a change, and Save keeps the name as a new version
    assert "Save as version 2" in pg.locator("[data-vb-save]").inner_text()
    cell(pg, "DESK", 0).click()
    pg.keyboard.press("Delete")
    sheet_live(pg)
    pg.locator("[data-vb-save]").click()
    wait(pg, "document.querySelector('[data-vb-msg]').textContent.indexOf('version 2') >= 0", 60)
    kept = pg.evaluate("(id) => fetch('/m/banking/api/var/baskets/' + id).then(r => r.json())", basket)
    assert kept["version"] == 2 and "DESK" not in kept["sheet"]
    # the selection survives a reload
    pg.reload()
    wait(pg, "window.Drishti.VarExplorer && window.Drishti.VarExplorer.state.head && window.Drishti.VarBasket.parts() === 5", 60)
    assert pg.locator("[data-vx-basket]").is_hidden()                       # kept, not opened: only the link opens it
    # a system basket is the bank's: Edit a copy opens its parts as your own unsaved basket
    pg.locator('[data-vx-pick="system"] [data-vx-pick-btn]').click()           # System baskets: the bank's, kept in Drishti
    pg.locator('[data-vx-baskets-system] [data-vx-edit="PORT:PF-USD-RATES"]').click()
    wait(pg, "window.Drishti.VarBasket.state.copyOf === 'PF-USD-RATES' && !document.querySelector('[data-vx-basket]').hidden")
    assert "your own basket" in pg.locator("[data-vb-save]").inner_text()
    # Delete, through the confirm dialog
    # the sheet's cell gives up its focus first (its edit is committed and the explorer follows), then the row's Delete
    pg.locator("[data-vb-name]").focus()
    pg.wait_for_timeout(800)
    pg.locator('[data-vx-pick="mine"] [data-vx-pick-btn]').click()
    pg.locator(f'[data-vx-baskets-mine] [data-vx-delete="{basket}"]').click()
    pg.locator("[data-sd-dialog]").wait_for(state="visible")
    pg.locator("[data-sd-yes]").click()
    pg.locator(f'[data-vx-delete="{basket}"]').wait_for(state="detached")
    assert pg.evaluate("(id) => fetch('/m/banking/api/var/baskets/' + id).then(r => r.status)", basket) == 404
    # anywhere else: no Basket in the top bar and Alt+B does nothing; the explorer opens the sheet with the basket kept (this browser)
    pg.goto(str(trade_stack) + "/t")
    wait(pg, "!!document.querySelector('header, nav')")
    assert pg.locator("[data-basket-btn]").count() == 0
    pg.keyboard.press("Alt+b")
    pg.wait_for_timeout(300)
    assert pg.locator("[data-vb-popup]").count() == 0 and pg.locator("[data-vb-sheet]").count() == 0
    pg.goto(str(trade_stack) + "/var?scope=BANK")
    wait(pg, "window.Drishti.VarExplorer && window.Drishti.VarExplorer.state.head", 60)
    n = pg.evaluate("window.Drishti.VarBasket.parts()")
    assert n > 0 and int(pg.locator("[data-vx-basket-open] [data-basket-count]").inner_text().replace(",", "")) == n
    pg.keyboard.press("Alt+b")
    wait(pg, "!document.querySelector('[data-vx-basket]').hidden && !!document.querySelector('[data-vb-sheet]')")
    ctx.close()


def test_the_pre_deal_what_if_under_the_sheet(trade_stack, browser):
    """A copy of a booked trade, unwound (factor -1), added to the basket: VaR and ES before and after by the server's VaR engine."""
    pg = open_var(browser, str(trade_stack), "/var?scope=DESK:DESK-FX")
    pg.evaluate("localStorage.removeItem(window.Drishti.key('drishti.varBasket2'))")
    pg.reload()
    painted(pg, "DESK:DESK-FX")
    trd = pg.evaluate("fetch('/m/banking/api/var/scope/contributions?scope=DESK:DESK-FX&by=trade').then(r => r.json()).then(d => d.rows[0].key)")
    pg.locator("[data-vx-whatif]").click()                                   # What-if… in the toolbar: the desk into the sheet
    wait(pg, "!document.querySelector('[data-vx-basket]').hidden && window.Drishti.VarBasket.parts() === 1")
    pg.locator("[data-vb-whatif-trade]").fill(trd)
    pg.locator("[data-vb-whatif-factor]").fill("-1")
    pg.locator("[data-vb-whatif-run]").click()
    wait(pg, "!!document.querySelector('[data-vb-whatif-out]').dataset.done", 180)
    out = pg.locator("[data-vb-whatif-out]").inner_text()
    assert pg.get_attribute("[data-vb-whatif-out]", "data-done") == "ready", out
    assert all(w in out.lower() for w in ("before", "after", "incremental", "var 99%")), out
    assert pg.locator(f'[data-vb-whatif-chip="{trd}"]').count() == 1
    shot(pg, "basket-whatif")
    pg.close()


def test_an_id_that_is_not_a_live_trade_says_so(stack, browser):
    pg = open_var(browser, str(stack), "/go?q=" + "VAR TRD 10000000 <GO>".replace(" ", "+"))
    wait(pg, "document.querySelector('[data-var]') && document.querySelector('[data-var]').dataset.empty === 'true'", 60)
    notes = pg.locator("[data-vx-notices]").inner_text()
    assert "TRD:10000000 is not a live trade on" in notes and "no P&L vector" in notes, notes
    assert pg.locator('.vx-tile[data-tile="0"] .v').inner_text() == "—"
    assert "no trades" in pg.locator('.vx-tile[data-tile="0"] .s').inner_text()
    shot(pg, "explorer-not-live")
    pg.close()


def test_a_trade_page_has_its_risk_links(trade_stack, browser):
    """risk-links@1 on every deal Sutra: the P&L vector and the VaR of a live trade one click away; no exposure run here, said so."""
    trd = urllib.request.urlopen(str(trade_stack) + "/m/banking/api/var/scope/contributions?scope=DESK:DESK-RATES&by=trade", timeout=60)
    import json
    tid = [r["key"] for r in json.loads(trd.read())["rows"] if r["key"].startswith("MX-")][0]
    pg = open_var(browser, str(trade_stack), "/go?q=" + f"TRD {tid} <GO>".replace(" ", "+"))
    wait(pg, "!!document.querySelector('#p-risk')", 60)
    risk = pg.locator("#p-risk")
    wait(pg, "document.querySelector('#p-risk').innerText.indexOf('HS-509') >= 0 || document.querySelector('#p-risk').innerText.indexOf('not loaded') >= 0", 30)
    if "not loaded" in risk.inner_text():                                     # the date was still loading: open it again
        pg.reload()
        wait(pg, "!!document.querySelector('#p-risk') && document.querySelector('#p-risk').innerText.indexOf('HS-509') >= 0", 60)
    text = risk.inner_text()
    assert f"PNL-{tid}-HS-509" in text and f"TRD:{tid}" in text, text   # 2.9.5: PNL-<trade>-<set>
    assert "no exposure" in text, text
    assert risk.locator(f'a[href*="/v/pnl-vector/PNL-{tid}-HS-509"]').count() == 1
    assert risk.locator('a[href*="/v/var-result/"]').count() == 1
    shot(pg, "trade-risk-links")
    pg.locator(f'#p-risk a[href*="/v/pnl-vector/"]').click()
    wait(pg, "location.pathname.indexOf('/v/pnl-vector/') === 0", 30)
    pg.close()


def test_a_system_basket_page_lists_its_positions_and_opens_one_beside(stack, browser):
    """A system basket's page (the system-basket kind of the basket store, its Sutra; the demo's seeded at start, the demo connector off):
    PORT <id> opens it; the positions table has its rows; a click on a position (not its link) opens its trades beside; POS <id> opens
    the position's own page; an old link of the removed portfolio kind opens the same page; PORT alone lists the system baskets."""
    pg = open_var(browser, str(stack), "/go?q=" + "PORT PF-RATES-DESK <GO>".replace(" ", "+"))
    assert "/v/system-basket/PF-RATES-DESK" in pg.url
    wait(pg, "document.querySelectorAll('#p-positions tbody tr').length > 3")
    assert "Rates desk" in pg.content()
    first = pg.evaluate("document.querySelector('#p-positions tbody tr').cells[0].textContent.trim()")
    pg.locator("#p-positions tbody tr").first.locator("td").nth(1).click()
    wait(pg, "document.querySelectorAll('#p-position-trades tbody tr').length > 0")
    shot(pg, "portfolio-page")                                             # the guides' picture keeps its name
    pg.goto(str(stack) + "/go?q=" + f"POS {first} <GO>".replace(" ", "+").replace("~", "%7E"))
    wait(pg, "document.querySelectorAll('#p-trades tbody tr').length > 0 && !!document.querySelector('#p-dist')")
    assert "/v/position/" in pg.url
    wait(pg, "document.querySelectorAll('#p-trade-var tbody tr').length > 0")               # the engine's figures, computed as it opened
    shot(pg, "position-page")
    pg.goto(str(stack) + "/v/portfolio/PF-ASHA-UNWIND")                   # an old link: the system basket of positions and trades
    wait(pg, "location.pathname.indexOf('/v/system-basket/PF-ASHA-UNWIND') === 0", 30)
    wait(pg, "document.querySelectorAll('#p-positions tbody tr').length > 3")
    pg.goto(str(stack) + "/go?q=PORT+%3CGO%3E")                           # PORT alone: the system baskets to pick from
    wait(pg, "document.querySelectorAll('.dg-row[data-key]').length > 3", 30)
    # the records grid draws only the rows in view (28 baskets, one long definition each): its quick filter finds the one asked for
    pg.locator("input.dg-quick").first.fill("PF-RATES-DESK")
    wait(pg, "[...document.querySelectorAll('.dg-row[data-key]')].some(r => r.innerText.indexOf('PF-RATES-DESK') >= 0)", 30)
    pg.close()


def test_the_newest_date_is_captured_officially_at_start(stack):
    """Every node of every hierarchy (MGMT and LEGAL from the rows, 88; the limit letters LL from the columns, 43, 2.9.5) captured by the
    server for the newest date (VAR_GUIDE.md section 19)."""
    import json
    deadline = time.monotonic() + 120
    record = None
    while record is None and time.monotonic() < deadline:
        try:
            with urllib.request.urlopen(str(stack) + "/m/banking/api/var/official", timeout=30) as r:
                record = json.loads(r.read())
        except urllib.error.HTTPError:
            time.sleep(1)                                                   # 404 until the capture at start has written it
    assert record is not None, "no official record within 120 s"
    assert record["resultVersion"] == 1 and len(record["nodes"]) == 88 + 43
    assert record["nodes"]["LL~BANK"]["captureId"].startswith("CAP-")
    assert record["nodes"]["MGMT~DESK-FX"]["captureId"].startswith("CAP-")
    assert {n["hierarchy"] for n in record["nodes"].values()} == {"MGMT", "LEGAL", "LL"}


def test_the_scopes_panel_and_the_tree_columns_resize_and_are_kept(stack, browser):
    """The Scopes panel's splitter and the tree's columns (drishti-core's resize): dragged, kept after a reload, Home resets."""
    pg = open_var(browser, str(stack), "/var?scope=BANK")
    painted(pg, "BANK")
    wait(pg, "document.querySelector('.vx-tree .dg-hcell.dg-leaf[aria-colindex=\"2\"] .dg-resize') && document.querySelector('.vx-layout > [data-resize=\"panel\"]')")
    side = lambda: pg.evaluate("document.querySelector('.vx-tree-panel').getBoundingClientRect().width")  # noqa: E731
    var_col = lambda: pg.evaluate("document.querySelector('.vx-tree .dg-row[data-scope] > .dg-cell[aria-colindex=\"2\"]').getBoundingClientRect().width")  # noqa: E731
    w0, c0 = side(), var_col()

    def drag(sel, dx):
        b = pg.locator(sel).first.bounding_box()
        x, y = b["x"] + b["width"] / 2, b["y"] + min(b["height"] / 2, 40)
        pg.mouse.move(x, y)
        pg.mouse.down()
        pg.mouse.move(x + dx, y, steps=6)
        pg.mouse.up()
    drag('.vx-layout > [data-resize="panel"]', 120)
    assert abs(side() - (w0 + 120)) <= 3
    drag('.vx-tree .dg-hcell.dg-leaf[aria-colindex="2"] .dg-resize', 30)
    assert abs(var_col() - (c0 + 30)) <= 3                                        # the rows follow the header
    pg.reload()
    painted(pg, "BANK")
    wait(pg, "document.querySelector('.vx-tree .dg-hcell.dg-leaf[aria-colindex=\"2\"] .dg-resize')")
    assert abs(side() - (w0 + 120)) <= 3 and abs(var_col() - (c0 + 30)) <= 3       # kept for this person, in this mode
    pg.focus('.vx-layout > [data-resize="panel"]')
    pg.keyboard.press("Home")
    assert abs(side() - w0) <= 2
    pg.close()


def test_on_a_phone_the_explorer_stacks_without_scrolling_sideways(stack, browser):
    pg = open_var(browser, str(stack), "/var?scope=BANK", {"width": 390, "height": 844})
    painted(pg, "BANK")
    assert pg.evaluate("document.documentElement.scrollWidth <= window.innerWidth + 1")
    shot(pg, "explorer-phone")
    pg.close()

def test_a_position_grain_date_drills_to_the_position_and_says_the_rest_in_words(stack, browser):
    """The demo as stakeholders see it: contributions by position, a position's page, and a trade or a position named as a trade in words."""
    pg = open_var(browser, str(stack), "/var?scope=DESK:DESK-FX&tab=contrib")
    pg.locator('[data-by="trade"]').click()
    wait(pg, "document.querySelectorAll('[data-vx-ctable] .dg-row[data-scope^=\"POS:\"]').length > 0")
    assert pg.locator('[data-vx-ctable] .dg-row[data-scope^="TRD:"]').count() == 0
    pos = pg.locator('[data-vx-ctable] .dg-row[data-scope^="POS:"]').first.get_attribute("data-scope")[4:]
    # a position named as a trade counts as the position, and says so
    pg2 = open_var(browser, str(stack), "/var?scope=" + urllib.parse.quote("TRD:" + pos))
    wait(pg2, "(document.querySelector('[data-vx-notices]') || {innerText: ''}).innerText.indexOf('counted as POS:') >= 0", 60)
    notes = pg2.locator("[data-vx-notices]").inner_text()
    assert "counted as POS:" + pos in notes, notes
    pg2.close()
    doc = json.loads(urllib.request.urlopen(str(stack) + "/m/banking/api/var/scope?scope=" + urllib.parse.quote("POS:" + pos), timeout=60).read())
    assert doc["var"] >= 0 and doc["kind"] == "position"
    pg.close()


def test_a_trade_of_a_position_sent_whole_is_said_in_words(stack, browser):
    import yaml
    rows = yaml.safe_load((__import__("resolved").pack_dir("market-risk") / "seeds" / "system-baskets.yaml").read_text(encoding="utf-8"))["system-baskets"]
    assert rows                                                       # the seed loads
    doc = json.loads(urllib.request.urlopen(str(stack) + "/m/banking/api/var/scope/contributions?scope=DESK:DESK-RATES&by=position", timeout=60).read())
    assert doc["by"] == "position"
    pg = open_var(browser, str(stack), "/go?q=" + "VAR TRD CLY-3000087 <GO>".replace(" ", "+"))
    wait(pg, "document.querySelector('[data-var]') && document.querySelector('[data-var]').dataset.empty === 'true'", 60)
    notes = pg.locator("[data-vx-notices]").inner_text()
    assert "sends whole" in notes and "POS:POS-BOOK-CREDIT-1~CLY-3000087" in notes, notes
    assert "DRS-" not in notes
    pg.close()


def test_a_system_basket_of_positions_and_a_paste_into_the_trade_column(stack, browser):
    """A position id pasted into the Trade column of the sheet counts as the position; a trade inside a position says which position."""
    pg = open_var(browser, str(stack), "/var?scope=DESK:DESK-FX&tab=contrib")
    pg.locator('[data-by="trade"]').click()
    wait(pg, "document.querySelectorAll('[data-vx-ctable] .dg-row[data-scope^=\"POS:\"]').length > 0")
    pos = pg.locator('[data-vx-ctable] .dg-row[data-scope^="POS:"]').first.get_attribute("data-scope")[4:]
    r = urllib.request.Request(str(stack) + "/m/banking/api/var/basket/sheet", json.dumps({"TRD": [pos, "CLY-3000087"]}).encode(),
                               {"content-type": "application/json"})
    pg.close()
    d = json.loads(urllib.request.urlopen(r, timeout=120).read())
    assert d["found"] == 1 and d["notFound"] == 1, d
    assert "sends whole" in d["cells"][0]["reason"] and "DRS-" not in d["cells"][0]["reason"], d


def test_the_matured_items_switch_is_off_on_open_labels_every_figure_and_goes_back_to_official(stack, browser):
    """The matured-items switch (VAR_GUIDE.md, "Matured items"; mock-up var-matured A): drishti-inputs' <drishti-switch> naming the input's
    grain (the demo is position grain), off whenever the page opens; on, the server's answers come with matured=true and the band, the
    tiles, the method strip and the path's CSV say so; Back to official turns it off. The demo dates have no matured records: the figure
    stays the official one, said as none."""
    pg = open_var(browser, str(stack), "/var?scope=BANK")
    painted(pg, "BANK")
    sw = pg.locator("drishti-switch[data-vx-matured] [role=switch]")
    wait(pg, "(document.querySelector('[data-vx-matured] .di-switch-label') || {}).textContent === 'Include matured positions'", 60)
    assert sw.get_attribute("aria-checked") == "false"
    assert pg.locator("[data-vx-matured-band]").is_hidden()
    official = pg.locator('.vx-tile[data-tile="0"] .v').inner_text()
    asked = []
    pg.on("request", lambda r: asked.append(r.url) if "/m/banking/api/var/scope?" in r.url and "matured=true" in r.url else None)
    sw.click()
    wait(pg, "!document.querySelector('[data-vx-matured-band]').hidden && !!document.querySelector('.vx-tile.vx-matured-on')", 60)
    assert asked, "the headline is asked with matured=true"
    assert "INCLUDES MATURED" in pg.locator("[data-vx-matured-band]").inner_text()
    assert "includes no matured items" in pg.locator("[data-vx-matured-text]").inner_text()
    assert "INCLUDES MATURED" in pg.locator('.vx-tile[data-tile="0"]').inner_text()
    assert pg.locator('.vx-tile[data-tile="0"] .v').inner_text() == official      # none on the demo date: the official figure
    assert pg.locator("[data-vx-method]").inner_text().startswith("Includes no matured items.")
    # the scope tree keeps drawing, with the switch's own column (it vanished: the tree refused the screen's MATURED measure)
    wait(pg, "document.body.innerText.indexOf('of which matured') >= 0", 60)
    assert "has no measure" not in pg.locator("body").inner_text()
    wait(pg, "document.querySelector('[data-var]').dataset.painted === 'BANK'", 60)
    with pg.expect_download() as dl:
        pg.locator("[data-vx-csv-path]").click()
    lines = Path(dl.value.path()).read_text().splitlines()
    assert "Includes no matured items: not the official figure" in lines[0], lines[:5]
    assert lines[3] == "rank,scenario_date,pnl,SCOPE" and "(not the official figure)" in lines[4], lines[:5]
    shot(pg, "explorer-matured-on")
    pg.locator("[data-vx-matured-off]").click()
    wait(pg, "document.querySelector('[data-vx-matured-band]').hidden && !document.querySelector('.vx-tile.vx-matured-on')", 60)
    assert sw.get_attribute("aria-checked") == "false"
    pg.reload()                                                       # never kept: off again on the next open
    painted(pg, "BANK")
    assert pg.locator("drishti-switch[data-vx-matured] [role=switch]").get_attribute("aria-checked") == "false"
    pg.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['module', 'module_banking']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
