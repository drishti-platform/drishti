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

"""A pytest plugin of the release drill (tools/drill.sh): the seconds each test file took, written when the session ends.

Loaded with ``-p drill_timings`` (tools/drillkit on PYTHONPATH); DRILL_TIMINGS_OUT names the JSON file it writes,
``{"files": {"drishti-console/tests/test_x.py": 12.3, ...}}``. A file's seconds are the sum of its tests' setup, call and teardown,
so a module fixture that starts a server counts once, in the file that starts it. Under pytest-xdist only the controller writes:
the workers' reports reach it with their durations. tools/drillkit/drill_plan.py merges the file into data/drill/durations.json and
orders the next drill's lanes longest first.
"""
from __future__ import annotations

import json
import os
import sys
import time
from collections import defaultdict
from pathlib import Path

_seconds: dict[str, float] = defaultdict(float)
_phases: dict[str, dict] = {}   # the journal: a test's phases until its teardown reports
_CONFIG = None
_xfailed: dict[str, str] = {}    # expected-red cases that failed as expected: node id -> reason
_xpassed: dict[str, str] = {}    # expected-red cases that passed: the cause is closed, the marker comes off
_PAUSE = 300.0        # seconds a test waits at most for memory: never fails it, and a drill that is really out of memory still shows


def _available_gb() -> float:
    try:
        for line in Path("/proc/meminfo").read_text().splitlines():
            if line.startswith("MemAvailable:"):
                return int(line.split()[1]) / 1048576
    except OSError:
        pass
    return 1e9


def _lane_gb() -> float:
    """The lane's own memory (GB) in the last sample of its monitor (DRILL_LANE_MONITOR: drill_monitor.py's CSV, every 5 s; the *_gb columns
    but avail_gb summed); 0 without one."""
    path = os.environ.get("DRILL_LANE_MONITOR")
    if not path:
        return 0.0
    try:
        lines = Path(path).read_text(encoding="utf-8").splitlines()
        head, last = lines[0].split(","), lines[-1].split(",")
        return sum(float(v) for k, v in zip(head, last) if k.endswith("_gb") and k != "avail_gb")
    except (OSError, ValueError, IndexError):
        return 0.0


def pytest_runtest_setup(item) -> None:
    """The memory floor (DRILL_MIN_FREE_GB): a test does not start while less is free, up to five minutes, so the workers ease off when the
    Java lane peaks instead of Chromium being killed. The lane's ceiling (DRILL_LANE_MAX_GB, with DRILL_LANE_MONITOR): a test does not start
    while the lane's own processes hold more, up to five minutes too (the 50-minute drill: the browser lane at most 16 GB beside the Java lanes)."""
    floor = float(os.environ.get("DRILL_MIN_FREE_GB") or 0)
    ceiling = float(os.environ.get("DRILL_LANE_MAX_GB") or 0)
    began = time.monotonic()
    while time.monotonic() - began < _PAUSE and ((floor and _available_gb() < floor) or (ceiling and _lane_gb() > ceiling)):
        time.sleep(2)


def pytest_configure(config) -> None:
    global _CONFIG
    _CONFIG = config
    if str(Path(__file__).parent) not in sys.path:
        sys.path.insert(0, str(Path(__file__).parent))


def _plain(nodeid: str) -> str:
    """A test id without the "@group" suffix --dist loadgroup puts on it (the journal's ids are the same in every run)."""
    at = nodeid.rfind("@")
    return nodeid[:at] if at > nodeid.rfind("]") and at > nodeid.rfind("::") else nodeid


def pytest_collection_modifyitems(config, items) -> None:
    """The drill's resume (DRILL_RESUME_FILE, written by drill_journal.py snapshot before the lane starts, so every worker sees the same
    list): a test that passed at this commit with the same file key is not run again."""
    path = os.environ.get("DRILL_RESUME_FILE")
    if not path or not Path(path).is_file():
        return
    import drill_journal
    done = {r["id"]: r["key"] for r in drill_journal.read(path)}
    root, keys, keep, gone = Path(str(config.rootpath)), {}, [], []
    for item in items:
        f = item.nodeid.split("::", 1)[0]
        if f not in keys:
            keys[f] = drill_journal.py_key(root, item.nodeid)
        (gone if done.get(_plain(item.nodeid)) == keys[f] else keep).append(item)
    if gone:
        config.hook.pytest_deselected(items=gone)
        items[:] = keep
        wid = getattr(config, "workerinput", {}).get("workerid", "gw0")
        if wid == "gw0" and os.environ.get("DRILL_RESUMED"):   # one worker counts (every worker collects the same tests)
            drill_journal.append(os.environ["DRILL_RESUMED"], {"lane": os.environ.get("DRILL_LANE", ""), "count": len(gone)})


def _journal(report) -> None:
    """One line per finished test, at its teardown (a test killed mid-way leaves none): failed when any phase failed."""
    path = os.environ.get("DRILL_JOURNAL")
    if not path:
        return
    st = _phases.setdefault(report.nodeid, {"failed": False, "called": False, "secs": 0.0})
    st["secs"] += float(getattr(report, "duration", 0.0) or 0.0)
    st["failed"] |= report.outcome == "failed"
    st["called"] |= report.when == "call" and report.outcome == "passed"
    if report.when != "teardown":
        return
    st = _phases.pop(report.nodeid)
    import drill_journal
    outcome = "failed" if st["failed"] else "passed" if st["called"] else "skipped"
    drill_journal.append(path, {"lane": os.environ.get("DRILL_LANE", ""), "id": _plain(report.nodeid), "outcome": outcome,
                                "seconds": round(st["secs"], 2), "commit": os.environ.get("DRILL_COMMIT", ""),
                                "key": drill_journal.py_key(Path(str(_CONFIG.rootpath)), report.nodeid), "module": ""})


_streak = {"n": 0, "tripped": False}


def setup_streak(report) -> bool:
    """The drill's set-up rule (the i9b drill design): DRILL_SETUP_ERRORS_MAX (3) set-up errors in a row abort the part: the controller
    writes the reason to DRILL_ABORT_FILE once and the drill stops the part by its process group. A test that reaches its call resets the
    count. Returns True when this report tripped it."""
    limit, path = int(os.environ.get("DRILL_SETUP_ERRORS_MAX") or 0), os.environ.get("DRILL_ABORT_FILE")
    if not limit or not path or _streak["tripped"]:
        return False
    if report.when == "setup" and report.outcome == "failed":
        _streak["n"] += 1
    elif report.when == "call":
        _streak["n"] = 0
    if _streak["n"] < limit:
        return False
    _streak["tripped"] = True
    Path(path).parent.mkdir(parents=True, exist_ok=True)
    Path(path).write_text(f"{limit} set-up errors in a row, the last {_plain(report.nodeid)}\n", encoding="utf-8")
    return True


def pytest_runtest_logreport(report) -> None:
    """Adds one phase's duration to its file; the controller (or the one process) journals the finished test and counts set-up errors."""
    _seconds[report.nodeid.split("::", 1)[0]] += float(getattr(report, "duration", 0.0) or 0.0)
    if report.when == "call" and hasattr(report, "wasxfail"):     # an expected-red case (tests/risk_engine_stack.expected_red) is never silent
        (_xpassed if report.outcome == "passed" else _xfailed)[_plain(report.nodeid)] = str(report.wasxfail or "")
    if _CONFIG is not None and not hasattr(_CONFIG, "workerinput"):
        _journal(report)
        setup_streak(report)


def pytest_sessionfinish(session, exitstatus) -> None:
    """Writes the per-file seconds (the controller only, when DRILL_TIMINGS_OUT is set)."""
    out = os.environ.get("DRILL_TIMINGS_OUT")
    if not out or hasattr(session.config, "workerinput") or not _seconds:
        return
    root = Path(str(session.config.rootpath))
    files = {}
    for nodeid, secs in _seconds.items():
        p = Path(nodeid)
        files[str(p if not p.is_absolute() else p.relative_to(root))] = round(secs, 1)
    Path(out).parent.mkdir(parents=True, exist_ok=True)
    Path(out).write_text(json.dumps({"files": dict(sorted(files.items()))}, indent=1) + "\n", encoding="utf-8")


def pytest_terminal_summary(terminalreporter) -> None:
    """Every expected-red case in this session's log: the ones still red (with their cause) and the ones that now pass (marker to remove).
    The controller prints it (under pytest-xdist it has every worker's reports), so a lane log always says how many cases it excused."""
    if not (_xfailed or _xpassed) or (_CONFIG is not None and hasattr(_CONFIG, "workerinput")):
        return
    tr = terminalreporter
    tr.write_sep("-", f"drill: EXPECTED-RED {len(_xfailed)} still red, {len(_xpassed)} now passing")
    for nodeid, why in sorted(_xfailed.items()):
        tr.write_line(f"EXPECTED-RED  {nodeid}  {why}"[:300])
    for nodeid, why in sorted(_xpassed.items()):
        tr.write_line(f"EXPECTED-RED NOW PASSING (remove the marker)  {nodeid}  {why}"[:300])
