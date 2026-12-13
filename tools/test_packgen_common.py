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

"""tools/packgen/common is domain-free: no module in it imports a module of a domain folder (world, funds, a trading domain, ...), and none puts a
domain folder on sys.path. A domain imports from common, never the other way."""
from __future__ import annotations

import ast
import sys
from pathlib import Path

PACKGEN = Path(__file__).resolve().parent / "packgen"
COMMON = PACKGEN / "common"


def domain_folders() -> list[str]:
    return sorted(d.name for d in PACKGEN.iterdir() if d.is_dir() and d.name not in ("common", "__pycache__") and any(d.glob("*.py")))


def domain_modules() -> set[str]:
    """Module names only a domain folder holds (a name common also holds is common's)."""
    own = {f.stem for f in COMMON.glob("*.py")}
    return {f.stem for d in domain_folders() for f in (PACKGEN / d).glob("*.py")} - own


def offences() -> list[str]:
    folders, modules, bad = set(domain_folders()), domain_modules(), []
    for f in sorted(COMMON.glob("*.py")):
        tree = ast.parse(f.read_text(encoding="utf-8"))
        for n in ast.walk(tree):
            names = [a.name for a in n.names] if isinstance(n, ast.Import) else [n.module or ""] if isinstance(n, ast.ImportFrom) else []
            bad += [f"{f.name}:{n.lineno} imports {x}" for x in names if x.split(".")[0] in modules or x.split(".")[0] in folders]
            if isinstance(n, ast.Call) and isinstance(n.func, ast.Attribute) and n.func.attr in ("insert", "append") and "path" in ast.unparse(n.func):
                bad += [f"{f.name}:{n.lineno} puts the domain folder {c.value!r} on sys.path" for c in ast.walk(n)
                        if isinstance(c, ast.Constant) and c.value in folders]
    return bad


def test_common_never_imports_a_domain_folder():
    assert not offences(), "tools/packgen/common reaches into a domain folder:\n" + "\n".join(offences())


def test_the_guard_sees_a_domain_import(tmp_path, monkeypatch):
    (tmp_path / "common").mkdir()
    (tmp_path / "dom").mkdir()
    (tmp_path / "dom" / "taxonomy.py").write_text("X = 1\n", encoding="utf-8")
    (tmp_path / "common" / "bad.py").write_text("import taxonomy\nsys.path.append('dom')\n", encoding="utf-8")
    me = sys.modules[__name__]
    monkeypatch.setattr(me, "PACKGEN", tmp_path)
    monkeypatch.setattr(me, "COMMON", tmp_path / "common")
    found = offences()
    assert any("imports taxonomy" in x for x in found) and any("'dom'" in x for x in found)


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
