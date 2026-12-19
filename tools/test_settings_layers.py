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
    (folder / "acme.ini").write_text("[acme]\ndrishti.modules.home=/fw/modules,/app/modules\nserver.port=2\n", encoding="utf-8")
    (folder / "secrets.ini").write_text("[db.store]\npassword=x\n", encoding="utf-8")
    monkeypatch.setenv("DRISHTI_ENVS", str(folder))
    return folder


def test_layers_in_order(envs):
    assert [f.name for f in sl.layered("acme")] == ["base.ini", "acme.ini", "secrets.ini"]
    assert [f.name for f in sl.layered()] == ["base.ini", "secrets.ini"]
    keys = settingsfile.read_all(sl.named("acme"))
    assert keys["server.port"] == "2" and keys["drishti.modules.home"] == "/fw/modules,/app/modules" and keys["db.store.password"] == "x"


def test_secrets_optional_but_base_and_app_required(envs):
    (envs / "secrets.ini").unlink()
    assert [f.name for f in sl.layered("acme")] == ["base.ini", "acme.ini"]
    with pytest.raises(sl.LayerError, match=r"beta\.ini is missing.*tools/app\.py install"):
        sl.layered("beta")
    (envs / "base.ini").unlink()
    with pytest.raises(sl.LayerError, match=r"base\.ini is missing"):
        sl.layered("acme")


def test_unset_or_relative_envs_refused(monkeypatch):
    monkeypatch.delenv("DRISHTI_ENVS", raising=False)
    with pytest.raises(sl.LayerError, match="DRISHTI_ENVS is not set"):
        sl.layered("acme")
    monkeypatch.setenv("DRISHTI_ENVS", "relative/dir")
    with pytest.raises(sl.LayerError, match="not an absolute path"):
        sl.layered()


@pytest.mark.parametrize("name", ["base", "secrets", "dev", "Acme", "_", "_a", "1", ""])
def test_bad_app_names_refused(name):
    with pytest.raises(sl.LayerError):
        sl.check_app(name)


def test_underscore_ids_are_application_ids(envs):
    """An application id is a module id (ModuleIds.PATTERN): underscores and digits are allowed, a letter is required."""
    for name in ("asset_management", "acme", "risk_2", "a_b", "x1"):
        assert sl.check_app(name) == name
    (envs / "asset_management.ini").write_text("[asset_management]\ndrishti.distribution=/d.yaml\n", encoding="utf-8")
    assert [f.name for f in sl.layered("asset_management")] == ["base.ini", "asset_management.ini", "secrets.ini"]
    with pytest.raises(sl.LayerError):                  # a hyphen is retired (i9f)
        sl.check_app("asset-management")


def test_app_keys_name_the_engine_setting_the_server_reads():
    """``drishti.engines.home`` is the Maven property of the engines repository, read by no server: the engine folders are
    ``drishti.engine-lib.path`` (a list), and the application may write it."""
    assert "drishti.engine-lib.path" in sl.APP_KEYS and "drishti.engines.home" not in sl.APP_KEYS
    assert sl.forbidden("drishti.engine-lib.path") is None and sl.forbidden("drishti.modules.home") is None


def test_write_app_writes_only_its_own_file(envs):
    before = {f.name: f.read_text(encoding="utf-8") for f in envs.iterdir()}
    target = sl.write_app("beta", {"drishti.modules.home": "/fw/m,/g/m", "drishti.distribution": "/g/d.yaml"}, modules=["beta"])
    assert target == envs / "beta.ini"
    assert settingsfile.read(target)["drishti.modules.home"] == "/fw/m,/g/m"
    assert {f.name: f.read_text(encoding="utf-8") for f in envs.iterdir() if f.name != "beta.ini"} == before
    assert not list(envs.glob(".*.tmp"))


def test_write_app_refusals(envs):
    with pytest.raises(sl.LayerError, match="only its own settings file"):
        sl.write_app("acme", {"drishti.distribution": "/d.yaml"}, modules=["beta"])
    for key, home in (("drishti.data.dir", "base.ini"), ("server.port", "base.ini"), ("drishti.profile", "base.ini"), ("db.store.password", "secrets.ini")):
        with pytest.raises(sl.LayerError, match=home):
            sl.write_app("acme", {key: "/x"})
    with pytest.raises(sl.LayerError, match="absolute"):
        sl.write_app("acme", {"drishti.engine-lib.path": "rel/engines"})
    with pytest.raises(sl.LayerError, match="reserved"):
        sl.write_app("secrets", {})
    assert (envs / "acme.ini").read_text(encoding="utf-8").startswith("[acme]")   # the refused writes left the file as it was


def test_app_problems(envs):
    (envs / "acme.ini").write_text("drishti.data.dir=/x\ndrishti.distribution=/d\n", encoding="utf-8")
    assert sl.app_problems(envs / "acme.ini") == [f"{envs / 'acme.ini'}: drishti.data.dir does not belong in an application file; put it in base.ini"]


def test_pop_app_only_before_the_command():
    assert drishti.pop_app(["--app", "acme", "start", "server"]) == (["start", "server"], "acme")
    assert drishti.pop_app(["--profile", "demo", "--app=acme", "doctor"]) == (["--profile", "demo", "doctor"], "acme")
    assert drishti.pop_app(["start", "server", "--app", "x"]) == (["start", "server", "--app", "x"], None)
    with pytest.raises(settingsfile.SettingsError):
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


# -- the drift guard: the SDK copy of the layering rule (drishti_sdk/settings/_layers.py) and this one ---------------------------------
#: THE ONE PLACE the differences between this file and the SDK's are listed (gate G-A, must-fix 4). Each holds until W35, when the SDK takes
#: ``layered(app)`` and the carve-out from this module and this module becomes imports; then the list empties and the guard compares equal.
W35_EXCEPTIONS = {
    "one application per process": "the SDK reads every application file in name order and console.ini; the tools read base.ini, the ONE named <app>.ini, "
                                    "secrets.ini",
    "carve-out": "the SDK has no APP_KEYS: it forbids drishti.modules.home in an application file; the tools let an application own "
                 "drishti.distribution, drishti.modules.home and drishti.engine-lib.path (KERNEL_AND_MODULES.md 8.3)",
    "application id": "the SDK's id still refuses underscores; the tools take the character class of ModuleIds",
}


@pytest.fixture
def sdk_layers():
    """The SDK's ``drishti_sdk.settings._layers``, when ``drishti_sdk`` imports (it is on PYTHONPATH, or DRISHTI_SDK_PYTHON names its python/ folder)."""
    import os
    extra = os.environ.get("DRISHTI_SDK_PYTHON", "").strip()
    if extra:
        sys.path.insert(0, extra)
    try:
        pytest.importorskip("drishti_sdk.settings._layers", reason="NEED drishti_sdk: not importable here, the drift guard runs where it is")
        import drishti_sdk.settings._layers as sdk
        return sdk
    finally:
        if extra:
            sys.path.remove(extra)


def test_no_drift_from_the_sdk_rule(sdk_layers):
    """Reserved stems, forbidden keys and the secret words are equal; the layer order is equal for the one case both support."""
    assert sl.RESERVED == sdk_layers.RESERVED
    assert sl.FORBIDDEN_IN_APP == sdk_layers.FORBIDDEN_IN_APP
    assert sl._SECRET_WORDS == sdk_layers._SECRET_WORDS and sl._KNOWN_SECRETS == sdk_layers._KNOWN_SECRETS
    assert sl.BASE == sdk_layers.BASE and sl.SECRETS == sdk_layers.SECRETS and sl.ENVS == sdk_layers.ENVS


def test_layer_order_agrees_with_the_sdk_for_one_application(sdk_layers, tmp_path):
    folder = tmp_path / "envs"
    folder.mkdir()
    for name in ("base.ini", "acme.ini", "secrets.ini"):
        (folder / name).write_text("", encoding="utf-8")
    assert [f.name for f in sl.layered("acme", folder)] == [f.name for f in sdk_layers.layered(folder)] == ["base.ini", "acme.ini", "secrets.ini"]


def test_the_listed_w35_exceptions_are_still_true(sdk_layers, tmp_path):
    """An exception that no longer holds must leave W35_EXCEPTIONS: the list is the whole of the difference, no more and no less."""
    folder = tmp_path / "envs"
    folder.mkdir()
    for name in ("base.ini", "console.ini", "acme.ini", "beta.ini", "secrets.ini"):
        (folder / name).write_text("", encoding="utf-8")
    assert [f.name for f in sdk_layers.layered(folder)] == ["base.ini", "console.ini", "acme.ini", "beta.ini", "secrets.ini"]
    assert [f.name for f in sl.layered("acme", folder)] == ["base.ini", "acme.ini", "secrets.ini"]                    # one app per process
    assert hasattr(sl, "APP_KEYS") and not hasattr(sdk_layers, "APP_KEYS")                                                    # the carve-out
    assert not sdk_layers._ID.match("asset_management") and sl._ID.match("asset_management")                                 # the id class
    assert set(W35_EXCEPTIONS) == {"one application per process", "carve-out", "application id"}


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
