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


"""Browser analytics for previews (Drishti Elements' ``drishti-analytics``, preview): the console's side.

The library runs a page's slices, groups and tails in one Web Worker over the first-party kernel of drishti-math (a WebAssembly file that
ships inside the pinned Elements, ``elements/drishti-analytics/kernel/``). Every figure it answers is a **preview**: the server computes risk,
and no route that stores, exports, pins, approves or checks a limit takes a figure from a page. The browser analytics never replaces a server
answer (additive: the server's figures stay).

The console:

* **gives the worker its policy** (core/app.py): ``default-src 'none'; script-src 'self' 'wasm-unsafe-eval'; connect-src <host><base>/static/
  <host><base>/api/v1/desktop/``: the worker may read static files (its Arrow reader, the kernel) and the desktop routes, nothing else. It runs
  our code and signed files without imports; no message carries code;
* **hands the page its host-set options** (``GET /api/elements/analytics``, routes/browser_analytics_routes.py): the worker's address, the
  kernel's address and SHA-256 (checked here against the vendored ``.sha256`` file; a mismatch leaves the kernel out), the accepted
  ``browser.wasm`` rows of the modules (none offered yet: they are read and checked here, and offered once a route serves their files),
  and the server's desktop policy for that person (``GET /api/v1/desktop/policy``).
  A page, a Sutra or generated code can name none of it.

Two switches, both needed: the console's ``elements.analytics.enabled`` (off as shipped: the worker's address and the options answer 404) and
the server's ``drishti.desktop.analytics.enabled`` (off: its policy answers 404, and so do the options). Nothing of a person is kept here:
the policy is asked per request, and the table of module files is one per process (files of installed modules, no person's data)."""
from __future__ import annotations

import hashlib
import logging
import re
from pathlib import Path


from core import elements_pin

LOG = logging.getLogger("drishti.console.browser_analytics")

LIBRARY = "elements/drishti-analytics"
#: the worker, under the pinned Elements (core/app.py ANALYTICS_WORKER names the same address)
WORKER_PATH = LIBRARY + "/drishti_analytics-worker.js"
#: the first-party kernel, vendored into Elements by hash from drishti-math (Elements' kernel/drishti_kernel.md)
KERNEL_PATH = LIBRARY + "/kernel/drishti_kernel.wasm"
#: the only /api routes the worker may reach (the server's desktop grants, forwarded under the person's session)
DESKTOP = "/api/v1/desktop/"

SHA = re.compile(r"^[0-9a-f]{64}$")
FUNCTION = re.compile(r"^[a-z][a-z0-9_]{0,47}$")      # the names of a file's drishti.abi table
WASM_MAGIC = b"\x00asm\x01\x00\x00\x00"                # a WebAssembly binary module, version 1
MAX_FILE_BYTES = 16 * 1024 * 1024                      # the limits of a browser file (the packager's checker holds the full static rules)
MAX_FILES = 8
MAX_FUNCTIONS = 64
MAX_MEMORY_MB = 1024                                   # the declared maximum memory of a browser file, at most 1 024 MiB


def enabled(settings) -> bool:
    return str(settings.get("elements.analytics.enabled", False)).lower() in ("true", "1", "yes", "on")


def worker_url() -> str:
    return elements_pin.URL + "/" + WORKER_PATH


def kernel_url() -> str:
    return elements_pin.URL + "/" + KERNEL_PATH


class Kernel:
    """The vendored kernel's SHA-256, worked out from the bytes and held equal to the ``.sha256`` file beside it. Read again when the file
    changes (size or time); a missing library, file or hash file, or two hashes that differ, give None (said once in the log)."""

    def __init__(self, root: Path | None = None):
        self.root = Path(root) if root is not None else elements_pin.ROOT
        self._key = None
        self._sha: str | None = None

    def worker(self) -> bool:
        return (self.root / WORKER_PATH).is_file()

    def sha256(self) -> str | None:
        f = self.root / KERNEL_PATH
        try:
            st = f.stat()
        except OSError:
            return None
        key = (st.st_size, st.st_mtime_ns)
        if key == self._key:
            return self._sha
        sha = None
        try:
            data = f.read_bytes()
            stated = (f.with_name(f.name + ".sha256").read_text(encoding="utf-8").split() or [""])[0].lower()
        except OSError:
            data, stated = b"", ""
        actual = hashlib.sha256(data).hexdigest()
        if not data.startswith(WASM_MAGIC):
            LOG.warning("browser analytics: %s is not a WebAssembly file; the kernel is left out", KERNEL_PATH)
        elif not SHA.match(stated):
            LOG.warning("browser analytics: %s.sha256 is missing or not a SHA-256; the kernel is left out", KERNEL_PATH)
        elif stated != actual:
            LOG.warning("browser analytics: the kernel's SHA-256 is %s, its .sha256 file says %s; the kernel is left out", actual, stated)
        else:
            sha = actual
        self._key, self._sha = key, sha
        return sha


def row_problems(folder: Path, row) -> list[str]:
    """What one ``browser.wasm`` row of a module breaks (empty: nothing). The console checks only what it needs to serve the file and offer
    it: the shape, the file (inside the module, a WebAssembly file, at most 16 MiB) and its SHA-256; the packager's checker
    (``drishti.py module check``) holds the full static rules and the server refuses a module that breaks them."""
    if not isinstance(row, dict):
        return ["a row is not a mapping"]
    out = []
    name = str(row.get("file") or "")
    if not name or name.startswith("/") or "\\" in name or ".." in Path(name).parts or not name.endswith(".wasm"):
        return [f"file {name or '(none)'} is not a .wasm path inside the module"]
    fns = row.get("functions")
    if not isinstance(fns, list) or not fns or len(fns) > MAX_FUNCTIONS or not all(isinstance(f, str) and FUNCTION.match(f) for f in fns):
        out.append(f"{name}: functions must be 1..{MAX_FUNCTIONS} names [a-z][a-z0-9_]")
    elif len(set(fns)) != len(fns):
        out.append(f"{name}: a function is named twice")
    mem = row.get("maxMemoryMb")
    if isinstance(mem, bool) or not isinstance(mem, int) or not 1 <= mem <= MAX_MEMORY_MB:
        out.append(f"{name}: maxMemoryMb must be 1..{MAX_MEMORY_MB}")
    f = folder / name
    try:
        resolved_inside = f.resolve().is_relative_to(folder.resolve())
        size = f.stat().st_size if f.is_file() else -1
    except OSError:
        resolved_inside, size = False, -1
    if not resolved_inside or size < 0:
        return out + [f"{name}: no such file in the module"]
    if size > MAX_FILE_BYTES:
        return out + [f"{name}: larger than {MAX_FILE_BYTES // (1024 * 1024)} MiB"]
    data = f.read_bytes()
    if not data.startswith(WASM_MAGIC):
        out.append(f"{name}: not a WebAssembly file")
    sha = str(row.get("sha256") or "").lower()
    if sha and sha != hashlib.sha256(data).hexdigest():
        out.append(f"{name}: its SHA-256 is not the one the row states")
    return out


class Files:
    """The accepted ``browser.wasm`` rows of the hosted modules (the ``browser:`` section of the module's manifest): one table row per file and
    the files themselves, for ``/static/modules/<id>/<sha256>/<file>`` (served as ``application/wasm``, immutable: the address names the
    content). Rebuilt when the module parts change. The page gets only the rows of modules drawn for the person (the route filters)."""

    def __init__(self):
        self._key = None
        self._table: list[dict] = []
        self._files: dict[tuple[str, str, str], Path] = {}

    def refresh(self, parts) -> None:
        snapshot = getattr(parts, "snapshot", None)
        key = getattr(snapshot, "fingerprint", None)
        if key is not None and key == self._key:
            return
        table, files = [], {}
        for p in sorted((getattr(snapshot, "parts", None) or {}).values(), key=lambda p: p.id):
            try:
                rows, held = self._module(p)
            except Exception as e:  # noqa: BLE001 - one module's broken declarations never take the other modules' files down
                LOG.warning("browser analytics: module %s left out: %s", getattr(p, "id", "?"), type(e).__name__)
                continue
            table.extend(rows)
            files.update(held)
        self._table, self._files, self._key = table, files, key

    @staticmethod
    def _module(p) -> tuple[list[dict], dict]:
        folder = Path(p.folder)
        browser = getattr(p, "browser", None)      # the manifest's browser: section, read once by core/module_parts.py from the server's copy of the part
        wasm = browser.get("wasm") if isinstance(browser, dict) else None
        if not wasm:
            return [], {}
        if not isinstance(wasm, list) or len(wasm) > MAX_FILES:
            LOG.warning("browser analytics: module %s left out: browser.wasm must be a list of at most %d files", p.id, MAX_FILES)
            return [], {}
        rows, files = [], {}
        for row in wasm:
            why = row_problems(folder, row)
            if why:
                LOG.warning("browser analytics: a file of module %s left out: %s", p.id, "; ".join(why))
                continue
            name = row["file"]
            sha = hashlib.sha256((folder / name).read_bytes()).hexdigest()
            files[(p.id, sha, name)] = folder / name
            rows.append({"module": p.id, "file": name, "url": f"/static/modules/{p.id}/{sha}/{name}", "sha256": sha,
                         "functions": list(row["functions"]), "maxMemoryMb": row["maxMemoryMb"]})
        return rows, files

    def table(self) -> list[dict]:
        return [dict(r, functions=list(r["functions"])) for r in self._table]

    def file(self, module: str, sha: str, path: str) -> Path | None:
        """The accepted file at that address, or None (for the modules' static-file route)."""
        return self._files.get((module, sha, path))


def policy_of(answer) -> dict | None:
    """The page's part of the server's desktop policy (``GET /api/v1/desktop/policy``: enabled, caps, sources), or None when the server
    says the desktop is off or answers something else. Only the named fields pass: the page is told nothing the server did not say."""
    if not isinstance(answer, dict) or answer.get("enabled") is not True:
        return None
    caps = answer.get("caps") if isinstance(answer.get("caps"), dict) else {}
    sources = answer.get("sources") if isinstance(answer.get("sources"), list) else []
    return {"caps": {k: caps[k] for k in ("rows", "grantMb", "pageMb", "idleMinutes") if k in caps},
            "sources": [s for s in sources if isinstance(s, dict)]}
