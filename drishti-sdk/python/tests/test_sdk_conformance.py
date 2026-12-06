"""drishti_sdk.conformance: each rule on a scratch application tree."""
from __future__ import annotations

import hashlib
from pathlib import Path

import pytest

from drishti_sdk import _where, conformance


@pytest.fixture(autouse=True)
def _reset():
    _where.register(Path.cwd(), None)
    yield
    _where.register(Path.cwd(), None)


def tree(root: Path, files: dict[str, str]) -> Path:
    boot = "# bootstrap\n"
    files = {"tools/drishti_sdk_path.py": boot, **files}
    for rel, text in files.items():
        p = root / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(text, encoding="utf-8")
    return root


def rules(found):
    return sorted((f.rule, f.file) for f in found)


def test_clean_application(tmp_path):
    app = tree(tmp_path, {"requirements.txt": "pyyaml>=6\n", "a/b.py": "import os, yaml\nfrom a import c\nfrom drishti_sdk import settings\n",
                          "a/c.py": "import json\n"})
    assert conformance.check(app) == []
    assert conformance.main([str(app)]) == 0


def test_p1_foreign_import(tmp_path):
    app = tree(tmp_path, {"a.py": "import numpy\nimport requests as r\n"})
    assert [f.rule for f in conformance.check(app)] == ["P1", "P1"]


def test_p2_internal_and_unlisted(tmp_path):
    app = tree(tmp_path, {"a.py": "import drishti_sdk._lock\nfrom drishti_sdk.settings import read, nope\nfrom drishti_sdk import settings\n"
                                  "x = settings._format\nfrom drishti_sdk.hidden import q\n"})
    got = [(f.rule, f.line) for f in conformance.check(app)]
    assert got == [("P2", 1), ("P2", 2), ("P2", 4), ("P2", 5)]


def test_p3_framework_path_and_loaders(tmp_path):
    app = tree(tmp_path, {"a.py": "from drishti_sdk import paths\nx = paths.framework() / 'tools' / 'x.py'\n"
                                  "import importlib.util as u\ns = u.spec_from_file_location('m', other)\n"
                                  "t = u.spec_from_file_location('m', __file__)\n"})
    assert [(f.rule, f.line) for f in conformance.check(app)] == [("P3", 2), ("P3", 4)]


def test_p4_sys_path_and_bootstrap_exempt(tmp_path):
    app = tree(tmp_path, {"a.py": "import sys, os\nsys.path.insert(0, '/x')\nsys.path.append(os.path.dirname(__file__))\nsys.path = []\n",
                          "tools/drishti_sdk_path.py": "import sys\nsys.path.insert(0, '/fw')\n"})
    assert [(f.rule, f.line) for f in conformance.check(app)] == [("P4", 2), ("P4", 4)]


def test_p5_reads_not_passes(tmp_path):
    app = tree(tmp_path, {"a.py": "import os\nx = os.environ['DRISHTI_HOME']\ny = os.environ.get('DRISHTI_ENVS')\nz = os.getenv('DRISHTI_FRAMEWORK')\n"
                                  "env = {'DRISHTI_HOME': 'x'}\nos.environ['DRISHTI_HOME'] = 'y'\n"})
    assert [(f.rule, f.line) for f in conformance.check(app)] == [("P5", 2), ("P5", 3), ("P5", 4)]


def test_p6_bootstrap_hash_and_copies(tmp_path):
    fw = tmp_path / "fw"
    (fw / "sdk" / "python").mkdir(parents=True)
    app = tree(tmp_path / "app", {"x/drishti_sdk_path.py": "#"})
    (fw / "sdk" / "python" / "drishti_sdk_path.sha256").write_text(hashlib.sha256(b"# bootstrap\n").hexdigest() + "\n")
    _where.register(fw, app)
    assert [(f.rule, f.file) for f in conformance.check(app)] == [("P6", "x/drishti_sdk_path.py")]
    (app / "tools" / "drishti_sdk_path.py").write_text("changed\n")
    assert "P6" in [f.rule for f in conformance.check(app)] and len(conformance.check(app)) == 2
    (app / "tools" / "drishti_sdk_path.py").unlink()
    assert any("missing" in f.text for f in conformance.check(app))


def test_p7_command_files(tmp_path):
    app = tree(tmp_path, {"modules/m/module.yaml": "id: m\ncli:\n  - cmd/ok.py\n  - cmd/bad.py\n",
                          "modules/m/cmd/ok.py": "import json\ndef register(groups, srv, ctx):\n    ctx.Api\n",
                          "modules/m/cmd/bad.py": "import mylib\ndef register(groups, ctx):\n    ctx['Api']\n    ctx.get('x')\n"})
    found = [f for f in conformance.check(app) if f.rule == "P7"]
    assert {f.file for f in found} == {"modules/m/cmd/bad.py"}
    assert len(found) == 4


def test_p8_settings_writes(tmp_path):
    app = tree(tmp_path, {"modules/m/module.yaml": "id: m\n", "settings/m.ini.example": "m.a=1\n",
                          "settings/other.ini.example": "m.a=1\n", "settings/base.ini.example": "a=1\n",
                          "a.py": "from pathlib import Path\nPath(envs / 'x.ini').write_text('a')\nopen(f + '.ini', 'w')\n"
                                  "open(f + '.ini')\nPath(tmp_path / 'x.ini').write_text('a')\n"})
    got = [(f.rule, f.file, f.line) for f in conformance.check(app)]
    assert ("P8", "a.py", 2) in got and ("P8", "a.py", 3) in got and ("P8", "a.py", 4) not in got and ("P8", "a.py", 5) not in got
    assert ("P8", "settings/other.ini.example", 1) in got and ("P8", "settings/base.ini.example", 1) in got
    assert not any(f[1] == "settings/m.ini.example" for f in got)


def test_allowance_covers_and_only_shrinks(tmp_path):
    app = tree(tmp_path, {"a.py": "import numpy\nimport scipy\n"})
    (app / "sdk-allowance.txt").write_text("# c\na.py | P1 | 2 | old code\n")
    assert conformance.check(app) == []
    (app / "sdk-allowance.txt").write_text("a.py | P1 | 1 | old code\n")
    assert len(conformance.check(app)) == 1
    (app / "sdk-allowance.txt").write_text("a.py | P1 | 3 | old code\n")
    assert "lower the line" in conformance.check(app)[0].text
    (app / "sdk-allowance.txt").write_text("a.py | P8 | 1 | no\n")
    assert any("takes no allowance" in f.text for f in conformance.check(app))


def test_count_and_main_codes(tmp_path, capsys):
    app = tree(tmp_path, {"a.py": "import numpy\n"})
    assert conformance.count(app)["P1"] == 1 and set(conformance.count(app)) == set(conformance.RULES)
    assert conformance.main([str(app)]) == 1
    assert conformance.main([str(app), "--count"]) == 0
    assert "P1 1" in capsys.readouterr().out
    assert conformance.main([str(tmp_path / "none")]) == 2
    assert conformance.main([]) == 2
