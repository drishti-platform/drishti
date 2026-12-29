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


"""Step 3 of the shadow-render harness (i9d lane D1; design section 4): COMPARE. ``EXTRACT_JS`` reads one drawn page, whichever side drew
it (the console's Jinja HTML or the client painter), into the parts that are compared, never pixels:

  title     the first heading of the page's content
  texts     every visible text, one per text node
  links     address, target and rel of every link
  controls  every form control: kind, label, required, disabled, checked, value
  actions   every button: label, disabled, the confirmation it asks
  states    the words of status and alert regions, and the role they sit in
  a11y      landmarks (role, name) and the heading outline (level, text)

``diff(jinja, shadow)`` is pure Python: what the Jinja page shows that the shadow does not, as a sorted list of gap ids
``<part>:<what>``. ``NORMALISE`` names the intended differences that are removed before comparing (each with its reason).

The gap sets are exact per family and page (``shadow/gaps/<family>/<page>.json``, an absent file is the empty set): a new difference
fails, a gap that closed fails until it is removed. ``shadow/accepted.json`` holds the gaps the owner accepted, each with a date and a
reason; the drill is refused while a gap is open and not accepted (``open_gaps``)."""
from __future__ import annotations

import json
import re
from pathlib import Path

HERE = Path(__file__).resolve().parent / "shadow"
GAPS = HERE / "gaps"
ACCEPTED = HERE / "accepted.json"
PARTS = ("title", "texts", "links", "controls", "actions", "states", "a11y")

EXTRACT_JS = """
async (scopeSel) => {
  const host = document.querySelector('#host');
  const scope = host ? (host.shadowRoot || host) : null;
  const painted = !!(scope && scope.querySelector('.dv-view'));
  // a page drawn inside the Elements Shell (a real shadow with section tabs or a rail): the Jinja page draws its section tabs and breadcrumb INSIDE main#main, the Shell
  // draws them in its column beside main, so the shadow side is read from the Shell's column (tabs, breadcrumb and main); the chrome around it (top bar, footer) is not read
  const col = painted ? document.querySelector('.dsh-col') : null;
  const root = painted ? (col || scope.querySelector('.dv-view')) : document.querySelector(scopeSel || 'body > .view') || document.body;
  const vis = (el) => el.checkVisibility ? el.checkVisibility() : !!(el.offsetWidth || el.offsetHeight || el.getClientRects().length);
  const norm = (s) => String(s || '').replace(/\\s+/g, ' ').trim();
  const attr = (el, n) => el.getAttribute(n);
  const labelOf = (el) => {
    const byFor = el.id && root.querySelector('label[for="' + CSS.escape(el.id) + '"]');
    const wrap = el.closest('label');
    const ids = (attr(el, 'aria-labelledby') || '').split(/\\s+/).filter(Boolean).map((i) => { const t = root.querySelector('#' + CSS.escape(i)); return t ? t.textContent : ''; }).join(' ');
    return norm(attr(el, 'aria-label') || ids || (byFor && byFor.textContent) || (wrap && wrap.textContent) || attr(el, 'placeholder') || attr(el, 'title') || el.textContent);
  };
  const texts = [];
  const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
  for (let n = walker.nextNode(); n; n = walker.nextNode()) {
    const p = n.parentElement;
    if (!p || /^(SCRIPT|STYLE|NOSCRIPT|TEMPLATE)$/.test(p.tagName) || !vis(p)) { continue; }
    const t = norm(n.textContent);
    if (t) { texts.push(t); }
  }
  const links = [...root.querySelectorAll('a[href]')].filter(vis).map((a) => [a.getAttribute('href'), a.getAttribute('target') || '', (a.getAttribute('rel') || '').split(/\\s+/).filter(Boolean).sort().join(' ')]);
  const controls = [...root.querySelectorAll('input:not([type=hidden]), select, textarea')].filter(vis).map((c) => {
    const kind = c.tagName === 'INPUT' ? 'input:' + (c.type || 'text') : c.tagName.toLowerCase();
    const value = c.tagName === 'SELECT' ? norm((c.selectedOptions[0] || {}).textContent) : (c.type === 'checkbox' || c.type === 'radio') ? '' : c.value;
    return [kind, labelOf(c), !!c.required, !!c.disabled, !!c.checked, value];
  });
  const actions = [...root.querySelectorAll('button, [role=button], summary')].filter(vis).map((b) =>
    [norm(attr(b, 'aria-label') || b.textContent || attr(b, 'title')), !!b.disabled || attr(b, 'aria-disabled') === 'true', attr(b, 'data-confirm') || '']);
  const states = [...root.querySelectorAll('[role=status], [role=alert], [aria-live], .alert, .asof-banner')].filter(vis)
    .map((s) => [attr(s, 'role') || (attr(s, 'aria-live') ? 'live' : 'alert-box'), norm(s.textContent)]).filter((s) => s[1]);
  const landmarkTag = { MAIN: 'main', NAV: 'navigation', ASIDE: 'complementary', HEADER: 'banner', FOOTER: 'contentinfo', FORM: 'form', SECTION: 'region' };
  const landmarks = [...root.querySelectorAll('main, nav, aside, header, footer, form, section[aria-label], [role=main], [role=navigation], [role=complementary], [role=region], [role=search], [role=form]')]
    .filter(vis).map((l) => [attr(l, 'role') || landmarkTag[l.tagName], norm(attr(l, 'aria-label') || (attr(l, 'aria-labelledby') && (root.querySelector('#' + CSS.escape(attr(l, 'aria-labelledby'))) || {}).textContent) || '')]);
  const headings = [...root.querySelectorAll('h1, h2, h3, h4, h5, h6, [role=heading]')].filter(vis).map((h) =>
    [h.tagName.match(/^H([1-6])$/) ? Number(h.tagName[1]) : Number(attr(h, 'aria-level') || 2), norm(h.textContent)]).filter((h) => h[1]);
  const title = headings.length ? headings[0][1] : '';
  // every chart's values, drawn marks and the axis labels that are drawn (an axis lists a label it hides for want of room: only one with its text in the drawing counts)
  const charts = [];
  const chartsIn = (r) => r.querySelectorAll('*').forEach((e) => {
    if (e.shadowRoot) { chartsIn(e.shadowRoot); }
    const chart = e.hasAttribute('_echarts_instance_') && window.echarts ? window.echarts.getInstanceByDom(e) : null;
    if (!chart) { return; }
    const model = chart.getModel(), drawn = new Set([...e.querySelectorAll('svg text')].map((x) => norm(x.textContent))), axes = [], series = [];
    ['xAxis', 'yAxis'].forEach((k) => model.eachComponent(k, (c) => axes.push(c.axis.getViewLabels().map((l) => norm(l.formattedLabel)).filter((l) => l && drawn.has(l)))));
    model.eachSeries((s) => {
      const d = s.getData(), values = [];
      let marks = 0;
      d.eachItemGraphicEl(() => { marks += 1; });
      for (let i = 0; i < d.count(); i++) { values.push(d.getValues(i)); }
      series.push([s.type, marks, JSON.stringify(values)]);
    });
    charts.push({ axes, series });
  });
  chartsIn(root);
  const se = document.scrollingElement;
  return { painted, title, texts, charts, links, controls, actions, states, a11y: { landmarks, headings }, overflow: se.scrollWidth - window.innerWidth, csp: window.__csp || [] };
}
"""

CHROME_TEXTS = {"?", "—", "–", "-"}
DRILL = re.compile(r"\s*\d+ ▸$")
INACTIVE = re.compile(r" not active$")

#: intended differences, removed from the Jinja side before comparing; each with its reason (the same names as the panel parity suite)
NORMALISE = {
    "console-chrome": "a one-character text of the console's own affordances (its help '?'), and the dash of an empty cell: the painter prints a dash itself",
    "drill-count": "a drill-down row's count of children ('2 ▸'): the console's affordance; the painter opens the row by a click",
    "timings": "a measured duration of a graph's own layout or frame ('layout layered in 2 ms'): it differs on every draw, both sides read it as 'N ms'",
    "named-landmark": "an UNNAMED form or search landmark on the Jinja page is matched by the same role WITH a name on the painted side: a name is better for accessibility, so it is no gap (the comparison of landmarks)",
    "zoom-percent": "a graph's readout of its size and zoom ('6 · 5 · 67%'): the zoom follows the width of the box the graph is drawn in, so the percentage differs between the two draws; both sides read it as 'N%'",
    "joined-states": "a status or alert region is a row of inline parts (a graph's '6 nodes · 5 edges drawn', 'layout layered in N ms', 'frame N ms'): the Jinja side reads them joined, the painter's parts are separate text nodes, so words are compared without the spaces between parts",
    "drill-link": "the address of a drill-down row ('?dr.drill=0'): the console's no-script form of a row that opens its children; the painter opens the row by its twisty button",
    "axis-steps": "the tick labels of a chart's axis: how many fit follows the width of the box the chart is drawn in. A label the narrower drawing leaves out is no gap when both charts have the same marks and "
                  "values and its labels are the wide one's at ONE constant step from the first, none missing (thinned_ticks); value labels, legends and titles are compared as ever (review 2026-12-19)",
    "inactive-words": "an inactive cell: the console adds the words 'not active' for a screen reader, the painter says it with the tone",
}


TIMING = re.compile(r"\d+(?:\.\d+)? ms")
ZOOM = re.compile(r"\b(\d+ · \d+ · )\d+%")
DRILL_LINK = re.compile(r"^\?dr\.drill=\d+$")


def _words(t: str) -> str:
    """Words of a status compared without the spaces between its inline parts (NORMALISE "joined-states")."""
    return re.sub(r"\s+", "", TIMING.sub("N ms", t)).lower()


def normalise_text(t: str) -> str | None:
    """A Jinja-side text as compared (None: dropped as chrome)."""
    t = ZOOM.sub(r"\1N%", TIMING.sub("N ms", INACTIVE.sub("", DRILL.sub("", t))))
    return None if t in CHROME_TEXTS else t


def _key(item) -> str:
    return " | ".join(str(x) for x in item) if isinstance(item, (list, tuple)) else str(item)


def one_step(wide: list[str], narrow: list[str]) -> bool:
    """Whether ``narrow`` is ``wide`` taken at one constant step from the first label, with every label that step gives."""
    return bool(narrow) and any(narrow == wide[::k] for k in range(1, len(wide) + 1))


def thinned_ticks(jinja: dict, shadow: dict) -> dict[str, int]:
    """NORMALISE "axis-steps": the axis labels the shadow's chart leaves out for want of width, each with how often: only of a chart whose series
    (type, drawn marks, values) are the same on both sides, and only of an axis whose labels are the Jinja chart's at one constant step."""
    out: dict[str, int] = {}
    rest = list(shadow.get("charts") or [])
    for wide in jinja.get("charts") or []:
        twin = next((c for c in rest if c["series"] == wide["series"] and len(c["axes"]) == len(wide["axes"])), None)
        if twin is None:
            continue
        rest.remove(twin)
        for w, n in zip(wide["axes"], twin["axes"]):
            if len(n) < len(w) and one_step(w, n):
                for label in w:
                    if label not in n:
                        out[label] = out.get(label, 0) + 1
    return out


def diff(jinja: dict, shadow: dict) -> list[str]:
    """What the Jinja page shows that the shadow does not: sorted gap ids ``<part>:<what>`` (empty when the shadow shows everything)."""
    gaps: list[str] = []
    whole = ZOOM.sub(r"\1N%", TIMING.sub("N ms", " ".join(shadow["texts"]))).lower()
    if jinja["title"] and jinja["title"].lower() not in whole:
        gaps.append(f"title:{jinja['title'][:80]}")
    elif jinja["title"] and shadow["title"].lower() != jinja["title"].lower():
        gaps.append(f"title-place:{jinja['title'][:80]}")
    thinned = thinned_ticks(jinja, shadow)
    for t in dict.fromkeys(filter(None, (normalise_text(t) for t in jinja["texts"]))):
        if t.lower() not in whole and (t not in thinned or jinja["texts"].count(t) != thinned[t]):     # NORMALISE "axis-steps": every place the Jinja page shows it is such a tick
            gaps.append(f"texts:{t[:100]}")
    for part in ("links", "controls", "actions"):
        have = {tuple(x) for x in shadow[part]}
        for item in dict.fromkeys(tuple(x) for x in jinja[part]):
            if part == "links" and DRILL_LINK.match(item[0]):      # NORMALISE "drill-link"
                continue
            if item not in have:
                gaps.append(f"{part}:{_key(item)[:140]}")
    sh_states = {(r, TIMING.sub("N ms", w)) for r, w in shadow["states"]}
    for role, words in dict.fromkeys((r, TIMING.sub("N ms", w)) for r, w in jinja["states"]):
        if words.lower() not in whole and _words(words) not in _words(" ".join(shadow["texts"])):       # NORMALISE "joined-states"
            gaps.append(f"states:{words[:100]}")
        elif not any(r in ("status", "alert", "live") and words.lower() in w.lower() for r, w in sh_states):
            gaps.append(f"states-role:{role} | {words[:100]}")
    sh_land = {tuple(x) for x in shadow["a11y"]["landmarks"]}
    sh_roles = {r for r, _n in sh_land}
    for item in dict.fromkeys(tuple(x) for x in jinja["a11y"]["landmarks"]):
        if item not in sh_land and not (item[0] in ("form", "search") and not item[1] and item[0] in sh_roles):     # NORMALISE "named-landmark"
            gaps.append(f"a11y-landmark:{_key(item)[:100]}")
    sh_head = {(lv, t.lower()) for lv, t in shadow["a11y"]["headings"]}
    for lv, t in dict.fromkeys(tuple(x) for x in jinja["a11y"]["headings"]):
        if (lv, t.lower()) not in sh_head:
            gaps.append(f"a11y-heading:h{lv} {t[:100]}")
    return sorted(set(gaps))


def _file(family: str, page: str) -> Path:
    return GAPS / family / (re.sub(r"[^A-Za-z0-9_.-]", "_", page) + ".json")


def known(family: str, page: str) -> list[str]:
    """The listed gaps of a page (an absent file: none)."""
    f = _file(family, page)
    return sorted(json.loads(f.read_text(encoding="utf-8"))) if f.is_file() else []


def record(family: str, page: str, gaps: list[str]) -> None:
    """Writes a page's measured gaps (the record mode of the shadow test); an empty set removes the file."""
    f = _file(family, page)
    f.parent.mkdir(parents=True, exist_ok=True)
    if gaps:
        f.write_text(json.dumps(sorted(gaps), indent=1, ensure_ascii=False) + "\n", encoding="utf-8")
    elif f.is_file():
        f.unlink()


def accepted() -> list[dict]:
    """The owner-accepted gaps: [{"family", "page", "gap", "date", "reason"}]."""
    return json.loads(ACCEPTED.read_text(encoding="utf-8")) if ACCEPTED.is_file() else []


def open_gaps() -> list[str]:
    """Every listed gap of every page that is not owner-accepted: ``<family>/<page>: <gap>``. The drill is refused while this is not empty."""
    ok = {(a["family"], a["page"], a["gap"]) for a in accepted()}
    out = []
    for f in sorted(GAPS.glob("*/*.json")):
        fam, page = f.parent.name, f.stem
        out += [f"{fam}/{page}: {g}" for g in json.loads(f.read_text(encoding="utf-8")) if (fam, page, g) not in ok]
    return out
