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

"""Help centre (catalogue, guides, search) and the About page."""
from __future__ import annotations

import asyncio
from pathlib import Path

from fastapi import APIRouter, Request
from fastapi.responses import RedirectResponse, Response
from markupsafe import Markup

from core import under_construction
from core.backend import BackendError, drs_message
from core.search import help_pages
from core.edition import by_module
from routes.common import ident, library, render

router = APIRouter(include_in_schema=False)
ROOT = Path(__file__).resolve().parent.parent.parent


def _edition(request):
    return getattr(request.state, "edition", None) or request.app.state.editions.instance


def shown(edition, guide) -> bool:
    """Whether the edition (or the person's lens) keeps a guide (LENSES.md › The design): its section listed (help.categories,
    a section's id), a Knowledge page or pack guide about one of its packs (help.knowledge for Knowledge
    pages, packs.enabled for pack guides), and an unlisted document only
    when the edition does not refuse them (help.unlisted-slugs: refuse). Without an edition: every guide. A lens hides nothing: its
    distribution answers."""
    edition = getattr(edition, "filtering", edition)
    if not edition.active:
        return True
    cats = edition.help_categories()
    if cats is not None and guide.category not in set(cats):
        return False
    if not guide.listed and edition.refuse_unlisted:
        return False
    domains = edition.help_domains() if hasattr(edition, "help_domains") else None
    if domains is not None and not guide.packs:                  # a distribution: its modules' guides and the kernel's (KERNEL_AND_MODULES.md)
        module = _guide_module(guide)
        if module and module != "core" and module not in domains:
            return False
    if guide.packs:
        wanted = edition.knowledge_packs() if guide.category == "knowledge" else by_module(edition._get("packs.enabled"))
        if isinstance(wanted, list) and not set(guide.packs) & {str(p) for p in wanted}:
            return False
    return True


def _me(request):
    return getattr(request.state, "identity", None)


def visible(request, guide) -> bool:
    """Whether this person, in this edition, sees a guide: the edition keeps it (:func:`shown`), the guide's ``roles:`` let them
    (help.yaml; ``roles: [admin]`` for an internal page such as the competitive analysis) and its engine runs in the cluster (help.yaml
    ``engine:``). Help is documentation, not data: a running engine's pages are open to anyone who can open Help, whatever the Engines
    menu's ``opens:`` say. A guide they may not see is not listed, not found by search and not reached by its address (404)."""
    return guide.permits(_me(request)) and shown(_edition(request), guide) and _engine_on(guide) and _module_on(guide) and _packs_on(request, guide)


def _packs_on(request, guide) -> bool:
    """A page that names its pack (help.yaml ``pack:``) follows that pack's switch: it is shown only while the pack is on on the server
    (Admin → Artifacts; the server's answer to the person lists no pack that is off). Before the server has answered, nothing is hidden."""
    if not guide.pack:
        return True
    on = (getattr(request.state, "person", None) or {}).get("enabled-packs")
    return on is None or guide.pack in on


def _module_on(guide) -> bool:
    """A guide of a domain module that is off for the person is not shown (KERNEL_AND_MODULES.md: Help too): its module is its engine's
    (help.yaml ``engine:``, the module's plugin.yaml ``engines:``), else its own (help.yaml ``domain:``), else its Help section's
    (sitemap.yaml ``help-sections[].domain``, a module's section: the module)."""
    from core import modules
    return not modules.tag_hidden(_guide_module(guide))


def _guide_module(guide) -> str:
    """The domain module a guide belongs to: its engine's, else its own (help.yaml ``domain:``), else its Help section's."""
    from core import modules
    module = modules.module_of_engine(guide.engine) if guide.engine else None
    return module or guide.domain or _section_domains().get(str(guide.category or ""), "")


def _section_domains() -> dict[str, str]:
    """Each Help section's domain module (sitemap.yaml ``help-sections``: ``domain:``; core when not said)."""
    from core import menus
    return {str(c.get("id")): str(c.get("domain") or "") for c in menus.help_sections(Path(__file__).resolve().parent.parent)}


def _engine_on(guide) -> bool:
    """A guide about a compute engine that runs on no server of the cluster is not shown (help.yaml engine:, the catalogue's help:)."""
    from core import engines
    return (not guide.engine or engines.engine_available(guide.engine)) and not engines.help_hidden(guide.slug)


def status(request, guide) -> str:
    """How a section's page draws a guide: ``on`` (a link), ``off`` (an administrator's greyed row: the guide's engine runs on no server;
    everyone else never sees it) or blank (left out)."""
    if visible(request, guide):
        return "on"
    me = _me(request)
    if (me is not None and me.is_admin and not _engine_on(guide) and guide.permits(me)
            and shown(_edition(request), guide)):
        return "off"
    return ""


def _section_open(request, section: dict) -> bool:
    """A section with ``roles:`` (Internal) only for an administrator or a person holding one of them."""
    roles = section.get("roles") or ()
    me = _me(request)
    return not roles or (me is not None and (me.is_admin or bool(set(roles) & set(getattr(me, "roles", ()) or ()))))


def _place(tiles: list, hub: dict, domains: dict) -> list:
    """The tiles with each module's own (those of its domain) at the ``position`` of its Help file ``hub:`` (a number from 0, before or after a
    tile by id; a tile not there, or no position: where it stood, at the end), modules in id order."""
    for mid in sorted(hub):
        pos = hub[mid].get("position")
        mine = [t for t in tiles if domains.get(t["id"]) == mid]
        if pos is None or not mine:
            continue
        rest = [t for t in tiles if domains.get(t["id"]) != mid]
        if isinstance(pos, dict):
            (how, ref), = pos.items()
            at = next((i for i, t in enumerate(rest) if t["id"] == ref), None)
            at = len(rest) if at is None else at + (how == "after")
        else:
            at = min(int(pos), len(rest))
        tiles = rest[:at] + mine + rest[at:]
    return tiles


def sections_for(request, lib) -> list:
    """The sections this person sees, each with only the guides they see (``guides``, ``groups``) and the count of them; a section with
    none left is not drawn (Risk measures while no engine of it runs, for anyone but an administrator)."""
    from core import menus, modules
    out = []
    domains = _section_domains()
    hub = modules.help_hub(menus.shown_parts(request))                # per request: a module this person does not have places nothing
    for c in lib.categories:
        if not _section_open(request, c) or modules.tag_unlisted(domains.get(str(c.get("id") or ""), "")):
            continue
        groups = [{**grp, "guides": [g for g in grp["guides"] if visible(request, g) and not modules.tag_unlisted(_guide_module(g))]} for grp in c["groups"]]
        guides = [g for grp in groups for g in grp["guides"]]
        if guides:
            out.append({**c, "groups": [grp for grp in groups if grp["guides"]], "guides": guides})
    return _place(out, hub, domains)


def _engines_line(request, guides) -> dict:
    """The engines a section's pages are about: those running and, for an administrator, those not (its subtitle)."""
    from core import engines
    ids = list(dict.fromkeys(g.engine for g in guides if g.engine))
    me = _me(request)
    on = [engines.title(e) for e in ids if engines.engine_available(e)]
    off = [engines.title(e) for e in ids if not engines.engine_available(e)] if (me is not None and me.is_admin) else []
    return {"on": on, "off": off}


@router.get("/help")
async def help_index(request: Request):
    """The help centre's front door (mock-up help-hub/A): one search box over all of Help, the most used pages and a tile per section
    with its one line and how many pages this person can open in it."""
    from core import engines

    lib = await library(request)
    secs = sections_for(request, lib)
    from core import menus, modules
    most = []
    mine = [m for _mid, h in sorted(modules.help_hub(menus.shown_parts(request)).items()) for m in h.get("most-used") or []]    # the modules this person has
    for m in [*lib.most_used, *mine]:
        g = lib.guides.get(str(m.get("slug")))
        if g is not None and visible(request, g) and not any(x["slug"] == g.slug for x in most):
            most.insert(min(int(m["position"]), len(most)) if isinstance(m.get("position"), int) else len(most),
                        {"slug": g.slug, "label": str(m.get("label") or g.title), "icon": g.icon})     # a module's entry: at its position in the row, else at the end
    hidden = any(lib.guides.get(s) is not None for e in engines.off() for s in e.get("help") or []) or any(
        g.engine and not engines.engine_available(g.engine) for g in lib.guides.values())
    names = {c["id"]: c["id"] for c in secs}                  # the sections this person sees (a module they do not have is not named to them)
    return render(request, "help/index.html", sections=secs, count=sum(len(c["guides"]) for c in secs), most=most, engines_hidden=hidden,
                  section_names=names, screen="help", competitive=_competitive(request, lib))


@router.get("/help/section/{sid}")
async def help_section(request: Request, sid: str):
    """A section's own page: its pages grouped, every guide beside its tutorial, a search of this section only; an administrator sees
    the pages of an engine that runs nowhere greyed."""
    lib = await library(request)
    sec = lib.section(sid)
    if sec is None or not _section_open(request, sec):
        return render(request, "help/search.html", status_code=404, q=sid.replace("-", " "), hits=[], missing=sid, screen="help")
    groups = []
    for grp in sec["groups"]:
        rows = _rows(request, grp["guides"])
        if rows:
            groups.append({**grp, "rows": rows})
    if not groups:
        return render(request, "help/search.html", status_code=404, q=sid.replace("-", " "), hits=[], missing=sid, screen="help")
    count = sum(1 for grp in groups for r in grp["rows"] for x in (r["guide"], r["pair"]) if x is not None and r["status"] == "on")
    return render(request, "help/section.html", section=sec, groups=groups, count=count,
                  paired=any(r["pair"] for grp in groups for r in grp["rows"]),
                  engines_line=_engines_line(request, sec["guides"]), screen="help")


def _rows(request, guides) -> list:
    """A group's rows: each guide with its tutorial beside it (``pair:``); a tutorial drawn beside its guide has no row of its own."""
    st = {g.slug: status(request, g) for g in guides}
    paired = {g.pair for g in guides if g.pair and st.get(g.slug) and st.get(g.pair)}
    by_slug = {g.slug: g for g in guides}
    rows = []
    for g in guides:
        if not st[g.slug] or g.slug in paired:
            continue
        pair = by_slug.get(g.pair) if g.pair in paired else None
        rows.append({"guide": g, "pair": pair, "status": st[g.slug]})
    return rows


@router.get("/help/search")
async def help_search(request: Request, q: str = "", section: str = ""):
    """Search all of Help, or with ``section`` that section's pages only (its page's search box)."""
    lib = await library(request)
    sec = lib.section(section) if section else None
    if sec is not None and not _section_open(request, sec):
        sec = None
    hits = await help_pages(request, q, section=sec["id"] if sec else "")                    # the one search (core/search.py)
    return render(request, "help/search.html", q=q, hits=hits, section=sec, screen="help")


@router.get("/help/configuration")
async def help_configuration(request: Request, q: str = "", area: str = ""):
    """Help → Configuration: docs/admin/CONFIGURATION.md, searchable by key, environment variable or words, filtered by area (core/settings_page.py).
    The values in effect, and changes to them, are Admin → Configuration's (routes/config_editor_routes.py)."""
    from core.settings_page import areas, searchable

    lib = await library(request)
    g = lib.guides.get("configuration")
    if g is None or not visible(request, g):
        return await help_guide(request, "configuration")
    page = lib.render_whole("configuration")
    me = ident(request)
    body, matched, total = searchable(page["html"], q, area)
    category = _siblings(request, lib, g)
    return render(request, "help/configuration.html", guide=g, page={**page, "html": body}, category=category, q=q, area=area,
                  areas=areas(page["html"]), matched=matched, total=total, admin=bool(me is not None and me.is_admin), screen="help")


@router.get("/what")
async def what(request: Request, q: str = ""):
    """``WHAT`` (routes/terminal_routes.py): alone the Knowledge home; with a term (its long name or a synonym, any case) the term's
    glossary entry on its Knowledge page; with other words a search of the Knowledge pages (docs/knowledge/README.md)."""
    from core.knowledge import CATEGORY, HOME

    lib = await library(request)
    folder = (request.app.state.docs_dir / "knowledge").resolve()
    home = lib.by_file.get(folder / HOME)
    words = " ".join(q.split())
    if not words:
        return RedirectResponse(f"/help/{home}" if home else "/help", status_code=303)
    entry = request.app.state.glossary.find(words)
    slug = lib.by_file.get((entry.folder or folder).resolve() / entry.page) if entry else None
    if entry and slug:
        return RedirectResponse(f"/help/{slug}#{entry.anchor}", status_code=303)
    hits = await help_pages(request, words, category=CATEGORY)
    return render(request, "help/search.html", q=words, hits=hits, knowledge=home or "", screen="help")


@router.get("/help/context/{screen}")
async def help_context(request: Request, screen: str):
    from core import menus, modules
    lib = await library(request)
    # F1 targets: the console's and packs', then those of the modules this person's request draws (the library is shared, so theirs are not in it)
    known = {**{k: v for k, v in modules.help_map("contextual", menus.shown_parts(request)).items() if v.partition("#")[0] in lib.guides}, **lib.contextual}
    slug = lib.address(known.get(screen) or known.get("help") or "using-the-terminal")
    return RedirectResponse(f"/help/{slug}", status_code=303)


@router.get("/help/address")
async def help_address(request: Request, target: str = ""):
    """``slug#anchor`` as the page that holds the anchor (a document that is one page per section): the Help script asks it when an address
    names a heading that is not on the page it opened, so an older ``/help/operations#2-install...`` link still finds its page."""
    from fastapi.responses import JSONResponse

    lib = await library(request)
    return JSONResponse({"href": lib.address(target) if target.partition("#")[0] in lib.guides else target})


@router.get("/help/examples")
async def help_examples(request: Request):
    """The Rachana examples: each one's note, YAML and JSON (collapsible) and a link that opens it in Studio."""
    lib = await library(request)
    g = lib.guides.get("examples")
    if g is None:
        return await help_guide(request, "examples")
    items = [{"name": e.name, "title": e.title, "yaml": e.yaml, "json": e.json,
              "note": lib.fragment(request.app.state.examples.directory / "README.md", e.readme)} for e in request.app.state.examples.all()]
    body = request.app.state.templates.get_template("help/_examples.html").render(examples=items)
    page = {"html": body, "toc": [{"id": e["name"], "name": e["title"], "children": []} for e in items]}
    category = _siblings(request, lib, g)
    return render(request, "help/guide.html", guide=g, page=page, category=category, screen="help")


_PICTURES = {".png": "image/png", ".jpg": "image/jpeg", ".jpeg": "image/jpeg", ".svg": "image/svg+xml", ".gif": "image/gif", ".webp": "image/webp"}


@router.get("/help/files/{path:path}")
async def help_file(request: Request, path: str):
    """A picture a guide in ``docs/`` shows (``docs/guides/img/designer/...``), served from the docs folder and nothing else: only picture
    types, only inside the folder, so a guide can carry screenshots without the console serving the repository."""
    docs = request.app.state.docs_dir.resolve()
    target = (docs / path).resolve()
    if target.suffix.lower() not in _PICTURES or docs not in target.parents or not target.is_file():
        return Response(status_code=404)
    return Response(target.read_bytes(), media_type=_PICTURES[target.suffix.lower()], headers={"Cache-Control": "public, max-age=300"})


@router.get("/help/developer")
async def help_developer(request: Request):
    """Help -> Developer (IMPLEMENTATION_PLAN row 2g): the REST API (OpenAPI), the renderer's API, and the Java and Python API references
    built by tools/api_docs.py (core/api_reference.py), each version the folder holds; the section "Developer: API references" of docs/guides/API_REFERENCE.md below them."""
    from core import api_reference
    from core import render_dist

    lib = await library(request)
    g = lib.guides.get("developer")
    if g is None or not visible(request, g):
        return await help_guide(request, "developer")
    folder = request.app.state.api_docs_dir
    built = api_reference.versions(folder)
    rel = folder.relative_to(ROOT) if ROOT in folder.parents else folder
    openapi = str(request.app.state.settings.get("help.openapi_url", "") or "")
    top = request.app.state.templates.get_template("help/_developer.html").render(
        built=built, folder=str(rel), openapi=openapi, renderer=render_dist.VERSION)
    page = lib.render("developer")
    category = _siblings(request, lib, g)
    return render(request, "help/guide.html", guide=g, page={**page, "html": top + page["html"]}, category=category, screen="help")


@router.get("/help/reference/{path:path}")
async def help_api_file(request: Request, path: str):
    """A file of a built API reference (``/help/reference/<version>/java/drishti-api/index.html``), from the references' folder and nothing else."""
    from core import api_reference

    found = api_reference.file(request.app.state.api_docs_dir, path)
    if found is None:
        return Response("Not built: run python3 tools/api_docs.py build (see Help -> Developer).", status_code=404, media_type="text/plain")
    body, media = found
    return Response(body, media_type=media, headers={"Cache-Control": "public, max-age=300"})


@router.get("/help/{slug}")
async def help_guide(request: Request, slug: str):
    lib = await library(request)
    uc = under_construction.of(request)                              # docs/admin/UNDER_CONSTRUCTION.md: a hidden page is not reached either
    if slug in lib.moved and slug not in lib.guides:                 # a page merged into another: its old address leads there
        return RedirectResponse(f"/help/{lib.moved[slug]}", status_code=301)
    if slug not in lib.guides or not visible(request, lib.guides[slug]) or uc.help_hidden(slug):   # a guide the edition or the person's roles hide is not reached by its address either
        return render(request, "help/search.html", status_code=404, q=slug.replace("-", " "),
                      hits=await help_pages(request, slug.replace("-", " ")), missing=slug, screen="help")
    g = lib.guides[slug]
    page = await asyncio.to_thread(lib.render, slug)               # a big page (the Elements API reference) renders off the event loop, once per source version
    if uc.help_marked(slug):
        page = {**page, "html": Markup('<p class="drishti_uc-banner">') + under_construction.CHIP
                + Markup(" What this page describes depends on work not built yet; its figures are not shown in the console.</p>") + Markup(page["html"])}
    return render(request, "help/guide.html", guide=g, page=page, category=_siblings(request, lib, g), screen="help")


def _siblings(request, lib, guide) -> dict:
    """A guide's section for its breadcrumb and side list: the section with only the pages this person sees."""
    sec = next(c for c in lib.categories if c["id"] == guide.category)
    return {**sec, "guides": [g for g in sec["guides"] if visible(request, g)]}


def _competitive(request, lib) -> bool:
    """The one competitive analysis (help.yaml slug competitive-analysis) is linked only for those who may open it: administrators."""
    g = lib.guides.get("competitive-analysis")
    return bool(g and visible(request, g))


@router.get("/about/competitive")
async def competitive(request: Request):
    """One competitive analysis: the Help guide docs/strategy/COMPETITIVE_ANALYSIS.md (administrators only); the old address leads there."""
    return RedirectResponse("/help/competitive-analysis", status_code=301)


@router.get("/about")
async def about(request: Request):
    info = {}
    try:
        info = await request.app.state.backend.about(getattr(request.state, "identity", None) or request.app.state.auth.service())
    except BackendError as e:
        info = {"error": drs_message(e.code, e.detail, " ")}
    lib = await library(request)
    from core import modules
    names = [(modules.plugin(m).title if modules.plugin(m) else m) for m in modules.modules_for_page()]   # the installed, enabled modules: the distribution's own list
    return render(request, "help/about.html", info=info, notices=lib.guides.get("third-party-notices"), screen="about",
                  competitive=_competitive(request, lib), module_names=names)
