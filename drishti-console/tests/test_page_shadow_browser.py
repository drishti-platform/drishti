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


"""The shadow-render comparison for the entity-view family (i9d lane D1): each page is drawn from its ViewModel the console's Jinja way
(render_harness.console_html: the macros of _macros/view.html, panels.html and terminal/_grid.html) and through the shadow Sutra and the
client renderer, in one browser on the worker's made-up origin (no server), and compared part by part (page_compare.py: title, texts, links,
form controls, actions, states, accessibility outline). The gap sets are exact: each page's measured gaps must equal its listed gaps
(``shadow/gaps/entity-view/<page>.json``); a new gap fails, and so does one that closed.

To measure and list the gaps (first run, and after a painter release):

    DRISHTI_TEST_SHADOW_RECORD=1 pytest drishti-console/tests/test_page_shadow_browser.py

Each test is small and independent and marked ``spread``, as the panel parity suite's. The gap sets are read by the Fable pre-drill
review; the drill is refused while ``page_compare.open_gaps()`` holds a gap the owner has not accepted (test_page_shadow_ratchet.py)."""
import asyncio
import os
import re
from urllib.parse import quote

import pytest

import page_compare as C
import page_shadow as S
import render_harness as H
from browser_harness import Phases, settled

pytest.importorskip("playwright.async_api", reason="needs Playwright (pip install playwright)")
pytestmark = [pytest.mark.browser, pytest.mark.spread]

FAMILY = "entity-view"
WIDTH = 1280
PAGES = S.entity_pages()
#: what the console's screen is given where it draws an entity page: its table tools (behaviours), the connector links of an administrator, the page title as the h1
HOST_OPTIONS = quote('{"behaviours":"console","adminOn":true,"headingLevel":1,"panelLevel":3}')


async def _draw(browsers, url: str, library: bool) -> dict:
    ph = Phases("shadow-library" if library else "shadow-jinja")
    async with browsers.page(WIDTH) as page:
        await page.goto(url)
        if library:
            await page.wait_for_function("() => window.__rendered === true", timeout=20000)
            await H.open_all_async(page)               # the painter's content a click away, opened before the read (as the panel parity suite)
        await settled(page, animations=False)
        out = await page.evaluate(C.EXTRACT_JS, None)
        out["errors"] = list(page.errors)
        out["seen"] = list(page.reqs)
    ph.done()
    return out


def measure(browsers, site, name: str, vm: dict) -> tuple[list[str], list[str]]:
    """(the gaps, the problems) of one page: the Jinja page and the shadow drawn at once."""
    key = re.sub(r"[^A-Za-z0-9_.-]", "_", name)
    shadow_vm = S.SHADOWS[FAMILY](vm)
    site.add_vm(key, shadow_vm)
    site.add_console(f"shadow-{key}", H.console_html(vm, "", True))

    async def both():
        return await asyncio.gather(_draw(browsers, f"{H.ORIGIN}/render-test/console/shadow-{key}.html", False),
                                    _draw(browsers, f"{H.ORIGIN}/render-test/shadowlib.html?case={key}&design=1&theme=inherit&o={HOST_OPTIONS}", True))
    jinja, shadow = browsers.run(both())
    problems = []
    if shadow["overflow"] > 1:
        problems.append(f"sideways scroll: shadow {shadow['overflow']} px")
    if jinja["csp"] or shadow["csp"]:
        problems.append(f"CSP violations: jinja {jinja['csp']}, shadow {shadow['csp']}")
    if shadow["errors"]:
        problems.append(f"shadow errors: {shadow['errors']}")
    off = [u for u in jinja["seen"] + shadow["seen"] if not u.startswith(H.ORIGIN + "/")]
    if off:
        problems.append(f"requests off the console's origin: {off}")
    return C.diff(jinja, shadow), problems


@pytest.mark.parametrize("name", sorted(PAGES))
def test_the_entity_page_gaps_are_exactly_the_listed_ones(browsers, render_site, name):
    gaps, problems = measure(browsers, render_site, name, PAGES[name])
    assert not problems, f"{name}: " + "; ".join(problems)
    page = re.sub(r"[^A-Za-z0-9_.-]", "_", name)
    if os.environ.get("DRISHTI_TEST_SHADOW_RECORD"):
        C.record(FAMILY, page, gaps)
        return
    listed = C.known(FAMILY, page)
    new, closed = sorted(set(gaps) - set(listed)), sorted(set(listed) - set(gaps))
    assert not new and not closed, (f"{name}: new gaps {new}; closed gaps (remove them from shadow/gaps/{FAMILY}/{page}.json) {closed}. "
                                    f"A gap the owner accepts goes to shadow/accepted.json with its date and reason")


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
