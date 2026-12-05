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

"""The role Homes' risk measures on a server with ``var.consumers.route`` (and the families) on the engine and the synthetic official history seeded
(docs/plans/I9A_ANALYSIS.md, section 6, T8; D1): each Home's tables (the KPIs, the desk limits, the backtest) answer with rows, no table refused.
Must pass on the engine path. The Homes' sutras are
the ones the shipped modules carry; the roles are those the owner's Homes ship (HOMES below)."""
import json
import urllib.error
import urllib.request

import pytest

from risk_engine_stack import engine_stack
from test_var_explorer_browser import _engine_ready

HOMES = ("risk-manager", "risk-officer", "quant", "trader")
TABLES = ("home_kpis", "home_desk_limits", "home_backtest")


@pytest.fixture(scope="module")
def stack(tmp_path_factory):
    yield from engine_stack(tmp_path_factory, DRISHTI_SYNTHETIC_HISTORY="true", **{"DRISHTI_HOMES_ROLES_*": ",".join(HOMES)})


def _get(base, path):
    try:
        with urllib.request.urlopen(base + path, timeout=180) as r:
            return r.status, json.loads(r.read())
    except urllib.error.HTTPError as e:
        return e.code, {"refused": e.read().decode()[:300]}


_SEEDED = []


def _seed(server):
    """The official record of the newest date, then the synthetic history behind it (once per server)."""
    if server in _SEEDED:
        return
    for path in ("/api/v1/risk/var/official", "/api/v1/risk/var/official/synthetic-history?days=259"):
        urllib.request.urlopen(urllib.request.Request(server + path, data=b"{}", method="POST", headers={"Content-Type": "application/json"}), timeout=600).read()
    _SEEDED.append(server)


@pytest.mark.parametrize("home", HOMES)
def test_every_homes_tables_have_rows_on_the_engine(stack, home):
    base = str(stack)
    _engine_ready(base)
    server = stack.server                       # the server's own API (the Homes are composed there), not the console's
    _seed(server)
    refused = []
    for table in TABLES:
        status, body = _get(server, f"/api/v1/homes/{home}/tables/{table}")
        if status != 200 or "refused" in body or not body.get("rows"):
            refused.append((table, status, str(body)[:100]))
    assert refused == []


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
