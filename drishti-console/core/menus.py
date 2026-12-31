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

"""The sitemap (config/sitemap.yaml, 2.9.11.e): the top bar's menus, the Admin pages' tab strip, the BI rail, Help's sections, the footer
and the command line's placeholder, as data (docs/guides/ADMIN_GUIDE.md › The design): each item's ``requires:`` and
the edition's (or the person's lens's) ``menus:`` lists decide what one request shows; nothing is kept per person.
Read again when the file changes. The lens items ("Open Drishti World", "Leave Drishti World") are added here, from the lenses the server
offers. An engine's pages live in their task's menu (Risk: VaR, exposure, FRTB-SA) with ``requires: engine:<id>``: drawn when the
engine runs in the cluster and the person's role opens it (the catalogue's ``opens:``); :func:`engine_refused` applies the same rule to
the engine's command words (type-ahead and command line). Switches and status: Admin -> Engines only."""
from __future__ import annotations

from pathlib import Path
from urllib.parse import quote

import re

import yaml

from core import engines, modules, under_construction
from core.edition import Edition
from core.edition_gate import feature_on

_cache: dict[str, tuple[tuple, dict]] = {}


def _merged(kernel: list, extra: list) -> list:
    """The kernel's menus with the modules' (their manifests' ``console.menus``) after Views: a module's menu of a new id joins; one of
    an id already there adds its columns to it (the one Markets menu: market_data's, with capital-markets' and economy's columns)."""
    out = [dict(m) for m in kernel]
    at = next((i + 1 for i, m in enumerate(out) if m.get("id") == "views"), 0)
    for m in [m for m in extra if m.get("label")] + [m for m in extra if not m.get("label")]:   # each menu itself, then the columns others add
        have = next((x for x in out if x.get("id") == m.get("id")), None)
        if have is None:
            out.insert(at, dict(m))
            at += 1
        else:
            have["columns"] = list(have.get("columns") or []) + list(m.get("columns") or [])
    return out


def module_active(request, module_id: str | None, domain: str | None = None) -> bool:
    """Whether a module's menu is drawn for this request: the module is in the running distribution, installed (the server lists it, once
    it has answered), loaded and switched on at this site and for the person (core/modules.py ``module_on``, by its domain module). Read per
    request, so a module that is unloaded, removed or switched off takes its menus with it at once, and one loaded or switched on brings them."""
    if not module_id:
        return True
    eds = request.app.state.editions
    d = eds.distribution
    if not d.all and module_id not in d.modules:
        return False
    if eds.server_modules is not None and module_id not in eds.server_modules:
        return False
    return modules.module_listed(domain or module_id)       # listed: on, theirs and in their Drishti (activation lists, never gates)


def hosted_shown(request, module_id: str) -> bool:
    """Whether a hosted module's own surfaces (its menu, Home cards, gallery visuals) are drawn for this request: the one rule of the
    product's own module menus, :func:`module_active` (in the running distribution, listed by the server, on), so a console of a
    distribution without the module (any distribution) never links pages of it. A lens arranges, never hides."""
    return module_active(request, module_id)


def shown_parts(request) -> list:
    """The hosted modules' console parts this request draws (:func:`hosted_shown`), in module-id order: the one list every module contribution
    (Pivot presets, Knowledge, in-context pages, Admin pages) is read from, so a module that is off or not in the distribution contributes nothing."""
    parts = getattr(request.app.state, "module_parts", None)
    return parts.ordered(lambda mid: hosted_shown(request, mid)) if parts is not None else []


def _active(request, tagged: dict) -> bool:
    return module_active(request, tagged.get("_module"), tagged.get("_domain"))


def module_menus(editions) -> list[dict]:
    """The modules' own top menus, in the sitemap's form, as the server's installation answer gives them (each module's ``console-menus``,
    from its manifest's ``console.menus``): each tagged with its module (``_module``), its domain (``_domain``) and the name Domains takes
    when it is the one active domain (``_domain_label``). Drawn beside the kernel's sitemap, each only while its module is active."""
    out: list[dict] = []
    for mid, m in sorted(((editions.server_modules or {}) if editions is not None else {}).items()):
        tag = {"_module": mid, "_domain": str(m.get("domain") or mid)}
        if m.get("domain-label"):
            tag["_domain_label"] = str(m["domain-label"])
        out += [{**x, **tag, "columns": [{**c, **tag} for c in x.get("columns") or [] if isinstance(c, dict)]}
                for x in m.get("console-menus") or [] if isinstance(x, dict) and x.get("id")]
    return out


def _spec(console_dir: Path, editions=None) -> dict:
    """The sitemap: the kernel's own pages (config/sitemap.yaml) and the modules' menus from the server's installation answer; read again
    when the file or the answer changes."""
    f = console_dir / "config" / "sitemap.yaml"
    try:
        stamp = (f.stat().st_mtime_ns, getattr(editions, "_digest", None))
    except OSError:
        return {}
    key = f"{f}|{id(editions)}"
    hit = _cache.get(key)
    if hit and hit[0] == stamp:
        return hit[1]
    data = yaml.safe_load(f.read_text(encoding="utf-8")) or {}
    data["menus"] = _merged(data.get("menus") or [], module_menus(editions))
    _cache[key] = (stamp, data)
    return data


def _holds(request, edition: Edition, need: str, ctx: dict) -> bool:
    me = ctx.get("me")
    bi_me = ctx.get("bi_me") or {}
    if need == "admin":
        return bool(me and me.is_admin)
    if need == "bi":
        return bool(bi_me.get("enabled"))
    if need == "bi-admin":
        return "bi-admin" in (bi_me.get("powers") or [])
    if need == "designer":
        return bool(request.app.state.settings.get("ui.designer", False))
    if need == "edition":
        return edition.active
    if need == "genui":                                          # the server serves GenUI (drishti.genui.enabled): My boards
        from core import genui
        return genui.is_on(request)
    kind, _, value = need.partition(":")
    if kind == "feature":
        return feature_on(request, edition, value)
    if kind == "word":
        return edition.word_on(value)
    if kind == "admin-page":
        return edition.admin_page_shown(value)
    if kind == "pack":
        return value in {p.get("name") for p in (ctx.get("pack_switcher") or []) if p.get("active", True)}
    if kind == "cmd":                                            # offered, and served: a pack's command only while a pack that has it is on
        return edition.typed_shown(value) and _pack_command_on(request, value)
    if kind == "route":
        return _has_route(request, value)
    if kind == "engine":                                         # requires: engine:frtb-sa (ADMIN_GUIDE.md 5.2): it runs and the role opens it
        return engines.engine_available(value) and engine_opened(request, value)
    if kind == "module":                                         # requires: module:sample (KERNEL_AND_MODULES.md: on for this person)
        return modules.module_listed(value)
    return True


def _pack_command_on(request, text: str) -> bool:
    """Whether a command that belongs to a pack (its code or one of its mnemonics) has a pack that loads, as the server's installation
    answer says (its ``commands``, THIN_CONSOLE_DESIGN.md 3.2): the US equities pack, listed by its module but not enabled, takes its USEQ
    entry out of the menus, as the server then answers "cannot read command". A command no pack names (a console word, a module function)
    holds, and so does every command before the server's first answer (nothing is guessed from files)."""
    head = str(text or "").split()[0].upper() if str(text or "").split() else ""
    facts = getattr(request.app.state, "server_facts", None)
    need = facts.command(head) if head and facts is not None else None
    return need is None or bool(need.get("loaded"))


def holds(request, need: str, ctx: dict) -> bool:
    """Whether one sitemap requirement word holds for this request (the Build home's object types use the same words)."""
    return _holds(request, _edition(request), need, ctx)


def _has_route(request, path: str) -> bool:
    """Whether the server answers a page at ``path`` (a menu item for a page this build does not hold is not drawn)."""
    paths = getattr(request.app.state, "menu_route_paths", None)
    if paths is None:
        paths = _route_paths(request.app.routes)
        request.app.state.menu_route_paths = paths
    return path in paths


def _route_paths(routes, prefix: str = "") -> set[str]:
    """Every path the app answers. A FastAPI that keeps an included router whole (0.142: ``_IncludedRouter``, no ``path`` of its own)
    is walked into, with its prefix; an older one lists each route with its path."""
    out: set[str] = set()
    for r in routes:
        inner = getattr(r, "original_router", None)
        if inner is not None:
            ctx = getattr(r, "include_context", None)
            out |= _route_paths(getattr(inner, "routes", []) or [], prefix + str(getattr(ctx, "prefix", "") or "") + str(getattr(inner, "prefix", "") or ""))
        elif getattr(r, "path", None) is not None:
            out.add(prefix + str(r.path))
    return out


def _href(it: dict) -> str:
    """An item's link: its ``href``; else its ``cmd`` run as typed (``/go?q=VAR BANK <GO>``); else its ``fill`` put in the command line for
    the person to finish (``/t?cmd=EXP CPTY``, the top bar's script fills the line in place)."""
    if it.get("href"):
        return str(it["href"])
    if it.get("cmd"):
        return "/go?q=" + quote(f"{it['cmd']} <GO>")
    if it.get("fill"):
        return "/t?cmd=" + quote(str(it["fill"]))
    return "#"


def _menu_order(edition: Edition, menus: list) -> list:
    """The top menus in the order drawn. The distribution's ``menus.top`` names them by id, in order (a menu it does not name is not
    drawn); without one, every menu of the file in its order except the subject menus (``subject: true``) and the personal ones (unless
    ``without-lens: true``: Risk, the home of the engines' pages, is in the full product's bar too). A lens only arranges: the menus its
    ``menus.top`` names come first, in its order (a subject menu it names is drawn too, where the distribution names no list), then the
    rest as they were; it never takes a menu out."""
    by_id = {str(m.get("id") or ""): m for m in menus}
    top = edition.filtering.menu("top")
    if top is None:
        base = [m for m in menus if not m.get("personal")]
    else:
        base = [by_id[i] for i in top if i in by_id]
    return [m for m in base if not _in_another(m)]


def _in_another(menu: dict) -> bool:
    """Whether a menu is drawn inside another (never as a top menu of its own): a module's menu is a column of Domains, and a menu
    with ``folded: true`` (BI, Build) is a part of Create."""
    return bool(menu.get("folded") or menu.get("_module"))


def _domain_order(edition: Edition, menus: list) -> list:
    """The module menus of the sitemap in the order Domains draws them: in a lens, those its ``menus.top`` names first, in its order
    (a lens only arranges and never takes a menu out), then the rest as the manifests gave them."""
    gathered = {str(g) for m in menus for g in m.get("gather") or []}          # drawn once, as columns of the menu that gathers them
    mine = [m for m in menus if m.get("_module") and m.get("label") and m.get("id") not in gathered]
    named = (edition.menu("top") or []) if edition.lens else []
    first = [m for i in named for m in mine if m.get("id") == i]
    return first + [m for m in mine if m not in first]


def _columns(menu: dict, menus: list) -> list:
    """A menu's columns: those of the menus it gathers (``gather: [ids]``, in order: one Markets menu over Curves, Volatility, FX and
    Credit without a second copy of their items), then its own."""
    by_id = {str(m.get("id") or ""): m for m in menus}
    out = [c for g in menu.get("gather") or [] for c in (by_id.get(str(g)) or {}).get("columns") or []]
    return out + list(menu.get("columns") or [])


def _text(s, fill: dict) -> str:
    out = str(s or "")
    for k, v in fill.items():
        out = out.replace("{" + k + "}", str(v))
    return out


def _edition(request) -> Edition:
    return getattr(request.state, "edition", None) or request.app.state.editions.instance


def lens_links(request) -> list[dict]:
    """The lens links for this person: "Open <title>" for each lens the server offers (drishti.lenses: risk,world gives two); inside one,
    "Leave <title>" first (not for the distribution's starting lens: leaving another returns to it), then "Switch to <title>" for each
    other lens (opening it switches)."""
    editions = request.app.state.editions
    if getattr(request.state, "identity", None) is None:
        return []
    _hook = request.app.state.settings.get("lens.roles") or {}   # who sees the link: role-based access later (read, not wired)
    del _hook
    current = _edition(request)
    out = [{"href": "/lens/leave", "label": f"Leave {current.title}", "leave": True, "name": current.name}] \
        if current.lens and current.name != editions.default_lens else []
    verb = "Switch to" if current.lens else "Open"
    out += [{"href": f"/lens/{n}", "label": f"{verb} {e.title}", "leave": False, "name": n} for n, e in sorted(editions.lenses.items())
            if (n != current.name or not current.lens) and not engines.lens_hidden(n)   # a lens whose engine runs nowhere (MR cube)
            and modules.lens_listed(n) and not _lens_gone(request, n)]                     # or whose module went (KERNEL_AND_MODULES.md 12.3)
    return out


def switcher(request) -> dict:
    """What the module switcher in the bar draws first (drishti-modules' ModuleSwitcher): the current lens or product by title and the lenses the person
    may open, each with the address that opens it (the same lens links as ``lens_links``, one control: the person's modules are fetched when it opens)."""
    editions = request.app.state.editions
    if getattr(request.state, "identity", None) is None:
        return {"current": "", "lenses": []}
    current = _edition(request)
    lenses = []
    if current.lens and current.name != editions.default_lens:      # leaving a lens returns to the product, the first entry
        lenses.append({"id": "leave", "title": editions.instance.title, "href": "/lens/leave", "current": False})
    for n, e in sorted(editions.lenses.items()):
        if engines.lens_hidden(n) or _lens_gone(request, n):
            continue
        lenses.append({"id": n, "title": e.title, "href": f"/lens/{n}", "current": bool(current.lens and n == current.name)})
    return {"current": current.title, "lenses": lenses}


def _lens_gone(request, name: str) -> bool:
    parts = getattr(request.app.state, "module_parts", None)
    return parts is not None and parts.gone_lens(name) is not None


def _lens_desc(lens) -> str:
    """A lens link's line under its name: what the edition is about (its description), so two lenses read apart in the menu."""
    about = str((lens.spec.get("description") if lens is not None else "") or "").strip()
    return f"{about}: your own view; nothing is secured by it" if about else "Focus your own view on this edition; nothing is secured by it"




def engine_opened(request, engine_id: str) -> bool:
    """Whether the server opens the engine for this person (their answer's ``engines-opened``: the catalogue's ``opens:`` evaluated on the
    server, THIN_CONSOLE_DESIGN.md step S4): the one rule of the engine's pages in the menus (``requires: engine:<id>``) and of its
    command words (:func:`engine_refused`). Nobody signed in, or no answer yet: none opened."""
    if getattr(request.state, "identity", None) is None:
        return False
    return engine_id in ((getattr(request.state, "person", None) or {}).get("engines-opened") or ())


def engine_refused(request, text: str) -> dict | None:
    """The engine (its catalogue entry) whose command words start the typed text and that this person's role does not open, or None:
    the command line refuses it and the type-ahead leaves it out, by the same rule as the engine's pages in the menus (:func:`engine_opened`)."""
    e = engines.engine_of(text)
    return e if e is not None and not engine_opened(request, str(e.get("id") or "")) else None


def refusal_for_role(e: dict) -> str:
    """The calm words the command line says when a person types the command of an engine their role does not open."""
    return f"{e.get('title') or e.get('id')} is not opened for your role; ask an administrator."


def suggestions_opened(request, items: list) -> list:
    """The type-ahead's suggestions without those of an engine the person's role does not open (a suggestion's ``complete`` or
    ``mnemonic`` starting with the engine's words)."""
    if not isinstance(items, list):
        return items
    return [s for s in items if not (isinstance(s, dict) and engine_refused(request, str(s.get("complete") or s.get("mnemonic") or "")))]


def _domain_hidden(*tagged: dict) -> bool:
    """The innermost ``domain:`` tag of an item, its column and its menu (core when none says), and whether that module is off."""
    for t in tagged:
        if isinstance(t, dict) and t.get("domain"):
            return modules.tag_unlisted(str(t["domain"]))
    return False


def _items(request, edition: Edition, mid: str, col: dict, ctx: dict, fill: dict, menu: dict | None = None) -> list:
    """A column's items this request shows; inside a lens, those its ``menus.<menu>`` names first, in its order (nothing left out)."""
    by_id = {str(it.get("id") or ""): it for it in col.get("items") or []}
    order = edition.arranged(mid, list(by_id)) if edition.lens else list(by_id)
    items = []
    for it in [by_id[i] for i in order]:
        if _domain_hidden(it, col, menu or {}):                    # a domain module that is off: its entries are not drawn
            continue
        if not all(_holds(request, edition, str(n), ctx) for n in it.get("requires") or []):
            continue
        if not edition.menu_shown(mid, str(it.get("id") or "")) or engines.menu_hidden(str(it.get("id") or "")):
            continue
        uc = under_construction.of(request)                        # docs/admin/UNDER_CONSTRUCTION.md: hidden, or with the chip
        if uc.menu_hidden(str(it.get("id") or "")):
            continue
        items.append((_href(it), it.get("icon"), uc.menu_label(str(it.get("id") or ""), _text(it.get("label"), fill)), _text(it.get("desc"), fill),
                      it.get("match"), str(it.get("cmd") or it.get("fill") or "")))
    return items


def top_bar(request, ctx: dict) -> list:
    """The menus as the template draws them: ``[(label, icon, [(column title, [(href, icon, label, desc, match, cmd)])])]``; ``cmd`` is the
    command shown beside an item's label (its ``cmd`` or ``fill``), blank for an item without one."""
    edition = _edition(request)
    g = request.app.state.templates.env.globals
    fill = {"product": ctx.get("PRODUCT") or g.get("PRODUCT", ""), "tutorials": g.get("TUTORIALS_WORD", "")}
    out = []
    every = _spec(_console_dir(request), request.app.state.editions).get("menus") or []
    hosted = _hosted_menus(request)                             # the hosted modules' entries (plugin.yaml menus:), by menu
    for menu in _menu_order(edition, every):
        mid = str(menu.get("id") or "")
        if menu.get("domains"):                                 # Domains: the module menus, each a column of it
            drawn = _domains(request, edition, menu, every, hosted, ctx, fill)
            if drawn is not None:
                out.append(drawn)
            continue
        columns = list(hosted.pop(mid, []))
        if _domain_hidden(menu) or not _active(request, menu):  # a module's menu: only while its module is active (absent otherwise)
            continue
        for col in _columns(menu, every):                       # an item of a gathered column is filtered as the gathering menu's
            if not _active(request, col):                       # a column another module adds to this menu: only while it is active
                continue
            items = _items(request, edition, mid, col, ctx, fill, menu)
            if mid == "views" and col is (menu.get("columns") or [None])[-1]:
                for link in lens_links(request):                # the lenses: one link each, in Views (and on Home)
                    items.append((link["href"], "box-arrow-left" if link["leave"] else "eye", link["label"],
                                  "Back to the full product" if link["leave"] else
                                  _lens_desc(request.app.state.editions.lenses.get(link["name"])), None, ""))
            if items:
                columns.append((_text(col.get("title"), fill), items))
        if columns:
            out.append((_text(menu.get("label"), fill), menu.get("icon"), columns))
    for mid, columns in hosted.items():                         # a module's own menu: its title, after the product's
        out.append((columns[0][0], "puzzle", columns))
    return out


def _domains(request, edition: Edition, menu: dict, every: list, hosted: dict, ctx: dict, fill: dict):
    """The Domains menu, from the manifests alone: a column for each menu a module brought (Blotter, Risk, Markets, Economies ...), drawn
    while its module is active and the person's role and the sitemap's ``requires:`` allow its items. A menu of several columns keeps
    each as ``<menu> · <column>``; one with a single column is titled with the menu. With one domain active the menu is named after it
    (``console.domain-label`` of its manifest, else the domain's name), and with none it is not drawn."""
    columns: list = []
    by_title: dict[str, int] = {}
    domains: dict[str, str] = {}
    for m in _domain_order(edition, every):
        if _domain_hidden(m) or not _active(request, m):
            continue
        mid = str(m.get("id") or "")
        own = [(str(c.get("title") or ""), c) for c in _columns(m, every) if _active(request, c)]
        drawn = [(t, _items(request, edition, mid, c, ctx, fill, m)) for t, c in own]
        drawn = [(t, items) for t, items in drawn if items]
        extra = hosted.pop(mid, [])
        label = _text(m.get("label"), fill)
        several = len({t for t, _ in drawn + list(extra)}) > 1
        for t, items in drawn + list(extra):
            title = label if not several or not t or t == label else f"{label} · {t}"
            if title in by_title:                                # two modules add a column of one title to a menu: one column
                columns[by_title[title]][1].extend(items)
            else:
                by_title[title] = len(columns)
                columns.append((title, list(items)))
        if drawn or extra:
            d = str(m.get("domain") or m.get("_domain") or mid)
            domains[d] = str(m.get("_domain_label") or domains.get(d) or "")
    for hid in list(hosted):                                    # a hosted module's own menu (plugin.yaml menus:): a column of Domains too
        for title, items in hosted.pop(hid):
            columns.append((title, items))
            domains[hid] = title
    if not columns:
        return None
    named = getattr(getattr(edition, "distribution", None), "domains_label", None) or getattr(edition, "domains_label", None)
    if named:                                                   # the distribution names the menu itself (menus: domain:): one domain to the person
        return (str(named), menu.get("icon"), columns)
    if len(domains) == 1:
        (domain, name), = domains.items()
        return (name or domain.replace("-", " ").replace("_", " ").title(), menu.get("icon"), columns)
    return (_text(menu.get("label"), fill), menu.get("icon"), columns)


def _hosted_menus(request) -> dict[str, list]:
    """The hosted modules' menu entries (core/module_parts.py; ``menus:`` of a plugin.yaml format 2), each module a column of the menu its
    entries name (``menu:``; a menu the product lacks is the module's own): ``{menu id: [(title, [item...])]}``. Only modules on are listed,
    so a module that goes takes its entries with it, and only modules of the running distribution (:func:`hosted_shown`)."""
    parts = getattr(request.app.state, "module_parts", None)
    out: dict[str, list] = {}
    for p in parts.snapshot.parts.values() if parts is not None else []:
        if not p.menus or not hosted_shown(request, p.id):
            continue
        by_menu: dict[tuple[str, str], list] = {}
        for m in p.menus:                                       # ``column:`` names the column of the menu (else the module's title)
            href = parts.href(m)                                # the server's doors table; empty: the door is missing, drawn disabled with why
            by_menu.setdefault((str(m.get("menu") or p.id), str(m.get("column") or p.title)), []).append(
                (href, m.get("icon") or "puzzle", str(m["label"]), str(m.get("desc") or "") if href else "Not available: " + parts.why_not(m), None,
                 str(m.get("cmd") or "")))
        for (mid, column), items in by_menu.items():
            out.setdefault(mid, []).append((column, items))
    return out


def footer(request) -> list[dict]:
    """The footer's links: each names an item of the menus (``item:``), drawn with that item's address and icon and its own shorter label."""
    edition = _edition(request)
    spec = _spec(_console_dir(request), request.app.state.editions)
    every = item_index(spec)
    out = []
    for f in spec.get("footer") or []:
        it = every.get(str(f.get("item") or ""))
        if it is not None and edition.menu_shown("footer", str(f.get("id") or "")):
            out.append({"id": f.get("id"), "href": _href(it), "icon": it.get("icon"), "label": f.get("label") or it.get("label")})
    return out


# ---- the sitemap's other surfaces: the Admin strip, the BI rail, Help's sections ------------------------------------------------------

def item_index(spec: dict) -> dict[str, dict]:
    """Every item of every menu by its id (the guard holds the ids unique)."""
    return {str(it.get("id")): it for m in spec.get("menus") or [] for c in m.get("columns") or [] for it in c.get("items") or [] if it.get("id")}


def _strip(request, ctx: dict, menu_id: str, rail_only: bool) -> list[dict]:
    """A menu drawn as a strip (the Admin tabs, the BI rail): its items in order, then its ``also:`` items, each as the top bar would
    filter it (requires, the edition's lists, the under-construction registry, engines off). ``[{id, tab, href, icon, label, desc}]``."""
    spec = _spec(_console_dir(request), request.app.state.editions)
    menu = next((m for m in spec.get("menus") or [] if m.get("id") == menu_id), None)
    if menu_id == "admin":                                      # the modules' Admin pages: tabs after the kernel's, for an administrator only
        menu = dict(menu or {"id": "admin"})
        menu["columns"] = list(menu.get("columns") or []) + [
            {"items": [{"id": f"{p.id}-admin-{a['id']}", "href": p.admin_href(a), "icon": a["icon"], "label": a["label"], "desc": a["desc"], "tab": a["id"],
                        "requires": ["admin", f"admin-page:{a['id']}"]} for a in p.admin_pages]} for p in shown_parts(request) if p.admin_pages]
    if menu is None:
        return []
    edition = _edition(request)
    g = request.app.state.templates.env.globals
    fill = {"product": ctx.get("PRODUCT") or g.get("PRODUCT", ""), "tutorials": g.get("TUTORIALS_WORD", "")}
    every = item_index(spec)
    own = [it for c in menu.get("columns") or [] for it in c.get("items") or [] if not (rail_only and it.get("rail") is False)]
    out = []
    for it in own + [every[i] for i in menu.get("also") or [] if i in every]:
        drawn = _items(request, edition, menu_id, {"items": [it]}, ctx, fill)
        if drawn:
            href, icon, label, desc, match, _cmd = drawn[0]
            out.append({"id": str(it.get("id")), "tab": str(it.get("tab") or it.get("id")), "href": href, "icon": icon, "label": label,
                        "desc": desc, "match": match or ""})
    return out


def admin_tabs(request, ctx: dict) -> list[dict]:
    """The tab strip of every Admin page: the Admin menu's items, then its ``also:`` (BI settings, My account)."""
    return _strip(request, ctx, "admin", rail_only=False)


def bi_rail(request, ctx: dict) -> list[dict]:
    """The BI rail (the platform's Models, Datasets, Notebook and Data prep pages): the bi menu's items but those with ``rail: false``, then its ``also:`` (the Pivot, the Build home). The rupaka module's pages (catalogue, workspaces, designer) carry ``module:rupaka`` and are drawn only while it is on."""
    return _strip(request, ctx, "bi", rail_only=True)


#: the name of each strip as the console's own pages give it (the accessible name of the Admin tabs and of the BI rail)
SECTION_LABELS = {"admin": "Administration", "bi": "Business intelligence"}


def section_label(path: str, tabs: list[dict], rail: list[dict]) -> str:
    """The name of the section the page at ``path`` is in, when it is one of the strips' pages: the Admin tabs ("Administration") or the BI rail
    ("Business intelligence"); the empty string for any other page (the Shell then says its default). The page is in a strip when it is one of
    its items' addresses or under its ``match``."""
    def within(items: list[dict]) -> bool:
        return any(path == i.get("href") or (i.get("match") and path.startswith(i["match"])) or path.startswith(str(i.get("href") or "\0").rstrip("/") + "/")
                   for i in items)
    if within(tabs):
        return SECTION_LABELS["admin"]
    return SECTION_LABELS["bi"] if within(rail) else ""


def help_sections(console_dir: Path) -> list[dict]:
    """Help's sections in order (``help-sections:``): ``{id, name, icon, blurb, roles, domain}``."""
    from core import modules
    return modules.help_heads([dict(s) for s in _spec(console_dir).get("help-sections") or [] if isinstance(s, dict) and s.get("id")])


def spec_of(console_dir: Path, editions=None, parts=()) -> dict:
    """The sitemap as read (for the guard and the Build home): the kernel's pages with the modules' menus of ``editions``'s installation
    answer (an app's :class:`core.edition.Editions`; none: the kernel's pages only), and with ``parts`` (the hosted modules' console parts that
    are on) their menu entries (``menus:`` of a plugin.yaml, each a column of the menu it names), their Admin pages (items of the admin menu)
    and their ``in-context:`` pages; an address the kernel already lists keeps the kernel's."""
    spec = _spec(console_dir, editions)
    if not parts:
        return spec
    spec = {**spec, "menus": [{**m, "columns": [dict(c) for c in m.get("columns") or []]} for m in spec.get("menus") or []],
            "in-context": dict(spec.get("in-context") or {})}
    for p in parts:
        by_menu: dict[tuple[str, str], list] = {}
        for m in p.menus:
            by_menu.setdefault((str(m.get("menu") or p.id), str(m.get("column") or p.title)), []).append(
                {"id": str(m.get("id") or f"{p.id}-{re.sub(r'[^a-z0-9]+', '-', str(m['label']).lower()).strip('-')}"), "href": _href_of(p, m),
                 "icon": m.get("icon") or "puzzle", "label": str(m["label"]), "desc": str(m.get("desc") or ""), "domain": p.id,
                 **({"cmd": str(m["cmd"])} if m.get("cmd") and not m.get("route") and not m.get("href") else {})})
        for a in p.admin_pages:
            by_menu.setdefault(("admin", p.title), []).append({"id": f"{p.id}-admin-{a['id']}", "href": p.admin_href(a), "icon": a["icon"], "label": a["label"],
                                                              "desc": a["desc"], "tab": a["id"], "domain": p.id, "requires": ["admin"]})
        for (mid, column), items in by_menu.items():
            menu = next((x for x in spec["menus"] if x.get("id") == mid), None)
            if menu is None:
                menu = {"id": mid, "label": p.title, "columns": []}
                spec["menus"].append(menu)
            menu["columns"].append({"title": column, "domain": p.id, "items": [it for it in items if it.get("href") or it.get("cmd")]})
        for addr, why in p.in_context.items():
            spec["in-context"].setdefault(addr, why or f"the {p.title} module")
    return spec


def _href_of(part, item: dict) -> str:
    """A module menu entry's address as the sitemap lists it: the server's doors table (none when the door is missing; a ``cmd`` entry carries
    the command)."""
    d = part.door(item)
    return "" if d is None or d.get("state") == "missing" or (item.get("cmd") and not item.get("route") and not item.get("href")) \
        else str(d.get("address") or "")


def placeholder(request) -> str:
    edition = _edition(request)
    if edition.lens and edition.placeholder:
        text = edition.placeholder
    else:
        text = str(request.app.state.settings.get("ui.placeholder") or _spec(_console_dir(request), request.app.state.editions).get("placeholder") or "")
    return shown_examples(text, edition.typed_shown)


def shown_examples(text: str, shown) -> str:
    """The command line's placeholder with only the examples this person may type (``TRD MX-1, ECON CAN …  then <GO>`` with the trades'
    module off: ``ECON CAN …  then <GO>``); none left: blank."""
    head, dots, tail = text.partition("…")
    items = [x.strip() for x in head.split(",") if x.strip()]
    kept = [x for x in items if shown(x)]
    if len(kept) == len(items):
        return text
    return (", ".join(kept) + " " + dots + tail) if kept else ""


def _console_dir(request) -> Path:
    return Path(__file__).resolve().parent.parent
