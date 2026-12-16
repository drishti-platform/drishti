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


"""The desktop top bar fits at every width (the owner's report: a long product name was cut mid-word ("DRISHTI BAN...") at about 1800 px with many icons).
The brand is never clipped or cut mid-word; the tool icons give way first into the More menu (real elements, so keyboard and counts work); the
brand shows its short name (ui.product_short, else the product's first word) only when that is not enough; no top-bar item overlaps another; the
phone's own bar is untouched. Checked on two products (Drishti and Drishti Finance, each a distribution's brand) at 1800, 1280, 1024 and 390 px
and on the narrow desktop widths between. One console per product on the stand-in server (ports 17952 and 17953); skipped when Playwright or its
Chromium is missing."""
from __future__ import annotations

import threading
import time

import pytest

pytest.importorskip("playwright.sync_api", reason="needs Playwright (pip install playwright)")

from conftest import CONSOLE, FakeBackend  # noqa: E402
from scratch_ports import worker_port  # noqa: E402
from test_live_tabs_browser import browser  # noqa: E402,F401 - the shared browser fixture

PORTS = {"all": worker_port(17952), "finance": worker_port(17953)}
WIDTHS = (1800, 1280, 1024)
NARROW = (900, 820, 700)                                   # still the desktop bar (the phone bar starts at 640)


@pytest.fixture(scope="module", params=["all", "finance"])
def site(request):
    import uvicorn

    from core.app import create_app
    from core.config import load_settings

    name = request.param
    app = create_app(load_settings(CONSOLE / "config", [f"--distribution={name}"]))
    app.state.backend = FakeBackend()
    server = uvicorn.Server(uvicorn.Config(app, host="127.0.0.1", port=PORTS[name], log_level="warning", timeout_graceful_shutdown=2))
    thread = threading.Thread(target=server.run, daemon=True)
    thread.start()
    deadline = time.monotonic() + 15
    while not server.started and time.monotonic() < deadline:
        time.sleep(0.05)
    assert server.started, "the console did not start"
    yield name, f"http://127.0.0.1:{PORTS[name]}", app
    server.should_exit = True
    thread.join(10)


def _settle(pg):
    """The page's settled signal (Drishti.settled: nothing changed for 100 ms, fonts in, no request pending): the fit runs on load, on fonts ready, on a resize and on a key."""
    pg.evaluate("window.Drishti.settled({quiet: 100, timeout: 10000})")


def _open(browser, base, width, height=900):  # noqa: F811
    ctx = browser.new_context(viewport={"width": width, "height": height})
    pg = ctx.new_page()
    pg.goto(base + "/t", wait_until="load")
    pg.wait_for_function("window.Drishti && window.Drishti.TopbarFit")
    pg.evaluate("document.fonts.ready")
    _settle(pg)                                # the fit runs on load, on fonts ready and on resize
    return ctx, pg


_ITEMS = """() => {
  const row = document.querySelector('.tbar-row1');
  const vis = e => { const r = e.getBoundingClientRect(); return r.width > 0 && r.height > 0 && getComputedStyle(e).visibility !== 'hidden'; };
  const boxes = [];
  for (const k of row.children) {                         // the bar's direct items; the command line and date row (tbar-find) is one box
    if (!vis(k)) continue;
    const r = k.getBoundingClientRect();
    boxes.push({name: k.className.split(' ')[0], l: r.left, r: r.right, t: r.top, b: r.bottom});
  }
  const tools = [...document.querySelectorAll('[data-tbar-tools] [data-tbar-prio]')];
  const inBar = tools.filter(e => e.parentElement.matches('[data-tbar-tools]') && vis(e)).length;
  const panel = document.querySelector('[data-tbar-panel]');
  const full = document.querySelector('.tbar-full'), short = document.querySelector('.tbar-short');
  const shown = [full, short].find(e => e && vis(e));
  const more = document.querySelector('[data-tbar-more]');
  return {boxes, inBar, moved: panel.querySelectorAll(':scope > [data-tbar-prio]').length, total: tools.length, moreShown: !more.hidden && vis(more),
          shown: shown ? {text: shown.textContent.trim(), cls: shown.className, sw: shown.scrollWidth, cw: shown.clientWidth,
                          ell: getComputedStyle(shown).textOverflow, ov: getComputedStyle(shown).overflow, fs: parseFloat(getComputedStyle(shown).fontSize)} : null,
          hscroll: document.documentElement.scrollWidth - window.innerWidth, rowScroll: row.scrollWidth - row.clientWidth,
          brandRight: document.querySelector('.tbar-brand').getBoundingClientRect().right, vw: window.innerWidth};
}"""


def _shot(pg, name, width, height=300):
    """A picture of the bar when DRISHTI_TOPBAR_SHOTS names a folder (for the owner's review); never in a normal run."""
    import os
    from pathlib import Path
    out = os.environ.get("DRISHTI_TOPBAR_SHOTS")
    if out:
        Path(out).mkdir(parents=True, exist_ok=True)
        pg.screenshot(path=str(Path(out) / f"{name}.png"), clip={"x": 0, "y": 0, "width": width, "height": height})


def _assert_fits(m, width):
    s = m["shown"]
    assert s, "the brand shows no name"
    assert s["sw"] <= s["cw"] + 1, f"{width}: the brand's name is clipped ({s})"
    assert s["ell"] != "ellipsis" or s["ov"] == "visible", f"{width}: the brand's name ends in an ellipsis ({s})"
    assert "…" not in s["text"] and not s["text"].endswith("..."), s
    assert m["hscroll"] <= 1 and m["rowScroll"] <= 1, f"{width}: the bar scrolls sideways ({m['hscroll']}, {m['rowScroll']})"
    boxes = m["boxes"]
    for i, a in enumerate(boxes):                           # on one line, items are left to right and never over each other
        for b in boxes[i + 1:]:
            same_line = a["t"] < b["b"] - 2 and b["t"] < a["b"] - 2
            if same_line:
                assert a["r"] <= b["l"] + 1 or b["r"] <= a["l"] + 1, f"{width}: {a['name']} overlaps {b['name']}"
    assert m["brandRight"] <= m["vw"]


@pytest.mark.parametrize("width", WIDTHS + NARROW)
def test_the_brand_is_never_clipped_and_nothing_overlaps(browser, site, width):  # noqa: F811
    name, base, app = site
    ctx, pg = _open(browser, base, width)
    try:
        m = pg.evaluate(_ITEMS)
        _assert_fits(m, width)
        product = app.state.settings.get("ui.product")
        short = pg.locator(".tbar-short").text_content().strip()
        assert product and short and short == app.state.settings.get("ui.product_short"), (product, short)   # the distribution's own
        assert m["shown"]["text"] in (product, short)
        assert pg.locator(".tbar-brand").get_attribute("title") == product      # the full name is always one hover or screen-reader read away
        if m["shown"]["text"] == short and short != product:    # the short name only after the icons gave way (or in a narrow window)
            assert m["moved"] == m["total"] - m["inBar"]
            assert width <= 900 or m["moved"] >= m["total"] - 1, m
        if width in WIDTHS:
            _shot(pg, f"topbar-{name}-{width}", width)
    finally:
        ctx.close()


def test_the_brand_name_scales_and_stays_whole_at_1800(browser, site):  # noqa: F811
    _, base, app = site
    ctx, pg = _open(browser, base, 1800)
    try:
        m = pg.evaluate(_ITEMS)
        product = app.state.settings.get("ui.product")
        assert m["shown"]["text"] == product, "the full name fits at 1800 px, so it shows whole (never cut to its first letters)"
        big = m["shown"]["fs"]
        pg.set_viewport_size({"width": 1024, "height": 900})
        _settle(pg)
        small = pg.evaluate(_ITEMS)["shown"]
        assert small and (small["text"] != product or small["fs"] < big), "the brand's font scales down (clamp) before the name changes"
    finally:
        ctx.close()


def test_the_more_menu_holds_the_hidden_icons_and_opens_by_keyboard(browser, site):  # noqa: F811
    _, base, _ = site
    ctx, pg = _open(browser, base, 1800)
    try:
        assert pg.evaluate(_ITEMS)["moved"] == 0 and not pg.evaluate(_ITEMS)["moreShown"], "a wide bar keeps every icon in the bar"
        found = None
        for width in (1280, 1100, 1024, 960, 900, 820, 700):        # the widest at which something has moved into More
            pg.set_viewport_size({"width": width, "height": 900})
            _settle(pg)
            m = pg.evaluate(_ITEMS)
            _assert_fits(m, width)
            if m["moved"]:
                found = (width, m)
                break
        assert found, "no width up to the phone's moved an icon into the More menu"
        width, m = found
        assert m["moreShown"] and m["inBar"] + m["moved"] == m["total"], m
        prios = pg.evaluate("[...document.querySelectorAll('[data-tbar-tools] [data-tbar-prio]')].map(e => +e.dataset.tbarPrio).sort((a, b) => a - b)")
        hidden = pg.evaluate("[...document.querySelectorAll('[data-tbar-panel] > [data-tbar-prio]')].map(e => +e.dataset.tbarPrio).sort((a, b) => a - b)")
        assert hidden == prios[:len(hidden)], f"the lowest priorities give way first: moved {hidden} of {prios}"
        user = pg.locator(".tbar-tools .user")
        assert user.count() == 1 and user.is_visible(), "the person's own menu never moves into More"
        btn = pg.locator(".tbar-more-btn")
        btn.focus()
        assert pg.evaluate("document.activeElement.classList.contains('tbar-more-btn')")
        assert btn.get_attribute("aria-expanded") == "false"
        pg.keyboard.press("Enter")
        _settle(pg)
        assert btn.get_attribute("aria-expanded") == "true" and pg.locator("#tbarMorePanel").is_visible()
        rows = pg.evaluate("""() => [...document.querySelectorAll('[data-tbar-panel] > [data-tbar-prio]')].map(e => {
            const c = e.matches('.tool, .theme-btn, .asof-live') ? e : e.querySelector('.tool, .theme-btn, .asof-live');
            const lab = c.querySelector(':scope > .tbar-more-label'), r = lab ? lab.getBoundingClientRect() : null;
            return {words: c.getAttribute('aria-label') || c.getAttribute('title') || '', chip: !!c.querySelector('.srv-name'),
                    icon: !!c.querySelector('i, .ring, .srv-dot'), label: lab ? lab.innerText.trim() : null, shown: !!r && r.width > 0 && r.height > 0};
        })""")
        assert rows and len(rows) == m["moved"], rows
        for r in rows:                                      # each moved item shows its icon AND its name, the words of its title / aria-label
            assert r["icon"] and r["words"], r
            if r["chip"]:
                continue                                    # the server chip's own text is its name
            assert r["shown"] and r["label"] == r["words"], f"a moved item shows no name in the More menu: {r}"
        _shot(pg, f"topbar-more-open-{width}", width)
        pg.keyboard.press("Tab")                            # the menu's first item takes focus: no hover-only path
        assert pg.evaluate("!!document.activeElement.closest('#tbarMorePanel')"), pg.evaluate("document.activeElement.outerHTML.slice(0,120)")
        for _ in range(3):
            assert pg.evaluate("(() => { const r = document.querySelector('#tbarMorePanel').getBoundingClientRect(); return r.left >= 0 && r.right <= window.innerWidth + 1; })()")
        pg.keyboard.press("Escape")
        _settle(pg)
        assert btn.get_attribute("aria-expanded") == "false" and not pg.locator("#tbarMorePanel").is_visible()
        pg.focus(".tbar-more-btn")
        pg.keyboard.press("Space")                          # Space opens it as well
        _settle(pg)
        assert btn.get_attribute("aria-expanded") == "true"
        pg.set_viewport_size({"width": 1800, "height": 900})   # the room returns: every icon is back in the bar
        _settle(pg)
        back = pg.evaluate(_ITEMS)
        assert back["moved"] == 0 and not back["moreShown"], back
        assert pg.evaluate("[...document.querySelectorAll('.tbar-more-label')].every(e => e.getBoundingClientRect().width === 0)"), "the names show only inside the More menu"
    finally:
        ctx.close()


_ORDER = """() => { const t = document.querySelector('[data-tbar-tools]'); const kids = [...t.children];
  return {prio: kids.filter(e => e.hasAttribute('data-tbar-prio')).map(e => e.getAttribute('data-tbar-prio')),
          lastIsPrio: kids[kids.length - 1].hasAttribute('data-tbar-prio'), lastHtml: kids[kids.length - 1].className}; }"""


def test_the_tools_stay_in_front_of_the_persons_menu_in_the_templates_order(browser, site):  # noqa: F811
    """drishti_topbar-fit.js puts the tools back in front of the person's menu (it once appended them after it: the avatar and name stood before the icons)."""
    _, base, _ = site
    ctx, pg = _open(browser, base, 1920)
    try:
        first = pg.evaluate(_ORDER)
        assert first["prio"] and not first["lastIsPrio"], "at 1920 the last child of the tools is the person's menu, not a tool: " + first["lastHtml"]
        for width in (900, 1920):                                # a width that fills More, then the room back
            pg.set_viewport_size({"width": width, "height": 900})
            _settle(pg)
        again = pg.evaluate(_ORDER)
        assert not again["lastIsPrio"], "after narrowing and widening the person's menu is still last: " + again["lastHtml"]
        assert again["prio"] == first["prio"], f"the tools are back in the template's order: {first['prio']} then {again['prio']}"
    finally:
        ctx.close()


def test_the_phone_bar_is_unchanged(browser, site):  # noqa: F811
    _, base, app = site
    ctx = browser.new_context(viewport={"width": 390, "height": 844}, is_mobile=True, has_touch=True)
    pg = ctx.new_page()
    try:
        pg.goto(base + "/t", wait_until="load")
        _settle(pg)
        assert pg.locator(".tbar-phone").is_visible() and not pg.locator(".tbar-row1").is_visible()
        assert pg.locator(".tbp-title").inner_text().strip(), "the phone bar names the product"
        assert pg.evaluate("document.documentElement.scrollWidth <= window.innerWidth + 1")
        box = pg.locator(".tbar-phone").bounding_box()
        assert box["height"] <= 53 and box["x"] >= 0 and box["x"] + box["width"] <= 391, box
        assert not pg.locator("[data-tbar-more]").is_visible()
        _shot(pg, "topbar-phone-390", 390, 120)
    finally:
        ctx.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
