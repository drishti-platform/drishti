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

"""The console edge of GenUI code panels (GenUI L3 contract 1.0, section 4.6; core/sandbox_edge.py, routes/sandbox_routes.py): the sandbox host
answers only ``GET /frame/v1/<token>``, forwarded with no identity and relayed exactly (no console policy, no ``Set-Cookie``, no other
header); every other path or method there is ``404 FRAME-404``; a frame request that is not a cross-site iframe load, or that carries a cookie
or an authorisation header, is ``403 FRAME-403`` whatever the server says; the console host answers ``404`` to ``/frame/``; the page policy
names the sandbox's frames only while the server's status is ok; the four calls go to the server as the person, refused at the edge when
they do not come from a page of this console, over 1 MB or not JSON; the server's 429 stays a 429; the session cookie is host-only."""
import re
from pathlib import Path

import pytest

from core.backend import BackendError

SANDBOX = "https://sbx.example.test"
TOKEN = "eyJ2IjoxfQ.c2lnbmF0dXJl"
FRAME_HEADERS = [("Content-Type", "text/html; charset=utf-8"), ("Cache-Control", "no-store"), ("Referrer-Policy", "no-referrer"),
                 ("X-Content-Type-Options", "nosniff"), ("Cross-Origin-Opener-Policy", "same-origin"), ("Permissions-Policy", "camera=()"),
                 ("Content-Security-Policy", "default-src 'none'; frame-ancestors http://testserver"),
                 ("Set-Cookie", "JSESSIONID=x; Path=/"), ("X-Powered-By", "server"), ("Vary", "Origin")]
CROSS = {"sec-fetch-site": "cross-site", "sec-fetch-dest": "iframe"}


@pytest.fixture
def sandbox_on(client, backend, monkeypatch):
    """The server's status pinned as ok for the sandbox origin, and a server that records each frame request it is asked."""
    seen = []

    async def frame(token, facts):
        seen.append((token, dict(facts)))
        if token == "used.token":
            return 409, [("Content-Type", "text/plain; charset=utf-8"), ("Cache-Control", "no-store")], b"FRAME-409"
        return 200, FRAME_HEADERS, b"<!DOCTYPE html><html><body>frame</body></html>"
    monkeypatch.setattr(backend, "sandbox_frame", frame, raising=False)
    client.app.state.sandbox_status = {"answer": {"ok": True, "origin": SANDBOX, "contract": "1.0", "browsers": []}, "pinned": True}
    yield seen
    client.app.state.sandbox_status = {}


def frame_get(client, path=f"/frame/v1/{TOKEN}", headers=None, method="GET"):
    return client.request(method, "https://sbx.example.test" + path, headers={**CROSS, **(headers or {})})


def test_the_sandbox_host_serves_the_frame_exactly_and_adds_nothing(client, sandbox_on):
    r = frame_get(client)
    assert r.status_code == 200 and r.text.startswith("<!DOCTYPE html>")
    names = {k.lower() for k in r.headers.keys()} - {"content-length"}
    assert names == {"content-type", "cache-control", "referrer-policy", "x-content-type-options", "cross-origin-opener-policy", "permissions-policy",
                     "content-security-policy"}, names
    assert r.headers["content-security-policy"] == "default-src 'none'; frame-ancestors http://testserver", "the server's policy, not the console's"
    assert "set-cookie" not in r.headers and "x-frame-options" not in r.headers
    assert r.headers["cache-control"] == "no-store"
    token, facts = sandbox_on[0]
    assert token == TOKEN
    assert facts == {"X-Drishti-Frame-Site": "cross-site", "X-Drishti-Frame-Dest": "iframe", "X-Drishti-Frame-Cookie": "0", "X-Drishti-Frame-Auth": "0"}


def test_the_sandbox_host_answers_nothing_else(client, sandbox_on):
    for path in ("/", "/login", "/static/js/drishti_calc-worker.js", "/api/genui/sandbox/status", "/frame/v1/", "/frame/v2/" + TOKEN, "/frame/" + TOKEN,
                 "/frame/v1/a/b", "/api/v1/genui/sandbox/frame/" + TOKEN,
                 "/frame/v1/nodot", "/frame/v1/a..b", "/frame/v1/..", "/frame/v1/.a", "/frame/v1/a.", "/frame/v1/a.b.c"):   # payload.signature only
        r = frame_get(client, path)
        assert r.status_code == 404 and r.text == "FRAME-404" and "set-cookie" not in r.headers, path
    for method in ("POST", "PUT", "DELETE", "HEAD", "OPTIONS"):
        r = frame_get(client, method=method)
        assert r.status_code == 404 and "set-cookie" not in r.headers, method
    assert frame_get(client, f"/frame/v1/{TOKEN}?x=1").status_code == 404
    assert sandbox_on == [], "none of these reached the server"


@pytest.mark.parametrize("headers", [{"sec-fetch-site": "same-site"}, {"sec-fetch-site": "same-origin"}, {"sec-fetch-dest": "document"},
                                     {"cookie": "drishti_session=abc"}, {"authorization": "Bearer abc"}])
def test_a_frame_request_that_is_not_a_bare_cross_site_iframe_is_refused(client, sandbox_on, headers):
    r = frame_get(client, headers=headers)
    assert r.status_code == 403 and r.text == "FRAME-403" and "set-cookie" not in r.headers
    _, facts = sandbox_on[0]
    assert facts["X-Drishti-Frame-Cookie"] == ("1" if "cookie" in headers else "0"), "the facts go to the server, which checks and audits again"
    assert facts["X-Drishti-Frame-Auth"] == ("1" if "authorization" in headers else "0")


def test_a_refusal_of_the_server_is_relayed_as_it_came(client, sandbox_on):
    r = frame_get(client, "/frame/v1/used.token")
    assert r.status_code == 409 and r.text == "FRAME-409" and r.headers["content-type"].startswith("text/plain")


def test_the_console_host_refuses_frame_paths(client, sandbox_on):
    for path in ("/frame/v1/" + TOKEN, "/frame", "/frame/"):
        assert client.get(path).status_code == 404, path
    assert sandbox_on == []


def test_without_a_known_sandbox_the_console_is_itself(client, backend, monkeypatch):
    client.app.state.sandbox_status = {"answer": {}, "pinned": True}
    try:
        assert client.get("/frame/v1/" + TOKEN).status_code == 404
        assert "frame-src 'self';" in client.get("/").headers["content-security-policy"]
    finally:
        client.app.state.sandbox_status = {}


def test_until_the_status_is_known_every_request_is_503_never_the_console(client, backend, monkeypatch):
    """Before the first status answer the sandbox host cannot be told from the console's, so nothing is the console's."""
    asked = []

    async def down(ident):
        asked.append(ident)
        raise ConnectionError("the server is not up")
    monkeypatch.setattr(backend, "sandbox_status", down, raising=False)
    client.app.state.sandbox_status = {}
    try:
        for host in ("https://sbx.example.test", "http://testserver"):
            for path in ("/", "/static/js/drishti_app.js", "/pyodide/314.0.7/pyodide.mjs", "/frame/v1/" + TOKEN):
                r = client.get(host + path)
                assert r.status_code == 503 and r.text.startswith("SANDBOX-503"), (host, path)
        assert asked, "the first request asks the server at once"
        page = client.get("/v/desk/NOPE", headers={"accept": "text/html,*/*"})     # a browser is told in words, with nothing of the console's
        assert page.status_code == 503 and "data-server-watch" in page.text and "not reachable" in page.text
        assert "<script" not in page.text and "/static/" not in page.text and "set-cookie" not in page.headers
        assert client.post("/launcher/stop").status_code != 503            # the launcher's stop is always passed
        assert client.get("/healthz").status_code != 503                    # liveness is passed (no supervisor restart)
        assert client.get("/readyz").status_code == 503                     # readiness waits with every page

        async def none(ident):
            from core.backend import BackendError
            raise BackendError(404, "DRS-404", "not found")
        monkeypatch.setattr(backend, "sandbox_status", none, raising=False)
        client.app.state.sandbox_status = {}
        assert client.get("/").status_code != 503                          # no such route: known, no sandbox, the console is itself
        assert "frame-src 'self';" in client.get("/").headers["content-security-policy"]
        monkeypatch.setattr(backend, "sandbox_status", down, raising=False)
        client.app.state.sandbox_status = {**client.app.state.sandbox_status, "next": 0.0}
        assert client.get("/").status_code != 503                          # a later failure keeps the known answer
    finally:
        client.app.state.sandbox_status = {}


def test_the_page_policy_names_the_sandbox_frames_only_while_its_status_is_ok(client, sandbox_on):
    csp = client.get("/").headers["content-security-policy"]
    assert f"frame-src 'self' {SANDBOX}/frame/;" in csp
    rest = csp.replace(f" {SANDBOX}/frame/", "")
    from core.app import CSP
    assert rest == CSP, "nothing else of the policy changes"
    client.app.state.sandbox_status = {"answer": {"ok": False, "origin": SANDBOX, "code": "BR-503"}, "pinned": True}
    assert client.get("/").headers["content-security-policy"] == CSP


# ---- the four calls -------------------------------------------------------------------------------------------------------------------

def server(backend, monkeypatch, calls, answer=None, error=None):
    async def send(method, path, ident=None, **kw):
        calls.append((method, path, kw.get("json"), dict(kw.get("headers") or {}), ident))
        if error is not None:
            raise error
        if path == "/genui/sandbox/status":
            return {"ok": True, "contract": "1.0", "origin": SANDBOX, "browsers": [{"family": "chromium", "min": 156}]}
        return answer or {"ok": True}
    monkeypatch.setattr(backend, "_send", send, raising=False)


SAME = {"origin": "http://testserver", "sec-fetch-site": "same-origin", "content-type": "application/json"}
MOUNT = {"app": "limits", "version": "0123456789abcdef0123456789abcdef", "page": "list", "panel": "curve"}


def test_the_calls_go_to_the_server_as_the_person(client, backend, monkeypatch):
    calls = []
    server(backend, monkeypatch, calls, answer={"ok": True, "mid": "m"})
    st = client.get("/api/genui/sandbox/status")
    assert st.status_code == 200 and st.json()["origin"] == SANDBOX and st.headers["cache-control"] == "no-store"
    r = client.post("/api/genui/sandbox/mount", json=MOUNT, headers=SAME)
    assert r.status_code == 200 and r.json() == {"ok": True, "mid": "m"}
    method, path, body, headers, who = calls[-1]
    assert (method, path, body) == ("POST", "/genui/sandbox/mount", MOUNT)
    assert headers == {"X-Drishti-Page-Origin": "http://testserver"}, "the page's own origin, for the server to check"
    assert who is not None, "as the person"
    for call in ("bridge", "confirm"):
        r = client.post(f"/api/genui/sandbox/{call}", json={"x": 1}, headers=SAME)
        assert r.status_code == 200 and calls[-1][1] == f"/genui/sandbox/{call}" and calls[-1][3] == {}


def test_the_edge_refuses_calls_that_are_not_from_this_console(client, backend, monkeypatch):
    calls = []
    server(backend, monkeypatch, calls)
    for headers in ({**SAME, "sec-fetch-site": "cross-site"}, {**SAME, "sec-fetch-site": "same-site"}, {"content-type": "application/json"}):
        r = client.post("/api/genui/sandbox/bridge", json={"x": 1}, headers=headers)
        assert r.status_code == 200 and r.json()["code"] == "BR-403" and r.json()["ok"] is False, headers
    r = client.post("/api/genui/sandbox/bridge", json={"x": 1}, headers={**SAME, "origin": "https://evil.example"})
    assert r.status_code == 403, "another site's page: the console's own guard refuses it first"
    r = client.post("/api/genui/sandbox/bridge", content=b"x=1", headers={**SAME, "content-type": "text/plain"})
    assert r.json()["code"] == "BR-400"
    r = client.post("/api/genui/sandbox/bridge", content=b"{\"a\":\"" + b"x" * 1_048_577 + b"\"}", headers=SAME)
    assert r.status_code == 413 and r.json()["code"] == "BR-413"
    assert calls == []


def test_the_servers_rate_and_refusals_keep_their_meaning(client, backend, monkeypatch):
    calls = []
    e = BackendError(429, "BR-429", "too many")
    e.retry_after = "60"
    e.extra = {"ok": False, "code": "BR-429", "error": "too many reads"}
    server(backend, monkeypatch, calls, error=e)
    r = client.post("/api/genui/sandbox/bridge", json={"x": 1}, headers=SAME)
    assert r.status_code == 429 and r.json() == {"ok": False, "code": "BR-429", "error": "too many reads"} and r.headers["retry-after"] == "60"
    server(backend, monkeypatch, calls, error=BackendError(503, "DRS-5003", "backend unreachable"))
    r = client.post("/api/genui/sandbox/bridge", json={"x": 1}, headers=SAME)
    assert r.status_code == 200 and r.json()["code"] == "SBX-109"
    st = client.get("/api/genui/sandbox/status")
    assert st.status_code == 200 and st.json()["ok"] is False and st.json()["code"] == "SBX-109" and set(st.json()) >= {"contract", "origin", "browsers"}


# ---- the session cookie stays host-only (ruling (e) 3) -----------------------------------------------------------------------------

CONSOLE = Path(__file__).resolve().parent.parent


def test_no_console_cookie_names_a_domain():
    """A cookie with a Domain would ride to every sub-domain, the sandbox host among them when it is one: every cookie the console sets is host-only."""
    found = []
    for f in sorted([*CONSOLE.glob("core/**/*.py"), *CONSOLE.glob("routes/**/*.py"), *CONSOLE.glob("plugins/**/*.py")]):
        text = f.read_text(encoding="utf-8")
        for m in re.finditer(r"set_cookie\((?:[^()]|\([^()]*\))*\)", text, re.S):
            if re.search(r"\bdomain\s*=", m.group(0)):
                found.append(f"{f.relative_to(CONSOLE)}: {m.group(0)[:80]}")
        if re.search(r"(?i)['\"]domain['\"]\s*:", text) and "cookie" in text.lower() and "set_cookie" in text:
            found.extend(f"{f.relative_to(CONSOLE)}: {line.strip()[:80]}" for line in text.splitlines() if re.search(r"(?i)['\"]domain['\"]\s*:", line)
                         and "cookie" in line.lower())
    assert found == [], found


def test_the_session_cookie_set_at_sign_in_has_no_domain():
    text = (CONSOLE / "routes" / "auth_routes.py").read_text(encoding="utf-8")
    calls = re.findall(r"set_cookie\(auth\.cookie[^\n]*(?:\n[^\n]*){0,2}", text)
    assert calls and all("domain" not in c for c in calls)


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]


def test_the_watch_s_answer_teaches_a_worker_that_no_request_reached(client, backend, monkeypatch):
    """Each worker learns the status from its own watch of the server, without waiting for a request or for the retry pause."""
    import asyncio
    import time

    from core import sandbox_edge

    async def none(ident):
        from core.backend import BackendError
        raise BackendError(404, "DRS-404", "not found")
    monkeypatch.setattr(backend, "sandbox_status", none, raising=False)
    client.app.state.sandbox_status = {"next": time.monotonic() + 60}     # asked before the server was up: waiting to ask again
    try:
        asyncio.run(sandbox_edge.learn(client.app))
        assert sandbox_edge.known(client.app)
    finally:
        client.app.state.sandbox_status = {}
