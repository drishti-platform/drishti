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

"""The pages that are Sutras (i9e page pilot 1; core/sutra_pages.py): the switch, the record of New screen and the files a Sutra page is made of agree with each
other. A quick file check (no server, no browser): the Sutra reads, its host kinds are the kernel's, its host actions have a host to run them, its routes
are in the console's one table, and the Jinja page it can fall back to is still there."""
from __future__ import annotations

import re
from pathlib import Path

import pytest
import yaml

from core import sutra_pages

pytestmark = pytest.mark.static

CONSOLE = Path(__file__).resolve().parent.parent
KINDS = CONSOLE.parent / "kernel" / "drishti-server" / "src" / "main" / "resources" / "META-INF" / "drishti" / "kernel-host-kinds.yaml"
HOST_JS = (CONSOLE / "web" / "static" / "js" / "drishti_build-new-host.js").read_text(encoding="utf-8")
APP_JS = (CONSOLE / "web" / "static" / "js" / "drishti_app.js").read_text(encoding="utf-8")


class Settings(dict):
    def get(self, key, default=None):
        return super().get(key, default)


def sutra() -> dict:
    return yaml.safe_load(sutra_pages.source("build_new"))


def walk(node):
    """Every mapping and list of a loaded document, depth first."""
    yield node
    for v in (node.values() if isinstance(node, dict) else node if isinstance(node, list) else []):
        yield from walk(v)


def test_the_switch_names_pages_as_a_comma_list_or_a_list():
    assert sutra_pages.named(Settings()) == set()
    assert sutra_pages.named(Settings({"ui.sutra_pages": ""})) == set()
    assert sutra_pages.named(Settings({"ui.sutra_pages": "build_new, other "})) == {"build_new", "other"}
    assert sutra_pages.named(Settings({"ui.sutra_pages": ["build_new"]})) == {"build_new"}


def test_a_page_is_drawn_from_its_sutra_only_when_named_and_present():
    assert not sutra_pages.enabled(Settings(), "build_new")
    assert sutra_pages.enabled(Settings({"ui.sutra_pages": "build_new"}), "build_new")
    assert not sutra_pages.enabled(Settings({"ui.sutra_pages": "nothing_here"}), "nothing_here")     # named, but there is no file: Jinja


def test_the_jinja_page_stays_as_the_fallback():
    assert (CONSOLE / "web" / "templates" / "build" / "new.html").is_file()
    assert "build/new.html" in (CONSOLE / "routes" / "build_routes.py").read_text(encoding="utf-8")


def test_the_record_gives_the_limits_as_the_words_jinja_printed():
    rec = sutra_pages.build_new_record({"maxSamples": 50, "maxFileMb": 5.0, "maxTotalMb": 25.5}, [{"name": "a", "title": "A", "kind": "trade", "summary": "s", "extra": 1}],
                                       [{"name": "abs", "latest": 2, "kind": "trade"}, {"name": "plain", "latest": 1}], "sample", True)
    assert rec["limits"] == {"maxSamples": 50, "maxFileMb": "5", "maxTotalMb": "25.5"}
    assert rec["examples"] == [{"name": "a", "title": "A", "kind": "trade", "summary": "s"}] and rec["no_examples"] is False
    assert rec["sutra_options"] == ["abs@2 · trade", "plain@1"]
    assert rec["studio_kind"] == "sample" and rec["designer_on"] is True
    assert sutra_pages.build_new_record({}, [], [], "", False)["no_examples"] is True


def test_the_sutra_is_level_1_4_with_a_page_and_no_script_of_its_own():
    s = sutra()
    assert str(s["rachana"]) == "1.4" and s["page"]["section"] == "build"
    assert "<script" not in sutra_pages.source("build_new")


def test_its_host_kinds_are_declared_by_the_kernel():
    declared = {k["kind"] for k in yaml.safe_load(KINDS.read_text(encoding="utf-8"))["kinds"]}
    used = {p["kind"] for p in sutra()["panels"] if "." in str(p.get("kind"))}
    assert used == {"designer.files", "designer.import"} and used <= declared
    for name in used:
        assert f"P.kinds['{name}']" in HOST_JS, f"{name} has no component in drishti_build-new-host.js"


def test_its_host_actions_each_have_a_host():
    named = {e["host"] for n in walk(sutra()) if isinstance(n, dict) for e in [n] if "host" in e and isinstance(e["host"], str)}
    assert named == {"designer.stage", "designer.example", "designer.create"}
    for name in named:
        assert f"P.actions['{name}']" in HOST_JS, f"{name} has no host action in drishti_build-new-host.js"


def test_its_routes_are_in_the_consoles_one_table():
    table = set(re.findall(r"^\s*'?([a-z][a-z.]*)'?: function", APP_JS.split("window.Drishti.ROUTES")[1].split("window.Drishti.routeHref")[0], re.M))
    used = {n["route"] for n in walk(sutra()) if isinstance(n, dict) and isinstance(n.get("route"), str)}
    used |= set(re.findall(r"route:([a-z][a-z.]*)", sutra_pages.source("build_new")))
    assert used and used <= table, f"routes the Sutra names that Drishti.ROUTES lacks: {sorted(used - table)}"


def test_the_page_shell_and_the_new_files_are_listed_where_the_guards_look():
    import page_families as F
    assert "web/sutra_page.html" in F.OF
    for name in ("drishti_sutra-page.js", "drishti_build-new-host.js"):
        assert name.startswith("drishti_") and (CONSOLE / "web" / "static" / "js" / name).is_file()
