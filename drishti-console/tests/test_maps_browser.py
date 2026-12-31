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

"""Maps in Chromium over the real server and console (ports 18941 and 17941, no sign-in): the world-economy pack's real data and the sample
report World economics on its own dataset. The jurisdiction page of Australia draws the world with Australia highlighted and a click on New Zealand opens
JUR-NZL; a country with no entity says so on hover and does not open; the economy page shades the countries with a legend; the report's map drills from the world
to Australia and its regions and back, with the cross-filter on the rest of the page; and on a phone (390 px) nothing scrolls sideways and the way in is a list of
44 px links. No request leaves the machine and the page raises no console error (the content security policy is strict).

Skipped when Playwright, Chromium or the built server jar is missing, or a scratch port is in use. Never run with pytest -n (the ports are fixed)."""
from __future__ import annotations

import testenv  # noqa: E402 - a missing artefact fails in a drill, skips elsewhere (tools/testenv.py)
import datetime
import glob
import gzip
import json
import os
import shutil
import socket
import subprocess
import sys
import time
import urllib.request
from pathlib import Path

import pytest
import rupaka_assets

pytest.importorskip("playwright.sync_api", reason="needs Playwright (pip install playwright)")
from playwright.sync_api import sync_playwright  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
CONSOLE = ROOT / "drishti-console"
from scratch_ports import worker_ports  # noqa: E402
import wb_live  # noqa: E402

SERVER_PORT, CONSOLE_PORT = worker_ports(18941, 17941)
BASE = f"http://127.0.0.1:{CONSOLE_PORT}"
REPORT = BASE + "/bi/r/file:report:world-economics"


CONNECTOR = """plugin: file
settings:
  root: {root}
  id-field: {idf}
  rescan-seconds: 3600
  layout:
    {kind}:
      columns: [{cols}]
"""


def listening(port: int) -> bool:
    with socket.socket() as s:
        s.settimeout(0.3)
        return s.connect_ex(("127.0.0.1", port)) == 0


def wait(url: str, seconds: int = 150) -> None:
    for _ in range(seconds * 2):
        try:
            with urllib.request.urlopen(url, timeout=2) as r:
                if r.status == 200:
                    return
        except OSError:
            pass
        time.sleep(0.5)
    raise TimeoutError(url)


@pytest.fixture(scope="module")
def stack(tmp_path_factory):
    if wb_live.jar() is None or not Path(wb_live.JAVA).exists():
        testenv.missing("needs the built server: ./mvnw -o -q package -DskipTests -pl :drishti-app -am")
    for port in (SERVER_PORT, CONSOLE_PORT):
        if listening(port):
            pytest.skip(f"port {port} is in use")
    tmp = tmp_path_factory.mktemp("maps")
    work = tmp / "server"
    work.mkdir()
    wb_live._prepare_work(work)                                         # the shared stack's set-up: config linked in, modules/ and lib/ beside it
    for kind in ("datasets", "reports"):
        (work / "config" / "rupaka" / kind).mkdir(parents=True, exist_ok=True)
    from rupaka_samples import copy_samples
    copy_samples(work / "config/rupaka", ["world-economics"])               # the model and the dataset it reads
    from rupaka_samples import SAMPLES
    report = SAMPLES / "reports" / "world-economics.report.yaml"
    if not (work / "config/rupaka/reports" / report.name).exists():     # the stack's config links the committed folder: the report is already there
        shutil.copy(report, work / "config/rupaka/reports")
    # the dataset reads its own connector only (2.4.0), the pack's macro-store lake, which a scratch server has not built: a site file of that name
    # replaces the template with a file connector over the pack's sample economies, as one business date: five days back, on or before any
    # business date the console asks for today and within the file connector's lookback (lookback-days, 10), never a fixed date that ages out.
    # The jurisdiction pages are served by the pack's civic-store (a delta lake, unbuilt here): the same replacement over the sample jurisdictions
    day = datetime.date.today() - datetime.timedelta(days=5)
    data = ROOT / "data/testdata/world-economy"          # the pack's own samples are two rows: the public data is the committed test data
    for name, kind, sample, idf in (("macro-store", "economy", "economy.jsonl", "ECONOMY_ID"), ("civic-store", "jurisdiction", "jurisdiction.jsonl", "JURISDICTION_ID")):
        folder = tmp / name / day.isoformat()
        folder.mkdir(parents=True)
        with gzip.open(sorted((data / kind).glob(f"{kind}.*.jsonl.gz"))[-1], "rt", encoding="utf-8") as gz:
            (folder / sample).write_text(gz.read(), encoding="utf-8")
        cols = [k for k in json.loads((folder / sample).read_text().splitlines()[0]) if not k.startswith("_")]
        (work / "config" / "connectors" / f"{name}.yaml").write_text(CONNECTOR.format(root=tmp / name, kind=kind, idf=idf, cols=", ".join(cols)))
    # which connector serves a kind is the site's bindings file (a connector file's kinds: is no longer read)
    (work / "config" / "bindings.yaml").write_text("format: 1\nbindings:\n  economy: { read: [macro-store] }\n  jurisdiction: { read: [civic-store] }\n")
    env = {"DRISHTI_PACKS": "world-economy", "DRISHTI_ITEMS_DIR": str(work / "config/rupaka"), "DRISHTI_DATA_DIR": str(work / "data"),
           "DRISHTI_ANALYTICS_QUERY_STORE_DIR": str(tmp / "store")}   # a scrubbed environment (wb_live._launch_server)
    procs = []
    try:
        procs.append(wb_live._launch_server(work, SERVER_PORT, env, "768m"))
        wb_live._wait_server(procs[0], SERVER_PORT, work)                 # readiness, not health: the modules are installed
        procs.append(subprocess.Popen([sys.executable, str(CONSOLE / "run_drishti_web.py"), f"--server.port={CONSOLE_PORT}", f"--backend.url=http://127.0.0.1:{SERVER_PORT}"],
                                      stdout=open(tmp / "console.log", "ab"), stderr=subprocess.STDOUT))
        wait(BASE + "/healthz")
        yield BASE
    finally:
        for p in procs:
            p.terminate()
        for p in procs:
            try:
                p.wait(20)
            except subprocess.TimeoutExpired:
                p.kill()


@pytest.fixture(scope="module")
def browser(stack):
    with sync_playwright() as p:
        try:
            b = p.chromium.launch()
        except Exception as e:                                           # no Chromium installed
            testenv.missing(f"no Chromium: {e}")
        yield b
        b.close()


def new_page(browser, width=1280, height=900):
    if width < 700:                                                      # a phone: a coarse pointer, which is what makes controls finger-sized
        page = browser.new_context(viewport={"width": width, "height": height}, has_touch=True, is_mobile=True).new_page()
    else:
        page = browser.new_page(viewport={"width": width, "height": height})
    page.problems = []
    page.on("console", lambda m: page.problems.append(m.text) if m.type == "error" else None)
    page.on("pageerror", lambda e: page.problems.append(str(e)))
    page.on("request", lambda r: page.problems.append("OUTSIDE " + r.url) if not r.url.startswith(("http://127.0.0.1", "data:", "blob:")) else None)
    return page


def pixel(page, selector, lon, lat):
    """Where a longitude and latitude are on the map drawn in `selector`, in page coordinates: the geo part's own projection (Equal Earth
    for the world) puts the place on the map, the chart's geo puts the map on the page."""
    page.locator(selector).first.scroll_into_view_if_needed()
    return page.evaluate("""async ([sel, lon, lat]) => { const el = document.querySelector(sel); const c = echarts.getInstanceByDom(el); const r = el.getBoundingClientRect();
        const E = window.Drishti.elements, G = E.maps.geoHelper({ base: E.kernel.staticUrl('vendor/echarts/maps/') });
        const q = c.convertToPixel({ geoIndex: 0 }, G.project(await G.world(), lon, lat)); return [r.left + q[0], r.top + q[1]]; }""", [selector, lon, lat])


def regions(page, selector):
    return page.evaluate("""(sel) => (echarts.getInstanceByDom(document.querySelector(sel)).getOption().geo[0].regions || []).map((r) => [r.name, r.itemStyle && r.itemStyle.areaColor || null])""", selector)


@pytest.mark.needs_dmod
@pytest.mark.needs_jar
def test_the_jurisdiction_page_highlights_australia_and_a_click_on_new_zealand_opens_its_page(browser):
    page = new_page(browser)
    page.goto(BASE + "/v/jurisdiction/JUR-AUS")
    page.wait_for_selector(".xmap svg", timeout=20000)
    page.wait_for_timeout(800)
    marked = dict(regions(page, ".xmap"))
    assert "AUS" in marked and marked["AUS"], marked                                    # Australia is in its own colour
    assert page.locator('.xmap-list a[href="/v/jurisdiction/JUR-NZL"]').count() == 1       # the keyboard's way to the same click
    assert page.locator(".xmap").get_attribute("aria-label").startswith("Where it is: world map, AUS highlighted")
    # a country with no entity says so on hover and does not open
    tip = page.evaluate("""() => { const t = echarts.getInstanceByDom(document.querySelector('.xmap')).getOption().tooltip[0].formatter({ seriesType: 'map', name: 'ATA' }); return t && t.textContent !== undefined ? t.textContent : String(t); }""")   # the tooltip is a DOM node (every value escaped by construction)
    assert "ATA" in tip and "no page for this country" in tip
    x, y = pixel(page, ".xmap", 0, -80)
    page.mouse.click(x, y)
    page.wait_for_timeout(600)
    assert page.url.endswith("/v/jurisdiction/JUR-AUS")
    x, y = pixel(page, ".xmap", 172.5, -41.5)                                           # New Zealand
    page.mouse.click(x, y)
    page.wait_for_url("**/v/jurisdiction/JUR-NZL", timeout=15000)
    assert not page.problems, page.problems


@pytest.mark.needs_dmod
@pytest.mark.needs_jar
def test_the_economy_page_shades_the_countries_with_a_legend_and_says_by_what(browser):
    page = new_page(browser)
    page.goto(BASE + "/v/economy/ECON-AUS")
    page.wait_for_selector(".xmap svg", timeout=20000)
    page.wait_for_timeout(800)
    shaded = page.evaluate("""() => echarts.getInstanceByDom(document.querySelector('.xmap')).getOption().visualMap.length""")
    assert shaded == 1
    assert "Shaded by GDP per capita (USD)" in page.locator(".xmap-note").inner_text()
    assert page.locator(".xmap-list a").count() > 150
    assert not page.problems, page.problems


@rupaka_assets.requires_rupaka_pages
def test_the_report_map_drills_from_the_world_to_australia_and_its_regions_and_back(browser):
    page = new_page(browser)
    page.goto(REPORT)
    page.wait_for_selector(".bi-vis-map :is(.bi-chart, .dv-report-chart, .dv-chart)", timeout=60000)
    page.wait_for_timeout(1500)
    assert page.locator('[data-visual="economies"] :is(.bi-card-value, .dv-metric-value)').first.inner_text().strip() not in ("", "1")      # the whole world
    x, y = pixel(page, ".bi-vis-map :is(.bi-chart, .dv-report-chart, .dv-chart)", 134, -25)
    page.mouse.click(x, y)
    page.locator(".dv-map-crumb .dv-map-up").wait_for(timeout=20000)                 # at the world there is no crumb: the button (World) appears once a country is open
    assert "Australia" in page.locator(".dv-map-crumb").inner_text()
    page.wait_for_timeout(1200)
    names = [r[0] for r in regions(page, ".bi-vis-map :is(.bi-chart, .dv-report-chart, .dv-chart)")] or []
    assert page.evaluate("echarts.getMap('drishti-geo-AUS') !== undefined")          # the regions of Australia are loaded and drawn
    assert page.locator('[data-visual="economies"] :is(.bi-card-value, .dv-metric-value)').first.inner_text().strip() == "1"               # the cross-filter: the page is Australia
    assert "the location field holds countries" in page.locator(".bi-vis-map").text_content(), names                # the field holds countries: said, not faked
    page.locator(".dv-map-up").click()
    page.wait_for_timeout(1000)
    assert page.locator(".dv-map-crumb").count() == 0                                   # back at the world: the crumb is gone
    assert not [p for p in page.problems if "OUTSIDE" in p or "Refused" in p or "Content Security" in p], page.problems


@rupaka_assets.requires_rupaka_pages
def test_on_a_phone_nothing_scrolls_sideways_and_the_way_in_is_a_list_of_big_links(browser):
    page = new_page(browser, 390, 844)
    page.goto(BASE + "/v/jurisdiction/JUR-AUS")
    page.wait_for_selector(".xmap svg", timeout=20000)
    page.wait_for_timeout(800)
    assert page.evaluate("document.documentElement.scrollWidth") <= 391
    page.locator(".xmap-places summary").click()
    link = page.locator('.xmap-list a[href="/v/jurisdiction/JUR-NZL"]')
    box = link.bounding_box()
    assert box and box["height"] >= 44 and box["width"] >= 44, box
    assert page.evaluate("document.documentElement.scrollWidth") <= 391
    page.goto(REPORT)
    page.wait_for_selector(".bi-vis-map :is(.bi-chart, .dv-report-chart, .dv-chart)", timeout=60000)
    page.wait_for_timeout(1500)
    assert page.evaluate("document.documentElement.scrollWidth") <= 391
    x, y = pixel(page, ".bi-vis-map :is(.bi-chart, .dv-report-chart, .dv-chart)", 134, -25)
    page.mouse.click(x, y)
    page.wait_for_selector(".dv-map-crumb .dv-map-up", timeout=20000)
    up = page.locator(".dv-map-crumb .dv-map-up").bounding_box()
    assert up["height"] >= 44 and up["width"] >= 44, up
    assert page.evaluate("document.documentElement.scrollWidth") <= 391
    assert not page.problems, page.problems


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
