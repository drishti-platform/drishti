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

"""Admin -> Engines in a real browser (docs/guides/ADMIN_GUIDE.md section 8), over a real server and console, the engines' folder a
temporary one. Stock engines only (the banking engines' copy lives in drishti-banking):

- the Engines tab is the current one; the pivot engine is running;
- the in-memory lake turned on says "restart needed", and turned back off; History and Cluster tabs show; no page error.

``DRISHTI_ENGINES_SHOTS=DIR`` saves the guide's screenshots there (light theme): list.png, review.png, restart.png, history.png.
Skipped when Playwright, Chromium, the built server jar or a JDK is missing."""
import os
from pathlib import Path
from urllib.parse import unquote

import pytest

from test_workbench_browser import browser, wait  # noqa: F401 - fixtures and helpers
from wb_live import _stack

pytestmark = pytest.mark.needs_jar

SHOTS = os.environ.get("DRISHTI_ENGINES_SHOTS")


def shot(pg, name, full=False):
    if SHOTS:
        Path(SHOTS).mkdir(parents=True, exist_ok=True)
        pg.screenshot(path=str(Path(SHOTS) / f"{name}.png"), full_page=full)


@pytest.fixture(scope="module")
def stack(tmp_path_factory):
    engines = tmp_path_factory.mktemp("engines")
    yield from _stack(tmp_path_factory, {"DRISHTI_OFFLINE": "true", "DRISHTI_ENGINES_DIR": str(engines)})


def open_page(browser, stack):
    pg = browser.new_page(viewport={"width": 1560, "height": 1000})
    pg.errors = []
    pg.on("pageerror", lambda e: pg.errors.append(str(e)))
    pg.on("console", lambda m: m.type == "error" and "Content Security Policy" in m.text and pg.errors.append(m.text))
    pg.goto(stack + "/admin/engines")
    wait(pg, "document.querySelectorAll('[data-eng-table] tbody tr').length >= 5")
    if SHOTS:
        pg.evaluate("document.documentElement.setAttribute('data-theme', 'light')")
    return pg


def row(pg, engine):
    return pg.locator(f"[data-eng-table] tr[data-engine='{engine}']")


def apply(pg, reason):
    pg.fill("[data-eng-reason]", reason)
    assert pg.is_enabled("[data-eng-apply]")
    pg.click("[data-eng-apply]")
    wait(pg, "!document.querySelector('[data-eng-done]').hidden || !document.querySelector('[data-eng-error]').hidden")


def test_the_engines_page_stages_reviews_and_applies(browser, stack):
    pg = open_page(browser, stack)
    shot(pg, "list", full=True)
    assert pg.get_attribute(".adm-tabs a[href='/admin/engines']", "aria-current") == "page"
    assert "running" in row(pg, "pivot").inner_text()
    assert pg.is_hidden("[data-eng-panel]")

    # the in-memory lake on waits for a restart
    pg.click("[data-eng-switch='memory-lake']")
    assert pg.is_visible("[data-eng-panel]")
    assert "restart needed" in pg.inner_text("[data-eng-effect]")
    assert not pg.is_enabled("[data-eng-apply]"), "a reason is required"
    shot(pg, "review", full=True)
    apply(pg, "news feed must not touch disk")
    wait(pg, "document.querySelector(\"[data-eng-table] tr[data-engine='memory-lake']\").textContent.indexOf('restart needed') >= 0")
    assert "starts at the next restart" in pg.inner_text("[data-eng-notes]")
    shot(pg, "restart", full=True)

    # back as it was
    pg.click("[data-eng-switch='memory-lake']")
    apply(pg, "back")
    pg.click("[data-eng-tab='history']")
    assert pg.is_hidden("[data-eng-view='server']") and pg.is_visible("[data-eng-history-card]")
    shot(pg, "history", full=True)
    pg.click("[data-eng-tab='cluster']")
    assert pg.is_visible("[data-eng-matrix]") and "Available to people" in pg.inner_text("[data-eng-matrix]")
    assert pg.errors == [], pg.errors


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
