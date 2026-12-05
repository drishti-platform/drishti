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

"""Build workbench shape extractor, in a real browser: upload by the file picker, a bad file reported without failing the
rest, the tree by keyboard, the filter, a download, and the set surviving a reload.

Runs Chromium through Playwright; skipped when Playwright or its Chromium is not installed (`pip install playwright`
and `playwright install chromium`). The console runs in-process on a free port against the stand-in server."""
import testenv  # noqa: E402 - a missing artefact fails in a drill, skips elsewhere (tools/testenv.py)
import json
import shutil
import tempfile
from pathlib import Path
import socket
import threading
import time

import pytest

from conftest import CONSOLE, FakeBackend

sync_api = pytest.importorskip("playwright.sync_api", reason="needs Playwright (pip install playwright)")


def _free_port() -> int:
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        return s.getsockname()[1]


@pytest.fixture(scope="module")
def console_url():
    import uvicorn

    from core.app import create_app
    from core.config import load_settings

    app = create_app(load_settings(CONSOLE / "config"))
    app.state.backend = FakeBackend()
    port = _free_port()
    server = uvicorn.Server(uvicorn.Config(app, host="127.0.0.1", port=port, log_level="warning", timeout_graceful_shutdown=2))
    thread = threading.Thread(target=server.run, daemon=True)
    thread.start()
    deadline = time.monotonic() + 15
    while not server.started and time.monotonic() < deadline:
        time.sleep(0.05)
    assert server.started, "the console did not start"
    yield f"http://127.0.0.1:{port}"
    server.should_exit = True
    thread.join(10)


@pytest.fixture(scope="module")
def browser():
    with sync_api.sync_playwright() as p:
        try:
            b = p.chromium.launch()
        except Exception as e:  # noqa: BLE001 - no browser installed: skip, do not fail
            testenv.missing(f"needs Playwright's Chromium (playwright install chromium): {str(e).splitlines()[0]}")
        yield b
        b.close()


def test_new_examples_showcase_opens_a_design_page_with_all_21_panels(console_url, browser):
    page = browser.new_page()
    page.goto(console_url + "/build/new#examples")
    page.locator('[data-example="all-panels-showcase"]').click()
    page.wait_for_url("**/build/d/*")
    page.locator("[data-preview] [data-panel]").first.wait_for()
    assert page.locator("[data-preview] [data-panel]").count() == 23
    assert "sutra: all-panels-showcase" in page.evaluate("window.Drishti.workbench.store.state.yaml")
    assert page.locator("[data-sample]").count() == 1 and "all-panels-showcase.json" in page.locator("[data-samples]").inner_text()
    assert "(copy)" in page.locator("h1").inner_text()
    page.close()


def test_new_folder_of_examples_then_auto_design(console_url, browser):
    examples = Path(__file__).resolve().parents[2] / "docs" / "guides" / "examples"
    folder = Path(tempfile.mkdtemp(prefix="drishti-examples-"))           # the top-level examples only: schemas/ holds the
    for f in examples.iterdir():                                          # New pack guide's JSONL, more samples than one design takes
        if f.is_file():
            shutil.copy(f, folder / f.name)
    page = browser.new_page()
    page.goto(console_url + "/build/new")
    page.set_input_files("[data-folder]", str(folder))
    page.locator("[data-status]").get_by_text("files ready").wait_for()
    assert "not .json or .jsonl left out" in page.locator("[data-status]").inner_text()      # the .md and .yaml files
    assert page.locator("[data-file-list] li").count() >= 10
    page.fill("[data-name]", "From the folder")
    page.get_by_role("button", name="Create design").click()                                  # auto-design is the default
    page.wait_for_url("**/build/d/*")
    assert page.locator("[data-sample]").count() >= 10
    assert "sutra: sample-auto" in page.evaluate("window.Drishti.workbench.store.state.yaml")
    page.locator("[data-tree] [role=row][aria-level]").first.wait_for()
    page.locator("[data-preview] .studio-view").wait_for()
    page.locator("[data-next]").click()                                                       # the status bar's sample switcher
    assert page.evaluate("document.querySelector('[data-sample-pos]').textContent.startsWith('sample 2/')")
    assert "From the folder" in page.locator("h1").inner_text()
    page.get_by_role("link", name="My designs").first.click()
    assert "From the folder" in page.locator("[data-designs]").inner_text()
    page.close()


def test_upload_tree_filter_download_and_reload(console_url, browser, tmp_path):
    good = tmp_path / "trade.json"
    good.write_text(json.dumps({"tradeId": "T-1", "book": "rates", "desk": "north"}))
    bad = tmp_path / "broken.json"
    bad.write_text("{oops")
    page = browser.new_page()
    page.goto(console_url + "/build/new")
    page.set_input_files("[data-files]", [str(good), str(bad)])
    page.locator("[data-status]").get_by_text("broken.json is not valid JSON").wait_for()          # named at once; the rest is still sent
    page.locator("[name=start][value=empty]").check()
    page.get_by_role("button", name="Create design").click()
    page.wait_for_url("**/build/d/*")
    items = page.locator("[data-tree] [role=row][aria-level]")                              # drishti-tree's outline: a tree grid
    items.first.wait_for()
    assert items.count() == 3 and page.locator("[data-counts]").inner_text() == "3 paths"
    page.locator("[data-tree] [role=treegrid]").focus()
    page.keyboard.press("ArrowDown")
    page.wait_for_function("() => { const a = document.activeElement.getAttribute('aria-activedescendant'), c = a && document.getElementById(a); "
                           "return !!c && c.textContent.indexOf('book') >= 0; }", timeout=5000)   # the grid draws its focus on the next frame
    page.keyboard.press("Enter")                                                              # a leaf's reason, files and examples
    assert page.locator("[data-tree] .dt-detail:visible").count() == 1
    assert "Path: $.book" in page.locator("[data-tree] .dt-detail").inner_text()
    page.fill("[data-filter]", "tradeid")
    assert page.locator("[data-counts]").inner_text() == "1 of 3 paths match"
    with page.expect_download() as d:
        page.get_by_role("link", name="JSON Schema").click()
    assert json.loads(open(d.value.path()).read())["properties"]["tradeId"] == {"type": "string"}
    url = page.url
    page.reload()                                                                             # kept on the server
    page.locator("[data-tree] [role=row][aria-level]").first.wait_for()
    assert page.url == url and page.locator("[data-tree] [role=row][aria-level]").count() == 3
    page.close()


def test_a_drop_with_too_many_files_is_refused_in_the_page(console_url, browser, tmp_path):
    files = []
    for i in range(51):
        f = tmp_path / f"f{i}.json"
        f.write_text("{}")
        files.append(str(f))
    page = browser.new_page()
    page.goto(console_url + "/build/new")
    page.set_input_files("[data-files]", files)
    page.locator("[data-status]").get_by_text("at most 50").wait_for()
    page.close()


def test_my_designs_renames_duplicates_and_deletes_in_the_page(console_url, browser):
    page = browser.new_page()
    page.goto(console_url + "/build/new")
    page.fill("[data-name]", "Browser design")
    page.locator("[name=start][value=empty]").check()
    page.get_by_role("button", name="Create design").click()
    page.wait_for_url("**/build/d/*")
    page.goto(console_url + "/build")
    row = page.locator("tr[data-name='Browser design']")
    row.get_by_role("button", name="Rename").click()
    page.get_by_label("New name").fill("Renamed in browser")
    page.get_by_role("button", name="Save", exact=True).click()
    row = page.locator("tr[data-name='Renamed in browser']")
    row.wait_for()
    row.get_by_role("button", name="Duplicate").click()
    page.locator("tr[data-name='Renamed in browser copy']").wait_for()
    page.on("dialog", lambda dialog: dialog.accept())
    page.locator("tr[data-name='Renamed in browser copy']").get_by_role("button", name="Delete").click()
    page.locator("tr[data-name='Renamed in browser copy']").wait_for(state="detached")
    assert page.locator("tr[data-name='Renamed in browser']").count() == 1
    page.close()


def test_the_old_shape_page_lands_on_new(console_url, browser):
    page = browser.new_page()
    page.goto(console_url + "/build/shape")
    page.wait_for_url("**/build/new#files")
    assert page.locator("[data-new]").count() == 1
    page.close()


def test_the_help_centres_open_in_the_workbench_link_opens_the_example_as_a_copy(console_url, browser):
    page = browser.new_page()
    page.goto(console_url + "/build/new?example=pnl-explain")
    page.wait_for_url("**/build/d/*")
    page.locator("[data-preview] [data-panel]").first.wait_for()
    assert "(copy)" in page.locator("h1").inner_text() and "sutra: pnl-explain" in page.evaluate("window.Drishti.workbench.store.state.yaml")
    page.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['module', 'module_banking']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
