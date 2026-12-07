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
"""The service credential of the tools that read the server's module lists (tools/servicecred.py): with sign-in on, doctor, the SDK harness and
the container smoke get the lists through it; with none configured they say what is missing, in words."""
from __future__ import annotations

import base64
import hashlib
import hmac
import http.server
import json
import sys
import threading
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))
import doctor  # noqa: E402
import sdk_harness  # noqa: E402
import servicecred  # noqa: E402
from drillkit import container_smoke  # noqa: E402

KEY = "unit-test-token-secret-0123456789abcdef"


def _verified(auth: str, key: str) -> dict | None:
    """What the server does: the bearer's signature under the shared secret, then its claims."""
    if not auth.startswith("Bearer "):
        return None
    head, claims, sig = auth[7:].split(".")
    want = base64.urlsafe_b64encode(hmac.new(key.encode(), f"{head}.{claims}".encode(), hashlib.sha256).digest()).rstrip(b"=").decode()
    if not hmac.compare_digest(sig, want):
        return None
    return json.loads(base64.urlsafe_b64decode(claims + "=" * (-len(claims) % 4)))


@pytest.fixture()
def signin_server():
    """A stand-in for a server with sign-in on: the module lists only to the console's service identity."""
    class H(http.server.BaseHTTPRequestHandler):
        def do_GET(self):
            who = _verified(self.headers.get("Authorization", ""), KEY)
            if not who or "service" not in who.get("roles", []):
                self.send_response(401)
                self.end_headers()
                return
            body = json.dumps({"product": "Drishti", "modules": ["core", "risk"], "profile": "demo"} if self.path == "/public/about"
                              else {"modules": [{"id": "core"}, {"id": "risk"}]}).encode()
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.end_headers()
            self.wfile.write(body)

        def log_message(self, *a):
            pass

    srv = http.server.ThreadingHTTPServer(("127.0.0.1", 0), H)
    threading.Thread(target=srv.serve_forever, daemon=True).start()
    yield f"http://127.0.0.1:{srv.server_address[1]}"
    srv.shutdown()


def test_the_credential_is_the_consoles_service_identity():
    h = servicecred.headers({servicecred.SECRET: KEY})
    claims = _verified(h["Authorization"], KEY)
    assert claims["sub"] == "console" and claims["roles"] == ["service"]
    assert servicecred.headers({}) == {}


def test_doctor_reads_the_module_list_through_the_credential(signin_server, monkeypatch):
    monkeypatch.setenv(servicecred.SECRET, KEY)
    assert doctor.loaded_modules(doctor._opener(), signin_server) == ["core", "risk"]
    assert doctor.server_says_demo(doctor._opener(), signin_server)


def test_doctor_without_a_credential_says_what_is_missing(signin_server, monkeypatch):
    monkeypatch.delenv(servicecred.SECRET, raising=False)
    with pytest.raises(servicecred.Refused) as e:
        doctor.loaded_modules(doctor._opener(), signin_server)
    assert servicecred.SECRET in str(e.value) and "no service credential is configured" in str(e.value)


def test_doctor_with_the_wrong_secret_says_so_without_printing_it(signin_server, monkeypatch):
    monkeypatch.setenv(servicecred.SECRET, "another-secret-0123456789abcdef0123")
    with pytest.raises(servicecred.Refused) as e:
        doctor.loaded_modules(doctor._opener(), signin_server)
    assert "not the token secret this server runs with" in str(e.value) and "another-secret" not in str(e.value)


def test_the_sdk_harness_get_carries_the_credential(signin_server):
    assert sdk_harness.get(signin_server + sdk_harness.ABOUT)[0] == 401
    status, body = sdk_harness.get(signin_server + sdk_harness.ABOUT, headers=servicecred.headers({servicecred.SECRET: KEY}))
    assert status == 200 and json.loads(body)["modules"] == ["core", "risk"]


def test_the_container_smoke_reads_the_kernel_answers_through_the_credential(signin_server, monkeypatch):
    monkeypatch.setattr(container_smoke, "SECRETS", {servicecred.SECRET: KEY})
    assert container_smoke.answers(signin_server) == {"modules": ["risk"], "manifests": ["risk"]}
    assert container_smoke.modules_up(signin_server)
    monkeypatch.setattr(container_smoke, "SECRETS", {})
    with pytest.raises(SystemExit) as e:
        container_smoke.answers(signin_server)
    assert "no service credential is configured" in str(e.value)


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
