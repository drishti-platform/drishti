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

"""Helpers the Rupaka phase 3 browser tests share (tests/test_rupaka_reports_browser.py, tests/test_rupaka_reports_cross_browser.py, the documentation pictures): signing in,
reading what a chart really drew (ECharts instances, not pixels), clicking a mark by its coordinates, and the policy-violation listener."""
import re

import lane_profile  # tools/: the lane's one configuration (conftest puts it on the path)
import rupaka_report_stack  # the console the stack started (rupaka_report_stack.CONSOLE_URL: the lane's, or an own stack's)
from rupaka_report_stack import PASSWORD

VIOLATIONS = "window.__csp = []; document.addEventListener('securitypolicyviolation', e => window.__csp.push(e.violatedDirective + ' ' + e.blockedURI + ' at ' + e.sourceFile + ':' + e.lineNumber + ' ' + (e.sample || '')));"

CHART = """(vis) => {
  const el = document.querySelector('[data-visual="' + vis + '"] :is(.bi-chart, .dv-report-chart, .dv-chart)');
  if (!el) return null;
  const c = echarts.getInstanceByDom(el), o = c.getOption();
  const cat = (o.xAxis && o.xAxis[0] && o.xAxis[0].type === 'category') ? o.xAxis[0].data : (o.yAxis && o.yAxis[0] && o.yAxis[0].type === 'category') ? o.yAxis[0].data : null;
  return { categories: cat, series: o.series.map(s => ({ name: s.name, type: s.type, values: (s.data || []).map(d => d && typeof d === 'object' && 'value' in d ? d.value : d), opacity: (s.data || []).map(d => d && d.itemStyle ? d.itemStyle.opacity : null) })) };
}"""

MARK = """([vis, category]) => {
  const el = document.querySelector('[data-visual="' + vis + '"] :is(.bi-chart, .dv-report-chart, .dv-chart)');
  const c = echarts.getInstanceByDom(el), o = c.getOption();
  const horizontal = o.yAxis[0].type === 'category';
  const cats = horizontal ? o.yAxis[0].data : o.xAxis[0].data;
  const i = cats.indexOf(category);
  if (i < 0) return null;
  const lay = c.getModel().getSeriesByIndex(0).getData().getItemLayout(i);          // the first series' bar, in the chart's own pixels
  const r = el.getBoundingClientRect();
  return { x: r.left + lay.x + lay.width / 2, y: r.top + lay.y + lay.height / 2 };
}"""


def signed_in_name(user):
    """The name ``sign_in`` really uses for the cast member ``user``, asked at the call (the stack's start decides): what a test writes through the API for
    the person on the screen is written under this name, or it lies in somebody else's workspace."""
    return lane_profile.cast_user(user) if rupaka_report_stack.SHARED_LANE else user


def sign_in(browser, user, next_path="/bi/catalogue", **ctx):
    """Signs ``user`` in. On the lane's shared server it is this worker's copy of the cast member (lane_profile.cast_user): workers sharing one user cancel each
    other's runs of a report page (DRS-9083)."""
    user = signed_in_name(user)
    context = browser.new_context(**{"viewport": {"width": 1600, "height": 900}, **ctx})
    context.add_init_script(VIOLATIONS)
    page = context.new_page()
    errors = []
    page.on("pageerror", lambda e: errors.append(str(e)))
    page.goto(rupaka_report_stack.CONSOLE_URL + "/login?next=" + next_path)
    page.fill("#lu", user)
    page.fill("#lp", PASSWORD)
    page.click("button[type=submit]")
    want = next_path.split("?")[0]
    page.wait_for_url(lambda url: url.split("?")[0].endswith(want))     # the catalogue adds its tab and sort to the address (?kind=reports&sort=use)
    page.errors = errors
    page.signed_in_as = user                                            # the name really used: the worker's copy on the lane's shared server
    return page


def code_text(page, selector):
    """The text of a <textarea data-di-code> that drishti-inputs made a CodeEditor (the textarea is hidden; its value is the editor's)."""
    page.wait_for_function("s => !!(document.querySelector(s) || {}).drishtiCode", arg=selector, timeout=15000)
    return page.evaluate("s => document.querySelector(s).value", selector)


def type_code(page, selector, text):
    """Replaces the text of a CodeEditor-made <textarea data-di-code> as a person does: into the editor, select all, then the new text
    typed in (one insertion, so the editor's own indenting does not change the YAML)."""
    page.wait_for_function("s => !!(document.querySelector(s) || {}).drishtiCode", arg=selector, timeout=15000)
    page.evaluate("s => document.querySelector(s).focus()", selector)          # the element's focus() reaches its editor
    page.keyboard.press("ControlOrMeta+a")
    page.keyboard.insert_text(text)
    assert code_text(page, selector) == text


def control(page, cid):
    """A slicer of the report page as the page's controls row draws it (A9b): Elements' control ``[data-ctl=<id>]`` (the id is the report's Sutra control id;
    the slicers of one sync group share one)."""
    return page.locator(f'[data-controls] [data-ctl="{cid}"]')


def control_options(page, cid):
    """The values a multi-select control of the row offers: its list opened (Elements' drishti-inputs MultiSelect), read and closed again."""
    control(page, cid).locator("input").first.click()
    page.wait_for_selector(".di-ms-pop .di-option", timeout=15000)
    got = page.eval_on_selector_all(".di-ms-pop .di-option .di-option-label", "els => els.map(e => e.textContent.trim())")
    page.keyboard.press("Escape")
    return got


def control_values(page, cid):
    """What a control of the row shows now: a multi-select's chips, a range's two fields (from..to), a dropdown's chosen value."""
    return page.evaluate("""(cid) => { const c = document.querySelector('[data-controls] [data-ctl="' + cid + '"]'); if (!c) { return null; }
        const chips = [...c.querySelectorAll('.di-chip-label')].map(x => x.textContent.trim());
        if (c.getAttribute('data-kind') === 'multi-select') { return chips; }
        const ins = [...c.querySelectorAll('input')].filter(i => i.type !== 'hidden');
        if (c.getAttribute('data-kind').endsWith('-range')) { return ins.map(i => i.value).join('..'); }
        const sel = c.querySelector('drishti-select'); if (sel) { return sel.value == null ? '' : String(sel.value); }
        const b = c.querySelector('button, select, [role=combobox]'); return b ? (b.value || b.textContent || '').trim() : c.textContent.trim(); }""", cid)


def row_settled(page, timeout=30000):
    """The controls row has its answer (no ask of the page route is out), then every visual has answered."""
    page.wait_for_function("() => { const r = document.querySelector('[data-controls]'); return !!r && !r.hasAttribute('data-row-busy'); }", timeout=timeout)
    settled(page, timeout)


def pick_in_control(page, cid, value, chip=None):
    """Picks one more value in a multi-select control of the row as a person does: its box opens the list and the value's option is clicked. The pick goes
    to the page route (Elements' bind); the slicer's chip then says the server's choice (``chip``: the text the chip must hold, default the value)."""
    control(page, cid).locator("input").first.click()
    page.locator(".di-ms-pop .di-option").filter(has=page.locator(".di-option-label", has_text=re.compile("^" + re.escape(value) + "$"))).click()
    page.keyboard.press("Escape")
    assert value in control_values(page, cid)
    page.wait_for_function("(t) => [...document.querySelectorAll('[data-chip=slicer]')].some(c => c.textContent.includes(t))", arg=chip or value, timeout=30000)


def choose_in_control(page, cid, label):
    """Chooses one entry of a dropdown control of the row (a relative-date slicer's windows) by its label."""
    control(page, cid).locator("button, [role=combobox], select").first.click()
    page.locator("[role=option]").filter(has_text=re.compile("^\\W*" + re.escape(label) + "$")).first.click()


def open_report(page, report_id, path=""):
    page.goto(f"{rupaka_report_stack.CONSOLE_URL}/bi/r/{report_id}{path}")
    page.wait_for_selector("[data-ready=yes]", timeout=30000)


def settled(page, timeout=30000):
    """Every visual has answered (no frame is busy) and has its line of rows and milliseconds, or its error."""
    page.wait_for_function("() => !document.querySelector('.bi-vis-busy') && document.querySelectorAll('.bi-vis').length > 0 && "
                           "[...document.querySelectorAll('.bi-vis:not(.bi-vis-text):not(.bi-vis-button):not(.bi-vis-image):not(.bi-vis-entity-view)')].every(v => v.querySelector('.bi-vis-ms') || v.classList.contains('bi-vis-failed'))",
                           timeout=timeout)


STILL = """([vis, frames]) => new Promise((done) => {
  const look = () => {      // found again at each look: a painter that disposes the chart and makes another is seen
    const el = document.querySelector('[data-visual="' + vis + '"] :is(.bi-chart, .dv-report-chart, .dv-chart)');
    const c = el && window.echarts && echarts.getInstanceByDom(el);
    if (!c) { return ''; }
    const o = c.getOption();
    return JSON.stringify([c.getWidth(), c.getHeight(), el.getBoundingClientRect().toJSON(), o.series.map(s => s.data), o.xAxis, o.yAxis]);
  };
  let last = look(), same = 0, seen = 0;
  const tick = () => { const now = look(); same = now === last ? same + 1 : 0; last = now; same >= frames || ++seen > 600 ? done(same >= frames) : requestAnimationFrame(tick); };
  requestAnimationFrame(tick);
})"""


def still(page, vis, frames=10):
    """Waits until the chart of a visual has not changed (its size, its place, its data, its axes) for ``frames`` animation frames in a row: a draw that is still
    arriving (the painter draws after the frame settled; a scroll or a resize lays the chart out again) is waited for by what the test then reads, not by a pause."""
    page.evaluate(STILL, [vis, frames])


def chart(page, vis):
    """What the chart of a visual really drew (the Sutra painter draws a chart after the frame is settled: its engine instance is waited for)."""
    page.wait_for_function("(vis) => { const el = document.querySelector('[data-visual=\"' + vis + '\"] :is(.bi-chart, .dv-report-chart, .dv-chart)'); return !!el && !!window.echarts && !!echarts.getInstanceByDom(el); }", arg=vis, timeout=30000)
    still(page, vis)
    return page.evaluate(CHART, vis)


def click_mark(page, vis, category, tap=False):
    chart(page, vis)
    page.locator(f'[data-visual="{vis}"] :is(.bi-chart, .dv-report-chart, .dv-chart)').scroll_into_view_if_needed()
    p = None
    for _ in range(20):                                       # the chart may still be laying itself out (a resize after the scroll): click where it has settled
        q = page.evaluate(MARK, [vis, category])
        if q and p and abs(q["x"] - p["x"]) < 1 and abs(q["y"] - p["y"]) < 1:
            p = q
            break
        p = q
        page.wait_for_timeout(150)
    assert p, f"no mark {category} in {vis}"
    if tap:
        page.touchscreen.tap(p["x"], p["y"])                    # a phone: the chart engine listens to touch there
    else:
        page.mouse.click(p["x"], p["y"])


def clean(page):
    violations = page.evaluate("window.__csp")
    assert violations == [], f"a policy violation: {violations}"
    assert page.errors == [], page.errors


CARD = ":is(.bi-card-value, .dv-metric-value)"      # a card's figure: the Sutra painter's metric (text, as the server formats it) or the old painter's (data-value)


def figure(text):
    """A figure as the page prints it ("1,234", "+425,000", "\u2212225,000") as a number."""
    return float(text.replace(",", "").replace("+", "").replace("\u2212", "-").strip())


def card_number(page, vis):
    """The figure of a card visual, as a float: the old painter's data-value, or the Sutra metric's text."""
    el = page.locator(f'[data-visual="{vis}"] {CARD}').first
    raw = el.get_attribute("data-value")
    return float(raw) if raw not in (None, "") else figure(el.inner_text())


def card_value(page, vis):
    return int(card_number(page, vis))


GRID_ROWS = """(vis) => {
  const root = document.querySelector('[data-visual="' + vis + '"]');
  if (!root) { return null; }
  const host = [root].concat(Array.from(root.querySelectorAll('*'))).find((e) => e.__grid && e.__grid.grid);
  if (!host) { return null; }
  const m = host.__grid.grid.model, cols = m.shownColumns().length, out = [];
  for (let r = 0; r < m.rowCount(); r++) { const row = []; for (let c = 0; c < cols; c++) { row.push(m.cellText(r, c)); } out.push(row); }
  return out;
}"""


def grid_rows(page, vis):
    """A table visual's rows as its grid shows them (drishti-grid: every row, drawn or scrolled away), each a list of cell texts."""
    page.wait_for_function("(v) => (" + GRID_ROWS + ")(v) !== null", arg=vis)
    return page.evaluate(GRID_ROWS, vis)


TABLE_ROWS = """(vis) => {
  const root = document.querySelector('[data-visual="' + vis + '"]');
  if (!root) { return null; }
  const rows = [...root.querySelectorAll('table.dv-tbl tbody tr')];
  if (!rows.length) { return null; }
  return rows.map((r) => [...r.querySelectorAll('th,td')].map((c) => c.textContent.trim()));
}"""


DG_HAS = """(vis) => !!document.querySelector('[data-visual="' + vis + '"] .dg-scroll .dg-cell')"""

DG_ROWS = """async (vis) => {
  const root = document.querySelector('[data-visual="' + vis + '"]');
  const sc = root && root.querySelector('.dg-scroll');
  if (!sc || !sc.querySelector('.dg-cell')) { return null; }
  const got = new Map(), take = () => sc.querySelectorAll('.dg-rows .dg-row').forEach((r) => {
    const cells = [...r.querySelectorAll('.dg-cell')];
    if (cells.length) { got.set(Number(cells[0].dataset.r), cells.map((c) => c.textContent.trim())); }
  });
  sc.scrollTop = 0; take();
  for (let y = 0; y < sc.scrollHeight && got.size < 5000; y += Math.max(40, sc.clientHeight - 40)) { sc.scrollTop = y; await new Promise((r) => requestAnimationFrame(() => setTimeout(r, 30))); take(); }
  sc.scrollTop = 0;
  return [...got.keys()].sort((a, b) => a - b).map((k) => got.get(k));
}"""


def table_rows(page, vis):
    """A table visual's body rows, each a list of cell texts: the Sutra painter's table (table.dv-tbl) or its grid (every row of the grid: .dg-row of .dg-cell, read by scrolling), or the grid's model."""
    page.wait_for_function("(v) => (" + TABLE_ROWS + ")(v) !== null || (" + DG_HAS + ")(v) || (" + GRID_ROWS + ")(v) !== null", arg=vis)
    rows = page.evaluate(TABLE_ROWS, vis)
    if rows is None:
        rows = page.evaluate(DG_ROWS, vis)         # the grid draws a window of its rows: every row, read by scrolling it through
    return rows if rows is not None else page.evaluate(GRID_ROWS, vis)
