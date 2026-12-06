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

"""The drill's pre-flight checks (drill_readiness.py): each failure says what and the fix."""
import os
import sys
from collections import namedtuple
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
import drill_readiness as dr  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]


def test_pyarrow_missing_in_the_drills_python_is_named_with_the_fix(tmp_path):
    bad = tmp_path / "py"
    bad.write_text("#!/bin/sh\nexit 1\n")
    bad.chmod(0o755)
    msg = dr.check_pyarrow(str(bad))
    assert len(msg) == 1 and "pyarrow" in msg[0] and "requirements-test.txt" in msg[0]


def test_imported_boms_are_read_from_the_root_pom_with_their_versions():
    boms = dr.imported_boms(ROOT)
    assert any(a == "tools-bom" and re.fullmatch(r"[\d.]+", v) for _, a, v in boms)
    assert all("${" not in v for _, _, v in boms)


def test_a_bom_missing_from_the_repository_fails_and_a_seeded_one_passes(tmp_path):
    bad = dr.check_boms(ROOT, str(tmp_path))
    assert any("tools-bom" in b and "offline" in b for b in bad) and len(bad) == len(dr.imported_boms(ROOT))
    for g, a, v in dr.imported_boms(ROOT):
        d = tmp_path / g.replace(".", "/") / a / v
        d.mkdir(parents=True)
        (d / f"{a}-{v}.pom").write_text("x")
    assert dr.check_boms(ROOT, str(tmp_path)) == []


def test_disk_below_ten_percent_free_fails(tmp_path, monkeypatch):
    U = namedtuple("U", "total used free")
    monkeypatch.setattr(dr.shutil, "disk_usage", lambda p: U(100 * 2**30, 95 * 2**30, 5 * 2**30))
    assert "DRS-5218" in dr.check_disk(tmp_path, "")[0]
    monkeypatch.setattr(dr.shutil, "disk_usage", lambda p: U(100 * 2**30, 80 * 2**30, 20 * 2**30))
    assert dr.check_disk(tmp_path, "") == []


def test_stale_m2_copies_over_the_threshold_are_named(tmp_path):
    own = tmp_path / "i9c-m2"
    own.mkdir()
    old = tmp_path / "i8-m2"
    old.mkdir()
    (old / "big").write_bytes(b"x" * 3000)
    assert dr.check_disk(tmp_path, str(own), min_percent=0, stale_gb=1e-6)[0].startswith("stale Maven repositories")
    assert dr.check_disk(tmp_path, str(own), min_percent=0, stale_gb=1) == []


def test_the_local_maven_repo_variable_is_required():
    assert "DRISHTI_LOCAL_MAVEN_REPO" in dr.check_local_repo_env({})[0]
    assert dr.check_local_repo_env({"DRISHTI_LOCAL_MAVEN_REPO": "/x"}) == []


def test_exec_jar_must_be_the_one_server_jar_expects(tmp_path):
    (tmp_path / ".mvn").mkdir()
    (tmp_path / ".mvn" / "maven.config").write_text("-Drevision=1.2.3\n")
    assert "no server jar" in dr.check_exec_jar(tmp_path)[0]
    (tmp_path / "lib").mkdir()
    (tmp_path / "lib" / "drishti-server-1.2.2-exec.jar").write_text("x")
    assert "1.2.3" in dr.check_exec_jar(tmp_path)[0]          # a stale revision's jar
    (tmp_path / "lib" / "drishti-server-1.2.3-exec.jar").write_text("x")
    (tmp_path / "lib" / "drishti-server-1.2.2-exec.jar").unlink()
    assert dr.check_exec_jar(tmp_path) == []


def test_module_packages_must_exist(tmp_path):
    assert "build modules" in dr.check_modules(tmp_path)[0]
    (tmp_path / "modules").mkdir()
    (tmp_path / "modules" / "a.dmod").write_text("x")
    (tmp_path / "modules" / "first-party.yaml").write_text("x")
    assert dr.check_modules(tmp_path) == []


SS = ("State  Recv-Q Send-Q Local Address:Port Peer Address:Port\n"
      "LISTEN 0      128          0.0.0.0:22         0.0.0.0:*\n"
      "LISTEN 0      50                 *:18784            *:*\n")


def test_a_held_cluster_port_is_named_and_a_free_one_passes():
    assert "18784" in dr.check_ports(SS)[0]
    assert dr.check_ports(SS.replace("18784", "19999")) == []


def test_drill_sh_takes_the_port_lock_and_runs_both_stages():
    sh = (ROOT / "tools" / "drill.sh").read_text()
    assert "DRILL_PORT_LOCK" in sh and "flock" in sh
    assert "drill_readiness.py check --stage pre" in sh and "drill_readiness.py check --stage post" in sh
    assert "rebase" in sh


import re  # noqa: E402


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]


def test_hard_linked_lane_repositories_are_not_counted_twice(tmp_path):
    import os
    own = tmp_path / "drill-m2"; own.mkdir(); (own / "big.jar").write_bytes(b"x" * 4096)
    lane = tmp_path / "lane-m2"; lane.mkdir(); os.link(own / "big.jar", lane / "big.jar")
    assert dr.check_disk(tmp_path, str(own), min_percent=0, stale_gb=1e-6) == []
    (lane / "own.jar").write_bytes(b"y" * 4096)
    assert dr.check_disk(tmp_path, str(own), min_percent=0, stale_gb=1e-6)[0].startswith("stale Maven repositories")
