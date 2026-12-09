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

"""The release drill's console planner (tools/drill.sh; docs/guides/CLI_REFERENCE.md, "The release drill").

  drill_plan.py lanes  --tests DIR --durations FILE --out DIR [--exclude FILE ...] [--browser-workers N] [--other-workers N]
      Splits the console test files into two lanes and orders each longest first (from the recorded durations):
      browser.txt  the files that drive a browser or start a live stack on the scratch ports (worker_port, a *_stack module)
      other.txt    the rest; they share no scratch port with the browser lane, so the two lanes run side by side safely
  drill_plan.py workers [--mem-gb GB] [--threads N] [--per-worker-gb GB] [--reserve-gb GB] [--max N]
      The browser lane's worker count: the memory available (MemAvailable unless given) less what the drill's other jobs need,
      divided by one browser worker's measured budget, capped at the CPU threads less two and at the scratch ports' limit
      (docs/architecture/TEST_HARNESS.md, "Worker sizing").
  drill_plan.py sized [--threads N]
      The drill's default workers by the machine, "browser other tools": max(2, threads / 3), max(2, threads / 4) and max(2, threads / 6)
      (24 threads: 8, 6 and 4; the 50-minute drill of 2026-11-30: the browser lane on the shared lane servers, the rest niced).
  drill_plan.py order --durations FILE [--default SECONDS] FILE...
      The files given, longest first by the recorded seconds (a file never measured counts --default): the tools' lanes hand them to
      pytest-xdist in this order (--dist loadfile), so the long files start first.
  drill_plan.py budgets [--lanes a,b,...]
      Each lane's wall budget in seconds and memory share in GB ("lane seconds gb when" per line, then "memory <at once> <budget>"; DRILL_BUDGET_<LANE> overrides, e.g. DRILL_BUDGET_TOOLS_A=900): the drill
      prints them at the start of its lanes and names every lane over its budget at the end.
  drill_plan.py windows [--parts a,b,...]
      The parts' budget by window (Fable's i9b drill design): per window the threads and GB of its committed parts (fillers listed, admitted
      only into room) plus the servers held then (S1, S2, the three own slots) and the owner's stack (measured by its ports, budgeted at
      least 8 GB / 2 threads); exit 1 when a window is over 22 threads or 40 GB (DRILL_MAX_THREADS, DRILL_MAX_GB). tools/drill.sh --plan
      prints it and the drill refuses to start over it.
  drill_plan.py wait-memory [--gb GB] [--limit SECONDS]
      Blocks until that much memory is free (the memory budget of the drill's heavy Java jobs).
  drill_plan.py budget --timings FILE [--budget SECONDS] [--exceptions FILE] [--out FILE]
      The files of one run over the per-file time budget (a file's tests' seconds together), each flagged; exit 0 (a report).
      A file whose tests are spread one by one (marked ``spread``) has no file budget: the workers share its tests.
  drill_plan.py static [--kind console|tools]
      The quick file checks (tests marked ``static``: they read files and start no server, console or browser), which the drill's
      gate runs so that they fail in its first minutes (docs/architecture/TEST_HARNESS.md, "Quick file checks"). console: every
      console test file with such a test (the gate runs them with -m static, the lanes with -m "not static"); tools: every tools
      test file marked static as a whole (the gate runs each in its own process, the tools' lanes leave them out).
  drill_plan.py merge  --durations FILE TIMINGS...
      Folds one run's per-file seconds (tools/drillkit/drill_timings.py) into the recorded durations.
  drill_plan.py rerun  --report FILE... --durations FILE --known FILE --logs DIR --python PY [--parallel N] [--label NAME]
      Runs each failed test once more, file by file, under a time limit per file (twice its recorded duration, at least
      10 minutes); continues past a file that fails again and reports every one. A test listed in the known file is reported
      as accepted and not run again. Exit 0 when every failed test passed the second time or is accepted.

Standard library only: the drill runs it with the console's Python before anything is installed for the tests.
"""
from __future__ import annotations

import argparse
import ast
import json
import os
import re
import subprocess
import sys
import time
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(Path(__file__).resolve().parent))
# a file's seconds when it has never been measured: a browser file is assumed slow, so it starts early
DEFAULT_BROWSER_SECONDS = 120.0
DEFAULT_OTHER_SECONDS = 15.0
# what the files known to be slow took alone on the release machine, until this machine has measured them itself
SEED_SECONDS = {"drishti-console/tests/test_render_console_browser.py": 1300.0,
                "drishti-console/tests/test_exposure_explorer_browser.py": 700.0}
MIN_LIMIT = 600              # a re-run's time limit is twice the file's recorded duration, never under 10 minutes
UNKNOWN_LIMIT = 1200         # and 20 minutes for a file never measured
COLLECT_ERROR = re.compile(r"^ERROR ([^ :]+\.py)(?: - .*)?$")
FAILED_LINE = re.compile(r"^(?:FAILED|ERROR) ([^ ]+::[^ ]+(?: [^-][^ ]*)*)(?: - .*)?$")
BROWSER_WORDS = re.compile(r"playwright|chromium", re.IGNORECASE)
PORT_WORDS = re.compile(r"worker_ports?\(|PYTEST_XDIST_WORKER")
STATIC_ANY = re.compile(r"^\s*(?:@pytest\.mark\.static\b|pytestmark\s*=.*\bpytest\.mark\.static\b)", re.MULTILINE)
STATIC_MODULE = re.compile(r"^pytestmark\s*=.*\bpytest\.mark\.static\b", re.MULTILINE)
SPREAD_WORDS = re.compile(r"^(?:@pytest\.mark\.spread\b|pytestmark\s*=.*\bpytest\.mark\.spread\b)", re.MULTILINE)
# one browser worker's memory at its peak (its Chromium, its stand-in console, its real server's JVM and that of the file it runs),
# measured on the release machine (TEST_HARNESS.md, "Measurements": about 4 GB a worker at 9 workers, 2026-11-05); the drill's Java
# verify and other lane are reserved beside it
PER_WORKER_GB = 3.0
RESERVE_GB = 24.0
MAX_WORKERS = 12             # drishti-console/tests/scratch_ports.py MAX_WORKERS: each worker's ports in a block of their own
BUDGET_SECONDS = 300         # a browser file's tests together; a longer file is split into spread tests or listed with its reason


# ---- durations ---------------------------------------------------------------------------------------------------------------

def load_durations(path: Path, seed: bool = True) -> dict[str, float]:
    """The recorded seconds per test file (repository-relative path) over the seed; only the seed when nothing is recorded yet."""
    out = dict(SEED_SECONDS) if seed else {}
    out.update(_read_files(path))
    return out


def _read_files(path: Path) -> dict[str, float]:
    try:
        data = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return {}
    files = data.get("files", data) if isinstance(data, dict) else {}
    return {str(k): float(v) for k, v in files.items() if isinstance(v, (int, float))}


def merge(durations: Path, timings: list[Path]) -> dict[str, float]:
    """Each file's latest measured seconds replace the recorded ones; files not measured this run keep theirs."""
    known = _read_files(durations)
    for t in timings:
        known.update(_read_files(t))
    durations.parent.mkdir(parents=True, exist_ok=True)
    tmp = durations.with_suffix(".tmp")
    tmp.write_text(json.dumps({"updated": time.strftime("%Y-%m-%dT%H:%M:%S"), "files": dict(sorted(known.items()))}, indent=1) + "\n",
                   encoding="utf-8")
    tmp.replace(durations)
    return known


# ---- lanes -------------------------------------------------------------------------------------------------------------------

def _local_imports(path: Path, names: set[str]) -> set[str]:
    """The modules of the tests folder that this file imports (import x, from x import y)."""
    try:
        tree = ast.parse(path.read_text(encoding="utf-8"), str(path))
    except (OSError, SyntaxError, ValueError):
        return set()
    out = set()
    for node in ast.walk(tree):
        if isinstance(node, ast.Import):
            out |= {a.name.split(".")[0] for a in node.names}
        elif isinstance(node, ast.ImportFrom) and node.module and not node.level:
            out.add(node.module.split(".")[0])
    return out & names


def classify(tests: Path) -> dict[str, bool]:
    """test file name -> True when it belongs in the browser lane: it drives a browser (Playwright, Chromium) or starts something
    on the scratch ports (scratch_ports.worker_port, a module reading PYTEST_XDIST_WORKER), itself or through a helper module it
    imports, at any depth. Two pytest sessions number their workers alike (gw0, gw1, ...), so every file that uses the worker's
    port offset must run in one session."""
    modules = {p.stem: p for p in tests.glob("*.py")}
    text = {name: p.read_text(encoding="utf-8", errors="replace") for name, p in modules.items()}
    direct = {name for name, t in text.items() if BROWSER_WORDS.search(t) or PORT_WORDS.search(t)}
    direct.discard("scratch_ports")          # the helper itself: a file that imports it is caught below
    direct.discard("conftest")               # every file has it; its browser fixtures count where a test asks for them
    imports = {name: _local_imports(p, set(modules) - {"conftest"}) for name, p in modules.items()}
    heavy = set(direct) | {"scratch_ports"}
    changed = True
    while changed:                            # a helper that imports a heavy helper is heavy too
        changed = False
        for name, deps in imports.items():
            if name not in heavy and deps & heavy:
                heavy.add(name)
                changed = True
    return {p.name: (p.stem in heavy or p.name.endswith("_browser.py")) for p in sorted(tests.glob("test_*.py"))}


def _text(p: Path) -> str:
    return p.read_text(encoding="utf-8", errors="replace")


def static_files(kind: str, tests: Path | None = None) -> list[str]:
    """The quick file checks, repository-relative and sorted: for "console" every console test file with a test marked static
    (per test or for the whole file); for "tools" every test file under tools/ marked static as a whole."""
    if kind == "console":
        files = sorted((tests or ROOT / "drishti-console" / "tests").glob("test_*.py"))
        return [os.path.relpath(p, ROOT) for p in files if STATIC_ANY.search(_text(p))]
    skip = {".venv", "cache", "node_modules", "tests"}      # IGNORE patterns: a user's own virtual environment is never scanned
    files = sorted(p for p in (ROOT / "tools").rglob("test_*.py") if not skip & set(p.relative_to(ROOT / "tools").parts[:-1]))
    return [os.path.relpath(p, ROOT) for p in files if STATIC_MODULE.search(_text(p))]


def cmd_static(a) -> int:
    files = static_files(a.kind, Path(a.tests) if a.tests else None)
    sys.stdout.write("".join(f + "\n" for f in files))
    return 0 if files else 1                       # none found is a mistake (a mark misspelt, a path moved), never a silent pass


def lpt_makespan(seconds: list[float], workers: int) -> float:
    """The wall time of these files on this many workers, longest first, each to the worker that frees first."""
    loads = [0.0] * max(1, workers)
    for s in sorted(seconds, reverse=True):
        i = loads.index(min(loads))
        loads[i] += s
    return max(loads)


def plan_lanes(tests: Path, durations: dict[str, float], exclude: set[str]) -> dict[str, list[tuple[str, float]]]:
    """{"browser": [(path, seconds)], "other": [...]}, each longest first; paths relative to the repository."""
    lanes: dict[str, list[tuple[str, float]]] = {"browser": [], "other": []}
    for name, browser in classify(tests).items():
        rel = os.path.relpath(tests / name, ROOT)
        if rel in exclude or name in exclude or STATIC_MODULE.search(_text(tests / name)):   # a file of quick checks: the gate's
            continue
        secs = durations.get(rel, DEFAULT_BROWSER_SECONDS if browser else DEFAULT_OTHER_SECONDS)
        lanes["browser" if browser else "other"].append((rel, secs))
    for files in lanes.values():
        files.sort(key=lambda f: (-f[1], f[0]))
    return lanes


def spread_files(tests: Path) -> set[str]:
    """The test files whose tests are spread one by one (marked ``spread``): repository-relative paths."""
    return {os.path.relpath(p, ROOT) for p in tests.glob("test_*.py") if SPREAD_WORDS.search(p.read_text(encoding="utf-8", errors="replace"))}


def lane_makespan(files: list[tuple[str, float]], spread: set[str], workers: int) -> float:
    """The lane's wall time: the file groups longest first on the workers, then the spread files' tests filling them evenly."""
    loads = [0.0] * max(1, workers)
    for secs in sorted((x for p, x in files if p not in spread), reverse=True):
        loads[loads.index(min(loads))] += secs
    rest = sum(x for p, x in files if p in spread)
    while rest > 0.01:                       # water-filling: the spread work goes to the least loaded workers
        loads.sort()
        k = sum(1 for x in loads if x <= loads[0] + 1e-9)
        step = min(rest / k, (loads[k] - loads[0]) if k < len(loads) else rest / k)
        for i in range(k):
            loads[i] += step
        rest -= step * k
    return max(loads)


def cmd_lanes(a) -> int:
    durations = load_durations(Path(a.durations))
    exclude = set()
    for e in a.exclude or []:
        exclude |= {os.path.relpath(Path(p).resolve(), ROOT) for p in sorted(ROOT.glob(e))} if any(c in e for c in "*?[") else {e}
    lanes = plan_lanes(Path(a.tests), durations, exclude)
    out = Path(a.out)
    out.mkdir(parents=True, exist_ok=True)
    workers = {"browser": a.browser_workers, "other": a.other_workers}
    for lane, files in lanes.items():
        (out / f"{lane}.txt").write_text("".join(f"{p}\n" for p, _ in files), encoding="utf-8")
        secs = [s for _, s in files]
        measured = sum(1 for p, _ in files if p in durations)
        top = ", ".join(f"{Path(p).name} {s:.0f}s" for p, s in files[:3])
        spread = spread_files(Path(a.tests)) if lane == "browser" else set()
        print(f"drill: console lane {lane}: {len(files)} files ({measured} with a recorded time, {len(spread)} spread by test), {sum(secs):.0f}s "
              f"of work, about {lane_makespan(files, spread, workers[lane]):.0f}s on {workers[lane]} workers; longest: {top}")
    return 0


# ---- worker sizing and budgets ------------------------------------------------------------------------------------------------

def mem_available_gb() -> float:
    try:
        for line in Path("/proc/meminfo").read_text().splitlines():
            if line.startswith("MemAvailable:"):
                return int(line.split()[1]) / 1048576
    except OSError:
        pass
    return 16.0


def browser_workers(mem_gb: float, threads: int, per_worker_gb: float = PER_WORKER_GB, reserve_gb: float = RESERVE_GB,
                    cap: int = MAX_WORKERS) -> int:
    """How many browser workers fit: (memory less the reserve) / one worker's budget, at most threads - 2 and the ports' cap, at least 1."""
    by_mem = int(max(0.0, mem_gb - reserve_gb) // per_worker_gb)
    return max(1, min(by_mem, max(1, threads - 2), cap))


def sized_workers(cpus: int) -> tuple[int, int, int]:
    """The drill's default workers by the machine: browser max(2, cpus / 3), other max(2, cpus / 4), each tools lane max(2, cpus / 6)
    (24 CPUs: 8, 6 and 4; the browser lane at most the scratch ports' 12). The browser workers share the lane servers (one server per set-up for the lane), so a worker is its Chromium
    and the files that keep a server of their own; the memory floor (DRILL_MIN_FREE_GB) holds a test back while memory is short."""
    return min(MAX_WORKERS, max(2, cpus // 3)), max(2, cpus // 4), max(2, cpus // 6)


def cmd_sized(a) -> int:
    print(" ".join(str(n) for n in sized_workers(a.threads or os.cpu_count() or 4)))
    return 0


#: each lane's wall budget in seconds (the 50-minute drill: the gate in 7 minutes, every lane at once in the 43 after it); the drill prints
#: them at the start and names a lane over its budget at the end. java-core and java-it: the Java 21 verify split in two concurrent lanes.
LANE_BUDGETS = {"gate": 420, "browser": 2100, "other": 600, "tools-a": 600, "tools-b": 600, "java21": 2400, "java-core": 2400,
                "java-it": 2400, "java25": 2700, "containers": 2700, "anywhere": 1200, "dropin": 900, "total": 3000}


#: each lane's memory share in GB: ONE budget for the drill (DRILL_MEMORY_GB, default 48 of the 61 GB machine): the lanes that start at once must
#: fit it; java25 and the Testcontainers run start after the browser lane (they are not counted against it). browser: its ceiling (DRILL_BROWSER_MAX_GB).
LANE_GB = {"browser": 16, "other": 3, "tools-a": 3, "tools-b": 3, "java21": 14, "java-core": 8, "java-it": 10, "java25": 5, "containers": 2,
           "anywhere": 2, "dropin": 1}
AFTER_BROWSER = ("java25",)   # started once the browser lane has finished (memory), when it runs


def lane_gb(lane: str) -> int:
    """The lane's memory share: DRILL_GB_<LANE> or the default (the browser lane: DRILL_BROWSER_MAX_GB)."""
    env = os.environ.get("DRILL_GB_" + lane.upper().replace("-", "_"), "") or (os.environ.get("DRILL_BROWSER_MAX_GB", "") if lane == "browser" else "")
    return int(env) if env.isdigit() else LANE_GB.get(lane, 2)


def lane_budget(lane: str) -> int:
    """The lane's budget: DRILL_BUDGET_<LANE> (upper case, - as _) or the default (2400 s for a lane not listed)."""
    env = os.environ.get("DRILL_BUDGET_" + lane.upper().replace("-", "_"), "")
    return int(env) if env.isdigit() else LANE_BUDGETS.get(lane, 2400)


def cmd_budgets(a) -> int:
    """"lane seconds gb when" per lane (when: "start" or "after-browser"); the last line "memory <at once> <budget>" for the lanes given."""
    lanes = [l for l in (a.lanes or ",".join(LANE_BUDGETS)).split(",") if l]
    at_once = 0
    for lane in lanes:
        when = "after-browser" if lane in AFTER_BROWSER and "browser" in lanes else "start"
        gb = lane_gb(lane) if lane in LANE_GB else 0
        at_once += gb if when == "start" else 0
        print(f"{lane} {lane_budget(lane)} {gb} {when}")
    if a.lanes:
        print(f"memory {at_once} {int(os.environ.get('DRILL_MEMORY_GB') or 48)}")
    return 0


#: the servers the drill holds (threads, GB): S1 auth -Xmx8g, S2 in-tree / var-all -Xmx4g, the three own slots at -Xmx1.5g each (Fable's i9b
#: drill design); a server's resident memory is its heap and about 1 GB more. Assumed until a W2-shaped run measures them (DRILL_SERVER_<X>_GB).
SERVERS = {"S1": (3.0, 9.0), "S2": (1.5, 5.0), "own": (3.0, 6.0)}
OWNER_PORTS = (18480, 18791, 18792, 17480)     # the owner's stack: 3 nodes and the console (CLAUDE.md); never touched, always counted
OWNER_FLOOR = (2.0, 8.0)                       # budgeted at least this (measured 6.0 GB, ~0.9 thread): it can start or grow mid-drill
#: 20 threads (i9d drill, monitor-drill.csv: the drill's own parts drove load1 to 40-50 on 24 threads; load p90 of 24 or less is the target)
#: and, in a window that runs browser parts, at most 5 server JVMs at once (load median 22 or less up to 5, 38-42 with 6 to 8), 6 otherwise.
MAX_THREADS, MAX_GB = 20.0, 40.0
MAX_JVMS_BROWSER, MAX_JVMS = 5, 6
JVMS = {"S1": 1, "S2": 1, "own": 3}


def server_cost(name: str) -> tuple[float, float]:
    t, g = SERVERS[name]
    env = os.environ.get(f"DRILL_SERVER_{name.upper()}_GB", "")
    return t, (float(env) if env.replace(".", "", 1).isdigit() else g)


def owner_cost(measured_gb: float | None = None) -> tuple[float, float, float]:
    """(threads, GB budgeted, GB measured) of the owner's stack: its processes found by their listening ports (drill_monitor.owner_stack)."""
    if measured_gb is None:
        import drill_monitor
        measured_gb = drill_monitor.owner_stack(OWNER_PORTS)[1]
    return OWNER_FLOOR[0], max(OWNER_FLOOR[1], round(measured_gb + 0.49)), measured_gb


def caps() -> tuple[float, float]:
    def f(k, d):
        try:
            return float(os.environ.get(k) or d)
        except ValueError:
            return d
    return f("DRILL_MAX_THREADS", MAX_THREADS), f("DRILL_MAX_GB", MAX_GB)


def jvm_limit(browser: bool) -> int:
    """The server JVMs a window may hold: DRILL_PLAN_JVM_LIMIT when set (the operator's, at the plan only), else 5 beside browser parts, 6 otherwise."""
    env = os.environ.get("DRILL_PLAN_JVM_LIMIT", "")
    return int(env) if env.isdigit() else (MAX_JVMS_BROWSER if browser else MAX_JVMS)


def window_budget(parts: list, owner: tuple[float, float]) -> list[dict]:
    """Per window W1..W4: its committed parts, fillers, servers held, threads and GB (parts, servers and the owner's stack). S1 and S2 are
    held from the gate to the end of W3 when any part uses them; the own slots in a window where a part uses them."""
    uses = lambda srv: any(srv in p.servers for p in parts)   # noqa: E731
    out = []
    for w in ("W1", "W2", "W3", "W4"):
        here = [p for p in parts if w in p.windows]
        committed = [p for p in here if not p.filler]
        servers = [x for x in ("S1", "S2") if w != "W4" and uses(x)] + (["own"] if any("own" in p.servers for p in here) else [])
        thr = sum(p.threads for p in committed) + sum(server_cost(x)[0] for x in servers) + owner[0]
        gb = sum(p.gb for p in committed) + sum(server_cost(x)[1] for x in servers) + owner[1]
        browser = any(p.lane == "browser" for p in committed)
        out.append({"window": w, "jvms": sum(JVMS[x] for x in servers), "jvm_limit": jvm_limit(browser), "browser": browser,
                    "parts": [p.name for p in committed], "fillers": [p.name for p in here if p.filler], "servers": servers,
                    "threads": round(thr, 2), "gb": round(gb, 2)})
    return out


def cmd_windows(a) -> int:
    import drill_parts
    names = [n for n in (a.parts or "").split(",") if n]
    if not names:                      # every part with members (a job always runs): an empty part holds no room
        units = drill_parts.all_units()
        names = [p.name for p in drill_parts.parts() if p.admitted and (p.kind == "job" or drill_parts.members(p.name, units))]
    ps = [p for p in drill_parts.parts() if p.admitted and p.name in names]
    othr, ogb, measured = owner_cost()
    max_t, max_g = caps()
    print(f"servers: S1 {server_cost('S1')[0]:g} threads {server_cost('S1')[1]:g} GB; S2 {server_cost('S2')[0]:g}/{server_cost('S2')[1]:g}; "
          f"own slots (3) {server_cost('own')[0]:g}/{server_cost('own')[1]:g}; owner's stack measured {measured:.1f} GB on ports "
          f"{','.join(map(str, OWNER_PORTS))}, budgeted {othr:g} threads {ogb:g} GB")
    over = []
    for row in window_budget(ps, (othr, ogb)):
        bad = row["threads"] > max_t or row["gb"] > max_g or row["jvms"] > row["jvm_limit"]
        if bad:
            over.append(row["window"])
        print(f"{row['window']:<3} JVMs {row['jvms']}/{row['jvm_limit']}{'b' if row['browser'] else ' '} threads {row['threads']:>5g}/{max_t:g}  GB {row['gb']:>5g}/{max_g:g}  {'OVER' if bad else 'ok  '}  "
              f"servers {'+'.join(row['servers']) or '-'}  parts {', '.join(row['parts']) or '-'}"
              + (f"  fillers (room only) {', '.join(row['fillers'])}" if row["fillers"] else ""))
    if over:
        print(f"drill_plan: REFUSED: window {', '.join(over)} over {max_t:g} threads, {max_g:g} GB or its server JVM limit "
              f"({MAX_JVMS_BROWSER} beside browser parts, {MAX_JVMS} otherwise): fewer workers "
              "(DRILL_PART_<NAME>_WORKERS) or a part moved to another window", file=sys.stderr)
        return 1
    return 0


def cmd_order(a) -> int:
    known = _read_files(Path(a.durations))
    for f in sorted(a.files, key=lambda f: -known.get(f, a.default)):
        print(f)
    return 0


def cmd_wait_memory(a) -> int:
    """Blocks until ``--gb`` are free: the memory budget (two heavy jobs when 20 GB are free). Exit 0 either way after ``--limit`` seconds, saying so."""
    began = time.monotonic()
    while mem_available_gb() < a.gb:
        if time.monotonic() - began > a.limit:
            print(f"drill: only {mem_available_gb():.0f} GB free after {a.limit}s; starting anyway")
            return 0
        time.sleep(10)
    print(f"drill: {mem_available_gb():.0f} GB free after {time.monotonic() - began:.0f}s")
    return 0


def cmd_workers(a) -> int:
    mem = a.mem_gb if a.mem_gb is not None else mem_available_gb()
    threads = a.threads or os.cpu_count() or 4
    print(browser_workers(mem, threads, a.per_worker_gb, a.reserve_gb, a.max))
    return 0


def load_exceptions(path: Path) -> dict[str, str]:
    """{file: reason} from a budget exceptions file: one ``path  # reason`` per line."""
    out = {}
    try:
        for line in path.read_text(encoding="utf-8").splitlines():
            if line.strip() and not line.lstrip().startswith("#"):
                name, _, why = line.partition("#")
                out[name.strip()] = why.strip()
    except OSError:
        pass
    return out


def over_budget(timings: dict[str, float], budget: float, exceptions: dict[str, str]) -> list[tuple[str, float, str]]:
    """(file, seconds, reason or "") for every file over the budget, longest first; a listed file keeps its reason."""
    return sorted(((f, x, exceptions.get(f, "")) for f, x in timings.items() if x > budget), key=lambda r: -r[1])


def cmd_budget(a) -> int:
    spread = spread_files(Path(a.tests))          # spread by test: the workers share them, a file's total is not a wall time
    timings = {f: x for f, x in _read_files(Path(a.timings)).items() if f not in spread}
    rows = over_budget(timings, a.budget, load_exceptions(Path(a.exceptions)) if a.exceptions else {})
    lines = [f"OVER BUDGET {x:6.0f}s > {a.budget:.0f}s  {f}"
             + (f"  (listed: {why})" if why else "  (not listed: split it into spread tests, or list it with its reason)") for f, x, why in rows]
    text = "".join(line + "\n" for line in lines)
    if a.out:
        Path(a.out).write_text(text, encoding="utf-8")
    print(f"drill: per-file budget {a.budget:.0f}s: {len(rows)} file(s) over ({sum(1 for r in rows if not r[2])} not listed)")
    sys.stdout.write(text)
    return 0


# ---- re-runs -----------------------------------------------------------------------------------------------------------------

def failed_ids(reports: list[Path]) -> list[str]:
    """The failed and errored test ids of these pytest outputs (their -rfE summary), in order, without repeats."""
    seen: dict[str, None] = {}
    for r in reports:
        try:
            lines = r.read_text(encoding="utf-8", errors="replace").splitlines()
        except OSError:
            continue
        for line in lines:
            m = FAILED_LINE.match(line)
            if m:
                seen.setdefault(plain_id(m.group(1)), None)
    return list(seen)


def plain_id(test_id: str) -> str:
    """A test id without the group pytest-xdist appends under --dist loadgroup (``...::test_x[a]@test_file.py``): the id pytest takes.
    pytest 9.2 prints a parametrized test's group inside the brackets' close (``...::test_x[a]@test_file.py]``): that suffix goes too.
    A test that is already in a group of its own (xdist_group) gets the file's group after it (``...::test_x@own-livestack@own-livestack``):
    every group suffix goes."""
    while True:
        at = test_id.rfind("@")
        if at <= test_id.rfind("::"):
            return test_id
        tail = test_id[at + 1:]
        if "]" not in tail or (tail.endswith("]") and "[" not in tail and tail.count("]") == 1 and test_id[at - 1] == "]"):
            test_id = test_id[:at]
        else:
            return test_id


def collection_errors(reports: list[Path]) -> list[str]:
    """The files that could not be collected (an ERROR line naming a file, not a test): nothing of theirs ran, so no re-run helps."""
    out: dict[str, None] = {}
    for r in reports:
        try:
            for line in r.read_text(encoding="utf-8", errors="replace").splitlines():
                m = COLLECT_ERROR.match(line)
                if m:
                    out.setdefault(m.group(1), None)
        except OSError:
            continue
    return list(out)


def load_known(path: Path) -> list[tuple[str, str]]:
    """(pattern, reason) per line `test id or fnmatch pattern | reason`; # starts a comment line."""
    out = []
    try:
        lines = path.read_text(encoding="utf-8").splitlines()
    except OSError:
        return out
    for line in lines:
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        pattern, _, reason = line.partition("|")
        out.append((pattern.strip(), reason.strip() or "no reason given"))
    return out


def known_reason(test_id: str, known: list[tuple[str, str]]) -> str | None:
    """The reason a known entry gives for this test, None when none matches. An entry is the test id; * in it matches any text
    (brackets are literal: they belong to parametrised ids)."""
    for pattern, reason in known:
        if test_id == pattern or re.fullmatch(".*".join(re.escape(part) for part in pattern.split("*")), test_id):
            return reason
    return None


def limit_for(file: str, durations: dict[str, float]) -> int:
    secs = durations.get(file)
    return UNKNOWN_LIMIT if secs is None else max(MIN_LIMIT, int(2 * secs))


def _rerun_file(file: str, ids: list[str], limit: int, python: str, logs: Path) -> tuple[str, int, float]:
    log = logs / f"rerun-{Path(file).stem}.log"
    began = time.monotonic()
    with log.open("w", encoding="utf-8") as fh:
        # a browser that dies mid-test leaves Playwright waiting for ever: a hung re-run must fail the drill, not block it
        rc = subprocess.run(["timeout", "--kill-after=30", str(limit), python, "-m", "pytest", "-q", "-rfE", "-p", "no:xdist", *ids],
                            cwd=ROOT, stdout=fh, stderr=subprocess.STDOUT, check=False).returncode
    return file, rc, time.monotonic() - began


def keep_first_attempt(test_id: str, reports: list[Path], logs: Path) -> Path | None:
    """The first run's text of a test that failed once and passed on the re-run, written to ``<logs>/failures/<test>-first-attempt.txt``:
    its section of the pytest output (from its ``____ name ____`` header to the next one) and its ``FAILED`` summary line, so a flake never
    loses its cause. None when the reports hold nothing of it."""
    name = test_id.split("::")[-1].split("[")[0]
    header = re.compile(r"^_{3,} (.+?) _{3,}$")
    parts: list[str] = []
    for r in reports:
        try:
            lines = r.read_text(encoding="utf-8", errors="replace").splitlines()
        except OSError:
            continue
        keep = False
        for line in lines:
            m = header.match(line)
            if m:
                keep = name in m.group(1)
            if keep or (line.startswith(("FAILED ", "ERROR ")) and test_id in line):
                parts.append(line)
    if not parts:
        return None
    folder = logs / "failures"
    folder.mkdir(parents=True, exist_ok=True)
    out = folder / (re.sub(r"[^A-Za-z0-9_.-]+", "_", test_id) + "-first-attempt.txt")
    out.write_text("\n".join(parts) + "\n", encoding="utf-8")
    return out


def cmd_rerun(a) -> int:
    logs = Path(a.logs)
    logs.mkdir(parents=True, exist_ok=True)
    label = a.label or "console"
    reports = [Path(r) for r in a.report]
    broken = collection_errors(reports)
    if broken:
        print(f"drill: {label}: FAILED: these files could not be collected (their tests never ran):", file=sys.stderr)
        for f in broken:
            print(f"  {f}", file=sys.stderr)
        return 1
    failed = failed_ids(reports)
    if not failed:
        print(f"drill: {label}: the suite failed with no failed test to re-run (a collection error, a crash or the time limit?)",
              file=sys.stderr)
        return 1
    known = load_known(Path(a.known))
    accepted = [(t, known_reason(t, known)) for t in failed if known_reason(t, known) is not None]
    todo = [t for t in failed if known_reason(t, known) is None]
    durations = load_durations(Path(a.durations))
    by_file: dict[str, list[str]] = {}
    for t in todo:
        by_file.setdefault(t.split("::", 1)[0], []).append(t)
    print(f"drill: {label}: {len(failed)} failed the first time; re-running {len(todo)} in {len(by_file)} files once "
          f"({a.parallel} at a time), {len(accepted)} known and accepted", file=sys.stderr)
    for t in todo:
        print(f"  {t}", file=sys.stderr)
    # the longest files first, so the time limits of the slow ones overlap the short ones
    order = sorted(by_file, key=lambda f: -durations.get(f, 0.0))
    results: dict[str, tuple[int, float]] = {}
    with ThreadPoolExecutor(max_workers=max(1, a.parallel)) as pool:
        futures = [pool.submit(_rerun_file, f, by_file[f], limit_for(f, durations), a.python, logs) for f in order]
        for fut in futures:
            f, rc, secs = fut.result()
            results[f] = (rc, secs)
            state = "passed" if rc == 0 else ("TIME LIMIT" if rc in (124, 137) else f"FAILED again (exit {rc})")
            print(f"drill: {label}: re-ran {f} in {secs:.0f}s (limit {limit_for(f, durations)}s): {state}", file=sys.stderr)
    again = {f: rc for f, (rc, _) in results.items() if rc != 0}
    flaky = [t for f, (rc, _) in results.items() if rc == 0 for t in by_file[f]]
    if flaky:
        with (logs / "flakes.log").open("a", encoding="utf-8") as fh:
            head = subprocess.run(["git", "log", "--oneline", "-1"], cwd=ROOT, capture_output=True, text=True, check=False).stdout.strip()
            fh.write(f"{time.strftime('%Y-%m-%dT%H:%M:%S%z')} {head}\n" + "".join(f"{t}\n" for t in flaky))
        print(f"drill: {label}: FLAKY (failed once, passed again), kept in {logs / 'flakes.log'}:", file=sys.stderr)
        for t in flaky:
            kept = keep_first_attempt(t, reports, logs)
            print(f"  {t}" + (f" (first attempt: {kept})" if kept else ""), file=sys.stderr)
    if accepted:
        print(f"drill: {label}: known and accepted (tools/drill-known.txt), not failing the drill:", file=sys.stderr)
        for t, why in accepted:
            print(f"  {t}\n      {why}", file=sys.stderr)
    if again:
        print(f"drill: {label}: FAILED twice ({len(again)} files; each log under {logs}/rerun-<file>.log):", file=sys.stderr)
        for f, rc in again.items():
            print(f"  {f} (exit {rc}{': the time limit' if rc in (124, 137) else ''})", file=sys.stderr)
            for t in by_file[f]:
                print(f"    {t}", file=sys.stderr)
        return 1
    return 0


def main(argv: list[str] | None = None) -> int:
    p = argparse.ArgumentParser(prog="drill_plan.py", description="The release drill's console planner: lanes, durations, re-runs.")
    sub = p.add_subparsers(dest="cmd", required=True)
    s = sub.add_parser("lanes", help="split the console files into the browser and the other lane, longest first")
    s.add_argument("--tests", default=str(ROOT / "drishti-console" / "tests"))
    s.add_argument("--durations", required=True)
    s.add_argument("--out", required=True)
    s.add_argument("--exclude", nargs="*", help="files (or globs) run elsewhere, such as the gate's docs tests")
    s.add_argument("--browser-workers", type=int, default=4)
    s.add_argument("--other-workers", type=int, default=8)
    s.set_defaults(run=cmd_lanes)
    s = sub.add_parser("workers", help="the browser lane's worker count from the memory available and the CPU threads")
    s.add_argument("--mem-gb", type=float)
    s.add_argument("--threads", type=int)
    s.add_argument("--per-worker-gb", type=float, default=PER_WORKER_GB)
    s.add_argument("--reserve-gb", type=float, default=RESERVE_GB)
    s.add_argument("--max", type=int, default=MAX_WORKERS)
    s.set_defaults(run=cmd_workers)
    s = sub.add_parser("sized", help="the default browser and other workers by the CPU threads: 'browser other'")
    s.add_argument("--threads", type=int)
    s.set_defaults(run=cmd_sized)
    s = sub.add_parser("order", help="the files given, longest first by the recorded seconds")
    s.add_argument("--durations", required=True)
    s.add_argument("--default", type=float, default=60.0)
    s.add_argument("files", nargs="*")
    s.set_defaults(run=cmd_order)
    s = sub.add_parser("budgets", help="each lane's wall budget in seconds")
    s.add_argument("--lanes")
    s.set_defaults(run=cmd_budgets)
    s = sub.add_parser("windows", help="the parts' threads and GB per window; exit 1 over 22 threads or 40 GB")
    s.add_argument("--parts")
    s.set_defaults(run=cmd_windows)
    s = sub.add_parser("wait-memory", help="block until this much memory is free")
    s.add_argument("--gb", type=float, default=20.0)
    s.add_argument("--limit", type=int, default=3600)
    s.set_defaults(run=cmd_wait_memory)
    s = sub.add_parser("budget", help="flag the files of one run over the per-file time budget")
    s.add_argument("--timings", required=True)
    s.add_argument("--tests", default=str(ROOT / "drishti-console" / "tests"))
    s.add_argument("--budget", type=float, default=BUDGET_SECONDS)
    s.add_argument("--exceptions")
    s.add_argument("--out")
    s.set_defaults(run=cmd_budget)
    s = sub.add_parser("static", help="the quick file checks the gate runs (tests marked static)")
    s.add_argument("--kind", choices=("console", "tools"), default="console")
    s.add_argument("--tests", help="the console tests folder (default drishti-console/tests)")
    s.set_defaults(run=cmd_static)
    s = sub.add_parser("merge", help="fold one run's per-file seconds into the recorded durations")
    s.add_argument("--durations", required=True)
    s.add_argument("timings", nargs="*")
    s.set_defaults(run=lambda a: (merge(Path(a.durations), [Path(t) for t in a.timings if Path(t).exists()]), 0)[1])
    s = sub.add_parser("rerun", help="run each failed test once more, file by file, and report every outcome")
    s.add_argument("--report", nargs="+", required=True, help="the pytest outputs (with -rfE) whose failures to re-run")
    s.add_argument("--durations", required=True)
    s.add_argument("--known", required=True)
    s.add_argument("--logs", required=True)
    s.add_argument("--python", default=sys.executable)
    s.add_argument("--parallel", type=int, default=1)
    s.add_argument("--label")
    s.set_defaults(run=cmd_rerun)
    a = p.parse_args(argv)
    return a.run(a)


if __name__ == "__main__":
    sys.exit(main())
