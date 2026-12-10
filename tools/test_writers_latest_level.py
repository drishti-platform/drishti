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

"""The owner's rule (2026-12-10): every Sutra writer uses the LATEST Rachana language level, taken from Rachana, and no writer holds a level
literal. The Java host takes it from Core's ``Grammar.DEFAULT_LEVEL`` (``DrishtiRachana.LEVEL``), the generators from the Rachana checkout's
language table (``tools/packgen/common/rachana_level.py``). This guard reads the tracked writers' code for ``rachana: 1.N`` and ``"rachana": "1.N"``
and for a ``LEVEL``/``FRAGMENT_LEVEL`` constant holding a level; a writer that is not yet moved is named in OPEN with its reason, and the list only
shrinks (a file on it that no longer holds a literal fails until it is taken off)."""
from __future__ import annotations

import re
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
LITERAL = re.compile(r"""rachana:\s*1\.[2-9]|["']rachana["']\s*[:,]\s*["']?1\.[2-9]|\b(?:FRAGMENT_)?LEVEL\s*=\s*["']1\.[2-9]""")
CODE = (".py", ".java", ".js", ".mjs")
SKIP = ("/src/test/", "/tests/", "/test_", "/vendor/", "/node_modules/", "/docs/", "/testing/", "/examples/", "/target/")

# writer -> why it is not moved yet (the console files belong to the console lane; the others need a source of the level that a customer has)
OPEN = {
    "drishti-console/core/designs.py": "console core: the designer's starter Sutra (console lane)",
    "drishti-console/core/schemakit/deep.py": "console core: the schema kit's Sutra writer (console lane)",
    "drishti-console/web/static/js/build/drishti_actions.js": "console web: the layout starter (console lane)",
    "drishti-console/core/describe.py": "console core: the describe wizard's Sutra writer (console lane)",
    "tools/packgen/source_module.py": "a customer-run generator (drishti.py pack new --source-for): needs a level source that ships with the product",
}


def holders() -> dict[str, list[str]]:
    tracked = subprocess.run(["git", "-C", str(ROOT), "ls-files"], capture_output=True, text=True, check=True).stdout.splitlines()
    found: dict[str, list[str]] = {}
    for rel in tracked:
        if not rel.endswith(CODE) or any(s in "/" + rel for s in SKIP) or rel == "tools/test_writers_latest_level.py" or not (ROOT / rel).is_file():
            continue
        for n, line in enumerate((ROOT / rel).read_text(encoding="utf-8", errors="replace").splitlines(), 1):
            if line.lstrip().startswith(("*", "//", "#", "/*")):
                continue
            if LITERAL.search(line):
                found.setdefault(rel, []).append(f"{n}: {line.strip()[:100]}")
    return found


def test_no_sutra_writer_holds_a_level_literal():
    found = holders()
    new = {f: v for f, v in found.items() if f not in OPEN}
    assert not new, "a Sutra writer names a language level: take it from Rachana (DrishtiRachana.LEVEL, tools/packgen/common/rachana_level.py)\n" + \
        "\n".join(f"{f}:{l}" for f, v in new.items() for l in v)


def test_the_open_list_only_shrinks():
    stale = [f for f in OPEN if f not in holders()]
    assert not stale, f"these writers no longer hold a literal: take them off OPEN: {stale}"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
