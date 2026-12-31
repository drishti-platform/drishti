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

"""The API sweep as a drill step (tools/sweep/api_sweep.py; TEST_HARNESS.md, "The API sweep"): every GET endpoint of the server and of the console,
called with real values of the saved test data, on a server of its own over the full demo lake the command sweep reads (built once and cached;
owner 2026-11-15: never the page walk's thin lake); any FAIL fails the drill. HTTP only, eight calls at a time. The report (Markdown and JSONL) is kept in DRISHTI_SWEEP_OUT (the drill's logs folder), else in the test's own scratch folder (never
under data/: the drill's re-run sets no DRISHTI_SWEEP_OUT, drill of 2026-11-15).

DRISHTI_PAGEWALK_BASE=<console URL> with DRISHTI_SWEEP_SERVER=<server URL> sweeps a stack that is already running; DRISHTI_SWEEP_ADMIN /
_ADMIN_PASSWORD sign in to its console. The drill's stack is open (no sign-in), so it runs as its one user."""
import importlib.util
import os
from pathlib import Path

import pytest

from test_command_sweep_browser import ADMIN, ADMIN_PASSWORD, SWEEP_ENV, SWEEP_HEAP, SWEEP_PACKS, sweep_lake
from test_page_walk_browser import _packs_ready
from var_stack import var_server

pytestmark = [pytest.mark.needs_jar, pytest.mark.needs_dmod]

SWEEP = Path(__file__).resolve().parents[2] / "tools" / "sweep" / "api_sweep.py"


@pytest.fixture(scope="module")
def stack(tmp_path_factory):
    """A server and console with sign-in on over the full demo lake, swept as the administrator (the sweep makes itself a one-day personal
    token through the console, as documented): an open server has no person, so the personal endpoints (/auth/me, /me/token, sessions)
    could not answer as they do in production. DRISHTI_PAGEWALK_BASE: one already running."""
    if os.environ.get("DRISHTI_PAGEWALK_BASE"):
        yield os.environ["DRISHTI_PAGEWALK_BASE"].rstrip("/")
        return
    from wb_live import TOKEN_SECRET
    for st in var_server(tmp_path_factory, sweep_lake(tmp_path_factory), auth=True, heap=SWEEP_HEAP, DRISHTI_SECURITY_ENABLED="true",
                         DRISHTI_TOKEN_SECRET=TOKEN_SECRET, DRISHTI_DATALOAD_ENABLED="true",
                         DRISHTI_DATALOAD_DIR=str(tmp_path_factory.mktemp("api-sweep-dataload")), DRISHTI_PACKS=SWEEP_PACKS,
                         DRISHTI_LENSES="world,market,markets", **SWEEP_ENV):
        _packs_ready(st.server, SWEEP_PACKS.split(","), token_secret=TOKEN_SECRET)
        yield st


def test_every_get_endpoint_answers_clean(stack, capsys, tmp_path_factory):
    spec = importlib.util.spec_from_file_location("api_sweep", SWEEP)
    sweep = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(sweep)
    server = os.environ.get("DRISHTI_SWEEP_SERVER") or getattr(stack, "server", "")
    assert server, "no server URL: the fixture has none and DRISHTI_SWEEP_SERVER is not set"
    args = ["--console", str(stack), "--server", str(server), "--out", os.environ.get("DRISHTI_SWEEP_OUT") or str(tmp_path_factory.mktemp("api-sweep-out"))]
    base = bool(os.environ.get("DRISHTI_PAGEWALK_BASE"))       # a stack of one's own: its credentials from the environment, if any
    for flag, env, default in (("--admin", "ADMIN", ADMIN), ("--admin-password", "ADMIN_PASSWORD", ADMIN_PASSWORD)):
        value = os.environ.get("DRISHTI_SWEEP_" + env) or ("" if base else default)
        if value:
            args += [flag, value]
    code = sweep.main(args)
    out = capsys.readouterr().out
    print(out)
    assert code == 0, out


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
