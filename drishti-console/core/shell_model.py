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


"""The shell model (i9d lane D2; docs design section 3): everything the page chrome draws, built once per request by the server, as plain
data. The top bar, its menus (each item already decided: what this person may see, which one is current), the Admin tab strip and the BI
rail (section tabs), the footer, the public navigation, the account menu and the person's powers, the brand, notices, the phone chrome and
the chrome mode. The Jinja chrome templates (``terminal/_topbar``, ``_nav_public``, ``_footer``, ``admin/_nav``, ``bi/shell``, ``base``,
``_theme_menu``, ``landing``) read only this model (``{% set SH = shell_model() %}``), and the future Elements ``Shell`` component draws the
same JSON: one builder, one way. Nothing here is kept per person; the model of one request is built from that request's context.

Brand values come only from configuration (the ``ui.*`` settings, an edition's or a lens's branding, already in the template context):
no product name is written here. What a page asks of its chrome (title, live state, command text) stays the page's own context.

:func:`build` is called by ``routes.common.render`` (so a capture sees it) and, for a page drawn some other way, lazily by the template's
``shell_model()`` global (:func:`of_context`)."""
from __future__ import annotations

from typing import Any

from core import menus, themes

#: the chrome modes: full (the console's chrome), bare (no chrome, a page alone), embed (inside another application), print
MODES = ("full", "bare", "embed", "print")
#: the themes the theme menu offers: (id, label); a swatch class is ``swatch-<id>``. The one list is Elements' (``drishti-themes.json``,
#: generated from its token sheet, in the pinned tree); nothing here names a theme
THEMES = themes.THEMES
#: the public navigation (the signed-out top bar): (path with anchor, label, hidden on a narrow screen)
PUBLIC_LINKS = (("/#grammar", "Grammar", True), ("/#pipeline", "Pipeline", True), ("/#capabilities", "Capabilities", True),
                ("/#views", "Views", True), ("/help", "Help", True), ("/about", "About", True))
EMBED_PREFIX = "/embed"


def _get(obj: Any, name: str, default: Any = "") -> Any:
    if isinstance(obj, dict):
        return obj.get(name, default)
    return getattr(obj, name, default)


def _globals(request) -> dict:
    return request.app.state.templates.env.globals


def mode_of(request, ctx: dict) -> str:
    """The chrome mode: what the page asks (``chrome`` in its context, a known mode), else embed under /embed, else full."""
    asked = str(ctx.get("chrome") or "")
    if asked in MODES:
        return asked
    return "embed" if request.url.path.startswith(EMBED_PREFIX) else "full"


def _brand(request, ctx: dict) -> dict:
    g = _globals(request)

    def pick(key: str) -> str:
        return str(ctx.get(key) if ctx.get(key) is not None else g.get(key, "") or "")
    product = pick("PRODUCT")
    short = pick("PRODUCT_SHORT") or (product.split() or [""])[0]   # blank in the configuration: the product's first word (one word: itself)
    return {"product": product, "product_short": short, "tagline": pick("TAGLINE"), "copyright": pick("COPYRIGHT"), "notice": pick("NOTICE"),
            "owner": pick("OWNER"), "logo": pick("LOGO"), "favicon": pick("FAVICON"), "apple_touch_icon": pick("APPLE_TOUCH_ICON"),
            "default_theme": pick("DEFAULT_THEME")}


def _user(request, ctx: dict) -> dict:
    """The signed-in person and their powers, as the server decided them (an administrator is the server's answer, never a role name here)."""
    me, g = ctx.get("me"), _globals(request)
    settings = ctx.get("settings") or {}
    zone = settings.get("clockZone") if isinstance(settings, dict) else None
    roles = sorted(str(r) for r in (_get(me, "roles", ()) or ())) if me else []
    display = str(_get(me, "display", "") or "") if me else str(g.get("USER", "") or "")
    links = [{"id": "account", "href": "/account", "icon": "person-circle", "label": "My account"},
             {"id": "settings", "href": "/account#settings", "icon": "sliders", "label": "Settings"}]
    if me:
        links.append({"id": "home", "href": "/home", "icon": "house-heart", "label": "Your Home (by role)"})
    bi = ctx.get("bi_me") or {}
    return {"signed_in": bool(me), "auth_enabled": bool(ctx.get("AUTH_ENABLED")), "user": str(_get(me, "user", "") or "") if me else "",
            "display": display, "initial": (display or "?")[:1].upper(), "desk": str(_get(me, "desk", "") or "") if me else str(g.get("DESK", "") or ""),
            "roles": roles, "admin": bool(_get(me, "is_admin", False)) if me else False, "must_change": bool(_get(me, "must_change", False)) if me else False,
            "powers": {"bi": sorted(str(p) for p in (bi.get("powers") or [])) if isinstance(bi, dict) else []},
            "clock": {"tz": str(zone or g.get("CLOCK_TZ", "") or ""),
                      "label": str(zone.split("/")[-1].replace("_", " ")) if zone else str(g.get("CLOCK_LABEL", "") or "")},
            "links": links}


def _menu_dict(request, ctx: dict, path: str) -> list[dict]:
    """The top bar's menus with each item decided and marked current (the path is the item's address, or starts with its ``match``)."""
    out = []
    for label, icon, columns in menus.top_bar(request, ctx):
        cols, active = [], False
        for title, items in columns:
            drawn = []
            for href, i, lab, desc, match, cmd in items:
                on = path == href or bool(match and path.startswith(match))
                active = active or on
                drawn.append({"href": href, "icon": i, "label": lab, "desc": desc, "match": match or "", "cmd": cmd, "active": on,
                              "fill": bool(cmd and href.startswith("/t?cmd="))})
            cols.append({"title": title, "items": drawn})
        out.append({"label": label, "icon": icon, "columns": cols, "active": active})
    return out


def _servers(ctx: dict) -> dict:
    def one(s) -> dict:
        return {"id": _get(s, "id"), "name": _get(s, "name"), "url": _get(s, "url"), "color": _get(s, "color")}
    current = ctx.get("SERVER")
    return {"current": one(current) if current else None, "list": [one(s) for s in (ctx.get("SERVERS") or [])]}


def _packs(ctx: dict) -> list[dict]:
    return [{"name": _get(p, "name"), "title": _get(p, "title") or _get(p, "name"), "description": _get(p, "description"),
             "active": bool(_get(p, "active", False))} for p in (ctx.get("pack_switcher") or [])]


def _footer(request, ctx: dict, brand: dict) -> dict:
    g = _globals(request)
    about = g["server_about"]() if "server_about" in g else {}
    notice = _get(about, "notice", "") or brand["notice"]
    return {"tagline": brand["tagline"], "name": brand["product"], "version": _get(about, "version", ""), "links": menus.footer(request),
            "fine": brand["copyright"], "notice": str(notice or "")}


def _notices(request) -> list[dict]:
    g = _globals(request)
    text = g["server_notice"]() if "server_notice" in g else ""
    return [{"id": "server-older", "kind": "warn", "text": text}] if text else []


def _business_date(ctx: dict) -> dict:
    bd = ctx.get("business_date") or {}
    asof = ctx.get("asof") or "live"
    return {"asof": asof, "live": asof == "live", "known_at": ctx.get("known_at") or "", "calendar": bd.get("calendar") or "NY",
            "zone": bd.get("zone") or "", "current": bd.get("current") or "", "selected": bd.get("selected") or "",
            "earliest": bd.get("earliest") or "", "holidays": list(bd.get("holidays") or [])}


def _events(request, ctx: dict, mode: str) -> dict | None:
    """The top bar's Events button (core/events_join.py): None unless the instance joined Drishti Events and someone is signed in."""
    events = getattr(request.app.state, "events", None)
    return events.page(ctx.get("me"), mode) if events is not None else None


def build(request, ctx: dict) -> dict:
    """The shell model of this request; ``ctx`` is the page's template context (the person, the brand, the servers, the business date)."""
    mode = mode_of(request, ctx)
    path = request.url.path
    brand = _brand(request, ctx)
    scope = {"me": ctx.get("me"), "bi_me": ctx.get("bi_me"), "pack_switcher": ctx.get("pack_switcher"), "PRODUCT": brand["product"]}
    chrome = mode in ("full", "print")
    top = _menu_dict(request, {**ctx, **scope}, path) if chrome and ctx.get("me") else []
    tabs = menus.admin_tabs(request, scope) if chrome else []
    rail = menus.bi_rail(request, scope) if chrome else []
    return {"mode": mode, "path": path, "brand": brand, "user": _user(request, ctx), "menus": top, "section_tabs": tabs, "rail": rail,
            "section_label": menus.section_label(path, tabs, rail),
            "footer": _footer(request, ctx, brand), "public_nav": [{"href": h, "label": lab, "narrow_hidden": nar} for h, lab, nar in PUBLIC_LINKS],
            "lens_links": menus.lens_links(request) if chrome else [],
            "switcher": menus.switcher(request) if chrome else {"current": "", "lenses": []}, "servers": _servers(ctx), "packs": _packs(ctx),
            "business_date": _business_date(ctx), "notices": _notices(request), "themes": [{"id": i, "label": lab} for i, lab in THEMES],
            "events": _events(request, ctx, mode),
            "phone": {"menus": [{"label": m["label"], "icon": m["icon"], "active": m["active"]} for m in top],
                      "tabs": [{"id": t["id"], "label": t["label"], "icon": t["icon"], "href": t["href"]} for t in tabs],
                      "tools": ["find", "approvals", "bell", "packs", "theme", "live", "account"]}}


def of_context(ctx: dict) -> dict:
    """What a template's ``shell_model()`` returns: the model ``render`` put in the context, else one built now (and kept on the request)."""
    ready = ctx.get("shell")
    if isinstance(ready, dict):
        return ready
    request = ctx.get("request")
    if request is None:
        return {"mode": "bare", "path": "", "brand": {}, "user": {}, "menus": [], "section_tabs": [], "rail": [], "section_label": "",
                "footer": {"links": []},
                "public_nav": [], "lens_links": [], "switcher": {"current": "", "lenses": []}, "servers": {"current": None, "list": []}, "packs": [], "business_date": {}, "notices": [],
                "themes": [], "phone": {}, "events": None}
    kept = getattr(request.state, "shell_model", None)
    if kept is None:
        kept = build(request, dict(ctx))
        request.state.shell_model = kept
    return kept
