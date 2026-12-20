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

"""Deleting from the workspace list and designer errors, in Chromium over the real server and console (tests/rupaka_report_stack.py on ports 18934 and 17934,
security on, a small file lake; the reports read the sample model trades-basic).

The workspace list: a checkbox for each item you may delete, Select all, "Delete selected (N)" with one confirmation that lists the titles, a Delete in each row,
a refused item reported as skipped while the others are deleted, a short id and a created time on each row, and the New item form that asks a report for its
dataset and opens the designer on it. The designer: an incomplete visual shows its own "add a field" note while the others still draw and the Check list names
the visual, a text field dropped on a table joins its columns and a field already there is not called a misfit, a report with no dataset asks for one. (Reports
over several datasets went with the version 1 datasets: a report reads one model.)

Skipped when Playwright, Chromium or the built server jar is missing, or a scratch port is in use."""
import testenv  # noqa: E402 - a missing artefact fails in a drill, skips elsewhere (tools/testenv.py)
import os
import re

import pytest
import rupaka_assets as RA

pytest.importorskip("playwright.sync_api", reason="needs Playwright (pip install playwright)")
from playwright.sync_api import expect, sync_playwright  # noqa: E402

import rupaka_report_stack  # noqa: E402
from rupaka_report_helpers import clean, sign_in, signed_in_name  # noqa: E402
from rupaka_report_stack import api  # noqa: E402
from select_helpers import has_option, options

pytestmark = RA.requires_rupaka_pages     # the module's pages are the rupaka console part's (tests/rupaka_assets.py)


def wes():
    """The author on the screen, for the API: the name sign_in uses (this worker's copy on the lane's shared server)."""
    return signed_in_name("wes"), ["bi-writer"]


@pytest.fixture(scope="module")
def stack(tmp_path_factory):
    s = rupaka_report_stack.ReportStack(tmp_path_factory).start()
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


def make(kind, title, body="", workspace="me"):
    s, r = api("POST", f"/bi/workspaces/{workspace}/items", *wes(), {"kind": kind, "title": title, "description": "", "body": body})
    assert s in (200, 201), r
    return r["id"]


def report(name, visuals, extra="", dataset="test-trades-basic"):
    """A report on the model ``dataset`` (every dataset is a table now, read through a model)."""
    return (f"rachana: 1\nreport: {name}\ntitle: {name}\n" + (f"model: {dataset}@1\n" if dataset else "") + extra + "pages:\n  - id: p\n    title: P\n    visuals:\n" + visuals)


def open_designer(page, item):
    page.goto(f"{rupaka_report_stack.CONSOLE_URL}/bi/design/{item}")
    page.wait_for_selector("[data-design-root][data-ready=yes]", timeout=30000)


# ---- the workspace list: delete ---------------------------------------------------------------------------------------------------

def test_the_workspace_list_deletes_many_with_one_confirmation_and_reports_the_refused(stack, browser):
    ids = [make("report", "Twin report", report(f"twin-{i}", "")) for i in range(2)]                 # two items with one title: told apart by the short id
    keep = make("report", "Delete me too", report("delete-me-too", ""))
    page = sign_in(browser, "wes", "/bi/w/me")
    page.wait_for_selector("[data-items] tbody tr")
    rows = page.locator("[data-items] tbody tr")
    expect(page.locator("[data-delete-selected]")).to_have_text("Delete selected (0)")
    expect(page.locator("[data-delete-selected]")).to_be_disabled()
    twin = page.locator("[data-items] tbody tr", has_text="Twin report")
    assert twin.count() == 2
    short = [twin.nth(i).locator(".bi-shortid").inner_text() for i in range(2)]
    assert short[0] != short[1] and all(len(x) >= 6 for x in short)                                     # a short id and a created time on each row
    assert re.search(r"\d{4}-\d\d-\d\d \d\d:\d\d", twin.nth(0).inner_text())
    assert page.locator("[data-pick]").count() == rows.count()                                           # wes may delete everything in his own workspace
    # Select all, then un-tick one: the button counts the rest and one confirmation lists their titles
    page.check("[data-select-all]")
    expect(page.locator("[data-delete-selected]")).to_have_text(f"Delete selected ({rows.count()})")
    for pick in page.locator("[data-pick]").all():
        if pick.get_attribute("data-pick") not in ids + [keep]:
            pick.uncheck()
    expect(page.locator("[data-delete-selected]")).to_have_text("Delete selected (3)")
    refused = ids[1]
    page.route(f"**/bi/api/items/{refused}", lambda route: route.fulfill(status=409, content_type="application/json", body='{"code":"DRS-9004","detail":"other items depend on this one"}')
               if route.request.method == "DELETE" else route.continue_())
    page.click("[data-delete-selected]")
    expect(page.locator("[data-confirm]")).to_be_visible()
    listed = page.locator("[data-confirm-list] li").all_inner_texts()
    assert len(listed) == 3 and sum("Twin report" in x for x in listed) == 2 and any("Delete me too" in x for x in listed)
    page.click("[data-confirm-yes]")
    page.wait_for_function("() => /Skipped/.test(document.querySelector('[data-msg]').textContent)")
    msg = page.inner_text("[data-msg]")
    assert "Deleted 2 items" in msg and "other items depend on this one" in msg
    assert page.locator(f'[data-items] tbody tr[data-id="{refused}"]').count() == 1                     # the refused one is still listed
    expect(page.locator(f'[data-items] tbody tr[data-id="{ids[0]}"]')).to_have_count(0)                   # the list reloads
    # a Delete in the row: the same confirmation, for that one item
    page.unroute(f"**/bi/api/items/{refused}")
    page.click(f'[data-row-delete="{refused}"]')
    expect(page.locator("[data-confirm-list] li")).to_have_count(1)
    page.click("[data-confirm-yes]")
    page.wait_for_function("() => /Deleted 1 item/.test(document.querySelector('[data-msg]').textContent)")
    expect(page.locator(f'[data-items] tbody tr[data-id="{refused}"]')).to_have_count(0)
    clean(page)


def test_the_delete_controls_are_finger_sized_on_a_phone(stack, browser):
    make("report", "Phone item", report("phone-item", ""))
    page = sign_in(browser, "wes", "/bi/w/me", viewport={"width": 390, "height": 800}, has_touch=True, is_mobile=True)
    page.wait_for_selector("[data-items] tbody tr [data-pick]")
    for sel in ("[data-pick]", "[data-row-delete]", "[data-delete-selected]", "[data-select-all]"):
        box = page.locator(sel).first.bounding_box()
        assert box["height"] >= 43.5 and box["width"] >= 43.5 or sel == "[data-delete-selected]" and box["height"] >= 43.5, (sel, box)


def test_a_new_report_from_the_workspace_asks_for_its_dataset_and_a_new_title_is_distinct(stack, browser):
    page = sign_in(browser, "wes", "/bi/w/me")
    page.wait_for_selector("[data-new-item]")
    expect(page.locator("[data-dataset-row]").first).to_be_visible()                                          # report is the first kind: it needs a dataset
    page.click("[data-create]")
    assert "Choose a main dataset" in page.inner_text("[data-msg]")
    page.wait_for_function(has_option("[data-new-dataset]", ">1"))
    page.select_option("[data-new-dataset]", next(o["value"] for o in options(page, "[data-new-dataset]") if o["value"] and not o["disabled"]))      # a greyed one cannot be chosen
    page.click("[data-create]")                                                                         # the title is empty
    page.wait_for_url("**/bi/design/**")
    page.wait_for_selector("[data-design-root][data-ready=yes]")
    assert re.fullmatch(r"Report \d{4}-\d\d-\d\d \d\d:\d\d", page.inner_text("[data-title]")), page.inner_text("[data-title]")
    page.goto(rupaka_report_stack.CONSOLE_URL + "/bi/w/me")                                                                 # a board is a report with board pages (2.4.0), a notebook goes to Analyse
    page.select_option("[data-new-item] [name=kind]", "board")
    assert "report designer" in page.inner_text("[data-kind-hint]")
    page.click("[data-create]")
    page.wait_for_url(re.compile(r"/bi/design/(?!board/)[^/?]+$"))
    page.wait_for_selector("[data-design-root][data-ready=yes]", timeout=30000)
    item = page.evaluate("(id) => window.Drishti.bi.api('GET', '/items/' + id)", page.url.rsplit("/", 1)[1])
    assert item["kind"] == "report" and "layout: board" in item["body"], item
    page.goto(rupaka_report_stack.CONSOLE_URL + "/bi/w/me")
    page.select_option("[data-new-item] [name=kind]", "notebook")
    page.click("[data-create]")
    page.wait_for_url("**/bi/notebook**")
    clean(page)


def test_a_report_with_no_dataset_asks_for_one_in_the_designer(stack, browser):
    item = make("report", "No dataset yet", report("no-dataset", "", dataset=""))
    page = sign_in(browser, "wes", "/bi/w/me")
    page.goto(f"{rupaka_report_stack.CONSOLE_URL}/bi/design/{item}")
    page.wait_for_selector("[data-choose-dataset]")
    page.select_option("[data-pick-dataset]", index=1)
    page.click("[data-pick-dataset-go]")
    page.wait_for_selector("[data-design-root][data-ready=yes]", timeout=30000)
    expect(page.locator("[data-status]")).to_have_text("Unsaved changes")                                # the picked dataset is in the draft, not yet saved
    assert page.locator("[data-fields-tree] [data-table]").count() > 0                                # the dataset's fields are listed: there is something to draw
    clean(page)


# ---- the designer: one incomplete visual, a text field in a table ----------------------------------------------------------------------

def test_an_incomplete_visual_does_not_blank_the_others_and_the_check_names_it(stack, browser):
    visuals = ("      - { id: trades, type: card, wells: { values: [Trades] }, at: { x: 0, y: 0, w: 3, h: 2 } }\n"
               "      - { id: empty-bar, type: bar, title: Empty bar, wells: {}, at: { x: 3, y: 0, w: 4, h: 3 } }\n"
               "      - { id: desks, type: table, wells: { columns: [trade.DESK] }, at: { x: 0, y: 3, w: 6, h: 4 } }\n")
    item = make("report", "One incomplete", report("one-incomplete", visuals))
    page = sign_in(browser, "wes", "/bi/w/me")
    open_designer(page, item)
    page.wait_for_function("() => document.querySelector('[data-visual=\"trades\"] :is(.bi-card-value, .dv-metric-value)')", timeout=30000)      # the valid card still draws
    page.wait_for_function("() => document.querySelectorAll('[data-visual=\"desks\"] :is(.dg-row, table.dv-tbl tbody tr)').length > 0", timeout=30000)
    assert "Add a" in page.inner_text('[data-visual="empty-bar"]')                                       # its own placeholder, naming what to drop
    assert "axis" in page.inner_text('[data-visual="empty-bar"]') or "values" in page.inner_text('[data-visual="empty-bar"]')
    page.click("[data-check]")
    page.wait_for_selector("[data-check-list] li")
    text = page.inner_text("[data-check-list]")
    assert "empty-bar" in text and "number 2 on page" in text                                            # the banner names the visual: id and position
    clean(page)


def test_a_text_field_dropped_on_a_table_joins_its_columns_and_says_where_when_it_cannot(stack, browser):
    visuals = "      - { id: books, type: table, wells: { columns: [trade.PORTFOLIO] }, at: { x: 0, y: 0, w: 4, h: 4 } }\n"
    item = make("report", "Drop a text field", report("drop-text", visuals))
    page = sign_in(browser, "wes", "/bi/w/me")
    open_designer(page, item)
    page.wait_for_selector('[data-visual="books"]')
    page.drag_and_drop('[data-field="trade.DESK"]', '[data-visual="books"]')
    page.click('[data-visual="books"] .bi-dhandle')
    page.wait_for_selector('[data-well="columns"] [data-item="trade.DESK"]')                             # the text field is a column of the table
    assert "does not fit" not in page.inner_text("[data-msg]")
    page.drag_and_drop('[data-field="trade.DESK"]', '[data-visual="books"]')                              # again: already there, which is not a misfit
    page.wait_for_function("() => /already in/.test(document.querySelector('[data-msg]').textContent)")
    n = page.locator(".bi-dvis").count()
    page.drag_and_drop('[data-field="trade.CURRENCY"]', "[data-canvas-grid]", target_position={"x": 560, "y": 40})      # between visuals: a suggested visual
    page.wait_for_function(f"() => document.querySelectorAll('.bi-dvis').length === {n + 1}")
    clean(page)


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
