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

"""What a test run holds in memory, sampled (docs/architecture/TEST_HARNESS.md, "Measuring a run").

  drill_monitor.py watch   --out FILE.csv [--every SECONDS] [--under PID] [--stop-below GB --stop-pid PID]
      Every few seconds one CSV row: the machine's available memory and, by kind, how many processes run and their resident memory:
      server JVMs (java ... drishti-server), other JVMs (Maven, surefire forks), Chromium, console processes (run_drishti_web.py),
      pytest processes (the controller and its xdist workers). --under counts only that process and its descendants (one lane).
      --stop-below stops --stop-pid (SIGTERM, the process and its descendants) when available memory falls below that many GB.
      Ends when --under's process ends, or on SIGTERM.
  drill_monitor.py summary FILE.csv [--json]
      The peaks of a recorded run: available memory at its lowest, the most server JVMs at once and their memory, Chromium, pytest.
  drill_monitor.py guard --dir PARTS --out FILE.csv --drill-pid PID [--roots A,B] [--every SECONDS] [--jvm-limit N]
      The drill's monitor (tools/drill.sh, the admission loop): every few seconds a row with load1 and per-class CPU (cores) as well as
      memory, and the drill's decisions in PARTS/monitor.json: the stop rules (load1 > 26 for 3 minutes or < 12 GB available: no part is
      admitted; > 32 for 5 minutes or < 8 GB: the lowest part is stopped) and the JVM count: more than 2 + 3 server JVMs of the drill
      (S1, S2 and the three own slots; a server JVM is the drill's when its working folder or command line is under one of --roots) fails
      the part that started the extra one (PARTS/<part>.abort; the parts' process groups are in PARTS/running.tsv). Ends with the drill.
  drill_monitor.py owner [--ports P,P]
      The owner's stack by its listening ports (default 18480,18791,18792,17480): its processes and resident GB (never touched).

Linux only (/proc); standard library only.
"""
from __future__ import annotations

import argparse
import csv
import json
import os
import re
import signal
import sys
import time
from pathlib import Path

KINDS = ("server_jvm", "other_jvm", "chromium", "console", "pytest", "other")
FIELDS = ["t", "avail_gb", "load1"] + [f"{k}_{x}" for k in KINDS for x in ("n", "gb", "cpu")]
#: the stop rules (Fable's i9b drill design): (load1 above, for seconds) or GB available below -> stop admission; the second -> stop a part
ADMIT_LOAD, ADMIT_SECS, ADMIT_FREE_GB = 26.0, 180.0, 12.0
SHED_LOAD, SHED_SECS, SHED_FREE_GB = 32.0, 300.0, 8.0
JVM_LIMIT = 5                    # 2 shared servers (S1, S2) + 3 own slots
_TICK = os.sysconf("SC_CLK_TCK") if hasattr(os, "sysconf") else 100


def is_server_jvm(a: str) -> bool:
    """True only for the server: ``-jar drishti-server-*.jar`` with no ``-Dloader.main=`` (loader and reader JVMs) and no CLI sub-command
    (``sutra``, ``module``, ``tables``, ``resolve``, ``load`` ...: a bare word right after the jar; the server's own arguments all start with ``-``)."""
    t = a.split()
    if "-jar" not in t or any(x.startswith("-dloader.main=") for x in t):
        return False
    i = t.index("-jar") + 1
    if i >= len(t) or "drishti-server" not in t[i]:
        return False
    return i + 1 >= len(t) or t[i + 1].startswith("-")


def classify(args: str) -> str:
    """The kind of one process from its command line."""
    a = args.lower()
    if "java" in a.split(" ", 1)[0] or "/bin/java" in a:
        return "server_jvm" if is_server_jvm(a) else "other_jvm"
    if "chrom" in a or "headless_shell" in a:
        return "chromium"
    if "run_drishti_web.py" in a:
        return "console"
    if "pytest" in a or "execnet" in a or "exec(eval(sys.stdin.readline()))" in a:
        return "pytest"
    return "other"


def processes() -> dict[int, tuple[int, str, int]]:
    """{pid: (ppid, command line, resident bytes)} for every process we can read."""
    return {pid: (v[0], v[1], v[2]) for pid, v in processes_full().items()}


def processes_full() -> dict[int, tuple[int, str, int, int, int, int]]:
    """{pid: (ppid, command line, resident bytes, process group, CPU ticks (user + system), start tick)} for every process we can read."""
    out = {}
    page = os.sysconf("SC_PAGE_SIZE")
    for d in Path("/proc").iterdir():
        if not d.name.isdigit():
            continue
        try:
            stat = (d / "stat").read_text().rsplit(")", 1)[1].split()
            args = (d / "cmdline").read_bytes().replace(b"\0", b" ").decode(errors="replace").strip()
            rss = int((d / "statm").read_text().split()[1]) * page
        except (OSError, ValueError, IndexError):
            continue
        if args:
            # stat after the name: state ppid pgrp session tty tpgid flags minflt cminflt majflt cmajflt utime stime ... starttime (index 19)
            out[int(d.name)] = (int(stat[1]), args, rss, int(stat[2]), int(stat[11]) + int(stat[12]), int(stat[19]))
    return out


def load1() -> float:
    try:
        return float(Path("/proc/loadavg").read_text().split()[0])
    except (OSError, ValueError, IndexError):
        return 0.0


def listening_inodes(ports: tuple[int, ...]) -> set[str]:
    """The socket inodes listening (state 0A) on any of ``ports``, IPv4 and IPv6."""
    out = set()
    for f in ("/proc/net/tcp", "/proc/net/tcp6"):
        try:
            lines = Path(f).read_text().splitlines()[1:]
        except OSError:
            continue
        for line in lines:
            c = line.split()
            if len(c) > 9 and c[3] == "0A" and int(c[1].rsplit(":", 1)[1], 16) in ports:
                out.add(c[9])
    return out


def owner_stack(ports: tuple[int, ...]) -> tuple[list[int], float]:
    """The processes listening on ``ports`` (the owner's stack: read, never touched) with their descendants, and their resident GB."""
    inodes = listening_inodes(ports)
    pids = set()
    if inodes:
        for d in Path("/proc").iterdir():
            if not d.name.isdigit():
                continue
            try:
                for fd in (d / "fd").iterdir():
                    link = os.readlink(fd)
                    if link.startswith("socket:[") and link[8:-1] in inodes:
                        pids.add(int(d.name))
                        break
            except OSError:
                continue
    procs = processes()
    every = set().union(*(descendants(procs, p) for p in pids)) if pids else set()
    return sorted(every), round(sum(procs[p][2] for p in every if p in procs) / 2**30, 2)


def descendants(procs: dict[int, tuple[int, str, int]], root: int) -> set[int]:
    kids: dict[int, list[int]] = {}
    for pid, v in procs.items():
        kids.setdefault(v[0], []).append(pid)
    seen, todo = set(), [root]
    while todo:
        p = todo.pop()
        if p in seen:
            continue
        seen.add(p)
        todo.extend(kids.get(p, []))
    return seen


def available_gb() -> float:
    for line in Path("/proc/meminfo").read_text().splitlines():
        if line.startswith("MemAvailable:"):
            return int(line.split()[1]) / 1048576
    return 0.0


def sample(under: int | None = None, extra: set[int] | None = None, ticks: dict | None = None, procs: dict | None = None) -> dict:
    """One row: available memory, load1 and per kind the processes, their GB and CPU (cores used since the last sample: ``ticks`` holds
    the last sample's {pid: (ticks, time)} and is updated). ``under``: that process and its descendants only, with ``extra`` pids."""
    procs = processes_full() if procs is None else procs
    pids = (descendants(procs, under) | (extra or set())) if under else set(procs)
    now = time.time()
    row = {"t": round(now, 1), "avail_gb": round(available_gb(), 2), "load1": load1()}
    for k in KINDS:
        row[f"{k}_n"], row[f"{k}_gb"], row[f"{k}_cpu"] = 0, 0.0, 0.0
    seen = {}
    for pid in pids:
        if pid not in procs:
            continue
        v = procs[pid]
        k = classify(v[1])
        row[f"{k}_n"] += 1
        row[f"{k}_gb"] += v[2] / 2**30
        if ticks is not None:
            last = ticks.get(pid)
            if last and now > last[1]:
                row[f"{k}_cpu"] += max(0, v[4] - last[0]) / _TICK / (now - last[1])
            seen[pid] = (v[4], now)
    if ticks is not None:
        ticks.clear()
        ticks.update(seen)
    for k in KINDS:
        row[f"{k}_gb"] = round(row[f"{k}_gb"], 2)
        row[f"{k}_cpu"] = round(row[f"{k}_cpu"], 2)
    return row


def stop_rules(history: list[tuple[float, float, float]], now: float | None = None) -> dict:
    """The stop rules over the samples ``history`` [(time, load1, GB available)], oldest first: ``admit`` False once load1 has been over 26
    for 3 minutes or under 12 GB are free; ``shed`` True once over 32 for 5 minutes or under 8 GB (stop the lowest part); ``reason``."""
    if not history:
        return {"admit": True, "shed": False, "reason": ""}
    now = history[-1][0] if now is None else now
    free = history[-1][2]

    def over(level: float, secs: float) -> bool:
        span = [h for h in history if h[0] >= now - secs]
        return bool(span) and history[0][0] <= now - secs and all(h[1] > level for h in span)

    shed = over(SHED_LOAD, SHED_SECS) or free < SHED_FREE_GB
    closed = shed or over(ADMIT_LOAD, ADMIT_SECS) or free < ADMIT_FREE_GB
    why = ("load1 over %g for %ds" % (SHED_LOAD, SHED_SECS) if over(SHED_LOAD, SHED_SECS) else
           "%.1f GB available, under %g" % (free, SHED_FREE_GB) if free < SHED_FREE_GB else
           "load1 over %g for %ds" % (ADMIT_LOAD, ADMIT_SECS) if over(ADMIT_LOAD, ADMIT_SECS) else
           "%.1f GB available, under %g" % (free, ADMIT_FREE_GB) if free < ADMIT_FREE_GB else "")
    return {"admit": not closed, "shed": shed, "reason": why}


def drill_jvms(procs: dict, roots: list[str], exclude: set[int]) -> list[int]:
    """The drill's server JVMs (``java ... -jar ...drishti-server...``): its working folder or command line under one of ``roots``, not
    in ``exclude`` (the owner's stack), oldest first."""
    out = []
    for pid, v in procs.items():
        if pid in exclude or classify(v[1]) != "server_jvm":
            continue
        try:
            cwd = os.readlink(f"/proc/{pid}/cwd")
        except OSError:
            cwd = ""
        if any(r and (cwd == r or cwd.startswith(r + "/") or r in v[1]) for r in roots):
            out.append(pid)
    return sorted(out, key=lambda p: procs[p][5])


def orphan_lane_servers(procs: dict) -> list[int]:
    """Lane servers whose registry folder is gone (item 24): a process whose working folder is a deleted ``work-N`` (tools/lane_servers.py
    starts each server in ``<registry>/<key>/work-N``), and a watchdog (``lane_servers.py watch <dir>``) whose folder no longer exists.
    Each runs in a session of its own, so the pid is its group."""
    out = []
    for pid, v in procs.items():
        try:
            cwd = os.readlink(f"/proc/{pid}/cwd")
        except OSError:
            cwd = ""
        deleted = cwd.endswith(" (deleted)") and re.fullmatch(r"work-\d+", Path(cwd[:-len(" (deleted)")]).name) is not None
        watch = re.search(r"lane_servers\.py watch (\S.*)$", v[1])
        if deleted or (watch and not Path(watch.group(1)).is_dir()):
            out.append(pid)
    return sorted(out)


def reap_orphans(procs: dict, kill=None) -> list[int]:
    """Stops what :func:`orphan_lane_servers` finds, by exact process group (SIGTERM; they are session leaders); returns the pids."""
    found = [p for p in orphan_lane_servers(procs) if procs[p][3] == p]
    for pid in found:
        try:
            (kill or os.killpg)(pid, signal.SIGTERM)
        except OSError:
            pass
    return found


def idle_lane_server_dirs(procs: dict) -> list[Path]:
    """The key folders of the lane servers still watched (``lane_servers.py watch <dir>``) whose folder exists: candidates for
    ``lane_servers.reap_idle`` (item 34: no live process attached, the starter gone, no drill holder), whatever registry they are in."""
    out = []
    for v in procs.values():
        m = re.search(r"lane_servers\.py watch (\S.*)$", v[1])
        if m and Path(m.group(1)).is_dir():
            out.append(Path(m.group(1)))
    return sorted(set(out))


def reap_idle_servers(procs: dict, reap=None) -> list[Path]:
    """Stops the lane servers nothing uses any more (:func:`idle_lane_server_dirs`, ``lane_servers.reap_idle``); returns their folders."""
    if reap is None:
        sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
        import lane_servers
        reap = lane_servers.reap_idle
    return [d for d in idle_lane_server_dirs(procs) if reap(d)]


def owning_part(procs: dict, pid: int, groups: dict[int, str]) -> str | None:
    """The part (``groups``: process group -> part) whose process group holds ``pid`` or one of its ancestors."""
    seen = set()
    while pid and pid not in seen and pid in procs:
        seen.add(pid)
        if procs[pid][3] in groups:
            return groups[procs[pid][3]]
        pid = procs[pid][0]
    return None


def jvm_rule(procs: dict, jvms: list[int], groups: dict[int, str], limit: int = JVM_LIMIT) -> dict[str, int]:
    """{part: pid} for every server JVM beyond the first ``limit`` (oldest first) and the part that started it."""
    out = {}
    for pid in jvms[limit:]:
        part = owning_part(procs, pid, groups)
        if part and part not in out:
            out[part] = pid
    return out


def read_groups(path: Path) -> dict[int, str]:
    """PARTS/running.tsv: "part<TAB>process group" a line (the drill rewrites it as parts start and end)."""
    out = {}
    try:
        for line in path.read_text(encoding="utf-8").splitlines():
            name, _, g = line.partition("\t")
            if g.strip().isdigit():
                out[int(g)] = name
    except OSError:
        pass
    return out


def cmd_guard(a) -> int:
    running = {"on": True}
    signal.signal(signal.SIGTERM, lambda *_: running.update(on=False))
    d = Path(a.dir)
    d.mkdir(parents=True, exist_ok=True)
    roots = [r for r in (a.roots or "").split(",") if r]
    ports = tuple(int(x) for x in a.owner_ports.split(","))
    owner, owner_at = set(owner_stack(ports)[0]), time.time()
    history: list[tuple[float, float, float]] = []
    ticks: dict = {}
    reported: set[int] = set()
    orphans_at = 0.0
    out = Path(a.out)
    with out.open("w", newline="") as fh:
        w = csv.DictWriter(fh, fieldnames=FIELDS + ["drill_jvms"])
        w.writeheader()
        while running["on"] and Path(f"/proc/{a.drill_pid}").exists():
            if time.time() - owner_at > 60:          # the owner may start or restart the stack mid-drill
                owner, owner_at = set(owner_stack(ports)[0]), time.time()
            procs = processes_full()
            jvms = drill_jvms(procs, roots, owner)
            row = sample(a.drill_pid, set(jvms), ticks, procs)
            row["drill_jvms"] = len(jvms)
            w.writerow(row)
            fh.flush()
            if time.time() - orphans_at > 30:        # lane servers whose registry folder is gone (item 24)
                orphans_at = time.time()
                for pid in reap_orphans(procs):
                    print(f"drill_monitor: reaped orphan lane server process group {pid}", file=sys.stderr)
                for gone in reap_idle_servers(procs):
                    print(f"drill_monitor: stopped idle lane server {gone}", file=sys.stderr)
            history.append((row["t"], row["load1"], row["avail_gb"]))
            history = [h for h in history if h[0] >= row["t"] - SHED_SECS - 30]
            rules = stop_rules(history)
            for part, pid in jvm_rule(procs, jvms, read_groups(d / "running.tsv"), a.jvm_limit).items():
                if pid not in reported:
                    reported.add(pid)
                    (d / f"{part}.abort").write_text(f"server JVM {pid} beyond {a.jvm_limit} (2 shared + 3 own) started by this part\n",
                                                    encoding="utf-8")
            state = {**rules, "load1": row["load1"], "avail_gb": row["avail_gb"], "drill_jvms": len(jvms), "t": row["t"],
                     "owner_gb": round(sum(procs[p][2] for p in owner if p in procs) / 2**30, 2)}
            tmp = d / "monitor.tmp"
            tmp.write_text(json.dumps(state), encoding="utf-8")
            tmp.replace(d / "monitor.json")
            time.sleep(a.every)
    return 0


def cmd_owner(a) -> int:
    pids, gb = owner_stack(tuple(int(x) for x in a.ports.split(",")))
    print(json.dumps({"pids": pids, "gb": gb}))
    return 0


def stop_tree(pid: int) -> None:
    procs = processes()
    for p in sorted(descendants(procs, pid), reverse=True):
        try:
            os.kill(p, signal.SIGTERM)
        except OSError:
            pass


def cmd_watch(a) -> int:
    running = {"on": True}
    signal.signal(signal.SIGTERM, lambda *_: running.update(on=False))
    out = Path(a.out)
    out.parent.mkdir(parents=True, exist_ok=True)
    ticks: dict = {}
    with out.open("w", newline="") as fh:
        w = csv.DictWriter(fh, fieldnames=FIELDS)
        w.writeheader()
        while running["on"]:
            if a.under and not Path(f"/proc/{a.under}").exists():
                break
            row = sample(a.under, ticks=ticks)
            w.writerow(row)
            fh.flush()
            if a.stop_below and a.stop_pid and row["avail_gb"] < a.stop_below:
                print(f"drill_monitor: available memory {row['avail_gb']} GB < {a.stop_below} GB: stopping {a.stop_pid}", file=sys.stderr)
                stop_tree(a.stop_pid)
                break
            time.sleep(a.every)
    return 0


def summarise(path: Path) -> dict:
    with path.open(newline="") as fh:
        rows = list(csv.DictReader(fh))
    if not rows:
        return {"samples": 0}
    num = lambda r, k: float(r.get(k) or 0)  # noqa: E731   (an older file has no load1 or CPU columns)
    out = {"samples": len(rows), "seconds": round(num(rows[-1], "t") - num(rows[0], "t")),
           "min_avail_gb": min(num(r, "avail_gb") for r in rows), "max_load1": max(num(r, "load1") for r in rows)}
    for k in KINDS:
        out[f"max_{k}_n"] = int(max(num(r, f"{k}_n") for r in rows))
        out[f"max_{k}_gb"] = round(max(num(r, f"{k}_gb") for r in rows), 2)
        out[f"max_{k}_cpu"] = round(max(num(r, f"{k}_cpu") for r in rows), 2)
    out["max_total_gb"] = round(max(sum(num(r, f"{k}_gb") for k in KINDS) for r in rows), 2)
    return out


def cmd_summary(a) -> int:
    s = summarise(Path(a.file))
    if a.json:
        print(json.dumps(s, indent=1))
    else:
        print(" ".join(f"{k}={v}" for k, v in s.items()))
    return 0


def main(argv: list[str] | None = None) -> int:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = p.add_subparsers(dest="cmd", required=True)
    s = sub.add_parser("watch")
    s.add_argument("--out", required=True)
    s.add_argument("--every", type=float, default=5.0)
    s.add_argument("--under", type=int)
    s.add_argument("--stop-below", type=float)
    s.add_argument("--stop-pid", type=int)
    s.set_defaults(fn=cmd_watch)
    s = sub.add_parser("guard")
    s.add_argument("--dir", required=True)
    s.add_argument("--out", required=True)
    s.add_argument("--drill-pid", type=int, required=True)
    s.add_argument("--roots", default="")
    s.add_argument("--every", type=float, default=5.0)
    s.add_argument("--jvm-limit", type=int, default=JVM_LIMIT)
    s.add_argument("--owner-ports", default="18480,18791,18792,17480")
    s.set_defaults(fn=cmd_guard)
    s = sub.add_parser("owner")
    s.add_argument("--ports", default="18480,18791,18792,17480")
    s.set_defaults(fn=cmd_owner)
    s = sub.add_parser("summary")
    s.add_argument("file")
    s.add_argument("--json", action="store_true")
    s.set_defaults(fn=cmd_summary)
    a = p.parse_args(argv)
    return a.fn(a)


if __name__ == "__main__":
    sys.exit(main())
