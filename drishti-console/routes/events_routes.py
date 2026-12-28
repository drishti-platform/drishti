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


"""``POST /api/events-ticket``: the signed-in person's token for Drishti Events (core/events_join.py). 404 while the instance has not
joined; never cached; the token is the person's own (their kept single sign-on ID token, or a ticket the server mints for them)."""
from __future__ import annotations

from fastapi import APIRouter, Request
from fastapi.responses import JSONResponse

from core.backend import BackendError
from core.events_join import SSO_COOKIE, TICKET_PATH, kept_sso

router = APIRouter(include_in_schema=False)
NO_STORE = {"Cache-Control": "no-store"}


def _answer(status: int, body: dict) -> JSONResponse:
    return JSONResponse(body, status_code=status, headers=NO_STORE)


@router.post(TICKET_PATH)
async def events_ticket(request: Request):
    events = request.app.state.events
    if not events.enabled:
        return _answer(404, {"error": "this console has not joined Drishti Events"})
    me = getattr(request.state, "identity", None)
    if me is None:
        return _answer(401, {"error": "sign in first"})
    if events.mode == "oidc":
        kept = kept_sso(request.cookies.get(SSO_COOKIE))
        if kept is not None:
            return _answer(200, kept)
    try:
        got = await request.app.state.backend.events_ticket(me)
    except BackendError as e:
        if e.status == 404 and events.mode == "oidc":
            return _answer(401, {"error": "your single sign-on for Drishti Events has run out: sign in again"})
        if e.status in (401, 403):
            return _answer(401, {"error": "sign in again"})
        return _answer(503, {"error": "Drishti Events cannot be reached; the console works as before"})
    if not isinstance(got, dict) or not got.get("token"):
        return _answer(503, {"error": "Drishti Events gave no ticket"})
    return _answer(200, {"token": str(got["token"]), "expiresAt": int(got.get("expiresAt") or 0)})
