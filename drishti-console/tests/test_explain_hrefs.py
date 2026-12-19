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
shapes the one Explain serves (the pivot stand-in's, a VaR one and a trade one with the module's links), the module hosted without a server."""
from __future__ import annotations

import asyncio
import json

import pytest

from module_api_fake import Calls, Upstream, host, module_folder
from pivot_screen_backend import PivotBackend

BANKING = """format: 2
title: Banking
routes:
  - {id: home, path: /, page: home.html, title: Banking}
api:
  prefix: banking
  proxy:
    - GET /var/explain.xlsx
    - GET /var/explain/workbook.xlsx
"""

VAR_LINKS = [
    {"label": "Why it moved: every state and step as an Excel formula (.xlsx)", "href": "/m/banking/api/var/explain.xlsx?scope=BANK"},
    {"label": "The number as a live-formula workbook", "href": "/m/banking/api/var/explain/workbook.xlsx?scope=BANK&measure=var"},
]


def _payloads() -> list[dict]:
    pivot = asyncio.run(PivotBackend().explain_number("GET", "", None, kind="pivot"))
    var = {"kind": "var", "measure": "var", "workbook": {"links": VAR_LINKS}, "links": VAR_LINKS[:1]}
    trade = {"kind": "trade", "measure": "notional", "workbook": {"links": VAR_LINKS[1:]}}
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
    host(client.app, monkeypatch, tmp_path, module_folder(tmp_path, "banking", BANKING))
    Calls(backend, monkeypatch, answer=lambda m, p: Upstream(b"PK", media="application/octet-stream"))
    hrefs = _hrefs(payload)
    assert hrefs, "the payload carries no link to check"
    bad = {h: s for h in hrefs if (s := _answers(client, h)) not in (200, 303)}
    assert not bad, f"hrefs that do not answer (a retired route?): {json.dumps(bad)}"
