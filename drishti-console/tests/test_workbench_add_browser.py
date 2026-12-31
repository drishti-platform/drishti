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

"""Adding a panel must be obvious (product owner): a header button on every tab, a chooser of all 20 kinds, the palette's Add from any tab,
Studio addresses opening with the canvas in sight, a grip to drag by, and a way in for an empty design. Fixtures: test_workbench_browser.py's."""
import json

from test_workbench_browser import browser, drag, open_design, page, settle, state, wait  # noqa: F401 - fixtures and helpers
from wb_live import live_console, new_design, post, showcase_json, showcase_sutra  # noqa: F401 - the fixture
import pytest

pytestmark = [pytest.mark.needs_jar, pytest.mark.needs_dmod]

SAMPLE = json.dumps({"tradeId": "T-1", "mtm": 5, "pnlHistory": [{"date": "2026-01-01", "pnl": 1}, {"date": "2026-01-02", "pnl": 3}]})
SUTRA = "rachana: 1.2\nsutra: add\nversion: 1\nmatch: { kind: trade }\ntitle: { id: $.tradeId }\n# first, the facts\npanels:\n  - { id: facts, kind: kv, title: Facts, columns: [ { label: MTM, bind: $.mtm } ] }\n  - { id: note, kind: markdown, title: Note, text: hello }\n"
EMPTY = "rachana: 1.2\nsutra: empty\nversion: 1\nmatch: { kind: trade }\ntitle: { id: $.tradeId }\npanels: []\n"


def settled_selection(page, kind):
    wait(page, "!!document.querySelector('[data-preview] .dd-selected[data-panel]')")
    return page.evaluate("document.querySelector('[data-preview] .dd-selected[data-panel]').dataset.kind") == kind


def test_a_studio_address_opens_with_the_canvas_and_yaml_and_the_header_button_adds_a_draggable_panel(live_console, page):
    page.goto(live_console + "/studio?example=market-charts")
    page.locator("[data-start-go]").click()                                  # a GET only asks; the button starts the design
    wait(page, "window.Drishti && window.Drishti.workbench && window.Drishti.workbench.store.state.id")
    page.locator("[data-preview] [data-panel]").first.wait_for()
    assert "tab=split" in page.url
    assert page.locator("[data-preview]").is_visible() and page.locator("#wbPaneYaml .CodeMirror").is_visible()          # the canvas is in sight
    before = state(page, "yaml")
    comments = [ln for ln in before.splitlines() if ln.lstrip().startswith("#")]
    rev = state(page, "rev")
    page.get_by_role("button", name="Add panel", exact=True).click()
    page.keyboard.type("line")
    page.locator(".wb-menu [role=option]").first.click()                        # the Add list (the palette's entries are options too)
    settle(page, rev)
    assert settled_selection(page, "line")
    new = page.evaluate("document.querySelector('[data-preview] .dd-selected[data-panel]').dataset.panel")
    grip = page.locator(f'[data-preview] [data-panel="{new}"] .wb-grip')
    assert grip.count() == 1 and "Drag to move" in page.locator(f'[data-preview] [data-panel="{new}"] .pnl-h').get_attribute("title")
    ids0 = page.evaluate("window.Drishti.workbench.canvas.ids()")
    first_id = ids0[ids0.index(new) - 1]                                   # the panel just above it (both are in view)
    first = page.locator(f'[data-preview] [data-panel="{first_id}"]')
    first.scroll_into_view_if_needed()
    nb = page.locator(f'[data-preview] [data-panel="{new}"] .pnl-h')
    nb.scroll_into_view_if_needed()
    fb = first.bounding_box()
    rev = state(page, "rev")
    nb = page.locator(f'[data-preview] [data-panel="{new}"] .pnl-h').bounding_box()
    page.mouse.move(nb["x"] + 12, nb["y"] + 8)
    page.mouse.down()
    page.mouse.move(nb["x"] + 20, nb["y"] - 20, steps=4)
    page.mouse.move(fb["x"] + 20, fb["y"] + 30, steps=8)
    page.mouse.up()
    settle(page, rev)
    ids = page.evaluate("window.Drishti.workbench.canvas.ids()")
    assert ids.index(new) < ids.index(first_id)
    assert [ln for ln in state(page, "yaml").splitlines() if ln.lstrip().startswith("#")] == comments        # the comments stay


def test_the_header_button_and_the_palette_add_from_the_yaml_tab(live_console, page):
    open_design(page, live_console, "from yaml", sutra=SUTRA, files={"t.json": SAMPLE})
    page.get_by_role("tab", name="YAML").click()
    assert page.get_by_role("button", name="Add panel", exact=True).is_visible()
    rev = state(page, "rev")
    page.locator("[data-palette] [data-dd-entry='gauge']").click()                 # the palette's entry (drishti-designer's Palette), on the YAML tab
    settle(page, rev)
    assert page.get_by_role("tab", name="Design").get_attribute("aria-selected") == "true"
    assert settled_selection(page, "gauge")
    assert page.locator("[data-preview] .dd-selected").is_visible()
    page.get_by_role("tab", name="YAML").click()
    rev = state(page, "rev")
    page.get_by_role("button", name="Add panel", exact=True).click()
    page.keyboard.type("timeline")
    page.keyboard.press("Enter")                                                    # the keyboard path
    settle(page, rev)
    assert page.get_by_role("tab", name="Design").get_attribute("aria-selected") == "true"
    assert settled_selection(page, "timeline")


def test_the_palette_is_a_filterable_grid_of_all_twenty_one_kinds(live_console, page):
    open_design(page, live_console, "palette", sutra=SUTRA, files={"t.json": SAMPLE})
    assert page.locator("#wbPalette").inner_text() == "Add a panel"
    assert page.locator("[data-palette] [data-dd-entry]").count() == 22               # drishti-designer's Palette
    page.get_by_label("Search panel kinds").fill("candle")
    assert page.locator("[data-palette] [data-dd-entry]").count() == 1


def test_an_empty_design_offers_to_add_the_first_panel(live_console, page):
    made = post(page, live_console + "/build/designs", {"name": "blank", "kind": "trade"})
    post(page, f"{live_console}/build/designs/{made['id']}/files", {"files": [{"name": "t.json", "text": SAMPLE}]})
    page.goto(f"{live_console}/build/d/{made['id']}")
    wait(page, "window.Drishti && window.Drishti.workbench && window.Drishti.workbench.store.state.id")
    button = page.locator("[data-first-panel]")
    button.wait_for()
    rev = state(page, "rev")
    button.click()
    page.keyboard.type("kv")
    page.keyboard.press("Enter")
    settle(page, rev)
    assert settled_selection(page, "kv")
    assert page.locator("[data-first-panel]").count() == 0
    assert "refs" not in page.evaluate("window.Drishti.workbench.canvas.ids()")


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
