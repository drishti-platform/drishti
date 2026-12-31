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

"""The funds pack in Chromium over the lane's common server and console (tools/lane_profile.py: every shipped pack, us-equities and funds among
them, over the ONE shared lake with the demo connector off): FUND QQQ is the fact sheet with its tiles and top ten holdings, and its two tabs
(Look-through holdings with every holding linked to its issuer; vs Nasdaq-100 with the computed index weights); USEQ AAPL's Held by funds
tab lists the funds holding Apple; FUND VTSAX (a share class) opens the fund VTI. Skipped when Playwright, Chromium or the built server jar
is missing."""
from __future__ import annotations

import pytest

pytest.importorskip("playwright.sync_api", reason="needs Playwright (pip install playwright)")
from playwright.sync_api import expect  # noqa: E402

from test_workbench_browser import browser  # noqa: E402,F401 - the worker's browser (signed in to the lane's console)
from wb_live import lane_stack  # noqa: E402

pytestmark = [pytest.mark.needs_jar, pytest.mark.needs_dmod]


@pytest.fixture(scope="module")
def stack(tmp_path_factory):
    """The lane's common server; ``.server`` its URL, ``.work`` its folder (the screenshots go to this file's own scratch)."""
    from var_stack import shared_lake
    shared_lake(tmp_path_factory, needs="funds/fund")                               # the ONE shared read-only lake holds the funds
    st = lane_stack(tmp_path_factory)
    st.shots = tmp_path_factory.mktemp("funds-shots")
    return st


def test_the_fund_page_is_the_fact_sheet_with_the_look_through_and_index_tabs(stack, browser):
    import json
    import urllib.request
    assert json.load(urllib.request.urlopen(stack.server + "/api/v1/sutras/problems", timeout=10)) == {}
    page = browser.new_page(viewport={"width": 1500, "height": 1000})
    page.goto(str(stack) + "/v/fund/QQQ")
    expect(page.locator("#p-net-assets")).to_contain_text("bn")
    expect(page.locator("#p-expense-ratio")).to_contain_text("%")
    expect(page.locator("#p-top-holdings tbody tr")).to_have_count(10)
    expect(page.locator("#p-top-holdings tbody tr").first.locator("a")).to_have_attribute("href", "/v/us-company/NVDA")
    expect(page.locator("#p-the-fund")).to_contain_text("Nasdaq-100")
    tabs = page.locator("#p-views [role=tab]")
    expect(tabs).to_have_count(2)
    expect(tabs.nth(0)).to_contain_text("Look-through holdings")
    expect(page.locator("#p-views")).to_contain_text("Concentration")
    expect(page.locator("#p-views")).to_contain_text("Who else holds")
    tabs.nth(1).click()
    expect(tabs.nth(1)).to_have_attribute("aria-selected", "true")
    expect(page.locator("#p-views")).to_contain_text("market capitalisation computed from SEC data")
    expect(page.locator("#p-views")).to_contain_text("Tilt by SIC division")
    page.screenshot(path=str(stack.shots / "fund-index-tab.png"))
    page.close()


def test_a_company_has_a_held_by_funds_tab_and_a_share_class_opens_its_fund(stack, browser):
    page = browser.new_page(viewport={"width": 1500, "height": 1000})
    page.goto(str(stack) + "/v/us-company/AAPL")
    tab = page.get_by_role("tab", name="Held by funds (a fund opens its page)")
    expect(tab).to_be_visible()
    tab.click()
    expect(page.locator("#p-held-by-funds tbody tr").first).to_be_visible()
    expect(page.locator("#p-held-by-funds")).to_contain_text("Vanguard")
    page.goto(str(stack) + "/v/fund-holder/AAPL")
    expect(page.locator("#p-holders tbody tr").first.locator("a").first).to_have_attribute("href", "/v/fund/VTI")
    page.goto(str(stack) + "/go?q=FUND%20VTSAX")
    page.wait_for_url("**/v/fund/VTI")
    expect(page.locator(".strip")).to_contain_text("VTI")
    page.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
