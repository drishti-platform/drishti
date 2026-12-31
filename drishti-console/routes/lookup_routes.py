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
"""Look up live (``LOOKUP <id> <GO>``, the button on a not-held page; docs/guides/WORLD_DATA_GUIDE.md "Live lookup").

The server decides everything (``/api/v1/lookup``): whether a lookup is offered to this person for this id (a running lookup connector of the
kind, the permission data:lookup, the site not offline, its function on), the notice of where the typed name goes, and the lookup itself. This
module draws the offer, asks the person to acknowledge the notice before their first lookup (a cookie per person, never shared between
people), relays the lookup and opens the page when the answer is held. A refusal is shown in the server's own words.
"""
from __future__ import annotations

import hashlib
import re
from urllib.parse import parse_qs, quote

from fastapi import APIRouter, Request
from fastapi.responses import RedirectResponse

from core.backend import BackendError
from routes.common import ident, render

router = APIRouter(include_in_schema=False)

WORD = "LOOKUP"                 # a reserved command word (routes/terminal_routes.py, the server's PackLoader.RESERVED_WORDS)
ACK_COOKIE = "drishti_lookup_ack"
_ID = re.compile(r"^[A-Za-z0-9][A-Za-z0-9 ._^=&'-]{0,120}$")
_KIND = re.compile(r"^[a-z0-9][a-z0-9._-]{0,80}$")


def _who(request: Request) -> str:
    me = getattr(request.state, "identity", None)
    return (getattr(me, "user", "") or "") if me else ""


def ack_value(user: str) -> str:
    """The acknowledgement cookie's value for one person: a digest of their name, so it never stands for another person on the same browser."""
    return hashlib.sha256(("drishti-lookup-ack:" + user).encode("utf-8")).hexdigest()[:24]


def acknowledged(request: Request) -> bool:
    user = _who(request)
    return bool(user) and request.cookies.get(ACK_COOKIE) == ack_value(user)


async def offer(request: Request, kind: str, id_: str) -> dict | None:
    """What the server offers this person for the id: ``{lookup, offered, kind, id, why, notice, source}`` (``lookup: false`` with the words of
    why when no lookup takes the id); None when the server cannot say (an older server, a bad id): then nothing is drawn."""
    if not id_ or not _ID.match(id_) or (kind and not _KIND.match(kind)):
        return None
    try:
        got = await request.app.state.backend._send("GET", "/lookup/offer", ident(request), params={"id": id_, "kind": kind or ""})
    except BackendError:
        return None
    return got if isinstance(got, dict) else None


async def offered_here(request: Request, kind: str, id_: str) -> dict | None:
    """The offer for a not-held page: only when a lookup takes the kind (a trade's page draws nothing)."""
    got = await offer(request, kind, id_)
    return got if got and got.get("lookup") else None


def _page(request: Request, kind: str, id_: str, got: dict | None, words: str = "", status_code: int = 200):
    return render(request, "terminal/lookup.html", status_code=status_code, kind=kind, id=id_, offer=got or {}, words=words,
                  acknowledged=acknowledged(request), embed=False)


@router.get("/lookup")
async def page(request: Request, id: str = "", kind: str = ""):
    """``LOOKUP QUOTE-TSLA <GO>``: the offer for one id (the notice, the button), or why there is none, in the server's words."""
    id_ = id.strip()
    if not id_:
        return _page(request, "", "", None, "Name one id to look up: LOOKUP QUOTE-TSLA, or LOOKUP NEWS-Bitcoin.")
    got = await offer(request, kind.strip(), id_)
    if got is None:
        return _page(request, kind, id_, None, "This server has no live lookup.")
    if not got.get("lookup"):
        return _page(request, kind, id_, None, str(got.get("why") or "No live lookup takes this id."))
    return _page(request, got.get("kind") or kind, id_, got, "" if got.get("offered") else str(got.get("why") or ""))


@router.post("/lookup/{kind}/{id_}")
async def look_up(request: Request, kind: str, id_: str):
    """One lookup: the notice acknowledged (``ack=1`` in the form, or the person's cookie), then the server's ``POST /api/v1/lookup``; an answer
    held opens its page, anything else is shown in the server's words beside the offer."""
    if not _KIND.match(kind) or not _ID.match(id_):
        return _page(request, kind, id_, None, "That is not an id a lookup can take.", status_code=400)
    form = parse_qs((await request.body()).decode("utf-8", "replace"))
    acked = acknowledged(request) or (form.get("ack") or [""])[0] == "1"
    got = await offer(request, kind, id_)
    if got is None:
        return _page(request, kind, id_, None, "This server has no live lookup.")
    if not got.get("lookup"):
        return _page(request, kind, id_, None, str(got.get("why") or "No live lookup takes this id."))
    if not got.get("offered"):
        return _page(request, kind, id_, got, str(got.get("why") or "Live lookup is not offered to you."))
    if not acked:
        return _page(request, kind, id_, got, "Tick the box to say you have read where the name goes, then look it up.")
    try:
        res = await request.app.state.backend._send("POST", f"/lookup/{quote(kind, safe='')}/{quote(id_, safe='')}", ident(request))
    except BackendError as e:
        return _page(request, kind, id_, got, e.detail or str(e), status_code=e.page_status)
    status = (res or {}).get("status") if isinstance(res, dict) else None
    if status == "ok":
        r = RedirectResponse(f"/v/{quote(kind, safe='')}/{quote(id_, safe='')}", status_code=303)
    else:
        r = _page(request, kind, id_, got, str((res or {}).get("why") or f"The lookup answered {status}."))
    user = _who(request)
    if user and not acknowledged(request):
        r.set_cookie(ACK_COOKIE, ack_value(user), path="/", samesite="lax", httponly=True, max_age=180 * 24 * 3600)
    return r
