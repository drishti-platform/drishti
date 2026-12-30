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

"""Help's search index: built once per library from the pages' Markdown (no page is rendered for it), per heading, with an index of
words; a query reads it, never scans pages against a clock.

An entry is one heading of one page (or a page's opening text): ``slug, anchor, heading, words``. Each document's entries are read once
per version of its file and shared by every library (the per-person libraries differ only in their packs and modules). A query needs
every word (the last one may be the start of a word, so the box can later suggest as one types), ranks a title above a heading above
the text, keeps the best heading of each page with up to three more, and returns only what this person may open (Help's own rule,
:func:`routes.help_routes.visible`). Command words (HELP <WORD>) and glossary terms are hits of their own groups."""
from __future__ import annotations

import bisect
from array import array
import re
import threading
from pathlib import Path

_WORD = re.compile(r"[^\W_]+", re.U)
_LINK_URL = re.compile(r"\]\([^)]*\)")
_TAGS = re.compile(r"<[^>]+>")
_MARKS = re.compile(r"[`*_>#|~\[\]!]+")
_LOCK = threading.Lock()
_NOT_SEARCHED = ("CHANGELOG", "DECISIONS")   # history, not help: reachable by link, never a search hit
PARTIAL = 0.4                     # an entry that holds the last word only as the start of a longer word
UNLISTED = 0.5                    # an unlisted document (reachable by link) ranks below a listed page
MORE = 3                          # the further headings of a page a hit lists


def words(text: str) -> list[str]:
    """The words of a text, lower-cased (letters and digits; ``SA-CCR`` is ``sa`` and ``ccr``)."""
    return _WORD.findall(text.lower())


def plain(md: str) -> str:
    """Markdown as plain text for a snippet: link targets, tags and marks dropped, space collapsed."""
    return re.sub(r"\s+", " ", _MARKS.sub(" ", _TAGS.sub(" ", _LINK_URL.sub("]", md)))).strip()


def _chunks(lib, path: Path) -> tuple[list, list, list]:
    """A document's headings, anchors and chunks: chunk k (k = -1 the opening) is the text under heading k down to the next heading."""
    heads, lines, ids = lib._anchors(path)
    bounds = [h[0] for h in heads] + [len(lines)]
    text = {-1: "\n".join(lines[: bounds[0]])}
    for k in range(len(heads)):
        text[k] = "\n".join(lines[bounds[k] + 1: bounds[k + 1]])
    return heads, ids, text


class HelpIndex:
    """The index of one library: ``entries`` (slug, anchor, heading, plain text, title flag) and ``postings`` word -> entry numbers (a
    compact sorted array per word once built: a set per word would take about as much memory again as the text)."""

    def __init__(self, lib):
        from core.guides import INTRO, _span
        from core.search import in_history
        from core.help_meta import meta
        self.entries: list[tuple[str, str, str, str]] = []
        self.postings: dict = {}                      # word -> entry numbers: lists while building (ascending), then arrays
        self.title_words: dict[str, set[str]] = {}
        self.kinds: dict[str, str] = {}
        self.unlisted: set[str] = set()
        for g in list(lib.guides.values()):
            if not g.listed and in_history(g.path, lib.docs_dir):        # the QA records and plans: reachable by link, never searched
                continue
            if not str(g.path).endswith(".md") or not g.path.is_file() or g.path.name.upper().startswith(_NOT_SEARCHED):
                continue
            if not g.listed:
                self.unlisted.add(g.slug)
            try:
                heads, ids, text = _chunks(lib, g.path)
            except (OSError, UnicodeDecodeError):
                continue
            self.kinds[g.slug] = meta(g, lib)["kind"]
            self.title_words[g.slug] = set(words(g.title + " " + (g.summary or "")))
            if g.section:
                span = _span(lib._anchors(g.path)[1], heads, g.section, g.until)
                if span is None:                                          # a page whose section is gone: no entries
                    continue
                ks = ([-1] if g.section == INTRO else []) + list(range(span[2], span[3]))
            else:
                ks = [-1, *range(len(heads))]
            for k in ks:
                body = text.get(k, "")
                heading = "" if k < 0 or heads[k][1] == 1 else heads[k][2].replace("`", "")
                anchor = "" if k < 0 or heads[k][1] == 1 else ids[k]
                if g.section and g.section != INTRO and k == ks[0]:
                    heading, anchor = "", ""                              # a section page's own heading is its title
                if not body.strip() and not heading:
                    continue
                n = len(self.entries)
                self.entries.append((g.slug, anchor, heading, plain(body)))
                for w in set(words(heading + " " + body)):
                    self.postings.setdefault(w, []).append(n)
        self.postings = {w: array("I", ns) for w, ns in self.postings.items()}
        self.vocabulary = sorted(self.postings)

    def _starting(self, prefix: str) -> set[int]:
        """The entries holding a word that starts with ``prefix``."""
        out: set[int] = set()
        i = bisect.bisect_left(self.vocabulary, prefix)
        while i < len(self.vocabulary) and self.vocabulary[i].startswith(prefix):
            out.update(self.postings[self.vocabulary[i]])
            i += 1
        return out

    def find(self, q: str) -> list[dict]:
        """Every page holding all the words (the last one as a start of a word): its best heading first, ranked; nobody's view applied."""
        ws = words(q)
        ws = [w for w in ws if len(w) > 1] or ws
        if not ws:
            return []
        sets = []
        for i, w in enumerate(ws):
            exact = set(self.postings.get(w, ()))
            sets.append(exact | self._starting(w) if i == len(ws) - 1 else exact)
        by_title = {s for s, tw in self.title_words.items() if all(w in tw or (i == len(ws) - 1 and any(t.startswith(w) for t in tw)) for i, w in enumerate(ws))}
        found = set.intersection(*sets) if sets else set()
        whole = set(self.postings.get(ws[-1], ()))                         # the last word as a whole word ranks above a word it only starts
        pages: dict[str, list] = {}
        for n in found:
            slug, anchor, heading, body = self.entries[n]
            hw = set(words(heading))
            low = body.lower()
            score = sum(5 for w in ws if w in hw) + sum(min(low.count(w), 5) for w in ws) + (10 * len(ws) if slug in by_title else 0)
            score *= 1.0 if n in whole else PARTIAL
            pages.setdefault(slug, []).append((score, anchor, heading, body))
        for slug in by_title - set(pages):                               # a title match whose words are not all in one heading's text
            pages[slug] = [(10 * len(ws), "", "", "")]
        out = []
        for slug, hits in pages.items():
            hits.sort(key=lambda h: (-h[0], h[1]))
            best = hits[0]
            out.append({"slug": slug, "score": (best[0] + 0.1 * (len(hits) - 1)) * (UNLISTED if slug in self.unlisted else 1.0), "anchor": best[1], "heading": best[2],
                        "snippet": _snippet(best[3], ws), "more": [{"anchor": h[1], "heading": h[2]} for h in hits[1: 1 + MORE] if h[2]],
                        "kind": self.kinds.get(slug, "")})
        out.sort(key=lambda h: (-h["score"], h["slug"]))
        return out


def _snippet(body: str, ws: list[str], width: int = 200) -> str:
    low = body.lower()
    i = min((low.find(w) for w in ws if low.find(w) >= 0), default=0)
    start = max(0, i - 60)
    return ("… " if start else "") + body[start: start + width].strip()


def index_of(lib) -> HelpIndex:
    """The library's index, built on first use (in the caller's thread: call it off the event loop) and kept with the library."""
    idx = getattr(lib, "_index", None)
    if idx is not None:
        return idx
    with _LOCK:
        idx = getattr(lib, "_index", None)
        if idx is None:
            idx = HelpIndex(lib)
            lib._index = idx
    return idx


async def query(request, q: str, head: str = "", kind: str = "", limit: int = 30) -> dict:
    """Help search for this person: groups commands, terms, pages, tutorials, each only what they may open."""
    import asyncio
    from routes.common import library
    from routes.help_routes import head_open, visible

    lib = await library(request)
    idx = await asyncio.to_thread(index_of, lib)
    found = await asyncio.to_thread(idx.find, q)
    pages, tutorials = [], []
    for h in found:
        g = lib.guides.get(h["slug"])
        if g is None or (head and g.category != head) or (kind and h["kind"] != kind) or not visible(request, g) \
                or not head_open(request, lib, g):                       # a head of other roles (Administer) is not searched
            continue
        href = f"/help/{lib.address(g.slug + '#' + h['anchor'])}" if h["anchor"] else f"/help/{g.slug}"
        hit = {"title": g.title, "heading": h["heading"], "href": href, "snippet": h["snippet"] or g.summary, "head": g.category,
               "kind": h["kind"], "score": round(h["score"], 2), "slug": g.slug, "anchor": h["anchor"],
               "more": [{"heading": m["heading"], "href": f"/help/{lib.address(g.slug + '#' + m['anchor'])}"} for m in h["more"]]}
        (tutorials if h["kind"] == "tutorial" else pages).append(hit)
        if len(pages) + len(tutorials) >= limit:
            break
    groups = []
    if not kind and not head:
        from core.help_words import word_hits
        cmds = word_hits(request, lib, q)
        if cmds:
            groups.append({"id": "commands", "label": "Commands", "hits": cmds})
        terms = _terms(request, lib, q)
        if terms:
            groups.append({"id": "terms", "label": "Glossary", "hits": terms})
    if pages:
        groups.append({"id": "pages", "label": "Pages", "hits": pages})
    if tutorials:
        groups.append({"id": "tutorials", "label": "Tutorials", "hits": tutorials})
    return {"q": q, "total": sum(len(g["hits"]) for g in groups), "groups": groups}


def _terms(request, lib, q: str, limit: int = 5) -> list[dict]:
    """The glossary's terms that start with the words (WHAT's own list), each opening its entry."""
    glossary = getattr(request.app.state, "glossary", None)
    words_ = " ".join(q.split())
    if glossary is None or not words_:
        return []
    folder = (request.app.state.docs_dir / "knowledge").resolve()
    out = []
    for e in glossary.starting(words_, limit=limit):
        slug = lib.by_file.get((e.folder or folder).resolve() / e.page)
        if slug and slug in lib.guides and visible_guide(request, lib.guides[slug], lib):
            out.append({"title": e.term + (f" ({e.name})" if e.name else ""), "heading": e.title, "href": f"/help/{slug}#{e.anchor}",
                        "snippet": e.meaning, "head": "glossary", "kind": "term", "score": 0})
    return out


def visible_guide(request, g, lib=None) -> bool:
    """Whether the person may open the guide; with ``lib``, also whether its head is offered to them (lists and searches ask that)."""
    from routes.help_routes import head_open, visible
    return visible(request, g) and (lib is None or head_open(request, lib, g))
