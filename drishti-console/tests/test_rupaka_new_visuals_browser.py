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

"""The map, funnel, histogram, box plot and bubble, true totals and the dataset's refresh block, in Chromium over the real server and console
(tests/rupaka_report_stack.py on ports 18954 and 17954, security on, a small file lake: two business days of 60 trades). A dataset and a report made for this test sit on the
shipped trades model with a country and a position worked out from the desk; every figure is computed here from the same trades. The viewer on a phone (390 px), the
exports, and the designer's catalogue are checked too.

Skipped when Playwright, Chromium or the built server jar is missing, or a scratch port is in use. Never run with pytest -n (the ports are fixed)."""
import testenv  # noqa: E402 - a missing artefact fails in a drill, skips elsewhere (tools/testenv.py)
import json
import os
import re
import statistics

import pytest
import rupaka_assets as RA

pytest.importorskip("playwright.sync_api", reason="needs Playwright (pip install playwright)")
from playwright.sync_api import expect, sync_playwright  # noqa: E402

import rupaka_report_stack  # noqa: E402
from rupaka_report_helpers import card_value, clean, open_report, settled, sign_in  # noqa: E402
from rupaka_report_stack import trade  # noqa: E402
from select_helpers import has_option

pytestmark = RA.requires_rupaka_pages     # the module's pages are the rupaka console part's (tests/rupaka_assets.py)

TABLE = "file:table:bi.nv_demo_trade"   # the table the model nv-demo reads
MODEL = "nv-demo@1"
REPORT = "file:report:nv-demo"
DAYS = ("2026-10-07", "2026-10-08")
COUNTRY = {"DESK-FX": "US", "DESK-FI": "GB", "DESK-EQD": "JP"}

TABLE_YAML = """rachana: 3
table: bi.nv_demo_trade
version: 1.0.0
title: "New visuals demo: trade"
sample: true
from: { kind: trade, connector: test-trades }
keys: [tradeId]
columns:
  tradeId:     { path: "$.tradeId", type: string, role: key, key: true }
  desk:        { path: "$.desk", type: string }
  book:        { path: "$.book", type: string }
  productType: { path: "$.productType", type: string }
  currency:    { path: "$.currency", type: string }
  status:      { path: "$.status", type: string }
  notional:    { path: "$.notional", type: decimal }
  mtm:         { path: "$.mtm", type: decimal }
  tradeDate:   { path: "$.tradeDate", type: date }
  country:     { expr: "$.desk == 'DESK-FX' ? 'US' : $.desk == 'DESK-FI' ? 'GB' : 'JP'", type: string }
  lat:         { expr: "$.desk == 'DESK-FX' ? 40.7 : $.desk == 'DESK-FI' ? 51.5 : 35.7", type: decimal }
  lon:         { expr: "$.desk == 'DESK-FX' ? -74 : $.desk == 'DESK-FI' ? -0.1 : 139.7", type: decimal }
materialize: on-load
refresh: { schedule: "daily 06:00", on-load: true }
"""

MODEL_YAML = """rachana: 3
model: nv-demo
version: 1.0.0
title: "New visuals demo"
sample: true
tables:
  trade: { table: bi.nv_demo_trade, role: fact }
measures:
  Notional:         { expr: "sum(trade.notional)", format: amount0 }
  MTM:              { expr: "sum(trade.mtm)", format: signed0 }
  Trades:           { expr: "count(trade)" }
  Avg MTM:          { expr: "avg(trade.mtm)", format: signed0 }
  MTM per notional: { expr: "ratio(sum(trade.mtm), sum(trade.notional)) * 1000000", format: signed2 }
  Largest notional: { expr: "max(trade.notional)", format: amount0 }
  MTM ytd:          { expr: "ytd(sum(trade.mtm), trade.tradeDate)", format: signed0 }
"""

REPORT_YAML = """rachana: 2
report: nv-demo
version: 1
title: New visuals demo
sample: true
model: nv-demo@1
dates: { from: 2026-10-08, to: 2026-10-08 }                     # one business day: the trades are daily snapshots (2.3.0: over a window a snapshot measure answers its last day)
pages:
  - id: main
    title: Main
    visuals:
      - { id: mtm, type: card, title: MTM, at: { x: 0, y: 0, w: 3, h: 2 }, wells: { values: [MTM] } }
      - { id: ytd, type: card, title: MTM year to date, at: { x: 3, y: 0, w: 3, h: 2 }, wells: { values: [MTM ytd] } }
      - { id: world, type: map, title: Notional by country, at: { x: 0, y: 2, w: 6, h: 6 }, wells: { location: [trade.country], values: [Notional] }, alt: Notional by country }
      - { id: points, type: map, title: Trades by position, at: { x: 6, y: 2, w: 6, h: 6 }, wells: { latitude: [trade.lat], longitude: [trade.lon], details: [trade.desk], values: [Trades] }, alt: Trades by position }
      - { id: steps, type: funnel, title: Trades by product, at: { x: 0, y: 8, w: 4, h: 5 }, wells: { axis: [trade.productType], values: [Trades] }, alt: Trades by product }
      - { id: spread, type: histogram, title: Spread of trade MTM, at: { x: 4, y: 8, w: 4, h: 5 }, wells: { axis: [trade.tradeId], values: [MTM] }, format: { bins: 6 }, alt: Spread of MTM }
      - { id: boxes, type: box, title: MTM by desk, at: { x: 8, y: 8, w: 4, h: 5 }, wells: { axis: [trade.desk], details: [trade.tradeId], values: [MTM] }, alt: MTM by desk }
      - { id: bubbles, type: bubble, title: Average against total MTM, at: { x: 0, y: 13, w: 6, h: 5 }, wells: { details: [trade.desk], x: [Avg MTM], y: [MTM], size: [Notional] }, alt: Desks }
      - id: matrix
        type: matrix
        title: By desk and currency
        at: { x: 0, y: 18, w: 12, h: 6 }
        wells: { rows: [trade.desk], columns: [trade.currency], values: [Notional, Avg MTM, MTM per notional, Largest notional] }
        format: { subtotals: true }
      - { id: spreadf, type: histogram, title: Spread of trade MTM (rows), at: { x: 0, y: 24, w: 6, h: 5 }, wells: { axis: [trade.tradeId], values: [trade.mtm] }, format: { bins: 6 }, alt: Spread of the MTM of each trade }
      - { id: looksbar, type: bar, title: MTM by desk (looks), at: { x: 0, y: 29, w: 6, h: 5 }, wells: { axis: [trade.desk], values: [MTM, Notional] }, format: { valueAxis: { min: 0 }, categoryAxis: { rotate: 45 }, legend: right, seriesColours: { MTM: '#d62728' } }, alt: MTM by desk with looks }
      - { id: lookspie, type: pie, title: Notional by desk (looks), at: { x: 6, y: 29, w: 6, h: 5 }, wells: { axis: [trade.desk], values: [Notional] }, format: { labelStyle: percent }, alt: Notional by desk as a pie }
      - { id: table, type: table, title: Desks, at: { x: 6, y: 13, w: 6, h: 5 }, wells: { columns: [trade.desk, Trades, Avg MTM, Largest notional] }, format: { totals: true } }
"""


class Stack(rupaka_report_stack.ReportStack):
    def prepare(self, work):
        (work / "config/tables/bi").mkdir(parents=True, exist_ok=True)
        (work / "config/tables/bi" / "nv_demo_trade.table.yaml").write_text(TABLE_YAML)
        (work / "config/tables/bi" / "nv-demo.model.yaml").write_text(MODEL_YAML)
        (work / "config/rupaka/reports" / "nv-demo.report.yaml").write_text(REPORT_YAML)


@pytest.fixture(scope="module")
def stack(tmp_path_factory):
    s = Stack(tmp_path_factory).start()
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


def rows():
    return [dict(trade(day, i), country=COUNTRY[trade(day, i)["desk"]]) for day in DAYS[-1:] for i in range(60)]          # the report's one day


OPTION = """(vis) => { const el = document.querySelector('[data-visual="' + vis + '"] :is(.bi-chart, .dv-report-chart, .dv-chart)'); if (!el) return null;
  const o = echarts.getInstanceByDom(el).getOption();
  return { series: o.series.map(s => ({ type: s.type, data: (s.data || []).map(d => d && typeof d === 'object' && !Array.isArray(d) && 'value' in d ? { name: d.name, value: d.value } : d) })),
           x: o.xAxis && o.xAxis[0] ? o.xAxis[0].data : null, geo: !!(o.geo && o.geo.length) }; }"""


def option(page, vis):
    page.wait_for_function("(vis) => { const el = document.querySelector('[data-visual=\"' + vis + '\"] :is(.bi-chart, .dv-report-chart, .dv-chart)'); return !!el && !!window.echarts && !!echarts.getInstanceByDom(el); }", arg=vis, timeout=15000)
    return page.evaluate(OPTION, vis)


def opened(browser, user="rita", **ctx):
    page = sign_in(browser, user, **ctx)
    open_report(page, REPORT)
    settled(page)
    page.wait_for_function("() => ![...document.querySelectorAll('.bi-vis-empty')].some(e => /Loading the map/.test(e.textContent))", timeout=20000)
    return page


def test_the_map_shades_the_countries_and_marks_the_points(stack, browser):
    page = opened(browser)
    by_country = {}
    for t in rows():
        by_country[t["country"]] = by_country.get(t["country"], 0) + t["notional"]
    shade = option(page, "world")["series"][0]
    assert shade["type"] == "map"
    assert shade["data"]
    got = {d["name"]: d["value"] for d in shade["data"] if "value" in d}                          # (ECharts adds the other regions with no figure)
    assert got == {"USA": by_country["US"], "GBR": by_country["GB"], "JPN": by_country["JP"]}               # codes in, countries out
    assert page.evaluate("echarts.getMap('drishti-geo-world') !== undefined")
    assert page.evaluate("[...document.querySelectorAll('[data-visual=world] canvas')].every(c => c.width > 0 && c.height > 0)")
    pts = option(page, "points")
    scatter = [s for s in pts["series"] if s["type"] == "scatter"]
    desks = [sc for sc in scatter if sorted(d["name"] for d in sc["data"]) == ["DESK-EQD", "DESK-FI", "DESK-FX"]]
    assert pts["geo"] and len(scatter) == 2 and len(desks) == 1                                    # the Sutra map draws the countries as shapes (one scatter series), the positions over them (the other)
    scatter = desks
    want = page.evaluate("""async () => { const E = window.Drishti.elements, G = E.maps.geoHelper({ base: E.kernel.staticUrl('vendor/echarts/maps/') }), w = await G.world();
        return [[-74, 40.7], [-0.1, 51.5], [139.7, 35.7]].map((p) => G.project(w, p[0], p[1]).map((v) => Math.round(v * 1000) / 1000)); }""")
    got = [[round(v, 3) for v in d["value"][:2]] for d in scatter[0]["data"]]
    assert sorted(got) == sorted(want), (got, want)                                                # each desk where the geo part's projection puts its longitude and latitude
    clean(page)                                                                                    # the map data came from our own origin: no policy violation
    page.context.close()


def test_a_country_the_map_does_not_hold_is_named_not_dropped(stack, browser):
    page = opened(browser)
    # the world map's own answer (its view) with one more row, a code the map does not hold, painted by the views painter the page uses
    note = page.evaluate("""async () => { const B = window.Drishti.bi, E = window.Drishti.elements.views_core;
      const r = await B.api('POST', '/reports/' + B.id2path('file:report:nv-demo') + '/query', { page: 'main', visual: 'world', state: {} });
      const view = JSON.parse(JSON.stringify(r.view)), find = (o) => { if (Array.isArray(o) && o.length && o[0] && typeof o[0] === 'object' && 'code' in o[0]) { return o; }
        for (const k of Object.keys(o || {})) { const f = o[k] && typeof o[k] === 'object' ? find(o[k]) : null; if (f) { return f; } } return null; };
      const places = find(view.panels); places.push({ code: 'ZZZ', value: 7, text: '7' });
      const host = document.createElement('div'); document.body.appendChild(host); host.style.width = '400px'; host.style.height = '300px';
      E.paint(host, view, { complete: true, header: 'none', controls: false, shadow: false, validate: 'off', density: 'compact' });
      await new Promise((resolve) => setTimeout(resolve, 1500));
      return host.textContent; }""")
    assert "ZZZ" in note and "7" in note                                                         # not dropped: the Sutra map names it in its data table (it has no "Not on the map" note: reported)
    page.context.close()


def test_funnel_histogram_box_and_bubble_draw_what_the_data_says(stack, browser):
    page = opened(browser)
    data = rows()
    by_product = {}
    for t in data:
        by_product[t["productType"]] = by_product.get(t["productType"], 0) + 1
    funnel = option(page, "steps")["series"][0]
    assert funnel["type"] == "funnel" and {d["name"]: d["value"] for d in funnel["data"]} == by_product
    mtm = [t["mtm"] for t in data]
    hist = option(page, "spread")
    counts = [(d["value"][2] if isinstance(d["value"], list) else d["value"]) if isinstance(d, dict) else d for d in hist["series"][0]["data"]]          # a bin: a number, or {value: [from, to, count]} under the Sutra painter
    assert len(counts) == 6 and sum(counts) == len(mtm) == 60
    lo, hi = min(mtm), max(mtm)
    width = (hi - lo) / 6
    edges = [lo + k * width for k in range(6)]                                                     # the same edges the labels show: a value on an edge is in the bar that starts there
    assert counts == [sum(1 for v in mtm if max(k for k in range(6) if v >= edges[k]) == b) for b in range(6)]
    box = option(page, "boxes")["series"][0]
    assert box["type"] == "boxplot"
    names = option(page, "boxes")["x"]
    assert names == ["DESK-EQD", "DESK-FI", "DESK-FX"]
    for name, b in zip(names, box["data"]):
        v = sorted(t["mtm"] for t in data if t["desk"] == name)
        assert b["value"][2] == statistics.median(v)                                                   # the median is the median
        assert b["value"][0] == min(v) and b["value"][4] == max(v)
    bubbles = option(page, "bubbles")["series"][0]
    assert bubbles["type"] == "scatter" and len(bubbles["data"]) == 3
    clean(page)
    page.context.close()


def test_a_histogram_of_a_field_bins_the_rows_and_a_range_on_that_field_filters_the_other_panels(stack, browser):
    page = opened(browser)
    mtm = sorted(t["mtm"] for t in rows())
    counts = [(d["value"][2] if isinstance(d["value"], list) else d["value"]) if isinstance(d, dict) else d for d in option(page, "spreadf")["series"][0]["data"]]                                          # a numeric field: the bins are of each trade's own figure, no error panel
    assert len(counts) == 6 and sum(counts) == len(mtm) == 60
    assert page.locator('[data-visual="spreadf"] .bi-vis-error').count() == 0
    # the drag brush of this panel is the Sutra painter's (the report page's own painter stays the old one until A9a): the page asks the other panels with the range the brush sends,
    # a range on the FIELD, which the server answers (a range on an aggregate measure was refused and left the panels blank)
    lo, hi = mtm[0], mtm[len(mtm) // 2]
    ask = """async ([lo, hi]) => { const B = window.Drishti.bi; const sel = { visual: 'spreadf', field: 'trade.mtm', values: [lo, hi], range: true, highlight: false };
      const r = await B.api('POST', '/reports/' + B.id2path('file:report:nv-demo') + '/query', { page: 'main', visual: 'steps', state: { selections: [sel] } });
      return r.rows.reduce((n, row) => n + Number(row[row.length - 1]), 0); }"""
    kept = page.evaluate(ask, [lo, hi])
    assert kept == sum(1 for v in mtm if lo <= v <= hi) and 0 < kept < 60                           # the other panels answer the range, no panel blank
    clean(page)
    page.context.close()


def test_totals_of_measures_that_do_not_add_up_are_the_engines(stack, browser):
    page = opened(browser)
    data = rows()
    overall_avg = sum(t["mtm"] for t in data) / len(data)
    ratio = sum(t["mtm"] for t in data) / sum(t["notional"] for t in data) * 1_000_000
    largest = max(t["notional"] for t in data)
    matrix = page.locator('[data-visual="matrix"] table.dv-tbl')
    grand = matrix.locator("tfoot tr.dv-total")                                                    # the Sutra matrix's grand-total line
    expect(grand).to_have_count(1)
    measures = [t.strip() for t in matrix.locator("thead tr").last.locator("th.dv-num").all_inner_texts()]       # the measure of each figure column, per currency and then in the row total
    cells = [c.inner_text() for c in grand.locator("td").all()]
    assert len(measures) == len(cells) >= 8, (measures, cells)
    texts = {m: cells[len(measures) - 1 - measures[::-1].index(m)] for m in ("Avg MTM", "MTM per notional", "Largest notional", "Notional")}     # the row-total column of each measure
    assert texts["Largest notional"].replace(",", "") == f"{largest:.0f}"                          # a maximum is not a sum
    assert texts["Notional"].replace(",", "") == f"{sum(t['notional'] for t in data):.0f}"        # a sum is
    assert abs(float(texts["MTM per notional"].replace(",", "").replace("+", "").replace("\u2212", "-")) - ratio) < 0.01
    assert abs(float(texts["Avg MTM"].replace(",", "").replace("+", "").replace("\u2212", "-")) - overall_avg) < 1
    assert "–" not in grand.inner_text()
    ftable = page.locator('[data-visual="table"] table.dv-tbl')                                      # the engine's totals under the table
    foot = ftable.locator("tfoot tr")
    expect(foot).to_have_count(1)
    heads = [t.strip() for t in ftable.locator("thead th").all_inner_texts()]
    totals = foot.locator("th, td").all_inner_texts()
    assert totals[heads.index("Largest notional")].replace(",", "") == f"{largest:.0f}"
    assert totals[heads.index("Trades")].replace(",", "") == str(len(data))
    clean(page)
    page.context.close()


def test_the_year_to_date_card_is_the_time_intelligence_measure(stack, browser):
    page = opened(browser)
    assert card_value(page, "mtm") == sum(t["mtm"] for t in rows())                                     # the day's snapshot
    assert card_value(page, "ytd") == card_value(page, "mtm")                                            # every trade is dated this year, within the report's dates
    page.context.close()


def test_the_dataset_page_shows_the_refresh_schedule_and_the_state(stack, browser):
    page = sign_in(browser, "wes")
    page.goto(rupaka_report_stack.CONSOLE_URL + "/bi/ds/" + TABLE)                                                     # the table the dataset became
    page.wait_for_selector("[data-refresh] tbody tr", timeout=30000)
    row = page.locator('[data-refresh] tr[data-refresh-row="dataset"]')
    expect(row).to_have_count(1)
    assert "daily 06:00" in row.inner_text()                                                       # "daily at 06:00" is read as daily 06:00
    assert row.get_attribute("data-status")
    assert re.search(r"\d", row.locator("td").nth(3).inner_text()) or "–" in row.locator("td").nth(3).inner_text()
    assert "New York" in page.locator("[data-refresh-note]").inner_text() or "business days" in page.locator("[data-refresh-note]").inner_text()
    clean(page)
    page.context.close()


def test_the_designer_offers_the_new_visuals_and_marks_the_time_measure(stack, browser):
    page = sign_in(browser, "wes")
    page.goto(rupaka_report_stack.CONSOLE_URL + "/bi/designer")
    page.wait_for_function(has_option("[data-new-dataset]", "mq:" + MODEL))
    page.select_option("[data-new-dataset]", "mq:" + MODEL)
    page.fill("[data-new-title]", "New visuals draft")
    page.click("[data-new] button[type=submit]")
    page.wait_for_selector("[data-design-root][data-ready=yes]", timeout=30000)
    for t in ("map", "funnel", "histogram", "box", "bubble"):
        expect(page.locator(f'[data-types] [data-type="{t}"]')).to_have_count(1)
    badge = page.locator('[data-field="MTM ytd"] [data-time]')
    expect(badge).to_have_count(1)
    assert badge.inner_text() == "ytd"
    page.click('[data-types] [data-type="map"]')                                                       # a new visual of that type, with its wells
    page.wait_for_selector('[data-well="location"]')
    for w in ("location", "latitude", "longitude", "values"):
        expect(page.locator(f'[data-well="{w}"]')).to_have_count(1)
    clean(page)
    page.context.close()


def test_the_new_visuals_export_as_excel_pdf_png_and_csv(stack, browser):
    page = sign_in(browser, "rita")
    base = rupaka_report_stack.CONSOLE_URL + "/dist/bi/" + REPORT
    xlsx = page.request.get(base + ".xlsx?page=main")
    assert xlsx.status == 200 and xlsx.body()[:2] == b"PK"
    assert page.request.get(base + ".pdf?page=main").body()[:4] == b"%PDF"
    assert page.request.get(base + ".png?page=main").body()[:4] == b"\x89PNG"
    csv = page.request.get(base + ".csv?page=main")
    text = csv.text()
    assert csv.status == 200
    assert "bin,count,from,to" in text.replace("\r", "") and "median" in text and "outliers" in text      # the histogram's bins and the box plot's boxes are the figures exported
    assert "Not on the map" not in text and "US" in text and "Notional by country" in text
    page.context.close()


def test_a_phone_reads_the_new_visuals_in_one_column_without_sideways_scroll(stack, browser):
    page = opened(browser, "rita", viewport={"width": 390, "height": 844}, has_touch=True, is_mobile=True)
    assert page.evaluate("document.documentElement.scrollWidth <= window.innerWidth + 1"), page.evaluate("document.documentElement.scrollWidth")
    xs = page.evaluate("[...document.querySelectorAll('.bi-vis')].map(v => Math.round(v.getBoundingClientRect().left))")
    assert len(set(xs)) == 1, xs
    for vis in ("world", "points", "steps", "spread", "boxes", "bubbles"):
        box = page.locator(f'[data-visual="{vis}"]').bounding_box()
        assert 150 <= box["height"] <= 400 and box["width"] <= 390, (vis, box)
    for sel in ("[data-reset]:not([hidden])", "[data-pages] a", '[data-visual="matrix"] .bi-twist', '[data-visual="table"] .dg-hcell.dg-leaf'):
        for el in page.locator(sel).all():
            if el.is_visible():
                assert el.bounding_box()["height"] >= 43, (sel, el.bounding_box())
    clean(page)
    page.context.close()
    ds = sign_in(browser, "wes", viewport={"width": 390, "height": 844}, has_touch=True, is_mobile=True)
    ds.goto(rupaka_report_stack.CONSOLE_URL + "/bi/ds/" + TABLE)
    ds.wait_for_selector("[data-refresh] tbody tr", timeout=30000)
    assert ds.evaluate("document.documentElement.scrollWidth <= window.innerWidth + 1")            # the refresh table scrolls inside its own box
    ds.context.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]


def test_chart_looks_reach_the_drawn_chart(stack, browser):
    """The looks of a bar and a pie (format words) are drawn: the value axis starts at 0, the category labels turn 45 degrees, the legend sits on the right, the series
    takes the theme's `bad` tone (the report names a red hex, the nearest tone of the theme is drawn) and the pie's labels end in a percent."""
    page = opened(browser)
    option(page, "looksbar")                                                                       # waits for the engine instance
    drawn = page.evaluate("""(vis) => { const el = document.querySelector('[data-visual="' + vis + '"] :is(.bi-chart, .dv-report-chart, .dv-chart)'), o = echarts.getInstanceByDom(el).getOption();
      const JSON_LG = (x) => JSON.stringify(x).slice(0, 700), root = getComputedStyle(document.documentElement), at = (a) => (a || []).find(Boolean) || {};
      const num = [].concat(o.xAxis || [], o.yAxis || []).find((a) => a.type === 'value'), cat = [].concat(o.xAxis || [], o.yAxis || []).find((a) => a.type === 'category');
      const lg = at(o.legend), s0 = o.series.find((x) => x.name === 'MTM'), c = s0 && ((s0.itemStyle || {}).color || ((s0.data[0] || {}).itemStyle || {}).color);
      return { min: num && num.min, rotate: cat && cat.axisLabel && cat.axisLabel.rotate, lg: JSON.stringify({show: lg.show, orient: lg.orient, left: lg.left, right: lg.right, top: lg.top, bottom: lg.bottom}), legendRight: lg.show !== false && (lg.orient === 'vertical' || lg.left === 'right' || (typeof lg.right === 'number' && lg.left === undefined)),
               colour: typeof c === 'string' ? c : null, bad: root.getPropertyValue('--d-bad').trim() }; }""", "looksbar")
    assert drawn["min"] == 0 and drawn["rotate"] == 45 and drawn["legendRight"], str(drawn)
    assert drawn["colour"] and drawn["bad"] and drawn["colour"].lower() == drawn["bad"].lower(), drawn
    option(page, "lookspie")
    label = page.evaluate("(vis) => { const el = document.querySelector('[data-visual=\"' + vis + '\"] :is(.bi-chart, .dv-report-chart, .dv-chart)'); return echarts.getInstanceByDom(el).getOption().series[0].label.formatter; }", "lookspie")
    assert str(label).endswith("%"), label
    clean(page)
    page.context.close()
