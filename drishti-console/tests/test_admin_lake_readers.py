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
"""Admin > Lake table, "Read by": a connector of any store (a postgres-format one, a ``plugin: lake`` one) is listed like a Delta one.

    python3 -m pytest drishti-console/tests/test_admin_lake_readers.py -q
"""
import asyncio
import sys
from pathlib import Path
from types import SimpleNamespace

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from routes import lake_routes  # noqa: E402

TABLE = {"lake": "main", "name": "trade", "kind": "trade", "domain": "trading", "folder": "trade"}
CONNECTORS = {"pg-store": ("postgres", {"lake": "main"}), "lake-store": ("lake", {"lake": "main"}), "delta-store": ("delta", {"domain": "trading"}),
              "kafka-in": ("kafka", {"lake": "main"})}


def readers():
    async def admin(method, path, me, *a, **k):
        if path == "/connectors":
            return {"connectors": [{"name": n, "plugin": p, "state": "running", "health": "ok"} for n, (p, _) in CONNECTORS.items()]}
        name = path.rsplit("/", 1)[-1]
        return {"settings": CONNECTORS[name][1], "kinds": ["trade"]}
    request = SimpleNamespace(app=SimpleNamespace(state=SimpleNamespace(backend=SimpleNamespace(admin=admin))))
    return asyncio.run(lake_routes._readers(request, None, TABLE))


def test_a_postgres_format_and_a_plugin_lake_connector_appear_under_read_by():
    names = sorted(r["name"] for r in readers())
    assert names == ["delta-store", "lake-store", "pg-store"], names        # a kafka connector is no reader of the table


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
