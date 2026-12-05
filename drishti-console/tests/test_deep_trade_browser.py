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

"""A deep trade (the production-shaped ENDUR ComSwap: LEGS, each leg's CASH_FLOWS, each floating flow's RESETS) in a real browser
against a real server: a commodity swap with three legs shows them side by side, each with its terms, notional profile, fixings and
cash-flow table; a floating flow opens to its resets while a fixed leg has none; and a phone (390 px) never scrolls sideways. A
source system's trade does not tick (its valuation does, in market-risk), so the live-tick checks live with the valuations' tests.
Skipped when Playwright, Chromium, the built server jar or a JDK is missing (wb_live.py)."""
import json
from pathlib import Path

import pytest

from test_workbench_browser import browser, page, wait  # noqa: F401 - fixtures and helpers
from wb_live import lane_stack


@pytest.fixture(scope="module")
def live_console(tmp_path_factory):
    """The lane's common server (the shared lake holds the trading pack's ENDUR swaps, the deep trades, under the samples' ids) and its console."""
    yield lane_stack(tmp_path_factory)


def samples() -> Path:
    """The trading pack's sample trades, wherever the resolver finds the pack (tools/resolved.py)."""
    from resolved import pack_dir, samples_dir
    return samples_dir("trading") / "trade.jsonl"


def commodity_swap(legs: int) -> dict:
    """A sample ENDUR ComSwap with that many legs (the generator fixes them: see tools/packgen/trades/endur.py)."""
    for line in samples().read_text().splitlines():
        d = json.loads(line)
        if d["SOURCE_SYSTEM"] == "ENDUR" and d["PRODUCT_TYPE"] == "ComSwap" and len(d["LEGS"]) == legs:
            return d
    raise AssertionError(f"no ComSwap sample with {legs} legs")


def open_trade(page, base, trade_id):
    page.goto(f"{base}/v/trade/{trade_id}")
    page.locator("#p-legs .col-box").first.wait_for()
    return page.locator("#p-legs")


def flows(box):
    return box.locator("section[data-part='leg-flows'] table.tbl-tree tbody tr")


def test_a_three_leg_commodity_swap_shows_its_legs_side_by_side_each_with_terms_charts_and_flows(live_console, page):
    deal = commodity_swap(3)
    legs = open_trade(page, live_console, deal["TRADE_ID"])
    boxes = legs.locator(".cols .col-box")
    assert boxes.count() == 3
    for i, leg in enumerate(deal["LEGS"]):
        box = boxes.nth(i)
        title = box.locator("h4").first.inner_text()
        assert title.startswith(f"Leg {leg['LEG_ID']} · "), title
        if leg["INDEX"]["NAME"]:
            assert leg["INDEX"]["NAME"] in title, title
        parts = [box.locator("section.tab-part").nth(k).get_attribute("data-part") for k in range(box.locator("section.tab-part").count())]
        fixed = any(str(r.get("RATE") or "").strip() for f in leg["CASH_FLOWS"] for r in f.get("RESETS") or [])
        # a leg with no fixing (a fixed leg) shows no empty Fixings chart
        assert parts == ["leg-terms", "leg-notional"] + (["leg-fixings"] if fixed else []) + ["leg-flows"], parts
        assert box.locator("section[data-part='leg-terms'] dt", has_text="Pay / receive").count() == 1
        assert flows(box).locator("xpath=self::tr[@data-depth='0']").count() == len(leg["CASH_FLOWS"])
    assert not page.errors


def test_a_four_leg_swap_has_four_legs(live_console, page):
    legs = open_trade(page, live_console, commodity_swap(4)["TRADE_ID"])
    assert legs.locator(".cols .col-box").count() == 4


def test_a_floating_flow_opens_to_its_resets_and_a_fixed_leg_has_none(live_console, page):
    deal = commodity_swap(3)
    legs = open_trade(page, live_console, deal["TRADE_ID"])
    floating = next(i for i, leg in enumerate(deal["LEGS"]) if any(c["RESETS"] for c in leg["CASH_FLOWS"]))
    box = legs.locator(".cols .col-box").nth(floating)
    tree = box.locator("section[data-part='leg-flows'] .dt-tp")                          # the flows drawn by drishti-tree's tree grid
    first = tree.locator(".dg-row[aria-expanded='false']").first
    assert tree.locator(".dg-row[aria-level='2']").count() == 0                            # the resets are shut
    first.locator(".dg-tw").click()
    wait(page, f"document.querySelectorAll('#p-legs .col-box:nth-child({floating + 1}) .dt-tp .dg-row[aria-level=\"2\"]').length >= 1")
    reset = tree.locator(".dg-row[aria-level='2']").first
    assert reset.locator(".dg-cell").nth(0).inner_text().strip()                          # a reset id
    fixed = next(i for i, leg in enumerate(deal["LEGS"]) if leg["LEG_TYPE"] == "FIXED")
    assert legs.locator(".cols .col-box").nth(fixed).locator(".dt-tp .dg-row[aria-expanded]").count() == 0
    assert not page.errors


def test_a_phone_shows_a_deep_trade_without_sideways_scrolling_small_targets_or_clipping(live_console, browser):
    """The page-widths checks (test_page_widths_browser.py) on a deep trade at 390 px, a floating flow opened to its resets."""
    from test_page_widths_browser import AUDIT
    from test_phone_pages_browser import CLIPPED, TARGETS
    ctx = browser.new_context(viewport={"width": 390, "height": 844}, is_mobile=True, has_touch=True)
    page = ctx.new_page()
    problems = []
    try:
        page.goto(f"{live_console}/v/trade/{commodity_swap(3)['TRADE_ID']}")
        page.locator("#p-legs .col-box").first.wait_for()
        tog = page.locator("#p-legs .dt-tp .dg-row[aria-expanded] .dg-tw").first
        tog.scroll_into_view_if_needed()
        tog.tap()
        problems += list(page.evaluate(AUDIT))
        problems += list(page.evaluate(CLIPPED))
    finally:
        ctx.close()
    assert not problems, "\n".join(problems)


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['module', 'module_trading_systems']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
