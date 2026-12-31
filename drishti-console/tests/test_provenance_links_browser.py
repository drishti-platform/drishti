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

"""A page's Sutra shows its text at one click (the read-only page, whose button opens the designer; a link from another site to the designer asks first), and it is that Sutra: from the "How this view was built" panel and from About this page's
"Why the page looks like this", against a REAL scratch server with the shipped packs (wb_live.py). The designer's YAML must be the
named Sutra (its name and version), not a blank starter or another Sutra. Skipped when Playwright, Chromium, the jar or a JDK is missing."""
import html
import os
import re
import urllib.parse

import pytest

pytest.importorskip("playwright.sync_api", reason="needs Playwright (pip install playwright)")

from test_live_tabs_browser import browser  # noqa: E402,F401 - the shared browser fixture
from wb_live import BROWSER_WAIT_MS, live_console  # noqa: E402,F401

pytestmark = [pytest.mark.needs_jar, pytest.mark.needs_dmod]

KIND, RECORD = "index-membership", "SP500"          # a stock master/detail page of the market_data pack


def designer_state(page):
    """(the open Design's id, its YAML) once the workbench has drawn it."""
    page.wait_for_function("() => window.Drishti && window.Drishti.workbench && window.Drishti.workbench.store.state.id", timeout=BROWSER_WAIT_MS)
    page.wait_for_function("() => window.Drishti && window.Drishti.workbench && (window.Drishti.workbench.store.state.yaml || '').length > 0", timeout=BROWSER_WAIT_MS)
    return page.evaluate("() => [window.Drishti.workbench.store.state.id, window.Drishti.workbench.store.state.yaml]")


def asked(href):
    """The name and version a /studio?sutra=name@version (or /sutra/view?...) link asks for."""
    return tuple(urllib.parse.parse_qs(urllib.parse.urlparse(href).query)["sutra"][0].split("@"))


def is_that_sutra(yaml_text, name, version):
    """The designer holds the named Sutra: its own name and version lines (a starter or another Sutra has different ones)."""
    return re.search(r"(?m)^sutra:\s*" + re.escape(name) + r"\s*$", yaml_text) and re.search(r"(?m)^version:\s*" + re.escape(version) + r"\s*$", yaml_text)


def test_the_sutra_named_on_a_page_opens_in_the_designer_and_it_is_that_sutra(browser, live_console):
    base = str(live_console)
    ctx = browser.new_context()
    page = ctx.new_page()
    page.set_default_timeout(BROWSER_WAIT_MS)

    # 1. the "How this view was built" panel on a record page: one click shows that Sutra's text; its button opens the designer on it
    page.goto(f"{base}/v/{KIND}/{RECORD}")
    link = page.locator("a[data-prov-sutra]").first
    link.wait_for()
    href, shown = link.get_attribute("href"), link.inner_text()
    source = page.locator("a[data-prov-source]").first.get_attribute("href")
    assert source.startswith("/admin/connectors/") and len(source) > len("/admin/connectors/")
    name, version = asked(href)
    assert shown == f"{name} v{version}"
    assert urllib.parse.urlparse(href).path == "/sutra/view"
    link.click()
    page.locator("[data-sv-design]").click()
    page.wait_for_url(lambda u: "/build/d/" in u, timeout=BROWSER_WAIT_MS)
    first, text = designer_state(page)
    assert is_that_sutra(text, name, version), f"the designer opened something else for {name}@{version}: {text[:300]}"

    # 2. About this page, "Why the page looks like this": the same Sutra, and the same Design (no pile of copies)
    page.goto(f"{base}/v/{KIND}/{RECORD}")
    about = page.request.get(f"{base}/v/{KIND}/{RECORD}/about?generation=0").text()
    m = re.search(r'<a class="mono" data-about-sutra href="([^"]+)"', about)
    assert m, "About this page names no Sutra link"
    href2 = html.unescape(m.group(1))
    assert f"kind={KIND}&id={RECORD}" in href2 and asked(href2) == (name, version)
    assert urllib.parse.urlparse(href2).path == "/sutra/view"
    page.evaluate("h => { location.href = h; }", href2)
    page.locator("[data-sv-design]").click()
    page.wait_for_url(lambda u: "/build/d/" in u, timeout=BROWSER_WAIT_MS)
    again, text2 = designer_state(page)
    assert again == first and is_that_sutra(text2, name, version)
    refs = [x.get("ref") for x in page.request.get(f"{base}/build/designs/{first}").json().get("samples", [])]
    assert {"kind": KIND, "id": RECORD} in refs, refs        # the record the page showed is now the Design's sample

    # 3. the same address typed or opened from another site still asks first, and says what it opens
    page.goto(f"{base}/studio?sutra={urllib.parse.quote(name + '@' + version, safe='')}")
    assert page.locator("h1").inner_text() == f"Open the Sutra {name} v{version} in the designer"
    page.locator("[data-start-go]").click()
    third, text3 = designer_state(page)
    assert third == first and is_that_sutra(text3, name, version)
    ctx.close()


@pytest.mark.parametrize("size", [{"width": 1440, "height": 900}, {"width": 390, "height": 844}], ids=["desktop", "phone-390"])
def test_the_sutra_link_shows_the_formatted_text_then_the_designer(browser, live_console, size):
    """Record view -> the Sutra link of "How this view was built" -> the read-only page: name, version, the record linked back, the Sutra text
    in the formatted block (line numbers, YAML colouring) and Copy; then "Open in the designer" leads to the confirm page (a click on
    another page of the same site would not ask; this button's address is the confirm flow's)."""
    base = str(live_console)
    ctx = browser.new_context(viewport=size)
    page = ctx.new_page()
    page.set_default_timeout(BROWSER_WAIT_MS)
    page.goto(f"{base}/v/{KIND}/{RECORD}")
    link = page.locator("a[data-prov-sutra]").first
    link.wait_for()
    name, version = asked(link.get_attribute("href"))
    link.click()
    page.wait_for_url(lambda u: "/sutra/view" in u, timeout=BROWSER_WAIT_MS)
    assert page.locator("[data-sv-name]").inner_text() == name and page.locator("[data-sv-version]").inner_text() == f"v{version}"
    assert page.locator("[data-sv-record]").get_attribute("href") == f"/v/{KIND}/{RECORD}"
    block = page.locator("[data-sv-code] .CodeMirror")
    block.wait_for()
    shown = block.inner_text()
    assert name in shown and "version" in shown, shown[:300]                      # the Sutra's own top-level keys
    assert page.locator("[data-sv-code] .CodeMirror-linenumber").count() > 3
    assert page.locator("[data-sv-code] [data-readonly], [data-sv-code] .CodeMirror").count() >= 1 and page.locator("[data-sv-code] .cm-keyword, [data-sv-code] .cm-atom, [data-sv-code] .cm-string, [data-sv-code] .cm-meta, [data-sv-code] .cm-property").count() > 0, "no YAML colouring"
    assert page.evaluate("() => document.documentElement.scrollWidth <= window.innerWidth"), "the page overflows sideways"
    assert page.locator("[data-sv-copy]").is_visible() and page.locator("[data-sv-back]").is_visible()
    if os.environ.get("DRISHTI_SV_SHOTS"):                                       # the owner's look: a folder to save the page's picture in
        os.makedirs(os.environ["DRISHTI_SV_SHOTS"], exist_ok=True)
        page.screenshot(path=os.path.join(os.environ["DRISHTI_SV_SHOTS"], "phone.png" if size["width"] < 600 else "desktop.png"))
    page.locator("[data-sv-design]").click()
    page.wait_for_url(lambda u: "/build/d/" in u or "/studio" in u, timeout=BROWSER_WAIT_MS)
    if "/studio" in page.url:                                   # the confirm page: its button starts the design
        page.locator("[data-start-go]").click()
        page.wait_for_url(lambda u: "/build/d/" in u, timeout=BROWSER_WAIT_MS)
    ctx.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
