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


"""Joining Drishti Events (core/events_join.py, routes/events_routes.py, templates/terminal/_events.html): off by default and inert (no
button, no script, no request, the CSP unchanged); on, the Events button on every page of a signed-in person, the CSP naming the Events
server and nothing else, and the person's token: their kept single sign-on ID token while valid, else a ticket the server mints."""
from __future__ import annotations

import base64
import json
import time

import pytest

from conftest import CONSOLE
from core.backend import BackendError
from core.config import load_settings
from core.events_join import SSO_COOKIE, EventsJoin, kept_sso, token_expiry
from test_edition import _app, _client

ORIGIN = {"Origin": "http://testserver"}


class _Settings(dict):
    def get(self, key, default=None):
        return super().get(key, default)


def _jwt(exp: int, sub: str = "alice") -> str:
    enc = lambda d: base64.urlsafe_b64encode(json.dumps(d).encode()).rstrip(b"=").decode()  # noqa: E731
    return enc({"alg": "RS256"}) + "." + enc({"sub": sub, "exp": exp}) + ".c2ln"


def _joined(backend, monkeypatch, sign_in: str = "ticket"):
    monkeypatch.setenv("DRISHTI_EVENTS_ENABLED", "true")
    monkeypatch.setenv("DRISHTI_EVENTS_URL", "wss://events.test/events")
    app = _app(backend, monkeypatch)
    app.state.events = EventsJoin(_Settings({"events.enabled": True, "events.url": "wss://events.test/events", "events.sign_in": sign_in}))
    return app


def _ticket_calls(backend, monkeypatch, answer=None, error: BackendError | None = None) -> list:
    calls = []

    async def events_ticket(ident):
        calls.append(ident.user)
        if error is not None:
            raise error
        return answer or {"token": "ticket-for-" + ident.user, "expiresAt": 1234}

    monkeypatch.setattr(backend, "events_ticket", events_ticket, raising=False)
    return calls


def test_off_by_default_no_button_no_script_no_request_and_the_csp_is_unchanged(backend, monkeypatch):
    monkeypatch.delenv("DRISHTI_EVENTS_ENABLED", raising=False)
    monkeypatch.delenv("DRISHTI_EVENTS_URL", raising=False)
    assert EventsJoin(load_settings(CONSOLE / "config")).enabled is False
    app = _app(backend, monkeypatch)
    assert app.state.events.enabled is False
    calls = _ticket_calls(backend, monkeypatch)
    page = _client(app).get("/t")
    assert page.status_code == 200
    assert "data-events-switch" not in page.text and "drishti_events-switch" not in page.text and "events.test" not in page.text
    assert "connect-src 'self';" in page.headers["content-security-policy"]
    r = _client(app).post("/api/events-ticket", headers=ORIGIN)
    assert r.status_code == 404 and calls == [], "off: the server is never asked for a ticket"


def test_joined_every_page_draws_the_button_and_the_csp_names_the_events_server(backend, monkeypatch):
    app = _joined(backend, monkeypatch)
    page = _client(app).get("/t")
    assert page.status_code == 200
    assert page.text.count("data-events-switch data-events-url") == 2, "the desktop bar and the phone bar"
    assert 'data-events-url="wss://events.test/events"' in page.text
    assert 'data-events-switches="https://events.test/api/v1/me/switches"' in page.text
    assert "/static/js/drishti_events-switch.js" in page.text and "/static/css/drishti_events-switch.css" in page.text
    assert 'aria-label="Events: connecting"' in page.text and 'role="switch"' in page.text
    assert "connect-src 'self' wss://events.test https://events.test;" in page.headers["content-security-policy"]


def test_the_settings_are_read_once_and_a_bad_address_does_not_join():
    bad = EventsJoin(_Settings({"events.enabled": "true", "events.url": "https://events.test"}))
    assert bad.enabled is False and "ws://" in bad.problem
    ws = EventsJoin(_Settings({"events.enabled": True, "events.url": "ws://127.0.0.1:18500/sub/events"}))
    assert ws.switches_url() == "http://127.0.0.1:18500/sub/api/v1/me/switches"
    assert ws.csp_sources() == "ws://127.0.0.1:18500 http://127.0.0.1:18500"
    assert ws.mode == "ticket" and EventsJoin(_Settings({"events.enabled": True, "events.url": "wss://e/events"}), oidc_enabled=True).mode == "oidc"
    assert ws.page(None) is None and ws.page(object(), mode="embed") is None and ws.page(object())["ticket"] == "/api/events-ticket"


def test_a_ticket_per_person_never_cached(backend, monkeypatch):
    app = _joined(backend, monkeypatch)
    calls = _ticket_calls(backend, monkeypatch)
    a = _client(app, "alice").post("/api/events-ticket", headers=ORIGIN)
    b = _client(app, "bob").post("/api/events-ticket", headers=ORIGIN)
    assert a.json() == {"token": "ticket-for-alice", "expiresAt": 1234} and b.json()["token"] == "ticket-for-bob"
    assert a.headers["cache-control"] == "no-store" and calls == ["alice", "bob"]


@pytest.mark.parametrize("status,want", [(503, 503), (404, 503), (401, 401)])
def test_an_unreachable_events_server_is_said_in_words(backend, monkeypatch, status, want):
    app = _joined(backend, monkeypatch)
    _ticket_calls(backend, monkeypatch, error=BackendError(status, "DRS-5003", "no"))
    r = _client(app).post("/api/events-ticket", headers=ORIGIN)
    assert r.status_code == want and r.json()["error"]


def test_single_sign_on_first_then_a_ticket(backend, monkeypatch):
    app = _joined(backend, monkeypatch, sign_in="oidc")
    calls = _ticket_calls(backend, monkeypatch)
    live = _jwt(int(time.time()) + 600)
    c = _client(app)
    c.cookies.set(SSO_COOKIE, live)
    r = c.post("/api/events-ticket", headers=ORIGIN)
    assert r.json() == {"token": live, "expiresAt": token_expiry(live) * 1000} and calls == [], "the kept ID token, no server call"
    c.cookies.set(SSO_COOKIE, _jwt(int(time.time()) + 10))
    assert c.post("/api/events-ticket", headers=ORIGIN).json()["token"] == "ticket-for-alice", "an ID token about to end: a ticket"
    _ticket_calls(backend, monkeypatch, error=BackendError(404, "DRS-4040", "not joined"))
    assert c.post("/api/events-ticket", headers=ORIGIN).status_code == 401, "no ticket either: sign in again"
    assert kept_sso(None) is None and kept_sso("not-a-jwt") is None

# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
