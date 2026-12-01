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
"""The drill's gate marker (tools/drill.sh --lanes): a gate that passed at this exact commit is not run again.

  gate_marker.py write --file F --commit SHA     records that the gate passed whole at SHA
  gate_marker.py check --file F --commit SHA [--root DIR]
      exit 0 and one line saying so when the marker names SHA, the working tree has no change to a tracked file (git status), and the
      server jar and modules the gate built are still in DIR/lib and DIR/modules; otherwise exit 1 and the reason on one line.
Standard library only.
"""
from __future__ import annotations

import argparse
import json
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


def write(path: Path, commit: str) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps({"gate_passed_at": commit}) + "\n", encoding="utf-8")


def dirty_files(root: Path) -> list[str]:
    out = subprocess.run(["git", "status", "--porcelain", "--untracked-files=no"], cwd=root, capture_output=True, text=True).stdout
    return [line[3:] for line in out.splitlines()]


def reusable(path: Path, commit: str, root: Path = ROOT, dirty=dirty_files) -> tuple[bool, str]:
    """(True, why) when the gate's pass at ``commit`` can be reused; (False, reason) otherwise."""
    try:
        marker = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return False, "no gate marker"
    if marker.get("gate_passed_at") != commit:
        return False, f"the gate last passed at {str(marker.get('gate_passed_at'))[:10]}, not at {commit[:10]}"
    changed = dirty(root)
    if changed:
        return False, f"the tree is not clean ({len(changed)} tracked files changed)"
    if not list((root / "lib").glob("drishti-server-*-exec.jar")):
        return False, "the gate's server jar is not in lib/"
    if not list((root / "modules").glob("*.dmod")):
        return False, "the gate's modules are not built in modules/"
    return True, f"the gate passed at {commit[:10]} with a clean tree"


def main(argv: list[str] | None = None) -> int:
    p = argparse.ArgumentParser(prog="gate_marker.py")
    sub = p.add_subparsers(dest="cmd", required=True)
    for name in ("write", "check"):
        s = sub.add_parser(name)
        s.add_argument("--file", required=True)
        s.add_argument("--commit", required=True)
        if name == "check":
            s.add_argument("--root", default=str(ROOT))
    a = p.parse_args(argv)
    if a.cmd == "write":
        write(Path(a.file), a.commit)
        return 0
    ok, why = reusable(Path(a.file), a.commit, Path(a.root))
    print(why)
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
