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

"""UX-03: every option of every panel kind in the Rachana schema has an editor in the inspector that works: numbers take numbers,
fixed sets are selects, and markers, the table's pivot object and the pivot's `by` list are structured. Fixtures: test_workbench_browser.py's."""
import json
from pathlib import Path

import yaml

from test_workbench_browser import _poll, browser, new_design, open_design, page, settle, state, type_formula, wait  # noqa: F401 - fixtures and helpers
from wb_live import EXAMPLES, live_console, showcase_json, showcase_sutra  # noqa: F401 - the fixture
import pytest

pytestmark = [pytest.mark.needs_jar, pytest.mark.needs_dmod]

#: the kinds of the Level 1.2 grammar are not in the showcase (its twenty-two, test_examples.py): the level-1-2-panels example holds them
LEVEL_1_2 = "level-1-2-panels"
#: and the four of Level 1.3 (spans, sequence, thread, board) are in the server's own example of that level
LEVEL_1_3 = EXAMPLES.parents[2] / "kernel" / "drishti-server" / "src" / "test" / "resources" / "viewmodel" / "level-1-3-panels"
LEVEL_1_4 = LEVEL_1_3.with_name("level-1-4-panels")      # Rachana 1.4's content kinds: alert, group, image, prose
LEVEL_1_10 = LEVEL_1_3.with_name("level-1-10-panels")    # Level 1.10's flow (a guided form of steps)
# Level 1.13's progress draws a job's runs: it sits only in a page of an application (DRS-2155), so a Design of it draws no preview
LEVEL_1_13 = LEVEL_1_3.with_name("level-1-13-app") / "pages" / "home.sutra.yaml"

NAMES = r"""() => {
  const box = document.querySelector('[data-inspector]'), out = new Set(), unnamed = [];
  box.querySelectorAll('label, legend, .di-label').forEach(l => out.add(l.textContent.replace(/\s*\*$/, '').trim()));
  box.querySelectorAll('[role=group][aria-label]').forEach(g => out.add(g.getAttribute('aria-label')));
  box.querySelectorAll('input, select, textarea').forEach(c => {
    const named = c.getAttribute('aria-label') || c.title || (c.id && box.querySelector('label[for="' + c.id + '"]'));
    if (!named) unnamed.push(c.outerHTML.slice(0, 80));
  });
  return {names: [...out], unnamed, yamlOnly: /Set in the YAML tab/.test(box.textContent.replace(/Also set in the YAML tab[^.]*\./, ''))};
}"""


def kinds_of(page, base):
    schema = page.request.get(base + "/studio/schema").json()
    # the entries that say what a kind of panel takes; the schema's other conditions (one that does not name a kind) are not a kind's options,
    # and a kind whose entry lists no options of its own (the code layer's panel, written with its bundle) is not edited here
    return {a["if"]["properties"]["kind"]["const"]: a["then"] for a in schema["$defs"]["panel"]["allOf"]
            if "const" in ((a.get("if") or {}).get("properties") or {}).get("kind", {}) and "x-rachana-options" in a["then"]}


def pick(page, panel):
    page.locator(f'[data-preview] [data-panel="{panel}"] .pnl-h').click()
    page.locator("[data-inspector] .bs-role").first.wait_for()


def editors(page, then):
    """The inspector's names once every option of the panel's kind has its editor (they are drawn after the panel's role); an option still
    without one when the wait ends is left for the caller to report."""
    want = [o for o in then["x-rachana-options"] if o not in ("id", "kind")]
    _poll(page, f"(() => {{ const names = ({NAMES})().names; return {json.dumps(want)}.every(o => names.includes(o)); }})()", 10)
    got = page.evaluate(NAMES)
    return got, [o for o in want if o not in got["names"]]


def option_value(page, panel, option):
    return page.evaluate("([p, o]) => window.Drishti.WB.model(window.Drishti.workbench.store.state.yaml).panels.filter(x => x.id === p)[0].values[o]", [panel, option])


def test_every_option_of_every_kind_in_the_schema_has_a_labelled_editor(live_console, page):
    level = (EXAMPLES / f"{LEVEL_1_2}.sutra.yaml").read_text()
    level13 = Path(f"{LEVEL_1_3}.sutra.yaml").read_text()
    doc14 = yaml.safe_load(Path(f"{LEVEL_1_4}.sutra.yaml").read_text())
    doc14["panels"] = [p for p in doc14["panels"] if p["kind"] != "bi.report"]      # a host kind (Drishti's): not in the grammar's schema
    level14 = yaml.safe_dump(doc14, sort_keys=False, allow_unicode=True)
    level110 = Path(f"{LEVEL_1_10}.sutra.yaml").read_text()
    designs = [("every option", showcase_sutra(), {"showcase.json": showcase_json()}, "trade"),
               ("every option, level 1.2", level, {f"{LEVEL_1_2}.json": (EXAMPLES / f"{LEVEL_1_2}.json").read_text()}, yaml.safe_load(level)["match"]["kind"]),
               ("every option, level 1.3", level13, {"level-1-3-panels.json": Path(f"{LEVEL_1_3}.json").read_text()}, yaml.safe_load(level13)["match"]["kind"]),
               ("every option, level 1.4", level14, {"level-1-4-panels.json": Path(f"{LEVEL_1_4}.json").read_text()}, yaml.safe_load(level14)["match"]["kind"]),
               ("every option, level 1.10", level110, {"level-1-4-panels.json": Path(f"{LEVEL_1_4}.json").read_text()}, yaml.safe_load(level110)["match"]["kind"])]
    kinds, seen, missing = None, set(), []
    for name, sutra, files, kind_of in designs:
        open_design(page, live_console, name, sutra=sutra, files=files, kind=kind_of)
        kinds = kinds or kinds_of(page, live_console)
        ids = {p["kind"]: p["id"] for p in yaml.safe_load(sutra)["panels"]}
        assert not set(ids) & seen, f"{name}: a kind the other design already shows"
        seen |= set(ids)
        for kind in ids:
            then = kinds[kind]
            pick(page, ids[kind])
            wait(page, f"document.querySelector('[data-inspector] .bs-role').textContent === '{kind}'")
            got, without = editors(page, then)
            assert not got["yamlOnly"], f"{kind}: an option is left to the YAML tab"
            assert not got["unnamed"], f"{kind}: controls without a name {got['unnamed']}"
            missing += [f"{kind}.{o}" for o in without]
    # progress: the same inspector, the panel selected on the canvas without a drawn preview
    page13 = yaml.safe_load(LEVEL_1_13.read_text())
    id_ = new_design(page, live_console, "every option, level 1.13", sutra=yaml.safe_dump(dict(page13, match={"kind": "trade"}), sort_keys=False),
                     files={"runs.json": '{"runs": []}'}, kind="trade")
    page.goto(f"{live_console}/build/d/{id_}")
    # the page's first answer is on the canvas (it says the Sutra cannot be drawn): an earlier selection would be dropped when it arrives
    page.locator("[data-preview] p.bs-status.wb-empty").wait_for()
    for panel in page13["panels"]:
        page.evaluate("id => window.Drishti.workbench.canvas.select({type: 'panel', id})", panel["id"])
        wait(page, f"(document.querySelector('[data-inspector] .bs-role') || {{}}).textContent === '{panel['kind']}'")
        got, without = editors(page, kinds[panel["kind"]])
        assert not got["yamlOnly"] and not got["unnamed"], (panel["kind"], got)
        missing += [f"{panel['kind']}.{o}" for o in without]
        seen.add(panel["kind"])
    assert seen == set(kinds), sorted(set(kinds) ^ seen)      # every kind the server's schema gives options to
    assert not missing, missing


def test_numeric_options_take_numbers_and_enumerated_options_are_selects(live_console, page):
    open_design(page, live_console, "numbers", sutra=showcase_sutra(), files={"showcase.json": showcase_json()})
    pick(page, "versions")
    rev = state(page, "rev")
    limit = page.get_by_label("limit", exact=True)
    assert limit.get_attribute("inputmode") == "decimal"                  # drishti-inputs reads a number loosely (and checks it in words)
    limit.fill("5")
    limit.blur()
    settle(page, rev)
    assert option_value(page, "versions", "limit") == 5                   # a number, not the text "5" (DRS-5023)
    rev = state(page, "rev")
    page.get_by_label("limit: a ctl. reference", exact=True).check()      # Rachana: limit is a whole number from 1 or a ctl. expression (a top-n control)
    settle(page, rev)                                                      # an empty expression clears the option
    rev = state(page, "rev")
    expr = page.get_by_label("limit (ctl. expression)", exact=True)
    expr.fill("ctl.top")
    expr.blur()
    settle(page, rev)
    assert option_value(page, "versions", "limit") == "ctl.top"
    pick(page, "tree")
    rev = state(page, "rev")
    page.get_by_label("expand", exact=True).fill("2")
    page.get_by_label("expand", exact=True).blur()
    settle(page, rev)
    assert option_value(page, "tree", "expand") == 2
    rev = state(page, "rev")
    page.get_by_label("all", exact=True).check()
    settle(page, rev)
    assert option_value(page, "tree", "expand") == "all"
    pick(page, "group")
    layout = page.get_by_label("layout", exact=True)                     # drishti-inputs' Select (the native-select sweep): its combobox
    assert sorted(layout.evaluate("e => e.closest('drishti-select').component.options.map((o) => o.label)")) == ["(none)", "force", "tree"]
    rev = state(page, "rev")
    layout.select_option("force")
    settle(page, rev)
    assert option_value(page, "group", "layout") == "force"
    pick(page, "sets")
    assert page.get_by_label("layout", exact=True).evaluate("e => !!e.closest('drishti-select')")


def test_markers_the_pivot_object_and_the_pivot_by_list_have_structured_editors(live_console, page):
    open_design(page, live_console, "structured", sutra=showcase_sutra(), files={"showcase.json": showcase_json()})
    pick(page, "scenarios")
    rev = state(page, "rev")
    page.get_by_role("button", name="Add marker").click()
    page.get_by_role("group", name="markers 2").get_by_label("Label", exact=True).fill("ES 97.5")
    type_formula(page, "opt.markers[1].value", "-$.VAR975")                    # a formula: drishti-inputs' one-line code editor
    settle(page, rev)
    assert [m.get("label") for m in option_value(page, "scenarios", "markers")] == ["risk measure 99%", "ES 97.5"]
    pick(page, "grid")
    rev = state(page, "rev")
    page.get_by_role("button", name="Add by").click()
    page.get_by_role("textbox", name="by 3").fill("CURRENCY")
    page.get_by_role("textbox", name="by 3").blur()
    settle(page, rev)
    assert option_value(page, "grid", "by") == ["BOOK", "FAMILY", "CURRENCY"]
    pick(page, "versions")
    rev = state(page, "rev")
    page.get_by_role("switch", name="pivot on").check()
    settle(page, rev)
    assert option_value(page, "versions", "pivot") is True
    rev = state(page, "rev")
    page.get_by_label("pivot.heat", exact=True).check()
    settle(page, rev)
    assert option_value(page, "versions", "pivot") == {"heat": True}
    pick(page, "sets")
    assert page.get_by_label("kind of the tab body", exact=True).input_value() == "kv"
    assert page.get_by_role("group", name="columns 1").count() == 1
    assert not page.errors


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
