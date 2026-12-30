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
"""Drishti Elements 5.0 made its input elements form-associated (<drishti-select>, <drishti-multiselect>, <drishti-combobox>, <drishti-switch>,
<drishti-tree-picker>, <drishti-number>, <drishti-slider>, <drishti-masked>, <drishti-tags>, <drishti-date>, <drishti-date-range>, <drishti-time>,
<drishti-datetime>): the element itself is the form's field under its name, and a <drishti-select> drawn from markup no longer makes the hidden
<input name> it made before. Two ways of reaching a form's fields stopped working, and this quick file check keeps them out of the console's
scripts (static/js, the pages' own scripts in templates) and the rupaka module's console part:

* a name passed to ``selectElement`` both as an option and (through the attributes) on the element: the Select then also makes a hidden input of
  that name, ``form.elements[name]`` is a list of the two and its value is empty;
* a form reset or filled through a collection of native controls (``qa('input', form)``, ``form.querySelectorAll('input, select')``) whose
  ``.value`` is set: it never reaches a <drishti-select>, which is no input. Set each field by its name (``form.elements[name].value``)."""
import re

import pytest

import rupaka_assets
from conftest import CONSOLE

pytestmark = pytest.mark.static   # a quick file check: the drill's gate runs it (TEST_HARNESS.md, "Quick file checks")

WEB = CONSOLE / "web"
NATIVE = {"input", "select", "textarea"}
COLLECT_AND_SET = re.compile(r"""(?:\bqa|querySelectorAll|\$\$)\(\s*(['"])([^'"]*)\1[^;]*?\.forEach\([^;]*?\.value\s*=(?!=)""")
NAME_KEY = re.compile(r"""(?:^|[{,\s])['"]?name['"]?\s*:""")


def sources():
    """(label, text) of each console script, each page's own scripts and the rupaka console part's scripts and pages; vendored code is not read."""
    out = []
    for p in sorted((WEB / "static").rglob("*.js")):
        if "vendor" not in p.parts and "render" not in p.parts and "elements" not in p.parts:
            out.append((str(p.relative_to(CONSOLE)), p.read_text(encoding="utf-8")))
    for p in sorted((WEB / "templates").rglob("*.html")):
        out.append((str(p.relative_to(CONSOLE)), p.read_text(encoding="utf-8")))
    for sub, pattern in (("static", "*.js"), ("templates", "*.html")):
        for p in rupaka_assets.part_files(sub, pattern):
            if "vendor" not in p.parts:
                out.append(("rupaka:" + p.name, p.read_text(encoding="utf-8")))
    return out


def call_args(text, start):
    """The top-level arguments (as text) of the call whose opening parenthesis is at ``start``."""
    depth, args, cur, quote, i = 0, [], [], None, start
    while i < len(text):
        c = text[i]
        if quote:
            cur.append(c)
            if c == "\\":
                cur.append(text[i + 1]); i += 1
            elif c == quote:
                quote = None
        elif c in "'\"`":
            quote = c; cur.append(c)
        elif c in "([{":
            depth += 1
            if depth > 1:
                cur.append(c)
        elif c in ")]}":
            depth -= 1
            if depth == 0:
                args.append("".join(cur).strip())
                return args
            cur.append(c)
        elif c == "," and depth == 1:
            args.append("".join(cur).strip()); cur = []
        else:
            cur.append(c)
        i += 1
    return args


def double_names(text):
    """Each selectElement call that gives a name option while its attributes may carry a name too (anything but an object literal without one)."""
    bad = []
    for m in re.finditer(r"\bselectElement\s*\(", text):
        args = call_args(text, m.end() - 1)
        opts, attrs = (args + ["", "", ""])[1:3]
        if NAME_KEY.search(opts) and not (attrs.startswith("{") and not NAME_KEY.search(attrs)) and attrs:
            bad.append(text[m.start():m.start() + 120])
    return bad


def native_resets(text):
    """Each statement that sets the value of every control a native-only selector collects."""
    bad = []
    for m in COLLECT_AND_SET.finditer(text):
        tags = {re.split(r"[\s\[:.#>]", part.strip(), maxsplit=1)[0] for part in m.group(2).split(",")}
        if tags and tags <= NATIVE:
            bad.append(m.group(0)[:120])
    return bad


def test_the_detectors_find_what_broke_in_s14():
    assert double_names("selectElement(document, Object.assign({ options: items, label: a.title, name: a.name }, more || {}), a);")
    assert not double_names("selectElement(document, Object.assign({ options: items, label: a.title }, more || {}), a);")
    assert not double_names("I.selectElement(document, { options: [], name: 'x' }, { class: 'ad-select' })")      # a hidden input only: one field
    assert double_names("I.selectElement(document, { options: [], name: 'x' }, { name: 'x' })")
    assert native_resets("qa('input', form).forEach(function (el) { el.value = el.name === 'sort' ? 'use' : ''; });")
    assert native_resets("form.querySelectorAll('input, select').forEach((x) => { x.value = ''; });")
    assert not native_resets("qa('input[name=f]:checked', box).map(function (i) { return i.value; });")
    assert not native_resets("FIELDS.forEach(function (k) { form.elements[k].value = ''; });")


def test_no_select_gets_its_name_twice():
    found = [f"{label}: {hit}" for label, text in sources() for hit in double_names(text)]
    assert not found, "a name given to selectElement as an option and on the element (two fields of one name; set it on the element only):\n" + "\n".join(found)


def test_no_form_is_reset_through_its_native_controls_only():
    found = [f"{label}: {hit}" for label, text in sources() for hit in native_resets(text)]
    assert not found, "a form's fields set through a collection of native controls (a <drishti-select> is none; set each by form.elements[name]):\n" + "\n".join(found)


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
