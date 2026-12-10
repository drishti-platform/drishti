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

"""tools/bench/synthlake.py, small: two kinds, two days, a few hundred records into a temporary lake, every table it makes there."""
import os
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import synthlake  # noqa: E402


class SynthLakeTest(unittest.TestCase):
    def test_the_records_are_stable_and_amended_along_the_days(self):
        days = ["2026-10-15", "2026-10-16"]
        a = synthlake.record("alpha", 0, 5, 0, days[0], 50, days)
        b = synthlake.record("alpha", 0, 5, 1, days[1], 50, days)
        self.assertEqual(a["RECORD_ID"], b["RECORD_ID"])
        self.assertEqual(a["GROUP_ID"], b["GROUP_ID"])
        self.assertTrue(all(isinstance(v, (str, int, float)) for v in a.values()))
        self.assertGreaterEqual(b["VERSION"], a["VERSION"])

    def test_a_small_lake_is_generated_and_loaded_day_by_day(self):
        with tempfile.TemporaryDirectory() as d:
            lake, tmp = Path(d) / "delta", Path(d) / "tmp"
            was = os.environ.get("DRISHTI_CONNECTORS_DIR")
            os.environ["DRISHTI_CONNECTORS_DIR"] = str(Path(d) / "connectors")
            self.addCleanup(os.environ.pop, "DRISHTI_CONNECTORS_DIR") if was is None else self.addCleanup(os.environ.__setitem__, "DRISHTI_CONNECTORS_DIR", was)
            code = synthlake.main(["--lake", str(lake), "--tmp", str(tmp), "--days", "2", "--min", "200", "--max", "300",
                                   "--kinds", "alpha,beta", "--groups", "50", "--parallel"])
            self.assertEqual(code, 0)
            from deltalake import DeltaTable
            alpha = DeltaTable(str(lake / synthlake.DOMAIN / "record-alpha")).to_pyarrow_table()
            self.assertGreaterEqual(alpha.num_rows, 400)
            self.assertEqual(sorted(str(x) for x in set(alpha.column("business_date").to_pylist())), ["2026-10-15", "2026-10-16"])
            self.assertTrue((lake / synthlake.DOMAIN / "group" / "_delta_log").is_dir())
            self.assertEqual(list(tmp.glob("*.jsonl")), [])


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
