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

"""Rupaka phase 1 in Chromium, over the real server and console (tests/rupaka_stack.py: ports 18983 and 17983, security on, five users): the RUPAKA keyword and
its type-ahead, the BI menu (shown to people with the bi power only), the home, the catalogue (search, filters, sort, audience), a workspace created and
shared from the page, publishing with review, the keys, a phone (390 px, finger-sized), both themes, and no policy violation anywhere.

Skipped when Playwright, Chromium or the built server jar is missing, or a scratch port is in use. Never run with pytest -n (the ports are fixed)."""
import testenv  # noqa: E402 - a missing artefact fails in a drill, skips elsewhere (tools/testenv.py)
import re
import pytest

pytest.importorskip("playwright.sync_api", reason="needs Playwright (pip install playwright)")
from playwright.sync_api import expect, sync_playwright  # noqa: E402

import rupaka_stack  # noqa: E402
import rupaka_assets as RA  # noqa: E402
from rupaka_stack import CONSOLE_URL, PASSWORD  # noqa: E402

pytestmark = RA.requires_rupaka_pages  # the BI product's pages are the rupaka console part's: deselected where it is not served (tests/rupaka_assets.py)


@pytest.fixture(scope="module")
def stack(tmp_path_factory):
    for port in (rupaka_stack.SERVER_PORT, rupaka_stack.CONSOLE_PORT):
        if rupaka_stack.listening(port):
            pytest.skip(f"port {port} is in use: stop whatever listens there")
    try:
        s = rupaka_stack.Stack(tmp_path_factory.mktemp("bi")).start()
    except FileNotFoundError as e:
        pytest.skip(str(e))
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


VIOLATIONS = "window.__csp = []; document.addEventListener('securitypolicyviolation', e => window.__csp.push(e.violatedDirective + ' ' + e.blockedURI + ' at ' + e.sourceFile + ':' + e.lineNumber + ' ' + (e.sample || '')));"


def sign_in(browser, user, **ctx):
    context = browser.new_context(**{"viewport": {"width": 1400, "height": 900}, **ctx})
    context.add_init_script(VIOLATIONS)
    page = context.new_page()
    errors = []
    page.on("pageerror", lambda e: errors.append(str(e)))
    page.goto(CONSOLE_URL + "/login?next=/bi/catalogue")
    page.fill("#lu", user)
    page.fill("#lp", PASSWORD)
    page.click("button[type=submit]")
    page.wait_for_url("**/bi/catalogue*")
    page.errors = errors
    return page


def clean(page):
    assert page.evaluate("window.__csp") == [], "a policy violation"
    assert page.errors == [], page.errors


def test_the_keyword_opens_home_catalogue_and_my_workspace_in_any_case(stack, browser):
    page = sign_in(browser, "cat")
    page.goto(CONSOLE_URL + "/t")
    for typed, path in (("rupaka", "/build"), ("RUPAKA CATALOGUE", "/bi/catalogue"), ("Rupaka workspace", "/bi/w/"), ("RUPAKA <GO>", "/build")):
        page.goto(CONSOLE_URL + "/t")
        page.fill("#cmdInput", typed)
        page.press("#cmdInput", "Enter")
        page.wait_for_url(f"**{path}*")
    page.goto(CONSOLE_URL + "/t")
    page.fill("#cmdInput", "rupaka Desk P&L")                     # a report by its title
    page.press("#cmdInput", "Enter")
    page.wait_for_url(re.compile(r".*/bi/r/[^/]+"))                      # a report opens in the viewer (phase 3)
    expect(page.locator("h1").first).to_contain_text("Desk P&L")
    clean(page)


def test_type_ahead_offers_the_keyword_and_the_reports_you_may_open(stack, browser):
    page = sign_in(browser, "cat")
    page.goto(CONSOLE_URL + "/t")
    page.fill("#cmdInput", "rupa")
    expect(page.locator("#cmdList li").first).to_contain_text("Rupaka")
    page.fill("#cmdInput", "RUPAKA ")
    expect(page.locator("#cmdList")).to_contain_text("Catalogue")
    page.fill("#cmdInput", "rupaka exp")
    expect(page.locator("#cmdList")).to_contain_text("Counterparty exposure")
    clean(page)


def test_the_bi_menu_is_shown_to_people_with_the_power_only(stack, browser):
    cat = sign_in(browser, "cat")
    cat.goto(CONSOLE_URL + "/t")
    assert cat.locator('.tbar-menus a[href="/bi/catalogue"]').count() == 1 and cat.locator('.tbar-menus a[href="/admin/bi"]').count() == 0
    cat.locator(".tbar-menu-btn", has_text="Create").first.click()
    expect(cat.locator('a[href="/bi/w/me"]:visible').first).to_be_visible()
    ctx = browser.new_context()
    page = ctx.new_page()
    page.goto(CONSOLE_URL + "/login?next=/t")
    page.fill("#lu", "nobi")
    page.fill("#lp", PASSWORD)
    page.click("button[type=submit]")
    page.wait_for_url(lambda u: "/login" not in u)                 # sign-in lands on /home now
    assert page.locator('.tbar-menus a[href="/bi/catalogue"]').count() == 0
    assert page.goto(CONSOLE_URL + "/bi/catalogue").status == 403
    expect(page.locator("body")).to_contain_text("needs the bi power")
    page.goto(CONSOLE_URL + "/t")
    page.fill("#cmdInput", "RUPAKA")
    page.press("#cmdInput", "Enter")
    page.wait_for_url("**/t?error=*")
    expect(page.locator("body")).to_contain_text("not available to you")
    sign_in(browser, "sue").goto(CONSOLE_URL + "/t")


def test_for_you_on_the_build_home_shows_certified_recent_favourites_and_shared(stack, browser):
    """BI Studio's own home is the Build home's For you strip: what is certified for the person, shared with them, opened lately and
    starred; the star there adds and removes a favourite, and a title opens its item."""
    page = sign_in(browser, "cat")
    page.goto(CONSOLE_URL + "/bi")
    page.wait_for_url("**/build")
    strip = page.locator("[data-for-you]")
    expect(strip).to_be_visible()
    certified = strip.locator('[data-fy="certified"] [data-fy-item]')
    expect(certified).to_have_count(1)
    expect(certified.first).to_contain_text("Desk P&L")
    expect(strip.locator('[data-fy="shared"] [data-fy-item]').first).to_be_visible()          # cat is a viewer of Rates Desk
    certified.first.locator("[data-fy-star]").click()                                        # star it from the strip
    expect(strip.locator('[data-fy="favourites"] [data-fy-item]')).to_have_count(1)
    expect(strip.locator("[data-fy-msg]")).to_contain_text("Added to your favourites")
    strip.locator('[data-fy="favourites"] [data-fy-star]').first.click()                     # and un-star it
    expect(strip.locator('[data-fy="favourites"] [data-fy-item]')).to_have_count(0)
    expect(strip.locator('[data-fy="favourites"] [data-fy-empty]')).to_be_visible()
    strip.locator('[data-fy="certified"] [data-fy-item] a').first.click()
    page.wait_for_url("**/bi/i/*")
    page.goto(CONSOLE_URL + "/build")
    expect(strip.locator('[data-fy="recent"] [data-fy-item]').first).to_contain_text("Desk P&L")   # opened lately
    clean(page)


def test_the_old_bi_home_is_the_build_home_and_an_item_still_stars(stack, browser):
    """BI Studio's own home is folded into the one Build home: /bi opens /build. A certified item is first in the catalogue and its
    page still stars it."""
    page = sign_in(browser, "cat")
    page.goto(CONSOLE_URL + "/bi")
    page.wait_for_url("**/build")
    page.goto(CONSOLE_URL + "/bi/catalogue?kind=all")
    first = page.locator(".bi-card").first
    expect(first).to_contain_text("Desk P&L")
    expect(first).to_contain_text("certified")
    first.locator("a").first.click()
    page.wait_for_url("**/bi/i/*")
    expect(page.locator("[data-meta]")).to_contain_text("owner")                      # the item has loaded: its buttons are wired
    page.click("[data-favourite]")
    expect(page.locator("[data-favourite]")).to_have_attribute("aria-pressed", "true")
    page.click("[data-favourite]")
    expect(page.locator("[data-favourite]")).to_have_attribute("aria-pressed", "false")
    clean(page)


def test_the_catalogue_shows_only_what_the_audience_allows_and_searches_filters_sorts(stack, browser):
    cat = sign_in(browser, "cat")
    cat.goto(CONSOLE_URL + "/bi/catalogue?kind=all")                                  # the All tab: every kind, grouped (reports first)
    titles = lambda p: p.locator(".bi-card h3").all_inner_texts()                      # noqa: E731
    expect(cat.locator(".bi-card").first).to_contain_text("Desk P&L")                  # certified first
    got = titles(cat)
    assert "Desk P&L" in got and "Counterparty exposure" in got and "Liquidity daily" in got and "Trades (shipped)" in got
    assert "Trades dataset" not in got                                                 # a draft: its workspace only
    assert "Risk ladder" in got                                                        # cat is a member of the workspace, which sees every published item
    cat.fill("input[data-search]", "exposure")
    expect(cat.locator(".bi-card")).to_have_count(1)
    expect(cat.locator("[data-count]")).to_have_text("1 item")
    assert "q=exposure" in cat.url
    cat.fill("input[data-search]", "")
    cat.click('[data-cat-tab="datasets"]')                                             # the kind is a tab since the catalogue split by kind
    expect(cat.locator('[data-cat-panel]')).to_have_attribute("data-cat-shown", "datasets")
    expect(cat.locator(".bi-card h3").filter(has_text="Trades (shipped)")).to_have_count(1)
    assert "Desk P&L" not in titles(cat) and "kind=datasets" in cat.url
    cat.click('[data-cat-tab="all"]')
    cat.select_option('[name="endorsement"]', "certified")
    expect(cat.locator(".bi-card")).to_have_count(1)
    cat.click("[data-clear]")                                                          # every field by its name: a <drishti-select> is the form's field, no hidden input
    expect(cat.locator(".bi-card").filter(has_text="Counterparty exposure")).to_have_count(1)
    assert cat.input_value('[name="endorsement"]') == "" and cat.input_value('[name="sort"]') == "use" and "endorsement=" not in cat.url
    cat.click('[data-cat-tab="reports"]')
    expect(cat.locator('[data-cat-panel]')).to_have_attribute("data-cat-shown", "reports")
    expect(cat.locator(".bi-card")).to_have_count(5)                                   # Clear left no filter behind: every report again
    cat.select_option('[name="sort"]', "title")
    expect(cat.locator(".bi-card h3")).to_have_text(["Desk P&L", "Liquidity daily", "Region economics", "Risk ladder", "World economics"])   # by title (the exposure board is under Boards; the region and world economics reports are shipped by external_data, A1 S5)
    cat.fill("input[data-search]", "zzzz-nothing")
    expect(cat.locator("[data-empty]")).to_be_visible()
    # sue is a steward outside the workspace: she sees only what its audience names her in
    sue = sign_in(browser, "sue")
    sue.goto(CONSOLE_URL + "/bi/catalogue?kind=all")
    expect(sue.locator(".bi-card").first).to_be_visible()
    names = titles(sue)
    assert "Desk P&L" in names and "Risk ladder" in names and "Counterparty exposure" not in names
    clean(cat)


def new_item(page, workspace="credit-desk"):
    """Adds an item the way the form used to (an empty notebook: the form now sends a report to the designer for a dataset first), then opens its page."""
    title = page.input_value('[data-new-item] [name="title"]')
    status, made = rupaka_stack.call("POST", f"/bi/workspaces/{workspace}/items", "ann", ["bi-writer"], {"kind": "notebook", "title": title, "description": ""})
    assert status in (200, 201), made
    page.goto(CONSOLE_URL + "/bi/i/" + made["id"])


def test_a_workspace_is_created_and_shared_from_the_page(stack, browser):
    ann = sign_in(browser, "ann")
    ann.goto(CONSOLE_URL + "/bi/workspaces")
    expect(ann.locator("[data-new-workspace]")).to_be_visible()
    ann.fill('[data-new-workspace] [name="name"]', "Credit Desk")
    ann.fill('[data-new-workspace] [name="description"]', "Counterparty credit")
    ann.click('[data-new-workspace] button[type="submit"]')
    expect(ann.locator('[data-ws="credit-desk"]')).to_be_visible()
    expect(ann.locator("[data-ws-next-link]")).to_have_attribute("href", "/bi/w/credit-desk?tab=members")      # the next step: share it (BIR-14)
    ann.click("[data-ws-next-link]")
    expect(ann.locator("[data-ws-name]")).to_have_text("Credit Desk")
    expect(ann.locator('[data-ws-tab="members"]')).to_have_attribute("aria-selected", "true")
    ann.fill('[data-add-member] [name="user"]', "cat")
    ann.select_option('[data-add-member] [name="role"]', "viewer")
    ann.click('[data-add-member] button[type="submit"]')
    expect(ann.locator('[data-members] tr[data-user="cat"]')).to_contain_text("viewer")
    ann.click('[data-ws-tab="items"]')
    expect(ann.locator("[data-share-hint]")).to_be_hidden()                              # cat is in it now: no "only you" line
    ann.fill('[data-new-item] [name="title"]', "Exposure by name")
    new_item(ann)
    expect(ann.locator("[data-title]")).to_have_text("Exposure by name")
    ann.click('[data-actions] button:text-is("Publish")')
    expect(ann.locator("[data-meta]")).to_contain_text("published v1")
    cat = sign_in(browser, "cat")
    cat.goto(CONSOLE_URL + "/bi/workspaces")
    expect(cat.locator('[data-ws="credit-desk"]')).to_contain_text("viewer")
    cat.goto(CONSOLE_URL + "/bi/w/credit-desk")
    expect(cat.locator("[data-new-item]")).to_be_hidden()
    cat.click('[data-ws-tab="members"]')
    expect(cat.locator('[data-members] tr[data-user="ann"]')).to_be_visible()               # a viewer sees who is in it, and cannot add anyone
    expect(cat.locator("[data-add-member]")).to_be_hidden()
    assert cat.goto(CONSOLE_URL + "/bi/api/workspaces/credit-desk").status == 200          # members read the workspace through the page's JSON, the server decides
    clean(ann)


def test_review_before_publish_needs_a_second_person(stack, browser):
    # its own shared workspace, made here: the test must not depend on the one test_a_workspace_is_created_and_shared_from_the_page makes (a
    # pytest-xdist run that hands out tests, not files, puts the two on different workers with different servers; ann then had no Credit Desk)
    status, ws = rupaka_stack.call("POST", "/bi/workspaces", "ann", ["bi-writer"], {"name": "Review Desk", "description": "review before publishing"})
    assert status in (200, 201), ws
    desk = ws["id"]
    ann = sign_in(browser, "ann")
    ann.goto(CONSOLE_URL + f"/bi/w/{desk}?tab=members")                                  # the settings sit on the Members tab (BIR-14)
    ann.check("[data-review]")
    expect(ann.locator("[data-msg]")).to_contain_text("Review before publishing is on")
    ann.click('[data-ws-tab="items"]')
    ann.fill('[data-new-item] [name="title"]', "Limits report")
    new_item(ann, desk)
    expect(ann.locator('[data-actions] button:has-text("Publish")')).to_have_count(0)
    ann.fill(".bi-note", "please check the limits")
    ann.click("text=Propose for review")
    expect(ann.locator("[data-badges]")).to_contain_text("proposed")
    url = ann.url
    expect(ann.locator('[data-actions] button:has-text("Approve")')).to_have_count(0)
    bob_ws = sign_in(browser, "ann")                                                      # bob must be a member to approve
    bob_ws.goto(CONSOLE_URL + f"/bi/w/{desk}")
    bob_ws.click('[data-ws-tab="members"]')
    bob_ws.fill('[data-add-member] [name="user"]', "bob")
    bob_ws.select_option('[data-add-member] [name="role"]', "member")
    bob_ws.click('[data-add-member] button[type="submit"]')
    expect(bob_ws.locator('[data-members] tr[data-user="bob"]')).to_be_visible()
    bob = sign_in(browser, "bob")
    bob.goto(url)
    bob.click('text=Decide in Approvals')                                                 # decided in the one Approvals queue
    bob.locator("[data-ap-item]:not([hidden])").wait_for()
    bob.get_by_role("button", name="Approve", exact=True).click()
    expect(bob.locator("[data-ap-said]")).to_have_text("Approved.")
    bob.goto(url)
    expect(bob.locator("[data-meta]")).to_contain_text("published v1")
    clean(bob)


def test_the_keys_work_and_the_help_opens(stack, browser):
    page = sign_in(browser, "cat")
    keys_ready = "() => !!(window.Drishti.keys && window.Drishti.keys.list().some((k) => k.id === 'bi.search'))"
    page.wait_for_function(keys_ready)
    page.keyboard.press("g")
    page.keyboard.press("c")
    page.wait_for_url(lambda u: "/login" not in u and "/bi/catalogue" in u)
    page.wait_for_load_state()
    page.wait_for_function(keys_ready)                                                    # g c opened the catalogue again: its keys are there
    page.keyboard.press("/")
    expect(page.locator("input[data-search]")).to_be_focused()
    page.keyboard.press("Escape")
    page.click("body", position={"x": 5, "y": 300})
    page.keyboard.press("g")
    page.keyboard.press("w")
    page.wait_for_url("**/bi/w/me")
    page.keyboard.press("?")                                                              # the one keymap's list: BI's keys with the rest
    overlay = page.locator("[data-keys-overlay]")
    expect(overlay).to_be_visible()
    expect(overlay.locator('[data-key-id="bi.go"]')).to_contain_text("g, then h c w r")
    expect(overlay.locator('[data-key-id="bi.search"]')).to_be_visible()
    page.keyboard.press("Escape")
    expect(overlay).to_be_hidden()
    page.click(".bi-rail-keys")                                                           # the rail's Keys button opens the same list
    expect(overlay).to_be_visible()
    page.keyboard.press("Escape")
    page.keyboard.press("/")                                                              # off the catalogue: goes there, search focused
    page.wait_for_url("**/bi/catalogue?focus=1")
    expect(page.locator("input[data-search]")).to_be_focused()
    page.click("body", position={"x": 5, "y": 300})
    page.keyboard.press("g")
    page.keyboard.press("h")
    page.wait_for_url("**/build")                                                         # g h: the Build home (BI's own home is folded into it)
    clean(page)


# What sticks out past the right edge of the screen (named in a failure, to say where to look).
WIDE = """() => [...document.querySelectorAll('body *')].filter(e => e.getBoundingClientRect().right > document.documentElement.clientWidth + 1
  && !e.closest('[hidden]') && getComputedStyle(e).position !== 'fixed').slice(0, 6)
  .map(e => e.tagName.toLowerCase() + '.' + String(e.className).trim().split(/\\s+/)[0] + ' ' + Math.round(e.getBoundingClientRect().right))"""


def test_a_phone_gets_a_scrolling_rail_finger_sized_controls_and_no_sideways_scroll(stack, browser):
    page = sign_in(browser, "ann", viewport={"width": 390, "height": 844}, has_touch=True, is_mobile=True)
    for path in ("/bi/catalogue", "/bi/workspaces", "/bi/w/rates-desk", "/bi/datasets"):
        page.goto(CONSOLE_URL + path)
        page.wait_for_timeout(500)
        assert page.evaluate("document.documentElement.scrollWidth <= document.documentElement.clientWidth + 1"), (path, page.evaluate(WIDE))
        small = page.evaluate("""() => [...document.querySelectorAll('.bi-shell a[href], .bi-shell button, .bi-shell input:not([type=hidden]), .bi-shell select')]
          .filter(e => { const r = e.getBoundingClientRect(), s = getComputedStyle(e); return r.width > 0 && r.height > 0 && s.visibility !== 'hidden' && !e.closest('[hidden]')
            && !(e.tagName === 'A' && e.closest('.bi-card') && !e.closest('h3')) && !(e.tagName === 'A' && e.closest('p, .bi-empty')); })
          .filter(e => Math.min(e.getBoundingClientRect().width, e.getBoundingClientRect().height) < 43.5 && !(e.type === 'checkbox'))
          .map(e => e.tagName + '.' + e.className + ' ' + Math.round(e.getBoundingClientRect().width) + 'x' + Math.round(e.getBoundingClientRect().height))""")
        assert small == [], (path, small)
    page.goto(CONSOLE_URL + "/bi/catalogue")
    rail = page.locator(".bi-rail")
    assert rail.evaluate("e => getComputedStyle(e).flexDirection") == "row"
    expect(page.locator('.bi-rail a:has-text("Catalogue")')).to_be_visible()
    clean(page)


def test_both_themes_render_without_losing_the_cards(stack, browser):
    page = sign_in(browser, "cat")
    for theme in ("light", "terminal", "contrast"):
        page.evaluate("t => document.documentElement.setAttribute('data-theme', t)", theme)
        page.goto(CONSOLE_URL + "/bi/catalogue")
        page.evaluate("t => document.documentElement.setAttribute('data-theme', t)", theme)
        card = page.locator(".bi-card").first
        expect(card).to_be_visible()
        bg, fg = page.evaluate("[getComputedStyle(document.querySelector('.bi-card')).backgroundColor, getComputedStyle(document.querySelector('.bi-card h3 a')).color]")
        assert bg != fg, theme
    clean(page)


def test_the_admin_page_sets_powers_and_the_workspace_policy(stack, browser):
    page = sign_in(browser, "ann")
    assert page.goto(CONSOLE_URL + "/admin/bi").status == 403
    ctx = browser.new_context()
    adm = ctx.new_page()
    adm.goto(CONSOLE_URL + "/login?next=/admin/bi")
    adm.fill("#lu", "drishti-dev-admin")
    adm.fill("#lp", "drishti-dev-admin123")
    adm.click("button[type=submit]")
    adm.wait_for_url("**/admin/bi")
    expect(adm.locator('[data-roles] tr[data-role="bi-reader"]')).to_be_visible()
    adm.select_option('[data-policy] [name="workspaceCreation"]', "admins")
    adm.click('[data-policy] button[type="submit"]')
    expect(adm.locator("[data-msg]")).to_contain_text("created by admins")
    ann = sign_in(browser, "ann")
    ann.goto(CONSOLE_URL + "/bi/workspaces")
    expect(ann.locator("[data-new-workspace]")).to_be_hidden()
    adm.select_option('[data-policy] [name="workspaceCreation"]', "authors")
    adm.click('[data-policy] button[type="submit"]')
    adm.locator('[data-role="bi-reader"] [data-power="bi-author"]').check()
    adm.click('[data-role="bi-reader"] button')
    expect(adm.locator("[data-msg]")).to_contain_text("Saved the BI powers of bi-reader")
    adm.locator('[data-role="bi-reader"] [data-power="bi-author"]').uncheck()
    adm.click('[data-role="bi-reader"] button')
    expect(adm.locator("[data-msg]")).to_contain_text("Saved the BI powers of bi-reader")


def test_the_bi_folder_is_live_a_file_added_changed_and_deleted_needs_no_restart(stack, browser):
    import time

    folder = stack.tmp / "server" / "config" / "rupaka" / "reports"
    f = folder / "live-demo.report.yaml"
    page = sign_in(browser, "cat")
    page.goto(CONSOLE_URL + "/bi/catalogue")
    expect(page.locator(".bi-card").first).to_be_visible()
    f.write_text("title: Live demo\ndescription: dropped into the folder\n")
    page.fill("input[data-search]", "live demo")
    deadline = time.time() + 20
    while time.time() < deadline and page.locator(".bi-card h3", has_text="Live demo").count() == 0:
        page.fill("input[data-search]", "")
        page.fill("input[data-search]", "live demo")
        page.wait_for_timeout(700)
    expect(page.locator(".bi-card h3").first).to_have_text("Live demo")
    page.locator(".bi-card h3 a").first.click()
    page.wait_for_url("**/bi/i/file:report:live-demo")
    expect(page.locator("[data-meta]")).to_contain_text("published v1")
    f.write_text("title: Live demo two\ndescription: changed on disk\n")
    deadline = time.time() + 20
    while time.time() < deadline and "Live demo two" not in page.locator("[data-title]").inner_text():
        page.reload()
        page.wait_for_timeout(700)
    expect(page.locator("[data-title]")).to_have_text("Live demo two")
    expect(page.locator("[data-meta]")).to_contain_text("published v2")
    f.write_text("title: [broken\n")                                                          # a bad edit: the last good version stays
    admin = browser.new_context().new_page()
    admin.goto(CONSOLE_URL + "/login?next=/admin/bi")
    admin.fill("#lu", "drishti-dev-admin")
    admin.fill("#lp", "drishti-dev-admin123")
    admin.click("button[type=submit]")
    deadline = time.time() + 20
    while time.time() < deadline and not admin.locator("[data-problems]:not([hidden])").count():
        admin.reload()
        admin.wait_for_timeout(700)
    expect(admin.locator("[data-problems]")).to_contain_text("live-demo.report.yaml")
    expect(admin.locator("[data-problems]")).to_contain_text("last good version is kept")
    page.reload()
    expect(page.locator("[data-title]")).to_have_text("Live demo two")
    f.unlink()                                                                               # deleted: open pages say it does not exist (the not-found wording)
    deadline = time.time() + 20
    while time.time() < deadline and "does not exist" not in (page.locator("[data-msg]").inner_text() or ""):
        page.reload()
        page.wait_for_timeout(700)
    expect(page.locator("[data-msg]")).to_contain_text("does not exist")


def test_the_bi_keyword_types_ahead_opens_an_item_and_alone_opens_the_build_home(stack, browser):
    page = sign_in(browser, "cat")
    page.goto(CONSOLE_URL + "/t")
    page.fill("#cmdInput", "bi ")
    expect(page.locator("#cmdList")).to_contain_text("Catalogue")
    expect(page.locator("#cmdList")).to_contain_text("My workspace")
    page.fill("#cmdInput", "bi exp")
    expect(page.locator("#cmdList")).to_contain_text("Counterparty exposure")
    page.fill("#cmdInput", "BI Desk P&L")
    page.press("#cmdInput", "Enter")
    page.wait_for_url(re.compile(r".*/bi/r/[^/]+"))                      # a report opens in the viewer (phase 3)
    expect(page.locator("h1").first).to_contain_text("Desk P&L")
    page.goto(CONSOLE_URL + "/t")
    page.fill("#cmdInput", "BI")
    page.press("#cmdInput", "Enter")
    page.wait_for_url("**/build")
    clean(page)


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
