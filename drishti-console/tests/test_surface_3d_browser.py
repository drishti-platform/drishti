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

"""A surface's 3D button on an entity page (/v/equity-vol-surface/EQV-CSCA, over the lane's common server) in Chromium: a click draws the surface in 3D
(ECharts GL, a WebGL canvas) with no fallback note; where the GL script cannot be loaded the page says so in words under the heatmap it keeps.
Skipped when Playwright, its Chromium, the server jar or JDK 25 is missing."""
import testenv  # noqa: E402 - a missing artefact fails in a drill, skips elsewhere (tools/testenv.py)
import pytest

from wb_live import live_console  # noqa: F401 - the fixture

pytestmark = [pytest.mark.needs_jar, pytest.mark.needs_dmod]

sync_api = pytest.importorskip("playwright.sync_api", reason="needs Playwright (pip install playwright)")
VIEW = "/v/equity-vol-surface/EQV-CSCA"
SERIES = "(() => { const el = document.querySelector('.surface'), c = el && window.echarts && window.echarts.getInstanceByDom(el); return c ? c.getOption().series[0].type : null; })()"


@pytest.fixture(scope="module")
def browser():
    with sync_api.sync_playwright() as p:
        try:
            b = p.chromium.launch()
        except Exception as e:  # noqa: BLE001 - no browser installed: skip, do not fail
            testenv.missing(f"needs Playwright's Chromium (playwright install chromium): {str(e).splitlines()[0]}")
        yield b
        b.close()


def _open(browser, base):
    pg = browser.new_page(viewport={"width": 1500, "height": 950})
    pg.network = []
    pg.on("response", lambda r: r.status >= 400 and pg.network.append(f"HTTP {r.status}: {r.url}"))
    pg.goto(base + VIEW)
    pg.locator(".surface").first.wait_for(timeout=30000)
    pg.wait_for_function(f"() => {SERIES} === 'heatmap'", timeout=30000)
    return pg


def test_the_3d_button_draws_the_surface_in_3d_with_no_note(browser, live_console):
    pg = _open(browser, live_console)
    try:
        pg.locator("[data-surface-view='3d']").first.click()
        pg.wait_for_function(f"() => {SERIES} === 'surface'", timeout=30000)          # ECharts GL's series type (the heatmap is 'heatmap')
        assert pg.locator(".surface canvas").count() >= 1, "3D is drawn on a WebGL canvas"
        assert pg.locator(".dv-surface-note").count() == 0, pg.locator(".dv-surface-note").all_inner_texts()
        assert pg.locator("[data-surface-view='3d']").first.get_attribute("aria-pressed") == "true"
        pg.locator("[data-surface-view='heatmap']").first.click()
        pg.wait_for_function(f"() => {SERIES} === 'heatmap'", timeout=30000)
        assert not pg.network, pg.network
    finally:
        pg.close()


def test_where_the_3d_engine_cannot_load_the_page_says_why_in_words(browser, live_console):
    pg = browser.new_page(viewport={"width": 1500, "height": 950})
    try:
        pg.route("**/echarts-gl/echarts-gl.min.js*", lambda route: route.abort())
        pg.goto(live_console + VIEW)
        pg.locator(".surface").first.wait_for(timeout=30000)
        pg.wait_for_function(f"() => {SERIES} === 'heatmap'", timeout=30000)
        pg.locator("[data-surface-view='3d']").first.click()
        note = pg.locator(".dv-surface-note")
        note.wait_for(state="visible", timeout=30000)                                   # visible, not merely in the page
        assert "3D could not be drawn" in note.inner_text()
        assert pg.evaluate(f"() => {SERIES}") == "heatmap"
    finally:
        pg.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
