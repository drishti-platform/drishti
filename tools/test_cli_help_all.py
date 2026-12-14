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

"""Guard: the whole drishti.py parser builds and `--help` works on EVERY command, so an option registered twice
(argparse: "conflicting option string") by two merged lanes fails here and not on an operator's console."""
import argparse
import contextlib
import io
import pathlib
import sys
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import drishti as D  # noqa: E402


def _paths(parser, prefix=()):
    yield prefix
    for action in parser._actions:
        if isinstance(action, argparse._SubParsersAction):
            for name, sub in action.choices.items():
                yield from _paths(sub, prefix + (name,))


class EveryCommandHelp(unittest.TestCase):
    def test_help_of_every_command(self):
        parser = D.build_parser()
        paths = list(_paths(parser))
        self.assertGreater(len(paths), 50)
        for path in paths:
            with self.subTest(command=" ".join(path) or "(top)"):
                out = io.StringIO()
                with contextlib.redirect_stdout(out), self.assertRaises(SystemExit) as ex:
                    parser.parse_args([*path, "--help"])
                self.assertEqual(0, ex.exception.code)
                self.assertIn("usage:", out.getvalue())


if __name__ == "__main__":
    unittest.main()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
