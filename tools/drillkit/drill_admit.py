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
"""The drill's admission (tools/drill.sh; docs/architecture/TEST_HARNESS.md, "Parts and admission").

  drill_admit.py next --dir PARTS [--threads N] [--gb GB]
      What the admission loop does now, one line each: "start PART", "shed PART" (stop it by its process group and queue it again),
      "wait REASON" or "done". PARTS holds the drill's state: selected.txt (the parts of this drill, one a line), <part>.pid (started),
      <part>.rc (ended: an exit code, "stopped", "shed", "refused"), <part>.shed (times shed), monitor.json (drill_monitor.py guard).

The rules (:func:`decide`): a part starts once every part of its ``after`` has ended, and only when its threads and GB fit the drill's budget
(20 threads, 40 GB) beside the servers still needed (S1 and S2 while a part that uses them has not ended, the three own slots while an O part
has not) and the owner's stack (at least 8 GB / 2 threads, more when it measures more); parts start by priority. A part never takes room a
higher one that is ready but waiting needs, and a filler never takes room any E/P/O/X/V part still to start needs (fillers never displace
them). An exclusive part (T) starts alone, after everything else. No part starts while the monitor has closed admission (load1 > 26 for 3
minutes, < 12 GB free) or while starting it would leave less than 12 GB free; when it says shed (> 32 for 5 minutes, < 8 GB) the lowest
running part is stopped (never the only one). Standard library only.
"""
from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import drill_parts  # noqa: E402
import drill_plan  # noqa: E402

FREE_FLOOR_GB = 12.0


def is_java(p) -> bool:
    """A part that runs Maven in a copy of the tree: the Java parts, the Java 25 re-run and the containers part."""
    return p.kind == "java" or p.lane in ("java25", "containers")


def builds_alone(p) -> bool:
    """A part that compiles and packages in its own copy (J25 runs ``clean verify``, the containers part ``package``), where the Java parts only
    run Surefire on the gate's classes: it shares the one Maven repository and the gate's jars with them, so it never runs beside another Java
    part (J25 ended 1 after 6 s when it started while T-java was building)."""
    return p.lane in ("java25", "containers")


def java_clash(p, others) -> bool:
    """Whether ``p`` may not start beside the parts ``others`` (Parts): a building part beside any Java part, or any Java part beside a building one."""
    return is_java(p) and any(is_java(o) and (builds_alone(p) or builds_alone(o)) for o in others)


def held_servers(parts: dict, status: dict[str, str]) -> list[str]:
    """The servers still needed: one a part that has not ended uses."""
    live = [parts[n] for n, st in status.items() if st != "ended"]
    return [s for s in ("S1", "S2", "own") if any(s in p.servers for p in live)]


def decide(parts: dict, status: dict[str, str], monitor: dict | None = None, owner: tuple[float, float] = drill_plan.OWNER_FLOOR,
           cap: tuple[float, float] = (drill_plan.MAX_THREADS, drill_plan.MAX_GB), order: list[str] | None = None,
           sheds: dict[str, int] | None = None) -> list[tuple[str, str]]:
    """[(action, part or reason)] for this moment. ``parts``: {name: Part} of the drill; ``status``: {name: pending|running|ended};
    ``monitor``: the last monitor.json ({admit, shed, reason, avail_gb}); ``order``: the start order of the running parts (shed the last
    started of the lowest priority); ``sheds``: {part: times shed}, a shed part waits behind every part not shed (it is tried again when
    the monitor admits and room is left, instead of ending "shed")."""
    sheds = sheds or {}
    monitor = monitor or {}
    if all(st == "ended" for st in status.values()):
        return [("done", "")]
    running = [n for n, st in status.items() if st == "running"]
    if monitor.get("shed") and len(running) > 1:
        rank = {n: i for i, n in enumerate(order or running)}
        lowest = max(running, key=lambda n: (parts[n].priority, rank.get(n, -1)))
        return [("shed", lowest)]
    if monitor.get("admit") is False:
        return [("wait", "admission closed: " + str(monitor.get("reason", "")))]
    servers = held_servers(parts, status)
    thr = owner[0] + sum(drill_plan.server_cost(s)[0] for s in servers) + sum(parts[n].threads for n in running)
    gb = owner[1] + sum(drill_plan.server_cost(s)[1] for s in servers) + sum(parts[n].gb for n in running)
    free = monitor.get("avail_gb")
    pending = [n for n, st in status.items() if st == "pending"]
    ended = {n for n, st in status.items() if st == "ended"}
    ready = lambda n: all(a in ended or a not in status for a in parts[n].after)   # noqa: E731
    seq = sorted(pending, key=lambda n: (sheds.get(n, 0) > 0, parts[n].priority, list(drill_parts.BY_NAME).index(n) if n in drill_parts.BY_NAME else 99))
    # the room fillers must leave: the largest E/P/O/X/V part still to start (ready or not)
    later = [parts[n] for n in pending if not parts[n].filler and not parts[n].exclusive]
    keep = (max((p.threads for p in later), default=0.0), max((p.gb for p in later), default=0.0))
    out: list[tuple[str, str]] = []
    blocked = (0.0, 0.0)
    for n in seq:
        p = parts[n]
        if not ready(n):
            continue
        if p.exclusive:
            if not running and not out and all(parts[m].exclusive for m in pending):
                out.append(("start", n))
            continue
        if java_clash(p, [parts[m] for m in running] + [parts[m] for _, m in out]):
            continue   # waits for the Java part it would clash with (the Maven repository); it takes no room meanwhile
        need = keep if p.filler else blocked
        fits = thr + p.threads + need[0] <= cap[0] and gb + p.gb + need[1] <= cap[1]
        if fits and (free is None or free - p.gb >= FREE_FLOOR_GB):
            out.append(("start", n))
            thr, gb = thr + p.threads, gb + p.gb
            if free is not None:
                free -= p.gb
        elif not p.filler:
            blocked = (max(blocked[0], p.threads), max(blocked[1], p.gb))
    return out or [("wait", f"{len(running)} running, {len(pending)} waiting for room or order ({thr:g} threads, {gb:g} GB held)")]


def read_state(d: Path) -> tuple[dict[str, str], list[str], dict]:
    """(status, start order, monitor) from the drill's PARTS folder."""
    names = [n.strip() for n in (d / "selected.txt").read_text(encoding="utf-8").splitlines() if n.strip()]
    status, started = {}, []
    for n in names:
        if (d / f"{n}.rc").exists():
            status[n] = "ended"
        elif (d / f"{n}.pid").exists():
            status[n] = "running"
            started.append(((d / f"{n}.pid").stat().st_mtime, n))
        else:
            status[n] = "pending"
    try:
        monitor = json.loads((d / "monitor.json").read_text(encoding="utf-8"))
    except (OSError, ValueError):
        monitor = {}
    return status, [n for _, n in sorted(started)], monitor


def read_sheds(d: Path) -> dict[str, int]:
    """{part: times shed} from <part>.shed."""
    out = {}
    for f in d.glob("*.shed"):
        try:
            out[f.stem] = int(f.read_text(encoding="utf-8").strip() or 0)
        except (OSError, ValueError):
            pass
    return out


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(prog="drill_admit.py", description=__doc__.split("\n", 1)[0])
    sub = ap.add_subparsers(dest="cmd", required=True)
    s = sub.add_parser("next")
    s.add_argument("--dir", required=True)
    s.add_argument("--ignore-monitor", action="store_true", help="a dry run on a busy machine: the stop rules and the free floor off")
    a = ap.parse_args(argv)
    d = Path(a.dir)
    status, order, monitor = read_state(d)
    if a.ignore_monitor:
        monitor = {"owner_gb": monitor.get("owner_gb")} if "owner_gb" in monitor else {}
    parts = {p.name: p for p in drill_parts.parts() if p.name in status}
    measured = monitor.get("owner_gb")
    owner = drill_plan.owner_cost(float(measured) if measured is not None else None)[:2]
    for action, what in decide(parts, status, monitor, owner, drill_plan.caps(), order, read_sheds(d)):
        print(f"{action} {what}".rstrip())
    return 0


if __name__ == "__main__":
    sys.exit(main())
