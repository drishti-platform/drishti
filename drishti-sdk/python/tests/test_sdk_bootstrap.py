"""The bootstrap: its three refusals and its success, run in a child process so sys.modules stays clean."""
from __future__ import annotations

import hashlib
import shutil
import subprocess
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parents[1]


def _run(app: Path, code: str, env: dict[str, str]) -> subprocess.CompletedProcess[str]:
    return subprocess.run([sys.executable, "-I", "-c", code], cwd=app, env=env, capture_output=True, text=True)


def _app(tmp: Path) -> Path:
    (tmp / "app" / "tools").mkdir(parents=True)
    shutil.copy(HERE / "drishti_sdk_path.py", tmp / "app" / "tools" / "drishti_sdk_path.py")
    return tmp / "app"


def test_pin_matches_file():
    want = (HERE / "drishti_sdk_path.sha256").read_text().split()[0]
    assert hashlib.sha256((HERE / "drishti_sdk_path.py").read_bytes()).hexdigest() == want


def test_success_records_the_application(tmp_path):
    fw = tmp_path / "fw"
    shutil.copytree(HERE / "drishti_sdk", fw / "sdk" / "python" / "drishti_sdk", ignore=shutil.ignore_patterns("__pycache__"))
    app = _app(tmp_path)
    code = ("import sys; sys.path.insert(0, 'tools'); import drishti_sdk_path as b; sdk = b.use(); "
            "from drishti_sdk import _where; print(sdk.API, _where.framework(), _where.application())")
    r = _run(app, code, {"DRISHTI_FRAMEWORK": str(fw)})
    assert r.returncode == 0, r.stderr
    assert r.stdout.split() == ["1.0", str(fw.resolve()), str(app.resolve())]


def test_the_three_refusals(tmp_path):
    app = _app(tmp_path)
    head = "import sys; sys.path.insert(0, 'tools'); import drishti_sdk_path as b\ntry:\n    b.use(%s)\nexcept b.BootstrapError as e:\n    print(e)\n"
    none = _run(app, head % "", {})
    assert "no framework is named" in none.stdout
    bare = _run(app, head % repr(str(tmp_path)), {})
    assert "build sdk" in bare.stdout
    fw = tmp_path / "fw"
    shutil.copytree(HERE / "drishti_sdk", fw / "sdk" / "python" / "drishti_sdk", ignore=shutil.ignore_patterns("__pycache__"))
    other = _run(app, "import sys; sys.path.insert(0, %r); import drishti_sdk\n" % str(HERE) + head % repr(str(fw)), {})
    assert "already imported" in other.stdout
