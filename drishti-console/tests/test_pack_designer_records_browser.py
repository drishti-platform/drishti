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
"""The Pack designer, continued (split from test_pack_designer_browser.py so neither file runs over 300 s; one xdist group on one worker
with it and test_pack_designer_source_browser.py, on the designer's session server): an array of records becomes a child table by a switch,
and the layout at desktop and phone width. Skipped when Playwright, Chromium, the built server jar or a JDK is missing (wb_live.py)."""
import pytest

pytest.importorskip("playwright.sync_api", reason="needs Playwright (pip install playwright)")

from test_live_tabs_browser import browser  # noqa: E402,F401 - the shared browser fixture
from test_pack_designer_browser import LONG, designer, sign_in  # noqa: E402,F401 - the scratch server of the designer's tests

# one group on one worker with test_pack_designer(_source)_browser.py: they share the session server of the designer
pytestmark = pytest.mark.xdist_group("pack_designer")


def test_an_array_of_records_becomes_a_child_table_by_a_switch(browser, designer, tmp_path):
    """Kind and keys lists each array of records with a switch: LEGS (2.5 a deal on average) is a child kind at once; switched off and read
    again, it is gone; CASHFLOWS (1.5) switched on becomes one. Runs after the test that makes a module, on purpose."""
    import json
    base = str(designer)
    folder = tmp_path / "children"
    folder.mkdir(parents=True, exist_ok=True)
    f = folder / "deal.2026-07-08.jsonl"
    f.write_text("".join(json.dumps({"TRADE_ID": f"D{i:03d}", "PRODUCT_TYPE": ["IRS", "CCS"][i % 2], "NOTIONAL": 1000 * (i + 1),
                                     "LEGS": [{"LEG_ID": j + 1, "CURRENCY": ["USD", "EUR"][j % 2], "NOTIONAL": 500 * (j + 1)} for j in range(2 + i % 2)],
                                     "CASHFLOWS": [{"AMOUNT": 10 * k} for k in range(i % 3)]}) + "\n" for i in range(30)), encoding="utf-8")
    try:
        ctx = browser.new_context(viewport={"width": 1500, "height": 950})
        page = ctx.new_page()
        page.set_default_timeout(30_000)
        sign_in(page, base)
        page.goto(base + "/build/pack/designer")
        page.evaluate("sessionStorage.clear()")
        page.goto(base + "/build/pack/designer")
        page.set_input_files("[data-pane=data] .di-file-drop input[type=file]:not([webkitdirectory])", [str(f)])
        try:
            page.locator("[data-pane=kind]:not([hidden])").wait_for(timeout=LONG)
        except Exception as e:                                                          # say what the page said
            raise AssertionError(f"no analysis: {page.locator('[data-msg]').inner_text()!r}; {page.locator('[data-total]').inner_text()!r}; "
                                 f"{page.locator('[data-read-said]').inner_text()!r}") from e

        def switch(field):
            return page.locator(f"[data-children] [data-child={field}] [role=switch]")
        switch("LEGS").wait_for()
        assert switch("LEGS").get_attribute("aria-checked") == "true"                 # automatic: 2.5 elements on average
        assert switch("CASHFLOWS").get_attribute("aria-checked") == "false"
        assert "deal-leg" in page.locator("[data-children]").inner_text()
        kinds = page.evaluate("() => Object.keys(window.Drishti.PackDesigner.S.analysis.kinds)")
        assert "deal-leg" in kinds

        switch("LEGS").click()
        switch("CASHFLOWS").click()
        page.click("[data-reanalyse]")
        page.wait_for_function("() => { const a = window.Drishti.PackDesigner.S.analysis; return a && a.kinds['deal-cashflow'] && !a.kinds['deal-leg']; }", timeout=LONG)
        assert switch("CASHFLOWS").get_attribute("aria-checked") == "true" and switch("LEGS").get_attribute("aria-checked") == "false"
        sutras = page.evaluate("() => window.Drishti.PackDesigner.S.analysis.sutras.map(s => s.name)")
        assert "deal-cashflow-default" in sutras and "deal-leg-default" not in sutras   # the child kind's own Sutra
        ctx.close()
    finally:
        import shutil
        shutil.rmtree(folder, ignore_errors=True)


def test_the_layout_at_desktop_and_phone_width(browser, designer):
    ctx = browser.new_context(viewport={"width": 1500, "height": 900})
    page = ctx.new_page()
    sign_in(page, str(designer))
    page.goto(str(designer) + "/build/pack/designer")
    rail = page.locator(".pd-rail").bounding_box()
    main = page.locator(".pd-main").bounding_box()
    assert rail["x"] < main["x"] and rail["width"] < main["width"]            # a rail beside the main area
    assert page.evaluate("() => document.documentElement.scrollWidth <= window.innerWidth")
    for step in ("kind", "design"):                                              # a pane is reachable by its rail button only after the data: the rail stays
        assert page.locator(f"[data-go={step}]").count() == 1
    page.set_viewport_size({"width": 390, "height": 800})
    rail = page.locator(".pd-rail").bounding_box()
    main = page.locator(".pd-main").bounding_box()
    assert rail["y"] + rail["height"] <= main["y"] + 1 and abs(rail["x"] - main["x"]) < 2   # stacked: the rail above the pane
    wide = page.evaluate("() => [...document.querySelectorAll('body *')].filter(e => e.getBoundingClientRect().right > window.innerWidth + 1 && !e.closest('.pd-rail ol')).slice(0, 5).map(e => e.tagName + '.' + e.className)")
    assert page.evaluate("() => document.documentElement.scrollWidth <= window.innerWidth + 1"), wide
    page.emulate_media(color_scheme="dark")
    assert page.evaluate("() => getComputedStyle(document.body).backgroundColor") != ""
    ctx.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
