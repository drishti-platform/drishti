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

"""The stalled-part flag of the drill's admission loop (tools/drillkit/drill_stall.py): flags after 20 quiet minutes, names the part, kills nothing."""
from __future__ import annotations

import json
import os
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import drill_stall as S  # noqa: E402

NOW = 1_000_000.0


def touch(p: Path, t: float, text: str = "x") -> None:
    p.write_text(text, encoding="utf-8")
    os.utime(p, (t, t))


class Stalled(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.logs = Path(self.tmp.name)
        self.state = self.logs / "stall.json"

    def check(self, part="E-console", now=NOW, minutes=20):
        return S.check(self.logs, self.state, part, minutes, now)

    def test_quiet_for_twenty_minutes_is_flagged_once_naming_the_part(self):
        touch(self.logs / "part-E-console.log", NOW - 21 * 60)
        touch(self.logs / "console-E-console.txt", NOW - 25 * 60)
        self.assertEqual(self.check(), "stalled E-console 21")
        self.assertIsNone(self.check(now=NOW + 60))                        # raised once, not every minute

    def test_any_one_file_written_lately_is_not_a_stall(self):
        touch(self.logs / "part-E-console.log", NOW - 40 * 60)
        touch(self.logs / "console-E-console.txt", NOW - 5 * 60)
        self.assertIsNone(self.check())

    def test_the_journal_lines_of_the_part_count_and_other_parts_do_not(self):
        touch(self.logs / "part-N-java.log", NOW - 40 * 60)
        j = self.logs / "journal.jsonl"
        touch(j, NOW - 40 * 60, json.dumps({"lane": "N-java", "id": "a"}, separators=(",", ":")) + "\n")
        self.assertEqual(self.check("N-java"), "stalled N-java 40")
        touch(j, NOW - 1, j.read_text() + json.dumps({"lane": "other", "id": "b"}, separators=(",", ":")) + "\n")
        self.assertIsNone(self.check("N-java", now=NOW))                   # a line of another part is nothing to this one
        touch(j, NOW - 1, j.read_text() + json.dumps({"lane": "N-java", "id": "c"}, separators=(",", ":")) + "\n")
        self.assertEqual(self.check("N-java", now=NOW), "resumed N-java")

    def test_a_part_with_no_files_yet_is_flagged_only_by_time_not_at_once_it_has_nothing_to_report(self):
        self.assertEqual(self.check().split()[0], "stalled")               # never written at all: quiet for longer than any limit

    def test_the_main_writes_the_live_line_and_kills_nothing(self):
        touch(self.logs / "part-X-console.log", NOW - 30 * 60)
        live = self.logs / "live-failures.log"
        rc = S.main(["check", "--dir", str(self.logs), "--state", str(self.state), "--part", "X-console", "--live", str(live), "--now", str(NOW)])
        self.assertEqual(rc, 0)
        text = live.read_text()
        self.assertIn("STALLED X-console", text)
        self.assertIn("nothing was stopped", text)
        self.assertFalse(text.startswith("FAILED "))                       # the drill's failure count (grep '^FAILED ') is unchanged


if __name__ == "__main__":
    unittest.main()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
