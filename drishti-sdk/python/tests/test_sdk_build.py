"""tools/launch/sdkbuild.py: the installed copy is exact, versioned, and importable by the bootstrap."""
from __future__ import annotations

import importlib.util
import shutil
import subprocess
import sys
from pathlib import Path

CHECKOUT = Path(__file__).resolve().parents[3]


def _load():
    spec = importlib.util.spec_from_file_location("sdkbuild", CHECKOUT / "tools" / "launch" / "sdkbuild.py")
    m = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(m)
    return m


def _home(tmp: Path) -> Path:
    home = tmp / "home"
    shutil.copytree(CHECKOUT / "drishti-sdk" / "python", home / "drishti-sdk" / "python",
                    ignore=shutil.ignore_patterns("__pycache__", "tests", "examples", ".pytest_cache"))
    (home / ".mvn").mkdir()
    (home / ".mvn" / "maven.config").write_text("-Drevision=7.7.7\n")
    return home


def test_build_copies_exactly_and_versions(tmp_path):
    sb = _load()
    home = _home(tmp_path)
    out = sb.build(home)
    assert out == home / "sdk" / "python"
    assert '__version__: str = "7.7.7"' in (out / "drishti_sdk" / "__init__.py").read_text()
    assert (out / "drishti_sdk_path.sha256").read_bytes() == (CHECKOUT / "drishti-sdk" / "python" / "drishti_sdk_path.sha256").read_bytes()
    (out / "drishti_sdk" / "stale.py").write_text("x")
    sb.build(home)
    assert not (out / "drishti_sdk" / "stale.py").exists()


def test_installed_copy_pins_and_runs(tmp_path):
    home = _home(tmp_path)
    _load().build(home)
    code = ("import sys; sys.path.insert(0, %r); import drishti_sdk_path as b; sdk = b.use(%r); sdk.require('1.0', '7.7.7'); print('ok')"
            % (str(home / "sdk" / "python"), str(home)))
    r = subprocess.run([sys.executable, "-I", "-c", code], capture_output=True, text=True)
    assert r.stdout.strip() == "ok", r.stderr


def test_missing_source_is_said(tmp_path):
    import pytest
    with pytest.raises(ValueError, match="holds no drishti_sdk"):
        _load().build(tmp_path)
