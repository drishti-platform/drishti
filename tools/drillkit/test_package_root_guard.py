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

"""Guard (i10 wave 0): every Java package root and Maven groupId lives under com.ash.drishtiplatform.
Fails on any tracked text file that names com.ash.<x> (or com/ash/<x>, or the JVM descriptor Lcom/ash/<x>) where <x> is not drishtiplatform.
The one guard of this rule: every repository of the platform keeps its packages and groupIds under com.ash.drishtiplatform.
The Python side follows the same naming rule: distributed packages are prefixed drishti_<product>; packages internal to one application are not."""
import re
import subprocess
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
OLD = re.compile(r"(?<![A-Za-z0-9_])L?com(?:\\*\.|/)ash(?:\\*\.|/)(?!drishtiplatform(?![A-Za-z0-9_]))")
SELF = "tools/drillkit/test_package_root_guard.py"
# Files held to a release's exact bytes: the vendored Elements tree and the pinned Rachana and Elements documents (a released tag's text, checked
# byte for byte by tools/test_docs_generated.py; they name the packages and Maven paths of that release) and the previous release's identity
# schema (SchemaDiffTest compares it with the tag's text, comments included).
PINNED = ("vendor/drishti-elements/", "docs/products/", "kernel/drishti-identity/src/test/resources/db/previous-release/")


class PackageRootGuard(unittest.TestCase):
    def test_no_old_com_ash_root(self):
        files = subprocess.run(["git", "-C", str(ROOT), "ls-files", "-z"], capture_output=True, check=True).stdout.decode().split("\0")
        bad = []
        for f in filter(None, files):
            p = ROOT / f
            if f == SELF or f.startswith(PINNED) or not p.is_file() or p.is_symlink():
                continue
            b = p.read_bytes()
            if b"\0" in b[:8192] or b"com" not in b:
                continue
            for n, line in enumerate(b.decode("utf-8", "replace").splitlines(), 1):
                if OLD.search(line):
                    bad.append(f"{f}:{n}")
        self.assertEqual([], bad[:40], "old com.ash.* root found; use com.ash.drishtiplatform.<product>")


if __name__ == "__main__":
    unittest.main()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
