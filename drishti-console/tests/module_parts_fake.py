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
"""A stand-in for the server's module registry as the console reads it (KERNEL_AND_MODULES.md sections 4.7 and 12): the SDK archetype's
``.dmod`` console part (``drishti-api/java/drishti-module-archetype``, the module ``greeter``, word GREETER), installed, removed or switched off
like the deploy API does, served at ``/public/modules/console`` and its zip, with ``/modules/needs`` and ``/modules/route`` answered the
way the server does (a saved item that names the module's kind or word needs it while it is gone)."""
from __future__ import annotations

import logging
import io
import zipfile
from pathlib import Path

import api_client_home
import server_answers

ROOT = Path(__file__).resolve().parents[2]
ARCHETYPE = api_client_home.home() / "java" / "drishti-module-archetype" / "src" / "main" / "resources" / "archetype-resources"   # the drishti-api checkout (DRISHTI_API_HOME)
LOG = logging.getLogger(__name__)
FILL = {"${artifactId.toUpperCase()}": "GREETER", "${artifactId}": "greeter", "${version}": "1.0.0", "${groupId}": "com.example",
        "${domain}": "testing", "${package}": "com.example.greeter"}


def archetype_zip(extra: dict[str, bytes] | None = None) -> bytes:
    """The archetype's package as the server hands its console part over (module.yaml, console/, docs/), the placeholders filled."""
    out = io.BytesIO()
    with zipfile.ZipFile(out, "w") as z:
        for f in sorted(ARCHETYPE.rglob("*")):
            rel = f.relative_to(ARCHETYPE).as_posix()
            if not f.is_file() or rel in (extra or {}) or not (rel == "module.yaml" or rel.startswith(("console/", "docs/"))):
                continue
            text = f.read_text(encoding="utf-8")
            for k, v in FILL.items():
                text = text.replace(k, v)
            z.writestr(rel, text)
        for rel, data in (extra or {}).items():
            z.writestr(rel, data)
    return out.getvalue()


class Registry:
    """The cluster's word on the module: ``active``, ``off``, ``removed`` or None (never installed)."""

    CLAIMS = ["API prefix /api/v1/greeter", "function GREETER", "kind greeter-greeting"]

    def __init__(self, extra: dict[str, bytes] | None = None):
        self.state: str | None = None
        self.version = "1.0.0"
        self.extra = extra
        self.chash: str | None = "a" * 64      # the SHA-256 of the package's DMOD.MF the server lists; None: a development folder
        self.fetched = 0                       # how often the zip was handed over

    def listing(self) -> dict:
        if self.state is None:
            return {"modules": [], "fingerprint": "0"}
        return {"modules": [{"id": "greeter", "version": self.version, "state": self.state, "title": "greeter", "console": self.state == "active",
                             "claims": self.CLAIMS, "contentHash": self.chash}], "fingerprint": self.state}

    def listed(self, app, monkeypatch=None) -> None:
        """The installation's answer lists the module, as the server's lists an installed package beside the shipped ones (a module the
        answer does not list draws no menu or card: core/menus.py module_active)."""
        eds = app.state.editions
        row = {"id": "greeter", "title": "greeter", "domain": "testing", "words": ["GREETER"], "features": [], "loaded": True,
               "state": "active", "version": self.version}
        mods = {**(eds.server_modules or {}), "greeter": row}
        (monkeypatch.setattr if monkeypatch is not None else setattr)(eds, "server_modules", mods)

    @staticmethod
    async def _shipped(shipped, path):
        """The server's own shipped modules' list. It is read through the server jar in lib/ (``drishti.py build jar``); on a checkout with
        no jar built (a lane's worktree) the tests of this stand-in module still run: they are about the deployed module, so it is the only one
        listed, and the missing jar is said here, not hidden (the shipped modules' own parts are tested where a jar is built)."""
        if shipped is None:
            return {"modules": [], "fingerprint": ""}
        from resolved import Unbuilt
        try:
            return await shipped(path)
        except Unbuilt as e:
            LOG.warning("no server jar: only the stand-in module is listed (%s)", str(e)[:120])
            return {"modules": [], "fingerprint": "no-jar"}

    def install(self, backend, monkeypatch) -> None:
        from core.backend import BackendError

        shipped = getattr(backend, "public", None)              # the server's own shipped modules beside the deployed one

        async def public(path, raw=False, timeout=30.0):
            if path == "/public/modules/console":
                mine = self.listing()
                theirs = await self._shipped(shipped, path)
                return {"modules": mine["modules"] + [m for m in theirs["modules"] if m["id"] != "greeter"],
                        "fingerprint": f"{mine['fingerprint']}|{theirs['fingerprint']}"}
            if path == "/public/modules/doors":
                theirs = await self._shipped(shipped, path) if shipped is not None else {"doors": []}
                mine = []
                if self.state == "active":
                    import tempfile
                    import zipfile as _z
                    with tempfile.TemporaryDirectory(prefix="greeter-doors-") as d:     # the package as a folder: the server's rule reads it
                        with _z.ZipFile(io.BytesIO(archetype_zip(self.extra))) as z:
                            z.extractall(d)
                        mine = server_answers.doors_of(Path(d))
                rows = mine + [r for r in theirs.get("doors") or [] if r.get("module") != "greeter"]
                return {"doors": rows, "missing": [r for r in rows if r["state"] == "missing"], "counts": {}}
            if path == f"/public/modules/console/greeter/{self.version}" and self.state == "active":
                self.fetched += 1
                return archetype_zip(self.extra)
            if shipped is not None and not path.startswith("/public/modules/console/greeter/"):
                return await shipped(path, raw=raw, timeout=timeout)
            raise BackendError(404, "DRS-4040", path)

        before = backend._send

        async def send(method, path, ident=None, **kw):
            if path == "/modules/needs":
                gone = self.state == "off"
                words = "needs module greeter (off)"
                return {"needs": {i["id"]: [{"module": "greeter", "title": "greeter", "state": self.state, "words": words}]
                                  for i in kw["json"]["items"] if gone and ("greeter-greeting" in i["text"] or "GREETER" in i["text"])}}
            if path == "/modules/route":
                status = {"active": 200, "off": 404}.get(self.state or "", 404)
                return {"status": status, "module": "greeter" if self.state else None, "title": "greeter", "state": self.state}
            return await before(method, path, ident, **kw)

        put = (lambda o, n, v: monkeypatch.setattr(o, n, v, raising=False)) if monkeypatch is not None else setattr   # None: a stand-in of its own
        put(backend, "public", public)
        put(backend, "_send", send)

        async def sutras(ident=None):
            return [{"name": "greetings-board", "kind": "greeter-greeting", "latest": 2}]
        put(backend, "sutras", sutras)
