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


"""The data quality keys of a contract's rules (docs/guides/DATA_QUALITY.md, section 2): the schema takes name, on-fail, tolerance,
row-count and total; a shipped contract never holds (every shipped rule warns; a site holds in its own override).

    python3 -m unittest -q tools/test_contract_quality_rules.py
"""
from __future__ import annotations

import sys
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "tools"))
import contracts  # noqa: E402
import pytest


def _rules(*rules):
    return {"validation": list(rules)}


class QualityRules(unittest.TestCase):
    def _schema(self, *rules):
        return [p for p in contracts.schema_problems(_rules(*rules)) if p.startswith("validation")]

    def test_the_new_keys_and_words_are_valid(self):
        self.assertEqual(self._schema(
            {"rule": "required", "fields": ["CPTY"], "name": "cpty filled", "tolerance": 0.001},
            {"rule": "row-count", "against": "announced", "tolerance": 0.001},
            {"rule": "row-count", "against": "previous", "dates": 5, "band": "10%"},
            {"rule": "total", "field": "NOTIONAL", "by": "CCY", "kind": "position", "other-field": "AMOUNT", "tolerance": "0.5%"},
            {"rule": "range", "field": "NOTIONAL", "min": 0, "max": 1e12}), [])

    def test_on_fail_is_warn_or_hold(self):
        self.assertTrue(self._schema({"rule": "required", "fields": ["X"], "on-fail": "stop"}))
        self.assertTrue(self._schema({"rule": "total"}))

    def test_a_shipped_contract_never_holds(self):
        self.assertEqual(contracts.shipped_rule_problems(_rules({"rule": "required", "fields": ["X"]})), [])
        probs = contracts.shipped_rule_problems(_rules({"rule": "required", "fields": ["X"]}, {"rule": "unique", "key": ["ID"], "per": "business_date", "on-fail": "hold"}))
        self.assertEqual(len(probs), 1)
        self.assertIn("validation/1", probs[0])

    @pytest.mark.needs_jar
    def test_no_shipped_contract_holds(self):
        held = [f"{f}: {p}" for _, f, c in contracts.contracts(contracts.PACKS) if c for p in contracts.shipped_rule_problems(c)]
        self.assertEqual(held, [])


if __name__ == "__main__":
    unittest.main()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
