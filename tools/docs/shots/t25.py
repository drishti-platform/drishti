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

"""Pictures of the VaR tutorial, Part A, VaR from the bank to a trade (modules/banking/guides/VAR_GUIDE.md), written to docs/tutorials/img/t25/,
over the committed VaR test data (see _var.py). Run it on its own (it builds its own lake and starts its own scratch server and console):

    python3 tools/docs/screenshots.py --guide t25

The pictures, in the tutorial's order: the bank, a trade reached by drilling down, a book's positions, a desk's P&L path, a desk's
contributions, an ad-hoc scope, a basket captured and compared, the history with its backtest, a position's page, the provenance
column with its tier, and the computed kind var-result."""
from __future__ import annotations

from _tut import OUT
import subprocess
import sys

from _var import HIGH, LAKE, WIDE, choose, open_var, painted, server, start_servers, tab  # noqa: F401 - start_servers is the driver's hook
from shotlib import ROOT
from shotlib import Ctx, register

shot = register("t25", OUT / "t25")
SERVER_ENV = {"DRISHTI_SECURITY_ENABLED": "false"}   # marks the guide as one that runs on its own (--guide t25): it starts its own stack


@shot("01-bank.jpg")
def bank(c: Ctx):
    open_var(c, "/go?q=" + "VAR BANK <GO>".replace(" ", "+"))
    painted(c, "BANK")
    c.until("document.querySelectorAll('.vx-tree .dg-row[data-scope]').length > 5")
    c.save("01-bank.jpg")


@shot("02-trade.jpg")
def trade(c: Ctx):
    open_var(c, "/var?scope=BOOK:BOOK-RATES-1")
    painted(c, "BOOK:BOOK-RATES-1")
    tab(c, "contrib")
    c.until("document.querySelectorAll('[data-vx-ctable] .dg-row[data-scope^=\"POS:\"]').length > 0")
    pos = c.page.locator('[data-vx-ctable] .dg-row[data-scope^="POS:"]').first.get_attribute("data-scope")
    c.page.locator('[data-vx-ctable] .dg-row[data-scope^="POS:"]').first.click()
    painted(c, pos)
    c.until("document.querySelectorAll('[data-vx-ctable] .dg-row[data-scope^=\"TRD:\"]').length > 0")
    trd = c.page.locator('[data-vx-ctable] .dg-row[data-scope^="TRD:"]').first.get_attribute("data-scope")
    c.page.locator('[data-vx-ctable] .dg-row[data-scope^="TRD:"]').first.click()
    painted(c, trd)
    c.save("02-trade.jpg")


@shot("03-book-positions.jpg")
def book_positions(c: Ctx):
    open_var(c, "/var?scope=BOOK:BOOK-EQD-2")
    painted(c, "BOOK:BOOK-EQD-2")
    tab(c, "contrib")
    c.until("document.querySelectorAll('[data-vx-ctable] .dg-row[data-scope^=\"POS:\"]').length > 1")
    c.save("03-book-positions.jpg", locator=".vx-main")


@shot("04-path.jpg")
def path(c: Ctx):
    open_var(c, "/var?scope=DESK:DESK-RATES")
    painted(c, "DESK:DESK-RATES")
    c.save("04-path.jpg", locator=".vx-main")


@shot("05-contributions.jpg")
def contributions(c: Ctx):
    open_var(c, "/var?scope=DESK:DESK-RATES")
    painted(c, "DESK:DESK-RATES")
    tab(c, "contrib")
    c.save("05-contributions.jpg", locator=".vx-main")


@shot("06-basket.jpg")
def basket(c: Ctx):
    open_var(c, "/var?scope=DESK:DESK-RATES")
    c.page.evaluate("localStorage.removeItem('drishti.varBasket2'); localStorage.removeItem('drishti.varBasket')")
    c.page.reload()
    painted(c, "DESK:DESK-RATES")
    c.until("document.querySelectorAll('.vx-tree .dg-row[data-scope]').length > 5")
    c.page.locator('.vx-tree .dg-row[data-scope="NODE:MGMT~DESK-RATES"] [data-vx-add]').click(force=True)
    for text in ("pf-usd", "-book-rates-1"):
        n = c.page.evaluate("window.Drishti.VarBasket.parts()")
        c.page.locator("[data-vb-find]").fill("")
        c.page.locator("[data-vb-find]").type(text, delay=20)
        c.until("document.querySelector('[data-vb-hints]').dataset.q === %r && document.querySelectorAll('[data-vb-hint]').length > 0" % text, 30)
        c.page.locator("[data-vb-find]").press("Enter")
        c.until("window.Drishti.VarBasket.parts() > %d" % n)
    c.until("(() => { const l = document.querySelector('[data-var-basket] .vb-kpis'); return l && l.dataset.sig === window.Drishti.VarBasket.signature()"
            " && !l.classList.contains('computing'); })()", 60)
    c.page.wait_for_timeout(600)
    c.save("06-basket.jpg", locator="[data-var-basket]")
    c.page.evaluate("localStorage.removeItem('drishti.varBasket2')")


@shot("07-capture.jpg")
def capture(c: Ctx):
    open_var(c, "/var?scope=DESK:DESK-FX")
    painted(c, "DESK:DESK-FX")
    c.page.locator('.vx-tab[data-tab="captures"]').click()
    c.page.locator("[data-vx-cap-note]").fill("the VaR tutorial, Part A")
    c.page.locator("[data-vx-capture]").click()
    c.until("document.querySelector('[data-var]').dataset.lastCapture && "
            "document.querySelectorAll('[data-vx-captable] .dg-row[data-capture]').length > 0")
    cap = c.page.get_attribute("[data-var]", "data-last-capture")
    c.page.locator(f'[data-vx-captable] .dg-row[data-capture="{cap}"] button', has_text="Compare with now").click()
    c.until("(document.querySelector('[data-vx-compare]').dataset.compared || '').indexOf('now') > 0")
    c.page.wait_for_timeout(600)
    c.save("07-capture.jpg", locator=".vx-main")


@shot("08-history.jpg")
def history(c: Ctx):
    open_var(c, "/var?scope=DESK:DESK-FX")
    painted(c, "DESK:DESK-FX")
    tab(c, "hist")
    c.save("08-history.jpg", locator=".vx-main")


@shot("09-position-page.jpg")
def position(c: Ctx):
    open_var(c, "/go?q=" + "POS POS-BOOK-EQD-2%7ESEC-WARRANT-USD-01 <GO>".replace(" ", "+"))
    c.until("document.querySelectorAll('#p-trades tbody tr').length > 0 && !!document.querySelector('#p-dist')", 90)
    c.until("document.querySelectorAll('#p-trade-var tbody tr').length > 0", 60)
    c.page.wait_for_timeout(800)
    c.save("09-position-page.jpg")


@shot("10-provenance.jpg")
def provenance(c: Ctx):
    open_var(c, "/var?scope=DESK:DESK-RATES%20-%20BOOK:BOOK-RATES-1")
    painted(c, "DESK:DESK-RATES - BOOK:BOOK-RATES-1")
    c.page.set_viewport_size({"width": WIDE, "height": 1900})          # the drawer is the window's height: tall enough for every line
    c.page.locator("[data-vx-explain]").click()                         # Explain: the drawer, then its Inputs & lineage tab
    ready = ("(() => { const d = document.querySelector('[data-explain-drawer]'); return d && !d.hidden && d.dataset.state === 'ready'"
             " && d.dataset.tab === %r; })()")
    c.until(ready % "formula", 180)
    c.page.locator('[data-dx-tab="inputs"]').click()
    c.until(ready % "inputs", 180)
    c.page.wait_for_timeout(500)
    c.save("10-provenance.jpg", locator="[data-explain-drawer]")
    c.page.set_viewport_size({"width": WIDE, "height": HIGH})


@shot("11-var-result.jpg")
def var_result(c: Ctx):
    open_var(c, "/go?q=" + "VRES DESK:DESK-RATES <GO>".replace(" ", "+"))
    c.until("document.body.innerText.indexOf('DESK:DESK-RATES') >= 0", 90)
    c.page.wait_for_timeout(2500)
    c.save("11-var-result.jpg")


@shot("12-reporting-currency.jpg")
def reporting_currency(c: Ctx):
    """Step 1's picker: the bank in EUR, then the tab In other currencies (VAR_GUIDE.md section 15.11)."""
    open_var(c, "/var?scope=BANK")
    painted(c, "BANK")
    c.until("document.querySelector('[data-var]').dataset.ccyReady === 'true'", 60)
    choose(c, "[data-vx-ccy]", "EUR")
    c.until("document.querySelector('.vx-tile[data-tile=\"0\"] .l').innerText.indexOf('EUR') >= 0", 90)
    painted(c, "BANK")
    tab(c, "ccy")
    c.until("((document.querySelector('[data-vx-ccytable] drishti-grid') || {}).grid ? document.querySelector('[data-vx-ccytable] drishti-grid').grid.model.rowCount() : 0) >= 5", 60)
    c.page.wait_for_timeout(600)
    c.save("12-reporting-currency.jpg")
    c.page.evaluate("sessionStorage.removeItem('drishti.var.ccy')")


@shot("14-limit-letters.jpg")
def limit_letters(c: Ctx):
    """Step 14 (2.9.5): the hierarchy select on Limit letters, the letter LL-0011 (part of BOOK-RATES-1) chosen: the tree of letters and
    desks with their limit bars."""
    open_var(c, "/var?scope=LL:LL-0011&hierarchy=LL")
    painted(c, "LL:LL-0011")
    c.until("document.querySelectorAll('.vx-tree .dg-row[data-scope^=\"NODE:LL~LL-\"]').length > 3", 60)
    c.page.wait_for_timeout(600)
    c.save("14-limit-letters.jpg")


@shot("15-letter-desks.jpg")
def letter_desks(c: Ctx):
    """Step 14: the letter's contributions by its desks (each a node LL~LL-0011/DESK-...)."""
    open_var(c, "/var?scope=LL:LL-0011&hierarchy=LL")
    painted(c, "LL:LL-0011")
    tab(c, "contrib")
    c.until("document.querySelectorAll('[data-vx-ctable] .dg-row[data-scope]').length > 0")
    c.save("15-letter-desks.jpg", locator=".vx-main")


def lens(c: Ctx, link: str, want: str) -> None:
    """Opens the bank through a lens (2.9.7) and waits for its tiles and its path (the root's data-lens names the painted lens)."""
    open_var(c, link)
    painted(c, "BANK")
    c.until("(document.querySelector('[data-var]').dataset.lens || '').indexOf(%r) === 0" % want, 90)
    c.until("document.querySelectorAll('.vx-tree .dg-row[data-scope]').length > 5", 60)
    c.page.wait_for_timeout(700)


@shot("16-ten-day-sqrt.jpg")
def ten_day_sqrt(c: Ctx):
    """Step 15: the bank's 10-day VaR by √10 (VAR BANK 10D SQRT): the header's Horizon, the tiles, the method strip, the tree."""
    lens(c, "/go?q=" + "VAR BANK 10D SQRT <GO>".replace(" ", "+"), "10D-SQRT10|0.99")
    c.save("16-ten-day-sqrt.jpg")


@shot("17-ten-day-sum.jpg")
def ten_day_sum(c: Ctx):
    """Step 15: the 10-day sum (VAR BANK 10D SUM): the 500 overlapping windows, the path drawn on them, limit use not comparable."""
    lens(c, "/var?scope=BANK&h=10d&m=sum", "10D-SUM|0.99")
    c.save("17-ten-day-sum.jpg")


@shot("18-confidence.jpg")
def confidence(c: Ctx):
    """Step 15: 1-day at 95% chosen in the header (the 26th worst of 509), the Confidence menu open on its configured list."""
    lens(c, "/var?scope=BANK&q=0.95", "1D|0.95")
    c.until("document.querySelector('[data-var]').dataset.lensReady === 'true'", 30)
    c.save("18-confidence.jpg", clip={"x": 0, "y": 0, "width": 1600, "height": 600})


@shot("19-lens-phone.jpg")
def lens_phone(c: Ctx):
    """Step 15: on a phone (390 px) the Horizon, Confidence and ES controls are full width."""
    open_var(c, "/var?scope=BANK&h=10d&m=sum", 390, 844)
    painted(c, "BANK")
    c.until("(document.querySelector('[data-var]').dataset.lens || '').indexOf('10D-SUM') === 0", 90)
    c.page.wait_for_timeout(700)
    c.save("19-lens-phone.jpg")
#: the business dates the scenario-matrix pictures add before the data's own three (2026-09-28 to 2026-09-30): the committed data moved
#: back (`lake demo --as-of D --keep-other-dates`: its three dates end on D, 2026-09-23 to 2026-09-25), its scenario window sliding with
#: it, so the matrix has five dates and more to show
SMAT_DATES = ("2026-09-25",)


def _more_dates() -> None:
    work = LAKE[0].parent
    for d in SMAT_DATES:
        if (LAKE[0] / "risk" / "pnl-vector" / f"business_date={d}").is_dir():
            continue
        r = subprocess.run([sys.executable, str(ROOT / "tools" / "drishti.py"), "lake", "demo", "--lake", str(LAKE[0]), "--data-dir", str(work / "data"),
                            "--connectors-dir", str(work / "connectors"), "--as-of", d, "--keep-other-dates", "--only", "market-risk/pnl-vector,market-risk/scenario-pv,"
                            "market-risk/fx-scenario,market-risk/scenario-set,market-risk/var-limit", "--server", server(), "-q", "--engine", "auto"],
                           capture_output=True, text=True, cwd=ROOT, timeout=900)
        if r.returncode:
            raise RuntimeError(f"lake demo --as-of {d} failed: " + (r.stderr or r.stdout)[-600:])


@shot("20-scenario-matrix.jpg")
def scenario_matrix(c: Ctx):
    """Step 15: SMAT BOOK BOOK-RATES-1 5: the book's scenarios by historical day across five business dates, the newest date's VaR
    scenario selected and charted against -VaR, its details (rank, PV, FX, days in the tail, source)."""
    _more_dates()
    open_var(c, "/go?q=" + "SMAT BOOK BOOK-RATES-1 5 <GO>".replace(" ", "+"))
    c.until("document.querySelectorAll('[data-sm-scroll] .dg-row[data-key]').length > 10 && document.querySelector('[data-sm-kv] dt') !== null", 600)
    c.page.locator("[data-sm-scroll] .dg-row[data-key]").nth(1).locator(".dg-cell[data-c='4']").click()
    c.page.wait_for_timeout(600)
    c.save("20-scenario-matrix.jpg")


@shot("21-scenario-matrix-phone.jpg")
def scenario_matrix_phone(c: Ctx):
    """Step 15 on a phone: the glance form, the selected scenario's line and its days in the tail."""
    _more_dates()
    open_var(c, "/smat?id=BOOK:BOOK-RATES-1&days=5", width=390, height=844)
    c.until("document.querySelector('[data-sm-kv] dt') !== null", 600)
    c.page.wait_for_timeout(600)
    c.save("21-scenario-matrix-phone.jpg")


@shot("13-intraday.jpg")
def intraday(c: Ctx):
    """Step 13: the stand-in pricing system's intraday batches (tools/pvgen/intraday.py) appended to the shot lake and signalled; the
    bank's badge. Last: it changes the lake the other pictures read."""
    r = subprocess.run([sys.executable, str(ROOT / "tools" / "pvgen" / "intraday.py"), "--batches", "3", "--trades-per-batch", "10",
                        "--out", str(LAKE[0].parent / "pvgen"), "--lake", str(LAKE[0]), "--server", server()],
                       capture_output=True, text=True, cwd=ROOT, timeout=600)
    if r.returncode:
        raise RuntimeError("intraday.py failed: " + (r.stderr or r.stdout)[-600:])
    open_var(c, "/var?scope=BANK")
    painted(c, "BANK")
    c.until("(document.querySelector('[data-vx-intraday]') || {}).textContent && "
            "document.querySelector('[data-vx-intraday]').textContent.indexOf('intraday') >= 0", 60)
    c.page.locator("[data-vx-intraday]").hover()
    c.page.wait_for_timeout(800)
    c.save("13-intraday.jpg")
