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

"""Settings layering (the Drishti API's drishti_sdk.settings, the one implementation): base.ini + <app>.ini + secrets.ini from DRISHTI_ENVS, --app, and an app writing only its own file."""
import sys
from pathlib import Path

import pytest

sys.path.insert(0, str(Path(__file__).resolve().parent))
import drishti  # noqa: E402
import javacmd  # noqa: E402
import sdkwheel  # noqa: F401  (the pinned Drishti API wheel on the path: tools/sdkwheel.py)
from drishti_sdk import settings as drishti_settings


@pytest.fixture
def envs(tmp_path, monkeypatch):
    folder = tmp_path / "envs"
    folder.mkdir()
    (folder / "base.ini").write_text("drishti.data.dir=/d\nserver.port=1\n", encoding="utf-8")
    (folder / "acme.ini").write_text("[acme]\ndrishti.modules.home=/fw/modules,/app/modules\nserver.port=2\n", encoding="utf-8")
    (folder / "secrets.ini").write_text("[db.store]\npassword=x\n", encoding="utf-8")
    monkeypatch.setenv("DRISHTI_ENVS", str(folder))
    return folder


def test_layers_in_order(envs):
    assert [f.name for f in drishti_settings.layered("acme")] == ["base.ini", "acme.ini", "secrets.ini"]
    assert [f.name for f in drishti_settings.layered()] == ["base.ini", "secrets.ini"]
    keys = drishti_settings.read_all(drishti_settings.named("acme"))
    assert keys["server.port"] == "2" and keys["drishti.modules.home"] == "/fw/modules,/app/modules" and keys["db.store.password"] == "x"


def test_secrets_optional_but_base_and_app_required(envs):
    (envs / "secrets.ini").unlink()
    assert [f.name for f in drishti_settings.layered("acme")] == ["base.ini", "acme.ini"]
    with pytest.raises(drishti_settings.LayerError, match=r"beta\.ini is missing.*tools/app\.py install"):
        drishti_settings.layered("beta")
    (envs / "base.ini").unlink()
    with pytest.raises(drishti_settings.LayerError, match=r"base\.ini is missing"):
        drishti_settings.layered("acme")


def test_unset_or_relative_envs_refused(monkeypatch):
    monkeypatch.delenv("DRISHTI_ENVS", raising=False)
    with pytest.raises(drishti_settings.LayerError, match="DRISHTI_ENVS is not set"):
        drishti_settings.layered("acme")
    monkeypatch.setenv("DRISHTI_ENVS", "relative/dir")
    with pytest.raises(drishti_settings.LayerError, match="not an absolute path"):
        drishti_settings.layered()


@pytest.mark.parametrize("name", ["base", "secrets", "dev", "Acme", "_", "_a", "1", ""])
def test_bad_app_names_refused(name):
    with pytest.raises(drishti_settings.LayerError):
        drishti_settings.check_app(name)


def test_underscore_ids_are_application_ids(envs):
    """An application id is a module id (ModuleIds.PATTERN): underscores and digits are allowed, a letter is required."""
    for name in ("asset_management", "acme", "risk_2", "a_b", "x1"):
        assert drishti_settings.check_app(name) == name
    (envs / "asset_management.ini").write_text("[asset_management]\ndrishti.distribution=/d.yaml\n", encoding="utf-8")
    assert [f.name for f in drishti_settings.layered("asset_management")] == ["base.ini", "asset_management.ini", "secrets.ini"]
    with pytest.raises(drishti_settings.LayerError):                  # a hyphen is retired (i9f)
        drishti_settings.check_app("asset-management")


def test_app_keys_name_the_engine_setting_the_server_reads():
    """``drishti.engines.home`` is the Maven property of the engines repository, read by no server: the engine folders are
    ``drishti.engine-lib.path`` (a list), and the application may write it."""
    assert "drishti.engine-lib.path" in drishti_settings.APP_KEYS and "drishti.engines.home" not in drishti_settings.APP_KEYS
    assert drishti_settings.forbidden("drishti.engine-lib.path") is None and drishti_settings.forbidden("drishti.modules.home") is None


def test_write_app_writes_only_its_own_file(envs):
    before = {f.name: f.read_text(encoding="utf-8") for f in envs.iterdir()}
    target = drishti_settings.write_app("beta", {"drishti.modules.home": "/fw/m,/g/m", "drishti.distribution": "/g/d.yaml"}, modules=["beta"])
    assert target == envs / "beta.ini"
    assert drishti_settings.read(target)["drishti.modules.home"] == "/fw/m,/g/m"
    assert {f.name: f.read_text(encoding="utf-8") for f in envs.iterdir() if f.name != "beta.ini"} == before
    assert not list(envs.glob(".*.tmp"))


def test_write_app_refusals(envs):
    with pytest.raises(drishti_settings.LayerError, match="only its own settings file"):
        drishti_settings.write_app("acme", {"drishti.distribution": "/d.yaml"}, modules=["beta"])
    for key, home in (("drishti.data.dir", "base.ini"), ("server.port", "base.ini"), ("drishti.profile", "base.ini"), ("db.store.password", "secrets.ini")):
        with pytest.raises(drishti_settings.LayerError, match=home):
            drishti_settings.write_app("acme", {key: "/x"})
    with pytest.raises(drishti_settings.LayerError, match="absolute"):
        drishti_settings.write_app("acme", {"drishti.engine-lib.path": "rel/engines"})
    with pytest.raises(drishti_settings.LayerError, match="reserved"):
        drishti_settings.write_app("secrets", {})
    assert (envs / "acme.ini").read_text(encoding="utf-8").startswith("[acme]")   # the refused writes left the file as it was


def test_app_problems(envs):
    (envs / "acme.ini").write_text("drishti.data.dir=/x\ndrishti.distribution=/d\n", encoding="utf-8")
    assert drishti_settings.app_problems(envs / "acme.ini") == [f"{envs / 'acme.ini'}: drishti.data.dir does not belong in an application file; put it in base.ini"]


def test_pop_app_only_before_the_command():
    assert drishti.pop_app(["--app", "acme", "start", "server"]) == (["start", "server"], "acme")
    assert drishti.pop_app(["--profile", "demo", "--app=acme", "doctor"]) == (["--profile", "demo", "doctor"], "acme")
    assert drishti.pop_app(["start", "server", "--app", "x"]) == (["start", "server", "--app", "x"], None)
    with pytest.raises(drishti_settings.SettingsError):
        drishti.pop_app(["--app"])


def test_start_cluster_refuses_app_in_words(envs, capsys):
    javacmd.set_settings(None)
    for argv in (["--app", "acme", "start", "cluster"], ["start", "cluster", "--app", "acme"], ["--app=acme", "start", "cluster"]):
        assert drishti.main(argv) == 2
        err = capsys.readouterr().err
        assert "start cluster --app acme" in err and "later release" in err and "Fix:" in err, err
    assert drishti.start_cluster_with_app(["start", "cluster"], None) is None
    assert drishti.start_cluster_with_app(["--app", "acme", "start", "server"], "acme") is None   # a single server keeps working
    javacmd.set_settings(None)


def test_main_refuses_in_words(envs, capsys):
    javacmd.set_settings(None)
    assert drishti.main(["--app", "beta", "doctor"]) == 2
    assert "beta.ini is missing" in capsys.readouterr().err
    assert drishti.main(["--app", "acme", "--settings", str(envs / "base.ini"), "doctor"]) == 2
    assert "use one" in capsys.readouterr().err
    javacmd.set_settings(None)


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
