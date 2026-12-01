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
The QA records (``docs/qa/``, history) are reachable by link like that, but never listed and never searched.
"""
from __future__ import annotations

import html
import re
import threading
from dataclasses import dataclass
from pathlib import Path

import markdown
import yaml

_ALIGN = re.compile(r'\s+style="text-align:\s*(left|right|center);?"')
_CODE = re.compile(r'<pre><code(?: class="language-([\w+-]+)")?>(.*?)</code></pre>', re.S)
_BOX = {"tip": "tip", "warning": "warn", "danger": "warn", "note": "concept", "info": "concept", "example": "concept"}
_TAG = re.compile(r"<[^>]+>")
# Rendered pages by file, shared by every library (each pack set has its own library, the same core guides): rendering all of them takes
# seconds, and the global search reads every page's text, so warm() fills it once in a worker thread when the console starts.
_RENDERED: dict[tuple[Path, str], tuple[tuple[int, int], dict]] = {}
_RENDER_LOCKS: dict[tuple[Path, str], threading.Lock] = {}
_MARKUP = re.compile(r"</?(?:code|em|strong|b|i|a|span|kbd|del|sub|sup)\b[^>]*>")   # inline markup only: "<kind>" in a heading is text
# A screenshot in a guide: fitted to its column by drishti_help.css and wrapped in a link that opens it full size (UX-03).
_RELATIVE_SRC = re.compile(r'(<img\b[^>]*?\b)src="((?![a-z][a-z0-9+.-]*:|/|#|data:)[^"]+)"', re.I)
_IMG = re.compile(r'(<a\b[^>]*>\s*)?(<img\b[^>]*?\bsrc="([^"]+)"[^>]*>)')
# A link written in a guide: relative links are resolved against the guide's file (DOC-18).
_LINK = re.compile(r'<a href="([^"]*)"([^>]*)>(.*?)</a>', re.S)
_EXTERNAL = re.compile(r"^(?:[a-z][a-z0-9+.-]*:|/|#)", re.I)
# A link to a product document of the pinned release on GitHub: product repository, tag, path, anchor. The console shows the copy that ships
# in docs/products/<product>/<tag>/<path> (tools/docs/product_docs.py) when it has that exact tag and path, so Help works offline.
_PRODUCT_LINK = re.compile(r"^https://github\.com/drishti-platform/(drishti-(?:rachana|elements))/blob/([^/#?]+)/([^#?]+\.md)(#.*)?$")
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
INTRO = "@intro"      # help.yaml section: the document's opening, up to its first "##" heading (the page of a document split into one page per section)


def _section(text: str, words: str) -> str:
    """The section of a document whose heading says ``words`` (outside code fences), up to the next heading of its level or higher; its
    heading becomes the page's one ``#`` heading. ``INTRO``: the document's opening, up to its first ``##`` heading."""
    out, level, fence = [], 0, False
    if words == INTRO:
        for line in text.splitlines():
            if line.startswith("```"):
                fence = not fence
            if not fence and line.startswith("## "):
                break
            out.append(line)
        return "\n".join(out) + "\n"
    for line in text.splitlines():
        if line.lstrip().startswith("```"):
            fence = not fence
        m = None if fence else _HEADING.match(line)
        if m and not level and m.group(2).strip() == words:
            level = len(m.group(1))
            out.append("# " + words)
        elif m and level and len(m.group(1)) <= level:
            break
        elif level:
            out.append(line)
    return "\n".join(out) + "\n"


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
    domain: str = ""                  # help.yaml domain: the domain module the page belongs to (banking, external-data, news-and-events, reference-data); core when not said
    parent: str = ""                  # a subpage of a guide folder: the slug of the folder's index page (help.yaml children:); it has no row of its own
    children: tuple = ()              # a guide folder's index page: its subpages in order (help.yaml children:); the folder counts as one page
    section: str = ""                 # help.yaml section: the page is that one section (a heading's words) of its doc:, not the whole document

    def permits(self, ident) -> bool:
        """Whether this person may see the guide: an unrestricted guide anyone; a guide with ``roles:`` (an internal page such as the
        competitive analysis, ``roles: [admin]``) only an administrator or someone holding one of its roles. Nobody signed in: no."""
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
        self.categories = []
        self.guides: dict[str, Guide] = {}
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
                                              domain=str(c.get("domain") or g.get("domain") or ""), parent=g["slug"], section=str(c.get("section") or "")))
                    guide = Guide(g["slug"], g["title"], g.get("summary", "").replace("{tutorials}", tutorial_count_word(docs_dir)), g.get("icon", "journal-text"),
                                  g.get("kind", "reference" if src else "guide"), sec["id"], path, packs=tuple(g.get("packs") or ()), pack=str(g.get("pack") or ""),
                                  roles=tuple(str(r) for r in (g.get("roles") or ())), engine=str(g.get("engine") or ""),
                                  pair=str(g.get("pair") or ""), group=str(grp.get("title") or ""), domain=str(g.get("domain") or ""), children=tuple(kids),
                                  section=str(g.get("section") or ""))
                    if path.exists():
                        self.guides[guide.slug] = guide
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
        for pack in packs or []:
            for g in pack.get("guides", []):
                if not g["path"].exists() or g["slug"] in self.guides:
                    continue
                cat = cats.get(str(g.get("category") or "")) or cats.get("get-started") or self.categories[0]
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
        self.by_file = {g.path.resolve(): g.slug for g in self.guides.values() if not g.section or g.section == INTRO}   # a section page does not own its document; the opening page of a split one does
        self.listed = sum(1 for g in self.guides.values() if g.listed and not g.roles and not g.parent)      # a guide folder's subpages are part of its one page
        self._documents(cats)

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
            self.guides[slug] = Guide(slug, title, "", "file-earmark-text", "document", cat["id"], path, listed=False)
            self.by_file[path] = slug

    def render(self, slug: str) -> dict:
        g = self.guides[slug]
        st = g.path.stat()
        stamp = (st.st_mtime_ns, st.st_size)                  # the source's version: a page renders once per version, never per request
        key = (g.path, g.section)
        hit = _RENDERED.get(key)
        if hit and hit[0] == stamp:
            return hit[1]
        with _RENDER_LOCKS.setdefault(key, threading.Lock()):   # requests (and the warm-up) that ask together for one big page wait for one render
            hit = _RENDERED.get(key)
            if hit and hit[0] == stamp:
                return hit[1]
            split = {github_slug(c.section): c.slug for c in self.guides.values() if c.parent == slug and c.section} if g.section == INTRO else {}
            body, md = self._html(g.path, section=g.section, split=split)
            toc = [{"id": t["id"], "name": t["name"], "children": [{"id": c["id"], "name": c["name"]} for c in t.get("children", [])]}
                   for t in md.toc_tokens]
            text = html.unescape(_TAG.sub(" ", body))
            flat = re.sub(r"\s+", " ", text)
            out = {"html": body, "toc": toc, "text": flat, "low": flat.lower()}      # "low": the search index's entry, built with the render, once per version
            _RENDERED[key] = (stamp, out)
            return out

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

    def _html(self, path: Path, text: str | None = None, section: str = "", split: dict | None = None) -> tuple[str, markdown.Markdown]:
        """A markdown file (or ``text`` of it, or one ``section`` of it) as help HTML: examples, boxes, tables, screenshots and links to other documents.
        ``split``: the opening of a document that is one page per section: its in-page links to a section's heading (``#anchor``) lead to that page (``/help/<slug>``)."""
        md = markdown.Markdown(extensions=["tables", "fenced_code", "sane_lists", "admonition", "attr_list", "toc"],
                               extension_configs={"toc": {"toc_depth": "2-3", "slugify": GithubSlugger()}})
        text = path.read_text(encoding="utf-8") if text is None else text
        if section:
            text = _section(text, section)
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
        for anchor, slug in (split or {}).items():
            body = body.replace(f'href="#{anchor}"', f'href="/help/{slug}"')
        return body, md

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
        return path

    def fragment(self, path: Path, text: str | None = None) -> str:
        """One markdown note (an example's, as ``text`` of ``path``) as help HTML, its links resolved like any guide's."""
        return self._html(path, text)[0]

    def product_link(self, href: str) -> str | None:
        """``/help/<slug>#anchor`` for a GitHub link to a bundled product document (that exact tag and path), else None: the link stays as it is."""
        m = _PRODUCT_LINK.match(href)
        if not m:
            return None
        copy = (self.docs_dir / "products" / m.group(1).removeprefix("drishti-") / m.group(2) / m.group(3)).resolve()
        slug = self.by_file.get(copy)
        return f"/help/{slug}{m.group(4) or ''}" if slug else None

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
        return f"https://github.com/drishti-platform/drishti-{product}/blob/{tag}/{rel.as_posix()}"

    def _link(self, source: Path, m: re.Match) -> str:
        """A link between documents opens inside the help centre (an example's note opens on the Examples page); a
        repository file it cannot show is named, not linked.

        A link that resolves to nothing at all keeps ``data-unavailable`` so the help-centre crawl test fails on it.
        """
        href = html.unescape(m.group(1))
        local = self.product_link(href)
        if local:
            return f'<a href="{html.escape(local)}"{m.group(2)}>{m.group(3)}</a>'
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
        if slug:
            page = {github_slug(c.section): c.slug for c in self.guides.values() if c.parent == slug and c.section}.get(anchor.lstrip("#"))
            if page:                                 # a link to a section of a document that is one page per section: that page
                return f'<a href="/help/{page}"{m.group(2)}>{m.group(3)}</a>'
            return f'<a href="/help/{slug}{html.escape(anchor)}"{m.group(2)}>{m.group(3)}</a>'
        ex = self.guides.get("examples")
        if ex and path.parent == ex.path.parent.resolve() and path.suffix == ".md" and path.exists():
            return f'<a href="/help/examples#{html.escape(path.stem)}"{m.group(2)}>{m.group(3)}</a>'
        gh = None if slug else self._product_copy_target(source, target)
        if gh:
            return f'<a href="{html.escape(gh + anchor)}"{m.group(2)}>{m.group(3)}</a>'
        if not path.exists():
            if "/" not in target and "." not in target:
                return m.group(0)                    # a console guide's link to another guide by slug: /help/<slug>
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
