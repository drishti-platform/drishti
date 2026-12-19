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
"""Production rules R1 and R2 for the tools (docs/admin/PRODUCTION_STANDARD.md, section 7): under the production profile no command has a
default server (the command stops and names the setting), and the server's address has ONE environment name, DRISHTI_SERVER (a cluster's
entry nodes: DRISHTI_SERVERS). The four older names are retired: set, they refuse the start of ``drishti.py`` and of the console and name
their replacement; nothing reads them as an alias. Development and demo keep their defaults.

    python3 -m pytest -p no:xdist tools/test_no_default_target.py
"""
from __future__ import annotations

import subprocess
import sys
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[1]
TOOLS = ROOT / "tools"
for p in (TOOLS, TOOLS / "launch", TOOLS / "lake"):
    if str(p) not in sys.path:
        sys.path.insert(0, str(p))
import doctor  # noqa: E402
import drishti  # noqa: E402
import javacmd  # noqa: E402
import lakeconfig  # noqa: E402
import nodecmd  # noqa: E402
import procs  # noqa: E402
import sdkwheel  # noqa: F401  (the pinned Drishti API wheel on the path: tools/sdkwheel.py)
from drishti_sdk import _launcher as launch_rules
import fwsettings

RETIRED = {"DRISHTI_BACKEND_URL": "DRISHTI_SERVER", "DRISHTI_BACKEND_URLS": "DRISHTI_SERVERS", "DRISHTI_SERVER_URL": "DRISHTI_SERVER",
           "DRISHTI_NODE_URL": "DRISHTI_SERVER", "DRISHTI_SIGNAL_URL": "DRISHTI_SERVER"}
#: the only tracked files that may spell a retired name: the list itself, its tests, the settings catalogue and the documents that say it is retired
ALLOWED = {"drishti-console/tests/test_production_profile.py", "tools/test_no_default_target.py",
           "tools/settings_schemas.yaml", "CHANGELOG.md", "docs/admin/PRODUCTION_STANDARD.md", "docs/admin/CONFIGURATION.md",
           "capabilities/drishti-cap-entitlements/src/main/java/com/ash/drishtiplatform/framework/server/profile/ProductionProfile.java",
           "kernel/drishti-server/src/test/java/com/ash/drishtiplatform/framework/server/ProductionProfileStartTest.java"}


@pytest.fixture(autouse=True)
def _clean(monkeypatch):
    for name in (*RETIRED, "DRISHTI_SERVER", "DRISHTI_SERVERS", "DRISHTI_PROFILE", "DRISHTI_PORT"):
        monkeypatch.delenv(name, raising=False)
    yield
    javacmd.set_settings(None)


def under(profile: str, **keys) -> None:
    javacmd.set_settings("/x/site.ini", {"drishti.profile": profile, **keys})


class Args:
    server = None


def test_r1_node_has_no_default_server_under_production(capsys):
    under("production")
    with pytest.raises(procs.LaunchError) as e:
        nodecmd.server(Args())
    assert "no server is named under the production profile" in str(e.value) and "DRISHTI_SERVER" in str(e.value) and e.value.code == 2
    a = Args()
    a.cmd = "status"
    assert nodecmd.main(a) == 2
    assert "no server is named" in capsys.readouterr().err


def test_r1_node_takes_a_named_server_under_production(monkeypatch):
    under("production")
    monkeypatch.setenv("DRISHTI_SERVER", "https://drishti.bank.internal:8480/")
    assert nodecmd.server(Args()) == "https://drishti.bank.internal:8480"
    a = Args()
    a.server = "https://other:8480"
    assert nodecmd.server(a) == "https://other:8480"


def test_r1_development_and_demo_keep_the_node_default():
    for profile in ("", "demo"):
        under(profile)
        assert nodecmd.server(Args()) == f"http://localhost:{procs.DEFAULT_SERVER_PORT}"


def test_r1_the_acceptance_run_has_no_default_server_under_production():
    items = doctor.acceptance("http://127.0.0.1:1", settings="/x/site.ini", keys={"drishti.profile": "production"}, env={})
    assert len(items) == 1 and items[0]["level"] == "fail" and "no server is named under the production profile" in items[0]["detail"]


def test_r1_no_tool_names_a_server_on_its_own():
    assert fwsettings.named_server(None, {}) is None            # the one rule of every command that talks to a server: never an implicit one


@pytest.mark.parametrize("old,new", sorted(RETIRED.items()))
def test_r2_a_retired_name_refuses_drishti_py_and_names_its_replacement(monkeypatch, capsys, old, new):
    monkeypatch.setenv(old, "http://h:1")
    assert drishti.main(["doctor"]) == 2
    err = capsys.readouterr().err
    assert old in err and f"rename it to {new}" in err


def test_r2_the_retired_names_are_one_list():
    assert launch_rules.RETIRED_ENV == RETIRED


def test_r2_no_tracked_file_reads_a_retired_name():
    out = subprocess.run(["git", "-C", str(ROOT), "ls-files", "-z"], capture_output=True, text=True).stdout.split("\0")
    found = []
    for rel in out:
        f = ROOT / rel
        if not rel or rel in ALLOWED or not f.is_file() or f.suffix in (".png", ".jpg", ".gif", ".pdf", ".gz", ".zip", ".jar", ".woff2", ".ico"):
            continue
        text = f.read_text(encoding="utf-8", errors="ignore")
        found += [f"{rel}: {name}" for name in RETIRED if name in text]
    assert not found, "retired names are spelt only where they are refused or explained:\n" + "\n".join(found)


def test_r14_the_lake_files_are_read_only_under_production(capsys):
    import argparse
    under("production")
    assert "read only under the production profile" in lakeconfig.lake_files_read_only()
    assert lakeconfig._entries(argparse.Namespace(dir=None, write=True)) == 2
    assert "rule R14" in capsys.readouterr().err
    for profile in ("", "demo"):
        under(profile)
        assert lakeconfig.lake_files_read_only() is None


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
