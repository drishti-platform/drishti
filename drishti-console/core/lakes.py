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
"""Admin → Data loads → Lakes: what the page shows of the server's lakes.

The console reads no lake folder. Every table's figures, its detail (business dates, columns, loads) and the lakes' run logs are the
server's answers (``GET /api/v1/admin/lakes/tables``, ``…/tables/detail``, ``…/runs``; docs/guides/API_REFERENCE.md): a table is found by
its symbolic name in its lake file, wherever it sits. A file is loaded into a table through the server's one way, the data inbox
(Admin → Data loads → Upload: ``POST /api/v1/admin/dataload/upload``), never into a lake folder by the console.

Lake maintenance is the server's too (``/api/v1/admin/lakes/maintenance``; routes/lake_maint_routes.py passes the calls on): nothing of it
runs on the console's machine.
"""
from __future__ import annotations

from pathlib import Path
from urllib.parse import urlencode

from core.backend import BackendError


class LakeError(Exception):
    def __init__(self, status: int, detail: str, code: str = "DRS-5001"):
        super().__init__(detail)
        self.status, self.detail, self.code = status, detail, code


def human_bytes(n: int | None) -> str:
    if not n:
        return "0 B"
    n = float(n)
    for unit in ("B", "KB", "MB", "GB"):
        if n < 1024 or unit == "GB":
            return f"{n:,.0f} {unit}" if unit == "B" else f"{n:,.1f} {unit}"
        n /= 1024
    return str(n)


def figure_of(t: dict) -> dict:
    """One table as the server answers it, in the shape the lake pages and maintenance read: ``table`` is ``<domain>/<folder>`` and
    ``root`` the folder above the domain, where the table sits on this server's disk (a table elsewhere has neither)."""
    out = dict(t)
    out["size"] = human_bytes(t.get("bytes"))
    loc = t.get("location") or ""
    if t.get("domain") and t.get("folder") and "://" not in loc:
        out["table"] = f"{t['domain']}/{t['folder']}"
        out["path"] = loc
        out["root"] = str(Path(loc).parent.parent)
    return out


async def tables(backend, me) -> list[dict]:
    """Every table of every lake file with its figures (the server's ``GET /api/v1/admin/lakes/tables``)."""
    return [figure_of(t) for t in ((await backend.admin("GET", "/lakes/tables", me)) or {}).get("tables") or []]


async def table_detail(backend, me, lake: str, name: str) -> dict | None:
    """One table in full, or None when the server has no such table."""
    try:
        return figure_of(await backend.admin("GET", "/lakes/tables/detail?" + urlencode({"lake": lake, "name": name}), me))
    except BackendError as e:
        if e.status == 404:
            return None
        raise


async def runs(backend, me, limit: int = 10) -> list[dict]:
    """The newest lines of the lakes' run logs."""
    return ((await backend.admin("GET", f"/lakes/runs?limit={int(limit)}", me)) or {}).get("runs") or []
