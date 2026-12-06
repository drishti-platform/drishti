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

"""Boot with one module (or none) and check what came up: ``python -m drishti_sdk.run.harness start-check --home <install> ...``.
Standard library only.

    start-check --home <install> [--module a.dmod ...] [--distribution <name or file>] [--expect-module ID ...] [--only-modules]
                [--forbid-word WORD ...] [--first-party FILE] [--probe PATH ...] [--probe-defaults] [--leak-class identity|foreign] [--timeout 240]

It starts the install's server (``run.server``) on a free port with the modules given in a scratch folder, reads ``/public/about`` and
``/public/modules/manifests``, checks them against the expectations and the server log for a refused module, and with the probes reads the
catalogue answers and fails on any word of a leak class (``<home>/sdk/resources/leak-words.json``). Exit 0 every check passed, 1 a check
failed (each is printed), 2 the server did not start. The pure parts (the checks) are functions with their own tests."""
from __future__ import annotations

import argparse
import json
import re
import shutil
import sys
import urllib.error
import urllib.request
from pathlib import Path

from drishti_sdk import paths
from drishti_sdk.run.procs import LaunchError

__all__ = ["check", "leaks", "load_leak_words", "main", "not_ready_report", "probe_failures", "refused"]

ABOUT = "/public/about"
MANIFESTS = "/public/modules/manifests"


#: The catalogue answers a leak test reads: (method, path, required). A required one must answer 200; an optional one may be absent (404, 405, 501).
DEFAULT_PROBES = [("GET", "/api/v1/bi/catalogue", True), ("GET", "/api/v1/homes", True), ("GET", "/api/v1/admin/commands", True),
                  ("GET", "/api/v1/ui-kit", True), ("GET", "/api/v1/admin/lakes/tables", False), ("GET", "/api/v1/bi/reports/catalogue", False),
                  ("GET", "/api/v1/bi/home", False), ("GET", "/api/v1/me/console", False), ("GET", "/api/v1/admin/distributions", False),
                  ("GET", "/api/v1/command/suggest?q=", False), ("POST", "/api/v1/genui/fragments/search", False)]
def parse_probe(spec: str, required: bool) -> tuple[str, str, bool]:
    """``/path`` (GET) or ``POST:/path`` -> (method, path, required)."""
    method, _, rest = spec.partition(":") if spec[:5].upper() == "POST:" else ("GET", "", spec)
    return method.upper(), rest, required


def load_leak_words(classes: list[str], path: Path | None = None) -> list[tuple[str, str, str]]:
    """(class, word, mode) of the named classes; mode = word | word_any | sub_any (whole word as written, whole word any case, substring any case)."""
    path = path or paths.sdk_dir() / "resources" / "leak-words.json"
    data = json.loads(path.read_text(encoding="utf-8"))
    missing = [c for c in classes if c not in data]
    if missing:
        raise LaunchError(f"no leak class {', '.join(missing)} in {path} (it has: {', '.join(sorted(data))})")
    return [(c, w, m) for c in classes for w, m in data[c]]


def leaks(text: str, words: list[tuple[str, str, str]]) -> list[str]:
    """The words found in a text, as ``class:word`` (each once, sorted)."""
    low, found = text.lower(), set()
    for cls, word, mode in words:
        if mode == "sub_any":
            hit = word.lower() in low
        else:
            rx = ("(?<![A-Za-z0-9])" if word[:1].isalnum() else "") + re.escape(word) + ("(?![A-Za-z0-9])" if word[-1:].isalnum() else "")
            hit = bool(re.search(rx, text, re.IGNORECASE if mode == "word_any" else 0))
        if hit:
            found.add(f"{cls}:{word}")
    return sorted(found)


def probe_failures(results: list[tuple[str, int, str]], words: list[tuple[str, str, str]]) -> list[str]:
    """``results`` = (label, status, text; a label starting ``!`` is a required probe): a required probe must answer 200, an optional one 200 or absent;
    every answer is read for the words. Pure, so it has its own test."""
    out = []
    for label, status, text in results:
        required = label.startswith("!")
        name = label.lstrip("!")
        if status == 0 or (required and status != 200) or (not required and status not in (200, 404, 405, 501)):
            out.append(f"probe {name} answered {status or 'nothing'}" + (" (required)" if required else ""))
        out += [f"probe {name} names {w}" for w in leaks(text, words)]
    return out


def fetch(base: str, method: str, path: str, timeout: float = 20.0) -> tuple[int, str]:
    req = urllib.request.Request(base + path, method=method, data=b"{}" if method == "POST" else None, headers={"Content-Type": "application/json", "Accept": "application/json"})
    try:
        with urllib.request.urlopen(req, timeout=timeout) as r:
            return r.status, r.read().decode("utf-8", "replace")
    except urllib.error.HTTPError as e:
        return e.code, ""
    except (urllib.error.URLError, OSError, TimeoutError):
        return 0, ""


def check(about: dict, manifests: dict, expect: list[str], only: bool, forbid: list[str], text: str = "") -> list[str]:
    """The failures (empty = all passed): the expected modules are listed, with ``only`` no other module is, and no forbidden word is in the
    public answers (a banking word in another module's install, or that module's word in the kernel-only one)."""
    listed = [m.get("id", "") for m in manifests.get("modules", [])]
    failures = [f"module '{m}' is not loaded (listed: {', '.join(listed) or 'none'})" for m in expect if m not in listed]
    if only:
        failures += [f"module '{m}' is loaded but not expected" for m in listed if m not in expect and m != "core"]
    blob = (text or json.dumps(about) + json.dumps(manifests)).lower()
    failures += [f"the public answers name '{w}'" for w in forbid if w.lower() in blob]
    if not about:
        failures.append("the about answer is empty")
    return failures


#: the markers of a line that says why a server stopped or refused to start (an exception's message, Spring Boot's failure banner and its
#: description, a refused module, a Drishti error code at ERROR level)
_WHY = ("Exception: ", "Error: ", "APPLICATION FAILED TO START", "Description:", "Reason:", "module refused:", "refused")


def not_ready_report(log_text: str, tail: int = 1500) -> str:
    """What a failed start prints: every line that says why (each once, in log order; a stack trace's ``at`` frames left out), then the log's
    last ``tail`` characters. The refusal is often far above the tail (a stack trace follows it), so the tail alone does not name it."""
    seen, why = set(), []
    lines = log_text.splitlines()
    for i, ln in enumerate(lines):
        s = ln.strip()
        if not s or s.startswith("at ") or s.startswith("..."):
            continue
        hit = any(m in s for m in _WHY) or (" ERROR " in f" {s} " and "DRS-" in s)
        if hit and s not in seen:
            seen.add(s)
            why.append(s)
            if s.startswith("Description:") and i + 1 < len(lines) and lines[i + 1].strip() == "" and i + 2 < len(lines):
                nxt = lines[i + 2].strip()                                    # Spring Boot puts the description one blank line below
                if nxt and nxt not in seen:
                    seen.add(nxt)
                    why.append(nxt)
    head = ("why:\n" + "\n".join(f"  {w}" for w in why[-20:]) + "\n") if why else "why: no refusal line in the log\n"
    return f"{head}last {tail} characters of the log:\n{log_text[-tail:]}"


def refused(log_text: str) -> list[str]:
    """The log lines in which the server refused a module (``module refused: ...``): a refusal is a failure, never a silent kernel."""
    return [f"{line.split('module refused:', 1)[1].strip()}" for line in log_text.splitlines() if "module refused:" in line]


def _get(url: str, timeout: float = 5.0) -> tuple[int, str]:
    try:
        with urllib.request.urlopen(url, timeout=timeout) as r:
            return r.status, r.read().decode("utf-8", "replace")
    except urllib.error.HTTPError as e:
        return e.code, ""
    except (urllib.error.URLError, OSError, TimeoutError):
        return 0, ""




def _parser() -> argparse.ArgumentParser:
    p = argparse.ArgumentParser(prog="python -m drishti_sdk.run.harness", description=__doc__.split("\n\n")[0])
    sub = p.add_subparsers(dest="cmd", required=True)
    s = sub.add_parser("start-check", help="boot an install with these modules and check the public answers")
    s.add_argument("--home", required=True, help="a Drishti install (its lib/ holds the server jar; its config is read, never written)")
    s.add_argument("--module", action="append", help="a .dmod to drop into the scratch modules folder (repeat)")
    s.add_argument("--distribution", default="kernel", help="a distribution name (kernel, risk, ...) or the path of a distribution file")
    s.add_argument("--expect-module", action="append", help="a module id that must be loaded (repeat)")
    s.add_argument("--only-modules", action="store_true", help="no module other than the expected ones may be loaded")
    s.add_argument("--forbid-word", action="append", help="a word the public answers must not contain (repeat)")
    s.add_argument("--first-party", help="a first-party.yaml (the list `module install` writes) to place beside the dropped modules")
    s.add_argument("--probe", action="append", help="a catalogue answer to read (GET /path or POST:/path); it must answer 200 (repeat)")
    s.add_argument("--probe-optional", action="append", help="as --probe, and it may be absent (404, 405, 501)")
    s.add_argument("--probe-defaults", action="store_true", help="the catalogue set: BI catalogue, Homes, commands, UI kit, lake tables, GenUI fragments")
    s.add_argument("--leak-class", action="append", choices=["identity", "foreign"], help="fail when a probed answer names a word of this class (repeat)")
    s.add_argument("--leak-words", help="the leak word file (default: <home>/sdk/resources/leak-words.json)")
    s.add_argument("--timeout", type=float, default=240.0)
    s.add_argument("--heap", default="1024m")
    s.add_argument("--work", help="a scratch folder (default: a new temporary one, removed afterwards)")
    s.add_argument("--keep", action="store_true", help="keep the scratch folder (its server.log)")
    return p


def _run(a: argparse.Namespace) -> int:
    from drishti_sdk.run.server import server
    home = Path(a.home).resolve()
    work = Path(a.work).resolve() if a.work else None
    modules = list(a.module or [])
    try:
        srv = server(home, modules, a.distribution, None, work, a.heap, a.timeout)
    except LaunchError as e:
        print(f"the server did not start: {e}", file=sys.stderr)
        return 2
    try:
        if a.first_party:
            shutil.copy2(a.first_party, srv.work / "modules" / "first-party.yaml")
        about = json.loads(_get(srv.url + ABOUT)[1] or "{}")
        manifests = json.loads(_get(srv.url + MANIFESTS)[1] or "{}")
        failures = check(about, manifests, a.expect_module or [], a.only_modules, a.forbid_word or [])
        failures += [f"module refused: {line}" for line in refused(srv.log.read_text(errors="replace"))]
        probes = [parse_probe(x, True) for x in a.probe or []] + [parse_probe(x, False) for x in a.probe_optional or []] + (DEFAULT_PROBES if a.probe_defaults else [])
        if probes or a.leak_class:
            results = []
            for method, path, required in probes:
                status, text = fetch(srv.url, method, path)
                results.append((("!" if required else "") + f"{method} {path}", status, text))
            failures += probe_failures(results, load_leak_words(a.leak_class or [], Path(a.leak_words) if a.leak_words else home / "sdk" / "resources" / "leak-words.json"))
            print(f"probed {len(results)} answers: " + ", ".join(f"{label.lstrip('!')}={st}" for label, st, _ in results))
        for f in failures:
            print("FAIL " + f)
        if not failures:
            print(f"ok: {about.get('product', '?')} up with modules: {', '.join(m.get('id', '') for m in manifests.get('modules', [])) or 'none'}")
        return 1 if failures else 0
    finally:
        if a.keep:
            srv._owns_work = False                                   # --keep: the scratch folder (its server.log) stays
        srv.stop()


def main(argv: list[str] | None = None) -> int:
    """The command line."""
    return _run(_parser().parse_args(argv))


if __name__ == "__main__":
    sys.exit(main())
