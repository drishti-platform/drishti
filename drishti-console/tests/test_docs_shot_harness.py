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

"""The documentation pictures' harness stays in step with the test harness (i12 C16): a shot script starts the report stack through the class the
harness has (``OwnReportStack(tmp)``; ``ReportStack`` takes pytest's ``tmp_path_factory``), and the panel cards name style sheets that exist."""
import ast
import pathlib
import re
import sys
import unittest

HERE = pathlib.Path(__file__).resolve().parent          # drishti-console/tests: it checks the console's helpers and style sheets
ROOT = HERE.parents[1]
TOOLS = ROOT / "tools"
sys.path.insert(0, str(TOOLS / "docs"))
sys.path.insert(0, str(HERE))


def _stack_calls():
    """(file, line, class name, argument count, keywords) of every call of ReportStack / OwnReportStack in tools/ (the shot scripts and the benches)."""
    for f in sorted(TOOLS.rglob("*.py")):
        if f.name == pathlib.Path(__file__).name:
            continue
        for n in ast.walk(ast.parse(f.read_text(encoding="utf-8"))):
            if isinstance(n, ast.Call) and getattr(n.func, "attr", getattr(n.func, "id", "")) in ("ReportStack", "OwnReportStack"):
                yield f, n.lineno, n.func.attr, len(n.args), [k.arg for k in n.keywords]


class ShotHarness(unittest.TestCase):
    def test_a_tools_script_never_calls_the_pytest_stack(self):
        calls = list(_stack_calls())
        self.assertTrue(calls, "no shot script starts a report stack: the guard reads nothing")
        for f, line, cls, nargs, kws in calls:
            self.assertEqual("OwnReportStack", cls, f"{f.relative_to(ROOT)}:{line}: ReportStack takes pytest's tmp_path_factory; a script has no fixture: use OwnReportStack(tmp)")
            self.assertEqual((1, []), (nargs, kws), f"{f.relative_to(ROOT)}:{line}: OwnReportStack takes the scratch folder only")

    def test_the_stack_class_signature_matches_the_scripts(self):
        text = (ROOT / "drishti-console" / "tests" / "rupaka_report_stack.py").read_text(encoding="utf-8")
        own = re.search(r"class OwnReportStack:.*?def __init__\(self, ([^)]*)\)", text, re.S).group(1)
        self.assertEqual("tmp: Path", own)
        self.assertIn("def __init__(self, tmp_path_factory)", text)

    def test_the_panel_cards_name_style_sheets_that_exist(self):
        import shotlib
        base = ROOT / "vendor" / "drishti-elements" / shotlib.elements_url().rsplit("/", 1)[1]
        self.assertTrue((base / "css" / "drishti_tokens.css").is_file(), "the design tokens are the Elements tree's: the cards were unstyled without them")
        card = (TOOLS / "docs" / "shots" / "panels.py").read_text(encoding="utf-8")
        statics = re.findall(r'href="/static/css/([A-Za-z0-9_.-]+)"', card)
        self.assertTrue(statics)
        for name in statics:
            self.assertTrue((ROOT / "drishti-console" / "web" / "static" / "css" / name).is_file(), f"/static/css/{name} is not served")
        self.assertNotIn("/static/css/drishti_tokens.css", card)


if __name__ == "__main__":
    unittest.main()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
