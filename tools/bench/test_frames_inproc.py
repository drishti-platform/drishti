#!/usr/bin/env python3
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

"""tools/bench/frames_inproc.py without Polars: it refuses in words when the interpreter or the engines checkout is not named, when the interpreter has no
Polars, and when a query is not in the manifest; nothing is installed and no engine is started."""
import json
import os
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parent))
import frames_inproc as fi  # noqa: E402


class FramesInprocTest(unittest.TestCase):
    def run_main(self, argv, env):
        with mock.patch.dict(os.environ, env, clear=True), mock.patch("sys.stderr") as err:
            rc = fi.main(argv)
        return rc, "".join(c.args[0] for c in err.write.call_args_list)

    def test_it_refuses_without_an_interpreter_and_without_the_engines_checkout(self):
        rc, words = self.run_main(["--dir", "x"], {})
        self.assertEqual(rc, 2)
        self.assertIn("DRISHTI_PYTHON names no interpreter", words)
        rc, words = self.run_main(["--dir", "x"], {"DRISHTI_PYTHON": sys.executable})
        self.assertEqual(rc, 2)
        self.assertIn("DRISHTI_ENGINES_HOME must be the drishti-platform-engines checkout", words)

    def test_it_refuses_an_interpreter_without_polars_in_words(self):
        with tempfile.TemporaryDirectory() as d:
            sdk = Path(d) / "python" / "worker" / "src" / "drishti_engine_python"
            sdk.mkdir(parents=True)
            (sdk / "frame_cli.py").write_text("")
            with mock.patch.object(fi, "check_polars", return_value="the interpreter x has no polars or no pyarrow; point DRISHTI_PYTHON at one that has both"):
                rc, words = self.run_main(["--dir", d], {"DRISHTI_PYTHON": sys.executable, "DRISHTI_ENGINES_HOME": d})
        self.assertEqual(rc, 2)
        self.assertIn("has no polars or no pyarrow", words)

    def test_it_refuses_a_query_the_manifest_does_not_have(self):
        with tempfile.TemporaryDirectory() as d:
            sdk = Path(d) / "python" / "worker" / "src" / "drishti_engine_python"
            sdk.mkdir(parents=True)
            (sdk / "frame_cli.py").write_text("")
            (Path(d) / "manifest.json").write_text(json.dumps({"rows": 1, "queries": {"Q1": {"plan": "p", "sources": {}}}}))
            with mock.patch.object(fi, "check_polars", return_value=None):
                rc, words = self.run_main(["--dir", d, "--queries", "Q9"], {"DRISHTI_PYTHON": sys.executable, "DRISHTI_ENGINES_HOME": d})
        self.assertEqual(rc, 2)
        self.assertIn("query Q9 is not in", words)
        self.assertIn("Q1", words)


if __name__ == "__main__":
    unittest.main()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
