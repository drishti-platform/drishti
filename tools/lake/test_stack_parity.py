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
"""stack_parity's own comparisons: checksums by sorted rows, answers by bits, drill-down choice, the owner's ports."""
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import stack_parity as sp  # noqa: E402


class StackParityTest(unittest.TestCase):
    def test_a_day_is_the_same_in_any_row_order_and_different_in_any_value(self):
        self.assertEqual(sp.day_digest(['{"a":1}', '{"b":2}']), sp.day_digest(['{"b":2}', '{"a":1}']))
        self.assertNotEqual(sp.day_digest(['{"a":1}']), sp.day_digest(['{"a":2}']))
        self.assertEqual(sp.day_digest(['{"a":1}'])[0], 1)

    def test_the_first_difference_names_table_date_and_rows(self):
        a = {"t": {"2026-12-01": (2, "aa" * 32), "2026-12-02": (2, "bb" * 32)}}
        b = {"t": {"2026-12-01": (2, "aa" * 32), "2026-12-02": (3, "cc" * 32)}}
        self.assertIsNone(sp.first_difference(a, a))
        self.assertIn("t 2026-12-02: 2 rows", sp.first_difference(a, b))
        self.assertIn("table u is only in the second", sp.first_difference(a, {**a, "u": {}}))
        self.assertEqual(sp.table_digest(a["t"]), sp.table_digest(dict(reversed(list(a["t"].items())))))

    def test_floats_are_compared_by_their_bits(self):
        self.assertIsNone(sp.first_bit_difference({"var": 1.5, "n": 3}, {"var": 1.5, "n": 3}))
        d = sp.first_bit_difference({"var": 0.1 + 0.2}, {"var": 0.3}, "x")
        self.assertTrue(d.startswith("x.var: 0.30000000000000004"), d)             # the last ulp is a difference: no tolerance
        self.assertIsNotNone(sp.first_bit_difference({"v": 0.0}, {"v": -0.0}))
        self.assertIsNotNone(sp.first_bit_difference({"v": [1.0, 2.0]}, {"v": [1.0]}))
        self.assertIsNone(sp.first_bit_difference({"v": 2}, {"v": 2.0}))              # a whole number is the same number
        self.assertIn("only in the first", sp.first_bit_difference({"a": 1, "b": 2}, {"a": 1}))

    def test_what_differs_by_run_is_left_out_and_nothing_else(self):
        got = sp.strip({"var": 1.25, "elapsedMs": 31, "provenance": {"tier": "MAPPED", "trades": 10, "path": "/x"}, "rows": [{"id": "a", "ms": 3, "v": 2.5}]})
        self.assertEqual(got, {"var": 1.25, "provenance": {"trades": 10}, "rows": [{"id": "a", "v": 2.5}]})

    def test_the_three_drill_downs_are_the_first_non_root_nodes_in_id_order(self):
        tree = {"nodes": [{"id": "BANK", "parent": None}, {"id": "DESK:RATES", "parent": "BANK"}, {"id": "DESK:FX", "parent": "BANK"},
                          {"id": "DESK:COMM", "parent": "BANK"}, {"id": "DESK:EQ", "parent": "BANK"}]}
        self.assertEqual(sp.drill_downs(tree), ["DESK:COMM", "DESK:EQ", "DESK:FX"])
        self.assertEqual(sp.drill_downs({"nodes": [{"id": "BANK"}, {"id": "A"}]}), ["A"])

    def test_the_owners_ports_are_refused(self):
        for port in (18480, 18791, 18792, 17480, 8765):
            with self.assertRaises(SystemExit):
                sp.check_port(port)
        sp.check_port(18770)


if __name__ == "__main__":
    unittest.main()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
