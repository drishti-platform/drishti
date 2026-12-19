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

"""Admin → Data loads → Lakes (/admin/lakes): the lakes and tables as the server answers them (its lake files, the figures of each table read
from its own log, its in-memory lake, the lakes' run logs) and a table's page in full. The console opens no lake folder: every figure is
the server's (``GET /api/v1/admin/lakes/…``, docs/guides/API_REFERENCE.md). A file is loaded into a table through the data inbox
(Admin → Data loads → Upload), the server's one way. Lake maintenance is the server's too (``/api/v1/admin/lakes/maintenance``): the page
shows it when the server answers it, in words when it is off there. Administrators only."""
from __future__ import annotations

from fastapi import APIRouter, Request
from fastapi.responses import RedirectResponse

from core import lakes as server_lakes
from core.backend import BackendError
from routes.common import ident, render

router = APIRouter(prefix="/admin", include_in_schema=False)


@router.get("/lakes")
async def page(request: Request):
    me = ident(request)
    if not me.is_admin:
        return render(request, "admin/forbidden.html", status_code=403)
    backend = request.app.state.backend
    try:
        status = await backend.admin("GET", "/status", me)
    except BackendError:
        status = {}
    try:
        figures = await server_lakes.tables(backend, me)
    except BackendError:                  # the screen opens without the table rather than not at all
        figures = []
    try:
        runs = await server_lakes.runs(backend, me, 10)
    except BackendError:
        runs = []
    maint, maint_off = await _maintenance(backend, me)
    memory, lake_files = await _servers_lakes(request, me)
    return render(request, "admin/lakes.html", status=status, runs=runs, tables=figures, figures={f"{t.get('lake')}/{t.get('name')}": t for t in figures}, maint=maint, maint_off=maint_off, memory=memory, lake_files=lake_files)


async def _maintenance(backend, me) -> tuple[dict | None, str | None]:
    """The server's maintenance overview, or (None, why) in the server's words when it is off there (no tools folder, no usable Python)."""
    try:
        return await backend.admin("GET", "/lakes/maintenance", me), None
    except BackendError as e:
        return None, str(e.detail or e)


async def _servers_lakes(request: Request, me) -> tuple[dict | None, dict | None]:
    """The server's own answers: its in-memory lake (docs/guides/DATA_LAKE_GUIDE.md: ids and counts only, never a value of the data) and
    its lake files (every lake and table as the server reads them, read-only); None for one it does not give."""
    try:
        memory = await request.app.state.backend.admin("GET", "/lakes/memory", me)
    except BackendError:
        memory = None
    try:
        lake_files = await request.app.state.backend.admin("GET", "/lakes/files", me)
    except BackendError:
        lake_files = None
    return (memory if memory and memory.get("stores") else None), lake_files


@router.get("/lakes/table")
async def table_page(request: Request, lake: str = "", table: str = ""):
    """One table of a lake in full: its business dates, columns, loads, maintenance and the connectors that read it, as the server
    answers (``table`` is the table's symbolic name in the lake file ``lake``)."""
    me = ident(request)
    if not me.is_admin:
        return render(request, "admin/forbidden.html", status_code=403)
    if not lake and not table:                     # the page's address with no table named (a bookmark, the sitemap): the lakes list names them
        return RedirectResponse("/admin/lakes", status_code=303)
    backend = request.app.state.backend
    try:
        t = await server_lakes.table_detail(backend, me, lake, table)
    except BackendError as e:
        return render(request, "admin/lake_table.html", t=None, lake=lake, table=table, status_code=e.status if e.status in (403, 404) else 502)
    if t is None:
        return render(request, "admin/lake_table.html", t=None, lake=lake, table=table, status_code=404)
    maint = None
    if t.get("root") and not t.get("error"):
        over, _ = await _maintenance(request.app.state.backend, me)               # the page opens without maintenance rather than not at all
        maint = next((m for m in (over or {}).get("tables") or [] if m.get("table") == t.get("table") and m.get("root") == t.get("root")), None)
    readers = await _readers(request, me, t)
    return render(request, "admin/lake_table.html", t=t, lake=lake, table=table, loads=t.get("loads") or [], maint=maint, readers=readers)


LAKE_PLUGINS = ("lake", "delta", "iceberg", "postgres", "aerospike", "files", "memory")      # kernel PluginAliases: lake and its aliases


async def _readers(request: Request, me, t: dict) -> list[dict]:
    """The connectors that read this table: those whose kinds include the table's kind (a connector naming the lake names its tables)."""
    out = []
    try:
        listed = (await request.app.state.backend.admin("GET", "/connectors", me)).get("connectors", [])
        for c in listed:
            if c.get("plugin") not in LAKE_PLUGINS:       # the server's own field: any plugin that is the Lake (lake, or an alias of it), any store
                continue
            d = await request.app.state.backend.admin("GET", f"/connectors/{c['name']}", me)
            st = d.get("settings") or {}
            if st.get("lake"):                    # a connector naming a lake (DATA_LAKE_GUIDE.md): its tables are the lake file's entries
                if st["lake"] != t.get("lake"):
                    continue
                named = [x.strip() for x in str(st.get("lake-tables") or "").split(",") if x.strip()]
                if t.get("name") in named or not named and t.get("kind") in (d.get("kinds") or []):
                    out.append({"name": c["name"], "kind": t.get("kind"), "state": c.get("state"), "health": c.get("health")})
                continue
            if st.get("domain") != t.get("domain"):
                continue
            for k in d.get("kinds") or []:
                if st.get(f"table.{k}", k) == t.get("folder"):
                    out.append({"name": c["name"], "kind": k, "state": c.get("state"), "health": c.get("health")})
    except BackendError:
        pass
    return out
