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

"""The real shadows (i9d lane S1): a page's shadow is a REAL ``.sutra.yaml`` (level 1.4, ``shadow/sutras/<family>/<page>.sutra.yaml``) compiled and bound
by the Rachana runtime bundle (``shadow_compile.mjs``: the Java reference compiled to JavaScript, run in Node) over the page's captured context, never a
ViewModel written by hand. The page's captured context is the Sutra's record (``$``), the page's arguments are ``args``; what the host
adds around the compiled ViewModel is only what a host adds (its reference, the chrome's model of the request).

The Rachana checkout is found through ``DRISHTI_RACHANA_HOME`` (default: ``../drishti-lanes/rachana-domain-libs`` beside the repository folder); it must
hold the built bundle ``js/packages/rachana/dist/rachana.runtime.js``, ``spec/1/formats.yaml`` and ``libraries/core``."""
from __future__ import annotations

import json
import os
import re
import subprocess
from pathlib import Path

HERE = Path(__file__).resolve().parent
SUTRAS = HERE / "shadow" / "sutras"
COMPILER = HERE / "shadow_compile.mjs"
CONTRACT = "1.5"


def home() -> Path:
    given = os.environ.get("DRISHTI_TEST_RACHANA_HOME") or os.environ.get("DRISHTI_RACHANA_HOME")     # the test prefix survives the test session's environment clean-up
    if given:
        return Path(given)
    return Path.home() / "IdeaProjects" / "drishti-lanes" / "rachana-domain-libs"


def available() -> bool:
    return (home() / "js/packages/rachana/dist/rachana.runtime.js").is_file()


#: pages that moved onto Sutra (core/sutra_pages.py): the shadow of such a page is the Sutra the console ships, not a copy beside the tests
SHIPPED = {"build_new.html": "build_new"}


def sutra_text(family: str, page: str) -> str:
    if page in SHIPPED:
        from core import sutra_pages
        return sutra_pages.source(SHIPPED[page])
    return (SUTRAS / family / f"{page}.sutra.yaml").read_text(encoding="utf-8")


#: the kernel's host kinds (the manifest the server reads, ``kernel-host-kinds.yaml``): what a Sutra of ours may place that the console draws itself
HOST_KINDS = HERE.parent.parent / "kernel" / "drishti-server" / "src" / "main" / "resources" / "META-INF" / "drishti" / "kernel-host-kinds.yaml"


def host_kinds() -> list:
    """The kind manifests the shadow compiles with (SPEC 2.11.14), read from the one file the server reads."""
    import yaml
    return (yaml.safe_load(HOST_KINDS.read_text(encoding="utf-8")) or {}).get("kinds") or []


def compile_many(jobs: list[dict]) -> dict:
    """{name: ViewModel} of jobs ``{name, sutra, given}``; a Sutra the compiler refuses raises with its problems."""
    run = subprocess.run(["node", str(COMPILER)], input=json.dumps({"home": str(home()), "jobs": jobs}), capture_output=True, text=True, timeout=120)
    if run.returncode:
        raise RuntimeError("shadow compile failed: " + run.stderr[-2000:])
    answers = json.loads(run.stdout)
    out = {}
    for name, a in answers.items():
        if "error" in a:
            raise RuntimeError(f"{name}: " + json.dumps(a["error"])[:3000])
        out[name] = a["viewModel"]
    return out


def compile_page(family: str, page: str, capture: dict, args: dict | None = None, chrome: str | None = None) -> dict:
    """The ViewModel of the real shadow ``sutras/<family>/<page>.sutra.yaml`` over a capture's context, with what the host adds."""
    given: dict = {"record": capture.get("context") or {}, "hostKinds": host_kinds()}
    if args:
        given["args"] = args
    if chrome:
        given["chrome"] = chrome
    vm = compile_many([{"name": page, "sutra": sutra_text(family, page), "given": given}])[page]
    broken = panel_errors(vm.get("panels") or [])
    if broken:
        raise RuntimeError(f"{page}: panels the Sutra could not bind: {broken[:5]}")
    return host_wrap(vm, capture, page)


#: the host's answers to the permissions the shadows name (``Masker.denied``, SPEC 2.11.15): the words why the signed-in reader may not use an action; the console
#: refuses to delete your own account, whoever you are
DENIED = {"users.delete.other": "You cannot delete yourself"}


def answer_requires(panels: list) -> None:
    """An action whose ``requires`` the host denies with words is written disabled with those words and no effects (what ``ViewBuilder`` does with ``Masker.denied``)."""
    def one(a: dict) -> None:
        words = DENIED.get(a.get("requires") or "")
        if words:
            a["disabled"] = words
            a["effects"] = []
    for p in panels:
        data = p.get("data") if isinstance(p.get("data"), dict) else {}
        for a in (p.get("actions") or []) + (data.get("actions") or []):
            one(a)
        for r in data.get("rows") or []:
            for a in r.get("actions") or [] if isinstance(r, dict) else []:
                one(a)
        for g in data.get("groups") or []:
            answer_requires(g.get("panels") or [])
        for t in data.get("tabs") or []:
            answer_requires(t.get("panels") or [])


def panel_errors(panels: list) -> list[str]:
    """The ``error`` words of panels (a panel that fails to bind is drawn as an error, never silently): inner panels of groups, tabs and overlays too."""
    out = []
    for p in panels:
        if p.get("error"):
            out.append(f"{p.get('id')}: {p['error'][:300]}")
        data = p.get("data") if isinstance(p.get("data"), dict) else {}
        for g in data.get("groups") or []:
            out += panel_errors(g.get("panels") or [])
        for t in data.get("tabs") or []:
            out += panel_errors(t.get("panels") or [])
    return out


def host_wrap(vm: dict, capture: dict, page: str) -> dict:
    """What a host puts around a compiled view: its reference and provenance, and the chrome's model of the request (``shellModel``) with the page's asks
    (``page:``) for the Elements Shell."""
    vm.setdefault("ref", {"kind": "page", "id": re.sub(r"\W+", "-", page.lower()).strip("-")})
    vm.setdefault("mnemonic", "")
    vm.setdefault("keys", [])
    vm.setdefault("timings", {})
    vm.setdefault("provenance", {"layout": "shadow", "fingerprint": "", "source": "capture", "generation": 0, "live": False, "stale": False, "sutra": page})
    vm.setdefault("contract", CONTRACT)
    answer_requires(vm.get("panels") or [])
    vm["shadowReal"] = True
    vm["shellModel"] = shell_model(capture, vm)
    vm["shellPage"] = vm.get("page") or {}
    return vm


#: the captured page whose shell model holds a section's tabs and rail: the host builds the model once per request, and the same section gives the same tabs
SECTION_DONORS = {"admin": "admin/users.html", "bi": "bi/workspace.html"}


def shell_model(capture: dict, vm: dict) -> dict:
    """The chrome's model of the request: the capture's own; a page of the Admin or BI section whose capture was slimmed to no tabs takes the section's model
    from its donor capture (the same chrome the host builds for any page of that section; ``page.section`` names the current tab)."""
    model = capture.get("shell") or {}
    if model.get("section_tabs") or model.get("rail"):
        if model.get("section_label") is None:
            from core import menus
            model = dict(model, section_label=menus.section_label(str(model.get("path") or ""), model.get("section_tabs") or [], model.get("rail") or []))
        return model
    section = str((vm.get("page") or {}).get("section") or "").split(".")[0]
    donor = SECTION_DONORS.get(section)
    if donor:
        import page_capture
        got = (page_capture.captured().get(donor) or {}).get("shell") or model
        if got.get("section_label") is None and (got.get("section_tabs") or got.get("rail")):       # the host names the strip (core/menus.section_label); a capture made before the field has none
            from core import menus
            got = dict(got, section_label=menus.section_label(str(got.get("path") or ""), got.get("section_tabs") or [], got.get("rail") or []))
        return got
    return model
