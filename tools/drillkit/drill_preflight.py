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


"""The drill's pre-flight (tools/drill.sh, before the gate): REFUSE to start while the machine is not the drill's, then CLEAN what earlier
runs left. Nothing here kills a process: a refusal names what it found, and the lead stops it by exact PID.

``run`` refuses (exit 1, every finding one line with its fix) when
  * a JVM runs that the drill did not start and that is not the owner's stack (lane builds and tests outside the drill; IDEs and container JVMs are ignored; DRILL_ALLOW_JVM_RE names more);
  * a ``heavy.sh`` job holds one of its slots (``~/.cache/drishti-lanes/locks/heavy-N.lock``);
  * the desktop indexer (``localsearch-3``) is active or not masked: ``--mask-indexer`` (DRILL_MASK_INDEXER=1) masks it for the run
    (``systemctl --user mask --runtime --now``) and ``unmask`` (the drill's exit) unmasks it again.
It then cleans, only after every check passed: ``data/tmp/<part>-*`` (``dropin-*``, ``anywhere-*`` ... of aborted or shed parts, which the
source-scanning guards would read), ``drishti-test-tmp-<this tree>`` beside the lanes (when no process uses it) and untracked
``*-dev`` folders under ``vendor/drishti-elements`` and ``render`` (renamed vendored leftovers). ``--dry`` prints and changes nothing.
"""
from __future__ import annotations

import argparse
import fcntl
import os
import re
import shutil
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(Path(__file__).parent))

OWNER_PORTS = (18480, 18791, 18792, 17480)
INDEXER_UNIT = "localsearch-3.service"
HEAVY_LOCKS = "~/.cache/drishti-lanes/locks"
IGNORED_JVMS = re.compile(r"jetbrains|idea|pycharm|intellij|/\.claude/", re.I)   # the owner's IDEs are not lane work
STATIC = "drishti-console/web/static"
VENDORED_DEV = ("vendor/drishti-elements", f"{STATIC}/render")


def in_container(pid: int) -> bool:
    """A JVM inside a container (the owner's Kafka, a test image): not lane work, and not the launcher's to name."""
    try:
        return bool(re.search(r"docker|containerd|libpod|podman", Path(f"/proc/{pid}/cgroup").read_text()))
    except OSError:
        return False


def foreign_jvms(procs: dict, owner: set[int], mine: set[int]) -> list[tuple[int, str]]:
    """[(pid, command line)] of every JVM neither the owner's stack nor started by this drill (``procs``: drill_monitor.processes_full)."""
    import drill_monitor
    out = []
    for pid, v in sorted(procs.items()):
        if pid in owner or pid in mine or drill_monitor.classify(v[1]) not in ("server_jvm", "other_jvm") or IGNORED_JVMS.search(v[1]):
            continue
        if in_container(pid) or ((allow := os.environ.get("DRILL_ALLOW_JVM_RE")) and re.search(allow, v[1])):
            continue
        out.append((pid, v[1]))
    return out


def own_tree(procs: dict, pid: int) -> set[int]:
    """The launcher, its ancestors (the shell that started it) and its descendants."""
    import drill_monitor
    up, p = set(), pid
    while p in procs and p not in up:
        up.add(p)
        p = procs[p][0]
    return up | drill_monitor.descendants(procs, pid)


def _cgroup(pid: int, proc: str) -> str:
    try:
        return (Path(proc) / str(pid) / "cgroup").read_text().strip().splitlines()[0].split(":", 2)[-1]
    except (OSError, IndexError):
        return ""


def unit_pids(pid: int, proc: str = "/proc") -> set[int]:
    """The processes of the drill's own systemd unit (systemd-run --user ...-drill): siblings of the launcher, e.g. a heavy.sh job the same unit started.
    A login session, a terminal's app scope or the whole user manager is not a drill unit (it holds every lane): then only the launcher itself."""
    cg = _cgroup(pid, proc)
    unit = cg.rsplit("/", 1)[-1]
    if not re.search(r"\.(service|scope)$", unit) or re.match(r"(session-|app-|user@|init\.scope|user-)", unit):
        return {pid}
    out = {pid}
    for d in Path(proc).iterdir():
        if d.name.isdigit() and _cgroup(int(d.name), proc) == cg:
            out.add(int(d.name))
    return out


def check_jvms(procs: dict, owner: set[int], mine: set[int]) -> list[str]:
    found = foreign_jvms(procs, owner, mine)
    if not found:
        return []
    rows = "; ".join(f"pid {p}: {a[:90]}" for p, a in found[:8]) + (f"; and {len(found) - 8} more" if len(found) > 8 else "")
    return [f"{len(found)} JVM(s) the drill did not start run on this machine (lane builds or tests beside a drill load it to 40-50): {rows}. "
            "The lead stops them by exact PID (the launcher never does), then runs the drill again"]


def heavy_busy(lock_dir: str = HEAVY_LOCKS, own: set[int] | None = None) -> list[str]:
    """The heavy.sh slots a job holds now (a flock that cannot be taken), except the slots held by the drill's own ancestors: a drill started
    INSIDE a heavy.sh job (the batch runner, a lane) is that job, and its slot is not a foreign one. heavy.sh writes heavy-N.owner ("<pid> ...")."""
    busy = []
    for f in sorted(Path(lock_dir).expanduser().glob("heavy-*.lock")):
        try:
            with open(f, "a") as fh:
                try:
                    fcntl.flock(fh, fcntl.LOCK_EX | fcntl.LOCK_NB)
                except BlockingIOError:
                    if own and _slot_owner(f) in own:
                        continue
                    busy.append(f.stem)
        except OSError:
            continue
    return busy


def _slot_owner(lock: Path) -> int:
    try:
        return int(lock.with_suffix(".owner").read_text().split()[0])
    except (OSError, ValueError, IndexError):
        return -1


def check_heavy(lock_dir: str = HEAVY_LOCKS, own: set[int] | None = None) -> list[str]:
    busy = heavy_busy(lock_dir, own)
    return [f"a heavy.sh job holds {', '.join(busy)} (a lane's Maven or browser run): wait for it to end, or stop it by PID; "
            "no lane job may run beside a drill"] if busy else []


def _systemctl(*args: str) -> tuple[int, str]:
    try:
        r = subprocess.run(["systemctl", "--user", *args], capture_output=True, text=True, timeout=30)
        return r.returncode, (r.stdout or r.stderr).strip()
    except (OSError, subprocess.SubprocessError):
        return 127, ""


def indexer_state(unit: str = INDEXER_UNIT, ctl=_systemctl) -> tuple[bool, bool]:
    """(active, masked) of the desktop indexer; a machine without it (no systemctl, unit not found) is (False, True): nothing to stop."""
    _, enabled = ctl("is-enabled", unit)
    _, active = ctl("is-active", unit)
    if enabled.startswith("masked"):
        return active == "active", True
    if enabled in ("", "not-found") or "not found" in enabled.lower() or "No such" in enabled:
        return active == "active", active != "active"
    return active == "active", False


def check_indexer(mask: bool, unit: str = INDEXER_UNIT, ctl=_systemctl) -> list[str]:
    active, masked = indexer_state(unit, ctl)
    if masked and not active:
        return []
    if mask:
        return []                     # run() masks it (and stops it) next
    state = "active" if active else "not masked"
    return [f"the desktop indexer {unit} is {state} (it restarts itself mid-drill at ~90% CPU and sheds parts; stopping is not enough): "
            f"mask it for the run: systemctl --user mask --runtime --now {unit} (and unmask it after), or run the drill with DRILL_MASK_INDEXER=1 "
            "(--mask-indexer), which masks it now and unmasks it at the end"]


def mask_indexer(unit: str = INDEXER_UNIT, ctl=_systemctl) -> bool:
    """Masks (runtime) and stops the indexer when it is active or unmasked; True when this call did it (so the drill unmasks at its end)."""
    active, masked = indexer_state(unit, ctl)
    if masked and not active:
        return False
    rc, out = ctl("mask", "--runtime", "--now", unit)
    if rc:
        print(f"drill: could not mask {unit}: {out}", file=sys.stderr)
        return False
    return True


def unmask_indexer(unit: str = INDEXER_UNIT, ctl=_systemctl) -> None:
    ctl("unmask", "--runtime", unit)


# ---- cleaning -------------------------------------------------------------------------------------------------------------------

def part_tmp_prefixes() -> tuple[str, ...]:
    """``<lane>-`` of the job parts (dropin, anywhere, containers, java25): their scratch folders in data/tmp."""
    import drill_parts
    return tuple(sorted({f"{p.lane}-" for p in drill_parts.PARTS if p.kind == "job"} | {"dropin-", "anywhere-"}))


def leftover_tmp(data_tmp: Path) -> list[Path]:
    pre = part_tmp_prefixes()
    return sorted(p for p in data_tmp.glob("*") if p.is_dir() and not p.is_symlink() and p.name.startswith(pre)) if data_tmp.is_dir() else []


def in_use(path: Path, procs: dict) -> bool:
    """Whether any process has ``path`` as its working folder or in its command line."""
    s = str(path)
    for pid, v in procs.items():
        if s in v[1]:
            return True
        try:
            cwd = os.readlink(f"/proc/{pid}/cwd")
        except OSError:
            continue
        if cwd == s or cwd.startswith(s + "/"):
            return True
    return False


def lane_tmp(root: Path, procs: dict) -> tuple[list[Path], list[Path]]:
    """(removable, in use) ``drishti-test-tmp-<this tree's name>`` folders beside the tree (the lanes folder): only THIS tree's."""
    mine = root.resolve().parent / f"drishti-test-tmp-{root.resolve().name}"
    if not mine.is_dir() or mine.is_symlink():
        return [], []
    return ([], [mine]) if in_use(mine, procs) else ([mine], [])


def tracked(root: Path, rel: str) -> bool | None:
    """Whether git tracks anything under ``rel`` (None: not a git tree, as in a drill copy: nothing is judged)."""
    try:
        r = subprocess.run(["git", "-C", str(root), "ls-files", "--", rel], capture_output=True, text=True, timeout=60)
    except (OSError, subprocess.SubprocessError):
        return None
    return bool(r.stdout.strip()) if r.returncode == 0 else None


def vendored_leftovers(root: Path) -> list[Path]:
    """Untracked ``*-dev`` folders under vendor/drishti-elements and render (a vendoring that was renamed and not cleaned)."""
    out = []
    for rel in VENDORED_DEV:
        base = root / rel
        for d in sorted(base.glob("*-dev")) if base.is_dir() else []:
            if d.is_dir() and tracked(root, f"{rel}/{d.name}") is False:
                out.append(d)
    return out


def remove(path: Path) -> None:
    for dp, dns, fns in os.walk(path):
        for n in dns + fns:
            try:
                os.chmod(os.path.join(dp, n), 0o700 if n in dns else 0o600)
            except OSError:
                pass
    shutil.rmtree(path, ignore_errors=True)


def clean(root: Path, procs: dict, dry: bool = False) -> list[str]:
    lines = []
    gone, busy = lane_tmp(root, procs)
    todo = leftover_tmp(root / "data" / "tmp") + gone + vendored_leftovers(root)
    for p in todo:
        lines.append(f"{'would remove' if dry else 'removed'} {p}")
        if not dry:
            remove(p)
    lines += [f"kept {p}: a process uses it" for p in busy]
    return lines


def run(root: Path, drill_pid: int, mask: bool, dry: bool, procs: dict | None = None, owner: set[int] | None = None) -> list[str]:
    import drill_monitor
    procs = drill_monitor.processes_full() if procs is None else procs
    owner = set(drill_monitor.owner_stack(OWNER_PORTS)[0]) if owner is None else owner
    mine = own_tree(procs, drill_pid) | unit_pids(drill_pid)
    bad = check_jvms(procs, owner, mine) + check_heavy(own=mine) + check_indexer(mask)
    if bad:
        return bad
    if mask and not dry:
        if mask_indexer():
            if os.environ.get("DRILL_INDEXER_MARK"):      # what the drill's exit unmasks: only what this run masked
                Path(os.environ["DRILL_INDEXER_MARK"]).write_text("masked by the drill\n")
            print(f"drill: pre-flight: {INDEXER_UNIT} masked for the run (unmasked at its end)")
    for line in clean(root, procs, dry):
        print(f"drill: pre-flight: {line}")
    return []


def main(argv=None) -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("cmd", choices=["run", "unmask"])
    ap.add_argument("--root", default=str(ROOT))
    ap.add_argument("--drill-pid", type=int, default=os.getppid())
    ap.add_argument("--mask-indexer", action="store_true", default=os.environ.get("DRILL_MASK_INDEXER") == "1")
    ap.add_argument("--dry", action="store_true", help="print every verdict and what would be removed; change nothing")
    a = ap.parse_args(argv)
    if a.cmd == "unmask":
        mark = Path(os.environ.get("DRILL_INDEXER_MARK", ""))
        if mark.is_file():
            unmask_indexer()
            mark.unlink()
            print(f"drill: pre-flight: {INDEXER_UNIT} unmasked")
        return 0
    bad = run(Path(a.root), a.drill_pid, a.mask_indexer, a.dry)
    for b in bad:
        print(f"drill: REFUSED: {b}", file=sys.stderr)
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
