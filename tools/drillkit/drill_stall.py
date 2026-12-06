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

"""A stage-two part that has gone quiet (tools/drill.sh, the admission loop; docs/architecture/TEST_HARNESS.md, "Parts and admission").

A part is STALLED when its part log (``part-<part>.log``), its console text (``console-<part>.txt``) and its journal lines (the lines of
``journal.jsonl`` whose lane is the part) have all been unwritten for ``--minutes`` (20). The flag only reports: it never stops, sheds or kills
anything. The admission loop calls ``check`` about once a minute for each running part; the flag is raised once (one line to the live-failures
log, one admission line, the part named), and a line says so when the part writes again.

  drill_stall.py check --dir LOGS --state FILE --part PART [--live FILE] [--minutes 20] [--now EPOCH]
      prints ``stalled PART <idle minutes>`` or ``resumed PART`` once at the change, nothing else; the live-failures line is appended to --live.
Standard library only.
"""
from __future__ import annotations

import argparse
import json
import os
import sys
import time
from pathlib import Path

LIMIT_MINUTES = 20


def mtime(p: Path) -> float:
    try:
        return p.stat().st_mtime
    except OSError:
        return 0.0


def journal_lines(journal: Path, part: str) -> int:
    """How many journal lines are the part's (the journal has no per-line time: a change of this count is the part's write)."""
    n, key = 0, f'"lane":"{part}"'
    try:
        with journal.open("rb") as f:
            for line in f:
                if key.encode() in line:
                    n += 1
    except OSError:
        pass
    return n


def last_activity(logs: Path, part: str, state: dict, now: float) -> float:
    """The latest write of the part's log, console text and journal lines (the last as the time its line count last moved)."""
    t = max(mtime(logs / f"part-{part}.log"), mtime(logs / f"console-{part}.txt"))
    n = journal_lines(logs / "journal.jsonl", part)
    seen = state.setdefault(part, {})
    if seen.get("lines") != n:
        seen["lines"], seen["moved"] = n, now if "lines" in seen else (mtime(logs / "journal.jsonl") if n else 0.0)
    return max(t, float(seen.get("moved", 0.0)))


def check(logs: Path, state_file: Path, part: str, minutes: float = LIMIT_MINUTES, now: float | None = None) -> str | None:
    """"stalled PART MIN" when the part has just gone quiet, "resumed PART" when it has just written again, else None."""
    now = time.time() if now is None else now
    try:
        state = json.loads(state_file.read_text(encoding="utf-8"))
    except (OSError, ValueError):
        state = {}
    idle = (now - last_activity(logs, part, state, now)) / 60.0
    flagged = bool(state[part].get("stalled"))
    out = None
    if idle >= minutes and not flagged:
        state[part]["stalled"], out = True, f"stalled {part} {idle:.0f}"
    elif idle < minutes and flagged:
        state[part]["stalled"], out = False, f"resumed {part}"
    tmp = state_file.with_suffix(".tmp")
    tmp.write_text(json.dumps(state), encoding="utf-8")
    os.replace(tmp, state_file)
    return out


def live_line(part: str, idle: str, minutes: float) -> str:
    return (f"STALLED {part}: its part log, console text and journal lines have not been written for {idle} minutes (limit {minutes:g}); "
            f"nothing was stopped: look at data/drill/part-{part}.log and the part's last test\n")


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    sub = ap.add_subparsers(dest="cmd", required=True)
    c = sub.add_parser("check")
    c.add_argument("--dir", required=True)
    c.add_argument("--state", required=True)
    c.add_argument("--part", required=True)
    c.add_argument("--live", default="")
    c.add_argument("--minutes", type=float, default=LIMIT_MINUTES)
    c.add_argument("--now", type=float, default=None)
    a = ap.parse_args(argv)
    res = check(Path(a.dir), Path(a.state), a.part, a.minutes, a.now)
    if res:
        print(res)
        kind, _, rest = res.partition(" ")
        if kind == "stalled" and a.live:
            with open(a.live, "a", encoding="utf-8") as f:
                f.write(live_line(a.part, rest.split()[-1], a.minutes))
    return 0


if __name__ == "__main__":
    sys.exit(main())
