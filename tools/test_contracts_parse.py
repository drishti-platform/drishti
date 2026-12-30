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
"""Repository guard: every shipped data contract (*.contract.yaml) is valid YAML and a mapping.

The server's contract readers and module conformance read these files; one that does not parse is a contract nobody gets (an unescaped
apostrophe in a single-quoted line is enough: write it twice, ''). The server logs such a file by name; this guard stops it before it ships.
Static: reads the files of the checkout, starts nothing.
"""
from __future__ import annotations

import os
from pathlib import Path

import yaml

REPO = Path(__file__).resolve().parents[1]
#: folders that hold no shipped contract: build output, caches, and the runtime data folder at the top (an IGNORE pattern)
SKIP = {".git", "target", "node_modules", "__pycache__", ".pytest_cache", ".venv"}


def contract_files(root: Path = REPO) -> list[Path]:
    out = []
    for d, dirs, files in os.walk(root):
        dirs[:] = sorted(x for x in dirs if x not in SKIP and not (Path(d) == root and x == "data"))
        out += [Path(d) / f for f in sorted(files) if f.endswith(".contract.yaml")]
    return out


def contract_faults(files: list[Path], root: Path = REPO) -> list[str]:
    faults = []
    for path in files:
        try:
            doc = yaml.safe_load(path.read_text(encoding="utf-8"))
        except yaml.YAMLError as e:
            faults.append(f"{path.relative_to(root)}: {str(e).splitlines()[0]} ({getattr(e, 'problem_mark', '')})")
            continue
        if not isinstance(doc, dict):
            faults.append(f"{path.relative_to(root)}: not a mapping")
    return faults


def test_the_repository_ships_contracts():
    assert len(contract_files()) >= 70


def test_every_shipped_contract_parses():
    assert contract_faults(contract_files()) == []


def test_an_unescaped_apostrophe_and_a_list_are_faults(tmp_path):
    (tmp_path / "data").mkdir()
    (tmp_path / "data" / "runtime.contract.yaml").write_text("kind: [\n", encoding="utf-8")       # the runtime data folder is not read
    (tmp_path / "x.contract.yaml").write_text("kind: x\nreview:\n- 'the bank's own engine'\n", encoding="utf-8")
    (tmp_path / "list.contract.yaml").write_text("- a\n", encoding="utf-8")
    (tmp_path / "ok.contract.yaml").write_text("kind: ok\nreview:\n- 'the bank''s own engine'\n", encoding="utf-8")
    faults = contract_faults(contract_files(tmp_path), tmp_path)
    assert len(faults) == 2 and faults[0].startswith("list.contract.yaml: not a mapping") and faults[1].startswith("x.contract.yaml: ")


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
