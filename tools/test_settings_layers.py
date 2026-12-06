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

"""Settings layering (tools/settings_layers.py): base.ini + <app>.ini + secrets.ini from DRISHTI_ENVS, --app, and an app writing only its own file."""
import sys
from pathlib import Path

import pytest

sys.path.insert(0, str(Path(__file__).resolve().parent))
import drishti  # noqa: E402
import javacmd  # noqa: E402
import settings_layers as sl  # noqa: E402
import settingsfile  # noqa: E402


@pytest.fixture
def envs(tmp_path, monkeypatch):
    folder = tmp_path / "envs"
    folder.mkdir()
    (folder / "base.ini").write_text("drishti.data.dir=/d\nserver.port=1\n", encoding="utf-8")
    (folder / "banking.ini").write_text("[banking]\ndrishti.modules.home=/fw/modules,/app/modules\nserver.port=2\n", encoding="utf-8")
    (folder / "secrets.ini").write_text("[db.store]\npassword=x\n", encoding="utf-8")
    monkeypatch.setenv("DRISHTI_ENVS", str(folder))
    return folder


def test_layers_in_order(envs):
    assert [f.name for f in sl.layered("banking")] == ["base.ini", "banking.ini", "secrets.ini"]
    assert [f.name for f in sl.layered()] == ["base.ini", "secrets.ini"]
    keys = settingsfile.read_all(sl.named("banking"))
    assert keys["server.port"] == "2" and keys["drishti.modules.home"] == "/fw/modules,/app/modules" and keys["db.store.password"] == "x"


def test_secrets_optional_but_base_and_app_required(envs):
    (envs / "secrets.ini").unlink()
    assert [f.name for f in sl.layered("banking")] == ["base.ini", "banking.ini"]
    with pytest.raises(sl.LayerError, match=r"genomics\.ini is missing.*tools/app\.py install"):
        sl.layered("genomics")
    (envs / "base.ini").unlink()
    with pytest.raises(sl.LayerError, match=r"base\.ini is missing"):
        sl.layered("banking")


def test_unset_or_relative_envs_refused(monkeypatch):
    monkeypatch.delenv("DRISHTI_ENVS", raising=False)
    with pytest.raises(sl.LayerError, match="DRISHTI_ENVS is not set"):
        sl.layered("banking")
    monkeypatch.setenv("DRISHTI_ENVS", "relative/dir")
    with pytest.raises(sl.LayerError, match="not an absolute path"):
        sl.layered()


@pytest.mark.parametrize("name", ["base", "secrets", "dev", "Banking", "a_b", ""])
def test_bad_app_names_refused(name):
    with pytest.raises(sl.LayerError):
        sl.check_app(name)


def test_write_app_writes_only_its_own_file(envs):
    before = {f.name: f.read_text(encoding="utf-8") for f in envs.iterdir()}
    target = sl.write_app("genomics", {"drishti.modules.home": "/fw/m,/g/m", "drishti.distribution": "/g/d.yaml"}, modules=["genomics"])
    assert target == envs / "genomics.ini"
    assert settingsfile.read(target)["drishti.modules.home"] == "/fw/m,/g/m"
    assert {f.name: f.read_text(encoding="utf-8") for f in envs.iterdir() if f.name != "genomics.ini"} == before
    assert not list(envs.glob(".*.tmp"))


def test_write_app_refusals(envs):
    with pytest.raises(sl.LayerError, match="only its own settings file"):
        sl.write_app("banking", {"drishti.distribution": "/d.yaml"}, modules=["genomics"])
    for key, home in (("drishti.data.dir", "base.ini"), ("server.port", "base.ini"), ("drishti.profile", "base.ini"), ("db.store.password", "secrets.ini")):
        with pytest.raises(sl.LayerError, match=home):
            sl.write_app("banking", {key: "/x"})
    with pytest.raises(sl.LayerError, match="absolute"):
        sl.write_app("banking", {"drishti.engines.home": "rel/engines"})
    with pytest.raises(sl.LayerError, match="reserved"):
        sl.write_app("secrets", {})
    assert (envs / "banking.ini").read_text(encoding="utf-8").startswith("[banking]")   # the refused writes left the file as it was


def test_app_problems(envs):
    (envs / "banking.ini").write_text("drishti.data.dir=/x\ndrishti.distribution=/d\n", encoding="utf-8")
    assert sl.app_problems(envs / "banking.ini") == [f"{envs / 'banking.ini'}: drishti.data.dir does not belong in an application file; put it in base.ini"]


def test_pop_app_only_before_the_command():
    assert drishti.pop_app(["--app", "banking", "start", "server"]) == (["start", "server"], "banking")
    assert drishti.pop_app(["--profile", "demo", "--app=banking", "doctor"]) == (["--profile", "demo", "doctor"], "banking")
    assert drishti.pop_app(["start", "server", "--app", "x"]) == (["start", "server", "--app", "x"], None)
    with pytest.raises(settingsfile.SettingsError):
        drishti.pop_app(["--app"])


def test_main_refuses_in_words(envs, capsys):
    javacmd.set_settings(None)
    assert drishti.main(["--app", "genomics", "doctor"]) == 2
    assert "genomics.ini is missing" in capsys.readouterr().err
    assert drishti.main(["--app", "banking", "--settings", str(envs / "base.ini"), "doctor"]) == 2
    assert "use one" in capsys.readouterr().err
    javacmd.set_settings(None)
