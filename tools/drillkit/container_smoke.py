#!/usr/bin/env python3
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
"""The drill's container smoke test (docs/architecture/TEST_HARNESS.md, "The container smoke test"): the images as shipped, booted.

  container_smoke.py run [--keep]      build both images (deploy/docker/server.Dockerfile, console.Dockerfile), boot a server and a
                                       console from them over the page walk's cached demo lake (read-only), then check: the server's
                                       health, the kernel's public answers (container_smoke.json: the modules the
                                       framework image loads, from /public/about and /public/modules/manifests), and a few console pages
                                       through Chromium (each answers 200, draws, and raises no page error). The image is the framework's:
                                       no module's own API is asked (an application's drill smokes its own). Containers removed at the end
                                       (--keep leaves them running).
  container_smoke.py record            the same boot, then writes the answers it read to container_smoke.json (after a change that
                                       moves them on purpose: a stock module added or removed; the commit says why)
  container_smoke.py full-needed [--base REF]
                                       exit 0 when the commits since REF (default origin/main, the last release) touch what only the full
                                       in-container suite proves (the Dockerfiles, the JDK version, the native libraries, or a module
                                       with Testcontainers tests), printing why; exit 1 when the smoke test alone is enough

Everything runs on the host's network (docker build --network host, docker run --network host): no bridge, no virtual interface comes
or goes, so Chromium in the browser lane beside it never sees the network change (ERR_NETWORK_CHANGED, TEST_HARNESS.md rule 8), and
the smoke test runs beside the browser lane instead of after it. The server container is capped at 3 GB (its image's
MaxRAMPercentage applies to that), the console at 1 GB. Run with the console's Python (Playwright).
"""
from __future__ import annotations

import argparse
import json
import os
import re
import secrets
import socket
import subprocess
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "tools"))
import servicecred  # noqa: E402 - the console's service credential (tools/servicecred.py)

#: this run's own token secret, shared by both containers through their environment (never printed, never on a command line)
SECRETS = {servicecred.SECRET: secrets.token_hex(24)}
GOLDEN = Path(__file__).resolve().parent / "container_smoke.json"
TAG = "drill-smoke"
LABEL = "drishti.drill=smoke"
#: the kernel's public answers the smoke reads (asked as the console's service identity: the server names its modules to it only)
ABOUT, MANIFESTS = "/public/about", "/public/modules/manifests"
#: the console pages opened through the console container: Home, Help, Admin -> Engines (kernel pages: no module's page)
PAGES = ("/", "/help", "/admin/engines")
#: what only the full in-container suite (every Testcontainers test, tools/drill.sh java21-docker) proves, by path (regular expressions)
FULL_TRIGGERS = {
    r"^deploy/docker/": "the Dockerfiles or the compose files",
    r"(^|/)\.dockerignore$": "the images' build context",
    r"(^|/)pom\.xml$": "a pom (the JDK version, a native library or a container image version may have changed)",
    r"^\.mvn/|^mvnw": "the Maven wrapper (the JDK it runs on)",
    r"^compute/drishti-compute/src/main/java/.*/linalg/": "the native maths (OpenBLAS and its Java fallback)",
    r"(^|/)\.java-version$": "the JDK version",
    r"^bin/drishti-node\.sh$": "the image's entry point",
}


def sh(*cmd: str, check: bool = True, quiet: bool = False, **kw) -> subprocess.CompletedProcess:
    if not quiet:
        print("smoke: $ " + " ".join(cmd), flush=True)
    return subprocess.run(list(cmd), check=check, text=True, cwd=ROOT, **kw)


def free_port() -> int:
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        return s.getsockname()[1]


def container_test_modules() -> dict[str, str]:
    """{module folder: a test class} of every module with a Testcontainers test (the same search as tools/drill.sh docker_test_classes)."""
    out: dict[str, str] = {}
    for p in ROOT.rglob("*Test.java"):
        rel = p.relative_to(ROOT).as_posix()
        if "/target/" in rel or rel.startswith(".claude/") or "/src/test/java/" not in rel:
            continue
        if "org.testcontainers" in p.read_text(encoding="utf-8", errors="replace"):
            out.setdefault(rel.split("/src/test/java/")[0], p.stem)
    return out


def full_reasons(changed: list[str]) -> list[str]:
    """Why the full in-container suite must run for these changed paths (empty: the smoke test is enough)."""
    why = []
    for path in changed:
        for pattern, what in FULL_TRIGGERS.items():
            if re.search(pattern, path):
                why.append(f"{path}: {what}")
                break
    mods = container_test_modules()
    for path in changed:
        for mod in mods:
            if path.startswith(mod + "/src/") and f"module {mod}" not in " ".join(why):
                why.append(f"{path}: module {mod} has container tests ({mods[mod]} ...)")
    return why


def cmd_full_needed(a) -> int:
    r = sh("git", "diff", "--name-only", f"{a.base}..HEAD", check=False, quiet=True, capture_output=True)
    if r.returncode != 0:
        print(f"smoke: cannot diff against {a.base}: the full in-container suite runs")
        return 0
    why = full_reasons([p for p in r.stdout.splitlines() if p])
    for w in why[:20]:
        print("smoke: full in-container suite: " + w)
    return 0 if why else 1


def lake() -> Path:
    """The page walk's lake: the ONE shared lake (var_stack.shared_cache_folder). The walk's own subset had the same date and options
    (2026-11-06, --exposure committed) and only fewer datasets, so it was a duplicate build."""
    sys.path.insert(0, str(ROOT / "drishti-console" / "tests"))
    sys.path.append(str(ROOT / "tools"))                               # last: the test modules import tools/testenv.py (their conftest stays the console one)
    from var_stack import shared_cache_folder

    return (shared_cache_folder() / "delta").resolve()


def credential() -> dict:
    """The service identity's headers (tools/servicecred.py), from the token secret this run gave both containers (:data:`SECRETS`)."""
    return servicecred.headers(SECRETS)


def get(url: str, timeout: float = 30, headers: dict | None = None) -> tuple[int, dict | str]:
    try:
        with urllib.request.urlopen(urllib.request.Request(url, headers=headers or {}), timeout=timeout) as r:
            body = r.read().decode()
            return r.status, json.loads(body) if body[:1] in "{[" else body
    except urllib.error.HTTPError as e:
        return e.code, e.read().decode(errors="replace")[:300]


def wait_for(what: str, probe, seconds: float, container: str) -> None:
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        try:
            if probe():
                return
        except OSError:
            pass
        state = sh("docker", "inspect", "-f", "{{.State.Running}}", container, check=False, quiet=True, capture_output=True).stdout.strip()
        if state != "true":
            raise SystemExit(f"smoke: FAILED: {container} stopped before {what}:\n" + logs(container))
        time.sleep(1)
    raise SystemExit(f"smoke: FAILED: no {what} within {seconds:.0f} s:\n" + logs(container))


def logs(container: str) -> str:
    return sh("docker", "logs", "--tail", "40", container, check=False, quiet=True, capture_output=True).stdout


def answers(server: str) -> dict:
    """What the golden holds: the modules the image loaded (from /public/about and /public/modules/manifests, sorted, the core left out):
    the kernel's answers, the same on any framework image of this revision. The about answer must name a product."""
    status, about = get(server + ABOUT, timeout=60, headers=credential())
    refusal = servicecred.explain(status, ABOUT, SECRETS)
    if refusal:
        raise SystemExit(f"smoke: FAILED: {refusal}")
    if status != 200 or not isinstance(about, dict):
        raise SystemExit(f"smoke: FAILED: {ABOUT} answered {status}: {str(about)[:300]}")
    status, man = get(server + MANIFESTS, timeout=60, headers=credential())
    if status != 200 or not isinstance(man, dict):
        raise SystemExit(f"smoke: FAILED: {MANIFESTS} answered {status}: {str(man)[:300]}")
    if not str(about.get("product") or "").strip():
        raise SystemExit(f"smoke: FAILED: {ABOUT} names no product: {str(about)[:300]}")
    return {"modules": sorted(m for m in about.get("modules") or [] if m != "core"),      # the core is the kernel's own, always there
            "manifests": sorted(str(m.get("id")) for m in man.get("modules") or [] if isinstance(m, dict) and m.get("id") != "core")}


def modules_up(server: str) -> bool:
    """The module registry has answered: /public/about names its modules (a list, empty on a kernel-only image)."""
    status, about = get(server + ABOUT, 5, headers=credential())
    return status == 200 and isinstance(about, dict) and isinstance(about.get("modules"), list)


def pages(console: str) -> list[str]:
    from playwright.sync_api import sync_playwright

    faults = []
    with sync_playwright() as p:
        b = p.chromium.launch()
        try:
            for href in PAGES:
                pg = b.new_page(viewport={"width": 1366, "height": 900})
                errors: list[str] = []
                pg.on("pageerror", lambda e, errors=errors: errors.append(str(e)))
                r = pg.goto(console + href, wait_until="load", timeout=120_000)
                if not r or r.status != 200:
                    faults.append(f"{href}: HTTP {r.status if r else 'none'}")
                    continue
                try:   # the page's own settled signal (drishti_settled.js)
                    pg.evaluate("(o) => window.Drishti && window.Drishti.settled ? window.Drishti.settled(o) : null",
                                {"quiet": 50, "timeout": 120_000, "animations": False})
                except Exception as e:  # noqa: BLE001 - the page that never settles is the fault reported
                    faults.append(f"{href}: did not draw: {str(e).splitlines()[0][:200]}")
                text = pg.inner_text("body")[:4000]
                if re.search(r"Server error|Internal Server Error|Traceback", text):
                    faults.append(f"{href}: an error page: {text[:200]!r}")
                faults += [f"{href}: page error: {e[:200]}" for e in errors]
                print(f"smoke: page {href}: {'ok' if not any(f.startswith(href + ':') for f in faults) else 'FAULT'}", flush=True)
                pg.close()
        finally:
            b.close()
    return faults


def boot_and_check(record: bool, keep: bool) -> int:
    t0 = time.monotonic()
    jars = sorted((ROOT / "lib").glob("drishti-server-*-exec.jar"))
    if not jars:
        raise SystemExit("smoke: FAILED: no server jar (the gate's build copies it to lib/: python tools/drishti.py build all)")
    if not list((ROOT / "modules").glob("*.dmod")) or not (ROOT / "modules" / "first-party.yaml").is_file():
        # the images copy modules/*.dmod and first-party.yaml (the server jar holds no module): build them first
        raise SystemExit("smoke: FAILED: no module packages in modules/ (python tools/drishti.py build modules)")
    for kind in ("server", "console"):
        sh("docker", "build", "-q", "--network", "host", "--label", LABEL, "-f", f"deploy/docker/{kind}.Dockerfile",
           "-t", f"drishti-{kind}:{TAG}", ".", stdout=subprocess.DEVNULL)
    print(f"smoke: images built in {time.monotonic() - t0:.0f} s", flush=True)
    lk = lake()
    sp, cp, run = free_port(), free_port(), os.getpid()
    server, console = f"drill-smoke-server-{run}", f"drill-smoke-console-{run}"
    try:
        sh("docker", "run", "-d", "--network", "host", "--memory", "3g", "--name", server, "--label", LABEL,
           "-e", f"DRISHTI_PORT={sp}", "-e", "DRISHTI_DELTA_ROOT=/lake", "-e", "DRISHTI_DEMO_ENABLED=false", "-e", "DRISHTI_OFFLINE=true",
           "-e", "DRISHTI_PACKS=default", "-e", servicecred.SECRET,
           "-v", f"{lk}:/lake:ro", f"drishti-server:{TAG}", stdout=subprocess.DEVNULL, env={**os.environ, **SECRETS})
        base = f"http://127.0.0.1:{sp}"
        wait_for("liveness", lambda: get(base + "/actuator/health/liveness", 3)[0] == 200, 300, server)
        wait_for("the module registry", lambda: modules_up(base), 300, server)
        wait_for("health UP (liveness and readiness)", lambda: get(base + "/actuator/health", 5)[0] == 200, 300, server)
        print(f"smoke: server health {get(base + '/actuator/health')}", flush=True)
        got = answers(base)
        if record:
            GOLDEN.write_text(json.dumps(got, indent=1) + "\n", encoding="utf-8")
            print(f"smoke: recorded {GOLDEN.relative_to(ROOT)}: {got}")
        else:
            want = json.loads(GOLDEN.read_text(encoding="utf-8"))
            if want != got:
                print(f"smoke: FAILED: the kernel's answers differ (container_smoke.py record, when the change is meant):\n  want {want}\n  got  {got}",
                      file=sys.stderr)
                return 1
            print(f"smoke: the kernel's answers match: {got}", flush=True)
        sh("docker", "run", "-d", "--network", "host", "--memory", "1g", "--name", console, "--label", LABEL,
           "-e", f"DRISHTI_CONSOLE_PORT={cp}", "-e", f"DRISHTI_SERVER={base}", "-e", "DRISHTI_CONSOLE_HOST=127.0.0.1", "-e", servicecred.SECRET,
           f"drishti-console:{TAG}", stdout=subprocess.DEVNULL, env={**os.environ, **SECRETS})
        cbase = f"http://127.0.0.1:{cp}"
        wait_for("console", lambda: get(cbase + "/healthz", 3)[0] == 200, 120, console)
        faults = pages(cbase)
        if faults:
            print("smoke: FAILED: pages:\n  " + "\n  ".join(faults), file=sys.stderr)
            print(logs(console), file=sys.stderr)
            return 1
        print(f"smoke: passed in {time.monotonic() - t0:.0f} s", flush=True)
        return 0
    finally:
        if not keep:
            sh("docker", "rm", "-f", server, console, check=False, quiet=True, capture_output=True)
            # the images of earlier runs this tag replaced: dangling, labelled ours
            sh("docker", "image", "prune", "-f", "--filter", f"label={LABEL}", check=False, quiet=True, capture_output=True)


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n\n")[0], formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="cmd", required=True)
    r = sub.add_parser("run")
    r.add_argument("--keep", action="store_true")
    sub.add_parser("record")
    f = sub.add_parser("full-needed")
    f.add_argument("--base", default="origin/main")
    a = ap.parse_args(argv)
    if a.cmd == "full-needed":
        return cmd_full_needed(a)
    return boot_and_check(a.cmd == "record", getattr(a, "keep", False))


if __name__ == "__main__":
    sys.exit(main())
