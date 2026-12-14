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

"""Forecast of the shadow gaps (i9d, analysis lane): tags every open gap with a root CAUSE and the step expected to CLOSE it, and prints the tables
that the gap forecast of the i9d release carried. Read-only: it reads ``shadow/gaps/<family>/<page>.json`` and ``fixtures/pages/*.json.gz`` and writes nothing.

    python drishti-console/tests/gap_forecast.py            # the tables (markdown)
    python drishti-console/tests/gap_forecast.py --other    # the gaps no rule explains (should be empty)

A rule is a function of (family, page, kind, text) read in order; the first that answers wins. The order is the argument: the most mechanical
causes first, the judgement calls last. When the gap files are recorded again the tables change; the rules do not need to."""
from __future__ import annotations

import collections
import glob
import gzip
import json
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
GAPS = os.path.join(HERE, "shadow", "gaps")
PAGES = os.path.join(HERE, "fixtures", "pages")

# closers
H2, S1, SHELL, PAINTER, HOST, FRAG, ACCEPT = ("H2", "S1", "Shell+page.section", "painter fix (Elements)", "host hook (Drishti)",
                                              "Sutra/library fragment", "accept-migration-only")
CLOSERS = [H2, S1, SHELL, PAINTER, HOST, FRAG, ACCEPT]

SECTION_PAGES = {"admin/admin_users", "admin/admin_tokens", "rupaka/rupaka_usage", "banking/admin_scopes"}


def _tabs() -> tuple[set[str], set[str]]:
    """The admin section tabs (href, label) as the captured Users page draws them inside main."""
    h = json.load(gzip.open(os.path.join(PAGES, "admin__users.html.json.gz")))["html"]
    nav = re.search(r'<nav class="adm-tabs".*?</nav>', h, re.S).group(0)
    pairs = re.findall(r'href="([^"]+)"[^>]*>(?:<i[^>]*></i>)?\s*([^<]+)<', nav)
    return {p[0] for p in pairs}, {p[1].strip() for p in pairs}


TAB_HREFS, TAB_LABELS = _tabs()


def load() -> list[tuple[str, str, str]]:
    out = []
    for f in sorted(glob.glob(os.path.join(GAPS, "*", "*.json"))):
        fam = os.path.basename(os.path.dirname(f))
        page = re.sub(r"\.html\.json$|\.json$", "", os.path.basename(f))
        for g in json.load(open(f)):
            out.append((fam, page, g))
    return out


def split(g: str) -> tuple[str, str]:
    k, _, t = g.partition(":")
    return k, t


# ---- the rules: (cause, closer, group) -----------------------------------------------------------------------------------------------------

def tag(fam: str, page: str, g: str) -> tuple[str, str, str]:
    kind, text = split(g)
    key = f"{fam}/{page}"
    # 1. section tabs drawn inside main by Jinja (admin, bi, banking pages)
    if key in SECTION_PAGES:
        if kind == "links" and text.split(" |")[0] in TAB_HREFS:
            return "section-tabs-in-main", SHELL, "section tab links"
        if kind == "texts" and text in TAB_LABELS:
            return "section-tabs-in-main", SHELL, "section tab labels"
        if kind == "a11y-landmark" and text.startswith("navigation | Administration"):
            return "section-tabs-in-main", SHELL, "section tab landmark"
    # 2. page title and the h1 (the page: block)
    if kind in ("title", "title-place"):
        if "live" in text:
            return "stand-in-shadow-artefact", ACCEPT, "live marker inside the h1 (script-driven)"
        return "title", H2, "page title line (page:)"
    if kind == "a11y-heading":
        if text.startswith("h1 "):
            return "heading-outline", H2, "page h1 (page: title)"
        if fam == "terminal-lists" and page == "terminal_form_index":
            return "heading-outline", PAINTER, "panel heading levels (group titles)"
        return "heading-outline", PAINTER, "panel heading levels (h2-h4 of panels)"
    # 3. landmarks
    if kind == "a11y-landmark":
        if text.startswith("complementary | Context"):
            return "landmark", HOST, "entity page Context aside (view frame)"
        if text.startswith("region |"):
            return "landmark", PAINTER, "named region of a page frame"
        return "landmark", PAINTER, "form/search/navigation landmark"
    # 4. entity-view family
    if fam == "entity-view":
        if kind == "links":
            if "/help/panels#" in text:
                return "other", ACCEPT, "per-panel help link (console panel chrome, INTENTIONAL in RENDERER_PARITY_GAPS 27)"
            if text.startswith("/admin/connectors/") or text.startswith("/studio?"):
                return "real-painter-difference", PAINTER, "provenance links (source connector, Sutra: links.sutra, parity 13)"
            if text.startswith("?dr.drill"):
                return "real-painter-difference", PAINTER, "drill levels (parity 11)"
        if kind == "actions":
            if text.startswith("Column menu"):
                return "real-painter-difference", PAINTER, "grid column menus"
            if text.split(" |")[0] in ("Data", "Org chart", "Tree grid"):
                return "real-painter-difference", PAINTER, "table/tree/org view switch and Data toggle"
            return "real-painter-difference", PAINTER, "pivot/tab buttons"
        if kind == "controls":
            return "real-painter-difference", PAINTER, "grid filter box"
        if kind in ("states", "states-role"):
            if "nodes" in text and "edges" in text:
                return "real-painter-difference", PAINTER, "graph status line"
            return "state-words", PAINTER, "state words of denied/stale/partial panels (parity 1-4)"
        if kind == "texts":
            if re.match(r"\d{4}-\d\d-\d\d", text):
                return "real-painter-difference", PAINTER, "chart x labels/data-table text (parity 16,19)"
            if text in ("Org chart", "Tree grid", "with", "◆", "☰") or text.startswith(("6 · 5", "Total ·")):
                return "real-painter-difference", PAINTER, "table/tree/org view switch and Data toggle"
            if re.search(r"· F\d$", text):
                return "real-painter-difference", PAINTER, "mnemonic/fidelity chips"
            if "behind" in text or "Partial" in text or "not every server" in text or "expects" in text or "shape" in text:
                return "state-words", PAINTER, "state words of denied/stale/partial panels (parity 1-4)"
            return "real-painter-difference", PAINTER, "chart/table caption words"
    # 5. build designer
    if fam == "build-designer":
        if page == "build_new":
            if kind == "texts" and re.search(r"@\d+ · ", text):
                return "tool-surface", ACCEPT, "designer intake: example cards of the Sutra catalogue (a Sutra could draw them; not worth it)"
            if kind in ("texts", "controls", "actions", "links"):
                return "tool-surface", ACCEPT, "designer intake: the five ways to bring data, pack import, prose (script-driven form)"
        if page == "build_home":
            if kind == "links" and ("/build?" in text or text.startswith("/build/new")):
                return "route-link-missing", H2, "build home tile and filter links"
            if kind == "links":
                return "route-link-missing", H2, "build home tile and filter links"
            if kind == "actions":
                return "form-label", PAINTER, "build home buttons (New, Search)"
            if kind == "texts":
                return "prose-unpainted", FRAG, "build home tiles, counts, recents (tile/group fragment)"
    # 6. route links
    if kind == "links":
        return "route-link-missing", H2, "route links paint no address"
    # 7. controls / forms
    if kind == "controls":
        return "form-label", PAINTER, "field labels and required marks"
    # 8. actions
    if kind == "actions":
        if fam == "rupaka":
            return "tool-surface", ACCEPT, "engine details toggle of the usage table"
        return "row-action", PAINTER, "row actions, disabled reasons, header buttons, submit buttons"
    # 9. states
    if kind == "states":
        if fam == "genui" or fam == "admin":
            return "stand-in-shadow-artefact", S1, "page notice the stand-in omits (default-password alert; GenUI cost note)"
        return "state-words", PAINTER, "state words"
    # 10. texts
    if kind == "texts":
        if fam == "rupaka" and page == "rupaka_runs_admin":
            return "tool-surface", ACCEPT, "BI runs live tables: script-filled headers and buttons"
        if fam == "terminal-lists":
            return "prose-unpainted", FRAG, "form index chips and counts, search help text"
        if fam == "rupaka" or fam == "banking":
            return "prose-unpainted", PAINTER, "page prose and table words (markdown/prose kinds)"
        return "prose-unpainted", PAINTER, "page prose and table words"
    return "other", ACCEPT, "unexplained"


_VMS: dict[str, str] = {}


def shadow_text(fam: str, page: str) -> str | None:
    """The JSON of the page's shadow ViewModel (the stand-in), or None where it is not available (the entity family, drawn from other cases).
    Gap pages are named like the captures: ``admin_users`` is ``admin/users.html``, ``terminal_form_index`` is ``terminal/form_index.html``."""
    if fam == "entity-view":
        return None
    if not _VMS:
        sys.path.insert(0, HERE)
        import page_capture
        import page_shadow
        caps = page_capture.captured()
        for family, pages in page_shadow.page_shadows().items():
            for tpl, fn in pages.items():
                if tpl in caps:
                    _VMS[f"{family}|{re.sub(r'[^A-Za-z0-9_.-]', '_', tpl).replace('.html', '').replace('__', '_')}"] = json.dumps(fn(caps[tpl]), ensure_ascii=False)
    return _VMS.get(f"{fam}|{page}")


def omitted(fam: str, page: str, g: str) -> bool:
    """True when the gap's text or route is nowhere in the shadow's ViewModel: the stand-in never expressed it, so no step of the pipeline
    can close it except a Sutra that does."""
    vm = shadow_text(fam, page)
    kind, text = split(g)
    if vm is None or kind not in ("texts", "links", "actions", "controls", "states"):
        return False
    if kind == "links":
        path = re.split(r"[?#]", text.split(" |")[0])[0]
        return f'"{path}"' not in vm and path not in vm
    needle = (text.split(" | ")[1] if kind == "controls" else text.split(" | ")[0] if kind == "actions" else text).strip()
    return bool(needle) and json.dumps(needle, ensure_ascii=False)[1:-1] not in vm


def tagged():
    out = []
    for fam, page, g in load():
        t = tag(fam, page, g)
        if t[1] != SHELL and t[0] not in ("heading-outline", "landmark", "title") and t[1] != ACCEPT and omitted(fam, page, g):
            t = ("stand-in-shadow-artefact", S1, "the stand-in never expressed it (" + split(g)[0] + ")")
        out.append((fam, page, g, *t))
    return out


def main(argv: list[str]) -> int:
    rows = tagged()
    if "--other" in argv:
        for r in rows:
            if r[3] == "other" and r[5] == "unexplained":
                print(r[:3])
        return 0
    n = len(rows)
    print(f"gaps: {n}\n")
    by_closer = collections.Counter(r[4] for r in rows)
    print("| closer | gaps |\n|---|---:|")
    for c in CLOSERS:
        print(f"| {c} | {by_closer[c]} |")
    print()
    fams = sorted({r[0] for r in rows}, key=lambda f: -sum(1 for r in rows if r[0] == f))
    print("| family | " + " | ".join(CLOSERS) + " | total |\n|---|" + "---:|" * (len(CLOSERS) + 1))
    for f in fams:
        cs = collections.Counter(r[4] for r in rows if r[0] == f)
        print(f"| {f} | " + " | ".join(str(cs[c]) for c in CLOSERS) + f" | {sum(cs.values())} |")
    print()
    by_cause = collections.Counter(r[3] for r in rows)
    print("| cause | gaps |\n|---|---:|")
    for c, v in by_cause.most_common():
        print(f"| {c} | {v} |")
    print()
    grp = collections.Counter((r[4], r[3], r[5]) for r in rows)
    print("| closer | cause | group | gaps |\n|---|---|---|---:|")
    for (cl, ca, gr), v in sorted(grp.items(), key=lambda kv: (CLOSERS.index(kv[0][0]), -kv[1])):
        print(f"| {cl} | {ca} | {gr} | {v} |")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
