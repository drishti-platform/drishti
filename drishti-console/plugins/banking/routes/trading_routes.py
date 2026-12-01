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

"""Drishti Market's landings (docs/guides/ADMIN_GUIDE.md › The design): the console draws, the market-data module computes
(THIN_CONSOLE_DESIGN.md step S8a): ``/api/v1/market-data/landing``, as the person; this route passes the person's call on and gives back the
answer. Drishti Trading's landings are retired (2026-12-01, one Home machinery): a trader opens the role Home ``trader``
(docs/architecture/ROLE_HOME_SUTRAS.md); the Market landing follows in the second phase of the Home rework."""
from __future__ import annotations

from fastapi import APIRouter, Request
from fastapi.responses import JSONResponse

from core.backend import BackendError
from routes.common import ident
from routes.edition_routes import edition_of

router = APIRouter(include_in_schema=False)

MARKET = "/market-data/landing"
NO_STORE = {"Cache-Control": "no-store"}


@router.get("/api/home/market/{part}")
async def market_figures(request: Request, part: str):
    """Drishti Market's landings: ``desk``, ``moves`` and ``quality``, the market-data module's answers as the person. For a signed-in
    person whose edition (or lens) shows the curves (CRV); else 404 DRS-4023."""
    ed = edition_of(request)
    if getattr(request.state, "identity", None) is None:
        return JSONResponse({"detail": "sign in first"}, status_code=401)
    if part not in ("desk", "moves", "quality"):
        return JSONResponse({"code": "DRS-4004", "detail": f"no market figures {part}: desk, moves or quality"}, status_code=404)
    if not ed.active or not ed.command_shown("CRV"):
        return JSONResponse({"code": "DRS-4023", "detail": f"market data is not part of {ed.title if ed.active else 'a landing'}"},
                            status_code=404)
    try:
        out = await request.app.state.backend.engine("GET", f"{MARKET}/{part}", ident(request))
    except BackendError as e:
        out = {"problems": [f"{e.code or e.status} {e.detail}"]}
    return JSONResponse(out, headers=NO_STORE)
