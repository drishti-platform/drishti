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

"""Help's data and its generated pages: search as JSON, ``HELP <WORD>``, a page's model, the tutorials by track, the targets the checks
walk, the downloads (PDFs), and the two generated pages Keys and commands and Troubleshooting (drawn in Help's own page frame).

Registered before routes/help_routes.py, whose ``/help/{slug}`` would otherwise take ``/help/keys``. Everything answers only what the person
may open (Help's rule: routes.help_routes.visible); nothing is kept per person."""
from __future__ import annotations

import html
import json
import re
from pathlib import Path

from fastapi import APIRouter, Request
from fastapi.responses import JSONResponse, RedirectResponse, Response
from urllib.parse import quote

from routes.common import library
from routes.help_routes import framed_page

router = APIRouter(include_in_schema=False)
CONSOLE = Path(__file__).resolve().parent.parent
KEYS_FILE = CONSOLE / "config" / "help-keys.json"
#: a heading that opens a page's troubleshooting part (its ### headings are the symptoms)
TROUBLE = re.compile(r"(?i)\b(troubleshoot\w*|common mistakes|when something goes wrong|if something goes wrong|problems and fixes|known symptoms)\b")


@router.get("/help/api/search")
async def api_search(request: Request, q: str = "", head: str = "", kind: str = "", limit: int = 30):
    """Help search (core/help_index.py): ``{q, total, groups: [{id, label, hits}]}``."""
    from core.help_index import query
    return JSONResponse(await query(request, q, head=head, kind=kind, limit=max(1, min(int(limit), 100))))


@router.get("/help/api/word/{word}")
async def api_word(request: Request, word: str):
    """``HELP <WORD>``'s target for this person: ``{word, href, title, source}``, or 404."""
    from core.help_words import resolve
    r = resolve(request, await library(request), word)
    return JSONResponse(r) if r else JSONResponse({"word": word.upper(), "href": f"/help/search?q={quote(word)}"}, status_code=404)


@router.get("/help/word")
@router.get("/help/word/{word:path}")
async def help_word(request: Request, word: str = ""):
    """``HELP <WORD> <GO>``: the page of that command; a word with no page searches Help for it; no word opens Help."""
    from core.help_words import resolve
    words = " ".join(str(word or "").split())
    r = resolve(request, await library(request), words.split()[0] if words else "")
    if r:
        return RedirectResponse(r["href"], status_code=303)
    return RedirectResponse(f"/help/search?q={quote(words)}", status_code=303)


@router.get("/help/api/page/{slug}")
async def api_page(request: Request, slug: str):
    """A page's model (core/help_meta.py page_model), or 404 when the person may not see it."""
    from core.help_meta import page_model
    from routes.help_routes import offered
    lib = await library(request)
    m = page_model(request, lib, slug)
    g = lib.guides.get(slug)
    m = offered(request, lib, g, m) if m and g is not None else m
    return JSONResponse(m) if m else JSONResponse({"slug": slug}, status_code=404)


@router.get("/help/api/tutorials")
async def api_tutorials(request: Request):
    """Every tutorial this person may open, by track, each a card with its needs met or not."""
    from core.help_meta import tutorials_for
    return JSONResponse({"tracks": tutorials_for(request, await library(request))})


@router.get("/help/api/targets")
async def api_targets(request: Request):
    """What the Help checks walk for this person (tools/doors_check.py Help rows): every listed page, every F1 screen's target and every
    ``HELP <WORD>``'s target, each an address that must answer 200; ``by_link``: the pages of a section not offered to them (a section's
    ``roles:``) that they still open by direct link (a guide's own ``roles:`` keeps it secret: not there)."""
    from core import menus, modules
    from core.help_meta import downloads
    from core.help_words import word_map
    from routes.help_routes import sections_for
    lib = await library(request)
    pages = [f"/help/{g.slug}" for s in sections_for(request, lib) for g in s["guides"]]
    known = {**{k: v for k, v in modules.help_map("contextual", menus.shown_parts(request)).items() if v.partition("#")[0] in lib.guides}, **lib.contextual}
    from routes.help_routes import _section_open, visible
    by_link = [g.slug for c in lib.categories if not _section_open(request, c) for grp in c["groups"] for top in grp["guides"]
               for g in (top, *top.children) if visible(request, g)]
    screens = {s: f"/help/{lib.address(t)}" for s, t in sorted(known.items())
               if t.partition("#")[0] in lib.guides and visible(request, lib.guides[t.partition("#")[0]])}
    return JSONResponse({"pages": pages, "contextual": screens, "words": word_map(request, lib),
                         "downloads": [d["href"] for d in downloads(lib.docs_dir)], "tools": ["/help/keys", "/help/troubleshooting", "/what"], "by_link": by_link})


@router.get("/help/download/{path:path}")
async def help_download(request: Request, path: str):
    """A PDF that ships with Help (an overview deck, a guide's PDF), from docs/products and nothing else."""
    base = (request.app.state.docs_dir / "products").resolve()
    target = (base / path).resolve()
    if target.suffix.lower() != ".pdf" or base not in target.parents or not target.is_file():
        return Response(status_code=404)
    return Response(target.read_bytes(), media_type="application/pdf",
                    headers={"Cache-Control": "public, max-age=300", "Content-Disposition": f'inline; filename="{target.name}"'})


# ---- the generated pages ----------------------------------------------------------------------------------------------------------------
def _guide(slug: str, title: str, summary: str):
    """A generated page's guide for Help's page frame (routes.help_routes.framed_page): its category is the tool's own id ("keys",
    "troubleshooting"), which marks that tool in the rail."""
    from core.guides import Guide
    return Guide(slug, title, summary, "keyboard" if slug == "keys" else "life-preserver", "guide", slug, CONSOLE / "config" / "help-keys.json")


def keys_page(request, lib) -> dict:
    """Keys and commands: every key of the registry by group, then the reserved command words with their Help pages."""
    from core.help_words import resolve
    data = json.loads(KEYS_FILE.read_text(encoding="utf-8")) if KEYS_FILE.is_file() else {"keys": [], "words": []}
    groups: dict[str, list] = {}
    for k in data.get("keys") or []:
        groups.setdefault(str(k.get("group") or str(k.get("area") or "Other").replace("-", " ").capitalize()), []).append(k)
    e = html.escape
    parts, toc = [], []
    parts.append('<h2 id="the-command-line">The command line</h2>\n<p>Type a command word, then <kbd>Enter</kbd> (&lt;GO&gt;). '
                 '<code>HELP &lt;word&gt;</code> opens the page about that command; <code>HELP</code> alone opens Help; '
                 '<code>HELP KEYS</code> opens this page.</p>\n<div class="tbl-wrap"><table class="tbl help-tbl"><thead><tr><th>Word</th><th>Help</th></tr></thead><tbody>')
    for w in data.get("words") or []:
        r = resolve(request, lib, w, offered=True)
        if r is None and w != "HELP":
            continue
        cell = f'<a href="{e(r["href"])}">{e(r["title"])}</a>' if r else ""
        parts.append(f"<tr><td><code>{e(w)}</code></td><td>{cell}</td></tr>")
    parts.append("</tbody></table></div>")
    toc.append({"id": "the-command-line", "name": "The command line", "children": []})
    parts.append('<h2 id="keys">Keys</h2>\n<p>On any screen, <kbd>?</kbd> lists the keys of that screen and <kbd>F1</kbd> opens its page of Help.</p>')
    kids = []
    for name, rows in groups.items():
        anchor = "keys-" + re.sub(r"[^a-z0-9]+", "-", name.lower()).strip("-")
        kids.append({"id": anchor, "name": name})
        parts.append(f'<h3 id="{e(anchor)}">{e(name)}</h3>\n<div class="tbl-wrap"><table class="tbl help-tbl"><thead><tr><th>Keys</th><th>What it does</th></tr></thead><tbody>')
        for k in rows:
            keys = " · ".join(f"<kbd>{e(x)}</kbd>" for x in k.get("keys") or [])
            parts.append(f"<tr><td>{keys}</td><td>{e(str(k.get('description') or k.get('label') or ''))}</td></tr>")
        parts.append("</tbody></table></div>")
    toc.append({"id": "keys", "name": "Keys", "children": kids})
    return {"html": "\n".join(parts), "toc": toc}


def troubleshooting(request, lib) -> list[dict]:
    """Symptom → cause → fix, gathered from the troubleshooting part of every page this person sees: ``[{slug, title, items: [{symptom,
    href}]}]``; a part with no ``###`` symptoms is one item, the part itself. A head not offered to the person (Administer) is left out."""
    from routes.help_routes import head_open, visible
    out, seen = [], set()
    for g in lib.guides.values():
        if g.parent or not g.listed or g.path in seen or not str(g.path).endswith(".md") or not visible(request, g) \
                or not head_open(request, lib, g):
            continue
        seen.add(g.path)
        try:
            heads, _lines, ids = lib._anchors(g.path)
        except (OSError, UnicodeDecodeError):
            continue
        items = []
        for k, h in enumerate(heads):
            if h[1] != 2 or not TROUBLE.search(h[2]):
                continue
            subs = []
            for j in range(k + 1, len(heads)):
                if heads[j][1] <= 2:
                    break
                if heads[j][1] == 3:
                    subs.append((heads[j][2], ids[j]))
            for words, anchor in subs or [(h[2], ids[k])]:
                items.append({"symptom": words.replace("`", ""), "href": f"/help/{lib.address(g.slug + '#' + anchor)}"})
        if items:
            out.append({"slug": g.slug, "title": g.title, "items": items})
    out.sort(key=lambda r: r["title"].lower())
    return out


def trouble_page(request, lib) -> dict:
    e = html.escape
    rows = troubleshooting(request, lib)
    parts = ['<p>Something does not work as expected? Find the symptom below; each opens the page that explains the cause and the fix. '
             'Or search Help for the words of the message you see.</p>']
    toc = []
    for r in rows:
        anchor = "t-" + r["slug"]
        toc.append({"id": anchor, "name": r["title"], "children": []})
        parts.append(f'<h2 id="{e(anchor)}">{e(r["title"])}</h2>\n<ul>')
        parts += [f'<li><a href="{e(i["href"])}">{e(i["symptom"])}</a></li>' for i in r["items"]]
        parts.append("</ul>")
    return {"html": "\n".join(parts), "toc": toc}


@router.get("/help/keys")
async def help_keys(request: Request):
    """Help → Keys and commands (generated: tools/docs/help_keys.py)."""
    lib = await library(request)
    return framed_page(request, lib, _guide("keys", "Keys and commands", "Every key and every command word, with the page of Help about each."), keys_page(request, lib))


@router.get("/help/troubleshooting")
async def help_troubleshooting(request: Request):
    """Help → Troubleshooting: the symptoms of every guide's troubleshooting part, each linking to its fix."""
    lib = await library(request)
    return framed_page(request, lib, _guide("troubleshooting", "Troubleshooting", "Find the symptom; each opens the page with the cause and the fix."), trouble_page(request, lib))
