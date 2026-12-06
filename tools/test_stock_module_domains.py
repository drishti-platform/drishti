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

"""The stock modules name only themselves as a domain (i9e M6): every ``domain:`` of a stock module's manifest (its own, its menus', its docs'
``domains``) and of its packs' ``pack.yaml`` is a stock module's id or ``core``. A domain feeds Help, the data map, the menus and GenUI's
visibility: one that names an application's module hides the stock content when that application is not installed."""
from __future__ import annotations

from pathlib import Path

import yaml

ROOT = Path(__file__).resolve().parents[1]
MODULES = sorted(p.parent for p in (ROOT / "modules").glob("*/module.yaml"))


def _domains(node, out: list[str]) -> list[str]:
    if isinstance(node, dict):
        for k, v in node.items():
            if k == "domain" and isinstance(v, str):
                out.append(v)
            elif k == "domains" and isinstance(v, list):
                out.extend(str(x) for x in v)
            else:
                _domains(v, out)
    elif isinstance(node, list):
        for x in node:
            _domains(x, out)
    return out


def test_every_stock_domain_is_a_stock_module_or_the_core():
    allowed = {m.name for m in MODULES} | {"core"}
    assert len(MODULES) >= 4, MODULES
    wrong = []
    for m in MODULES:
        files = [m / "module.yaml", *sorted(m.glob("packs/*/pack.yaml"))]
        for f in files:
            doc = yaml.safe_load(f.read_text(encoding="utf-8")) or {}
            found = _domains(doc, []) if f.name == "module.yaml" else [doc["domain"]] if isinstance(doc.get("domain"), str) else []
            wrong += [f"{f.relative_to(ROOT)}: domain {d!r}" for d in found if d not in allowed]
    assert not wrong, "a stock module names a domain that is no stock module:\n" + "\n".join(wrong)


def test_the_walk_finds_nested_domains():
    assert _domains({"domain": "a", "menus": [{"domain": "b"}], "docs": {"domains": ["c"]}}, []) == ["a", "b", "c"]


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
