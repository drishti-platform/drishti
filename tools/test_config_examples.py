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
"""config/examples/*.yaml: a data file an example names (file: data/... or modules/...) exists in the repository.

    python3 -m unittest -q tools/test_config_examples.py
"""
from __future__ import annotations

import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
FILE = re.compile(r"\bfile:\s*((?:data|modules)/[^\s,}]+)")


class ExampleSources(unittest.TestCase):
    def test_every_file_an_example_names_exists(self):
        missing = []
        for example in sorted((ROOT / "config" / "examples").glob("*.yaml")):
            for line in example.read_text(encoding="utf-8").splitlines():
                if line.lstrip().startswith("#"):
                    continue
                for name in FILE.findall(line):
                    if not (ROOT / name).is_file():
                        missing.append(f"{example.name}: {name}")
        self.assertEqual([], missing)


if __name__ == "__main__":
    unittest.main()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
