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
"""The doors of the modules (S15 module doors, design D3 and D4): every module link is read from the server's doors table, so the console makes no
module address itself. Two pages here: ``/doors/open`` follows a door whose record the server picks when it is clicked (``open: first|latest``
of a menu entry or card: the kind's first or latest id, as the person), and ``/modules/<id>/first-use`` is the first-use panel a module shows
while it has no data (what is missing, the commands that load it, the guide)."""
from __future__ import annotations

from fastapi import APIRouter, Request
from fastapi.responses import RedirectResponse

from core.backend import BackendError
from routes.common import ident, render

router = APIRouter(include_in_schema=False)


def _local(address: str) -> bool:
    return isinstance(address, str) and address.startswith("/") and not address.startswith("//")


@router.get("/doors/open")
async def open_door(request: Request, module: str = "", kind: str = "", id: str = ""):     # noqa: A002 - the door's id, as the table names it
    """Where a door opens now, for this person: the record the server picked, or the module's first-use panel when the kind has no rows; a door
    that is not theirs says so in the kernel shell (never a blank or another Home). Opened with no door named (a bookmark, a walk of the pages), it
    goes to the modules the person may use."""
    if not (module and kind and id):
        return RedirectResponse("/modules", status_code=303)
    me = ident(request)
    try:
        answer = await request.app.state.backend._get("/modules/doors/open", me, module=module, kind=kind, id=id)
    except BackendError as e:                           # a door not theirs says the server's words (the kind their roles do not open)
        return render(request, "module_unavailable.html", route={"status": 403 if e.status == 403 else 404, "title": module, "module": module,
                                                                  "reason": e.detail if e.status == 403 else ""},
                      path=request.url.path, me=me, status_code=403 if e.status == 403 else 404)
    address = str((answer or {}).get("address") or "")
    return RedirectResponse(address if _local(address) else "/", status_code=303)


@router.get("/modules/{module}/first-use")
async def first_use(request: Request, module: str):
    """The module's first-use panel: each kind it needs and whether it has rows, the commands that load it (``data/needs.yaml`` ``load:``, else its
    CLI group), the sample-data command and its data guide."""
    me = ident(request)
    try:
        facts = await request.app.state.backend._get(f"/modules/{module}/first-use", me)
    except BackendError as e:
        return render(request, "module_unavailable.html", route={"status": 403 if e.status == 403 else 404, "title": module, "module": module},
                      path=request.url.path, me=me, status_code=403 if e.status == 403 else 404)
    return render(request, "modules/first_use.html", facts=facts or {}, module=module, me=me)
