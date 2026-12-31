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

"""A module's API proxy under test (core/module_api.py, KERNEL_AND_MODULES.md section 9.5): a module's console part hosted by the console without
a server (:func:`host`), and the server's side of a call (:class:`Calls`): what the console asked on the server as the person, and the answer
the stand-in gives, streamed as the real one is."""
from __future__ import annotations

import dataclasses
import time
from pathlib import Path

import httpx

from core.module_parts import EMPTY, ModuleParts, Snapshot

WEB = Path(__file__).resolve().parents[1] / "web"
REPO = Path(__file__).resolve().parents[2]


def module_folder(tmp_path: Path, mid: str, plugin: str) -> Path:
    """A module folder (module.yaml and console/plugin.yaml) holding ``plugin``."""
    folder = tmp_path / "modules" / mid
    (folder / "console").mkdir(parents=True, exist_ok=True)
    (folder / "module.yaml").write_text(f"format: 1\nid: {mid}\nversion: 1.0.0\ntitle: {mid}\n", encoding="utf-8")
    (folder / "console" / "plugin.yaml").write_text(plugin, encoding="utf-8")
    return folder


def host(app, monkeypatch, tmp_path: Path, *folders: Path) -> ModuleParts:
    """The console app hosting the console parts of these module folders (as the server hands them over), for one test."""
    parts = ModuleParts(tmp_path / "parts", WEB, 1e9)
    found, refused = {}, {}
    for f in folders:
        parts._read(f.name, f, "server", found, refused)
    assert not refused, refused
    for mid, part in list(found.items()):          # the server's table holds each word a route declares as an open door (a stand-in for it)
        words = {("word", r.function.upper()): {"module": mid, "kind": "word", "id": r.function.upper(), "state": "open"}
                 for r in part.routes if r.function}
        hooks = {("hook", t.route): {"module": mid, "kind": "hook", "id": t.route, "state": "open", "address": f"/m/{mid}{part.route(t.route).path}"}
                 for t in (part.hooks.type_ahead if part.hooks else ()) if t.route and part.route(t.route) is not None}   # as DeclaredDoors.hooks
        found[mid] = dataclasses.replace(part, doors={**words, **hooks, **part.doors})
    parts.snapshot = Snapshot(found, {}, {}, "test")
    parts._checked = time.monotonic()
    monkeypatch.setitem(app.state._state, "module_parts", parts)           # a State is patched through its dict
    monkeypatch.setattr(app.state.editions.modules, "parts", parts)
    return parts


class Upstream:
    """The server's streamed answer, as ``BackendClient.open_stream`` hands it over."""

    def __init__(self, body: bytes = b"{}", status: int = 200, media: str = "application/json", **headers):
        self.status_code = status
        self.headers = httpx.Headers({"content-type": media, **{k.replace("_", "-"): v for k, v in headers.items()}})
        self.body = body
        self.closed = False

    async def aiter_bytes(self):
        for i in range(0, max(len(self.body), 1), 8):         # in pieces: it is streamed, never held whole
            yield self.body[i:i + 8]

    async def aclose(self):
        self.closed = True


class Calls:
    """What the console asked of the server (``open_stream``): ``(method, path, user, params, body, headers)`` each; ``answer`` makes the reply."""

    def __init__(self, backend, monkeypatch, answer=None):
        self.sent: list[tuple] = []
        self.answer = answer or (lambda method, path: Upstream(b'{"ok": 1}'))

        async def open_stream(method, path, ident, *, params=None, content=None, headers=None, read_timeout=None):
            self.sent.append((method, path, getattr(ident, "user", None), list(params or []), content, dict(headers or {}), read_timeout))
            got = self.answer(method, path)
            if isinstance(got, Exception):
                raise got
            return got
        monkeypatch.setattr(backend, "open_stream", open_stream, raising=False)

    def last(self) -> tuple:
        return self.sent[-1]


#: a neutral module's console part with a declared API (a domain application's own is its tests): GET /scope and its contributions
REPORTS_PLUGIN = """format: 2
title: Reports
routes:
  - {id: home, path: /, page: home.html, title: Reports}
api:
  prefix: reports
  proxy:
    - GET /scope
    - GET /scope/contributions
"""


def host_reports(app, monkeypatch, tmp_path: Path) -> ModuleParts:
    """The console hosting the neutral ``reports`` module (:data:`REPORTS_PLUGIN`): its declared API answers at /m/reports/api/."""
    return host(app, monkeypatch, tmp_path, module_folder(tmp_path, "reports", REPORTS_PLUGIN))
