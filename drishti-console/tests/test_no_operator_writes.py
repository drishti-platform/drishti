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

"""The operator-files guard, console side (owner rule of 2026-11-14): the console's server modules (``core/``, ``routes/``) never write, move or
delete a file under the operator's roots (the site's configuration folder, its connectors, packs, modules, BI and tables folders, the
``application.local.yaml``). What the console keeps lives under its data folder or its temp folder. ``BASELINE`` only shrinks: an entry that no
longer breaks the rule fails the test until it is removed."""
import re
from pathlib import Path

CONSOLE = Path(__file__).resolve().parents[1]

# a file still written under an operator root, and why
BASELINE: set[str] = set()

WRITES = re.compile(r"\.write_text\(|\.write_bytes\(|shutil\.(move|copy|copyfile|copytree|rmtree)\(|os\.(remove|unlink|rename|replace)\(|\.unlink\(|\.rename\(|"
                    r"open\([^)]*[\"'][wax]b?[\"']")
OPERATOR_ROOT = re.compile(r"application\.local|DRISHTI_SITE_DIR|DRISHTI_CONFIG_DIR|drishti\.site\.dir|drishti\.config\.dir|connectors_dir|packs_dir|site_dir")
SKIP = ("web/static/vendor/", "/schemakit/")      # vendored libraries; the pack designer's build (its own workspace under the console's temp folder)


def _offenders() -> set[str]:
    out = set()
    for folder in ("core", "routes", "plugins"):
        for f in sorted((CONSOLE / folder).rglob("*.py")):
            rel = f.relative_to(CONSOLE).as_posix()
            if any(s in rel for s in SKIP):
                continue
            text = f.read_text(encoding="utf-8")
            if WRITES.search(text) and OPERATOR_ROOT.search(text):
                out.add(rel)
    return out


def test_no_console_module_writes_under_the_operators_roots():
    bad = _offenders() - BASELINE
    assert not bad, f"console modules that write files and name an operator root (write Drishti's own copy under the data folder): {sorted(bad)}"


def test_the_baseline_only_shrinks():
    stale = BASELINE - _offenders()
    assert not stale, f"baseline entries that no longer break the rule: remove them: {sorted(stale)}"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
