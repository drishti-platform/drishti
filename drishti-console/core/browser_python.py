# Project Drishti · Any data. Any domain. One grammar.
#
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
# All rights reserved.
#
# PROPRIETARY AND CONFIDENTIAL.
#
# This file is the confidential and proprietary property of Ashutosh Sinha.
# Copying, use, modification, distribution or disclosure of this
# file, via any medium, is strictly prohibited except with the express prior
# written permission of the copyright holder.
#
# See the LICENSE file in the root of this repository.

"""Python in the browser for previews (Drishti Elements' ``drishti-python``, preview; design PY-0): the console's side.

A module ships a browser function as one plain ``.py`` file and a declaration under ``browser.python`` of its ``module.yaml``. The console:

* **checks** each declaration and file (``problems``: the review rules' one home is the Drishti API's SDK, ``drishti_sdk._browser_python``,
  also run by ``drishti.py module check`` on a module folder; an SDK without them leaves browser Python off): the syntax tree
  imports only ``math``, ``numpy``, ``scipy.*`` and a short pure standard-library list; no ``js``, ``pyodide``, ``os``, ``sys``, ``io``,
  ``importlib``, ``ctypes``; no ``eval``, ``exec``, ``compile``, ``open``, ``__import__``; no module state besides constants; the file at most
  20 KB with one public function of the declared name whose parameters are the declaration's ``in``; vectors present; a known kind for every
  value. A refused function is left out of the table, said once in the log;
* **serves** an accepted file at ``/static/modules/<id>/<sha256>/<file>`` (immutable: the address names the content), and nothing else of
  the module's ``browser/`` folder;
* **hands the page the table** (``GET /api/elements/python``: the runtime's address, the worker's and the functions: name, url, sha256,
  packages, in, out, timeoutMs, mirrors), a host-set option: a page or a Sutra cannot name a file.

Off unless ``elements.python.enabled`` (then the worker's address, the table and the files answer 404). The runtime is Calc's
(``/pyodide/<version>/``, installed by ``python tools/drishti.py calc install``). Every figure the browser computes is a preview: no route
that stores, exports, pins, approves or checks a limit takes a figure from the page (server-computes-risk)."""
from __future__ import annotations

import hashlib
import logging
from pathlib import Path

LOG = logging.getLogger("drishti.console.browser_python")

try:                                       # the review rules' one home: the Drishti API's SDK (drishti_sdk/_browser_python.py, from 1.3.0)
    from drishti_sdk._browser_python import problems
except ImportError:                        # an older SDK has no rules: nothing is served (fail closed), said once at start
    problems = None
    LOG.warning("browser python: off: the Drishti API SDK on the path has no review rules (drishti_sdk._browser_python, drishti-client 1.3.0 or "
                "later): put the Drishti API wheel this Drishti names in its lib folder")


def rules_present() -> bool:
    """True when the SDK on the path holds the review rules; without them no browser function is served."""
    return problems is not None


def enabled(settings) -> bool:
    """On when ``elements.python.enabled`` says so and the review rules are there (an SDK without them leaves it off)."""
    return rules_present() and str(settings.get("elements.python.enabled", False)).lower() in ("true", "1", "yes", "on")


def table_id(module_id: str) -> str:
    """A module id as the runner's function names write it (Elements: ``<module>.<function>``, whose module part takes no ``_``): ``_`` as ``-``."""
    return str(module_id).replace("_", "-")


class Functions:
    """The accepted browser functions of the active modules: the table a page gets and the files served. Rebuilt when the module parts change."""

    def __init__(self):
        self._key = None
        self._table: list[dict] = []
        self._files: dict[tuple[str, str, str], Path] = {}

    def refresh(self, parts) -> None:
        """Rebuilds the table when the module parts changed; a module whose declarations cannot be read is left out alone, said in the log."""
        key = getattr(getattr(parts, "snapshot", None), "fingerprint", None)
        if key is not None and key == self._key:
            return
        table, files = [], {}
        named: set[str] = set()
        if not rules_present():                               # no rules, nothing accepted: fail closed
            self._table, self._files, self._key = table, files, key
            return
        for p in sorted((getattr(getattr(parts, "snapshot", None), "parts", None) or {}).values(), key=lambda p: p.id):
            try:
                rows, held = self._module(p)
            except Exception as e:  # noqa: BLE001 - one module's broken declarations never take the other modules' functions down
                LOG.warning("browser python: module %s left out: %s", getattr(p, "id", "?"), type(e).__name__)
                continue
            for row in rows:
                if row["name"] in named:                      # two module ids that read alike once _ is -: the second is left out
                    LOG.warning("browser python: %s left out: another module's function has that name", row["name"])
                    continue
                named.add(row["name"])
                table.append(row)
            files.update(held)
        self._table, self._files, self._key = table, files, key

    @staticmethod
    def _module(p) -> tuple[list[dict], dict]:
        """One module's accepted functions (its table rows) and their files."""
        folder = Path(p.folder)
        manifest = {"browser": getattr(p, "browser", None) or {}}      # read once by core/module_parts.py from the server's copy of the part
        rows, files = [], {}
        browser = manifest.get("browser") if isinstance(manifest, dict) else None
        entries = {str(d.get("name")): d for d in (browser.get("python") or []) if isinstance(d, dict)} \
            if isinstance(browser, dict) and isinstance(browser.get("python") or [], list) else {}
        for name, why in problems(folder, manifest).items():
            if why or name not in entries:
                LOG.warning("browser python: %s.%s left out: %s", p.id, name, "; ".join(why) or "unreadable")
                continue
            d = entries[name]
            data = (folder / d["file"]).read_bytes()
            sha = hashlib.sha256(data).hexdigest()
            files[(p.id, sha, d["file"])] = folder / d["file"]
            rows.append({"name": f"{table_id(p.id)}.{name}", "module": p.id, "url": f"/static/modules/{p.id}/{sha}/{d['file']}", "sha256": sha,
                         "file": d["file"], "packages": list(d.get("packages") or []), "in": dict(d.get("in") or {}), "out": d["out"],
                         "timeoutMs": d.get("timeoutMs", 2000), "mirrors": d.get("mirrors")})
        return rows, files

    def table(self) -> list[dict]:
        return list(self._table)

    def file(self, module: str, sha: str, path: str) -> Path | None:
        """The file of an accepted function at that address, or None."""
        return self._files.get((module, sha, path))
