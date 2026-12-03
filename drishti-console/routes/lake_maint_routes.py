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

"""Admin → Lakes → Maintain (/admin/api/lakes/maintain/...): the page's own address for the server's lake maintenance
(``/api/v1/admin/lakes/maintenance``, docs/guides/API_REFERENCE.md). The console runs no maintenance and keeps no schedule: each call is
passed to the server as the signed-in administrator and its answer (or refusal, with the server's code) comes back as it is. Administrators only."""
from __future__ import annotations

from fastapi import APIRouter, Request
from fastapi.responses import JSONResponse

from core.backend import BackendError
from core.csrf import json_body
from routes.common import ident

router = APIRouter(prefix="/admin/api/lakes/maintain", include_in_schema=False)
SERVER = "/lakes/maintenance"


async def _server(request: Request, method: str, path: str = "", body: dict | None = None, ok: int = 200):
    me = ident(request)
    if not me.is_admin:
        return JSONResponse({"code": "DRS-5002", "detail": "administrators only"}, status_code=403)
    try:
        answer = await request.app.state.backend.admin(method, SERVER + path, me, body)
    except BackendError as e:
        return JSONResponse({"code": e.code, "detail": e.detail}, status_code=e.status)
    return JSONResponse(answer, status_code=ok)


@router.get("")
async def overview(request: Request):
    """{tables[{root, table, domain, owned, owner, reason, settings, files, size}], schedules[], history[] (last 50), configFile, zone, running[]}."""
    return await _server(request, "GET")


@router.post("/command")
async def command(request: Request):
    """{tables: {root: [domain/table]}, dryRun} → {command}: the lake maintain line doing the same from a terminal or cron."""
    return await _server(request, "POST", "/command", await json_body(request))


@router.post("/runs")
async def start(request: Request):
    """{tables: {root: [domain/table]}, dryRun} → 202 and the run; poll GET /runs/{id}."""
    return await _server(request, "POST", "/runs", await json_body(request), ok=202)


@router.get("/runs/{rid}")
async def run(request: Request, rid: str):
    return await _server(request, "GET", f"/runs/{rid}")


@router.post("/runs/{rid}/cancel")
async def cancel(request: Request, rid: str):
    """Stops the run before its next table (the table in hand finishes: a table is never left half maintained)."""
    await json_body(request)
    return await _server(request, "POST", f"/runs/{rid}/cancel", {})


@router.put("/settings")
async def settings(request: Request):
    """{tables: {root: [domain/table]}, settings: {keep-business-days, target-file-mb, checkpoint, vacuum-hours}} → saved, warnings."""
    return await _server(request, "PUT", "/settings", await json_body(request))


@router.post("/schedules")
async def add_schedule(request: Request):
    """{name, tables: {root: [domain/table]}, days: [mon..sun], at: HH:MM | cron: text | afterBuild: true} → the schedule."""
    return await _server(request, "POST", "/schedules", await json_body(request), ok=201)


@router.post("/schedules/pause")
async def pause_schedule(request: Request):
    """{root, name, paused} → the schedule paused or resumed."""
    return await _server(request, "POST", "/schedules/pause", await json_body(request))


@router.post("/schedules/delete")
async def delete_schedule(request: Request):
    """{root, name} → the schedule removed from the file."""
    return await _server(request, "POST", "/schedules/delete", await json_body(request))
