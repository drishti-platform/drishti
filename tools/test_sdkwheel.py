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
"""The pinned Drishti API wheel (lib/api-wheel.pin, tools/sdkwheel.py): the same rules as the Lake wheel's (tools/lake/test_lakewheel.py),
through the one finder tools/wheelpin.py."""
from __future__ import annotations

import hashlib
import importlib
import pathlib
import re
import shutil
import sys
import types
import zipfile

import pytest

HERE = pathlib.Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
ROOT = HERE.parent
WHEEL = "drishti_client-{v}-py3-none-any.whl"


def _pinned(home: pathlib.Path) -> str:
    m = re.search(r"^version=(\S+)", (home / "lib" / "api-wheel.pin").read_text(encoding="utf-8"), re.M)
    return m.group(1) if m else "0"


def _load(monkeypatch, home: pathlib.Path):
    """sdkwheel as the copy in ``home``'s tools folder: the pin and the wheel are always its own checkout's (never DRISHTI_HOME's)."""
    monkeypatch.delenv("DRISHTI_API_HOME", raising=False)
    monkeypatch.setattr(sys, "path", list(sys.path))      # the copy's folder (sdkwheel adds its own too) leaves with the test
    if home.resolve() != ROOT:
        (home / "tools").mkdir(exist_ok=True)
        for name in ("sdkwheel.py", "wheelpin.py"):
            shutil.copy2(HERE / name, home / "tools" / name)
        monkeypatch.syspath_prepend(str(home / "tools"))
        monkeypatch.delitem(sys.modules, "wheelpin", raising=False)
    sys.modules.pop("sdkwheel", None)
    stub = types.ModuleType("drishti_sdk")                  # importing sdkwheel must not need the wheel: find() is under test
    stub.__version__ = _pinned(home)
    monkeypatch.setitem(sys.modules, "drishti_sdk", stub)
    return importlib.import_module("sdkwheel")


def _home(tmp_path, version="0.11.0", body=b"wheel bytes"):
    (tmp_path / "lib" / "wheels").mkdir(parents=True)
    wheel = tmp_path / "lib" / "wheels" / WHEEL.format(v=version)
    wheel.write_bytes(body)
    (tmp_path / "lib" / "api-wheel.pin").write_text(f"ref={'a' * 40}\nversion={version}\nsha256={hashlib.sha256(body).hexdigest()}\n")
    return wheel


def _real_wheel(tmp_path, version="0.11.0"):
    """A pinned home whose wheel is a real zip holding a drishti_sdk package and the distribution's metadata of that version."""
    (tmp_path / "lib" / "wheels").mkdir(parents=True)
    wheel = tmp_path / "lib" / "wheels" / WHEEL.format(v=version)
    with zipfile.ZipFile(wheel, "w") as z:
        z.writestr("drishti_sdk/__init__.py", "__all__ = []\n")
        z.writestr(f"drishti_client-{version}.dist-info/METADATA", f"Metadata-Version: 2.4\nName: drishti-client\nVersion: {version}\n")
    (tmp_path / "lib" / "api-wheel.pin").write_text(f"ref={'a' * 40}\nversion={version}\nsha256={hashlib.sha256(wheel.read_bytes()).hexdigest()}\n")
    return wheel


def test_another_copys_drishti_home_is_not_followed(monkeypatch, tmp_path):
    """The SDK is the one this checkout's pin names: a DRISHTI_HOME of another copy (the tools warn about it) moves neither pin nor wheel."""
    monkeypatch.setenv("DRISHTI_HOME", str(tmp_path / "elsewhere"))
    sdk = _load(monkeypatch, ROOT)
    assert sdk.PIN == ROOT / "lib" / "api-wheel.pin" and sdk.WHEELS == ROOT / "lib" / "wheels"


def test_requirements_name_the_pinned_version(monkeypatch):
    pin = _load(monkeypatch, ROOT).pin(ROOT / "lib" / "api-wheel.pin")
    sys.path.insert(0, str(HERE / "launch"))
    import pylibs
    assert dict(pylibs.requirements(ROOT)).get("drishti-client") == "==" + pin["version"], "requirements.txt must pin the version of lib/api-wheel.pin"
    assert pylibs.wheel_pins(ROOT)["drishti-client"] == (pin["version"], "lib/api-wheel.pin")
    assert re.fullmatch(r"[0-9a-f]{64}", pin["sha256"]) and re.fullmatch(r"v[0-9.]+|[0-9a-f]{40}", pin["ref"])


def test_the_pinned_wheel_is_found_by_version_and_digest(tmp_path, monkeypatch):
    wheel = _home(tmp_path)
    assert _load(monkeypatch, tmp_path).find() == str(wheel)


def test_a_newer_file_is_never_taken(tmp_path, monkeypatch):
    wheel = _home(tmp_path)
    (tmp_path / "lib" / "wheels" / WHEEL.format(v="0.11.1")).write_bytes(b"newer")
    sw = _load(monkeypatch, tmp_path)
    assert sw.find() == str(wheel)
    wheel.unlink()
    assert sw.find() is None


def test_a_wheel_with_another_digest_is_refused_by_name(tmp_path, monkeypatch):
    wheel = _home(tmp_path)
    wheel.write_bytes(b"tampered")
    with pytest.raises(ImportError, match="not the pinned wheel"):
        _load(monkeypatch, tmp_path).find()


def test_another_version_is_stepped_over_by_the_pinned_wheel(tmp_path, monkeypatch):
    wheel = _real_wheel(tmp_path)
    sw = _load(monkeypatch, tmp_path)
    sys.modules["drishti_sdk"].__version__ = "0.10.0"               # the environment holds an older SDK
    monkeypatch.setattr(sys, "path", list(sys.path))
    monkeypatch.setenv("PYTHONPATH", "")
    try:
        sw.ensure()
        assert sys.path[0] == str(wheel) and str(wheel) in __import__("os").environ["PYTHONPATH"]
        assert sys.modules["drishti_sdk"].__file__.startswith(str(wheel))   # the wheel's copy; its version from the wheel's metadata
    finally:
        sys.modules.pop("drishti_sdk", None)


def test_nothing_installed_and_no_pinned_wheel_is_refused_with_words(tmp_path, monkeypatch):
    _home(tmp_path).unlink()
    sw = _load(monkeypatch, tmp_path)
    monkeypatch.setitem(sys.modules, "drishti_sdk", None)
    with pytest.raises(ImportError, match=r"not installed and the pinned wheel .* is not there.*set DRISHTI_API_HOME to a drishti-api checkout"):
        sw.ensure()


def test_drishti_api_home_is_used_only_when_set(tmp_path, monkeypatch):
    """The development folder is DRISHTI_API_HOME's python folder, and only when the variable is set: a sibling drishti-api never is."""
    _home(tmp_path)
    (tmp_path.parent / "drishti-api" / "python" / "drishti_sdk").mkdir(parents=True, exist_ok=True)     # a sibling checkout
    sw = _load(monkeypatch, tmp_path)
    assert sw.find().endswith(".whl")                                   # unset: the pinned wheel, whatever lies beside
    dev = tmp_path / "api"
    (dev / "python" / "drishti_sdk").mkdir(parents=True)
    monkeypatch.setenv("DRISHTI_API_HOME", str(dev))
    assert sw.find() == str(dev / "python")



def test_drishti_api_home_wins_over_an_installed_copy(tmp_path):
    """Set, DRISHTI_API_HOME's python folder is the SDK imported even when another drishti_sdk is installed (its code under development
    is what runs); its version is its own."""
    import os
    import subprocess
    installed = tmp_path / "site"
    (installed / "drishti_sdk").mkdir(parents=True)
    (installed / "drishti_sdk" / "__init__.py").write_text("__version__ = '0.0.1'\n", encoding="utf-8")
    dev = tmp_path / "api"
    (dev / "python" / "drishti_sdk").mkdir(parents=True)
    (dev / "python" / "drishti_sdk" / "__init__.py").write_text("", encoding="utf-8")
    env = {k: v for k, v in os.environ.items() if k != "PYTHONPATH"}
    env.update(DRISHTI_API_HOME=str(dev), PYTHONPATH=str(installed))
    code = f"import sys; sys.path.insert(0, {str(HERE)!r}); import sdkwheel, drishti_sdk; print(drishti_sdk.__file__)"
    r = subprocess.run([sys.executable, "-c", code], capture_output=True, text=True, env=env, cwd=tmp_path)
    assert r.returncode == 0, r.stderr
    assert pathlib.Path(r.stdout.strip()).resolve().is_relative_to((dev / "python").resolve()), r.stdout


def test_the_pinned_sdk_holds_the_browser_review_rules():
    """The console's browser Python and `module check|verify` read their review rules from the SDK (drishti_sdk._browser_python, from
    drishti-client 1.3.0): the pin is never older (an older wheel leaves browser Python off)."""
    pin = _load_pin()
    assert tuple(int(x) for x in pin["version"].split(".")[:3]) >= (1, 3, 0), pin


def _load_pin() -> dict:
    out = {}
    for ln in (ROOT / "lib" / "api-wheel.pin").read_text(encoding="utf-8").splitlines():
        if "=" in ln and not ln.lstrip().startswith("#"):
            k, v = ln.split("=", 1)
            out[k.strip()] = v.strip()
    return out

# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
