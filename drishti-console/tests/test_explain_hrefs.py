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

"""Guard: every href an Explain payload carries (its links and workbook items) answers through the console: 200, or 303 to the login when
signed out. A 404 fails the test: a retired route (``/api/var/...`` without ``/m/<module>``) is the class this catches. The payloads are the
shapes the one Explain serves (the pivot stand-in's, a risk-number one and a trade one with the module's links), the module hosted without a server."""
from __future__ import annotations

import asyncio
import json

import pytest

from module_api_fake import Calls, Upstream, host, module_folder
from pivot_screen_backend import PivotBackend

# one neutral module serves every link the payloads carry (the pivot stand-in's in pivot_screen_backend.py names the same path)
EXAMPLE = """format: 2
title: Example
routes:
  - {id: home, path: /, page: home.html, title: Example}
api:
  prefix: example
  proxy:
    - GET /risk/explain.xlsx
    - GET /risk/explain/workbook.xlsx
"""

MODULE_LINKS = [
    {"label": "Why it moved: every state and step as an Excel formula (.xlsx)", "href": "/m/example/api/risk/explain.xlsx?scope=BANK"},
    {"label": "The number as a live-formula workbook", "href": "/m/example/api/risk/explain/workbook.xlsx?scope=BANK&measure=var"},
]


def _payloads() -> list[dict]:
    pivot = asyncio.run(PivotBackend().explain_number("GET", "", None, kind="pivot"))
    var = {"kind": "var", "measure": "var", "workbook": {"links": MODULE_LINKS}, "links": MODULE_LINKS[:1]}
    trade = {"kind": "trade", "measure": "notional", "workbook": {"links": MODULE_LINKS[1:]}}
    return [pivot, var, trade]


def _hrefs(node) -> list[str]:
    """Every ``href`` anywhere in a payload (links, workbook items, notes)."""
    if isinstance(node, dict):
        return [v for k, v in node.items() if k == "href" and isinstance(v, str)] + [h for v in node.values() for h in _hrefs(v)]
    if isinstance(node, list):
        return [h for v in node for h in _hrefs(v)]
    return []


def _answers(client, href: str) -> int:
    r = client.get(href, follow_redirects=False)
    if r.status_code == 303:
        assert "login" in r.headers["location"], (href, r.headers["location"])
    return r.status_code


@pytest.mark.parametrize("payload", _payloads(), ids=lambda p: p["kind"])
def test_every_explain_and_workbook_href_answers(client, backend, monkeypatch, tmp_path, payload):
    host(client.app, monkeypatch, tmp_path, module_folder(tmp_path, "example", EXAMPLE))
    Calls(backend, monkeypatch, answer=lambda m, p: Upstream(b"PK", media="application/octet-stream"))
    hrefs = _hrefs(payload)
    assert hrefs, "the payload carries no link to check"
    bad = {h: s for h in hrefs if (s := _answers(client, h)) not in (200, 303)}
    assert not bad, f"hrefs that do not answer (a retired route?): {json.dumps(bad)}"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
