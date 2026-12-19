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
"""The drill gate's static part, runnable in any checkout (a lane's worktree) before a merge: `python tools/drishti.py gate static`.

It runs what ``tools/drill.sh --gate`` runs in its three static jobs, minus the Java build:

  gate-static  the generated-content checks (licence headers, CONFIGURATION.md, contracts, API docs, every packgen ``make.py --check``);
  gate-checks  every test marked ``static`` (the console's in one pytest session, each tools file in a process of its own);
  gate-docs    the console's docs and help tests (``drill_parts.GATE_CONSOLE``).

``tools/drill.sh`` takes the command lines of gate-static from ``gate_static.py commands``, so the drill and a lane run the same list.
Most checks ask the server jar where everything is (``resolve --json``): this checkout needs ``lib/drishti-server-*-exec.jar``
(``python tools/drishti.py build jar``); without it the command stops in one line. The siblings the checks read (drishti-rachana,
drishti-api, drishti-ai, drishti-platform-engines, drishti-tools) are found beside this checkout or by DRISHTI_RACHANA_HOME, DRISHTI_API_HOME, ...
Logs go to ``--logs`` (default ``$TMPDIR/drishti-gate-static``); a failed part's last lines are printed. Exit 1 when any part failed.

  gate_static.py commands        the gate-static command lines, one per line
  gate_static.py run [--only static|checks|docs] [--logs DIR] [--workers N]
"""
from __future__ import annotations

import argparse
import fnmatch
import os
import subprocess
import sys
import tempfile
import time
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(Path(__file__).resolve().parent))
import drill_parts  # noqa: E402  (GATE_CONSOLE: the console files the gate runs whole)
import drill_plan  # noqa: E402  (static_files: the quick file checks)

#: generators of the framework itself (a domain application's make.py needs the application's own packs, so a tree without one skips it)
FRAMEWORK_GENERATORS = ("tools/packgen/world/", "tools/packgen/funds/", "tools/packgen/us_equities/", "tools/packgen/economics/", "tools/packgen/politics/",
                        "tools/packgen/publicsector/", "tools/packgen/gleif/", "tools/packgen/common/", "modules/")


def commands(root: Path = ROOT) -> list[str]:
    """The command lines of the gate's static job (the drill's gate-static), relative to the repository root."""
    out = ["python3 tools/license_headers.py",
           "python3 tools/settings_catalogue.py --check",       # CONFIGURATION.md's every setting: each key has a meaning, every variable indexed, current
           "python3 tools/contracts.py check",                  # every command has a data contract that matches its pack and data
           "python3 tools/contracts.py docs --check",           # the contracts' pages are current
           "python3 tools/api_docs.py check-python"]            # every public Python function, class and method has a docstring and type hints
    gens = sorted({p.relative_to(root).as_posix() for pat in ("modules/*/packs/*/tools/make_*.py", "tools/packgen/*/make*.py") for p in root.glob(pat)})
    has_module_tools = any(root.glob("modules/*/tools/test_*.py"))
    for g in gens:
        if "--check" not in (root / g).read_text(encoding="utf-8", errors="ignore"):
            continue
        if not g.startswith(FRAMEWORK_GENERATORS) and not has_module_tools:
            continue
        out.append(f"python3 {g} --check")                       # generated pack content is current
    return out


def _run(label: str, argv: list[str], logs: Path, env: dict, shell: bool = False) -> tuple[str, int, float, Path]:
    log = logs / (label.replace("/", "_").replace(" ", "_")[:90] + ".log")
    t = time.time()
    with log.open("wb") as f:
        rc = subprocess.run(argv, cwd=ROOT, env=env, stdout=f, stderr=subprocess.STDOUT, shell=shell).returncode
    return label, rc, time.time() - t, log


def _python() -> str:
    return os.environ.get("DRISHTI_PYTHON") or sys.executable


def jobs(only: str | None, logs: Path, env: dict) -> list:
    """(label, argv, shell) for every part of the selected jobs."""
    py = _python()
    todo = []
    if only in (None, "static"):
        todo += [(c, [py, *c.split()[1:]], False) for c in commands()]
    if only in (None, "checks"):
        console = drill_plan.static_files("console")
        todo.append(("static tests of the console", [py, "-m", "pytest", "-q", "-rfEs", "-p", "no:cacheprovider", "-m", "static", *console], False))
        for f in drill_plan.static_files("tools"):
            todo.append((f"static tests {f}", [py, "-m", "pytest", "-q", "-rfEs", "-p", "no:cacheprovider", "-m", "static", f], False))
    if only in (None, "docs"):
        tests = ROOT / "drishti-console" / "tests"
        files = sorted(p.relative_to(ROOT).as_posix() for p in tests.glob("test_*.py") if any(fnmatch.fnmatch(p.name, g) for g in drill_parts.GATE_CONSOLE))
        todo.append(("docs and help tests of the console", [py, "-m", "pytest", "-q", "-rfEs", "-p", "no:cacheprovider", *files], False))
    return todo


def run(only: str | None = None, logs: str | None = None, workers: int = 6) -> int:
    from javacmd import JarError, server_jar  # noqa: E402  (tools/javacmd.py)
    try:
        server_jar(home=ROOT)
    except JarError as e:
        print(f"gate static: no server jar to ask where everything is ({e}); build it first: {_python()} tools/drishti.py build jar", file=sys.stderr)
        return 2
    logdir = Path(logs) if logs else Path(os.environ.get("TMPDIR") or tempfile.gettempdir()) / "drishti-gate-static"
    logdir.mkdir(parents=True, exist_ok=True)
    env = dict(os.environ, PYTHONDONTWRITEBYTECODE="1")
    todo = jobs(only, logdir, env)
    with ThreadPoolExecutor(max_workers=max(1, workers)) as pool:
        results = list(pool.map(lambda j: _run(j[0], j[1], logdir, env), todo))
    bad = [r for r in results if r[1] != 0]
    for label, rc, secs, log in results:
        print(f"gate static: {'ok    ' if rc == 0 else 'FAILED'} {secs:5.0f}s  {label}")
    for label, rc, _secs, log in bad:
        lines = log.read_text(encoding="utf-8", errors="replace").splitlines()
        print(f"\n--- {label} (exit {rc}; {log}) ---\n" + "\n".join(lines[-25:]))
    print(f"gate static: {len(results) - len(bad)} of {len(results)} parts passed (logs in {logdir})")
    return 1 if bad else 0


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="cmd", required=True)
    sub.add_parser("commands")
    r = sub.add_parser("run")
    r.add_argument("--only", choices=("static", "checks", "docs"))
    r.add_argument("--logs")
    r.add_argument("--workers", type=int, default=6)
    a = ap.parse_args(argv)
    if a.cmd == "commands":
        print("\n".join(commands()))
        return 0
    sys.path.insert(0, str(ROOT / "tools"))
    return run(a.only, a.logs, a.workers)


if __name__ == "__main__":
    sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__)))); import javacmd; javacmd.use_drishti_tmp()   # the temp folder is Drishti's, never /tmp
    sys.exit(main())
