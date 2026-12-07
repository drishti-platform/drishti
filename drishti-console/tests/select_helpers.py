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
"""Driving a <drishti-select> (drishti-inputs' Select) from a screen's browser test the way a person does: open it with a click, then
click the option. The component is tested deeply against its harness (test_elements_inputs_browser.py); screens test their wiring."""
import asyncio
import functools
import os



def options(pg, sel):
    """The options of the select (sync Playwright page): [{value, label, disabled, group}], values as text."""
    return pg.evaluate(OPTIONS, sel)


def values(pg, sel):
    """The option values, as text."""
    return [o["value"] for o in options(pg, sel)]


def labels(pg, sel):
    """The option labels."""
    return [o["label"] for o in options(pg, sel)]


def value(pg, sel):
    """The value picked, as text ('' for the empty value, None when nothing is picked)."""
    v = pg.evaluate("(s) => document.querySelector(s).value", sel)
    return None if v is None else str(v)


def has_option(sel, val=None):
    """A predicate for wait_for_function: the select under sel offers the value val (any option at all without val; more than one when
    val is the string ">1")."""
    want = "o.length > 1" if val == ">1" else "o.length > 0" if val is None else "o.some((x) => String(x.value) === %r)" % str(val)
    return ("() => { const q = document.querySelector(%r), e = q && (%s)(q); const o = e && e.component ? e.component.options : []; return %s; }"
            % (sel, TARGET, want))


def choose(pg, sel, val):
    """Opens the select and clicks the option whose value is val (compared as text); the list closes and drishti:change fires."""
    pg.locator(sel + " .di-select-control").click()
    pg.wait_for_selector(".di-select-pop [role=listbox]")
    i = pg.evaluate("([s, v]) => document.querySelector(s).component.matches.findIndex((o) => String(o.value) === v)", [sel, str(val)])
    assert i >= 0, (sel, val, values(pg, sel))
    pg.locator(".di-select-pop [role=option][data-i='%d']" % i).click()


# ---- Playwright's select_option and input_value on a <drishti-select> --------------------------------------------------------------
# drishti-inputs' Form draws its lists as <drishti-select> (Drishti Elements' docs/DESIGN.md), so a screen's test that picked from a native select
# with select_option picks from the Select the way a person does (open it, click the option); input_value reads the element's value. A
# native <select> is untouched. Installed once for the test session by conftest.py.

# A field's name is on its hidden input (span.di-names, so the page's own form submits it; or inside a page's own <drishti-select>); a
# test that found the field by its name (`[name="op.mtm"]`) means the <drishti-select> a person sees beside it or around it.
TARGET = ("(e) => { if (e && e.tagName === 'INPUT' && e.type === 'hidden' && e.closest('.di-names')) {"
          " const f = e.closest('.di-form-field'), s = f && f.querySelector('drishti-select'); if (s) { return s; } }"
          " const own = e && e.tagName !== 'DRISHTI-SELECT' && e.closest && e.closest('drishti-select'); return own || e; }")
# The select a selector names: the <drishti-select> itself, the one around the element (a Form field's hook sits on its control), or the
# one beside a Form field's hidden input.
SELECT_OF = "(s) => (%s)(document.querySelector(s))" % TARGET
OPTIONS = ("(s) => { const e = (%s)(s), c = e && e.component; return c ? c.options.map((o) => ({ value: String(o.value), label: o.label,"
           " disabled: o.disabled, group: o.group })) : []; }" % SELECT_OF)
IS_SELECT = "(e) => { const t = (%s)(e); return !!t && t.tagName === 'DRISHTI-SELECT'; }" % TARGET
OPTION_AT = ("(e, want) => { const w = [].concat(want.value, want.label).map(String), m = e.component.matches;"
             " if (want.index !== null) { const o = e.component.options[want.index]; return o ? m.indexOf(o) : -1; }"
             " return m.findIndex((o) => w.indexOf(String(o.value)) >= 0 || w.indexOf(String(o.label)) >= 0); }")
NO_OPTION = "e => e.component.options.map((o) => [o.value, o.label])"


def _want(value, label, index=None):
    as_list = lambda x: [] if x is None else list(x) if isinstance(x, (list, tuple)) else [x]   # noqa: E731
    return {"value": as_list(value), "label": as_list(label), "index": index}


def _pick(locator, value=None, label=None, index=None):
    """Opens the Select under locator (or beside the hidden input it names) and clicks the option whose value or label is asked (a
    list: any of them)."""
    want = _want(value, label, index)
    for attempt in range(4):        # the widget may redraw between finding it and clicking it: find it again (a held handle goes stale)
        el = locator.element_handle().evaluate_handle(TARGET).as_element()
        try:
            el.query_selector(".di-select-control").click()
            break
        except Exception as e:      # noqa: BLE001 - playwright's Error, or the control gone with the old node
            if attempt == 3 or not ("not attached" in str(e) or "NoneType" in str(e)):
                raise
            locator.page.wait_for_timeout(200)
    page = locator.page
    page.wait_for_selector(".di-select-pop [role=listbox]")
    i = el.evaluate(OPTION_AT, want)
    assert i >= 0, ("no such option", want, el.evaluate(NO_OPTION))
    page.locator(".di-select-pop [role=option][data-i='%d']" % i).click()
    return [str(el.evaluate("e => e.value"))]


async def _pick_async(locator, value=None, label=None, index=None):
    """_pick for Playwright's async API."""
    want = _want(value, label, index)
    el = (await (await locator.element_handle()).evaluate_handle(TARGET)).as_element()
    await (await el.query_selector(".di-select-control")).click()
    page = locator.page
    await page.wait_for_selector(".di-select-pop [role=listbox]")
    i = await el.evaluate(OPTION_AT, want)
    assert i >= 0, ("no such option", want, await el.evaluate(NO_OPTION))
    await page.locator(".di-select-pop [role=option][data-i='%d']" % i).click()
    return [str(await el.evaluate("e => e.value"))]


def install_playwright_shim():
    """Makes Page.select_option, Page.input_value, Locator.select_option and Locator.input_value work on a <drishti-select> (sync and async API)."""
    try:
        from playwright.sync_api import Locator, Page
        from playwright.async_api import Locator as ALocator, Page as APage
    except ImportError:                                            # no Playwright: nothing to do
        return
    if getattr(Locator, "_drishti_select", False):
        return
    loc_select, loc_value = Locator.select_option, Locator.input_value
    aloc_select, aloc_value = ALocator.select_option, ALocator.input_value

    def select_option(self, value=None, *, index=None, label=None, element=None, **kw):
        if element is None and self.first.evaluate(IS_SELECT):
            return _pick(self.first, value, label, index)
        return loc_select(self, value, index=index, label=label, element=element, **kw)

    def input_value(self, **kw):
        if self.evaluate(IS_SELECT):
            v = self.evaluate("(e) => (%s)(e).value" % TARGET)
            return "" if v is None else str(v)
        return loc_value(self, **kw)

    def page_select_option(self, selector, value=None, *, index=None, label=None, element=None, **kw):
        return select_option(self.locator(selector), value, index=index, label=label, element=element, **kw)

    def page_input_value(self, selector, **kw):
        kw.pop("strict", None)
        return input_value(self.locator(selector).first, **kw)

    async def aselect_option(self, value=None, *, index=None, label=None, element=None, **kw):
        if element is None and await self.first.evaluate(IS_SELECT):
            return await _pick_async(self.first, value, label, index)
        return await aloc_select(self, value, index=index, label=label, element=element, **kw)

    async def ainput_value(self, **kw):
        if await self.evaluate(IS_SELECT):
            v = await self.evaluate("(e) => (%s)(e).value" % TARGET)
            return "" if v is None else str(v)
        return await aloc_value(self, **kw)

    async def apage_select_option(self, selector, value=None, *, index=None, label=None, element=None, **kw):
        return await aselect_option(self.locator(selector), value, index=index, label=label, element=element, **kw)

    async def apage_input_value(self, selector, **kw):
        kw.pop("strict", None)
        return await ainput_value(self.locator(selector).first, **kw)

    Locator.select_option, Locator.input_value, Page.select_option, Page.input_value = select_option, input_value, page_select_option, page_input_value
    ALocator.select_option, ALocator.input_value, APage.select_option, APage.input_value = aselect_option, ainput_value, apage_select_option, apage_input_value
    Locator._drishti_select = True


#: the default wait of every Playwright action on a context a test opens (DRISHTI_BROWSER_DEFAULT_WAIT_MS): seconds, never minutes (owner
#: 2026-12-07: a browser test is limited to 120 s in all, tools/testlimits.py); navigations wait one and a half times as long
DEFAULT_WAIT_MS = int(os.environ.get("DRISHTI_BROWSER_DEFAULT_WAIT_MS", "20000"))


def _live_url(url: str) -> bool:
    """True for an address of the owner's live stack (a node or the console, by loopback, host name or LAN address): liveports.py."""
    import liveports
    from urllib.parse import urlsplit
    try:
        parts = urlsplit(url)
        return parts.port in liveports.LIVE_PORTS and liveports.is_local(parts.hostname or "", _local_names())
    except ValueError:
        return False


def _refuse_live(route):
    route.abort("connectionrefused")


def live_pac() -> str:
    """The proxy auto-config script that sends every URL on a live port to a closed port (nothing listens on 9) and everything else direct:
    the browser refuses the live ports without a request interceptor (which would disable the HTTP cache and route every request through Python)."""
    import liveports
    ports = " || ".join(f"p === {p}" for p in sorted(liveports.LIVE_PORTS))
    return ("function FindProxyForURL(url, host) { var m = /^[a-z]+:\\/\\/[^\\/?#]*:(\\d+)(?:[\\/?#]|$)/i.exec(url); var p = m ? parseInt(m[1], 10) : 0;"
            f" if ({ports}) return 'PROXY 127.0.0.1:9'; return 'DIRECT'; }}")


def blocked_url_patterns() -> list[str]:
    """Chromium URL patterns (Network.setBlockedURLs) of every live port on every name or address this machine answers to."""
    import liveports
    names = sorted(n for n in _local_names() if n not in {"", "0.0.0.0", "::"})
    return [f"*://{'[' + n + ']' if ':' in n else n}:{p}{tail}" for p in sorted(liveports.LIVE_PORTS) for n in names for tail in ("/*", "")]


def block_live_pages(ctx) -> None:
    """Chromium: the network layer of every page of the context (now and later) fails a live-port URL, with no request interceptor (it would
    disable the HTTP cache and send every request through Python). Sync API."""
    patterns = blocked_url_patterns()

    def arm_page(page):
        try:
            cs = ctx.new_cdp_session(page)
            cs.send("Network.enable")
            cs.send("Network.setBlockedURLs", {"urls": patterns})
        except Exception:      # the page closed before it was armed
            pass
    for page in ctx.pages:
        arm_page(page)
    ctx.on("page", arm_page)


async def ablock_live_pages(ctx) -> None:
    """block_live_pages for the async API."""
    patterns = blocked_url_patterns()

    async def arm_page(page):
        try:
            cs = await ctx.new_cdp_session(page)
            await cs.send("Network.enable")
            await cs.send("Network.setBlockedURLs", {"urls": patterns})
        except Exception:
            pass
    for page in ctx.pages:
        await arm_page(page)
    ctx.on("page", lambda page: asyncio.ensure_future(arm_page(page)))


def pac_url() -> str:
    import base64
    return "data:application/x-javascript-config;base64," + base64.b64encode(live_pac().encode()).decode()


def _with_live_block(name: str, kw: dict) -> dict:
    """The launch options of a browser engine with the live-port PAC added (Firefox only: Chromium's headless shell ignores --proxy-pac-url, and
    WebKit has no PAC switch; their pages are armed by block_live_pages / the context routing)."""
    kw = dict(kw)
    if name == "firefox":
        prefs = dict(kw.get("firefox_user_prefs") or {})
        prefs.update({"network.proxy.type": 2, "network.proxy.autoconfig_url": pac_url(), "network.proxy.allow_hijacking_localhost": True})
        kw["firefox_user_prefs"] = prefs
    return kw


@functools.lru_cache(maxsize=1)
def _local_names():
    import liveports
    return liveports.local_names()


def install_playwright_timeouts():
    """Sets the default and the navigation timeout on every new context (sync and async API); a test that sets its own overrides it."""
    try:
        from playwright.sync_api import Browser, BrowserContext
        from playwright.async_api import Browser as ABrowser
    except ImportError:
        return
    if getattr(Browser, "_drishti_timeouts", False):
        return

    def arm(ctx):
        ctx.set_default_timeout(DEFAULT_WAIT_MS)
        ctx.set_default_navigation_timeout(3 * DEFAULT_WAIT_MS // 2)
        engine = ctx.browser.browser_type.name if ctx.browser is not None else "webkit"
        if engine == "chromium":
            block_live_pages(ctx)
        elif engine != "firefox":     # firefox carries the PAC from launch; webkit cannot, so it keeps the routing
            ctx.route(_live_url, _refuse_live)
        return ctx

    from playwright.sync_api import BrowserType
    from playwright.async_api import BrowserType as ABrowserType
    launch, alaunch = BrowserType.launch, ABrowserType.launch

    def t_launch(self, **kw):
        return launch(self, **_with_live_block(self.name, kw))

    async def at_launch(self, **kw):
        return await alaunch(self, **_with_live_block(self.name, kw))

    BrowserType.launch, ABrowserType.launch = t_launch, at_launch
    new_context, new_page = Browser.new_context, Browser.new_page
    anew_context, anew_page = ABrowser.new_context, ABrowser.new_page

    def b_new_context(self, *a, **kw):
        return arm(new_context(self, *a, **kw))

    def b_new_page(self, *a, **kw):
        page = new_page(self, *a, **kw)
        arm(page.context)
        return page

    async def aarm(ctx):
        ctx.set_default_timeout(DEFAULT_WAIT_MS)
        ctx.set_default_navigation_timeout(3 * DEFAULT_WAIT_MS // 2)
        engine = ctx.browser.browser_type.name if ctx.browser is not None else "webkit"
        if engine == "chromium":
            await ablock_live_pages(ctx)
        elif engine != "firefox":
            await ctx.route(_live_url, _refuse_live)
        return ctx

    async def ab_new_context(self, *a, **kw):
        return await aarm(await anew_context(self, *a, **kw))

    async def ab_new_page(self, *a, **kw):
        page = await anew_page(self, *a, **kw)
        await aarm(page.context)
        return page

    Browser.new_context, Browser.new_page, ABrowser.new_context, ABrowser.new_page = b_new_context, b_new_page, ab_new_context, ab_new_page
    Browser._drishti_timeouts = True
