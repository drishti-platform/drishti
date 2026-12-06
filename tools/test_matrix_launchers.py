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

"""The first-run matrix, launcher rows (docs/plans/FIRST_RUN_ROBUSTNESS.md section B2: 32, 58 to 62): each IDE's launchers in its own
project's run-configs and nowhere else; a launcher's command line is a CLI command line (the launcher-equivalent runner,
tools/launch/launchers.py argv); no launcher names an interpreter, a virtual environment or setup --index. Rows 58 to 61 need an IDE (M) as well."""
from __future__ import annotations

import subprocess
import sys
from pathlib import Path

import pytest

TOOLS = Path(__file__).resolve().parent
ROOT = TOOLS.parent
for p in (str(TOOLS), str(TOOLS / "launch")):
    if p not in sys.path:
        sys.path.insert(0, p)
import launchers  # noqa: E402

JAVA = sorted((ROOT / "run-configs").glob("*.run.xml"))
PYTHON = sorted((ROOT / "drishti-console" / "run-configs").glob("*.run.xml"))


def tracked() -> list[str]:
    return subprocess.run(["git", "-C", str(ROOT), "ls-files"], capture_output=True, text=True, check=True).stdout.splitlines()


def test_rows58_59_60_each_ide_has_its_own_launchers_and_no_run_xml_elsewhere():
    assert JAVA and PYTHON
    assert all("type=\"Remote\"" in f.read_text(encoding="utf-8") or "MavenRunConfiguration" in f.read_text(encoding="utf-8") for f in JAVA)
    assert all("PythonConfigurationType" in f.read_text(encoding="utf-8") for f in PYTHON)
    assert not [f for f in tracked() if f.endswith(".run.xml") and not f.startswith(("run-configs/", "drishti-console/run-configs/"))], "a *.run.xml outside the two run-configs/ folders"
    assert not [f for f in tracked() if "/.idea/" in "/" + f], "no .idea in the source"


@pytest.mark.parametrize("xml", PYTHON, ids=lambda p: p.stem)
def test_row62_every_python_launcher_runs_a_cli_command_line(xml, tmp_path):
    words, env = launchers.argv(xml, ROOT, tmp_path)
    assert words[0] == "python", "the project interpreter, never a path"
    script = Path(words[1])
    assert script.name == "ide_launch.py", words
    if script.name == "ide_launch.py":
        sys.path.insert(0, str(TOOLS))
        import ide_launch  # noqa: F401 - the one script every Python launcher calls
        rest = [w for w in words[2:]]
        assert rest[0] in ("drishti", "console", "server"), words
        assert "--index" not in rest and "venv" not in " ".join(rest)


def test_row32_no_launcher_names_python_by_name_or_a_venv():
    for f in JAVA + PYTHON:                    # the VS Code workspace: tools/test_no_venv.py (its file-exclude patterns)
        text = f.read_text(encoding="utf-8")
        assert "." + "venv" not in text and "python3 " not in text and "/bin/python" not in text and "python.exe" not in text, f.name


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
