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

"""Theme switching in a real browser, signed in: every theme of Elements' ``drishti-themes.json`` is picked from the theme menu on /home and on
a Sutra view page (/v/<kind>/<id>); after a reload the theme stays and ``<html data-theme>`` is that theme. One person, one saved preference:
the pick is saved through the console's settings API (Elements' onThemeSaved hook) and every page shows it."""
import pytest

from core import themes
from test_workbench_browser import browser, wait  # noqa: F401 - fixtures and helpers
from wb_live import lane_rows, lane_stack, worker_cookies

pytestmark = [pytest.mark.needs_jar, pytest.mark.needs_dmod]


@pytest.fixture(scope="module")
def stack(tmp_path_factory):
    return lane_stack(tmp_path_factory)


def _pick(pg, theme):
    pg.evaluate("document.querySelector('.theme-btn').click()")
    pg.evaluate("(t) => document.querySelector('[data-theme-choice=\"' + t + '\"]').click()", theme)
    wait(pg, "document.documentElement.getAttribute('data-theme') === %r" % theme)


def test_every_theme_sticks_on_home_and_on_a_view_page(stack, browser):
    row = lane_rows(stack.server, "CRV", 1)[0]
    view = f"/v/ir-curve/{row.get('CURVE_ID') or row.get('id')}"
    ctx = browser.new_context(viewport={"width": 1400, "height": 900})
    ctx.add_cookies(worker_cookies())
    pg = ctx.new_page()
    seen = []
    try:
        for path in ("/home", view):
            for t in themes.IDS:
                pg.goto(str(stack) + path)
                wait(pg, "document.querySelector('.theme-btn')")
                _pick(pg, t)
                wait(pg, "document.documentElement.getAttribute('data-user-theme') === %r" % t)   # the preference's save is a request of its own: wait until it is kept
                pg.reload()
                wait(pg, "document.querySelector('.theme-btn')")
                seen.append((path, t, pg.evaluate("document.documentElement.getAttribute('data-theme')")))
        bad = [s for s in seen if s[1] != s[2]]
        assert not bad, f"after a reload the theme was not the one picked (path, picked, shown): {bad}"
    finally:
        ctx.close()


def test_buttons_and_search_boxes_are_6px_in_simple_and_pills_in_terminal(stack, browser):
    """--d-radius-control: 6px in simple (and simple-dark), 999px in terminal; a chip keeps the pill (--d-radius-pill) in every theme."""
    ctx = browser.new_context(viewport={"width": 1400, "height": 900})
    ctx.add_cookies(worker_cookies())
    pg = ctx.new_page()
    probe = ("() => { const r = (s) => { const e = document.querySelector(s); return e ? getComputedStyle(e).borderTopLeftRadius : null; };"
             " return {search: r('.help-search'), theme: r('.theme-btn'), chip: r('.hub-chip')}; }")
    try:
        for theme, want in (("simple", "6px"), ("simple-dark", "6px"), ("terminal", "999px")):
            pg.goto(str(stack) + "/help")
            wait(pg, "document.querySelector('.theme-btn')")
            _pick(pg, theme)
            got = pg.evaluate(probe)
            assert got["search"] == want and got["theme"] == want, (theme, got)
            if got["chip"] is not None:
                assert got["chip"] == "999px", (theme, got)
    finally:
        ctx.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
