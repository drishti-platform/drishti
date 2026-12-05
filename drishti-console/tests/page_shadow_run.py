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


"""Drawing and measuring one shadow page for the shadow-render tests (i9d lanes D1 and D3): the Jinja side and the shadow side of a page are drawn
in two pages of one browser on the worker's made-up origin (no server) and read by ``page_compare.EXTRACT_JS``.

- the entity family draws its Jinja side through the console's macros (``render_harness.console_html``);
- every other family draws the page the console's own template drew, recorded by the capture hook (``capture["html"]``), with its scripts
  switched off (a ``script-src 'none'`` policy: the server-drawn part of the page is what a shadow expresses; a page script that fills the
  page is a host kind, not part of the comparison) and read in ``main#main`` (the page's content) or, for the shell family, in everything
  but the main area (the chrome)."""
from __future__ import annotations

import asyncio
import re

import page_compare as C
import render_harness as H
from browser_harness import Phases, settled

WIDTH = 1280
#: the level of a panel's title where the console's own page draws it below its h1 without an h2 (the host's outline, Elements' `panelLevel`): by the shadow's section
PANEL_LEVEL = {"personal": 3, "build": 3}
CSP_META = '<meta http-equiv="Content-Security-Policy" content="script-src \'none\'; object-src \'none\'">'
#: hides the main area (the chrome is what is read) before the read of the shell family's Jinja side
CHROME_ONLY_JS = "() => { const m = document.querySelector('main#main'); if (m) { m.hidden = true; } }"


def key_of(name: str) -> str:
    return re.sub(r"[^A-Za-z0-9_.-]", "_", name)


def recorded_html(capture: dict) -> str:
    """The page as the console drew it, with scripts off."""
    html = capture.get("html") or ""
    return re.sub(r"<head([^>]*)>", lambda m: "<head" + m.group(1) + ">" + CSP_META, html, count=1)


async def draw(browsers, url: str, library: bool, scope: str | None = None, chrome_only: bool = False) -> dict:   # noqa: D401
    ph = Phases("shadow-library" if library else "shadow-jinja")
    async with browsers.page(WIDTH) as page:
        await page.goto(url)
        if library:
            await page.wait_for_function("() => window.__rendered === true", timeout=20000)
            await settled(page, animations=False)      # the lazy parts' panels are drawn before the closed rows are looked for
            await H.open_all_async(page)               # the painter's content a click away, opened before the read (as the panel parity suite)
        await settled(page, animations=False)
        if chrome_only:
            await page.evaluate(CHROME_ONLY_JS)
        out = await page.evaluate(C.EXTRACT_JS, scope)
        out["errors"] = list(page.errors)
        out["seen"] = list(page.reqs)
    ph.done()
    return out


def problems_of(jinja: dict, shadow: dict, scripts_off: bool = False) -> list[str]:
    """What is wrong with a draw (not a gap). A recorded page drawn with its scripts off refuses those scripts by design: that is no problem."""
    problems = []
    if shadow["overflow"] > 1:
        problems.append(f"sideways scroll: shadow {shadow['overflow']} px")
    if shadow["csp"] or (jinja["csp"] and not scripts_off):
        problems.append(f"CSP violations: jinja {jinja['csp']}, shadow {shadow['csp']}")
    if shadow["errors"]:
        problems.append(f"shadow errors: {shadow['errors']}")
    off = [u for u in jinja["seen"] + shadow["seen"] if not u.startswith(H.ORIGIN + "/")]
    if off:
        problems.append(f"requests off the console's origin: {off}")
    return problems


def shadow_page(shadow_vm: dict, chrome_only: bool = False) -> str:
    """The harness page that draws a shadow: the Shell family's chrome page; a real shadow (compiled Sutra) through the Elements painter, inside the Elements ``Shell``
    when the page's section has tabs or a rail (they are drawn there, outside ``main``); else the console's renderer library (the stand-ins not yet replaced)."""
    if chrome_only:
        return "shell"
    if shadow_vm.get("shadowReal"):
        model = shadow_vm.get("shellModel") or {}
        return "shellpage" if (model.get("section_tabs") or model.get("rail") or (shadow_vm.get("shellPage") or {}).get("breadcrumb")) else "paint"      # the Shell draws the strip and the breadcrumb
    return "library"


def measure_capture(browsers, site, capture: dict, shadow_vm: dict, chrome_only: bool = False) -> tuple[list[str], list[str]]:
    """(the gaps, the problems) of one captured page against its shadow ViewModel."""
    key = key_of(capture["template"])
    panel_level = PANEL_LEVEL.get(str(shadow_vm.get("page", {}).get("section") or "").split(".")[0], 0)
    site.add_vm(key, shadow_vm)
    site.add_console(f"capture-{key}", recorded_html(capture))
    html = capture.get("html") or ""
    scope = None if chrome_only else ("main#main" if 'id="main"' in html else "main" if "<main" in html else None)

    async def both():
        return await asyncio.gather(draw(browsers, f"{H.ORIGIN}/render-test/console/capture-{key}.html", False, scope, chrome_only),
                                    draw(browsers, f"{H.ORIGIN}/render-test/{shadow_page(shadow_vm, chrome_only)}.html?case={key}&design=1&theme=inherit&o={{}}&pl={panel_level}", True, None, chrome_only))
    jinja, shadow = browsers.run(both())
    return C.diff(jinja, shadow), problems_of(jinja, shadow, scripts_off=True)
