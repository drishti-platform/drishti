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

"""A pytest plugin of the release drill (tools/drill.sh): the memory ceiling of a test FILE (owner 2026-12-01, "heap should never go to 18 GB").

Loaded with ``-p drill_memory`` (tools/drillkit on PYTHONPATH). Each pytest process (each xdist worker) samples, every 0.2 s, the resident
memory of itself and of every process it started (the JVMs, the forked pools, the servers: its whole process tree) and charges the peak to
the test file it is running (``--dist loadfile``: a file's tests run together on one worker). The worker's own high-water mark is reset when
a file starts (/proc/self/clear_refs 5), so a short burst between two samples still counts. At the file's last teardown a file above its
ceiling FAILS: the default ceiling is ``DEFAULT_GB`` (2 GB); a file may have its own in ``tools/drillkit/memory-ceilings.txt`` (one line
``<file> <GB> <reason>``), a list that may only shrink (a new entry or a raised ceiling needs the owner's word; test_drill_memory.py
holds the cap). ``DRILL_MEMORY_OUT`` names a JSON Lines file each worker appends ``{"file", "peak_gb", "start_gb", "holder"}`` to (the
A-Z audit; ``peak_gb`` is charged: the tree's peak less what earlier files left in the worker); ``DRILL_MEMORY_ENFORCE=0`` records without failing (an audit run).
"""
from __future__ import annotations

import json
import os
import threading
import time
from pathlib import Path

DEFAULT_GB = 2.0
CEILINGS = Path(__file__).with_name("memory-ceilings.txt")
_INTERVAL = 0.2


def ceilings(path: Path = CEILINGS) -> dict[str, tuple[float, str]]:
    """{file: (GB, reason)} of the per-file ceilings list."""
    out: dict[str, tuple[float, str]] = {}
    if path.is_file():
        for line in path.read_text(encoding="utf-8").splitlines():
            line = line.strip()
            if line and not line.startswith("#"):
                f, gb, *reason = line.split(None, 2)
                out[f] = (float(gb), (reason[0] if reason else "").strip())
    return out


def _rss_kb(pid: int) -> int:
    try:
        with open(f"/proc/{pid}/status", encoding="ascii", errors="replace") as fh:
            for line in fh:
                if line.startswith("VmRSS:"):
                    return int(line.split()[1])
    except (OSError, ValueError):
        pass
    return 0


def _hwm_kb() -> int:
    try:
        for line in Path("/proc/self/status").read_text().splitlines():
            if line.startswith("VmHWM:"):
                return int(line.split()[1])
    except (OSError, ValueError):
        pass
    return 0


def _children() -> dict[int, list[int]]:
    kids: dict[int, list[int]] = {}
    for p in os.listdir("/proc"):
        if p.isdigit():
            try:
                with open(f"/proc/{p}/stat", encoding="ascii", errors="replace") as fh:
                    ppid = int(fh.read().rsplit(")", 1)[1].split()[1])
                kids.setdefault(ppid, []).append(int(p))
            except (OSError, ValueError, IndexError):
                pass
    return kids


def _cmd(pid: int) -> str:
    try:
        return Path(f"/proc/{pid}/cmdline").read_bytes().replace(b"\0", b" ").decode(errors="replace")[:160].strip()
    except OSError:
        return "?"


class _Sampler:
    """The process tree's resident memory, sampled in a daemon thread; ``peak`` (KB) and the largest descendant since ``reset``."""

    def __init__(self) -> None:
        self.lock = threading.Lock()
        self.peak = self.start = 0
        self.floor = 0                  # the worker's smallest footprint at a file's start: what a fresh worker holds
        self.holder = ("", 0)
        self.me = os.getpid()
        if Path("/proc/self/status").is_file():
            threading.Thread(target=self._run, name="drill-memory", daemon=True).start()

    def reset(self) -> None:
        try:
            Path("/proc/self/clear_refs").write_text("5")       # VmHWM := VmRSS
        except OSError:
            pass
        with self.lock:
            self.start = self.peak = _rss_kb(self.me)
            self.floor = min(self.floor or self.start, self.start)
            self.holder = ("pytest", self.start)

    def sample(self) -> None:
        kids, todo, total, big = _children(), [self.me], 0, ("pytest", 0)
        while todo:
            pid = todo.pop()
            kb = _rss_kb(pid)
            total += kb
            if pid != self.me and kb > big[1]:
                big = (_cmd(pid), kb)
            todo.extend(kids.get(pid, ()))
        with self.lock:
            if total > self.peak:
                self.peak = total
                self.holder = big if big[1] > total - big[1] else ("pytest", total - big[1])

    def _run(self) -> None:
        while True:
            try:
                self.sample()
            except Exception:       # noqa: BLE001 - a sampler never breaks a test
                pass
            time.sleep(_INTERVAL)

    def result(self) -> tuple[float, float, str]:
        """(GB charged to the file, GB the worker held at its start, the largest holder). Charged: the tree's peak less what earlier files
        left in this worker (a fresh worker's footprint counts, the leftovers of others do not: a file that leaks is charged its own peak)."""
        self.sample()
        with self.lock:
            hwm = _hwm_kb()                                      # the worker's own burst between two samples
            peak = max(self.peak, self.peak - _rss_kb(self.me) + hwm) if hwm else self.peak
            charged = peak - (self.start - self.floor)
            return charged / 1048576, self.start / 1048576, self.holder[0]


_S: _Sampler | None = None
_file: str | None = None
_rootdir: Path = Path(__file__).resolve().parents[2]   # the repository (pytest_configure sets the run's own root)


def _rel(item) -> str:
    try:
        return str(Path(str(item.path)).resolve().relative_to(_rootdir))
    except ValueError:
        return str(item.path)


def pytest_configure(config) -> None:
    global _rootdir
    _rootdir = Path(str(config.rootpath)).resolve()


def pytest_runtest_setup(item) -> None:
    global _S, _file
    f = _rel(item)
    if f != _file:
        _S = _S or _Sampler()
        _S.reset()
        _file = f


def _verdict(f: str, peak: float, start: float, holder: str) -> str | None:
    out = os.environ.get("DRILL_MEMORY_OUT")
    if out:
        try:
            with open(out, "a", encoding="utf-8") as fh:
                fh.write(json.dumps({"file": f, "peak_gb": round(peak, 3), "start_gb": round(start, 3), "holder": holder}) + "\n")
        except OSError:
            pass
    ceiling, reason = ceilings().get(f, (DEFAULT_GB, ""))
    if peak <= ceiling or os.environ.get("DRILL_MEMORY_ENFORCE", "1") == "0" or f in _failed:
        return None
    _failed.add(f)                  # once per file (under xdist a file's tests can reach a worker in more than one batch)
    return (f"{f}: peak resident memory {peak:.2f} GB (process + children; {start:.2f} GB when the file started) is above its ceiling "
            f"{ceiling:g} GB{' (' + reason + ')' if reason else ''}; the largest holder: {holder}. Find the holder and stream/map instead "
            f"of raising the ceiling (tools/drillkit/drill_memory.py)")


_last_of_file = False
_failed: set[str] = set()


def pytest_runtest_teardown(item, nextitem) -> None:
    global _last_of_file
    _last_of_file = nextitem is None or _rel(nextitem) != _file


def pytest_runtest_makereport(item, call):
    if call.when != "teardown" or _S is None or not _last_of_file:
        return None
    msg = _verdict(_file or _rel(item), *_S.result())
    if msg is None:
        return None
    from _pytest.reports import TestReport
    rep = TestReport.from_item_and_call(item, call)
    rep.outcome, rep.longrepr = "failed", msg
    return rep
