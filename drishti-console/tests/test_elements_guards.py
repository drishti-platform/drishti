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
"""The console's half of Drishti Elements' rule "No second implementation" (docs/architecture/THIN_CONSOLE_DESIGN.md): one
implementation of each thing, in the libraries (the vendored Drishti Elements and Drishti's own under static/elements/). No console script (static/js, the pages' own scripts in templates):

* calls ECharts itself: charts are drishti-chart's (its Chart, its panel charts, its maps);
* builds its own grid: sorting a table's rows by its headings (aria-sort) is drishti-grid's (the grid, or its document tables);
* formats numbers on its own (Intl.NumberFormat, toFixed, toPrecision, a number's toLocaleString): numbers are drishti-core's
  (formatNumber, formatCompact, formatPercent, formatNamed: the server's rules, half up);
* opens its own EventSource or WebSocket: the connection has one home, drishti-events;
* applies a live table's row changes itself (upserts, removes, a patch's add/update): row changes go through Drishti Elements'
  LiveDeltaAdapter (drishti-linked-live), which only js/drishti_live-feed.js uses. A script that names the adapter may handle them.

ALLOWED lists the files other builders are still moving, each with the branch moving it. It only shrinks: an entry whose file is gone,
or no longer breaks the rule, fails the check, so the list stays true. The geometry of a hand-drawn SVG (a coordinate) is not a number
shown to people and does not use the formatters."""
import re

import pytest

import rupaka_assets
from conftest import CONSOLE
from core import modules

pytestmark = pytest.mark.static   # a quick file check: the drill's gate runs it (TEST_HARNESS.md, "Quick file checks")

WEB = CONSOLE / "web"

RULES = {
    "echarts": (re.compile(r"\becharts\s*\.\s*(?:init|getInstanceByDom|registerMap|connect|dispose|use)\b|\.setOption\s*\("),
                "calls ECharts itself: draw it with drishti-chart"),
    "grid": (re.compile(r"aria-sort|\bariaSort\b"),
             "sorts a table by its headings itself: use drishti-grid (the grid, or its document tables)"),
    "numbers": (re.compile(r"Intl\.NumberFormat|\.toFixed\s*\(|\.toPrecision\s*\(|\.toLocaleString\s*\("),
                "formats numbers itself: use drishti-core's formatNumber, formatCompact, formatPercent or formatNamed"),
    "live": (re.compile(r"\bnew\s+(?:[\w$.]*\.)?(?:EventSource|WebSocket)\b|\b(?:window|self|globalThis)\.(?:EventSource|WebSocket)\s*="),
             "opens its own EventSource or WebSocket: use drishti-events (connect)"),
    "deltas": (re.compile(r"\bupserts\b|\bcountOnly\b|\b(?:p|patch|d|data|m)\.(?:update|add)\b\s*(?:\|\||\)|\.concat)|\bChannel\.subscribe\([^)]*['\"]live:"),
               "applies a live table's row changes itself: feed them through the LiveDeltaAdapter (js/drishti_live-feed.js), delete the page's own merge"),
    "visual": (re.compile(r"createElementNS\(|getContext\(\s*['\"]2d|<svg\b"),
               "draws a visual by hand: every visual lives in a Drishti Elements library (a domain visual in the domain's library)"),
    "inputs": (re.compile(r"Drishti.modules\.multiselect|\bms-(?:box|pop|sum|q)\b|Drishti\.People\.attach\(\s*[\w$.]+\s*,\s*[^{\s][^,{]*,"),
               "draws its own multi-select or picker list: use drishti-inputs (MultiSelect, upgradeCheckboxes, Combobox; Drishti.People.attach(input, opts))"),
}

# A date's or a time's toLocaleString is a date, not a number (drishti-core's formatDate has no clock yet).
DATE_LINE = re.compile(r"\bDate\b|\bmonth\s*:|\bhour\s*:|\bat\b\.toLocaleString|\btimeZone\b")

BI = "wip/e-migrate-bi"
VAR = "wip/e-migrate-var"
VISUALS = "wip/i1b-visuals (hand-drawn before the rule; they move to a library, the list only shrinks)"
# file (relative to drishti-console/web) -> {rule: the branch moving it}
ALLOWED = {
    # hand-drawn visuals left from before the rule (2.9.11.i1b): nothing is added here
    "static/js/drishti_admin-data-out.js": {"visual": VISUALS},
    "static/js/drishti_admin-net-ring.js": {"visual": VISUALS},
    "static/js/drishti_busy.js": {"visual": VISUALS},
    "static/js/drishti_dyk.js": {"visual": VISUALS},
    "static/js/drishti_landing.js": {"visual": VISUALS},
    "static/js/drishti_rupaka-transform-view.js": {"numbers": BI, "visual": VISUALS},
    # BI and the Pivot (wip/e-migrate-bi)
    "static/js/drishti_rupaka-layer-ops.js": {"numbers": BI},
    "static/js/drishti_rupaka-lib.js": {"numbers": BI},
    "static/js/drishti_rupaka-notebook-profile.js": {"numbers": BI},
    "plugins/rupaka/static/js/drishti_rupaka-runs-admin.js": {"numbers": BI},
    "plugins/rupaka/static/js/drishti_rupaka-runs.js": {"numbers": BI},
    "static/js/drishti_rupaka-transform.js": {"numbers": BI},
    "static/js/drishti_pivot-engine.js": {"numbers": BI},
    "static/js/drishti_pivot-functions.js": {"numbers": BI},
}

COMMENT = re.compile(r"/\*.*?\*/|(?<![:\\'\"])//[^\n]*|\{#.*?#\}|<!--.*?-->", re.S)


def _sources():
    files = sorted((WEB / "static" / "js").rglob("*.js")) + sorted((WEB / "templates").rglob("*.html"))
    out = {str(p.relative_to(WEB)): p for p in files}
    for d in modules.static_dirs() + modules.template_dirs():       # each domain module's scripts and pages (plugins/<module>/...)
        for p in sorted(d.rglob("*.js")) + sorted(d.rglob("*.html")):
            if CONSOLE in p.parents:                                 # one outside the console (the rupaka part) is read below
                out[str(p.relative_to(CONSOLE))] = p
    root = rupaka_assets.plugin_root()                               # the rupaka module's console part (its own repository since i10), however the console was configured
    for sub in (("static", "*.js"), ("templates", "*.html")) if root is not None else ():
        for p in rupaka_assets.part_files(*sub):                     # its own files, never its ignored build output (the Studio bundle)
            out[f"plugins/rupaka/{p.relative_to(root)}"] = p
    return out


def _broken(text, script=True):
    """{rule: the first offending line} of one file, comments left out. A page's own aria-sort (a template) states the order the server
    sent; sorting by headings is a script's behaviour, so the grid rule reads scripts."""
    code = COMMENT.sub(lambda m: "\n" * m.group(0).count("\n"), text)
    out = {}
    for rule, (pattern, _) in RULES.items():
        if rule in ("grid", "visual") and not script:
            continue
        if rule == "deltas" and "LiveDeltaAdapter" in code:
            continue                                                 # the one file that feeds the adapter
        for line in code.splitlines():
            if pattern.search(line) and not (rule == "numbers" and ".toLocaleString" in line
                                               and not re.search(r"Intl\.NumberFormat|\.toFixed|\.toPrecision", line)
                                               and DATE_LINE.search(line)):
                out[rule] = line.strip()[:140]
                break
    return out


@pytest.fixture(scope="module")
def findings():
    return {name: _broken(p.read_text(encoding="utf-8", errors="replace"), name.endswith(".js")) for name, p in _sources().items()}


@pytest.mark.parametrize("rule", sorted(RULES))
def test_no_console_script_keeps_a_second_implementation(findings, rule):
    bad = [f"{name}: {RULES[rule][1]}\n      {found[rule]}" for name, found in findings.items()
           if rule in found and ALLOWED.get(name, {}).get(rule) is None]
    assert not bad, "\n".join(bad)


def test_the_allow_list_only_shrinks():
    """Every entry is a file another builder is still moving, and it still breaks the rule (else it comes off the list)."""
    sources = _sources()
    stale = []
    for name, rules in ALLOWED.items():
        if name.startswith("plugins/rupaka/") and rupaka_assets.plugin_root() is None:
            continue                                                 # the rupaka checkout is not beside this one: its entries cannot be read
        if name not in sources:
            stale.append(f"{name}: gone (take it off the list)")
            continue
        found = _broken(sources[name].read_text(encoding="utf-8", errors="replace"), name.endswith(".js"))
        for rule, branch in rules.items():
            assert branch in (BI, VAR, VISUALS), f"{name}: an allowed file names the branch moving it"
            if rule not in found:
                stale.append(f"{name}: keeps the rule {rule} now (take it off the list)")
    assert not stale, "\n".join(stale)


def test_the_guard_finds_what_it_looks_for():
    """The patterns find each idiom, and leave a date's toLocaleString and comments alone."""
    assert set(_broken("var c = echarts.init(el); c.setOption({});")) == {"echarts"}
    assert set(_broken("th.setAttribute('aria-sort', 'ascending');")) == {"grid"}
    assert set(_broken("x.textContent = (v / 1e6).toFixed(1) + 'm';")) == {"numbers"}
    assert set(_broken("x.textContent = n.toLocaleString('en-US');")) == {"numbers"}
    assert set(_broken("var es = new EventSource(url);")) == {"live"}
    assert set(_broken("var ws = new window.WebSocket(url);")) == {"live"}
    assert set(_broken("h.rows({ upserts: ups, removes: rem });")) == {"deltas"}
    assert set(_broken("(p.update || []).concat(p.add || []).forEach(merge);")) == {"deltas"}
    assert _broken("new lib.LiveDeltaAdapter({}); h.rows({ upserts: ups });") == {}
    assert _broken("t.textContent = new Date(ms).toLocaleString();") == {}
    assert _broken("// echarts.init(el) is drishti-chart's\n/* new EventSource(u) */") == {}


# The generic libraries' own guards (no domain vocabulary, every class name styled) are Drishti Elements' (its tests/test_elements_guards.py).


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
