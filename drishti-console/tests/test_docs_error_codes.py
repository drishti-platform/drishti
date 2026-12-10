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

"""The error-code lists in the docs match the code (DOC-09, DOC-11, DOC-12).

API_REFERENCE's *Error code table* is the one table of every code (2.9.6 docs merge): every code of drishti-common's ErrorCode, the
console's own and the Rachana parser's problem codes, with the HTTP status and the meaning, and nothing that nothing raises.
OPERATIONS_GUIDE's *Error codes* section keeps the cause and the fix only for the codes that need them, and links the table. RACHANA_REFERENCE's problem
table lists every DRS-20xx code the Rachana parser can report.
"""
from __future__ import annotations

import re
from pathlib import Path

import pytest

import sibling_repos

ROOT = Path(__file__).resolve().parents[2]
CODE = re.compile(r"DRS-\d{4}")
RACHANA_RANGES = (("DRS-2001", "DRS-2059"), ("DRS-2101", "DRS-2102"), ("DRS-5020", "DRS-5024"))   # raised by Rachana Core (an external product: its parser and its Build edit operations), tested by its own corpus
CONSOLE_ONLY = {"DRS-5003"}  # raised by the console, not by the server (documented as such)


def _in_rachana(code: str) -> bool:
    return any(a <= code <= b for a, b in RACHANA_RANGES)


def _read(rel: str) -> str:
    return (ROOT / rel).read_text(encoding="utf-8")


def _section(text: str, heading: str) -> str:
    """The section under `heading` (`## Title`), numbered (`## 22. Title`) or not, up to the next `## ` heading."""
    title = heading.removeprefix("## ")
    found = re.search(rf"^## (?:\d+\. )?{re.escape(title)}[ \t]*$", text, re.M)
    assert found, f"no section {heading!r}"
    start = found.start()
    end = text.find("\n## ", found.end())
    return text[start:end if end > 0 else len(text)]


def _expand(cell: str) -> set[str]:
    """DRS-6001–DRS-6010 in a table cell means every code from the first to the last."""
    codes = set(CODE.findall(cell))
    for a, b in re.findall(r"DRS-(\d{4})`?\s*[–-]\s*`?DRS-(\d{4})", cell):
        codes |= {f"DRS-{n}" for n in range(int(a), int(b) + 1)}
    return codes


def _server_codes() -> set[str]:
    api = sibling_repos.roots().get("drishti-api")
    if api is None:
        pytest.skip("the drishti-api checkout is not found (set DRISHTI_API_HOME)")
    return set(CODE.findall((api / "java/drishti-api/src/main/java/com/ash/drishtiplatform/api/error/ErrorCode.java").read_text(encoding="utf-8")))


def _parser_codes() -> set[str]:
    found: set[str] = set()
    for path in (ROOT / "compute/drishti-rachana/src/main").rglob("*.java"):
        found |= set(CODE.findall(path.read_text(encoding="utf-8")))
    return {c for c in found if c.startswith("DRS-20") and c not in ("DRS-2101", "DRS-2102")}


def _first_column_codes(section: str) -> set[str]:
    codes: set[str] = set()
    for line in section.splitlines():
        if line.startswith("|"):
            codes |= _expand(line.split("|")[1])
    return codes


def _api_table() -> set[str]:
    return _first_column_codes(_section(_read("docs/guides/API_REFERENCE.md"), "## Error code table"))


def test_api_guide_lists_every_error_code():
    missing = (_server_codes() | CONSOLE_ONLY | _parser_codes()) - _api_table()
    assert not missing, f"API_REFERENCE's error code table lacks {sorted(missing)}"


def test_troubleshooting_links_the_one_table():
    section = _section(_read("docs/guides/OPERATIONS_GUIDE.md"), "## Error codes")
    assert "API_REFERENCE.md#error-code-table" in section, "TROUBLESHOOTING's error codes must link API_REFERENCE's error code table"


def test_rachana_reference_lists_every_problem_code_the_parser_reports():
    documented = _first_column_codes(_section(_read("docs/guides/RACHANA_REFERENCE.md"), "## Problem codes"))
    assert _parser_codes() - documented == set(), "parser problem codes missing from RACHANA_REFERENCE"
    assert all(_in_rachana(c) for c in _parser_codes()), "a problem code of Drishti's own Rachana host lies outside Rachana's documented range"
    assert "`DRS-2010` to `DRS-2059`" in _read("docs/guides/RACHANA_REFERENCE.md"), \
        "the grammar problem-code range of Rachana Core in RACHANA_REFERENCE is out of date"


def _raised_anywhere() -> set[str]:
    """Every DRS code written in the server's, the parsers' and the console's main code (not in tests or docs)."""
    found: set[str] = set()
    for pattern in ("*/src/main/**/*.java", "*/*/src/main/**/*.java", "modules/*/java/*/src/main/**/*.java", "drishti-console/core/**/*.py", "drishti-console/routes/**/*.py", "drishti-console/web/static/js/**/*.js"):
        for path in ROOT.glob(pattern):
            if ".venv" in path.parts or "target" in path.parts:  # IGNORE pattern: a user's own virtual environment in the tree is never scanned
                continue
            found |= set(CODE.findall(path.read_text(encoding="utf-8", errors="ignore")))
    for rel in sibling_repos.code_files():           # the API, the AI layer, the platform engines and the rupaka module (i10): their main code raises codes too
        if rel.endswith((".java", ".py", ".js", ".html")) and "/src/test/" not in rel and "/tests/" not in rel:
            found |= set(CODE.findall((ROOT / rel).read_text(encoding="utf-8", errors="ignore")))
    return found


def test_the_tables_list_no_code_that_nothing_raises():
    """The other direction: a code in a table that no code can raise is a dead entry (DRS-3001 is documented as reserved)."""
    for rel, heading in (("docs/guides/API_REFERENCE.md", "## Error code table"), ("docs/guides/OPERATIONS_GUIDE.md", "## Error codes")):
        listed = _first_column_codes(_section(_read(rel), heading))
        dead = listed - _raised_anywhere() - _server_codes() - {"DRS-3001"} - {c for c in listed if _in_rachana(c)}
        assert not dead, f"{rel} lists codes nothing raises: {sorted(dead)}"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
