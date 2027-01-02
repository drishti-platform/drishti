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

"""The help centre's content: a config-driven catalogue (``config/help.yaml``) of guides.

A guide is either a console guide (``web/guides/<slug>.md``: tutorials and how-tos) or a repository
document (``docs/*.md``) rendered as-is, so the in-app reference and the repository docs are the same
text and cannot drift apart. Rendering follows MAYA's help language: copyable captioned examples,
``!!! tip | warning | note`` boxes, reference tables and a table of contents. Rendered guides are cached
until their file changes; search scores every guide's text.

Every other Markdown document of the repository (``docs/**`` and the top-level ``*.md``) is reachable too,
unlisted, under a slug made from its path, so a link from one document to another always opens inside the
help centre (DOC-18). A link to a repository file the help centre cannot show (source, ``LICENSE``, a folder
without a README) is shown as its text with the path, not as a link that goes nowhere. Headings get GitHub's
anchors (:class:`GithubSlugger`), so ``#delta--delta-lake`` works on GitHub and in the app alike (DOC-19).
The QA records (``docs/qa/``, history) and the plan documents (``docs/plans/``, designs) are reachable by link like that, but never listed and never searched.
"""
from __future__ import annotations

import html
import re
import threading
from dataclasses import dataclass, replace
from pathlib import Path

import markdown
import yaml

_ALIGN = re.compile(r'\s+style="text-align:\s*(left|right|center);?"')
_CODE = re.compile(r'<pre><code(?: class="language-([\w+-]+)")?>(.*?)</code></pre>', re.S)
_BOX = {"tip": "tip", "warning": "warn", "danger": "warn", "note": "concept", "info": "concept", "example": "concept"}
_TAG = re.compile(r"<[^>]+>")
# Rendered pages by file, shared by every library (each pack set has its own library, the same core guides): rendering all of them takes
# seconds, and the global search reads every page's text, so warm() fills it once in a worker thread when the console starts.
_RENDERED: dict[tuple[Path, str, str, str], tuple[tuple[int, int], dict]] = {}
_RENDER_LOCKS: dict[tuple[Path, str, str, str], threading.Lock] = {}
_ANCHORS: dict[Path, tuple[tuple[int, int], tuple]] = {}
_FAMILIES: dict[tuple, dict] = {}
_EXPLICIT = re.compile(r'<a\s+(?:id|name)="([^"]+)"')
_MARKUP = re.compile(r"</?(?:code|em|strong|b|i|a|span|kbd|del|sub|sup)\b[^>]*>")   # inline markup only: "<kind>" in a heading is text
# A screenshot in a guide: fitted to its column by drishti_help.css and wrapped in a link that opens it full size (UX-03).
_RELATIVE_SRC = re.compile(r'(<img\b[^>]*?\b)src="((?![a-z][a-z0-9+.-]*:|/|#|data:)[^"]+)"', re.I)
_IMG = re.compile(r'(<a\b[^>]*>\s*)?(<img\b[^>]*?\bsrc="([^"]+)"[^>]*>)')
# A link written in a guide: relative links are resolved against the guide's file (DOC-18).
_LINK = re.compile(r'<a href="([^"]*)"([^>]*)>(.*?)</a>', re.S)
_EXTERNAL = re.compile(r"^(?:[a-z][a-z0-9+.-]*:|/|#)", re.I)
# A link to a product document of the pinned release on GitHub: product repository, tag, path, anchor. The console shows the copy that ships
# in docs/products/<product>/<tag>/<path> (tools/docs/product_docs.py) when it has that exact tag and path, so Help works offline.
_PRODUCT_LINK = re.compile(r"^https://github\.com/drishti-platform/(drishti-[a-z-]+)/blob/([^/#?]+)/([^#?]+\.md)(#.*)?$")
_FRONT = re.compile(r"\A(?:\s*<!--.*?-->)*\s*(---\n.*?\n---\n)", re.S)


_WORDS = ["zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen",
          "seventeen", "eighteen", "nineteen"]
_TENS = ["", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety"]


def _word(n: int) -> str:
    """A number below a hundred in words ("thirty-two"); the figure itself from a hundred."""
    if n < 20:
        return _WORDS[n]
    if n < 100:
        return _TENS[n // 10] + ("-" + _WORDS[n % 10] if n % 10 else "")
    return str(n)


def tutorial_count_word(docs_dir: Path) -> str:
    """How many written tutorials the docs hold (``docs/tutorials/NN-*.md``), in a capitalised word ("Eighteen"): the cards that name the number read it from here."""
    n = len(list((Path(docs_dir) / "tutorials").glob("[0-9][0-9]-*.md"))) if docs_dir else 0
    return _word(n).capitalize()


def github_slug(text: str) -> str:
    """A heading's anchor as GitHub writes it: lower case, punctuation dropped, each space a hyphen.

    Nothing is collapsed, so "Delta — Delta Lake" is ``delta--delta-lake`` (DOC-19). Letters of any script stay.
    """
    v = html.unescape(_MARKUP.sub("", text)).strip().lower()   # the toc hands over plain text, so "<kind>" stays
    v = re.sub(r"[^\w\- ]", "", v)
    return v.replace(" ", "-")


class GithubSlugger:
    """Unique anchors in one document the way GitHub numbers repeats: ``name``, ``name-1``, ``name-2``."""

    def __init__(self):
        self._seen: dict[str, int] = {}

    def __call__(self, text: str, _separator: str = "-") -> str:
        slug = base = github_slug(text)
        while slug in self._seen:
            self._seen[base] += 1
            slug = f"{base}-{self._seen[base]}"
        self._seen[slug] = 0
        return slug


_HEADING = re.compile(r"^(#{1,6})\s+(.*?)\s*#*\s*$")
_FENCE = re.compile(r"^\s*(`{3,}|~{3,})")
INTRO = "@intro"      # help.yaml section: the document's opening, up to its first "##" heading (or up to ``until:``): the page of a document split into pages
END = "@end"          # help.yaml until: to the end of the document
AUTO_PACK = 230 * 1024    # ``split: auto``: the most markdown bytes of one page, consecutive "##" sections packed top-down


def _scan(lines: list[str]) -> list[tuple[int, int, str]]:
    """Every heading outside a code fence: ``(line index, level, words)``. A fence closes with its own marker, as long or longer (a block of four
    backticks holds ``##`` lines and three-backtick fences)."""
    out, mark = [], ""
    for i, line in enumerate(lines):
        f = _FENCE.match(line)
        if mark:
            if f and f.group(1)[0] == mark[0] and len(f.group(1)) >= len(mark) and line.strip() == f.group(1):
                mark = ""
            continue
        if f:
            mark = f.group(1)
            continue
        m = _HEADING.match(line)
        if m:
            out.append((i, len(m.group(1)), m.group(2).strip()))
    return out


def _span(lines: list[str], heads: list, words: str, until: str = "") -> tuple[int, int, int, int] | None:
    """Where a page sits in its document: ``(first line, end line, first heading, end heading)`` (the end ones exclusive), or None when the
    heading ``words`` is not there. ``INTRO``: from the top to the first ``##`` heading, or to the heading ``until``. A heading: down to the heading
    ``until`` (any level; ``END`` = the document's end), else to the next heading of its level or higher."""
    if words == INTRO:
        h0, start = 0, 0
        stop = next((k for k, h in enumerate(heads) if (h[2] == until if until else h[1] == 2)), len(heads))
    else:
        h0 = next((k for k, h in enumerate(heads) if h[2] == words), None)
        if h0 is None:
            return None
        start, level = heads[h0][0], heads[h0][1]
        if until == END:
            stop = len(heads)
        elif until:
            stop = next((k for k in range(h0 + 1, len(heads)) if heads[k][2] == until), len(heads))
        else:
            stop = next((k for k in range(h0 + 1, len(heads)) if heads[k][1] <= level), len(heads))
    return start, (heads[stop][0] if stop < len(heads) else len(lines)), h0, stop


def _section(text: str, words: str, until: str = "") -> str:
    """The section of a document whose heading says ``words`` (outside code fences), up to the next heading of its level or higher, or up to the
    heading ``until``; its heading becomes the page's one ``#`` heading. ``INTRO``: the document's opening."""
    lines = text.splitlines()
    span = _span(lines, _scan(lines), words, until)
    if span is None:
        return "\n"
    out = lines[span[0]:span[1]]
    if words != INTRO:
        out[0] = "# " + words
    return "\n".join(out) + "\n"


class _Anchors:
    """The anchors of a split document's headings, numbered over the whole document (as GitHub does), so a page that holds one section keeps
    the anchors the whole document has: the k-th heading rendered gets the k-th anchor."""

    def __init__(self, anchors: list[str]):
        self._anchors, self._k, self._fallback = anchors, 0, GithubSlugger()

    def __call__(self, text: str, _separator: str = "-") -> str:
        k, self._k = self._k, self._k + 1
        return self._anchors[k] if k < len(self._anchors) else self._fallback(text)


def _markdown(slugify) -> markdown.Markdown:
    return markdown.Markdown(extensions=["tables", "fenced_code", "sane_lists", "admonition", "attr_list", "toc"],
                             extension_configs={"toc": {"toc_depth": "2-3", "slugify": slugify}})


_TERM_ITEM = re.compile(r"<li><strong>([^<]+)</strong>:")


def term_ids(body: str) -> str:
    """A Knowledge page's glossary bullets (``- **Term**: meaning``, a module's page) get the term's anchor, the kernel's scheme
    (``term-<x>``, core/knowledge.py), so a link to a term lands on it; an anchor the page already has is not given twice."""
    from core.knowledge import anchor

    have = set(re.findall(r'id="([^"]+)"', body))

    def one(m: re.Match) -> str:
        a = anchor(html.unescape(m.group(1)))
        if a in have:
            return m.group(0)
        have.add(a)
        return f'<li id="{a}"><strong>{m.group(1)}</strong>:'
    return _TERM_ITEM.sub(one, body)


@dataclass(frozen=True)
class Guide:
    slug: str
    title: str
    summary: str
    icon: str
    kind: str
    category: str
    path: Path
    listed: bool = True
    packs: tuple = ()                 # the packs the guide is about (a pack's own guide; help.yaml packs:), for an edition's help filter
    pack: str = ""                    # help.yaml pack:, the one pack whose Admin switch the page follows: shown only while the server has it on
    roles: tuple = ()                 # help.yaml roles: only people with one of these roles (or an administrator) see the guide; empty = everyone
    engine: str = ""                  # help.yaml engine: the compute engine the guide is about; hidden while it runs nowhere (ADMIN_GUIDE.md)
    pair: str = ""                    # help.yaml pair: the tutorial drawn beside this guide on its section's page
    group: str = ""                   # the group of its section it sits in (help.yaml groups[].title)
    domain: str = ""                  # help.yaml domain: the domain module the page belongs to (external_data, news_and_events, reference_data, an application's module); core when not said
    parent: str = ""                  # a subpage of a guide folder: the slug of the folder's index page (help.yaml children:); it has no row of its own
    children: tuple = ()              # a guide folder's index page: its subpages in order (help.yaml children:); the folder counts as one page
    section: str = ""                 # help.yaml section: the page is that one section (a heading's words) of its doc:, not the whole document
    until: str = ""                   # help.yaml until: with section:, the page runs down to this heading (any level; "@end" = the document's end)
    packed: bool = False              # the first page of a document packed into pages by split: auto: it lists the others
    auto: bool = False                # help.yaml split: auto, or an unlisted document: packed into pages when it is above the page budget

    def permits(self, ident) -> bool:
        """Whether this person may see the guide: an unrestricted guide anyone; a guide with ``roles:`` (an internal page such as the
        capability statement, ``roles: [admin]``) only an administrator or someone holding one of its roles. Nobody signed in: no."""
        if not self.roles:
            return True
        if ident is None:
            return False
        return bool(getattr(ident, "is_admin", False)) or bool(set(self.roles) & set(getattr(ident, "roles", ()) or ()))


class Library:
    """Loads the catalogue once; renders and searches guides on demand. Thread-safe for reads.

    ``categories`` are the help centre's sections (the sitemap's ``help-sections:``, their pages from help.yaml ``sections:``), in order: ``{id, name, icon, blurb, roles, groups, guides}``,
    each group ``{title, words, guides}`` and ``guides`` every page of the section in order; a page's ``category`` is its section's id."""

    def __init__(self, console_dir: Path, catalogue: Path, docs_dir: Path, packs: list | None = None, sections: list | None = None):
        """``sections``: the sections' heads in order ({id, name, icon, blurb, roles}; default: the sitemap's help-sections:); the
        catalogue lists each section's groups of pages by its id."""
        self.docs_dir = docs_dir
        data = yaml.safe_load(catalogue.read_text(encoding="utf-8"))
        if sections is None:
            from core.menus import help_sections
            sections = help_sections(console_dir)
        from core import modules
        pages = {str(sec.get("id")): sec for sec in [*(data.get("sections") or []), *modules.help_pages()]}
        from core import help_meta                         # the other repositories' documents (docs/products/*/help.yaml): extra groups of their head
        listed = [g for sec in pages.values() for grp in sec.get("groups") or [] for g in grp.get("guides") or []]
        extra = help_meta.product_sections(docs_dir, [str(h["id"]) for h in sections], {str(g.get("slug")) for g in listed},
                                           {str(g.get("doc")) for g in listed if g.get("doc")})
        for sid, groups in extra.items():
            pages[sid] = {**pages.get(sid, {}), "groups": [*(pages.get(sid, {}).get("groups") or []), *groups]}
        self.extra = {str(g["slug"]): {k: g[k] for k in ("track", "product") if g.get(k)} for groups in extra.values() for grp in groups for g in grp["guides"]}
        self.categories = []
        self.guides: dict[str, Guide] = {}
        self.packages: set[Path] = set()      # the folders of the hosted module parts whose pages are guides (core/module_parts.py _help: package)
        self.documents = {str(k): str(v) for k, v in (data.get("documents") or {}).items()}
        for head in sections:
            sec = {**pages.get(str(head["id"]), {}), **head}
            groups = []
            for grp in sec.get("groups", []):
                items = []
                for g in grp.get("guides", []):
                    src = g.get("doc")
                    path = (docs_dir / src) if src else (console_dir / "web" / "guides" / f"{g['slug']}.md")
                    kids = []
                    for c in g.get("children") or []:
                        cpath = docs_dir / c["doc"]
                        if cpath.exists():
                            kids.append(Guide(c["slug"], c["title"], c.get("summary", ""), c.get("icon", "journal-text"), "reference", sec["id"], cpath,
                                              roles=tuple(str(r) for r in (g.get("roles") or ())), engine=str(g.get("engine") or ""), group=str(grp.get("title") or ""),
                                              domain=str(c.get("domain") or g.get("domain") or ""), parent=g["slug"], section=str(c.get("section") or ""), until=str(c.get("until") or "")))
                    guide = Guide(g["slug"], g["title"], g.get("summary", "").replace("{tutorials}", tutorial_count_word(docs_dir)), g.get("icon", "journal-text"),
                                  g.get("kind", "reference" if src else "guide"), sec["id"], path, packs=tuple(g.get("packs") or ()), pack=str(g.get("pack") or ""),
                                  roles=tuple(str(r) for r in (g.get("roles") or ())), engine=str(g.get("engine") or ""),
                                  pair=str(g.get("pair") or ""), group=str(grp.get("title") or ""), domain=str(g.get("domain") or ""), children=tuple(kids),
                                  section=str(g.get("section") or ""), until=str(g.get("until") or ""), auto=str(g.get("split") or "") == "auto")
                    if path.exists():
                        self.guides[guide.slug] = guide
                        if g.get("package"):
                            self.packages.add(Path(g["package"]).resolve())
                        for kid in kids:
                            self.guides[kid.slug] = kid
                        items.append(guide)
                groups.append({"title": str(grp.get("title") or ""), "words": [str(w) for w in grp.get("words") or []], "guides": items})
            self.categories.append({"id": sec["id"], "name": sec["name"], "icon": sec.get("icon", "book"), "blurb": sec.get("blurb", ""),
                                    "roles": tuple(str(r) for r in sec.get("roles") or ()), "groups": groups,
                                    "guides": [g for grp in groups for g in grp["guides"]]})
        cats = {c["id"]: c for c in self.categories}
        self.contextual = dict(data.get("contextual", {}))
        self.moved = {str(k): str(v) for k, v in (data.get("moved") or {}).items()}   # a merged page's old slug -> its new address (help.yaml moved:)
        self.most_used = [dict(m) for m in data.get("most-used") or [] if isinstance(m, dict) and m.get("slug")]
        pack_group = str(data.get("pack-group") or "From the packs")
        renamed = {str(k): str(v) for k, v in (data.get("section-moved") or {}).items()}
        for pack in packs or []:
            for g in pack.get("guides", []):
                if not g["path"].exists() or g["slug"] in self.guides:
                    continue
                cid = str(g.get("category") or "")
                cat = cats.get(cid) or cats.get(renamed.get(cid, "")) or cats.get("get-started") or self.categories[0]
                grp = next((x for x in cat["groups"] if x["title"] == pack_group), None)
                if grp is None:
                    grp = {"title": pack_group, "words": [], "guides": []}
                    cat["groups"].append(grp)
                guide = Guide(g["slug"], g["title"], g.get("summary", ""), g.get("icon", "journal-text"),
                              g.get("kind", "guide"), cat["id"], g["path"], packs=(g.get("pack"),) if g.get("pack") else (), group=pack_group)
                self.guides[guide.slug] = guide
                grp["guides"].insert(0 if g["slug"] == "getting-started" else len(grp["guides"]), guide)
                cat["guides"] = [x for gr in cat["groups"] for x in gr["guides"]]
            self.contextual.update({k: v for k, v in pack.get("contextual", {}).items() if v in self.guides})
        know = cats.get("knowledge")
        hosted = modules.state().parts if know is not None else None          # the hosted modules' Knowledge pages (docs/knowledge/): the section's own group each
        for k in hosted.knowledge_pages() if hosted is not None else []:
            if k["slug"] in self.guides:
                continue
            grp = next((x for x in know["groups"] if x["title"] == k["module_title"]), None)
            if grp is None:
                grp = {"title": k["module_title"], "words": [], "guides": []}
                know["groups"].append(grp)
            guide = Guide(k["slug"], k["title"], "", "lightbulb", "knowledge", "knowledge", k["path"], domain=k["module"], group=k["module_title"])
            self.guides[guide.slug] = guide
            grp["guides"].append(guide)
            know["guides"] = [x for gr in know["groups"] for x in gr["guides"]]
        self.by_file = {g.path.resolve(): g.slug for g in self.guides.values() if not g.section or g.section == INTRO}   # a section page does not own its document; the opening page of a split one does
        self.listed = sum(1 for g in self.guides.values() if g.listed and not g.roles and not g.parent)      # a guide folder's subpages are part of its one page
        self._documents(cats)
        self._split_auto()

    def section(self, sid: str) -> dict | None:
        """The section of that id, or None."""
        return next((c for c in self.categories if c["id"] == sid), None)

    def _documents(self, cats: dict) -> None:
        """Every repository document not in the catalogue, unlisted, at a slug made from its path (DOC-18)."""
        root = self.docs_dir.parent
        found = sorted(self.docs_dir.rglob("*.md")) + sorted(root.glob("*.md")) if self.docs_dir.is_dir() else []
        for path in found:
            path = path.resolve()
            if path in self.by_file:
                continue
            try:
                rel = path.relative_to(root.resolve())
            except ValueError:
                continue
            slug = re.sub(r"[^a-z0-9]+", "-", str(rel.with_suffix("")).lower()).strip("-")
            if slug in self.guides:
                continue
            top = rel.parts[1] if len(rel.parts) > 2 and rel.parts[0] == self.docs_dir.name else ""
            cat = cats.get(self.documents.get(top, self.documents.get("default", "build"))) or self.categories[0]
            title = next((ln[2:].strip() for ln in path.read_text(encoding="utf-8").splitlines() if ln.startswith("# ")),
                         rel.stem)
            self.guides[slug] = Guide(slug, title, "", "file-earmark-text", "document", cat["id"], path, listed=False, auto=True)
            self.by_file[path] = slug

    def _split_auto(self) -> None:
        """A page with no hand-made children (``split: auto``, and every unlisted repository document) above the budget: its consecutive ``##``
        sections are packed top-down into pages of at most ``AUTO_PACK`` bytes of markdown. The first page keeps the slug and lists the others,
        which are ``<slug>-2``, ``<slug>-3`` ... titled "<title>: <first heading> to <last heading>"."""
        for slug in [k for k, g in self.guides.items() if g.auto and not g.section and not g.parent and not g.children]:
            g = self.guides[slug]
            try:
                if g.path.stat().st_size <= AUTO_PACK:
                    continue
                lines = g.path.read_text(encoding="utf-8").splitlines(keepends=True)
            except OSError:
                continue
            heads = [h for h in _scan([ln.rstrip("\r\n") for ln in lines]) if h[1] == 2]
            if len(heads) < 2:
                continue
            bounds = [h[0] for h in heads] + [len(lines)]
            pages, first, used = [], 0, sum(len(x.encode("utf-8")) for x in lines[:bounds[0]])
            for k in range(len(heads)):
                size = sum(len(x.encode("utf-8")) for x in lines[bounds[k]:bounds[k + 1]])
                if k > first and used + size > AUTO_PACK:
                    pages.append((first, k))
                    first, used = k, 0
                used += size
            pages.append((first, len(heads)))
            if len(pages) < 2:
                continue
            plain = lambda t: re.split(r" [—–] | \(", t.replace("`", ""))[0].strip()      # the heading's name, not its subtitle or date
            kids = []
            for n, (a, b) in enumerate(pages[1:], 2):
                stop = heads[pages[n - 1 + 1][0]][2] if n < len(pages) else END
                kids.append(replace(g, slug=f"{slug}-{n}", title=f"{g.title}: {plain(heads[a][2])} to {plain(heads[b - 1][2])}", summary="", section=heads[a][2],
                                    until=stop, parent=slug, auto=False, listed=False))
            self.guides[slug] = replace(g, section=INTRO, until=heads[pages[1][0]][2], children=tuple(kids), packed=True)
            for kid in kids:
                self.guides[kid.slug] = kid

    def _anchors(self, path: Path) -> tuple[list, list, list[str]]:
        """A document's headings (outside fences), its lines, and the anchor of each heading numbered over the whole document; read once per version."""
        st = path.stat()
        hit = _ANCHORS.get(path)
        if hit and hit[0] == (st.st_mtime_ns, st.st_size):
            return hit[1]
        lines = path.read_text(encoding="utf-8").splitlines()
        heads = _scan(lines)
        text = "\n\n".join("#" * h[1] + " " + h[2] for h in heads)
        ids = re.findall(r'<h[1-6][^>]*\bid="([^"]+)"', _markdown(GithubSlugger()).convert(text))
        if len(ids) != len(heads):                      # an anchor that the converter did not give (a heading it did not read as one): GitHub's own
            slugger = GithubSlugger()
            ids = [slugger(h[2]) for h in heads]
        _ANCHORS[path] = ((st.st_mtime_ns, st.st_size), (heads, lines, ids))
        return heads, lines, ids

    def _family(self, slug: str) -> dict[str, tuple[str, bool]]:
        """For a document that is one page per section (its opening page ``slug`` and the children): every heading anchor -> (the page it is on,
        whether it is that page's own title heading). Empty for any other page."""
        g = self.guides.get(slug)
        kids = [c for c in (g.children if g else ()) if c.section]
        if not g or g.section != INTRO or not kids:
            return {}
        st = g.path.stat()
        key = (g.path, slug, st.st_mtime_ns, st.st_size, tuple((c.slug, c.section, c.until) for c in g.children), g.until)
        if key in _FAMILIES:
            return _FAMILIES[key]
        heads, lines, ids = self._anchors(g.path)
        out: dict[str, tuple[str, bool]] = {}
        beside = [o for o in self.guides.values() if o.path == g.path and not o.parent and o.slug != slug and o.section and o.section != INTRO]
        for page, own in [(g, False), *[(c, True) for c in kids], *[(o, True) for o in beside]]:    # beside: another page of the same document (a tutorial, the developer page)
            span = _span(lines, heads, page.section, page.until)
            if span:
                for k in range(span[2], span[3]):
                    out[ids[k]] = (page.slug, own and k == span[2])
                for i in range(span[0], span[1]):          # an anchor written in the text (<a id="..."></a>) is on the page that holds its line
                    for a in _EXPLICIT.findall(lines[i]):
                        out.setdefault(a, (page.slug, False))
        _FAMILIES[key] = out
        return out

    def address(self, target: str) -> str:
        """``slug#anchor`` (a help.yaml ``contextual:`` or ``knowledge:`` target, a link) as the page that holds the anchor: ``child#anchor`` when
        ``slug`` is a document that is one page per section and the anchor is on a child page; any other target is unchanged."""
        slug, _, anchor = target.partition("#")
        if not anchor:
            return target
        page = self._family(self.guides[slug].parent or slug).get(anchor) if slug in self.guides else None
        if not page:
            return target
        return page[0] if page[1] else f"{page[0]}#{anchor}"

    def render(self, slug: str) -> dict:
        g = self.guides[slug]
        st = g.path.stat()
        stamp = (st.st_mtime_ns, st.st_size)                  # the source's version: a page renders once per version, never per request
        key = (g.path, g.section, g.until, g.category)
        hit = _RENDERED.get(key)
        if hit and hit[0] == stamp:
            return hit[1]
        with _RENDER_LOCKS.setdefault(key, threading.Lock()):   # requests (and the warm-up) that ask together for one big page wait for one render
            hit = _RENDERED.get(key)
            if hit and hit[0] == stamp:
                return hit[1]
            body, md = self._html(g.path, section=g.section, until=g.until, page=slug)
            if g.category == "knowledge":
                body = term_ids(body)
            toc = [{"id": t["id"], "name": t["name"], "children": [{"id": c["id"], "name": c["name"]} for c in t.get("children", [])]}
                   for t in md.toc_tokens]
            text = html.unescape(_TAG.sub(" ", body))
            flat = re.sub(r"\s+", " ", text)
            if g.packed:                        # the first page of a document packed into pages lists the others
                links = "".join(f'<li><a href="/help/{c.slug}">{html.escape(c.title)}</a></li>' for c in g.children)
                body += f'<h2 id="pages-of-this-document">Pages of this document</h2>\n<ul>{links}</ul>\n'
                toc.append({"id": "pages-of-this-document", "name": "Pages of this document", "children": []})
                text = html.unescape(_TAG.sub(" ", body))
                flat = re.sub(r"\s+", " ", text)
            out = {"html": body, "toc": toc, "text": flat, "low": flat.lower()}      # "low": the search index's entry, built with the render, once per version
            _RENDERED[key] = (stamp, out)
            return out

    def render_whole(self, slug: str) -> dict:
        """A document that is one page per section as one page again: the opening page and its children in document order (each child's
        heading restored). For a view that must see the whole document at once (Help → Configuration's search, Admin → Configuration's rows);
        any other page is its own render."""
        g = self.guides[slug]
        kids = [c for c in g.children if c.section]
        if g.section != INTRO or not kids:
            return self.render(slug)
        heads, _lines, ids = self._anchors(g.path)
        parts = [self.render(slug)]
        for c in kids:
            span = _span(_lines, heads, c.section, c.until)
            title = f'<h{heads[span[2]][1]} id="{ids[span[2]]}">{html.escape(c.section.replace("`", ""))}</h{heads[span[2]][1]}>\n' if span else ""
            part = self.render(c.slug)
            parts.append({**part, "html": title + part["html"]})
        return {"html": "".join(p["html"] for p in parts), "toc": [t for p in parts for t in p["toc"]],
                "text": " ".join(p["text"] for p in parts), "low": " ".join(p["low"] for p in parts)}

    def warm(self) -> int:
        """Renders every page not rendered yet (in a worker thread: the first global search then reads cached text); the count."""
        n = 0
        for slug in list(self.guides):
            try:
                self.render(slug)
                n += 1
            except Exception:  # noqa: BLE001 - a page that does not render is shown with its error when opened, as before
                pass
        return n

    def _html(self, path: Path, text: str | None = None, section: str = "", until: str = "", page: str = "") -> tuple[str, markdown.Markdown]:
        """A markdown file (or ``text`` of it, or one ``section`` of it) as help HTML: examples, boxes, tables, screenshots and links to other documents.
        ``page``: a page of a document that is one page per section (the slug of its opening page): the page keeps the anchors the whole document has,
        and an in-page link (``#anchor``) to a heading on another page leads to that page (``/help/<slug>#anchor``)."""
        text = path.read_text(encoding="utf-8") if text is None else text
        slugger = GithubSlugger()
        family = self._family(self.guides[page].parent or page) if page in self.guides else {}
        if section:
            lines = text.splitlines()
            span = _span(lines, _scan(lines), section, until)
            if span and family:
                slugger = _Anchors(self._anchors(path)[2][span[2]:span[3]])
            text = _section(text, section, until)
        md = _markdown(slugger)
        front = _FRONT.match(text)                                                   # a README's YAML front matter (the README standard) is data, not text
        body = md.convert(text[:front.start(1)] + text[front.end():] if front else text)
        body = _CODE.sub(_figure, body)
        body = re.sub(r'<div class="admonition (\w+)">\s*<p class="admonition-title">',
                      lambda m: f'<div class="help-box {_BOX.get(m.group(1), "concept")}">\n<p class="hb-title">', body)
        body = body.replace("<table>", '<div class="tbl-wrap"><table class="tbl help-tbl">').replace("</table>", "</table></div>")
        body = _ALIGN.sub(r' class="ta-\1"', body)                                   # aligned columns: a class, never an inline style (CSP)
        body = re.sub(r"<h1[^>]*>.*?</h1>", "", body, count=1, flags=re.S)       # the page template writes the one <h1>
        body = re.sub(r"<(/?)h1\b", r"<\1h2", body)                                  # any other becomes a section heading (UX-18)
        body = _RELATIVE_SRC.sub(lambda m: self._picture(path, m), body)         # a picture beside a guide in docs/ is served at /help/files/
        body = _IMG.sub(_full_size, body)
        body = _LINK.sub(lambda m: self._link(path, m), body)
        if family:
            body = re.sub(r'href="#([^"]+)"', lambda m: self._family_link(family, m, page), body)
        return body, md

    @staticmethod
    def _family_link(family: dict, m: re.Match, page: str) -> str:
        """An in-page link on one page of a split document: kept when its heading is on this page, else the page that holds it."""
        hit = family.get(html.unescape(m.group(1)))
        if hit and hit[0] == page:
            return f'href="/help/{page}"' if hit[1] else m.group(0)       # the page's own title carries no anchor: the link is the page
        if not hit:
            return m.group(0)
        return f'href="/help/{hit[0]}"' if hit[1] else f'href="/help/{hit[0]}#{m.group(1)}"'

    def _picture(self, source: Path, m: re.Match) -> str:
        """``<img src="img/x.png">`` in a guide under docs/: the file beside the guide, shown through ``/help/files/``. One that is not there is left
        alone with ``data-unavailable``, so the help-centre crawl and the screenshots test see it."""
        target = self._resolve(source, html.unescape(m.group(2)))
        try:
            rel = target.relative_to(self.docs_dir.resolve())
        except ValueError:
            return m.group(0)
        if not target.is_file():
            return f'{m.group(1)}data-unavailable="{m.group(2)}" src="{m.group(2)}"'
        return f'{m.group(1)}src="/help/files/{html.escape(rel.as_posix())}"'

    def _resolve(self, source: Path, target: str) -> Path:
        """A relative link or picture of a guide: beside the guide; a target into ``docs/`` that is not there (a pack's guide, which the
        console keeps by its digest in its own temp folder, links ``../../../../docs/guides/X.md`` as it sits in its pack) is the document of
        that name among the documents this console ships (``docs_dir``), as a pack README's links are (core/readmes.py)."""
        path = (source.parent / target).resolve()
        if not path.exists() and "docs/" in target:
            shipped = (self.docs_dir / target.rsplit("docs/", 1)[1]).resolve()
            if shipped.exists():
                return shipped
        if not path.exists() and self.docs_dir.resolve() not in source.resolve().parents:
            # a copy of a shipped document outside docs/ (a module package carries docs/guides/rupaka/X.md as guides/X.md): its links as they
            # stand beside the one shipped document of that name
            original = self._shipped_original(source.name)
            if original is not None:
                shipped = (original.parent / target).resolve()
                if shipped.exists():
                    return shipped
        return path

    def _package_file(self, source: Path, path: Path) -> str | None:
        """For a page of a hosted module part (its folder, as the module's Help names it: ``package`` of the page), the package path of
        ``path`` when it lies in a top folder the console's copy does not carry (a pack README under ``packs/``: the console keeps only the
        parts it shows), else None. A target in a folder the copy does carry that is not there stays a dead link, so the help-centre crawl
        still finds a broken one."""
        src = source.resolve()
        root = next((r for r in self.packages if r in src.parents), None)
        if root is None:
            return None
        try:
            rel = path.resolve().relative_to(root)
        except ValueError:
            return None
        return rel.as_posix() if len(rel.parts) > 1 and not (root / rel.parts[0]).exists() else None

    def _shipped_original(self, name: str) -> Path | None:
        """The one document named ``name`` under ``docs_dir`` (None when none or several), found once per name."""
        cache = self.__dict__.setdefault("_originals", {})
        if name not in cache:
            found = [p for p in self.docs_dir.rglob(name) if p.is_file()] if name.endswith(".md") else []
            cache[name] = found[0].resolve() if len(found) == 1 else None
        return cache[name]

    def fragment(self, path: Path, text: str | None = None) -> str:
        """One markdown note (an example's, as ``text`` of ``path``) as help HTML, its links resolved like any guide's."""
        return self._html(path, text)[0]

    def product_link(self, href: str) -> str | None:
        """``/help/<slug>#anchor`` for a GitHub link to a bundled product document (that exact tag and path), else None: the link stays as it is."""
        m = _PRODUCT_LINK.match(href)
        if not m:
            return None
        from core.help_meta import listings
        product = next((str(x.get("product")) for x in listings(self.docs_dir) if x.get("repo") == m.group(1)), m.group(1).removeprefix("drishti-"))
        copy = (self.docs_dir / "products" / product / m.group(2) / m.group(3)).resolve()
        slug = self.by_file.get(copy)
        return f"/help/{slug}{m.group(4) or ''}" if slug else None

    def _near_anchor(self, path: Path, anchor: str) -> str:
        """``#name`` written for a heading the generator titled ``name : Type`` (anchor ``name--type``): the one heading anchor that starts
        with ``name-`` when the document has no ``name`` itself; any other anchor as written."""
        if not anchor or not path.suffix == ".md" or not path.is_file():
            return anchor
        try:
            heads, lines, ids = self._anchors(path)
        except (OSError, UnicodeDecodeError):
            return anchor
        want = anchor[1:]
        if want in ids or any(want in _EXPLICIT.findall(ln) for ln in lines if "<a " in ln):
            return anchor
        near = [i for i in ids if i.startswith(want + "-")]
        return f"#{near[0]}" if len(near) == 1 else anchor

    def _split_api_page(self, path: Path, anchor: str) -> str | None:
        """A pinned product's ``docs/API.md#<library>``: since Elements 3.8.0 the API reference is an index and each library has its own page
        (``docs/api/<library>.md``), so the old section anchor names that page (a library split into a family names its ``-core`` page; a link in a document of the tag, which is not edited here)."""
        if path.name != "API.md" or not anchor or "products" not in path.parts:
            return None
        api = path.parent / "api"
        # a library that Elements 4 split into a family (drishti-events -> drishti-events-core, -link, ...): the old anchor names its core page
        return self.by_file.get((api / f"{anchor}.md").resolve()) or self.by_file.get((api / f"{anchor}-core.md").resolve())

    def _product_copy_target(self, source: Path, target: str) -> str | None:
        """A relative link inside a copied product document to a file that was not copied: the same file of that tag on GitHub."""
        base = (self.docs_dir / "products").resolve()
        try:
            product, tag, *_ = source.resolve().relative_to(base).parts
        except ValueError:
            return None
        root = base / product / tag
        try:
            rel = (source.parent / target).resolve().relative_to(root)
        except ValueError:
            return None
        from core.help_meta import listings
        repo = next((str(x.get("repo")) for x in listings(self.docs_dir) if x.get("product") == product), f"drishti-{product}")
        return f"https://github.com/drishti-platform/{repo}/blob/{tag}/{rel.as_posix()}"

    def _link(self, source: Path, m: re.Match) -> str:
        """A link between documents opens inside the help centre (an example's note opens on the Examples page); a
        repository file it cannot show is named, not linked.

        A link that resolves to nothing at all keeps ``data-unavailable`` so the help-centre crawl test fails on it.
        """
        href = html.unescape(m.group(1))
        local = self.product_link(href)
        if local:
            return f'<a href="{html.escape(local)}"{m.group(2)}>{m.group(3)}</a>'
        direct = re.match(r"^/help/([\w-]+)(#.+)$", href)
        if direct and direct.group(1) in self.guides:       # an address written as /help/<slug>#anchor in a document: the page that holds the anchor
            return f'<a href="/help/{html.escape(self.address(direct.group(1) + direct.group(2)))}"{m.group(2)}>{m.group(3)}</a>'
        if not href or _EXTERNAL.match(href):
            return m.group(0)
        target, _, anchor = href.partition("#")
        if target.startswith("/help/reference/"):
            return m.group(0)                        # the built API references (Help -> Developer, core/api_reference.py): not a document
        anchor = f"#{anchor}" if anchor else ""
        path = self._resolve(source, target)
        if path.is_dir() and (path / "README.md").exists():
            path = path / "README.md"
        slug = self.by_file.get(path)
        split = self._split_api_page(path, anchor[1:])
        if split:
            return f'<a href="/help/{html.escape(split)}"{m.group(2)}>{m.group(3)}</a>'
        if slug:
            anchor = self._near_anchor(path, anchor)
            where = self.address(slug + anchor)      # a link into a document that is one page per section: the page that holds the anchor
            return f'<a href="/help/{html.escape(where)}"{m.group(2)}>{m.group(3)}</a>'
        ex = self.guides.get("examples")
        if ex and path.parent == ex.path.parent.resolve() and path.suffix == ".md" and path.exists():
            return f'<a href="/help/examples#{html.escape(path.stem)}"{m.group(2)}>{m.group(3)}</a>'
        gh = None if slug else self._product_copy_target(source, target)
        if gh:
            return f'<a href="{html.escape(gh + anchor)}"{m.group(2)}>{m.group(3)}</a>'
        if not path.exists():
            if "/" not in target and "." not in target:
                return m.group(0)                    # a console guide's link to another guide by slug: /help/<slug>
            held = self._package_file(source, path)
            if held is not None:                     # a module package's file the console's copy of its parts does not carry: named
                return f'<span class="help-repo" title="In the module package: {html.escape(held)}">{m.group(3)}</span>'
            try:
                gone = path.relative_to(self.docs_dir.resolve()).as_posix()
            except ValueError:
                gone = ""
            if gone in self.moved:                   # a removed document (help.yaml moved:): the link opens its new home
                return f'<a href="/help/{html.escape(self.address(self.moved[gone]))}"{m.group(2)}>{m.group(3)}</a>'
            return f'<a href="#" data-unavailable="{html.escape(target)}"{m.group(2)}>{m.group(3)}</a>'
        try:
            shown = path.relative_to(self.docs_dir.parent.resolve())
        except ValueError:
            shown = Path(target)
        return f'<span class="help-repo" title="In the repository: {html.escape(str(shown))}">{m.group(3)}</span>'


def _full_size(m: re.Match) -> str:
    """An image not already inside a link opens full size in a new tab; the guide shows it fitted to the column."""
    if m.group(1):
        return m.group(0)
    return f'<a class="help-shot" href="{m.group(3)}" target="_blank" rel="noopener" title="Open full size">{m.group(2)}</a>'


def _figure(m: re.Match) -> str:
    lang = m.group(1) or "text"
    body = m.group(2)
    first = html.unescape(body).strip().splitlines()[0] if body.strip() else ""
    caption = first[2:].strip() if first.startswith(("# ", "// ")) and len(first) < 80 else lang
    return (f'<figure class="help-example"><figcaption><span><i class="bi bi-terminal" aria-hidden="true"></i> '
            f'{html.escape(caption)}</span><span class="lang">{html.escape(lang)}</span><button type="button" class="copy" '
            f'data-copy aria-label="Copy this example"><i class="bi bi-clipboard" aria-hidden="true"></i> Copy</button>'
            f"</figcaption><pre><code>{body}</code></pre></figure>")
