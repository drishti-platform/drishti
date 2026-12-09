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

"""No tracked file sets a retired settings name. A module's manifest names the server key each of its settings had before (``retired:`` in
modules/*/module.yaml); a server that finds one set, as a property or as its environment variable, stops at start (RetiredNames). A test
harness, a profile (config/profiles/*.ini), a tool or a guide's command that still sets one starts nothing: the lane servers of the goldens
refused to start on DRISHTI_VAR_SCENARIO_WINDOW and DRISHTI_VAR_SYSTEM_BASKETS_SEED (i9e). Set the module key's own form instead
(DRISHTI_MODULE_BANKING_VAR_WINDOW). A placeholder that only READS the old variable (``${DRISHTI_VAR_THREADS:0}`` in a module's engine file)
sets nothing and is not looked at. Scope: what runs servers or tells a person what to set outside the product's own files: harnesses, profiles,
tests, tools. Not looked at: documents (*.md; CONFIGURATION.md is generated from the engine files' placeholders), the product's own main code
and resources (kernel/*/src/main, modules/: an engine file's ${DRISHTI_VAR_...} placeholder is the module's documented variable)."""
from __future__ import annotations

import re
import subprocess
from pathlib import Path

import yaml

ROOT = Path(__file__).resolve().parents[1]
#: the tests whose subject is the refusal itself: they set a retired name on purpose and assert the start refuses it
REFUSAL_TESTS = {
    "kernel/drishti-packs/src/test/java/com/ash/drishtiplatform/framework/packs/module/ModuleSettingsSiteSetsTest.java",
    "kernel/drishti-packs/src/test/java/com/ash/drishtiplatform/framework/packs/module/RetiredModulesTest.java",
    "tools/test_retired_settings_unset.py",
}
#: the framework's own retired names (i9e M20): the engine catalogue's old switches, and the kernel's retired module ids' switches
ENGINE_CATALOGUE = ROOT / "kernel" / "drishti-server" / "src" / "main" / "resources" / "engines" / "catalogue.yaml"
RETIRED_MODULES = ROOT / "kernel" / "drishti-packs" / "src" / "main" / "java" / "com" / "ash" / "drishtiplatform" / "framework" / "packs" / "module" / "RetiredModules.java"
TEXT = (".py", ".java", ".ini", ".properties", ".yaml", ".yml", ".sh", ".ps1", ".cmd", ".json", ".toml", ".js", ".env")


def module_retired_names(root: Path = ROOT) -> set[str]:
    """The retired names a stock module declares (``retired:`` of its manifest's settings)."""
    out: set[str] = set()
    for manifest in sorted(root.glob("modules/*/module.yaml")):
        doc = yaml.safe_load(manifest.read_text(encoding="utf-8")) or {}
        for item in ((doc.get("settings") or {}).get("items") or []):
            if isinstance(item, dict) and item.get("retired"):
                out.update(x.strip() for x in str(item["retired"]).split(",") if x.strip())
    return out


def retired_names(root: Path = ROOT) -> set[str]:
    """Every retired settings name the framework refuses at start: a stock module's, the engine catalogue's old switches (``retired:`` of each
    engine) and the switch of each module id the kernel retired (``drishti.modules.<id>.enabled``, RetiredModules). No harness, profile, test
    or tool may SET one; the documents' check (:func:`documented`) looks at the modules' names only (the guides explain the kernel's)."""
    out = module_retired_names(root)
    catalogue = root / ENGINE_CATALOGUE.relative_to(ROOT)
    if catalogue.is_file():
        for e in (yaml.safe_load(catalogue.read_text(encoding="utf-8")) or {}).get("engines") or []:
            out.update(str(x) for x in (e.get("retired") or []) if x)
    java = root / RETIRED_MODULES.relative_to(ROOT)
    if java.is_file():
        text = java.read_text(encoding="utf-8")
        block = text[text.index("RETIRED = Map.of("):text.index(");", text.index("RETIRED = Map.of("))]
        out.update(f"drishti.modules.{m}.enabled" for m in re.findall(r'^\s*"([a-z0-9-]+)",', block, re.M))
    return out


def env_forms(key: str) -> set[str]:
    """The environment variables Spring reads a key from, as RetiredNames.environment checks them."""
    up = key.upper()
    return {up.replace(".", "_").replace("-", "_"), up.replace("-", "").replace(".", "_")}


def setters(names: set[str]) -> list[re.Pattern]:
    """A line that SETS one of ``names``: NAME=, NAME: value, "NAME": / "NAME", (a map, env.put, a keyword), -e NAME=; never ${NAME...}."""
    alt = "|".join(sorted(re.escape(n) for n in names))
    return [re.compile(rf"(?<![\w.${{-])({alt})\s*=(?!=)"),
            re.compile(rf"[\"']({alt})[\"']\s*[,:]"),
            re.compile(rf"^\s*({alt})\s*:\s*\S")]


def offenders(root: Path = ROOT) -> list[str]:
    keys = retired_names(root)
    if not keys:
        return []
    names = keys | {e for k in keys for e in env_forms(k)}
    pats = setters(names)
    files = subprocess.run(["git", "ls-files", "-z"], cwd=root, capture_output=True, text=True, check=True).stdout.split("\0")
    bad = []
    for rel in files:
        if (not rel or rel in REFUSAL_TESTS or not rel.endswith(TEXT) or rel.endswith(".md")
                or rel.startswith("modules/") or re.match(r"[^/]+/[^/]+/src/main/", rel)):
            continue
        p = root / rel
        try:
            text = p.read_text(encoding="utf-8")
        except (OSError, UnicodeDecodeError):
            continue
        if not any(n in text for n in names):
            continue
        for i, line in enumerate(text.splitlines(), 1):
            for pat in pats:
                m = pat.search(line)
                if m:
                    bad.append(f"{rel}:{i}: sets {m.group(1)}")
                    break
    return bad


#: history: it says what a release changed, so it names the old settings
HISTORY = {"CHANGELOG.md", "RELEASE_NOTES.md"}
DOC_SUFFIXES = (".md", ".yaml", ".yml", ".xml", ".txt", ".ini", ".properties", "Dockerfile", ".sh")


def documented(root: Path = ROOT) -> list[str]:
    """Where a document, a planner or a shipped example NAMES a retired setting (in any form, in prose too): what people read must tell them
    the module key, never a name the server refuses. History (CHANGELOG, RELEASE_NOTES), a module's manifest (``retired:`` is where the old
    name is declared) and the product's code and tests are not looked at."""
    keys = module_retired_names(root)
    if not keys:
        return []
    names = keys | {e for k in keys for e in env_forms(k)}
    rx = re.compile(r"(?<![\w.-])(" + "|".join(sorted((re.escape(n) for n in names), key=len, reverse=True)) + r")(?![\w-])")
    files = subprocess.run(["git", "ls-files", "-z"], cwd=root, capture_output=True, text=True, check=True).stdout.split("\0")
    bad = []
    for rel in files:
        if (not rel or rel in HISTORY or rel in REFUSAL_TESTS or not rel.endswith(DOC_SUFFIXES) or re.fullmatch(r"modules/[^/]+/module\.yaml", rel)
                or "/src/test/" in rel or "/src/main/java/" in rel or rel.startswith("drishti-console/web/static/vendor/")):
            continue
        try:
            text = (root / rel).read_text(encoding="utf-8")
        except (OSError, UnicodeDecodeError):
            continue
        if not any(n in text for n in names):
            continue
        for i, line in enumerate(text.splitlines(), 1):
            m = rx.search(line)
            if m:
                bad.append(f"{rel}:{i}: names {m.group(1)}")
    return bad


def test_no_document_or_planner_names_a_retired_setting():
    bad = documented()
    assert not bad, ("these files name a settings name a module retired (a server refuses to start on it); name the module key "
                     "(drishti.module.<id>.<key>, DRISHTI_MODULE_<ID>_<KEY>) instead:\n" + "\n".join(bad))


def test_the_names_and_their_environment_forms():
    assert env_forms("drishti.var.scenario-window") == {"DRISHTI_VAR_SCENARIO_WINDOW", "DRISHTI_VAR_SCENARIOWINDOW"}
    assert env_forms("drishti.var.rank-rule") == {"DRISHTI_VAR_RANK_RULE", "DRISHTI_VAR_RANKRULE"}
    pats = setters({"DRISHTI_VAR_SCENARIO_WINDOW", "drishti.var.threads"})
    hit = lambda s: any(p.search(s) for p in pats)  # noqa: E731
    assert hit('env.put("DRISHTI_VAR_SCENARIO_WINDOW", "all");') and hit("DRISHTI_VAR_SCENARIO_WINDOW=all") and hit('{"DRISHTI_VAR_SCENARIO_WINDOW": "all"}')
    assert hit("var_server(x, DRISHTI_VAR_SCENARIO_WINDOW=\"all\")") and hit("drishti.var.threads=4") and hit("drishti.var.threads: 4")
    assert not hit("window: ${DRISHTI_VAR_SCENARIO_WINDOW:250}") and not hit("drishti.module.banking.var.threads=4")
    assert not hit("(DRISHTI_VAR_SCENARIO_WINDOW) is retired") and not hit("x == DRISHTI_VAR_SCENARIO_WINDOW")


def test_the_framework_has_retired_names_of_its_own():
    """The guard checks something on a framework without any application: its engine catalogue's and its retired module ids' names."""
    names = retired_names()
    assert "drishti.pivot.enabled" in names and "drishti.modules.economy.enabled" in names, sorted(names)


def test_no_tracked_file_sets_a_retired_settings_name():
    bad = offenders()
    assert not bad, ("these files set a settings name a module retired (a server refuses to start on it); set the module key or its "
                     "environment form instead (drishti.module.<id>.<key>, DRISHTI_MODULE_<ID>_<KEY>):\n" + "\n".join(bad))


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
