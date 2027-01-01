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

"""Help centre (the home, the heads, guides, tutorials, troubleshooting, keys, search) and the About page."""
from __future__ import annotations

import asyncio
import re
from pathlib import Path

import yaml

from fastapi import APIRouter, Request
from fastapi.responses import RedirectResponse, Response
from markupsafe import Markup

from core import help_face, menus, under_construction
from core.backend import BackendError, drs_message
from core.search import help_pages
from core.edition import by_module
from core.help_meta import page_model, release_label, tutorials_for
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
    (help.yaml; ``roles: [admin]`` for an internal page such as the capability statement) and its engine runs in the cluster (help.yaml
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


def head_open(request, lib, guide) -> bool:
    """Whether the guide's head is one this person is offered (a head with ``roles:``, such as Administer, is for those roles): what
    lists and searches ask. A link from another page still opens the guide (Help is documentation)."""
    sec = lib.section(guide.category)
    return sec is None or _section_open(request, sec)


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


def _words(request) -> list:
    """The command words that open a module's pages (``PLAY ...``), with the module's id: only of modules on for this person."""
    from core import modules
    parts = getattr(request.app.state, "module_parts", None)
    if parts is None:
        return []
    return [(r.function.upper(), p.id) for p, r in parts.page_words() if modules.module_on(p.id)]


def _data() -> dict:
    """``config/help.yaml`` (the home's tasks and chips, the tutorial paths, the old section ids), read once per version."""
    path = Path(__file__).resolve().parent.parent / "config" / "help.yaml"
    stamp = path.stat().st_mtime_ns
    if not _DATA or _DATA.get("stamp") != stamp:
        _DATA.update(stamp=stamp, data=yaml.safe_load(path.read_text(encoding="utf-8")))
    return _DATA["data"]


_DATA: dict = {}


def _module_on_named(name: str) -> bool:
    from core import modules
    return modules.module_on(name)


@router.get("/help")
async def help_index(request: Request):
    """The help centre's home: one search box over all of Help, the tasks, the person's modules, the heads to browse, what is new."""
    from core import modules

    lib = await library(request)
    secs = sections_for(request, lib)
    most = []
    mine = [m for _mid, h in sorted(modules.help_hub(menus.shown_parts(request)).items()) for m in h.get("most-used") or []]    # the modules this person has
    for m in [*lib.most_used, *mine]:
        g = lib.guides.get(str(m.get("slug")))
        if g is not None and visible(request, g) and head_open(request, lib, g) and not any(x["slug"] == g.slug for x in most):
            most.insert(min(int(m["position"]), len(most)) if isinstance(m.get("position"), int) else len(most),
                        {"slug": g.slug, "label": str(m.get("label") or g.title), "icon": g.icon})     # a module's entry: at its position in the row, else at the end
    data = _data()
    see = lambda g: visible(request, g) and head_open(request, lib, g)
    first = "docs-tutorials-01-first-15-minutes"
    start = page_model(request, lib, first) if first in lib.guides and see(lib.guides[first]) else None
    moved = data.get("section-moved") or {}
    names = {c["id"]: c["id"] for c in secs}                  # the sections this person sees (a module they do not have is not named to them)
    names.update({old: new for old, new in moved.items() if new in names})
    return render(request, "help/index.html", most=most, asked=data.get("asked") or [], tasks=help_face.tasks(data, lib, see),
                  modules=help_face.modules_cards(secs, _words(request)), heads=help_face.heads(secs),
                  glossary=any(x["id"] == help_face.GLOSSARY for x in secs), tools=help_face.tools(secs, "", _answers(request)), start=start, news=help_face.whats_new(request.app.state.docs_dir),
                  section_names=names, release=release_label(request), screen="help", capability=_capability(request, lib))


def _answers(request):
    """Whether this console answers an address (a tool whose page is not here is not offered)."""
    return lambda href: menus._has_route(request, href)


def _frame(request, lib, current_head: str, current_slug: str = "") -> dict:
    """What every inner page shares: the rail (the current head opened) and the release label."""
    secs = sections_for(request, lib)
    return {"rail": help_face.rail(secs, current_head, current_slug, _answers(request)), "secs": secs, "release": release_label(request)}


@router.get("/help/section/{sid}")
async def help_section(request: Request, sid: str):
    """A head's (or a module's) own page: its pages grouped, every guide beside its tutorial, a search of this head only; an
    administrator sees the pages of an engine that runs nowhere greyed. An old section's address goes to the head that holds it now."""
    lib = await library(request)
    moved = (_data().get("section-moved") or {}).get(sid)
    if moved and lib.section(sid) is None:
        return RedirectResponse(f"/help/section/{moved}", status_code=301)
    sec = lib.section(sid)
    if sec is None or not _section_open(request, sec):
        return render(request, "help/search.html", status_code=404, q=sid.replace("-", " "), groups=[], missing=sid, screen="help",
                      **_frame(request, lib, ""))
    groups = []
    for grp in sec["groups"]:
        rows = _rows(request, grp["guides"])
        if rows:
            groups.append({**grp, "rows": rows})
    frame = _frame(request, lib, "analyse" if sid.startswith("module-") else sid)
    mods = [s for s in frame["secs"] if help_face.is_module_section(s)] if sid == "analyse" else []
    if not groups and not mods:
        return render(request, "help/search.html", status_code=404, q=sid.replace("-", " "), groups=[], missing=sid, screen="help", **frame)
    return render(request, "help/section.html", section=sec, groups=groups, mods=mods,
                  paired=any(r["pair"] for grp in groups for r in grp["rows"]),
                  engines_line=_engines_line(request, sec["guides"]), screen="help", **frame)


@router.get("/help/tutorials")
async def help_tutorials(request: Request):
    """The Tutorials head: the paths by kind of work, then every tutorial by track."""
    lib = await library(request)
    uc = under_construction.of(request)
    if uc.help_hidden("tutorials"):
        return render(request, "help/search.html", status_code=404, q="tutorials", groups=[], missing="tutorials", screen="help", **_frame(request, lib, ""))
    frame = _frame(request, lib, "tutorials")
    see = lambda g: visible(request, g) and head_open(request, lib, g)
    return render(request, "help/tutorials.html", paths=help_face.paths(_data(), lib, see), tracks=tutorials_for(request, lib), screen="help", **frame)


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


def _grouped(hits: list) -> list:
    """Search hits by kind, the kind of the best hit first."""
    out: dict = {}
    for h in hits:
        out.setdefault(h["guide"].kind, []).append(h)
    names = {"guide": "Guides", "tutorial": "Tutorials", "reference": "Reference", "knowledge": "Glossary", "document": "Documents"}
    return [{"title": names.get(k, k.title()), "hits": v} for k, v in out.items()]


@router.get("/help/search")
async def help_search(request: Request, q: str = "", section: str = ""):
    """Search all of Help, or with ``section`` that section's pages only (its page's search box)."""
    lib = await library(request)
    sec = lib.section(section) if section else None
    if sec is not None and not _section_open(request, sec):
        sec = None
    hits = await help_pages(request, q, section=sec["id"] if sec else "")                    # the one search (core/search.py)
    return render(request, "help/search.html", q=q, hits=hits, groups=_grouped(hits), section=sec, screen="help",
                  **_frame(request, lib, sec["id"] if sec else ""))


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
    return framed_page(request, lib, g, {**page, "html": body}, template="help/configuration.html", q=q, area=area, areas=areas(page["html"]),
                 matched=matched, total=total, admin=bool(me is not None and me.is_admin))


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
    return render(request, "help/search.html", q=words, hits=hits, groups=_grouped(hits), knowledge=home or "", screen="help",
                  **_frame(request, lib, "glossary"))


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
              "note": lib.fragment(e.directory / "README.md", e.readme)} for e in request.app.state.examples.all()]
    body = request.app.state.templates.get_template("help/_examples.html").render(examples=items)
    page = {"html": body, "toc": [{"id": e["name"], "name": e["title"], "children": []} for e in items]}
    return framed_page(request, lib, g, page)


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
    return framed_page(request, lib, g, {**page, "html": top + page["html"]})


@router.get("/help/reference/{path:path}")
async def help_api_file(request: Request, path: str):
    """A file of a built API reference (``/help/reference/<version>/java/drishti-api/index.html``), from the references' folder and nothing else."""
    from core import api_reference

    found = api_reference.file(request.app.state.api_docs_dir, path)
    if found is None:
        return Response("Not built: run python3 tools/api_docs.py build (see Help -> Developer).", status_code=404, media_type="text/plain")
    body, media = found
    return Response(body, media_type=media, headers={"Cache-Control": "public, max-age=300"})


def _module_terms(request, lib, slug: str) -> str:
    """On the Knowledge home, under the framework's own glossary: the terms of the modules this person has (the same list ``WHAT`` asks),
    each linking to its module's page. Empty on any other page and without a module's term."""
    from core.knowledge import HOME

    kernel = request.app.state.glossary.dir
    if lib.by_file.get((kernel / HOME).resolve()) != slug:
        return ""
    rows, pages = Markup(""), {}
    for e in sorted(request.app.state.glossary.entries(), key=lambda x: x.term.lower()):
        page = lib.by_file.get(e.folder.resolve() / e.page) if e.folder and e.folder != kernel else None
        if page:
            pages[page] = lib.guides[page].title
            rows += Markup('<tr><td><a href="/help/{}#{}"><b>{}</b></a>{}</td><td>{}</td></tr>').format(
                page, e.anchor, e.term, f" ({e.name})" if e.name else "", e.meaning)
    if not rows:
        return ""
    links = Markup(", ").join(Markup('<a href="/help/{}">{}</a>').format(page, title) for page, title in sorted(pages.items()))
    return Markup('<h2 id="your-modules-terms">Your modules\' terms</h2><p>Their pages: {}.</p><table><thead><tr><th>Term</th><th>Meaning</th></tr></thead><tbody>{}</tbody></table>').format(links, rows)


@router.get("/help/{slug}")
async def help_guide(request: Request, slug: str):
    lib = await library(request)
    uc = under_construction.of(request)                              # docs/admin/UNDER_CONSTRUCTION.md: a hidden page is not reached either
    if slug in lib.moved and slug not in lib.guides:                 # a page merged into another: its old address leads there
        return RedirectResponse(f"/help/{lib.moved[slug]}", status_code=301)
    if slug not in lib.guides or not visible(request, lib.guides[slug]) or uc.help_hidden(slug):   # a guide the edition or the person's roles hide is not reached by its address either
        hits = await help_pages(request, slug.replace("-", " "))
        return render(request, "help/search.html", status_code=404, q=slug.replace("-", " "), hits=hits, groups=_grouped(hits), missing=slug,
                      screen="help", **_frame(request, lib, ""))
    g = lib.guides[slug]
    page = await asyncio.to_thread(lib.render, slug)               # a big page (the Elements API reference) renders off the event loop, once per source version
    if terms := _module_terms(request, lib, slug):
        page = {**page, "html": Markup(page["html"]) + terms}
    if uc.help_marked(slug):
        page = {**page, "html": Markup('<p class="drishti_uc-banner">') + under_construction.CHIP
                + Markup(" What this page describes depends on work not built yet; its figures are not shown in the console.</p>") + Markup(page["html"])}
    return framed_page(request, lib, g, page)


def _screen_link(request, href: str) -> str:
    """"Open this screen" is offered only to an address this person's menus draw."""
    drawn = {str(it[0]).split("?")[0] for _l, _i, columns in menus.top_bar(request, {}) for _t, items in columns for it in items}
    return href if href and href.split("?")[0] in drawn else ""


def framed_page(request, lib, g, page: dict, template: str = "help/guide.html", **more):
    """A guide in the inner-page frame: the rail, the breadcrumb, the release label, the screen it is about, previous and next, related."""
    head = "analyse" if g.category.startswith("module-") else ("glossary" if g.category == help_face.GLOSSARY else g.category)
    model = offered(request, lib, g, page_model(request, lib, g.slug) or {})
    pdf = model.get("pdf") or (f"/help/pdf/{g.slug}" if _pdf_of(request, g) is not None else "")
    return render(request, template, guide=g, page=page, model=model, pdf=pdf, open_screen=_screen_link(request, model.get("screen") or ""),
                  screen="help", _closed_more=hidden_links(request, lib, page.get("html")), **_frame(request, lib, head, g.slug), **more)


_HELP_HREF = re.compile(r'href="/help/([\w-]+)[#"?]')
HIDDEN_GUIDE = "this help page is not part of this installation"


def hidden_links(request, lib, body) -> list[dict]:
    """The guides a page links to that this person is not shown (another edition's, a module or pack that is off, a role's): closed
    addresses for render(), which draws those links disabled like any door closed to them (the page itself answers 404 for them).
    A page is rendered once per source, for everyone; this is asked per request, over the links the page holds."""
    uc = under_construction.of(request)
    out = []
    for slug in sorted(set(_HELP_HREF.findall(str(body or "")))):
        g = lib.guides.get(slug)
        if g is not None and (not visible(request, g) or uc.help_hidden(slug)):
            out.append({"address": f"/help/{slug}", "prefix": False, "reason": HIDDEN_GUIDE})
    return out


def offered(request, lib, g, model: dict) -> dict:
    """The page model for a person who may open the page: previous, next and related only where the head is offered to them, and the
    crumbs of a head that is not (Administer) named without a link, for its own page answers 404."""
    if not model:
        return model

    def open_(entry) -> bool:
        other = lib.guides.get((entry or {}).get("slug", ""))
        return other is not None and head_open(request, lib, other)

    out = {**model, "prev": model.get("prev") if open_(model.get("prev")) else None, "next": model.get("next") if open_(model.get("next")) else None,
           "related": [r for r in model.get("related") or [] if open_(r)]}
    if not head_open(request, lib, g):
        sec = lib.section(g.category)
        closed = f"/help/section/{g.category}"
        out["breadcrumb"] = [{"name": sec["name"] if c["name"] == g.category else c["name"], "href": ""} if c["href"] == closed else c
                             for c in model.get("breadcrumb") or []]
    return out


def _pdf_of(request, guide):
    """The PDF that ships beside a guide's document (``<name>.pdf``), inside the docs folder; None when there is none."""
    if guide.section or guide.path.suffix != ".md":
        return None
    pdf = guide.path.with_suffix(".pdf").resolve()
    docs = request.app.state.docs_dir.resolve()
    return pdf if docs in pdf.parents and pdf.is_file() else None


@router.get("/help/pdf/{slug}")
async def help_pdf(request: Request, slug: str):
    """A guide's PDF, as a download; only for a guide the person may open."""
    lib = await library(request)
    g = lib.guides.get(slug)
    pdf = _pdf_of(request, g) if g is not None and visible(request, g) else None
    if pdf is None:
        return Response(status_code=404)
    return Response(pdf.read_bytes(), media_type="application/pdf", headers={"Content-Disposition": f'attachment; filename="{pdf.name}"'})


@router.get("/help/peek/{screen}")
async def help_peek(request: Request, screen: str):
    """The F1 panel: the section of the guide that is about ``screen``, with "Open in Help" (the drawer, static/js/drishti_help-drawer.js)."""
    lib = await library(request)
    found = await help_context(request, screen)
    target = found.headers["location"][len("/help/"):]
    slug, _, anchor = target.partition("#")
    g = lib.guides.get(slug)
    if g is None or not visible(request, g) or under_construction.of(request).help_hidden(slug):
        return Response(status_code=404)
    page = await asyncio.to_thread(lib.render, slug)
    return render(request, "help/_peek.html", guide=g, body=_section_of(page["html"], anchor), href=target, screen="help")


def _section_of(html_text: str, anchor: str) -> str:
    """The part of a rendered page under the heading ``anchor`` (to the next heading of its level or higher), else its opening up to the
    second heading."""
    heads = list(re.finditer(r'<h([2-4])[^>]*\bid="([^"]+)"', html_text))
    at = next((i for i, m in enumerate(heads) if m.group(2) == anchor), None)
    if at is None:
        return html_text[:heads[1].start()] if len(heads) > 1 else html_text[:6000]
    level = int(heads[at].group(1))
    stop = next((m.start() for m in heads[at + 1:] if int(m.group(1)) <= level), len(html_text))
    return html_text[heads[at].start():stop]


def _capability(request, lib) -> bool:
    """The capability statement (help.yaml slug capability-statement) is linked only for those who may open it: administrators."""
    g = lib.guides.get("capability-statement")
    return bool(g and visible(request, g))


@router.get("/about/competitive")
async def competitive(request: Request):
    """An old address: it leads to the Help guide docs/strategy/CAPABILITY_STATEMENT.md (administrators only)."""
    return RedirectResponse("/help/capability-statement", status_code=301)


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
                  capability=_capability(request, lib), module_names=names)
