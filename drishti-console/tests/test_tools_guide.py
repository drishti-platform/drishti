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

"""docs/guides/CLI_REFERENCE.md (with OPERATIONS_GUIDE.md for the maintenance and scheduling tools) is the guide to every tool: it fails when a
drishti.py command or a tools/ script is not mentioned in them, so a
new command or script cannot ship without its line in the guide."""
from __future__ import annotations

import argparse
import importlib.util
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
TOOLS = ROOT / "tools"
GUIDE = "\n".join((ROOT / "docs" / "guides" / name).read_text(encoding="utf-8") for name in ("CLI_REFERENCE.md", "OPERATIONS_GUIDE.md"))


def _drishti():
    sys.path.insert(0, str(TOOLS))
    spec = importlib.util.spec_from_file_location("drishti_cli_for_tools_guide", TOOLS / "drishti.py")
    mod = importlib.util.module_from_spec(spec)
    sys.modules[spec.name] = mod                   # drishti.py registers its groups through sys.modules[__name__]
    spec.loader.exec_module(mod)
    return mod


def _subs(p: argparse.ArgumentParser) -> dict:
    for a in p._actions:
        if isinstance(a, argparse._SubParsersAction):
            return a.choices
    return {}


def commands() -> list[str]:
    """`group command` for every command of drishti.py, and `drishti.py group` for a group without commands."""
    out = []
    for group, gp in _subs(_drishti().build_parser()).items():
        cmds = _subs(gp)
        out += [f"{group} {c}" for c in cmds] if cmds else [f"drishti.py {group}"]
    return out


def scripts() -> list[str]:
    """The tools a person runs (or a command loads): tools/*.py|*.sh and the scripts of tools' subfolders, tests and packages aside."""
    found = list(TOOLS.glob("*.py")) + list(TOOLS.glob("*.sh")) + list(TOOLS.glob("lake/*.py")) + list(TOOLS.glob("packgen/*.py")) \
        + list(TOOLS.glob("packgen/*/make*.py")) + list(TOOLS.glob("bench/*.sh")) \
        + [TOOLS / p for p in ("samplegen/bulk_trades.py", "docs/screenshots.py", "realdata/realdata.py", "packreg/packreg.py",
                                "rachana/md_to_yaml.py", "maps/build_regions.py")]
    return sorted(str(f.relative_to(ROOT)) for f in found if f.is_file() and not f.name.startswith("test_") and f.name not in ("__init__.py", "conftest.py"))


def test_every_drishti_command_is_in_the_guide():
    missing = [c for c in commands() if c not in GUIDE]
    assert not missing, f"docs/guides/CLI_REFERENCE.md and OPERATIONS_GUIDE.md do not mention: {missing}"


#: the guide's one row for a domain application's generators (make_<what>.py under tools/packgen/<application>/): the framework's docs name no application
APPLICATION_GENERATORS = "`tools/packgen/<application>/make_docs.py`"


def covered(script: str) -> bool:
    p = Path(script)
    application_generator = p.parts[:2] == ("tools", "packgen") and len(p.parts) == 4 and p.name.startswith("make_")
    return script in GUIDE or p.name in GUIDE or (application_generator and APPLICATION_GENERATORS in GUIDE)


def test_every_tools_script_is_in_the_guide():
    missing = [s for s in scripts() if not covered(s)]
    assert not missing, f"docs/guides/CLI_REFERENCE.md and OPERATIONS_GUIDE.md do not mention: {missing}"


def test_the_guide_is_in_the_docs_index_and_the_help_centre():
    assert "guides/CLI_REFERENCE.md" in (ROOT / "docs" / "README.md").read_text(encoding="utf-8")
    assert "doc: guides/CLI_REFERENCE.md" in (ROOT / "drishti-console" / "config" / "help.yaml").read_text(encoding="utf-8")


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
