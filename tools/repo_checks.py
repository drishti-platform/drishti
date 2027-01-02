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

"""The repository's own checks of a branch, each the repository's or the release kit's own, run here, none rewritten.

Before a merge or a push run the ONE command of the release kit (the index repository), which runs these as its part `repo` beside the
drill's gate: `python3 drill/prepush.py --drishti <this checkout> --release <label>` (its drill/README.md). Run this script alone for a
checkout that is not drishti.

    tags       tools/test_tags.py --check          every test file has its lane tag
    settings   tools/settings_catalogue.py --check every setting has its words and CONFIGURATION.md is current (Tools and AI checkouts beside the kit)
    boundary   tools/domain_boundary.py            the core names no domain
    format     ./mvnw spotless:check               offline, into DRISHTI_LOCAL_MAVEN_REPO (never the user's own Maven repository)
    kit        drill/gate0.py --tree               Elements API breaks and the line cap
    hygiene    tools/hygiene.py                    what a public commit may not hold (messages and diff against the base)

    python3 tools/repo_checks.py --release s16         the base is origin/s16/develop
    python3 tools/repo_checks.py --base origin/develop --repo <engines checkout>
    python3 tools/repo_checks.py --release s16 --skip format

A check whose script the repository does not have does not apply to it. The release kit (the index repository) is found beside this checkout, or
named by DRISHTI_PLATFORM_HOME; without it the push is not checked, so that is a failure. Exit 0 when every check passed, 1 otherwise."""
from __future__ import annotations

import argparse
import os
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BUDGET_S = 300
CHECKS = ("tags", "settings", "boundary", "format", "kit", "hygiene")


def kit_home(repo: Path, env: dict) -> Path | None:
    named = env.get("DRISHTI_PLATFORM_HOME")
    at = [Path(named)] if named else [d / n for d in (repo.parent, ROOT.parent) for n in ("drishti-platform-index", "drishti-platform")]
    return next((p for p in at if (p / "drill" / "gate0.py").is_file()), None)


def commands(repo: Path, a: argparse.Namespace, env: dict) -> dict[str, tuple[list[str] | None, str]]:
    """Each check as (command, "") to run, (None, "") when it does not apply, or (None, why) when it cannot run, which is a failure."""
    out: dict[str, tuple[list[str] | None, str]] = {}
    for name, script, args in (("tags", "test_tags.py", ["--check"]), ("settings", "settings_catalogue.py", ["--check"]), ("boundary", "domain_boundary.py", [])):
        at = repo / "tools" / script
        out[name] = ([sys.executable, str(at), *args], "") if at.is_file() else (None, "")
    pom, mvnw = repo / "pom.xml", repo / "mvnw"
    out["format"] = (None, "")
    if mvnw.is_file() and pom.is_file() and "spotless-maven-plugin" in pom.read_text(encoding="utf-8"):
        m2 = env.get("DRISHTI_LOCAL_MAVEN_REPO")
        out["format"] = ([str(mvnw), "-q", "-o", f"-Dmaven.repo.local={m2}", "spotless:check"], "") if m2 else (None, "set DRISHTI_LOCAL_MAVEN_REPO")
    kit = kit_home(repo, env)
    if kit is None:
        out["kit"] = out["hygiene"] = (None, "no release kit: check out drishti-platform beside this repository or set DRISHTI_PLATFORM_HOME")
        return out
    out["kit"] = ([sys.executable, str(kit / "drill" / "gate0.py"), "--tree", "--root", str(kit.parent), "--repo", str(repo), "--only",
                   "api-breaks,line-caps"], "")
    hygiene = kit / "tools" / "hygiene.py"
    base = ["--base", a.base] if a.base else ["--release", a.release] if a.release else []
    if not hygiene.is_file():
        out["hygiene"] = (None, f"the kit at {kit} has no tools/hygiene.py: update it")
    elif not base:
        out["hygiene"] = (None, "say what the branch is judged against: --release or --base")
    else:
        out["hygiene"] = ([sys.executable, str(hygiene), "--repo", str(repo), *base], "")
    return out


def homes(repo: Path, env: dict) -> dict:
    """The environment of the checks: the Tools and AI checkouts beside the kit, unless the caller named them."""
    out = dict(env)
    kit = kit_home(repo, env)
    for var, name in (("DRISHTI_TOOLS_HOME", "drishti-tools"), ("DRISHTI_AI_HOME", "drishti-ai")):
        if not out.get(var) and kit is not None and (kit.parent / name).is_dir():
            out[var] = str(kit.parent / name)
    return out


def check(name: str, cmd: list[str] | None, why: str, repo: Path, env: dict) -> tuple[str, bool, str]:
    if cmd is None:
        return name, not why, why or "does not apply"
    try:
        r = subprocess.run(cmd, cwd=repo, env=env, stdin=subprocess.DEVNULL, capture_output=True, text=True, errors="replace", timeout=BUDGET_S)
    except (OSError, subprocess.TimeoutExpired) as e:
        return name, False, str(e)
    return name, r.returncode == 0, "" if r.returncode == 0 else (r.stdout + r.stderr).strip()


def answers_reminder(repo: Path, a: argparse.Namespace) -> str:
    """Words to print when a controller changed and no recorded console answer did."""
    base = a.base or (f"origin/{a.release}/develop" if a.release else None)
    if not base:
        return ""
    r = subprocess.run(["git", "-C", str(repo), "diff", "--name-only", f"{base}...HEAD"], capture_output=True, text=True)
    names = r.stdout.splitlines() if r.returncode == 0 else []
    if any(n.endswith("Controller.java") for n in names) and not any("/tests/answers/" in n for n in names):
        return "a server controller changed and no recorded answer did: are the console's recorded answers still true?"
    return ""


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    ap.add_argument("--repo", type=Path, default=ROOT, help="the checkout to check (this one)")
    ap.add_argument("--release", help="the base is origin/<release>/develop")
    ap.add_argument("--base", help="what the branch is judged against")
    ap.add_argument("--skip", action="append", default=[], choices=CHECKS, help="leave a check out (repeatable); it is named in the summary")
    a = ap.parse_args(argv)
    repo = a.repo.resolve()
    env = homes(repo, dict(os.environ))
    todo = {k: v for k, v in commands(repo, a, env).items() if k not in a.skip}
    with ThreadPoolExecutor(max_workers=len(todo) or 1) as pool:
        got = list(pool.map(lambda item: check(item[0], *item[1], repo, env), todo.items()))
    for name, ok, detail in got:
        print(f"repo-checks: {'OK  ' if ok else 'FAIL'} {name}" + (f": {detail}" if ok and detail else ""))
        if not ok:
            print(detail[-3000:])
    note = answers_reminder(repo, a)
    if note:
        print(f"repo-checks: NOTE {note}")
    bad = [name for name, ok, _ in got if not ok]
    skipped = f" (skipped: {', '.join(a.skip)})" if a.skip else ""
    print(f"repo-checks: STOP: {', '.join(bad)}{skipped}" if bad else f"repo-checks: passed{skipped}")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
