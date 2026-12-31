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

"""``HELP <WORD>``: the Help page of a command word, from the command line (a reserved word, like WHAT and FUNC).

``HELP`` alone opens Help; ``HELP KEYS`` the keys and commands page; ``HELP <WORD>`` the page that explains that command. The map is
generated, never written twice: in order, the first that names the word wins

1. a page's front matter ``commands: [WORD, ...]`` (core/help_meta.py);
2. a module's Help file ``commands: {WORD: slug#anchor}`` (the modules this person's request draws);
3. a group of config/help.yaml whose ``words:`` name it (its first page);
4. the command catalogue (docs/guides/COMMAND_CATALOG.md): the section whose table has the word's row.

A word whose command this person may not use (the edition, a module that is off, a function switched off) has no Help either; neither
has a target page they may not open. Worked out per request; nothing kept per person."""
from __future__ import annotations

import re
from pathlib import Path

WORD = "HELP"                         # the reserved word (routes/terminal_routes.py, the server's PackLoader.RESERVED_WORDS)
KEYS = "KEYS"                         # HELP KEYS: the keys and commands page
_ROW = re.compile(r"^\|\s*`([A-Z][A-Z0-9_]*)`\s*\|")
_CACHE: dict = {}


def _catalogue(lib) -> dict[str, str]:
    """WORD -> ``slug#anchor`` of the catalogue section whose table lists it (read once per version of the file)."""
    path = (Path(lib.docs_dir) / "guides" / "COMMAND_CATALOG.md").resolve()
    slug = lib.by_file.get(path)
    if not slug or not path.is_file():
        return {}
    st = path.stat()
    key = (str(path), slug)
    hit = _CACHE.get(key)
    if hit and hit[0] == (st.st_mtime_ns, st.st_size):
        return hit[1]
    heads, lines, ids = lib._anchors(path)
    starts = [h[0] for h in heads]
    out: dict[str, str] = {}
    k = -1
    for i, ln in enumerate(lines):
        while k + 1 < len(starts) and starts[k + 1] <= i:
            k += 1
        m = _ROW.match(ln)
        if m and k >= 0:
            out.setdefault(m.group(1), f"{slug}#{ids[k]}")
    _CACHE[key] = ((st.st_mtime_ns, st.st_size), out)
    return out


def _sources(request, lib) -> list[tuple[str, dict[str, str]]]:
    """The four maps in order: (source name, WORD -> slug[#anchor])."""
    from core.help_meta import meta
    front = getattr(lib, "_front_words", None)              # the pages' own words: the same for everyone, kept with the library
    if front is None:
        front = {}
        for g in lib.guides.values():
            if not g.parent:
                for w in meta(g, lib)["commands"]:
                    front.setdefault(w, g.slug)
        lib._front_words = front
    module: dict[str, str] = {}
    try:
        from core import menus, modules
        module = {str(k).upper(): str(v) for k, v in modules.help_map("commands", menus.shown_parts(request)).items()}
    except Exception:  # noqa: BLE001 - no module map: the other sources answer
        module = {}
    groups: dict[str, str] = {}
    for c in lib.categories:
        for grp in c["groups"]:
            if grp["guides"]:
                for w in grp.get("words") or []:
                    groups.setdefault(str(w).upper(), grp["guides"][0].slug)
    return [("page", front), ("module", module), ("group", groups), ("catalogue", _catalogue(lib))]


def _edition(request):
    return getattr(request.state, "edition", None) or request.app.state.editions.instance


def _allowed(request, word: str) -> bool:
    """Whether this person may use the command (its Help follows it)."""
    try:
        return bool(_edition(request).typed_shown(word))
    except Exception:  # noqa: BLE001 - no edition (a bare test app): every word
        return True


def resolve(request, lib, word: str, sources: list | None = None, offered: bool = False) -> dict | None:
    """``{"word", "href", "title", "source"}`` for ``HELP <word>``; None when no page explains it for this person. With ``offered`` (a
    list: search's Commands, Keys and commands), also None when the page's head is not offered to them (Administer); the redirect of
    ``HELP <word>`` itself is a direct link and opens it."""
    from routes.help_routes import head_open, visible
    w = str(word or "").strip().upper()
    if not w:
        return {"word": "", "href": "/help", "title": "Help", "source": "kernel"}
    if w == KEYS:
        return {"word": w, "href": "/help/keys", "title": "Keys and commands", "source": "kernel"}
    if w == WORD:
        return {"word": w, "href": "/help/keys#the-command-line", "title": "Keys and commands", "source": "kernel"}
    if not _allowed(request, w):
        return None
    for source, mapping in sources if sources is not None else _sources(request, lib):
        target = mapping.get(w)
        if not target:
            continue
        slug, _, anchor = target.partition("#")
        g = lib.guides.get(slug)
        if g is None or not visible(request, g) or (offered and not head_open(request, lib, g)):
            continue
        where = lib.address(target) if anchor else slug
        return {"word": w, "href": f"/help/{where}", "title": g.title, "source": source}
    return None


def word_map(request, lib) -> dict[str, str]:
    """Every word with a Help page for this person: WORD -> href (the checks walk it: every target must answer)."""
    out: dict[str, str] = {}
    src = _sources(request, lib)
    for w in sorted({w for _s, m in src for w in m}):
        r = resolve(request, lib, w, src)
        if r:
            out[w] = r["href"]
    return out


def word_hits(request, lib, q: str, limit: int = 5) -> list[dict]:
    """Search's Commands group: words equal to, then starting with, the query's single word (HELP <WORD> targets)."""
    parts = str(q or "").split()
    if len(parts) != 1 or not re.fullmatch(r"[A-Za-z][A-Za-z0-9_]*", parts[0]):
        return []
    w = parts[0].upper()
    src = _sources(request, lib)
    words = sorted({x for _s, m in src for x in m})
    chosen = [x for x in words if x == w] + [x for x in words if x != w and x.startswith(w)]
    out = []
    for x in chosen:
        r = resolve(request, lib, x, src, offered=True)
        if r:
            out.append({"title": x, "heading": r["title"], "href": r["href"], "snippet": f"HELP {x} <GO> opens this page", "head": "",
                        "kind": "command", "score": 0})
        if len(out) >= limit:
            break
    return out
