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
"""No install asks a package index for one of Drishti's own names (drishti-lake, drishti-client): no index holds them, the question tells the
index our names, and anyone could register them there and have his code installed. Every step that may reach an index therefore installs our
wheels first, from their files (``--no-index --no-deps``); pip then finds them installed and asks for the third-party libraries only."""
from __future__ import annotations

import re
import subprocess
import sys
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[1]
sys.path[:0] = [str(ROOT / "tools"), str(ROOT / "tools" / "launch")]
import pylibs  # noqa: E402

REQUIREMENTS = ROOT / "drishti-console" / "requirements.txt"
INSTALL = re.compile(r"\b(?:pip3?|uv pip)\s+(?:install|download|wheel)\b(?P<args>[^;&|`]*)")


def own_names() -> set[str]:
    return set(re.findall(r"(?m)^(drishti-[a-z-]+)==", REQUIREMENTS.read_text(encoding="utf-8")))


def own_asked(text: str) -> list[str]:
    """The installs of ``text`` that could ask an index for one of our names: they name one of our packages, or a requirements file that does, have no
    ``--no-index``, and no earlier step of the same text put our wheels in offline."""
    text = re.sub(r"\\\n\s*", " ", text)
    bad, first = [], False
    for m in INSTALL.finditer(text):
        args = m["args"].split("\n")[0]
        ours = re.search(r"-r\s+\S*requirements(?:-test)?\.txt|\bdrishti[-_](?:lake|client)\b|drishti_\*|\$w-py3-none-any", args)
        if "--no-index" in args:
            first = first or bool(ours and "--no-deps" in args)
        elif ours and not first:
            bad.append(m.group(0).split("\n")[0].strip())
    return bad


def scripts() -> list[Path]:
    """What installs by itself: image files, workflows and shell scripts (tracked)."""
    names = subprocess.run(["git", "ls-files"], cwd=ROOT, capture_output=True, text=True, check=True).stdout.splitlines()
    return [ROOT / n for n in names if re.search(r"Dockerfile|\.github/workflows/|\.(sh|ps1|cmd)$", n) and "vendor/" not in n and (ROOT / n).is_file()]


def test_our_names_are_the_pinned_wheels():
    assert own_names() == set(pylibs.wheel_pins(ROOT)) == {"drishti-lake", "drishti-client"}


def test_no_image_workflow_or_script_could_ask_an_index_for_our_names():
    files = scripts()
    assert {"deploy/docker/console.Dockerfile", "deploy/docker/ecs/console.Dockerfile", ".github/workflows/fast.yml"} <= {str(f.relative_to(ROOT)) for f in files}
    bad = {str(f.relative_to(ROOT)): b for f in files if (b := own_asked(f.read_text(encoding="utf-8", errors="replace")))}
    assert not bad, f"install our wheels first, from their files (--no-index --no-deps): {bad}"


def test_every_workflow_is_valid_yaml():
    """A workflow file that does not parse never runs: every push shows a red run of no seconds and nothing is checked."""
    import yaml

    for f in sorted((ROOT / ".github" / "workflows").glob("*.yml")):
        assert "jobs" in yaml.safe_load(f.read_text(encoding="utf-8")), f.name


@pytest.mark.parametrize("name", ["console.Dockerfile", "ecs/console.Dockerfile"])
def test_the_images_install_every_one_of_our_wheels_at_its_pinned_version(name):
    """The image step takes the wheels from requirements.txt with sed: the same two expressions here name exactly the pinned files."""
    text = (ROOT / "deploy" / "docker" / name).read_text(encoding="utf-8")
    exprs = re.search(r"\$\(sed -n '([^']+)' requirements\.txt \| sed '([^']+)'\)", text)
    assert exprs, name
    one = subprocess.run(["sed", "-n", exprs[1], str(REQUIREMENTS)], capture_output=True, text=True, check=True).stdout
    two = subprocess.run(["sed", exprs[2]], input=one, capture_output=True, text=True, check=True).stdout
    assert sorted(f"{w}-py3-none-any.whl" for w in two.split()) == sorted(pylibs.own_wheels(ROOT))


def test_the_commands_drishti_prints_for_an_index_put_our_wheels_in_first(monkeypatch, tmp_path):
    sys.path.insert(0, str(ROOT / "drishti-console"))
    import run_drishti_web
    monkeypatch.setenv("HOME", str(tmp_path)); monkeypatch.setenv("USERPROFILE", str(tmp_path))          # no wheel pack there: the form that uses an index
    for line in (pylibs.install_commands(sys.executable, ROOT)[-1], run_drishti_web.pip_line()):
        assert own_asked(line) == [] and "-r requirements.txt" in line, line
        first = line.split("   then   ")[1]
        assert "--no-index --no-deps" in first and all(w in first for w in pylibs.own_wheels(ROOT)), line
    win = pylibs.install_commands("C:/Python313/python.exe", ROOT, win=True, version=(3, 13))[-1]
    assert "--no-index --no-deps ..\\lib\\wheels\\drishti_" in win


@pytest.mark.parametrize("text,asked", [
    ("pip install -r requirements.txt", True), ("pip install --find-links lib/wheels -r drishti-console/requirements-test.txt", True),
    ("uv pip install drishti-lake==0.11.0", True), ("pip download drishti-client", True),
    ("pip install --no-index --find-links w -r requirements.txt", False), ("pip install deltalake pyarrow", False),
    ("pip install --no-index --no-deps lib/wheels/drishti_*.whl\npip install -r requirements.txt", False),
    ("pip install -r requirements.txt\npip install --no-index --no-deps lib/wheels/drishti_*.whl", True)])
def test_the_rule_itself(text, asked):
    assert bool(own_asked(text)) is asked


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
