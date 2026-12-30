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


"""The Events button (templates/terminal/_events.html, static/js/drishti_events-switch.js) in a real browser, on a page of its own markup
under a strict CSP: no Drishti server and no Events server, both stood in for by the page's routes (the console's ticket, the Events
server's switches over CORS, its WebSocket speaking the events contract). The real partial is drawn by Jinja with the real script.

* on and on: connected, the dot and the words, the token in hello; SHARE off is a PUT and says "receiving only";
* a change made elsewhere (me.drishti-events.switch) is drawn at once; both off closes the connection and says "Off"; opening the
  menu then reads the switches again (no connection hears a change made elsewhere);
* a locked switch is drawn locked with its reason;
* unreachable: the words say so and nothing else breaks; no WebSocket is opened;
* an instance that has not joined: no button, no script, no request to any events address."""
from __future__ import annotations

import json
from pathlib import Path

import pytest
from jinja2 import Environment, FileSystemLoader

from browser_harness import settled
from core import elements_pin
from elements_libs import CORE, bundles

pytestmark = pytest.mark.spread

CONSOLE = Path(__file__).resolve().parents[1]
STATIC = CONSOLE / "web" / "static"
ORIGIN = "http://console.test"
EVENTS = "events.test"
CSP = (f"default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data:; font-src 'self'; "
       f"connect-src 'self' ws://{EVENTS} http://{EVENTS}")
LIBS = bundles(CORE, "drishti-events-core", "drishti-events-link")


def _page(joined: bool) -> str:
    env = Environment(loader=FileSystemLoader(str(CONSOLE / "web" / "templates")), autoescape=True)
    ev = {"url": f"ws://{EVENTS}/events", "switches": f"http://{EVENTS}/api/v1/me/switches", "ticket": "/api/events-ticket"} if joined else None
    env.globals.update(shell_model=lambda: {"events": ev}, BASE="")
    bar = env.get_template("terminal/_events.html").render(phone=False)
    tail = '<script src="/static/js/drishti_events-switch.js"></script>' if joined else ""
    return ("<!DOCTYPE html><html lang=\"en\" data-theme=\"terminal\"><head><meta charset=\"utf-8\"><title>events</title>"
            f'<link rel="stylesheet" href="/static/vendor/bootstrap/css/bootstrap.min.css">'
            f'<link rel="stylesheet" href="{elements_pin.URL}/css/drishti_tokens.css">'
            + ('<link rel="stylesheet" href="/static/css/drishti_events-switch.css">' if joined else "")
            + f'</head><body><header class="tbar"><div class="tbar-tools">{bar}</div></header>'
            + "".join(f'<script src="{elements_pin.URL}/{b}"></script>' for b in LIBS)
            + '<script src="/static/vendor/bootstrap/js/bootstrap.bundle.min.js"></script>' + tail + "</body></html>")


class FakeEvents:
    """The console's ticket and the Events server: switches over CORS and a WebSocket speaking the events contract."""

    def __init__(self, share=True, receive=True, locked=None, reachable=True):
        self.state = {"share": share, "receive": receive, "locked": locked or {}}
        self.reachable = reachable
        self.frames, self.puts, self.sockets, self.faults, self.gets = [], [], [], [], []

    async def route(self, r):
        url, method = r.request.url, r.request.method
        cors = {"access-control-allow-origin": ORIGIN, "access-control-allow-headers": "Authorization, Content-Type, Accept",
                "access-control-allow-methods": "GET, PUT", "content-type": "application/json"}
        if url.startswith(f"http://{EVENTS}/"):
            if not self.reachable:
                return await r.abort("connectionrefused")
            if method == "OPTIONS":
                return await r.fulfill(status=204, headers=cors)
            assert r.request.headers.get("authorization") == "Bearer tok-1", "the person's token, never a cookie"
            if method == "PUT":
                body = json.loads(r.request.post_data or "{}")
                self.puts.append(body)
                self.state.update({k: v for k, v in body.items() if k in ("share", "receive")})
            self.gets.append(dict(self.state))
            return await r.fulfill(status=200, body=json.dumps(self.state), headers=cors)
        path = url[len(ORIGIN):].split("?")[0]
        if path == "/page.html" or path == "/off.html":
            return await r.fulfill(status=200, body=_page(path == "/page.html"),
                                   headers={"content-type": "text/html; charset=utf-8", "content-security-policy": CSP})
        if path == "/api/events-ticket":
            assert method == "POST"
            return await r.fulfill(status=200, body=json.dumps({"token": "tok-1", "expiresAt": 4102444800000}), headers={"content-type": "application/json"})
        f = None
        if path.startswith(elements_pin.URL_BASE + "/"):
            f = elements_pin.VENDOR / path[len(elements_pin.URL_BASE) + 1:]
        elif path.startswith("/static/"):
            f = STATIC / path[len("/static/"):]
        if f and f.is_file():
            kind = "text/css" if f.suffix == ".css" else "application/javascript"
            return await r.fulfill(status=200, body=f.read_bytes(), headers={"content-type": kind})
        return await r.fulfill(status=404, body="")

    def socket(self, ws):
        self.sockets.append(ws)

        def on_message(text):
            try:
                said(text)
            except Exception as e:  # noqa: BLE001 - a stand-in's own mistake, shown in the failure report
                self.faults.append(repr(e))

        def said(text):
            for f in (lambda v: v if isinstance(v, list) else [v])(json.loads(text)):
                self.frames.append(f)
                if f.get("t") == "hello":
                    ws.send(json.dumps({"t": "welcome", "v": 1, "session": "s-1", "time": 1, "heartbeatMs": 15000,
                                        "can": ["publish", "retained", "replay", "batch", "hlc"], "resumed": False}))
                elif f.get("t") == "sub":
                    ws.send(json.dumps({"t": "subd", "id": f["id"], "streams": {"me": {"epoch": "e1", "seq": 0}}, "recovered": False}))
                    if f.get("retained"):
                        ws.send(json.dumps(self.msg(retained=True)))

        ws.on_message(on_message)      # no on_close: Playwright then closes the stand-in server side itself

    def msg(self, retained=False, seq=1):
        m = {"t": "msg", "id": f"sw-{seq}", "topic": "me.drishti-events.switch", "stream": "me", "data": dict(self.state), "time": 1,
             "source": "drishti-events", "kind": "switch", "key": "switch"}
        if retained:
            m["retained"] = True
        else:
            m["seq"] = seq
        return m


async def _state(pg, want: str) -> str:
    await pg.wait_for_function("(w) => document.querySelector('[data-events-dot]').getAttribute('data-state') === w", arg=want, timeout=10000)
    return await pg.get_attribute("[data-events-button]", "aria-label")


def run(browsers, fake: FakeEvents, body, page="/page.html", width=1280):
    async def go():
        async with browsers.page(width, 800, route=fake.route) as pg:
            await pg.route_web_socket(f"ws://{EVENTS}/events", fake.socket)
            said = []
            pg.on("console", lambda m: said.append(f"{m.type}: {m.text}"))
            await pg.goto(ORIGIN + page)
            await settled(pg, animations=False)
            try:
                await body(pg)
            except BaseException:
                print("DBG link", await pg.evaluate("[...document.querySelectorAll('[data-events-switch]')].map(h => h.getAttribute('data-events-link'))"), "faults", fake.faults, "gets", fake.gets, "frames", fake.frames, "sockets", len(fake.sockets), "console", said, "reqs", [u for u in pg.reqs if "vendor" not in u])
                raise
            assert pg.errors == [], pg.errors
            assert await pg.evaluate("window.__csp") == []            # nothing inline: the strict CSP holds
    browsers.run(go(), timeout=120)


def test_on_and_on_then_share_off_and_a_change_made_elsewhere(browsers):
    fake = FakeEvents()

    async def body(pg):
        assert await _state(pg, "connected") == "Events: Connected: sharing and receiving."
        hello = next(f for f in fake.frames if f["t"] == "hello")
        assert hello.get("token") == "tok-1"
        assert any(f["t"] == "sub" and f["topic"] == "me.drishti-events.switch" and f.get("retained") for f in fake.frames)
        await pg.click("[data-events-button]")
        assert await pg.is_checked("[data-events-share]") and await pg.is_checked("[data-events-receive]")
        assert await pg.get_attribute("[data-events-share]", "role") == "switch"
        await pg.click("[data-events-share]")
        await pg.wait_for_function("() => document.querySelector('[data-events-status]').textContent === 'Connected: receiving only.'")
        assert fake.puts == [{"share": False}]
        fake.state.update({"share": False, "receive": False})         # the person switched both off in another application
        fake.sockets[-1].send(json.dumps(fake.msg(seq=1)))
        label = await _state(pg, "off")
        assert label == "Events: Off: you share and receive nothing."
        assert not await pg.is_checked("[data-events-receive]")
        assert await pg.get_attribute("[data-events-status]", "role") == "status"
        await pg.keyboard.press("Escape")
        fake.state.update({"share": True})                           # turned on again elsewhere, while this page holds no connection
        await pg.click("[data-events-button]")                       # opening the menu reads the switches again
        assert await _state(pg, "connected") == "Events: Connected: sharing only."
    run(browsers, fake, body)


def test_a_locked_switch_shows_its_reason(browsers):
    fake = FakeEvents(share=False, locked={"share": "Sales desks do not broadcast context"})

    async def body(pg):
        assert await _state(pg, "connected") == "Events: Connected: receiving only."
        await pg.click("[data-events-button]")
        assert await pg.is_disabled("[data-events-share]") and not await pg.is_disabled("[data-events-receive]")
        assert await pg.text_content("[data-events-share-lock]") == "Locked: Sales desks do not broadcast context"
    run(browsers, fake, body)


def test_an_unreachable_events_server_is_said_and_nothing_else_breaks(browsers):
    fake = FakeEvents(reachable=False)

    async def body(pg):
        label = await _state(pg, "unreachable")
        assert "cannot be reached" in label and "works as before" in label
        await pg.click("[data-events-button]")
        assert await pg.is_disabled("[data-events-share]") and await pg.is_disabled("[data-events-receive]")
        assert fake.sockets == [], "no connection is opened while the server cannot be reached"
    run(browsers, fake, body)


def test_an_instance_that_has_not_joined_shows_no_button_and_connects_nowhere(browsers):
    fake = FakeEvents()

    async def body(pg):
        assert await pg.locator("[data-events-switch]").count() == 0
        assert not [u for u in pg.reqs if EVENTS in u or "events-ticket" in u or "drishti_events-switch" in u], pg.reqs
        assert fake.sockets == []
    run(browsers, fake, body, page="/off.html")


def test_the_phone_width_keeps_the_button_reachable(browsers):
    fake = FakeEvents()

    async def body(pg):
        await _state(pg, "connected")
        box = await pg.locator("[data-events-button]").bounding_box()
        assert box and box["height"] >= 44, box
        await pg.click("[data-events-button]")
        menu = await pg.locator(".drishti-events-menu").bounding_box()
        assert menu and menu["x"] >= 0 and menu["x"] + menu["width"] <= 390 + 1, menu
    run(browsers, fake, body, width=390)

# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
