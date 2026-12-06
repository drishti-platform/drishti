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
"""The pinned Lake wheel (lib/lake-wheel.pin): one version, the exact wheel by SHA-256, never the newest file (gate 4 finding F11)."""
from __future__ import annotations

import hashlib
import importlib
import pathlib
import re
import sys
import types

import pytest

HERE = pathlib.Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
ROOT = HERE.parents[1]


def _load(monkeypatch, home: pathlib.Path):
    monkeypatch.setenv("DRISHTI_HOME", str(home))
    monkeypatch.delenv("LAKE_PYTHON", raising=False)
    sys.modules.pop("lakewheel", None)
    stub = types.ModuleType("drishti_lake")                # importing lakewheel must not need the wheel: find() is under test
    stub.__version__ = _pinned(home)
    monkeypatch.setitem(sys.modules, "drishti_lake", stub)
    return importlib.import_module("lakewheel")


def _pinned(home: pathlib.Path) -> str:
    m = re.search(r"^version=(\S+)", (home / "lib" / "lake-wheel.pin").read_text(encoding="utf-8"), re.M)
    return m.group(1) if m else "0"


def test_requirements_name_the_pinned_version(monkeypatch):
    pin = _load(monkeypatch, ROOT).pin(ROOT / "lib" / "lake-wheel.pin")
    req = (ROOT / "drishti-console" / "requirements.txt").read_text(encoding="utf-8")
    assert re.search(rf"^drishti-lake=={re.escape(pin['version'])}\s*$", req, re.M), "requirements.txt must pin the version of lib/lake-wheel.pin"
    assert "dev" not in pin["version"] and re.fullmatch(r"[0-9a-f]{64}", pin["sha256"]) and re.fullmatch(r"v[0-9.]+|[0-9a-f]{40}", pin["ref"])


def _tracked_poms() -> list[pathlib.Path]:
    import subprocess
    try:
        out = subprocess.run(["git", "ls-files", "-z", "--", "*pom.xml"], cwd=ROOT, capture_output=True, check=True).stdout.decode().split("\0")
        found = [ROOT / n for n in out if n]
    except (OSError, subprocess.CalledProcessError):
        found = [q for q in ROOT.rglob("pom.xml") if "target" not in q.parts]
    return [q for q in found if q.is_file()]


def test_every_pom_pins_the_lake_version_of_the_root_pom_and_none_is_a_snapshot():
    """The Lake pin is written once in the root pom.xml; a standalone pom (the SDK's testroots) repeats it and must hold it equal; no pom pins a SNAPSHOT."""
    pat = re.compile(r"<drishti\.lake\.version>([^<]*)</drishti\.lake\.version>")
    root = pat.search((ROOT / "pom.xml").read_text(encoding="utf-8"))
    assert root and "SNAPSHOT" not in root.group(1), "the root pom.xml must pin a released Lake"
    wheel = re.search(r"^version=(\S+)", (ROOT / "lib" / "lake-wheel.pin").read_text(encoding="utf-8"), re.M).group(1)
    assert root.group(1) == wheel, "the Lake jars (root pom) and the Lake wheel (lib/lake-wheel.pin) are one release"
    poms = _tracked_poms()
    assert poms
    wrong = []
    for q in poms:
        text = q.read_text(encoding="utf-8")
        for m in pat.finditer(text):
            if m.group(1) != root.group(1):
                wrong.append(f"{q.relative_to(ROOT)}: drishti.lake.version {m.group(1)}, the root pom pins {root.group(1)}")
        for m in re.finditer(r"<version>([^<]*SNAPSHOT[^<]*)</version>", text):
            wrong.append(f"{q.relative_to(ROOT)}: pins {m.group(1)}")
    assert not wrong, "\n".join(wrong)


def _home(tmp_path, version="0.9.0"):
    (tmp_path / "lib" / "wheels").mkdir(parents=True)
    wheel = tmp_path / "lib" / "wheels" / f"drishti_lake-{version}-py3-none-any.whl"
    wheel.write_bytes(b"wheel bytes")
    (tmp_path / "lib" / "lake-wheel.pin").write_text(f"ref=v{version}\nversion={version}\nsha256={hashlib.sha256(b'wheel bytes').hexdigest()}\n")
    return wheel


def test_the_pinned_wheel_is_found_by_version_and_digest(tmp_path, monkeypatch):
    wheel = _home(tmp_path)
    lw = _load(monkeypatch, tmp_path)
    assert lw.find() == str(wheel)


def test_a_newer_file_is_never_taken(tmp_path, monkeypatch):
    wheel = _home(tmp_path)
    (tmp_path / "lib" / "wheels" / "drishti_lake-0.9.1-py3-none-any.whl").write_bytes(b"newer")
    lw = _load(monkeypatch, tmp_path)
    assert lw.find() == str(wheel)
    wheel.unlink()
    assert lw.find() is None                       # only another version is there: none is used


def test_a_wheel_with_another_digest_is_refused_by_name(tmp_path, monkeypatch):
    wheel = _home(tmp_path)
    wheel.write_bytes(b"tampered")
    lw = _load(monkeypatch, tmp_path)
    with pytest.raises(ImportError, match="not the pinned wheel"):
        lw.find()


def _real_wheel(tmp_path, version="0.9.0"):
    """A pinned home whose wheel is a real zip holding a drishti_lake package of that version."""
    import zipfile
    (tmp_path / "lib" / "wheels").mkdir(parents=True)
    wheel = tmp_path / "lib" / "wheels" / f"drishti_lake-{version}-py3-none-any.whl"
    with zipfile.ZipFile(wheel, "w") as z:
        z.writestr("drishti_lake/__init__.py", f'__version__ = "{version}"\n')
    (tmp_path / "lib" / "lake-wheel.pin").write_text(f"ref=v{version}\nversion={version}\nsha256={hashlib.sha256(wheel.read_bytes()).hexdigest()}\n")
    return wheel


def test_an_installed_copy_of_the_pinned_version_is_used_as_it_is(tmp_path, monkeypatch):
    _real_wheel(tmp_path)
    lw = _load(monkeypatch, tmp_path)
    before = list(sys.path)
    lw.ensure()
    assert sys.path == before and sys.modules["drishti_lake"].__version__ == "0.9.0"


def test_an_installed_copy_of_another_version_is_stepped_over_by_the_pinned_wheel(tmp_path, monkeypatch):
    wheel = _real_wheel(tmp_path)
    lw = _load(monkeypatch, tmp_path)
    sys.modules["drishti_lake"].__version__ = "0.8.0"          # the environment holds an older Lake
    monkeypatch.setattr(sys, "path", list(sys.path))
    monkeypatch.setenv("PYTHONPATH", "")
    try:
        lw.ensure()
        assert sys.path[0] == str(wheel)
        assert sys.modules["drishti_lake"].__version__ == "0.9.0"      # the wheel's, with nothing installed
        assert str(wheel) in __import__("os").environ["PYTHONPATH"]    # children get it too
    finally:
        sys.modules.pop("drishti_lake", None)


def test_another_version_and_no_pinned_wheel_is_refused_with_words(tmp_path, monkeypatch):
    _home(tmp_path)
    (tmp_path / "lib" / "wheels" / "drishti_lake-0.9.0-py3-none-any.whl").unlink()
    lw = _load(monkeypatch, tmp_path)
    sys.modules["drishti_lake"].__version__ = "0.8.0"
    with pytest.raises(ImportError, match=r"installed drishti_lake is 0\.8\.0 but this Drishti pins 0\.9\.0.*nothing is installed for you"):
        lw.ensure()


def test_nothing_installed_and_no_pinned_wheel_is_refused_with_words(tmp_path, monkeypatch):
    _home(tmp_path)
    (tmp_path / "lib" / "wheels" / "drishti_lake-0.9.0-py3-none-any.whl").unlink()
    lw = _load(monkeypatch, tmp_path)
    monkeypatch.setitem(sys.modules, "drishti_lake", None)       # an import of it raises ImportError: nothing is installed
    with pytest.raises(ImportError, match="not installed and the pinned wheel .* is not there"):
        lw.ensure()


def test_the_repository_pin_is_the_one_the_wheel_in_lib_names(monkeypatch):
    lw = _load(monkeypatch, ROOT)
    p = lw.pin(ROOT / "lib" / "lake-wheel.pin")
    assert lw.wheel_name(p["version"]) == f"drishti_lake-{p['version']}-py3-none-any.whl"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
