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
server and nothing else, and the person's ticket only: minted by key, or (single sign-on) for their sealed ID token, which the console posts
server to server and never answers; no key ticket when the ID token has run out."""
from __future__ import annotations

import base64
import json
import time

import pytest

from conftest import CONSOLE
from core.backend import BackendError
from core.config import load_settings
from core.events_join import SSO_COOKIE, EventsJoin, kept_sso, seal_sso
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
    monkeypatch.setattr(app.state.auth, "session_secret", "test-session-secret-0123456789-0123456789")
    return app


def _ticket_calls(backend, monkeypatch, answer=None, error: BackendError | None = None) -> list:
    calls = []

    async def events_ticket(ident, id_token=None):
        calls.append(ident.user if id_token is None else (ident.user, id_token))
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
    assert a.headers["cache-control"] == "no-store, no-transform" and calls == ["alice", "bob"]


@pytest.mark.parametrize("status,want", [(503, 503), (404, 503), (401, 401), (400, 401), (429, 503)])
def test_an_unreachable_events_server_is_said_in_words(backend, monkeypatch, status, want):
    app = _joined(backend, monkeypatch)
    _ticket_calls(backend, monkeypatch, error=BackendError(status, "DRS-5003", "no"))
    r = _client(app).post("/api/events-ticket", headers=ORIGIN)
    assert r.status_code == want and r.json()["error"]


def _secret(app) -> str:
    return app.state.auth.session_secret


def test_single_sign_on_posts_the_sealed_id_token_server_to_server_and_answers_only_the_ticket(backend, monkeypatch):
    app = _joined(backend, monkeypatch, sign_in="oidc")
    calls = _ticket_calls(backend, monkeypatch)
    live = _jwt(int(time.time()) + 600)
    c = _client(app)
    c.cookies.set(SSO_COOKIE, seal_sso(live, _secret(app)))
    r = c.post("/api/events-ticket", headers=ORIGIN)
    assert r.status_code == 200 and r.json() == {"token": "ticket-for-alice", "expiresAt": 1234}
    assert calls == [("alice", live)], "the ID token goes to the server, server to server"
    assert live not in r.text and live.split(".")[1] not in r.text, "the page never gets the ID token"


def test_the_cookie_holds_no_readable_token_and_a_forged_one_is_refused(backend, monkeypatch):
    app = _joined(backend, monkeypatch, sign_in="oidc")
    live = _jwt(int(time.time()) + 600)
    sealed = seal_sso(live, _secret(app))
    assert live.split(".")[1] not in sealed and "alice" not in sealed
    assert kept_sso(sealed, _secret(app)) == live
    assert kept_sso(sealed, "another-secret-0123456789-0123456789") is None, "another console's secret opens nothing"
    assert kept_sso(live, _secret(app)) is None, "a plain token in the cookie is refused"
    assert kept_sso(None, _secret(app)) is None and kept_sso("not-sealed", _secret(app)) is None


@pytest.mark.parametrize("cookie", ["expired", "ending", "plain", "missing"])
def test_no_valid_id_token_means_sign_in_again_never_a_key_ticket(backend, monkeypatch, cookie):
    app = _joined(backend, monkeypatch, sign_in="oidc")
    calls = _ticket_calls(backend, monkeypatch)
    c = _client(app)
    now = int(time.time())
    value = {"expired": seal_sso(_jwt(now - 10), _secret(app)), "ending": seal_sso(_jwt(now + 10), _secret(app)), "plain": _jwt(now + 600),
             "missing": None}[cookie]
    if value is not None:
        c.cookies.set(SSO_COOKIE, value)
    r = c.post("/api/events-ticket", headers=ORIGIN)
    assert r.status_code == 401 and "sign in again" in r.json()["error"] and calls == [], "no silent fallback to a key ticket"


def test_a_refused_id_token_shows_events_off_and_the_console_works(backend, monkeypatch):
    app = _joined(backend, monkeypatch, sign_in="oidc")
    _ticket_calls(backend, monkeypatch, error=BackendError(401, "DRS-4010", "Drishti Events did not accept the sign-in"))
    c = _client(app)
    c.cookies.set(SSO_COOKIE, seal_sso(_jwt(int(time.time()) + 600), _secret(app)))
    assert c.post("/api/events-ticket", headers=ORIGIN).status_code == 401
    assert c.get("/t").status_code == 200, "the console works as before"


def _health_answers(backend, monkeypatch, events_answer=None, events_error=None) -> list:
    """Admin, Health with a minimal server answer; the /events line answers as given. Returns the paths asked."""
    asked = []

    async def admin(method, path, ident, body=None, **params):
        asked.append(path)
        if path == "/events":
            if events_error is not None:
                raise events_error
            return events_answer
        if path == "/connectors":
            return {"connectors": []}
        return {"status": "UP", "summary": {"sources": 0, "sourcesDown": 0, "failedToStart": 0, "packs": 0, "packsWithProblems": 0}, "sources": [], "packs": [],
                "server": {"version": "1", "uptimeSeconds": 1, "java": "25", "heapUsedMb": 1, "heapMaxMb": 2, "threads": 1, "cpus": 1},
                "live": {"streams": 0, "topics": 0, "frames": 0, "droppedFrames": 0}}

    monkeypatch.setattr(backend, "admin", admin)
    return asked


def test_admin_health_says_off_without_asking_when_not_joined(backend, monkeypatch):
    monkeypatch.delenv("DRISHTI_EVENTS_ENABLED", raising=False)
    app = _app(backend, monkeypatch)
    asked = _health_answers(backend, monkeypatch)
    page = _client(app).get("/admin/health").text
    assert 'data-events-health="off"' in page and "not joined" in page and "/events" not in asked


def test_admin_health_names_a_sign_in_mismatch(backend, monkeypatch):
    app = _joined(backend, monkeypatch, sign_in="oidc")
    _health_answers(backend, monkeypatch, {"state": "connected", "words": "up", "signIn": "key"})
    page = _client(app).get("/admin/health").text
    assert 'data-events-health="misconfigured"' in page and "drishti.events.client.sign-in: id-token" in page


@pytest.mark.parametrize("answer,error,state,words", [
    ({"state": "connected", "words": "the events server answers (UP)", "url": "https://events.test"}, None, "connected", "answers (UP)"),
    ({"state": "unreachable", "words": "the events server cannot be reached: refused"}, None, "unreachable", "cannot be reached"),
    ({"state": "off", "words": "this instance has not joined Drishti Events"}, None, "off", "cannot connect until the server joins"),
    ({"state": "connected", "words": "up", "signIn": "key"}, None, "connected", "the application key (key mode)"),
    (None, BackendError(404, "DRS-5040", "no route"), "off", "has no Events client"),
    (None, BackendError(503, "DRS-5003", "server down"), "unreachable", "server down"),
])
def test_admin_health_shows_what_the_servers_events_client_finds(backend, monkeypatch, answer, error, state, words):
    app = _joined(backend, monkeypatch)
    _health_answers(backend, monkeypatch, answer, error)
    page = _client(app).get("/admin/health").text
    assert f'data-events-health="{state}"' in page and words in page and "wss://events.test/events" in page

# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
