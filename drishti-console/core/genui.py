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

"""GenUI on the console (docs/guides/API_REFERENCE.md section 41, "The board page in the console"): whether this server serves GenUI at all, and the words a board's banner
carries. The switch is the server's (``drishti.genui.enabled``, off as shipped); the console learns it by asking the one read that costs
the server nothing and writes no access-log line (``GET /genui/tables?limit=1``): an answer means on, a 404 means the routes are absent. The
answer is kept per server for a short time (the switch changes with a restart), never per person. Off: no board route, link or menu item here."""
from __future__ import annotations

import logging
import time

from core.backend import BackendError

log = logging.getLogger(__name__)

#: seconds an answer about a server is kept (a switch moves only when the server restarts)
TTL = 60.0
_MIN = 60


def _slot(app) -> dict:
    slot = getattr(app.state, "genui_switch", None)
    if slot is None:
        slot = app.state.genui_switch = {}
    return slot


def _server(request) -> str:
    server = getattr(request.state, "server", None)
    return server.id if server is not None else ""


async def refresh(request) -> bool:
    """Asks the server (at most once in :data:`TTL` per server) and keeps the answer; True when GenUI is on. A server that cannot be
    reached keeps what was last known (off before any answer)."""
    slot, key = _slot(request.app), _server(request)
    held = slot.get(key)
    if held and time.monotonic() - held[0] < TTL:
        return held[1]
    me = getattr(request.state, "identity", None)
    if me is None:
        return bool(held and held[1])
    try:
        await request.app.state.backend._send("GET", "/genui/tables", me, params={"limit": 1})
        on = True
    except BackendError as e:
        if e.status == 404:
            on = False                                  # the routes are absent: switched off
        elif e.status in (401, 403):
            return True                                 # the route exists; this person may not use it, which the page itself says. Not kept: it is a fact about this
                                                        # person's session, not about the server (nothing per person lives in this shared slot)
        elif e.status in (500, 502):
            log.warning("GenUI probe: the server answered GET /genui/tables with %s %s: the routes exist, so GenUI stays on and its pages show the "
                        "server's error (see the server log)", e.status, e.code)
            on = True                                   # a server error is not "off": the routes exist (only a 404 says absent); re-asked after TTL
        else:
            return bool(held and held[1])               # unreachable (503, 504): no new fact
    slot[key] = (time.monotonic(), on)
    return on


def is_on(request) -> bool:
    """The last answer for this request's server (the menus ask this; the gate refreshes it): False before the first one."""
    held = _slot(request.app).get(_server(request))
    return bool(held and held[1])


def _ask_slot(app) -> dict:
    slot = getattr(app.state, "genui_ask_switch", None)
    if slot is None:
        slot = app.state.genui_ask_switch = {}
    return slot


async def refresh_ask(request) -> bool:
    """Whether Ask is available on this request's server: GenUI on **and** the model feature on (the server's ``GET /genui/ask`` exists only then and runs
    no model). Asked at most once in :data:`TTL` per server, only while GenUI is on; unreachable keeps what was known (off before any answer)."""
    if not await refresh(request):
        return False
    slot, key = _ask_slot(request.app), _server(request)
    held = slot.get(key)
    if held and time.monotonic() - held[0] < TTL:
        return held[1]
    me = getattr(request.state, "identity", None)
    if me is None:
        return bool(held and held[1])
    try:
        await request.app.state.backend._send("GET", "/genui/ask", me)
        on = True
    except BackendError as e:
        if e.status == 404:
            on = False                                  # AI or GenUI switched off: the route is absent
        elif e.status in (401, 403):
            return False                                # not this person's to use: the bar offers nothing to them; not kept (only 200 and 404 are facts about the server)
        else:
            return bool(held and held[1])
    slot[key] = (time.monotonic(), on)
    return on


def ask_is_on(request) -> bool:
    """The last answer for this request's server (the command bar asks this; the gate refreshes it): False before the first one, and whenever GenUI is off."""
    held = _ask_slot(request.app).get(_server(request))
    return bool(held and held[1]) and is_on(request)


def expires_text(minutes) -> str:
    """\"expires in 23 h\" or \"expires in 40 min\" from the server's ``expires_minutes``; empty when the board has none (it was kept)."""
    if minutes is None:
        return ""
    m = max(0, int(minutes))
    return f"expires in {m} min" if m < _MIN else f"expires in {m // _MIN} h" + (f" {m % _MIN} min" if m % _MIN and m < 6 * _MIN else "")
