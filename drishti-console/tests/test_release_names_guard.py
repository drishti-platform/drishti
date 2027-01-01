"""
Project Drishti · Any data. Any domain. One grammar.

Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
All rights reserved.

PROPRIETARY AND CONFIDENTIAL.

This file is the confidential and proprietary property of Ashutosh Sinha.
Unauthorised copying, use, modification, distribution or disclosure of this
file, via any medium, is strictly prohibited except with the express prior
written permission of the copyright holder.

See the LICENSE file in the root of this repository for the full terms.
"""
"""No release code of the project's own planning (i14, i9b ...) in a string of the server's sources: a message, a log line or a generated
document that names a future release takes it from the one place, ReleaseNames.OLD_FORMS_REMOVED_IN (pure file scan, no server)."""
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
RELEASE_NAMES = ROOT / "kernel/drishti-common/src/main/java/com/ash/drishtiplatform/framework/common/ReleaseNames.java"
# a string literal holding a release code: i5 .. i19, with an optional letter (i10a, i9b)
CODE_IN_STRING = re.compile(r'"[^"\n]*\bi(?:1[0-9]|[5-9])[a-f]?\b[^"\n]*"')
# the test kit's own tag for expected reds is a test marker, not a message
ALLOWED = {"testing/drishti-testkit/src/main/java/com/ash/drishtiplatform/framework/testkit/ExpectedRed.java"}


def test_no_release_code_in_a_string_of_the_server_sources():
    bad = []
    for p in sorted(ROOT.glob("**/src/main/java/**/*.java")):
        rel = p.relative_to(ROOT).as_posix()
        if rel in ALLOWED or "/target/" in rel or rel.startswith("data/"):     # data/ holds scratch copies (a drill's drop-in install), never sources
            continue
        for n, line in enumerate(p.read_text(encoding="utf-8").splitlines(), 1):
            if CODE_IN_STRING.search(line):
                bad.append(f"{rel}:{n}: {line.strip()[:120]}")
    assert not bad, "a release code in a string: name the release through ReleaseNames\n" + "\n".join(bad)


def test_the_old_forms_take_their_release_from_the_one_place():
    text = RELEASE_NAMES.read_text(encoding="utf-8")
    value = re.search(r'OLD_FORMS_REMOVED_IN = "([^"]+)"', text).group(1)
    assert not re.search(r"\bi\d", value), value
    aliases = (ROOT / "capabilities/drishti-cap-lake-access/src/main/java/com/ash/drishtiplatform/framework/server/hot/HotKeyAliases.java").read_text(encoding="utf-8")
    assert "REMOVED_IN = ReleaseNames.OLD_FORMS_REMOVED_IN;" in aliases
    python_part = (ROOT / "kernel/drishti-module-runtime/src/main/java/com/ash/drishtiplatform/framework/module/runtime/PythonPart.java").read_text(encoding="utf-8")
    assert python_part.count("ReleaseNames.OLD_FORMS_REMOVED_IN") >= 2
    config = (ROOT / "docs/admin/CONFIGURATION.md").read_text(encoding="utf-8")
    assert f"| {value} |" in config


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
