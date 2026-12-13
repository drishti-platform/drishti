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

"""No silent catch in the console's own scripts: a promise whose failure is swallowed (`.catch(function () {})`, `.catch(() => {})`) hid a 3D surface that
never drew. Each one says its reason on the same line, as `silent: <why nothing needs to be shown>` (a body that holds a comment is a justified one already); any other failure is shown in words."""
import re

from conftest import CONSOLE

SILENT = re.compile(r"\.catch\(\s*(?:function\s*\(\s*\w*\s*\)\s*\{\s*\}|\(\s*\w*\s*\)\s*=>\s*(?:undefined|null|\{\s*\}))\s*(?:/\*[^*]*\*/\s*)?\)")


def test_no_catch_swallows_a_failure_without_saying_why():
    bad = []
    for f in sorted((CONSOLE / "web" / "static" / "js").glob("*.js")):
        for n, line in enumerate(f.read_text(encoding="utf-8").splitlines(), 1):
            if SILENT.search(line) and "silent:" not in line:
                bad.append(f"{f.name}:{n}: {line.strip()[:110]}")
    assert not bad, "a catch that shows and says nothing needs `silent: <reason>` on its line, or a message:\n" + "\n".join(bad)


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
