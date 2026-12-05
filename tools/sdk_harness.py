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
Exit 0 = every check passed, 1 = a check failed (each is printed), 2 = the server did not start.

The pure parts (command, environment, the checks) are functions with their own tests (tools/test_sdk_harness.py); only ``run`` starts a process."""
from __future__ import annotations

import argparse
import json
import os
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


def refused(log_text: str) -> list[str]:
    """The log lines in which the server refused a module (``module refused: ...``): a refusal is a failure, never a silent kernel."""
    return [f"{line.split('module refused:', 1)[1].strip()}" for line in log_text.splitlines() if "module refused:" in line]


def get(url: str, timeout: float = 5.0) -> tuple[int, str]:
    try:
        with urllib.request.urlopen(url, timeout=timeout) as r:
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
    proc = subprocess.Popen(command(home, work, java, a.heap), env=environment(os.environ, port, a.distribution), stdout=log, stderr=subprocess.STDOUT,
                            cwd=work, start_new_session=True)
    base = f"http://127.0.0.1:{port}"
    try:
        if not wait_ready(base, proc, a.timeout):
            tail = (work / "server.log").read_text(errors="replace")[-1500:]
            print(f"the server did not become ready in {a.timeout:.0f} s (pid {proc.pid}, log {work / 'server.log'}):\n{tail}", file=sys.stderr)
            return 2
        about = json.loads(get(base + ABOUT)[1] or "{}")
        manifests = json.loads(get(base + MANIFESTS)[1] or "{}")
        failures = check(about, manifests, a.expect_module or [], a.only_modules, a.forbid_word or [])
        failures += [f"module refused: {line}" for line in refused((work / "server.log").read_text(errors="replace"))]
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
    s.add_argument("--timeout", type=float, default=240.0)
    s.add_argument("--heap", default="1024m")
    s.add_argument("--work", help="a scratch folder (default: a new temporary one, removed afterwards)")
    s.add_argument("--keep", action="store_true", help="keep the scratch folder (its server.log)")
    return p


def main(argv: list[str] | None = None) -> int:
    return run(parser().parse_args(argv))


if __name__ == "__main__":
    sys.exit(main())
