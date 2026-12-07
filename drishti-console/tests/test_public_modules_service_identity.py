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
"""The server names the modules it runs to the console's service identity and to signed-in people only (``/public/about``'s ``modules`` and
``/public/modules/*``): the console reads them as its service identity, and nothing else of it changes."""
from __future__ import annotations

import asyncio

import httpx

from core.backend_watch import BackendWatch
from core.module_parts import ModuleParts


class _Ident:
    def headers(self) -> dict:
        return {"Authorization": "Bearer service-token"}


def test_the_module_parts_are_asked_for_as_the_service_identity(tmp_path):
    seen = []

    class Backend:
        async def public(self, path, raw=False, timeout=30.0, ident=None):
            seen.append((path, ident))
            return {"modules": [], "fingerprint": "f"}

    parts = ModuleParts(tmp_path / "parts", tmp_path, 0.0)
    parts.ident = lambda: _Ident()
    asyncio.run(parts.refresh(Backend(), force=True))
    assert seen and all(isinstance(i, _Ident) for _, i in seen)


def test_the_backend_watch_probe_sends_the_service_identity(monkeypatch):
    sent = {}

    def handler(request: httpx.Request) -> httpx.Response:
        sent["authorization"] = request.headers.get("authorization")
        return httpx.Response(200, json={"modules": ["a"]})

    real = httpx.AsyncClient
    monkeypatch.setattr(httpx, "AsyncClient", lambda **kw: real(transport=httpx.MockTransport(handler), **{k: v for k, v in kw.items() if k != "trust_env"}))
    watch = BackendWatch([], 5.0, 2.0)
    watch.ident = lambda: _Ident()
    assert asyncio.run(watch.probe("http://server")) == {"modules": ["a"]}
    assert sent["authorization"] == "Bearer service-token"
    sent.clear()
    watch.ident = None
    asyncio.run(watch.probe("http://server"))
    assert sent["authorization"] is None


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
