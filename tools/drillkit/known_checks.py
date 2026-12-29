#!/usr/bin/env python3
# Project Drishti · Any data. Any domain. One grammar.
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. PROPRIETARY AND CONFIDENTIAL.
"""May the gate accept a tools file of quick checks that failed? (tools/drill.sh gate_checks; the release's own list, never a lane's.)

    python3 tools/drillkit/known_checks.py <pytest output> <tools file> <known file>

The known file is named by the variable DRILL_KNOWN_CHECKS (the release drill's kit sets it; unset: nothing is accepted). Its lines:

    <test id> | <why it is accepted, by whom, when>
    must <tools file> | <text the output has to hold>

rc 0 (accepted): the output names at least one failed test, every failed or erroring test it names is listed, and every ``must`` line of this tools
file is in the output word for word (a ``must`` pins the figures the release accepted: a count that grows is a new red, not the known one).
Each accepted test is printed as ``KNOWN``. rc 1: anything else (a test not listed, a ``must`` not found, no failed test named: a crash or a timeout).
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

FAILED = re.compile(r"^(?:FAILED|ERROR) (\S+)", re.M)


def read_known(text: str) -> tuple[dict[str, str], dict[str, list[str]]]:
    """(test id -> why, tools file -> the texts its output has to hold)."""
    ids: dict[str, str] = {}
    musts: dict[str, list[str]] = {}
    for line in text.splitlines():
        line = line.strip()
        if not line or line.startswith("#") or "|" not in line:
            continue
        head, _, tail = (p.strip() for p in line.partition("|"))
        if head.startswith("must "):
            musts.setdefault(head[5:].strip(), []).append(tail)
        else:
            ids[head] = tail
    return ids, musts


def judge(output: str, tools_file: str, known: str) -> tuple[bool, list[str]]:
    """(accepted, the lines to print)."""
    ids, musts = read_known(known)
    failed = sorted(set(FAILED.findall(output)))
    if not failed:
        return False, [f"drill: {tools_file}: no failed test named in its output (a crash or a timeout): not a known red"]
    lines, ok = [], True
    for t in failed:
        if t in ids:
            lines.append(f"drill: KNOWN (accepted, not green): {t}: {ids[t]}")
        else:
            ok = False
            lines.append(f"drill: NOT KNOWN: {t}")
    for text in musts.get(tools_file, []):
        if text not in output:
            ok = False
            lines.append(f"drill: NOT KNOWN: the output of {tools_file} no longer holds the accepted text {text!r} (a figure moved: a new red)")
    return ok, lines


def main(argv: list[str]) -> int:
    if len(argv) != 4:
        print(__doc__, file=sys.stderr)
        return 2
    out, tools_file, known = Path(argv[1]), argv[2], Path(argv[3])
    if not known.is_file():
        print(f"drill: the known-checks file {known} is not there: nothing accepted", file=sys.stderr)
        return 1
    ok, lines = judge(out.read_text(encoding="utf-8", errors="replace"), tools_file, known.read_text(encoding="utf-8"))
    for line in lines:
        print(line, file=sys.stderr)
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv))
