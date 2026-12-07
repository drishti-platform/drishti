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

"""Host libraries of modules (python.host-requires) in doctor and setup: the probe is faked, the pip command is printed and never run."""
import subprocess
import sys
import zipfile
from types import SimpleNamespace

import doctor
import hostlibs


def fake(py_version, libs):
    calls = []

    def run(cmd, **kw):
        calls.append(cmd)
        out = f"py\t{py_version}\t/usr/bin/python3.12\n" + "".join(f"lib\t{n}\t{libs.get(n, '')}\n" for n in cmd[3:])
        return SimpleNamespace(returncode=0, stdout=out, stderr="")
    return run, calls


def module(tmp_path, host):
    d = tmp_path / "modules"
    d.mkdir()
    with zipfile.ZipFile(d / "energy_analytics_py-0.2.0.dmod", "w") as z:
        import yaml
        z.writestr("module.yaml", yaml.safe_dump({"format": 1, "id": "energy_analytics_py", "version": "0.2.0",
                                                  "python": {"version": "3.11", "host-requires": host}}))
    return d


def test_conditions():
    assert hostlibs.satisfies("2.2.0", ">=2.2,<3") and hostlibs.satisfies("2.0", "==2") and not hostlibs.satisfies("2.1.4", ">=2.2")
    assert not hostlibs.satisfies("3.0", ">=2.2,<3")


def test_a_missing_library_is_a_fail_with_the_exact_command_that_is_never_run(tmp_path):
    d = module(tmp_path, {"scipy": ">=1.13", "pandas": ">=2.2", "numpy": ">=2.0"})
    run, calls = fake("3.12.1", {"pandas": "2.1.4", "numpy": "2.1.0"})
    rows = hostlibs.rows(d, "/usr/bin/python3.12", run)
    assert len(rows) == 1 and rows[0]["level"] == "fail"
    assert "lacks scipy >=1.13" in rows[0]["detail"] and "pandas 2.1.4 (needs >=2.2)" in rows[0]["detail"]
    assert rows[0]["fix"].startswith('/usr/bin/python3.12 -m pip install "pandas>=2.2" "scipy>=1.13"')
    assert len(calls) == 1 and "pip" not in calls[0]            # one probe; nothing installed


def test_a_node_with_everything_is_ok_and_lists_versions(tmp_path):
    d = module(tmp_path, {"numpy": ">=2.0"})
    rows = hostlibs.rows(d, "python3", fake("3.12.1", {"numpy": "2.1.0"})[0])
    assert rows[0]["level"] == "ok" and "numpy 2.1.0" in rows[0]["detail"]


def test_an_old_python_is_said_without_a_pip_command(tmp_path):
    d = module(tmp_path, {"numpy": ">=2.0"})
    rows = hostlibs.rows(d, "python3", fake("3.10.4", {"numpy": "2.1.0"})[0])
    assert rows[0]["level"] == "fail" and "Python 3.10.4 (needs 3.11 or later)" in rows[0]["detail"] and "pip install" not in rows[0]["fix"]


def test_doctor_carries_the_rows_and_a_module_without_any_adds_none(tmp_path, monkeypatch):
    d = module(tmp_path, {"numpy": ">=2.0"})
    monkeypatch.setattr(hostlibs, "probe", lambda py, names, run=subprocess.run: ("/p", "3.12.1", {"numpy": "1.0"}))
    out = doctor.host_library_check({}, d, None)
    assert out and out[0]["level"] == "fail"
    assert doctor.host_library_check({}, tmp_path / "none", None) == []


def test_the_real_probe_answers_with_this_python():
    exe, version, found = hostlibs.probe(sys.executable, ["pip", "no_such_library_xyz"])
    assert version.count(".") == 2 and found["no_such_library_xyz"] == ""


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
