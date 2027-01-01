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

"""Shared helpers for page routes."""
from __future__ import annotations

import asyncio
import hashlib
from pathlib import Path
from typing import Any

from fastapi import Request
from fastapi.responses import JSONResponse

from core.nextpath import login_url
from core.user_cache import fingerprint


def store_who(request: Request) -> str:
    """The person's mark on what pages keep in the browser (drishti_theme-init.js, ``window.Drishti.key``): a fingerprint of the server and user,
    the same across sign-ins, so the next person on the same browser never reads the last one's basket, drafts or filters."""
    from core import servers

    me = getattr(request.state, "identity", None)
    server = getattr(request.state, "server", None)
    parts = (server.id if server is not None else servers.current(), me.user if me else "")
    return hashlib.sha256("\x1f".join(parts).encode()).hexdigest()[:16]


def live_who(request: Request) -> str:
    """Whose live data a page shows: a fingerprint of the server, user and sign-in session (never the session id itself).
    The browser's one live connection (drishti_live-hub.js) is shared only by pages with the same fingerprint as the
    connection's own (the ``channel`` event's ``who``), so frames built for one session never reach another's page."""
    from core import servers

    me = getattr(request.state, "identity", None)
    server = getattr(request.state, "server", None)
    parts = (server.id if server is not None else servers.current(), me.user if me else "", (me.session or "") if me else "")
    return hashlib.sha256("\x1f".join(parts).encode()).hexdigest()[:24]


def render(request: Request, template: str, status_code: int = 200, **context: Any):
    context.setdefault("LIVE_WHO", live_who(request))
    context.setdefault("STORE_WHO", store_who(request))
    templates = context.pop("_templates", None) or request.app.state.templates   # a module's own environment (core/module_parts.py)
    context.setdefault("me", getattr(request.state, "identity", None))
    if "screen" not in context:                          # F1 on every page: a route that names no screen is on its sitemap item's (core/help_meta.py)
        from core.help_meta import screen_of
        found = screen_of(Path(__file__).resolve().parent.parent, request.url.path)
        if found:
            context["screen"] = found
    context.setdefault("pack_switcher", getattr(request.state, "pack_switcher", []))
    context.setdefault("AUTH_ENABLED", request.app.state.auth.enabled)
    context.setdefault("SIGN_IN_URL", login_url(request.url.path, request.url.query))
    catalogue = request.app.state.servers
    context.setdefault("SERVER", catalogue.get(getattr(request.state, "server", None) and request.state.server.id) or catalogue.get(catalogue.default))
    context.setdefault("SERVERS", catalogue.listed() if len(catalogue) > 1 else [])
    context.setdefault("asof", getattr(request.state, "asof", "live"))
    context.setdefault("known_at", getattr(request.state, "known_at", None))
    context.setdefault("settings", getattr(request.state, "settings", None) or {})
    context.setdefault("bi_me", getattr(request.state, "bi_me", None) or {})
    context.setdefault("business_date", getattr(request.state, "business_date", None) or {})
    edition = getattr(request.state, "edition", None) or request.app.state.editions.instance
    context.setdefault("edition", edition)
    if edition.lens:                     # a person's lens: its branding on their pages only (the instance's edition is a settings layer)
        for g, key in (("PRODUCT", "product"), ("TAGLINE", "tagline")):
            if edition.branding(key):
                context.setdefault(g, edition.branding(key))
    from core import shell_model
    context.setdefault("shell", shell_model.build(request, context))     # the chrome's model, built once here (the templates read it; captured by tests)
    # the server's closed addresses for the person, then any the page adds for itself (a help page: the guides hidden from this person)
    closed = [*((getattr(request.state, "person", None) or {}).get("closed") or []), *(context.pop("_closed_more", None) or [])]
    context.setdefault("closed_links", closed)                    # the page model's closed addresses: script-drawn links follow them too
    response = templates.TemplateResponse(request, template, context, status_code=status_code)
    if closed:                                           # links to what the server closes to the person: disabled with its words (core/closed_links.py)
        from core.closed_links import disable

        page = response.body.decode("utf-8")
        drawn = disable(page, closed, str(templates.env.globals.get("BASE", "") or ""))
        if drawn != page:
            response.body = drawn.encode("utf-8")
            response.headers["content-length"] = str(len(response.body))
    return response


def ident(request: Request):
    """The signed-in identity (set by the auth gate), carrying the token for backend calls."""
    return request.state.identity


async def packs(request: Request) -> list:
    """The enabled domain packs (from the server), with what each contributes to the console."""
    return await request.app.state.packs.current(request.app.state.backend, getattr(request.state, "identity", None))


async def library(request: Request):
    """The help library for the person's packs, built once per set of packs and per version of the catalogue file (a pack that is loaded,
    unloaded or upgraded, or an edit of ``config/help.yaml`` or of the sitemap, gives a new library on the next request, no restart); built in a worker
    thread, the eight most recently used pack sets kept."""
    from core.guides import Library

    current = await packs(request)
    console_dir = Path(__file__).resolve().parent.parent
    catalogue = console_dir / "config" / "help.yaml"
    try:                                                   # the pages (help.yaml) and the sections (the sitemap's help-sections:)
        stamp = (catalogue.stat().st_mtime_ns, (console_dir / "config" / "sitemap.yaml").stat().st_mtime_ns)
    except OSError:
        stamp = (0, 0)
    from core import modules as _modules
    key = (fingerprint(f"{p['name']}@{p.get('version', '')}" for p in current), stamp, _modules.parts_fingerprint())   # a module that comes or goes
    libs = request.app.state.libraries                     # an LRU: a few pack sets kept, so people with different packs do not rebuild
    hit = libs.get(key)
    if hit is not None:
        return hit
    building = request.app.state.library_builds            # one build per pack set at a time, off the event loop
    task = building.get(key)
    if task is None:
        task = asyncio.ensure_future(asyncio.to_thread(Library, console_dir, catalogue, request.app.state.docs_dir, current))
        building[key] = task
        task.add_done_callback(lambda t: building.pop(key, None) if building.get(key) is t else None)
    lib = await asyncio.shield(task)
    return libs.put(key, lib)


def local_zone(request: Request) -> tuple[str, str]:
    """The zone and label collaboration times are shown in. One rule: the person's own "Clock time zone" (Account), if they chose
    one; else the business zone the top bar's "known at" uses; else the console's clock zone. The label is the zone's city name."""
    from core.asof import zone_label

    chosen = (getattr(request.state, "settings", None) or {}).get("clockZone")
    zone = chosen or (getattr(request.state, "business_date", None) or {}).get("zone") or request.app.state.templates.env.globals.get("CLOCK_TZ") or "America/New_York"
    return zone, zone_label(zone)


def problem(e) -> JSONResponse:
    """A server problem as the JSON the collaboration pages read (``code``, ``detail``), with the server's ``Retry-After`` passed on."""
    from core.busy import is_busy, problem as busy_problem

    if is_busy(e):
        return busy_problem(e)                                     # busy protection: 503, Retry-After and the calm words
    headers = {"Retry-After": str(e.retry_after)} if getattr(e, "retry_after", None) else None
    return JSONResponse({"code": e.code, "detail": e.detail}, status_code=e.page_status, headers=headers)


def issues_problem(e) -> JSONResponse:
    """A server problem as ``code``, ``detail`` and the server's ``issues`` and ``warnings`` lists when it sent them."""
    body = {"code": e.code, "detail": e.detail}
    for k in ("issues", "warnings"):
        if isinstance(e.extra.get(k), list):
            body[k] = e.extra[k]
    return JSONResponse(body, status_code=e.status if 400 <= e.status < 600 else 502)


def bad_request(detail: str, status: int = 400) -> JSONResponse:
    """A refusal of the browser's own request (DRS-5001), before any server call."""
    return JSONResponse({"code": "DRS-5001", "detail": detail}, status_code=status)


def localise(value: Any, zone: str, label: str) -> Any:
    """Adds ``<name>Local`` beside every ISO instant stored under a name ending ``At`` (``createdAt``, ``hiddenAt``) in the JSON the
    collaboration pages draw, in place: the page never works a time zone out for itself."""
    from core.asof import local_when

    if isinstance(value, list):
        for v in value:
            localise(v, zone, label)
    elif isinstance(value, dict):
        for k, v in list(value.items()):
            if (k.endswith("At") or k == "at") and isinstance(v, str):
                value[k + "Local"] = local_when(v, zone, label)
            else:
                localise(v, zone, label)
    return value
