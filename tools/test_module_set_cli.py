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

"""`drishti.py module add|remove|status|list --available` (MM08): each reaches its path of the admin-modules/2 API with the body it needs, a
reason is required (usage error, no call), a file is sent by its absolute path and an id by its id, a proposal is told in words, and the
server's refusal (no runtime behind it yet) reaches the person as the server said it."""
from __future__ import annotations

import argparse
import contextlib
import importlib.util
import io
import os
import sys
import unittest
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
SPEC = importlib.util.spec_from_file_location("modulecli", HERE / "modulecli.py")
M = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(M)


class CliError(Exception):
    def __init__(self, msg, code=1):
        super().__init__(msg)
        self.code = code


class Api:
    calls: list = []
    answer: dict = {}
    refuse: str | None = None

    @classmethod
    def from_args(cls, a):
        return cls()

    def json(self, method, path, body=None):
        Api.calls.append((method, path, body))
        if Api.refuse:
            raise CliError(Api.refuse)
        return Api.answer


class Cli:
    Api = Api
    CliError = CliError

    @staticmethod
    def say_json(o):
        import json
        print(json.dumps(o))


def parser():
    ap = argparse.ArgumentParser()
    srv = argparse.ArgumentParser(add_help=False)
    srv.add_argument("--json", action="store_true")
    sub = ap.add_subparsers(dest="cmd")

    def add(sub_, name, func, help_, parents=(), epilog=None):
        p = sub_.add_parser(name, parents=list(parents))
        p.set_defaults(func=func)
        return p

    M.register(Cli, sub, add, srv, srv)
    return ap


def run(*argv):
    a = parser().parse_args(argv)
    out = io.StringIO()
    with contextlib.redirect_stdout(out):
        rc = a.func(a, [])
    return rc, out.getvalue()


class ModuleSetCli(unittest.TestCase):
    def setUp(self):
        Api.calls, Api.answer, Api.refuse = [], {}, None

    def test_add_by_id_posts_the_id_the_reason_and_the_entitlement(self):
        Api.answer = {"action": "add", "module": "acme", "mode": "applied", "state": "active", "message": "acme is added"}
        rc, out = run("add", "acme", "--reason", "the desk opens", "--entitle", "risk,ops", "--go-without", "drishti-c")
        self.assertEqual(0, rc)
        self.assertEqual([("POST", "/api/v1/admin/modules/add", {"reason": "the desk opens", "module": "acme", "entitle": "risk,ops",
                                                                 "goWithout": ["drishti-c"]})], Api.calls)
        self.assertIn("add acme: active; acme is added", out)

    def test_add_a_file_sends_its_absolute_path_never_its_bytes(self):
        f = Path(tempfile.gettempdir()) / "mm08-cli-test.dmod"
        f.write_bytes(b"x")
        try:
            Api.answer = {"action": "add", "module": "x", "mode": "applied", "state": "staged"}
            run("add", str(f), "--reason", "new build")
        finally:
            f.unlink()
        self.assertEqual({"reason": "new build", "file": str(f.resolve())}, Api.calls[0][2])

    def test_a_missing_file_is_a_usage_error_and_no_call_is_made(self):
        with self.assertRaises(CliError) as e:
            run("add", "/nowhere/none.dmod", "--reason", "x")
        self.assertEqual(2, e.exception.code)
        self.assertEqual([], Api.calls)

    def test_a_reason_is_required_before_any_call(self):
        for argv in (("add", "acme"), ("remove", "acme"), ("add", "acme", "--reason", "  ")):
            with self.assertRaises(CliError) as e:
                run(*argv)
            self.assertEqual(2, e.exception.code)
            self.assertIn("needs a reason", str(e.exception))
        self.assertEqual([], Api.calls)

    def test_a_proposal_is_told_as_waiting_for_a_second_administrator(self):
        Api.answer = {"action": "remove", "module": "acme", "mode": "proposed", "state": "pending", "proposal": {"id": "mod-1a2b"}}
        rc, out = run("remove", "acme", "--reason", "closed")
        self.assertEqual(("POST", "/api/v1/admin/modules/remove", {"module": "acme", "reason": "closed"}), Api.calls[0])
        self.assertIn("proposed (mod-1a2b)", out)
        self.assertIn("approvals approve module mod-1a2b", out)

    def test_the_server_refusing_is_not_turned_into_success(self):
        Api.refuse = "the server said 503 DRS-1032: adding a module while the server runs is not available on this server (it has no module set service: no override store or no module node)"
        with self.assertRaises(CliError) as e:
            run("add", "acme", "--reason", "x")
        self.assertIn("not available on this server (it has no module set service: no override store or no module node)", str(e.exception))

    def test_a_cluster_refusal_is_printed_in_the_servers_words(self):
        Api.refuse = ("the server said 409 DRS-1033: adding a module is refused while the server runs: this server is one of 3 in a cluster, "
                      "and a module is not added or removed on a cluster while it runs: adding or removing a module on all nodes at once comes in a later release")
        for argv in (("add", "acme", "--reason", "x"), ("remove", "acme", "--reason", "x")):
            with self.assertRaises(CliError) as e:
                run(*argv)
            self.assertIn("DRS-1033", str(e.exception))
            self.assertIn("comes in a later release", str(e.exception))

    def test_status_asks_for_one_module_and_prints_a_node_column_each(self):
        Api.answer = {"nodes": [{"id": "a"}, {"id": "b"}], "install": {"runtime": {"says": "not available on this server (it has no module set service: no override store or no module node)"}},
                      "modules": [{"id": "acme", "version": "1.0", "on": True, "cells": [{"node": "a", "state": "loaded"}, {"node": "b", "state": "absent"}]}],
                      "problems": [], "pending": [{"id": "mod-1", "action": "add", "module": "esg", "proposedBy": "ana", "reason": "why"}]}
        rc, out = run("status", "acme")
        self.assertEqual(("GET", "/api/v1/admin/modules/status?module=acme", None), Api.calls[0])
        self.assertIn("acme", out)
        self.assertIn("loaded", out)
        self.assertIn("absent", out)
        self.assertIn("waiting for a second administrator: add esg (mod-1)", out)

    def test_list_available_asks_the_server_and_lists_what_the_set_does_not_name(self):
        Api.answer = {"folders": ["/opt/modules"], "available": [{"id": "esg", "version": "1.0.0", "bytes": 1234, "short": "abcd1234", "requires": ["climate"],
                                                                    "fileName": "esg-1.0.0.dmod"},
                                                                   {"id": None, "fileName": "x.dmod", "problem": "it has no module.yaml"}]}
        rc, out = run("list", "--available")
        self.assertEqual(("GET", "/api/v1/admin/modules/available", None), Api.calls[0])
        self.assertIn("2 package(s) available", out)
        self.assertIn("esg", out)
        self.assertIn("cannot be added: x.dmod: it has no module.yaml", out)


if __name__ == "__main__":
    unittest.main()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
