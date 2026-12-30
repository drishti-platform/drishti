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


"""--resume --parts X where nothing is left to run ends the part green; a --parts run names the other red parts; Java parts that build never
share the Maven repository with another Java part (i9f drill tooling)."""
import json
import re
import subprocess
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
import drill_admit as A  # noqa: E402
import drill_journal as dj  # noqa: E402
import drill_parts as D  # noqa: E402

DRILL = Path(__file__).resolve().parents[1] / "drill.sh"


def _function(name: str) -> str:
    text = DRILL.read_text(encoding="utf-8")
    m = re.search(rf"^{name}\(\) \{{.*?^\}}\n", text, re.S | re.M)
    assert m, name
    return m.group(0)


def test_resume_java_with_every_class_done_returns_zero_under_errexit(tmp_path):
    """grep -c prints 0 but exits 1 on an empty list: under run_part's set -e that ended the part with rc 1 after seconds."""
    script = (f"python3() {{ echo; }}\nRESUME=1; LOGS={tmp_path}; REPO=.; JOURNAL_PY=x\n{_function('resume_java')}\n"
              "t() { set -e; JAVA_LIST_LEFT=A,B; resume_java java-docker A,B; [[ -n $JAVA_LIST_LEFT ]] || { echo 'drill: java-docker: nothing left to run at this commit'; return 0; }; echo ran; }\n"
              "t; echo rc=$?\n")
    r = subprocess.run(["bash", "-c", script], capture_output=True, text=True)
    assert "nothing left to run at this commit" in r.stdout and "rc=0" in r.stdout, r.stdout + r.stderr


def test_every_nothing_left_path_says_so():
    text = DRILL.read_text(encoding="utf-8")
    assert text.count("nothing left to run at this commit") >= 6      # i12: the Java 25 re-run part (and its path) is gone


def test_a_parts_run_names_the_other_red_parts_and_leaves_the_asked_ones_out(tmp_path):
    j = tmp_path / "j.jsonl"
    rows = [("N-java-1", "a#t", "passed"), ("O-java", "b#t", "failed"), ("C-containers", "c#t", "failed"), ("C-containers", "c#t", "passed"), ("E-java", "d#t", "failed"),
            ("E-java", "e#t", "failed")]
    j.write_text("".join(json.dumps({"lane": l, "id": i, "outcome": o, "commit": "abc", "key": "k"}) + "\n" for l, i, o in rows), encoding="utf-8")
    assert dj.red_lanes(str(j), "abc", {"N-java-1"}) == {"E-java": 2, "O-java": 1}      # C-containers' later pass supersedes its failure
    assert dj.red_lanes(str(j), "abc", {"N-java-1", "E-java", "O-java"}) == {}
    assert dj.red_lanes(str(j), "other-commit", set()) == {}


def _parts(*names):
    return {n: D.BY_NAME[n] for n in names}


def _decide(status):
    return A.decide(_parts(*status), status, {}, (2.0, 8.0), (22.0, 40.0), list(status))


def test_a_building_part_never_starts_beside_a_java_part():
    got = _decide({"N-java-1": "running", "C-containers": "pending"})
    assert ("start", "C-containers") not in got and got[0][0] == "wait"
    assert ("start", "C-containers") not in _decide({"T-java": "running", "C-containers": "pending"})
    assert ("start", "C-containers") not in _decide({"O-java": "running", "C-containers": "pending"})


def test_a_java_part_waits_for_a_running_building_part():
    assert ("start", "N-java-1") not in _decide({"C-containers": "running", "N-java-1": "pending"})
    assert ("start", "O-java") not in _decide({"C-containers": "running", "O-java": "pending"})


def test_a_building_part_and_a_java_part_pending_together_start_one():
    starts = [w for a, w in _decide({"N-java-1": "pending", "C-containers": "pending"}) if a == "start"]
    assert len(starts) == 1


def test_the_building_part_starts_once_the_java_part_ended_and_other_parts_are_unaffected():
    assert ("start", "C-containers") in _decide({"N-java-1": "ended", "C-containers": "pending"})
    assert not A.java_clash(D.BY_NAME["N-console"], [D.BY_NAME["C-containers"]])


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
