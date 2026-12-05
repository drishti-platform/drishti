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

"""The Home template in a real browser, on the lane's shared server (docs/architecture/ROLE_HOME_SUTRAS.md 7; TEST_HARNESS 3.32):
all twelve Homes (risk manager, trader, operations, risk officer, credit officer, desk head, risk controller, quant, market data, economist,
administrator, genomicist), each drawn dense by the Drishti Elements painter, and the density guard in both
directions at 1366x768 and 1920x1080: at least the Home's minimum of panels and figures above the fold (not sparse), no panel taller than the
fold with fewer than ten figures and nothing scrolling sideways (not cluttered into overflow), every KPI tile with a change or a note. Signed in,
``/`` opens the Home; a row opens its command; a layout can be picked. Pictures go to $DRISHTI_HOME_SHOTS (default a temporary folder of the run; set it to snapshots/homes to record the committed ones).

The worker's desk user is an administrator: it is offered every Home and picks one as its own start Home (its own setting; another worker's
user is another person)."""
import json
import os
import tempfile
from pathlib import Path

import pytest

from test_workbench_browser import browser, wait  # noqa: F401 - fixtures and helpers
from wb_live import live_console  # noqa: F401 - the lane's shared server

#: home -> (panels, figures) above the fold at 1366x768 and at 1920x1080: the demo lake's honest minimum (a panel without data is absent)
FOLD = {
    "risk-manager": ((7, 80), (8, 110)),
    "trader": ((6, 50), (7, 70)),
    "operations": ((6, 80), (7, 110)),
    # phase 2: the platform's own Homes have the whole picture on any lake; the banking ones the VaR and exposure of the shared lake; the modules' what they serve
    "risk-officer": ((7, 70), (8, 90)),
    "credit-officer": ((6, 50), (7, 70)),
    "desk-head": ((5, 40), (6, 50)),        # the trading module resolves a desk for a person it knows: the admin worker has none, its tables are one line each
    "risk-controller": ((6, 60), (7, 80)),
    "quant": ((6, 60), (7, 80)),
    "market-data": ((5, 40), (6, 50)),
    "economist": ((5, 40), (6, 50)),        # the economy tables are not served yet: the platform's panels carry it
    "administrator": ((6, 50), (7, 70)),
    "genomicist": ((4, 20), (5, 30)),       # the genomics module's own tables, as far as the shared lake holds its files
}
#: the panels whose first row opens a command on the shared lake, per Home (tried in order: the first with a row is clicked for real)
ROWS = {
    "risk-manager": ("desk-limits",), "trader": ("book-limits",), "operations": ("table-days", "load-log"), "risk-officer": ("desk-limits", "exposure"),
    "credit-officer": ("exposure",), "desk-head": ("book-limits",), "risk-controller": ("table-days", "checks"), "quant": ("desk-limits",),
    "market-data": ("market-moves", "table-days"), "economist": ("table-days", "health"), "administrator": ("components", "checks"), "genomicist": ("gwas-top", "cohorts"),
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


_SHOTS: list[Path] = []


def shots() -> Path:
    """Where the pictures go: $DRISHTI_HOME_SHOTS when it is set (name snapshots/homes there to record the committed ones), else a folder of
    the run's own temporary space: a normal run never rewrites the committed goldens."""
    if not _SHOTS:
        named = os.environ.get("DRISHTI_HOME_SHOTS")
        _SHOTS.append(Path(named) if named else Path(tempfile.mkdtemp(prefix="drishti-home-shots-")))
    _SHOTS[0].mkdir(parents=True, exist_ok=True)
    return _SHOTS[0]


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


from core.elements_pin import VERSION as ELEMENTS  # noqa: E402 - the pinned Elements folder

#: what a restricted value is on the page: the one chip of drishti-core, and the dots only inside it (Elements 3.5, contract 1.3)
RESTRICTED = """() => {
  const root = document.querySelector('[data-role-home] .dv-view') || document;
  const chips = [...root.querySelectorAll('.drishti-mask[data-masked="true"]')];
  const bare = [...root.querySelectorAll('td, .dv-cell, .dv-tile-v, .dv-chip, .dv-line-item')]
    .filter(c => !c.closest('.drishti-mask') && c.textContent.trim() === '\\u2022\\u2022\\u2022' && !c.querySelector('.drishti-mask'))
    .map(c => (c.closest('.dv-panel') || {}).id || c.className);
  const labels = chips.map(c => c.getAttribute('aria-label'));
  return { chips: chips.length, bare, labels, panels: [...new Set(chips.map(c => (c.closest('.dv-panel') || {}).id))] };
}"""


def restricted_values(node) -> int:
    """How many restricted values (``{"$masked": true}``) a document holds."""
    if isinstance(node, dict):
        return (1 if node.get("$masked") is True else 0) + sum(restricted_values(v) for v in node.values())
    if isinstance(node, list):
        return sum(restricted_values(v) for v in node)
    return 0


def test_a_restricted_person_sees_every_masked_cell_of_a_home_as_the_one_restricted_chip(browser, live_console, tmp_path):  # noqa: F811
    """The risk manager role with no raw access (``rik``): the masked columns of the Home's tables reach the page as drishti-core's mask chip
    (Restricted for the eye, an accessible label), never as bare dots, in every panel that has one."""
    base = str(live_console)
    context = browser.new_context(viewport=SIZES[1])
    pg = context.new_page()
    pg.goto(base + "/login?next=/home")
    pg.fill("#lu", "rik")
    pg.fill("#lp", "long-enough-pass-1")
    pg.click("button[type=submit]")
    pg.wait_for_url(lambda u: u.split("?")[0].rstrip("/").endswith("/home"), timeout=30000)
    wait(pg, "document.querySelectorAll('[data-role-home] .dv-panel').length > 3")
    pg.wait_for_timeout(1500)   # wait-ok: the painter's lazy libraries settle before the cells are read
    view = json.loads(pg.evaluate("() => fetch('/api/home/view', {credentials: 'same-origin'}).then(r => r.text())"))
    got = pg.evaluate(RESTRICTED)
    sent = restricted_values(view)
    if sent == 0:
        # the lane's data masks nothing in this person's Home: restrict the first cell of each table row of the Home's own view and paint it again
        # with the painter the Home uses, so a restricted row is drawn and read back
        got = pg.evaluate("""async (view) => {
          const mark = (n) => { if (Array.isArray(n)) { n.forEach(mark); } else if (n && typeof n === 'object') {
            if (Array.isArray(n.cells) && n.cells.length) { n.cells.forEach((c, i) => { if (i > 0 && c && typeof c === 'object') { c.masked = { $masked: true }; } }); }
            Object.keys(n).forEach((k) => mark(n[k])); } };
          mark(view.view);
          await window.Drishti.roleHome.paint(view.view);        // the Home's own painter call, over the same view with restricted cells
          await new Promise((r) => setTimeout(r, 2000));
          const root = document.querySelector('[data-role-home]');
          const chips = [...root.querySelectorAll('.drishti-mask[data-masked="true"]')];
          const bare = [...root.querySelectorAll('td, .dv-cell')].filter((c) => !c.closest('.drishti-mask') && !c.querySelector('.drishti-mask') && c.textContent.trim() === '\\u2022\\u2022\\u2022').length;
          return { chips: chips.length, bare: bare ? ['probe'] : [], labels: chips.map((c) => c.getAttribute('aria-label')), panels: [] };
        }""", view)
        assert got["chips"] >= 1, f"a restricted cell is not drawn as the chip: {got}"
    else:
        assert got["chips"] >= sent, f"the server sent {sent} restricted values, the page draws {got['chips']} chips: {got}"
    assert not got["bare"], f"a restricted value drawn as bare dots, not the chip: {got['bare']}"
    assert all(label and label.startswith("Restricted") for label in got["labels"]), got
    pg.close()
    context.close()


@pytest.mark.parametrize("size", [{"width": 1366, "height": 768}, {"width": 390, "height": 800}], ids=["1366", "phone"])
@pytest.mark.parametrize("home", sorted(FOLD))
def test_while_arranging_every_panels_hide_button_takes_a_real_click(browser, live_console, home, size):  # noqa: F811
    """A person arranging a dense Home hides any panel with the pointer: the button is the top element at its centre (nothing sits over it, not the
    sticky bar, not a neighbour, not the line or the tiles of a panel without a visible head) and at least 44 px high and wide."""
    pg = open_home(browser, str(live_console), home, size)
    pg.locator("[data-role-home-arrange]").click()
    buttons = pg.locator("[data-role-home] .dv-panel button[data-action$='-hide']:visible")
    assert buttons.count() >= min(6, FOLD[home][0][0]), "every panel has its Hide while arranging"
    for i in range(buttons.count()):
        b = buttons.nth(i)
        b.click(trial=True, timeout=5000)             # Playwright's own hit-target check: it fails when another element would take the click
        box = b.bounding_box()
        assert box["height"] >= 43.5 and box["width"] >= 43.5, (home, b.get_attribute("data-action"), box)
    pg.close()


@pytest.mark.parametrize("home", sorted(FOLD))
def test_every_home_opens_a_row_for_real_and_a_phone_does_not_scroll_sideways(browser, live_console, home):  # noqa: F811
    """Each of the twelve Homes: at 1366 a real click on the first row of its working table opens the command that row names (the page leaves
    /home), and on a phone (390 px) the Home draws with no sideways scroll and every panel's Hide while arranging takes a 44 px click."""
    base = str(live_console)
    pg = open_home(browser, base, home, SIZES[0])
    clicked = False
    for panel in ROWS[home]:
        row = pg.locator(f"[data-role-home] .dv-panel[data-panel='{panel}'] tbody tr").first
        if row.count() == 1 and row.is_visible() and row.locator("td").first.inner_text().strip() not in ("", "No exceptions"):
            with pg.expect_navigation():
                row.click()
            assert "/home" not in pg.url, f"{home}: a row of {panel} opens its command: {pg.url}"
            clicked = True
            break
    assert clicked or home in ("genomicist", "desk-head", "market-data", "economist", "trader"), f"{home}: none of {ROWS[home]} had a row to click on the shared lake"
    pg.close()
    phone = open_home(browser, base, home, {"width": 390, "height": 800}, "light")
    assert phone.evaluate("document.documentElement.scrollWidth <= window.innerWidth + 1"), f"{home} scrolls sideways on a phone"
    assert phone.locator("[data-role-home] .dv-panel").count() >= 4, f"{home} draws its panels on a phone"
    phone.close()


def test_the_administrator_is_offered_the_homes_whose_modules_are_on(browser, live_console):  # noqa: F811
    """The worker's user is an administrator: its picker lists every Home whose modules are on, the platform's own (no module) among them."""
    pg = open_home(browser, str(live_console), "operations", SIZES[0])
    offered = set(pg.evaluate("() => [...document.querySelectorAll('[data-home-viewas] button')].map(b => b.textContent.trim())"))
    assert {"Operations", "Risk controller", "Administrator"} <= offered, f"the Homes with no module are offered: {sorted(offered)}"
    assert len(offered - {"My Home"}) <= len(FOLD), f"more Homes than the twelve: {sorted(offered)}"
    pg.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['module', 'module_genomics']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
