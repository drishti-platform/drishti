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

"""The Home template in a real browser, on the lane's shared server (docs/architecture/ROLE_HOME_SUTRAS.md 7; TEST_SERVERS_REPLAN rev 3):
the risk manager's, the trader's and the operations Home, each drawn dense by the Drishti Elements painter, and the density guard in both
directions at 1366x768 and 1920x1080: at least the Home's minimum of panels and figures above the fold (not sparse), no panel taller than the
fold with fewer than ten figures and nothing scrolling sideways (not cluttered into overflow), every KPI tile with a change or a note. Signed in,
``/`` opens the Home; a row opens its command; a layout can be picked. Pictures go to $DRISHTI_HOME_SHOTS (default the test's tmp folder).

The worker's desk user is an administrator: it is offered every Home and picks one as its own start Home (its own setting; another worker's
user is another person)."""
import json
import os
from pathlib import Path

import pytest

from test_workbench_browser import browser, wait  # noqa: F401 - fixtures and helpers
from wb_live import live_console  # noqa: F401 - the lane's shared server

#: home -> (panels, figures) above the fold at 1366x768 and at 1920x1080: the demo lake's honest minimum (a panel without data is absent)
FOLD = {
    "risk-manager": ((7, 80), (8, 110)),
    "trader": ((6, 50), (7, 70)),
    "operations": ((6, 80), (7, 110)),
}
SIZES = ({"width": 1366, "height": 768}, {"width": 1920, "height": 1080})

MEASURE = """() => {
  const fold = window.innerHeight, root = document.querySelector('[data-role-home] .dv-view') || document;
  const panels = [...root.querySelectorAll('.dv-panel')].filter(p => p.offsetParent !== null);
  const above = panels.filter(p => p.getBoundingClientRect().top < fold - 24);
  const digits = (el) => [...el.querySelectorAll('td, .dv-tile, [class*="dv-tile-"], .dv-line-item, .dv-chip')]
     .filter(c => /\\d/.test(c.textContent) || c.querySelector('svg')).length;
  const figures = above.reduce((n, p) => n + digits(p), 0);
  const tall = panels.filter(p => p.getBoundingClientRect().height > fold && digits(p) < 10).map(p => p.id || p.getAttribute('data-panel'));
  return { panels: panels.length, above: above.length, figures, tall, sideways: document.documentElement.scrollWidth > window.innerWidth + 1,
           layout: document.querySelector('[data-role-home]').getAttribute('data-layout') };
}"""


def shots() -> Path:
    p = Path(os.environ.get("DRISHTI_HOME_SHOTS") or (Path(__file__).resolve().parent / "snapshots" / "homes"))
    p.mkdir(parents=True, exist_ok=True)
    return p


def open_home(browser, base, home, size, theme="dark"):  # noqa: F811
    pg = browser.new_page(viewport=size)
    pg.add_init_script("document.addEventListener('DOMContentLoaded', () => document.documentElement.setAttribute('data-theme', '%s'))" % theme)
    pg.goto(f"{base}/home")
    wait(pg, "document.querySelector('[data-role-home]')")
    got = pg.evaluate("""(home) => fetch('/api/home/me', {method: 'PUT', credentials: 'same-origin', headers: {'Content-Type': 'application/json',
        'X-CSRF-Token': (document.querySelector('meta[name=csrf-token]') || {}).content || ''}, body: JSON.stringify({home})}).then(r => r.status)""", home)
    assert got == 200, f"the start Home {home} could not be chosen: {got}"
    pg.goto(f"{base}/home")
    wait(pg, "document.querySelector('[data-role-home] .dv-view')")
    assert pg.locator("[data-role-home]").get_attribute("data-role-home") == home
    wait(pg, "document.querySelectorAll('[data-role-home] .dv-panel').length > 3")
    pg.wait_for_timeout(1500)   # wait-ok: the painter's lazy libraries settle (sparklines, the tick strip) before the fold is measured
    return pg


@pytest.mark.parametrize("home", sorted(FOLD))
def test_each_home_is_dense_and_not_cluttered_at_both_sizes(browser, live_console, home):  # noqa: F811
    base = str(live_console)
    for i, size in enumerate(SIZES):
        for theme in ("dark", "light"):
            pg = open_home(browser, base, home, size, theme)
            m = pg.evaluate(MEASURE)
            pg.screenshot(path=str(shots() / f"{home}-{size['width']}-{theme}.png"))
            (shots() / f"{home}-{size['width']}-{theme}.json").write_text(json.dumps(m, indent=1))
            if i == 0 and theme == "dark":                   # the document the page drew, kept beside the pictures for review
                (shots() / f"{home}-view.json").write_text(pg.evaluate("() => fetch('/api/home/view', {credentials: 'same-origin'}).then(r => r.text())"))
            want_panels, want_figures = FOLD[home][i]
            assert m["layout"] == "dense", m
            assert m["above"] >= want_panels, f"{home} at {size}: {m['above']} panels above the fold, at least {want_panels}: {m}"
            assert m["figures"] >= want_figures, f"{home} at {size}: {m['figures']} figures above the fold, at least {want_figures}: {m}"
            assert not m["tall"], f"{home} at {size}: panels taller than the fold with fewer than ten figures: {m['tall']}"
            assert not m["sideways"], f"{home} at {size} scrolls sideways"
            pg.close()


def test_every_kpi_tile_says_its_change_or_its_note_and_rows_open_their_command(browser, live_console):  # noqa: F811
    base = str(live_console)
    pg = open_home(browser, base, "risk-manager", SIZES[0])
    tiles = pg.locator("[data-role-home] .dv-tile")
    assert tiles.count() >= 4, "the KPI strip draws tiles"
    said = pg.evaluate("""() => [...document.querySelectorAll('[data-role-home] .dv-tile')].map(t => ({
        value: (t.querySelector('.dv-tile-v') || {}).textContent || '',
        more: [...t.querySelectorAll('.dv-tile-d, .dv-tile-c')].map(x => x.textContent.trim()).join('')}))""")
    for t in said:
        assert t["value"].strip() and t["more"], f"a tile with its value and a change or a note: {t}"
    row = pg.locator("[data-role-home] .dv-panel[data-panel='desk-limits'] tbody tr").first
    assert row.count() == 1, "the risk manager's Home has VaR by desk (VAR is an engine function, active)"
    with pg.expect_navigation():
        row.click()
    assert "/home" not in pg.url, f"a row opens its command: {pg.url}"
    pg.close()


def test_signed_in_the_root_opens_the_home_and_a_layout_can_be_picked(browser, live_console):  # noqa: F811
    base = str(live_console)
    pg = open_home(browser, base, "operations", SIZES[0])
    pg.goto(base + "/")
    pg.wait_for_url(lambda u: u.rstrip("/").endswith("/home"), timeout=15000)
    wait(pg, "document.querySelector('[data-role-home] .dv-view')")
    picker = pg.locator("[data-home-layouts]:not([hidden]) button")
    assert picker.count() == 2, "operations offers its wall and its cockpit"
    with pg.expect_response(lambda r: "/api/home/state" in r.url and r.request.method == "POST") as got:
        picker.filter(has_text="Cockpit").first.click()
    assert got.value.ok, "the server keeps the pick"
    pg.goto(base + "/home")
    wait(pg, "document.querySelector('[data-role-home] .dv-view')")
    assert pg.locator("[data-home-layouts] button[aria-pressed='true']").inner_text().strip() == "Cockpit", "the pick is the person's own, kept on the server"
    pg.evaluate("""() => fetch('/api/home/state', {method: 'POST', credentials: 'same-origin', headers: {'Content-Type': 'application/json',
        'X-CSRF-Token': (document.querySelector('meta[name=csrf-token]') || {}).content || ''}, body: JSON.stringify({action: 'reset'})})""")
    pg.close()
