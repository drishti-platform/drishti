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

"""The test suites leave nothing in the machine's temp folder (tools/tmpguard.py): a session that creates temp folders the careless way
(``mkdtemp`` with no cleanup, a folder made by a worker) ends with its session folder removed and nothing of its own beside it."""
import os
import subprocess
import sys
from pathlib import Path

TOOLS = Path(__file__).resolve().parent

CONFTEST = '''
import tmpguard
from tmpguard import pytest_sessionfinish  # noqa
tmpguard.install()
'''

CASE = '''
import os, tempfile


def test_leaves_folders_behind():
    d = tempfile.mkdtemp(prefix="careless-")
    open(os.path.join(d, "f"), "w").write("x")
    tempfile.NamedTemporaryFile(delete=False).close()
'''


def test_a_session_removes_every_temp_path_it_made(tmp_path):
    base = tmp_path / "machine-tmp"
    base.mkdir()
    case = tmp_path / "test_case.py"
    case.write_text(CASE, encoding="utf-8")
    (tmp_path / "conftest.py").write_text(CONFTEST, encoding="utf-8")
    env = dict(os.environ, TMPDIR=str(base), PYTHONPATH=str(TOOLS), DRISHTI_TMP_STRICT="1")
    for k in ("DRISHTI_PYTEST_TMP", "PYTEST_XDIST_WORKER"):
        env.pop(k, None)
    r = subprocess.run([sys.executable, "-m", "pytest", "-p", "no:cacheprovider", "-q", str(case)], env=env, cwd=str(tmp_path),
                       capture_output=True, text=True, timeout=120)
    assert r.returncode == 0, r.stdout + r.stderr
    assert list(base.iterdir()) == [], "left in the temp folder: " + ", ".join(sorted(p.name for p in base.iterdir()))


# Owner 2026-12-01: "java.io.tmpdir ... does not use /tmp" -- nor does any Python path of ours: no code names the machine's temp folder.
# The exceptions, each with its reason (this list may only shrink).
TMP_NAMED_OK = {
    "tools/tmpguard.py": "it recognises the machine's temp folder in order to avoid it",
    "tools/test_tmpguard.py": "this guard",
    "tools/bench/pivot_bench.py": "it refuses a data folder in /tmp (memory-backed on some machines)",
    "tools/bench/test_pivot_bench.py": "the test of that refusal",
    "tools/iceberg/fixtures.py": "the hand-run fixture generator: the short fixed warehouse path is recorded in the committed fixtures",
    "tools/loaders/common/tests/test_publicdata.py": "a path outside the checkout, never written",
    "drishti-console/tests/test_admin.py": "a reported value in a fake answer, never written",
    "compute/drishti-compute/src/test/python/test_items.py": "the sandbox test: a render that tries to write /tmp is refused",
}


def test_no_code_names_the_machines_temp_folder():
    import ast
    root = TOOLS.parent
    bad = []
    for top in ("tools", "drishti-console", "compute", "deploy"):
        for p in (root / top).rglob("*.py"):
            rel = p.relative_to(root).as_posix()
            # .venv: an IGNORE pattern only (a user's own environment in the tree is never scanned)
            if any(part in (".venv", "node_modules", "__pycache__", "cache") for part in p.parts) or rel in TMP_NAMED_OK:
                continue
            try:
                tree = ast.parse(p.read_text(encoding="utf-8"))
            except (SyntaxError, UnicodeDecodeError):
                continue
            for n in ast.walk(tree):
                if isinstance(n, ast.Constant) and isinstance(n.value, str) and (n.value == "/tmp" or n.value.startswith("/tmp/")):
                    bad.append(f"{rel}:{n.lineno}: {n.value!r}")
    assert not bad, "use tempfile.gettempdir() (the session's folder in a test, tools/tmpguard.py) or a folder under the data folder:\n" + "\n".join(bad)
    for rel in TMP_NAMED_OK:
        assert (root / rel).is_file(), f"{rel}: listed but gone (remove its line)"
