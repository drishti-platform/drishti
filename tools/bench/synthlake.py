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

"""A neutral synthetic lake at scale for the cluster tests (tools/launch/clusterlakes.py, docs/guides/CLUSTER_GUIDE.md): generic records of
any number of kinds, N a day per kind for D business days, with groups they name, loaded into a Delta lake with ``drishti.py lake build``
one kind and day at a time (one day's file on disk at once). The records hold no domain: a key, a group key, a segment, dates, numbers
and a line of text. Where a tool needs the semantics of an application (trades, say), it takes that application's own generator
(DRISHTI_APP_HOME, tools/bench/pinning.sh does the same).

    python tools/bench/synthlake.py --lake <data dir>/delta --days 7 --min 300000 --max 500000 --kinds alpha,beta,gamma \
        --groups 10000 --tmp <data dir>/tmp/bench

Tables: ``synthetic/record-<kind>`` (key RECORD_ID, partitioned by business_date) and ``synthetic/group`` (key GROUP_ID, the group's
members of the day). Ids are stable across days (record i is the same record every day, as in a full daily dump) but records change:
each day about 5 % are amended (VERSION up, STATUS AMENDED, AMOUNT moved, UPDATED_AT that day), amendments add up across the days, and
about 1 in 1,000 is cancelled for good from some day on. GROUP_ID is a function of the id. Everything written goes under --lake and
--tmp, never the system temp folder.
"""
from __future__ import annotations

import argparse
import json
import os
import random
import subprocess
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DOMAIN = "synthetic"                      # the lake's folder of these tables
SEGMENTS = ["north", "south", "east", "west"]
AMEND_PCT, CANCEL_PER_MILLE = 5, 1
running: list = []
days_of: list[str] = []


def table_of(kind: str) -> str:
    return f"record-{kind}"


def _samplegen_dates():
    """The sample generator's calendar module, loaded from its file: a bare ``import dates`` takes whichever module of that name a
    process already holds (a test session imports many), and a calendar that is not this one answers for the wrong holidays."""
    import importlib.util
    name = "drishti_samplegen_dates"
    if name not in sys.modules:
        spec = importlib.util.spec_from_file_location(name, ROOT / "tools" / "samplegen" / "dates.py")
        module = importlib.util.module_from_spec(spec)
        sys.modules[name] = module
        spec.loader.exec_module(module)
    return sys.modules[name]


def business_days(end: str, n: int, calendar: str = "USNY") -> list[str]:
    """The n business days ending at end in the server's calendar (DRISHTI_CALENDAR): a dump dated on a holiday would never be
    read, since the server takes a holiday to the business day before it."""
    from datetime import date, timedelta
    Calendar = _samplegen_dates().Calendar
    cal = Calendar.of(*[c for c in calendar.split("+") if c and c != "WEEKENDS"])
    d, out = date.fromisoformat(end), []
    while len(out) < n:
        if cal.is_business_day(d):
            out.append(d.isoformat())
        d -= timedelta(days=1)
    return sorted(out)


def _h(i: int, k: int) -> int:
    """A cheap, repeatable hash of record i on day k."""
    x = (i * 2654435761 ^ (k + 1) * 40503 * 97) & 0xFFFFFFFF
    x ^= x >> 15
    return (x * 2246822519) & 0xFFFFFFFF


def record(kind: str, salt: int, i: int, k: int, day: str, groups: int, calendar: list[str]) -> dict:
    """Record i of a kind as it stands on day k (calendar[k] is its date): its amendments so far, and cancelled from its day on."""
    base = 1000 + (_h(i, 7000) % 900_000) / 100
    amended = [j for j in range(k + 1) if _h(i, j) % 100 < AMEND_PCT]
    cancelled = (_h(i, 2000) % 1000) < CANCEL_PER_MILLE and (_h(i, 1000) % 1000) % 30 <= k
    n = len(amended)
    amount = round(base * (1 + ((_h(i, amended[-1] + 500) % 41) - 20) / 1000), 4) if amended else round(base, 4)
    doc = {"RECORD_ID": f"{kind[:3].upper()}-{salt * 10_000_000 + i:09d}", "GROUP_ID": f"G-{(i * 7919 + salt) % groups:05d}",
           "SEGMENT": SEGMENTS[(i // 7) % len(SEGMENTS)], "KIND": kind, "CREATED_DATE": calendar[0], "EVENT_DATE": day,
           "VERSION": 1 + n, "STATUS": "CANCELLED" if cancelled else ("AMENDED" if n else "ACTIVE"),
           "AMOUNT": amount, "QUANTITY": round(1 + (_h(i, 9000) % 10_000) / 10, 1) * (1 + n / 100 if n % 2 == 0 and n else 1),
           "NOTE": f"synthetic {kind} record {i} of segment {SEGMENTS[(i // 7) % len(SEGMENTS)]}",
           "UPDATED_AT": f"{calendar[amended[-1] if amended else 0]}T{9 + _h(i, k) % 9:02d}:{_h(i, k) % 60:02d}:00Z"}
    doc["QUANTITY"] = round(doc["QUANTITY"], 2)
    return doc


def build(a, src: Path, day: str, kind: str, key: str) -> None:
    """Loads one file as one table of the synthetic domain: the layout (partitioned by business_date) from the loader's defaults."""
    argv = [sys.executable, str(ROOT / "tools" / "drishti.py"), "lake", "build", "--from", str(src), "--as-of", day,
            "--domain", DOMAIN, "--kind", kind, "--key", key, "--mode", "overwrite-dates", "--lake", a.lake, "-q"]
    log = Path(a.tmp) / f"{kind}-{day}.log"
    with open(log, "w", encoding="utf-8") as out:
        proc = subprocess.Popen(argv, stdout=out, stderr=subprocess.STDOUT, env={**os.environ, "TMPDIR": a.tmp})
    running.append((proc, kind, day, time.time(), src, log))
    if not a.parallel:
        finish()


def finish() -> None:
    """Waits for every load started, removes its input, and stops at the first that failed."""
    failed = None
    for proc, kind, day, t, src, log in running:
        code = proc.wait()
        print(f"  {kind} {day}: exit {code} in {time.time() - t:.0f} s", flush=True)
        Path(src).unlink(missing_ok=True)
        if code not in (0, 2):
            failed = failed or log.read_text(encoding="utf-8")[-2000:]
        else:
            log.unlink(missing_ok=True)
    running.clear()
    if failed:
        sys.exit(failed)


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    ap.add_argument("--lake", required=True, help="the Delta lake root (the server's <data dir>/delta)")
    ap.add_argument("--tmp", required=True, help="a folder for one day's file at a time (removed after each load)")
    ap.add_argument("--days", type=int, default=7)
    ap.add_argument("--end", default="2026-10-16", help="the last business date")
    ap.add_argument("--calendar", default=os.environ.get("DRISHTI_CALENDAR", "USNY"),
                    help="the server's business calendar (DRISHTI_CALENDAR; USNY, GBLO, EUTA, JPTO, CATO or joint): no dump on its holidays")
    ap.add_argument("--min", type=int, default=300_000, help="fewest records a day per kind")
    ap.add_argument("--max", type=int, default=500_000, help="most records a day per kind")
    ap.add_argument("--kinds", default="alpha,beta,gamma", help="the record kinds (a table each), comma separated")
    ap.add_argument("--groups", type=int, default=10_000, help="distinct groups the records name")
    ap.add_argument("--seed", type=int, default=20261018)
    ap.add_argument("--order", choices=("date", "random"), default="date", help="the order the days are loaded in (random: as late "
                    "or replayed files arrive; each day's records are the same either way)")
    ap.add_argument("--skip", default="", help="business dates already loaded, comma separated")
    ap.add_argument("--start", help="the first business date to load (an earlier run loaded the days before; the data is the same every run)")
    ap.add_argument("--parallel", action="store_true", help="load a day's tables side by side (each starts as soon as its file is written)")
    ap.add_argument("--dry-run", action="store_true", help="say the days and counts, write nothing")
    a = ap.parse_args(argv)
    rnd = random.Random(a.seed)
    kinds = [s.strip() for s in a.kinds.split(",") if s.strip()]
    days = business_days(a.end, a.days, a.calendar)
    counts = {d: {s: rnd.randint(a.min, a.max) for s in kinds} for d in days}
    for d in days:
        print(d, ", ".join(f"{s} {counts[d][s]:,}" for s in kinds), flush=True)
    if a.dry_run:
        return 0
    days_of[:] = days
    tmp = Path(a.tmp)
    tmp.mkdir(parents=True, exist_ok=True)
    order = list(enumerate(days))
    if a.order == "random":
        random.Random(a.seed + 1).shuffle(order)
    skip = {x.strip() for x in a.skip.split(",") if x.strip()}
    for k, d in order:
        if (a.start and d < a.start) or d in skip:
            continue
        print(f"{time.strftime('%H:%M:%S')} loading {d}", flush=True)
        members: dict[str, list[str]] = {}
        for salt, kind in enumerate(kinds):
            path = tmp / f"{kind}-{d}.jsonl"
            with open(path, "w", encoding="utf-8") as out:
                for i in range(counts[d][kind]):
                    doc = record(kind, salt, i, k, d, a.groups, days)
                    members.setdefault(doc["GROUP_ID"], []).append(doc["RECORD_ID"])
                    out.write(json.dumps(doc, separators=(",", ":")) + "\n")
            build(a, path, d, table_of(kind), "RECORD_ID")
        gp = tmp / f"group-{d}.jsonl"
        with open(gp, "w", encoding="utf-8") as out:
            for g in range(a.groups):
                gid = f"G-{g:05d}"
                ids = members.get(gid, [])
                out.write(json.dumps({"GROUP_ID": gid, "NAME": f"Group {g:05d}", "MEMBER_COUNT": len(ids), "MEMBER_IDS": ids},
                                     separators=(",", ":")) + "\n")
        build(a, gp, d, "group", "GROUP_ID")
        finish()                                              # a day at a time: at most one day's files on disk
    return 0


if __name__ == "__main__":
    sys.exit(main())
