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

"""Your Home in a real browser, a real server behind (docs/architecture/ROLE_HOME_SUTRAS.md): ``/home`` is the one Home page. It checks what the page owns:
the Home is found and drawn by the Elements painter (every panel has its buttons), the picker appears only when more than one Home is offered (the stack's
person is an administrator, so several are), the choice is kept and the start Home follows it after a reload, "View as" is offered to the administrator,
a panel can be hidden and brought back, "Arrange my Home" is offered only where the Home allows it and toggles the arrange mode, no sideways scroll on a
phone, and a click event from a figure opens its mnemonic in the terminal. The figures themselves are the engines' and are tested there."""
import pytest

from test_screen_grid_browser import page_in, stack  # noqa: F401 - a stock-data stack with the designer on, and its pages
from test_workbench_browser import browser, wait  # noqa: F401

pytestmark = [pytest.mark.needs_jar, pytest.mark.needs_dmod]


def drawn(pg):
    wait(pg, "document.querySelector('[data-role-home] .dv-view')")


def test_the_home_is_drawn_with_its_buttons(browser, stack):
    pg = page_in(browser, "dark", {"width": 1440, "height": 950})
    pg.goto(f"{stack}/home")
    drawn(pg)
    assert pg.locator("[data-role-home] .dv-btn").count() > 0, "each panel has its own buttons"
    assert pg.evaluate("document.querySelector('[data-role-home]').getAttribute('data-layout')") in ("calm", "cockpit", "dense")
    pg.close()


def test_the_picker_the_choice_view_as_hide_and_arrange(browser, stack):
    pg = page_in(browser, "dark", {"width": 1440, "height": 950})
    pg.goto(f"{stack}/home")
    drawn(pg)
    pick = pg.locator("[data-role-home-pick]")
    assert pick.count() == 1, "an administrator is offered more than one Home: the picker shows"
    with pg.expect_navigation():
        pick.select_option("economist")
    drawn(pg)
    assert pg.locator("[data-role-home]").get_attribute("data-role-home") == "economist", "the start Home follows the choice"
    assert pg.locator("[data-home-viewas]:not([hidden])").count() == 1, "an administrator may view as another Home"
    arrange = pg.locator("[data-role-home-arrange]")
    assert arrange.count() == 1 and arrange.get_attribute("aria-pressed") == "false"
    arrange.click()                      # a panel's pin, move and hide buttons are shown while the person arranges their Home
    assert arrange.get_attribute("aria-pressed") == "true" and pg.evaluate("document.querySelector('[data-role-home]').classList.contains('is-arranging')")
    hide = pg.locator("[data-role-home] .dv-panel button[data-action$='-hide']:visible").first
    count = pg.locator("[data-role-home] .dv-panel").count()
    hide.click()                         # a real click: the button is on top, 44px, whatever the panel
    wait(pg, f"document.querySelectorAll('[data-role-home] .dv-panel').length < {count}")
    assert pg.locator("[data-home-hidden]:not([hidden])").count() == 1, "a hidden panel can be brought back"
    pg.locator("[data-home-hidden] button").first.click()
    wait(pg, f"document.querySelectorAll('[data-role-home] .dv-panel').length >= {count}")
    arrange.click()
    assert arrange.get_attribute("aria-pressed") == "false"
    pg.close()


HOME_DATA = "JSON.parse(document.getElementById('role-home-data').getAttribute('data-home'))"


def _view_as(pg, home):
    """The administrator's View as, through the page's own endpoint (the answer awaited)."""
    return pg.evaluate("""home => fetch('/api/home/state', {method: 'POST', credentials: 'same-origin', headers: {'Content-Type': 'application/json',
        'X-CSRF-Token': (document.querySelector('meta[name="csrf-token"]') || {}).content || ''},
        body: JSON.stringify({action: 'viewas', panel: home, keys: []})}).then(r => r.status)""", home)


def test_a_home_the_address_names_is_shown_whatever_is_viewed_as_and_view_as_still_switches(browser, stack):
    """A module's menu entry and landing link open /home/<id>: that Home, even for an administrator viewing the stack as another one."""
    pg = page_in(browser, "dark", {"width": 1440, "height": 950})
    pg.goto(f"{stack}/home")
    drawn(pg)
    homes = pg.evaluate(f"{HOME_DATA}.homes")
    assert len(homes) >= 2, homes
    viewed, named = homes[0], homes[1]
    assert _view_as(pg, viewed["home"]) == 200
    try:
        pg.goto(f"{stack}/home/{named['home']}")
        drawn(pg)
        assert pg.locator("[data-role-home]").get_attribute("data-role-home") == named["home"], "the Home the address names, not the one viewed as"
        assert pg.locator("[data-home-viewas] [aria-pressed='true']").inner_text().strip() == named["title"], "the pressed button is the Home shown"
        pg.locator("[data-home-viewas] button", has_text=viewed["title"]).first.click()
        wait(pg, f"document.querySelector('[data-role-home]').getAttribute('data-role-home') === '{viewed['home']}'")
        assert pg.evaluate("location.pathname").endswith("/home"), "View as leaves the module's address: /home shows the Home viewed as"
    finally:
        _view_as(pg, "")
        pg.close()


def test_every_view_as_button_shows_its_home(browser, stack):
    """A real click on EVERY button of the View as row (the stack's role Homes and its modules' own Homes, market_data among them): each one shows
    the Home it names, and no refusal is left unsaid (the notice row stays empty)."""
    pg = page_in(browser, "dark", {"width": 1440, "height": 950})
    pg.goto(f"{stack}/home")
    drawn(pg)
    homes = pg.evaluate(f"{HOME_DATA}.homes")
    assert any("_" in h["home"] for h in homes), f"the stack offers a module's own Home (named like its module): {[h['home'] for h in homes]}"
    try:
        for h in homes:
            pg.locator("[data-home-viewas]").get_by_role("button", name=h["title"], exact=True).first.click()
            wait(pg, f"document.querySelector('[data-role-home]').getAttribute('data-role-home') === '{h['home']}' "
                     f"|| !document.querySelector('[data-home-notice]').hidden")
            assert pg.locator("[data-home-notice]").is_hidden(), pg.locator("[data-home-notice]").inner_text()
            assert pg.locator("[data-role-home]").get_attribute("data-role-home") == h["home"], h
    finally:
        _view_as(pg, "")
        pg.close()


def test_a_home_on_a_phone_does_not_scroll_sideways_and_a_figure_click_opens_its_mnemonic(browser, stack):
    pg = page_in(browser, "light", {"width": 390, "height": 800})
    pg.goto(f"{stack}/home")
    drawn(pg)
    assert pg.evaluate("document.documentElement.scrollWidth <= window.innerWidth + 1")
    pg.evaluate("document.querySelector('[data-role-home]').dispatchEvent(new CustomEvent('rachana:event', "
                "{bubbles: true, detail: {name: 'open0', payload: {command: 'CRV'}}}))")
    pg.wait_for_url(lambda u: "/go?q=CRV" in u or "CRV" in u, timeout=5000)   # the mnemonic the figure names, opened through /go
    pg.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
