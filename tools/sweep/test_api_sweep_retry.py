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

"""tools/sweep/api_sweep.py: a GET that timed out under load is asked once more and judged on the second answer (no server, no browser)."""
from __future__ import annotations

import importlib.util
import unittest
from pathlib import Path
from unittest import mock

SPEC = importlib.util.spec_from_file_location("api_sweep_under_test", Path(__file__).resolve().parent / "api_sweep.py")
S = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(S)


class Fake:
    def __init__(self, *answers):
        self.answers, self.calls = list(answers), 0

    def call(self, path):
        self.calls += 1
        return self.answers.pop(0)


def ans(status, body, secs):
    return {"status": status, "ctype": "application/json", "body": body.encode(), "secs": secs, "cut": False}


ENTRY = {"side": "server", "path": "/api/v1/homes/facts", "params": {}, "source": "t"}


class Resolve:
    def fill(self, path):
        return path, True, False

    def query(self, k):
        return ""


class TokenNever(unittest.TestCase):
    """The sweep calls with a token: the routes no token may call answer 403, which is their clean refusal. Read from the server's list."""

    def judged(self, path):
        entry = {"side": "server", "path": path, "params": {}, "source": "t"}
        refusal = '{"status":403,"code":"DRS-5002","detail":"API tokens may not call this endpoint"}'
        return S.check(Fake(ans(403, refusal, 0.1)), entry, Resolve())["result"]

    def test_a_listed_route_is_refused_and_any_other_route_answering_so_fails(self):
        self.assertEqual(self.judged("/api/v1/genui/reads"), "refused")
        self.assertEqual(self.judged("/api/v1/genui/runs/{id}"), "refused")
        self.assertEqual(self.judged("/api/v1/homes/facts"), "FAIL")


class TimeoutRetry(unittest.TestCase):
    def run_check(self, *answers):
        t = Fake(*answers)
        with mock.patch.object(S.time, "sleep"):
            return S.check(t, ENTRY, Resolve()), t

    def test_a_timeout_then_a_good_answer_passes_and_says_so(self):
        row, t = self.run_check(ans(0, "TimeoutError: timed out", 15.0), ans(200, '{"a":1}', 1.2))
        self.assertEqual((row["result"], t.calls), ("pass", 2))
        self.assertIn("first ask timed out after 15 s", row["message"])
        self.assertIn("first ask timed out", row["retried"])

    def test_two_timeouts_fail(self):
        row, t = self.run_check(ans(0, "TimeoutError: timed out", 15.0), ans(0, "TimeoutError: timed out", 15.0))
        self.assertEqual((row["result"], t.calls), ("FAIL", 2))

    def test_the_second_answer_is_still_held_to_the_budget(self):
        row, _ = self.run_check(ans(0, "TimeoutError: timed out", 15.0), ans(200, '{"a":1}', S.BUDGET + 3))
        self.assertEqual(row["result"], "FAIL")
        self.assertIn("slow", row["message"])

    def test_a_refused_connection_is_not_retried(self):
        row, t = self.run_check(ans(0, "URLError: <urlopen error [Errno 111] Connection refused>", 0.0))
        self.assertEqual((row["result"], t.calls), ("FAIL", 1))


class BiNotInstalled(unittest.TestCase):
    """The console wraps the server's Spring 404 inside its own JSON (the quotes arrive escaped): still "not served" under /api/v1/bi."""

    def test_an_escaped_bare_404_under_the_bi_prefix_is_not_served(self):
        body = '{"code":"HTTP-404","detail":"{\\"timestamp\\":\\"2026-12-11T05:43:53.862+00:00\\",\\"status\\":404,\\"error\\":\\"Not Found\\",\\"path\\":\\"/api/v1/bi/python/runtime\\"}"}'
        t = Fake(ans(404, body, 0.1))
        row = S.check(t, {"side": "console", "path": "/bi/python/status", "params": {}, "source": "t"}, Resolve())
        self.assertEqual(row["result"], "not served")


if __name__ == "__main__":
    unittest.main()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
