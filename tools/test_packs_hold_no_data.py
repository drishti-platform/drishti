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

"""P-T5 (R6, W19): a pack holds declarations only. Its sample documents and Sutra test cases are the module's own test data,
``modules/<module>/testdata/<pack>/{samples,cases}``, which ``pack.yaml`` names with ``${module.dir}`` and which no ``.dmod`` carries.

* no ``.jsonl``, ``.jsonl.gz``, ``.gz``, ``.tar`` or ``.tgz`` file under ``modules/*/packs/`` (a count with a ceiling file that only goes down;
  it is 0: no allowlist, no size exemption);
* a module's ``testdata/<pack>`` folder names a pack of that module, and a pack names its two folders with the module's exact two lines;
* no Python reader joins ``samples`` or ``tests`` to a pack's folder by hand: it asks ``resolved.samples_dir`` / ``resolved.cases_dir``."""
from __future__ import annotations

import re
from pathlib import Path

import pytest
import yaml

ROOT = Path(__file__).resolve().parents[1]
CEILING = ROOT / "tools" / "packs_hold_no_data.ceiling"
DATA = (".jsonl", ".jsonl.gz", ".gz", ".tar", ".tgz")
SKIP_DIRS = {".venv", "node_modules", "target", ".git", "__pycache__"}


def _ceiling() -> int:
    for line in CEILING.read_text(encoding="utf-8").splitlines():
        if line.startswith("DATA_FILES="):
            return int(line.split("=", 1)[1])
    raise AssertionError(f"{CEILING}: no DATA_FILES= line")


def _modules() -> list[Path]:
    return sorted(m for m in (ROOT / "modules").iterdir() if (m / "module.yaml").is_file())


def _data_files_in_packs() -> list[str]:
    out = []
    for m in _modules():
        packs = m / "packs"
        if packs.is_dir():
            out += [str(f.relative_to(ROOT)) for f in packs.rglob("*") if f.is_file() and f.name.lower().endswith(DATA)]
    return sorted(out)


def test_no_pack_holds_a_data_file_and_the_ceiling_is_zero():
    found = _data_files_in_packs()
    assert _ceiling() == 0, "the ceiling of P-T5 only goes down, and it is 0 since W19"
    assert len(found) <= _ceiling(), f"{len(found)} data files in packs (ceiling {_ceiling()}): move them to modules/<module>/testdata/<pack>/: {found[:5]}"


def test_a_modules_testdata_names_packs_of_that_module_and_each_pack_names_its_two_lines():
    problems = []
    for m in _modules():
        packs = {p.name for p in (m / "packs").iterdir() if (p / "pack.yaml").is_file()} if (m / "packs").is_dir() else set()
        td = m / "testdata"
        for d in sorted(td.iterdir()) if td.is_dir() else []:
            if d.name not in packs:
                problems.append(f"{d.relative_to(ROOT)}: no pack {d.name} in modules/{m.name}/packs")
            for sub in sorted(x.name for x in d.iterdir()):
                if sub not in ("samples", "cases"):
                    problems.append(f"{(d / sub).relative_to(ROOT)}: a pack's test data is samples/ and cases/")
        for p in sorted(packs):
            y = yaml.safe_load((m / "packs" / p / "pack.yaml").read_text(encoding="utf-8").replace("${module.dir}", "MODULE")) or {}
            for key in ("samples", "cases"):
                here = (td / p / key).is_dir()
                want = f"MODULE/testdata/{p}/{key}"
                if here and y.get(key) != want:
                    problems.append(f"modules/{m.name}/packs/{p}/pack.yaml: {key}: must be ${{module.dir}}/testdata/{p}/{key} (the folder is there)")
                if not here and key in y and y[key] != want:
                    problems.append(f"modules/{m.name}/packs/{p}/pack.yaml: {key}: must be ${{module.dir}}/testdata/{p}/{key}")
    assert not problems, "\n".join(problems)


BY_HAND = re.compile(r"pack_dir\([^()]*(?:\([^()]*\)[^()]*)*\)\s*/\s*\"(samples|tests)\"")


def test_no_python_reader_joins_samples_or_tests_to_a_packs_folder_by_hand():
    found = []
    for f in sorted(ROOT.rglob("*.py")):
        rel = f.relative_to(ROOT)
        if SKIP_DIRS & set(rel.parts[:-1]) or rel.as_posix() == "tools/test_packs_hold_no_data.py":
            continue
        for n, line in enumerate(f.read_text(encoding="utf-8", errors="replace").splitlines(), 1):
            if BY_HAND.search(line):
                found.append(f"{rel}:{n}")
    assert not found, f"ask resolved.samples_dir / resolved.cases_dir (the pack names where its test data is): {found}"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
