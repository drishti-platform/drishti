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

"""The published link map of the server (GenUI entity links, Data Protocol 4.1): where a record of a kind opens. The console holds NO entity
address pattern: it asks the server's ``GET /rdp/links`` (per reader: only the kinds this person may open), keeps the answer for the map's own
cache lifetime (5 minutes) revalidated by its ETag, and every page turns {kind, id} into an address through it (``Drishti.entityHref`` in the
browser, ``entity_href`` in a template). A kind with no entry has no link, and the cell is text: no guessing, no default. The answer is kept per
server and person, never shared (session isolation). In the console ``{base}`` is the console itself, so a link stays on the address the person
is using; another application reads the map's own ``base``."""
from __future__ import annotations

import contextvars
import json
import logging
import time
from urllib.parse import quote

from core.backend import BackendError

log = logging.getLogger(__name__)

#: seconds a map is kept before it is revalidated (the map's own max-age); a refusal is kept a minute
TTL = 300.0
REFUSED_TTL = 60.0
_CAP = 512

#: the map of this request's person: {kind: template}, the template as published ({base}, {id})
_current: contextvars.ContextVar[dict | None] = contextvars.ContextVar("drishti_links", default=None)


def _slot(app) -> dict:
    slot = getattr(app.state, "links_maps", None)
    if slot is None:
        slot = app.state.links_maps = {}
    return slot


def kinds_of(doc) -> dict:
    """{kind: address template} of a link-map document; empty for anything that is not one."""
    if not isinstance(doc, dict) or doc.get("links") != 1 or not isinstance(doc.get("kinds"), dict):
        return {}
    return {k: v["address"] for k, v in doc["kinds"].items() if isinstance(v, dict) and isinstance(v.get("address"), str)}


async def refresh(request) -> dict:
    """Asks the server (revalidating with the ETag) and keeps the answer for this person; returns and sets the {kind: template} map
    (empty when the server publishes none or cannot be reached: the pages then draw text)."""
    me = getattr(request.state, "identity", None)
    if me is None:
        _current.set({})
        return {}
    server = getattr(request.state, "server", None)
    key = (server.id if server is not None else "", me.user)
    slot = _slot(request.app)
    held = slot.get(key)
    now = time.monotonic()
    if held and now - held["at"] < held["ttl"]:
        _current.set(held["kinds"])
        return held["kinds"]
    headers = {"If-None-Match": held["etag"]} if held and held.get("etag") else {}
    try:
        status, body, resp = await request.app.state.backend._send("GET", "/rdp/links", me, headers=headers, with_status=True)
    except BackendError as e:
        kinds = {} if e.status in (401, 403, 404) else (held["kinds"] if held else {})
        slot[key] = {"at": now, "ttl": REFUSED_TTL, "etag": None if e.status in (401, 403, 404) else (held or {}).get("etag"), "kinds": kinds}
        _current.set(kinds)
        return kinds
    except Exception:  # noqa: BLE001 - a convenience: no map, text instead of links
        _current.set(held["kinds"] if held else {})
        return held["kinds"] if held else {}
    if status == 304 and held:
        kinds, etag = held["kinds"], held.get("etag")
    else:
        kinds, etag = kinds_of(body), resp.get("etag") if resp is not None else None
    if len(slot) >= _CAP:
        slot.pop(next(iter(slot)))
    slot[key] = {"at": now, "ttl": TTL, "etag": etag, "kinds": kinds}
    _current.set(kinds)
    return kinds


async def document(backend, me, if_none_match: str | None = None):
    """The server's link map document as ``me`` may see it, whole: ``(status, body, headers)`` (``304`` and no body when ``if_none_match`` is still current).
    Nothing is kept here: the answer is the reader's own, so it is never shared (the embed route ``/embed/v2/links`` hands it on)."""
    headers = {"If-None-Match": if_none_match} if if_none_match else {}
    return await backend._send("GET", "/rdp/links", me, headers=headers, with_status=True)


def current() -> dict:
    return _current.get() or {}


def href(kind: str, id_: str, base: str = "") -> str | None:
    """The address of a record through the person's map ({base} is the console's own address, {id} the percent-encoded id); None for a kind
    with no entry or an empty id."""
    template = current().get(kind or "")
    if not template or id_ is None or str(id_) == "":
        return None
    return template.replace("{base}", base).replace("{id}", quote(str(id_), safe=""))


#: The console's OWN entity page route (a FastAPI route of routes/terminal_routes.py, not a published address): the base of the page's sub-resources
#: (events, panels, forms, history, embeds, the designer's preview). Pages read it from the drishti-page meta; where a record opens for anyone else is the map.
ENTITY_PAGE = "/v/{kind}/{id}"


def page_path(kind: str, id_: str, base: str = "") -> str:
    """The console's own page route of a record (percent-encoded), for a page's sub-resources and embeds; never a published address."""
    return base + ENTITY_PAGE.replace("{kind}", quote(str(kind), safe="")).replace("{id}", quote(str(id_), safe=""))


def meta() -> str:
    """The map as the JSON the page's script reads ({kind: template}); '{}' when there is none."""
    return json.dumps(current(), separators=(",", ":"), sort_keys=True)
