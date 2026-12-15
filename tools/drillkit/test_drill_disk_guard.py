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


"""The drill's disk guard and its live-failure mirror (test-kit review 2026-12-15): no drill starts under DRILL_START_MIN_FREE_GB, a running one stops itself under
DRILL_STOP_FREE_GB, and a refusal in the pre-checks never leaves the `tail -F` mirror behind (B03: 61 leaked tails)."""
import re
import subprocess
from pathlib import Path

DRILL = Path(__file__).resolve().parents[1] / "drill.sh"
TEXT = DRILL.read_text(encoding="utf-8")


def _block(start: str, end: str) -> str:
    i = TEXT.index(start)
    return TEXT[i:TEXT.index(end, i) + len(end)]


def test_the_start_guard_refuses_under_the_floor_and_says_how_much_is_free(tmp_path):
    block = _block("disk_free_gb() {", 'echo "drill: disk: ${_free} GB free at start"\nfi\n')
    script = f'PLAN_ONLY=0; DRY=0; pre_fail() {{ echo "drill: pre-check failed: $*" >&2; exit 1; }}\nDRILL_DISK_PATH={tmp_path}\n{block}\necho started\n'
    r = subprocess.run(["bash", "-c", script], capture_output=True, text=True, env={"PATH": "/usr/bin:/bin", "DRILL_START_MIN_FREE_GB": "100000000"})
    assert r.returncode == 1 and "under 100000000 GB" in r.stderr and "started" not in r.stdout
    r = subprocess.run(["bash", "-c", script], capture_output=True, text=True, env={"PATH": "/usr/bin:/bin", "DRILL_START_MIN_FREE_GB": "0"})
    assert r.returncode == 0 and "GB free at start" in r.stdout and "started" in r.stdout


def test_the_watchdog_terms_the_drill_itself_under_the_stop_floor(tmp_path):
    block = _block("if (( ! PLAN_ONLY && ! DRY )); then   # the disk watchdog", ") & DISK_GUARD_PID=$!\nfi\n")
    script = (f'PLAN_ONLY=0; DRY=0; DRILL_DISK_PATH={tmp_path}\ndisk_free_gb() {{ df -BG --output=avail "$DRILL_DISK_PATH" | tail -1 | tr -dc 0-9; }}\n'
              f'trap \'echo got-term; exit 143\' TERM\n{block}\nsleep 20 & wait $!\n')
    r = subprocess.run(["bash", "-c", script], capture_output=True, text=True, timeout=30, env={"PATH": "/usr/bin:/bin", "DRILL_STOP_FREE_GB": "100000000", "DRILL_DISK_POLL": "1"})
    assert r.returncode == 143 and "DISK GUARD" in r.stderr


def test_the_live_failure_mirror_is_stopped_by_a_trap_set_before_the_pre_checks():
    started = TEXT.index("LIVE_TAIL_PID=$!")
    trap = TEXT.index("trap '[[ -n \"${LIVE_TAIL_PID:-}\" ]] && kill", started)
    assert trap - started < 600, "the early trap follows the tail at once"
    assert trap < TEXT.index("pre_fail() {"), "and precedes every pre-check that can exit"
    assert re.search(r'^trap drill_cleanup EXIT', TEXT, re.M) and "kill \"$LIVE_TAIL_PID\"" in _block("drill_cleanup() {", "\ntrap drill_cleanup EXIT")


def test_a_refused_pre_check_leaves_no_mirror_behind(tmp_path):
    """The early trap, run for real: a tail started like the drill's, a pre-check that exits 1, no tail left."""
    log = tmp_path / "live.log"
    script = (f': > {log}\ntail -n 0 -F {log} 2>/dev/null > >(sed -u "s/^/live-failure: /") &\nLIVE_TAIL_PID=$!\n'
              "trap '[[ -n \"${LIVE_TAIL_PID:-}\" ]] && kill \"$LIVE_TAIL_PID\" 2>/dev/null; true' EXIT\necho $LIVE_TAIL_PID\nexit 1\n")
    r = subprocess.run(["bash", "-c", script], capture_output=True, text=True, timeout=20)
    pid = int(r.stdout.split()[0])
    import time
    time.sleep(0.5)
    assert not Path(f"/proc/{pid}").exists()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
