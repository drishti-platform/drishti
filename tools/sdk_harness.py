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

"""The SDK's start harness: boot a Drishti install with one module (or none) and check what came up. Standard library only; shipped in
``<home>/sdk/harness/`` by ``drishti.py build sdk``, so a domain application's repository tests its module against a framework version
with no framework source (docs/plans: drishti-domain-applications.md, phase 1).

    python sdk_harness.py start-check --home <install> [--module a.dmod ...] [--distribution <name or file>]
                          [--expect-module ID ...] [--only-modules] [--forbid-word WORD ...] [--first-party FILE] [--timeout 240]

What it does, in order: copies the modules into a scratch ``modules`` folder (never the install's); starts the install's server jar on a free
port with the scratch data folder, the demo, the network and the console off; waits for readiness; reads the public answers
(``/public/about``, ``/public/modules/manifests``); checks them against the expectations and the server log for a refused module (a package
stamped for another exec jar, or one claiming the kernel-internals allowance without being in the first-party list, is refused with one log line and is
simply missing: ``--first-party`` gives the scratch folder the list ``module install`` writes); stops the server by its exact process id.
With ``--probe`` / ``--probe-optional`` (``--probe-defaults`` = the catalogue set: BI catalogue, Homes, commands, UI kit, lake tables, the GenUI
fragment catalogue, what the console is told) it also reads those answers and, with ``--leak-class identity|foreign``, fails on any word of that class
(the leak-words.json beside the harness, written by ``build sdk`` from tools/domain_foreign_words.yaml) in them: a catalogue leak test.
Exit 0 = every check passed, 1 = a check failed (each is printed), 2 = the server did not start.

The pure parts (command, environment, the checks) are functions with their own tests (tools/test_sdk_harness.py); only ``run`` starts a process."""
from __future__ import annotations

import argparse
import json
import os
import secrets
import shutil
import socket
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.request
from pathlib import Path

READY = "/actuator/health/readiness"
ABOUT = "/public/about"
MANIFESTS = "/public/modules/manifests"


def server_jar(home: Path) -> Path:
    """The install's executable server jar (``<home>/lib/drishti-server-<version>-exec.jar``); refused by name when there is none."""
    jars = sorted((home / "lib").glob("drishti-server-*-exec.jar"))
    if not jars:
        raise SystemExit(f"no server jar in {home / 'lib'}: build the framework (python tools/drishti.py build jar) or give --home of an install")
    return jars[-1]


def free_port() -> int:
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        return s.getsockname()[1]


def command(home: Path, work: Path, java: str, heap: str = "1024m") -> list[str]:
    """The server's command line: the install read-only, everything it writes under ``work``."""
    return [java, f"-Xmx{heap}", f"-Djava.io.tmpdir={work / 'tmp'}", f"-Ddrishti.home={home}", f"-Ddrishti.data.dir={work / 'data'}",
            f"-Ddrishti.modules.home={work / 'modules'}", "-jar", str(server_jar(home))]


def environment(base: dict, port: int, distribution: str) -> dict:
    """The server's environment: nothing of the caller's ``DRISHTI_*`` or ``LAKE_*`` (a harness never reads another install's settings), then ours."""
    env = {k: v for k, v in base.items() if not (k.startswith("DRISHTI_") or k.startswith("LAKE_"))}
    env.update({"DRISHTI_PORT": str(port), "DRISHTI_DISTRIBUTION": distribution, "DRISHTI_DEMO_ENABLED": "false", "DRISHTI_OFFLINE": "true"})
    return env


#: The catalogue answers a leak test reads: (method, path, required). A required one must answer 200; an optional one may be absent (404, 405, 501).
#: The BI catalogue is Rūpaka's since i10 (the kernel alone has no BI): optional.
DEFAULT_PROBES = [("GET", "/api/v1/bi/catalogue", False), ("GET", "/api/v1/homes", True), ("GET", "/api/v1/admin/commands", True),
                  ("GET", "/api/v1/ui-kit", True), ("GET", "/api/v1/admin/lakes/tables", False), ("GET", "/api/v1/bi/reports/catalogue", False),
                  ("GET", "/api/v1/bi/home", False), ("GET", "/api/v1/me/console", False), ("GET", "/api/v1/admin/distributions", False),
                  ("GET", "/api/v1/command/suggest?q=", False), ("POST", "/api/v1/genui/fragments/search", False)]
LEAK_WORDS = Path(__file__).resolve().parent / "leak-words.json"


def parse_probe(spec: str, required: bool) -> tuple[str, str, bool]:
    """``/path`` (GET) or ``POST:/path`` -> (method, path, required)."""
    method, _, rest = spec.partition(":") if spec[:5].upper() == "POST:" else ("GET", "", spec)
    return method.upper(), rest, required


def load_leak_words(classes: list[str], path: Path = LEAK_WORDS) -> list[tuple[str, str, str]]:
    """(class, word, mode) of the named classes; mode = word | word_any | sub_any (whole word as written, whole word any case, substring any case)."""
    data = json.loads(path.read_text(encoding="utf-8"))
    missing = [c for c in classes if c not in data]
    if missing:
        raise SystemExit(f"no leak class {', '.join(missing)} in {path} (it has: {', '.join(sorted(data))})")
    return [(c, w, m) for c in classes for w, m in data[c]]


def leaks(text: str, words: list[tuple[str, str, str]]) -> list[str]:
    """The words found in a text, as ``class:word`` (each once, sorted)."""
    import re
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


def get(url: str, timeout: float = 5.0, headers: dict | None = None) -> tuple[int, str]:
    try:
        with urllib.request.urlopen(urllib.request.Request(url, headers=headers or {}), timeout=timeout) as r:
            return r.status, r.read().decode("utf-8", "replace")
    except urllib.error.HTTPError as e:
        return e.code, ""
    except (urllib.error.URLError, OSError, TimeoutError):
        return 0, ""


def wait_ready(base: str, proc: subprocess.Popen, seconds: float) -> bool:
    end = time.monotonic() + seconds
    while time.monotonic() < end and proc.poll() is None:
        if get(base + READY)[0] == 200:
            return True
        time.sleep(1.0)
    return False


def run(a: argparse.Namespace) -> int:
    home = Path(a.home).resolve()
    own_work = not a.work
    work = Path(a.work).resolve() if a.work else Path(tempfile.mkdtemp(prefix="drishti-sdk-harness-"))
    (work / "modules").mkdir(parents=True, exist_ok=True)
    (work / "tmp").mkdir(parents=True, exist_ok=True)
    for dmod in a.module or []:
        shutil.copy2(dmod, work / "modules" / Path(dmod).name)          # dropped in, as an administrator would
    if a.first_party:
        shutil.copy2(a.first_party, work / "modules" / "first-party.yaml")      # what `module install` writes beside the packages
    port = free_port()
    java = os.environ.get("DRISHTI_JAVA") or shutil.which("java") or "java"
    log = (work / "server.log").open("wb")
    import servicecred                                   # the console's service credential: the module lists are named to it only
    env = environment(os.environ, port, a.distribution)
    env[servicecred.SECRET] = secrets.token_hex(24)      # this run's own secret: the server starts with it, the harness signs with it, nothing prints it
    proc = subprocess.Popen(command(home, work, java, a.heap), env=env, stdout=log, stderr=subprocess.STDOUT,
                            cwd=work, start_new_session=True)
    base = f"http://127.0.0.1:{port}"
    try:
        if not wait_ready(base, proc, a.timeout):
            text = (work / "server.log").read_text(errors="replace")
            print(f"the server did not become ready in {a.timeout:.0f} s (pid {proc.pid}, log {work / 'server.log'}):\n{not_ready_report(text)}",
                  file=sys.stderr)
            return 2
        cred = servicecred.headers(env)
        answers = [get(base + path, headers=cred) for path in (ABOUT, MANIFESTS)]
        for (status, _), path in zip(answers, (ABOUT, MANIFESTS)):
            try:
                servicecred.check(status, path, env)
            except servicecred.Refused as e:
                print("FAIL " + str(e))
                return 1
        about, manifests = (json.loads(body or "{}") for _, body in answers)
        failures = check(about, manifests, a.expect_module or [], a.only_modules, a.forbid_word or [])
        failures += [f"module refused: {line}" for line in refused((work / "server.log").read_text(errors="replace"))]
        probes = [parse_probe(x, True) for x in a.probe or []] + [parse_probe(x, False) for x in a.probe_optional or []] + (DEFAULT_PROBES if a.probe_defaults else [])
        if probes or a.leak_class:
            results = []
            for method, path, required in probes:
                status, text = fetch(base, method, path)
                results.append((("!" if required else "") + f"{method} {path}", status, text))
            failures += probe_failures(results, load_leak_words(a.leak_class or [], Path(a.leak_words) if a.leak_words else LEAK_WORDS))
            print(f"probed {len(results)} answers: " + ", ".join(f"{l.lstrip('!')}={st}" for l, st, _ in results))
        for f in failures:
            print("FAIL " + f)
        if not failures:
            print(f"ok: {about.get('product', '?')} up with modules: {', '.join(m.get('id', '') for m in manifests.get('modules', [])) or 'none'}")
        return 1 if failures else 0
    finally:
        proc.terminate()                                                 # by the exact pid this process started, then its session group if it hangs
        try:
            proc.wait(timeout=30)
        except subprocess.TimeoutExpired:
            os.killpg(proc.pid, 9)
            proc.wait(timeout=10)
        log.close()
        if own_work and not a.keep:
            shutil.rmtree(work, ignore_errors=True)


def parser() -> argparse.ArgumentParser:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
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
    s.add_argument("--probe-defaults", action="store_true", help="the catalogue set: BI catalogue, Homes, commands, UI kit, lake tables, GenUI fragments, console facts")
    s.add_argument("--leak-class", action="append", choices=["identity", "foreign"], help="fail when a probed answer names a word of this class (repeat)")
    s.add_argument("--leak-words", help="the leak word file (default: leak-words.json beside this harness)")
    s.add_argument("--timeout", type=float, default=240.0)
    s.add_argument("--heap", default="1024m")
    s.add_argument("--work", help="a scratch folder (default: a new temporary one, removed afterwards)")
    s.add_argument("--keep", action="store_true", help="keep the scratch folder (its server.log)")
    return p


def main(argv: list[str] | None = None) -> int:
    return run(parser().parse_args(argv))


if __name__ == "__main__":
    sys.path.append(str(Path(__file__).resolve().parents[0]))
    try:                                              # in the checkout: the temp folder is Drishti's, never /tmp
        import javacmd
        javacmd.use_drishti_tmp()
    except ImportError:                               # shipped alone in <home>/sdk/harness: each run's folders are under its --work folder
        pass
    sys.exit(main())
