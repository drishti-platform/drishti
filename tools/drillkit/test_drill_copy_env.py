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
"""A drill copy has no .git: the lake hash (DRISHTI_LAKE_HASH) must survive testenv's scrub, and a dry run must stay out of the live drill's folder."""
from __future__ import annotations

import os
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


class DrillCopyEnv(unittest.TestCase):
    @unittest.skipUnless(sys.platform.startswith("linux"), "bash")
    def test_dry_run_writes_only_to_its_own_folder(self) -> None:
        with tempfile.TemporaryDirectory(prefix="drill-dry-test-") as t:
            live = Path(t) / "data" / "drill"
            live.mkdir(parents=True)
            (live / "part-E-java.log").write_text("live")
            env = {**os.environ, "ADMIT_LOGS": str(live), "TMPDIR": t}   # the live drill's variable inherited, as it was on 12-02
            r = subprocess.run(["bash", str(ROOT / "tools/drillkit/admission.sh"), "--dry", "--scale", "100000", "--parts", "E-java", "--ignore-load"],
                               cwd=ROOT, env=env, capture_output=True, text=True, timeout=120)
            self.assertEqual((live / "part-E-java.log").read_text(), "live", r.stdout + r.stderr)
            self.assertEqual(sorted(p.name for p in live.iterdir()), ["part-E-java.log"])


if __name__ == "__main__":
    unittest.main()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
