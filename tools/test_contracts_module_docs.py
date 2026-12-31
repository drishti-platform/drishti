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

"""A module's contract pages are generated into the module's own docs folder: links relative to it, paths named from the module repository.

    python3 -m unittest -q tools/test_contracts_module_docs.py
"""
from __future__ import annotations

import re
import shutil
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "tools"))
import contracts  # noqa: E402
import pytest

PACK = ROOT / "modules" / "news_and_events" / "packs" / "gdelt-events"   # a small real pack as the fixture module's only pack


class ModuleDocs(unittest.TestCase):
    def setUp(self):
        self.tmp = Path(tempfile.mkdtemp(prefix="contracts-module-"))
        self.addCleanup(shutil.rmtree, self.tmp, True)
        self.repo = self.tmp / "repo"
        self.packs = self.repo / "modules" / "m" / "packs"
        shutil.copytree(PACK, self.packs / "gdelt-events")
        self.out = self.repo / "modules" / "m" / "docs" / "contracts" / "packs"

    @pytest.mark.needs_jar
    def test_pages_are_relative_to_the_module(self):
        rc = contracts.main(["docs", "--packs", str(self.packs), "--out", str(self.out), "--repo", str(self.repo)])
        self.assertEqual(rc, 0)
        self.assertEqual([p.name for p in self.out.glob("*.md")], ["gdelt-events.md"])   # no index: Drishti's own README lists every pack
        text = (self.out / "gdelt-events.md").read_text(encoding="utf-8")
        self.assertIn("[modules/m/packs/gdelt-events/README.md](../../../packs/gdelt-events/README.md)", text)
        self.assertNotIn(str(self.tmp), text)                    # no absolute path
        self.assertNotIn("](../README.md)", text)                # Drishti's README is another repository
        for target in re.findall(r"\]\(([^)#]+)\)", text):
            self.assertTrue((self.out / target).resolve().exists(), target)
        self.assertEqual(contracts.main(["docs", "--check", "--packs", str(self.packs), "--out", str(self.out), "--repo", str(self.repo)]), 0)

    def test_repo_rel(self):
        self.assertEqual(contracts._repo_rel(self.packs / "x", self.repo), "modules/m/packs/x")
        self.assertTrue(contracts._repo_rel(self.tmp / "elsewhere", self.repo).startswith("/"))


if __name__ == "__main__":
    unittest.main()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
