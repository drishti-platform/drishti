#!/usr/bin/env python3
# Drishti Elements
#
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
# All rights reserved.
#
# PROPRIETARY.
#
# This file is the proprietary property of Ashutosh Sinha.
# Copying, use, modification or distribution of this file, via any medium,
# is not permitted except with the express prior written permission of the
# copyright holder.
#
# See the LICENSE file in the root of this repository.
"""The Drishti Elements build: each library's ES modules into one bundled file, offline, with nothing but Python (no npm, no CDN).

    python3 tools/elements/build.py            # write every library's bundle and the generated modules
    python3 tools/elements/build.py --check    # exit 1 when anything written by the build is out of date (a static test asks the same)
    python3 tools/elements/build.py --minify   # beside each bundle and part, drishti_<name>.min.js and its source map (needs Node)

The readable bundles are the ones committed; the minified ones are never committed: the distribution and ``pack --min`` make them with the
same function (``minify``). The minifier is the vendored terser (``tools/vendor/terser``, run by Node through ``minify.cjs``), so the bytes
do not depend on the machine. ``DRISHTI_TERSER`` (a terser command) replaces it for an experiment; such a build says it is not reproducible.

The libraries live under ``elements/<library>/`` and are listed, each with its version, in the manifest
``elements/<library>/drishti_library.json`` (the index ``elements/drishti_elements.json`` is generated from them by this tool). The same tool bundles libraries that live elsewhere (a host's own, built against a copy of this tree):
``--root DIR`` is the folder holding the library folders, ``--manifest FILE`` their manifest, ``--header FILE`` the licence header, and
``--elements DIR`` this project's own ``elements/`` folder (the libraries they require; default: the one beside this tool). A library is plain ES modules under ``src/`` (usable as they are with
``import``) and one bundled file, ``drishti_<name>.js``, which this build writes: a classic script that registers the library on
``window.Drishti.elements`` (``Drishti.elements.kernel``, ``Drishti.elements.libs['drishti-kernel']``) and is also a CommonJS module under Node.

The build also writes the generated modules (the kernel's and the values'), each from its one home, so nothing is kept twice:

* drishti-kernel's ``src/drishti_manifest.js``      the manifest (libraries, versions, files, requirements) the loader reads;
* drishti-values' ``src/drishti_formats-table.js`` the server's named formats (``data/formats.yaml``);
* drishti-kernel's ``src/drishti_theme-table.js``   the themes and their colour tokens (``css/drishti_tokens.css``);
* drishti-maps's ``src/drishti_world-regions.js``  the world's regions (``data/world-regions.yaml``);
* drishti-views-spec's ``src/drishti_views-schema.js``  the compact ViewModel schema (``tools/views/gen.py``, from the pinned copy of
  drishti-rachana's ``spec/1/viewmodel.schema.json``).

The module grammar the bundler accepts (anything else is refused with the file and line):

* ``import { a, b as c } from './x.js';`` and ``import * as ns from './x.js';`` (relative paths; into another library only through that
  library's entry file, which becomes the other library's bundle at run time);
* ``import './x.js';`` (a classic script of the same library run for its effect, before the importer; in the bundle it sees no
  ``module``, ``exports`` or ``require``, as in a native ES module);
* ``export function f`` / ``export async function f`` / ``export class C`` / ``export const x``;
* ``export { a, b as c };``, ``export { a } from './x.js';`` and ``export * from './x.js';``.

No ``export default``, no ``export let`` (a live binding would not survive bundling), no cycles.

A library may also have **parts**: more classic scripts beside its bundle, each from its own entry module, for code a page loads only
when it needs it (an inspector) or runs elsewhere (a SharedWorker). A part's modules reach their own library only through its entry
(``./drishti_index.js``), which is the library's bundle at run time. In the manifest::

    "parts": {"worker": {"file": "drishti_events-worker.js", "entry": "src/drishti_events-worker.js", "worker": true}}

A part registers as ``Drishti.elements.<library>_<part>`` (and ``libs['<library>:<part>']``); a ``worker`` part first loads the bundles it needs with
``importScripts`` (the library's requirements, then the library), relative to its own address."""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path


sys.path.insert(0, str(Path(__file__).resolve().parent))
import manifest as manifest_reader          # the one reader of the library manifests (drishti_library.json) and the generated index

HOME = Path(__file__).resolve().parents[2]                # this project's root
ROOT = HOME                                                # the root the build reads from (--root)
ELEMENTS = HOME / "elements"                               # the folder holding the library folders being built
OWN_ELEMENTS = HOME / "elements"                           # this project's libraries (what a host's libraries may require)
MANIFEST = ELEMENTS / "drishti_elements.json"
WORLD_REGIONS_YAML = HOME / "data" / "world-regions.yaml"
FORMATS_YAML = HOME / "data" / "formats.yaml"
TOKENS_CSS = HOME / "css" / "drishti_tokens.css"
HEADER_FILE = HOME / "config" / "license-header.txt"


def header() -> str:
    return "/*\n" + "".join(f" * {line}".rstrip() + "\n" for line in HEADER_FILE.read_text(encoding="utf-8").strip().splitlines()) + " */\n"

NAME = r"[A-Za-z_$][\w$]*"
IMPORT = re.compile(r"^import\s+(\{[^}]*\}|\*\s+as\s+" + NAME + r")\s+from\s+(['\"])([^'\"]+)\2\s*;?[ \t]*$", re.M)
EXPORT_DECL = re.compile(r"^export\s+((?:async\s+)?function\*?\s+|class\s+|const\s+)(" + NAME + ")", re.M)
EXPORT_LIST = re.compile(r"^export\s*\{([^}]*)\}\s*(?:from\s*(['\"])([^'\"]+)\2)?\s*;?[ \t]*$", re.M)
EXPORT_STAR = re.compile(r"^export\s*\*\s*from\s*(['\"])([^'\"]+)\1\s*;?[ \t]*$", re.M)
IMPORT_BARE = re.compile(r"^import\s+(['\"])([^'\"]+)\1\s*;?[ \t]*$", re.M)
ANY_TOP = re.compile(r"^(import|export)\b.*$", re.M)


class BuildError(Exception):
    """A module the bundler cannot take, in words, with the file and line."""


def manifest() -> dict:
    return manifest_reader.load(ELEMENTS, MANIFEST, OWN_ELEMENTS)


def own_manifest() -> dict:
    return manifest_reader.load(OWN_ELEMENTS)


def known() -> dict[str, tuple[Path, dict]]:
    """Every library a build can see: (its folder, its manifest entry). Those being built win; this project's own are the ones they may require."""
    out = {n: (ELEMENTS / n, spec) for n, spec in manifest()["libraries"].items()}
    if OWN_ELEMENTS != ELEMENTS:
        for n, spec in own_manifest()["libraries"].items():
            out.setdefault(n, (OWN_ELEMENTS / n, spec))
    return out


def short(lib: str) -> str:
    """drishti-core -> core: the library's name on ``Drishti.elements`` and in its bundle's file name."""
    return lib[len("drishti-"):] if lib.startswith("drishti-") else lib


def bundle_name(lib: str) -> str:
    return "drishti_" + short(lib).replace("-", "_") + ".js"


def line_of(text: str, pos: int) -> int:
    return text.count("\n", 0, pos) + 1


def specifiers(body: str) -> list[tuple[str, str]]:
    """``a, b as c`` -> [(a, a), (b, c)]: (the name in the other module, the name here)."""
    out = []
    for part in body.split(","):
        part = re.sub(r"/\*.*?\*/|//[^\n]*", "", part, flags=re.S).strip()
        if not part:
            continue
        m = re.fullmatch(r"(" + NAME + r")(?:\s+as\s+(" + NAME + r"))?", part)
        if not m:
            raise BuildError(f"cannot read the import or export name '{part}'")
        out.append((m.group(1), m.group(2) or m.group(1)))
    return out


class Module:
    """One ES module of a library, read into what the bundle needs: its imports, its exports and its body without the module syntax."""

    def __init__(self, lib: str, path: Path, libroot: Path):
        self.lib, self.path, self.libroot = lib, path, libroot
        self.rel = path.relative_to(libroot).as_posix()
        self.text = path.read_text(encoding="utf-8")
        self.imports: list[tuple[str, object]] = []          # (target, [(theirs, ours)] or a namespace name)
        self.exports: dict[str, str] = {}                    # exported name -> local name
        self.reexports: list[tuple[str, list[tuple[str, str]]]] = []
        self.stars: list[str] = []
        self.body = self._read()

    def where(self, pos: int) -> str:
        return f"{self.path.relative_to(ROOT)}:{line_of(self.text, pos)}"

    def resolve(self, spec: str, pos: int) -> str:
        if not spec.startswith("."):
            raise BuildError(f"{self.where(pos)}: '{spec}' is not a relative path (a library imports only its own modules and other libraries' entries)")
        target = (self.path.parent / spec).resolve()
        if not target.is_file():
            raise BuildError(f"{self.where(pos)}: '{spec}' does not exist")
        return str(target)

    def _read(self) -> str:
        text = self.text
        cuts: list[tuple[int, int, str]] = []
        for m in IMPORT.finditer(text):
            target = self.resolve(m.group(3), m.start())
            what = m.group(1)
            self.imports.append((target, what.split()[-1] if what.startswith("*") else specifiers(what[1:-1])))
            cuts.append((m.start(), m.end(), ""))
        for m in IMPORT_BARE.finditer(text):                 # a classic script run for its effect (it names nothing): None
            self.imports.append((self.resolve(m.group(2), m.start()), None))
            cuts.append((m.start(), m.end(), ""))
        for m in EXPORT_LIST.finditer(text):
            names = specifiers(m.group(1))
            if m.group(3):
                self.reexports.append((self.resolve(m.group(3), m.start()), names))
            else:
                for local, exported in names:
                    self.exports[exported] = local
            cuts.append((m.start(), m.end(), ""))
        for m in EXPORT_STAR.finditer(text):
            self.stars.append(self.resolve(m.group(2), m.start()))
            cuts.append((m.start(), m.end(), ""))
        for m in EXPORT_DECL.finditer(text):
            self.exports[m.group(2)] = m.group(2)
            cuts.append((m.start(), m.start() + len("export "), ""))
        covered = sorted(cuts)
        for m in ANY_TOP.finditer(text):
            if not any(a <= m.start() < b for a, b, _ in covered):
                raise BuildError(f"{self.where(m.start())}: the bundler does not take this module syntax: {m.group(0).strip()[:80]} "
                                 "(no export default, no export let; see tools/elements/build.py)")
        if re.search(r"\bimport\.meta\b", text):
            raise BuildError(f"{self.path.relative_to(ROOT)}: import.meta does not survive bundling")
        out, at = [], 0
        for a, b, rep in covered:
            out.append(text[at:a])
            out.append(rep)
            at = b
        out.append(text[at:])
        body = "".join(out)
        body = re.sub(r"^/\*\n( \*[^\n]*\n)+? \*/\n", "", body, count=1)      # the licence header: once, at the bundle's top
        # the bundle runs, the modules document: comments on lines of their own and blank lines are left out of it (the API reference
        # and the modules keep them)
        body = re.sub(r"(?ms)^[ \t]*/\*(?:(?!\*/).)*\*/[ \t]*\n", "", body)
        body = re.sub(r"(?m)^[ \t]*//[^\n]*\n", "", body)
        body = re.sub(r"\n[ \t]*\n+", "\n", body)
        return body.strip("\n")


class Library:
    def __init__(self, name: str, spec: dict, all_specs: dict, part: str | None = None):
        self.name, self.spec, self.part = name, spec, part
        self.root = ELEMENTS / name
        all_specs = {n: sp for n, (_, sp) in known().items()}
        self.main_entry = (self.root / spec["entry"]).resolve()
        self.entry = (self.root / spec["parts"][part]["entry"]).resolve() if part else self.main_entry
        self.requires = list(spec.get("requires") or [])
        for r in self.requires:
            if r not in all_specs:
                raise BuildError(f"{name} requires {r}, which the manifest does not list")
        self.modules: dict[str, Module] = {}
        self._load(str(self.entry))
        self.order = self._order()

    def owner(self, target: str) -> str | None:
        p = Path(target)
        for lib, (folder, _) in known().items():
            if folder in p.parents:
                return lib
        return None

    def _load(self, target: str) -> None:
        if target in self.modules:
            return
        m = Module(self.name, Path(target), self.root)
        self.modules[target] = m
        for t in [t for t, _ in m.imports] + [t for t, _ in m.reexports] + m.stars:
            lib = self.owner(t)
            if lib == self.name and self.part and Path(t) == self.main_entry:
                continue                                   # a part reaches its own library through the entry: the bundle at run time
            if lib == self.name and self.part and Path(t) != self.main_entry and self._in_main(t):
                raise BuildError(f"{m.path.relative_to(ROOT)} imports {Path(t).name}, a module of {self.name}'s bundle: a part reaches it only through ./drishti_index.js")
            if lib == self.name:
                self._load(t)
            elif lib is None:
                raise BuildError(f"{m.path.relative_to(ROOT)} imports {t}, outside every library")
            elif lib not in self.requires:
                raise BuildError(f"{m.path.relative_to(ROOT)} imports from {lib}, which {self.name}'s manifest entry does not require")
            elif Path(t) != (known()[lib][0] / known()[lib][1]["entry"]).resolve():
                raise BuildError(f"{m.path.relative_to(ROOT)} imports {Path(t).name}: another library only through its entry")

    def _in_main(self, target: str) -> bool:
        if not hasattr(self, "_main_modules"):
            self._main_modules = set(Library(self.name, self.spec, {}).modules) if self.part else set()
        return target in self._main_modules

    def _order(self) -> list[str]:
        done: list[str] = []
        state: dict[str, int] = {}

        def visit(t: str, trail: list[str]) -> None:
            if state.get(t) == 2:
                return
            if state.get(t) == 1:
                raise BuildError("a cycle of imports: " + " -> ".join(self.modules[x].rel for x in trail + [t]))
            state[t] = 1
            m = self.modules[t]
            for d in [x for x, _ in m.imports] + [x for x, _ in m.reexports] + m.stars:
                if d in self.modules:
                    visit(d, trail + [t])
            state[t] = 2
            done.append(t)

        for t in sorted(self.modules):
            visit(t, [])
        return done

    def ref(self, target: str) -> str:
        if target in self.modules:
            return f"__m[{json.dumps(self.modules[target].rel)}]"
        return f"__lib({json.dumps(self.owner(target))})"

    def star(self, target: str) -> str:
        """``export *`` of a module: this library's own module as it is; another library's entry without ``library``, ``version`` and ``install``
        (they are that library's own, not names it exports)."""
        return self.ref(target) if target in self.modules else f"__star({json.dumps(self.owner(target))})"

    def export_names(self, target: str, seen: set | None = None) -> list[str]:
        """Every name a module of this library exports, re-exports included."""
        m = self.modules[target]
        names = list(m.exports)
        for _, specs in m.reexports:
            names += [exported for _, exported in specs]
        for s in m.stars:
            names += self.export_names(s) if s in self.modules else []
        return names

    def render(self) -> str:
        parts = []
        # a module some other module imports bare is a classic script: in the bundle it sees no CommonJS names, as in a native ES module
        bare = {target for mod in self.modules.values() for target, what in mod.imports if what is None}
        for t in self.order:
            m = self.modules[t]
            lines = [f"  /* ---- {m.rel} ---- */",
                     f"  __m[{json.dumps(m.rel)}] = (function (" + ("module, exports, require" if t in bare else "") + ") {"]
            for target, what in m.imports:
                if what is None:
                    continue                                                   # ordered first by _order; nothing to bind
                if isinstance(what, str):
                    lines.append(f"    var {what} = {self.ref(target)};")
                else:
                    ref = self.ref(target)
                    if len(what) > 1:                                          # one module's several names: its reference once
                        lines.append("    var __i = " + ref + ", " + ", ".join(f"{ours} = __i.{theirs}" for theirs, ours in what) + ";")
                    else:
                        lines.append("    var " + ", ".join(f"{ours} = {ref}.{theirs}" for theirs, ours in what) + ";")
            lines.append("\n".join(("    " + ln) if ln.strip() else "" for ln in m.body.split("\n")))
            ret = [k if k == v else f"{json.dumps(k)}: {v}" for k, v in m.exports.items()]      # a name exported as itself: the shorthand
            for target, specs in m.reexports:
                ret += [f"{json.dumps(exported)}: {self.ref(target)}.{theirs}" for theirs, exported in specs]
            obj = "{ " + ", ".join(ret) + " }"
            if m.stars:
                obj = "Object.assign({}, " + ", ".join(self.star(s) for s in m.stars) + ", " + obj + ")"
            lines.append(f"    return {obj};")
            lines.append("  })();")
            parts.append("\n".join(lines))
        entry_rel = self.modules[str(self.entry)].rel
        helper = ("  function __star(name) {   /* export * from another library's entry: its names, not its own library/version/install */\n"
                  "    var o = {}, a = __lib(name);\n"
                  "    Object.keys(a).forEach(function (k) { if (k !== 'library' && k !== 'version' && k !== 'install') { o[k] = a[k]; } });\n"
                  "    return o;\n"
                  "  }\n") if any("__star(" in p for p in parts) else ""
        version = manifest().get("elements") or own_manifest()["elements"]       # a host's manifest may name no version: this project's
        # under Node, each required bundle by its path from this library's folder (a host's library reaches this project's beside it)
        node_paths = {r: os.path.relpath(known()[r][0] / bundle_name(r), self.root).replace(os.sep, "/") for r in self.requires}
        if self.part:
            return self.render_part(parts, entry_rel, version, node_paths, helper)
        return (header() +
                f"/* {self.name} {version}: Drishti Elements. GENERATED by tools/elements/build.py from {self.name}/src/ (edit the modules, then\n"
                f"   run the build; a static test refuses a stale bundle). A classic script: it registers the library as\n"
                f"   window.Drishti.elements.{short(self.name).replace('-', '_')} (and .libs[{json.dumps(self.name)}]); under Node it is the CommonJS module of the same API. */\n"
                "(function (root, factory) {\n"
                "  'use strict';\n"
                "  var D = root.Drishti = root.Drishti || {}, E = D.elements = D.elements || {}, libs = E.libs = E.libs || {};\n"
                "  var cs = typeof document !== 'undefined' && document.currentScript;\n"
                "  if (!E.base && cs && cs.src) { E.base = cs.src.replace(/[^/]*\\/[^/]*(\\?.*)?$/, ''); }   /* .../elements/ */\n"
                f"  var needs = {json.dumps(node_paths)};\n"
                "  var lib = function (name) {\n"
                "    if (libs[name]) { return libs[name]; }\n"
                "    if (typeof module === 'object' && module && typeof require === 'function' && needs[name]) { return require(needs[name]); }\n"
                f"    throw new Error({json.dumps(self.name)} + ' needs ' + name + ': load it first (Drishti.elements.load)');\n"
                "  };\n"
                f"  if (libs[{json.dumps(self.name)}]) {{ if (typeof module === 'object' && module) {{ module.exports = libs[{json.dumps(self.name)}]; }} return; }}\n"
                "  var api = factory(lib);\n"
                f"  libs[{json.dumps(self.name)}] = api; E[{json.dumps(short(self.name).replace('-', '_'))}] = api;\n"
                "  if (typeof module === 'object' && module && module.exports) { module.exports = api; }\n"
                + ("" if self.spec.get("autoInstall") is False else "  if (api.install) { api.install(root); }\n") +
                "})(typeof window !== 'undefined' ? window : globalThis, function (__lib) {\n"
                "  'use strict';\n"
                "  var __m = {};\n"
                + helper + "\n".join(parts) + "\n"
                f"  return Object.freeze(Object.assign({{ library: {json.dumps(self.name)}, version: {json.dumps(version)} }}, __m[{json.dumps(entry_rel)}]));\n"
                "});\n")


def _part_render(self, parts: list[str], entry_rel: str, version: str, node_paths: dict, helper: str = "") -> str:
    spec = self.spec["parts"][self.part]
    node_paths = dict(node_paths)
    node_paths[self.name] = "./" + bundle_name(self.name)
    key = f"{self.name}:{self.part}"
    prologue = ""
    if spec.get("worker"):
        scripts = [node_paths[r] for r in self.requires] + [bundle_name(self.name)]
        # importScripts resolves against the worker's ENTRY script, so when another worker imports this part the relative paths break:
        # resolve them from this file's own address (the importer may set self.DRISHTI_ELEMENTS_BASE = the folder of this file; else
        # the address is read from the stack; else the entry's, as before).
        prologue = ("if (typeof importScripts === 'function' && typeof document === 'undefined') {\n"
                    "  (function () {\n"
                    "    var here = self.DRISHTI_ELEMENTS_BASE, m;   /* the importer's base: the folder of this file */\n"
                    "    if (!here && (m = /((?:https?|file|blob):[^\\s)]*\\/)" + spec["file"].replace(".", "\\.") + "/.exec(new Error().stack || ''))) { here = m[1]; }\n"
                    "    var at = function (p) { return here ? new URL(p, here.charAt(here.length - 1) === '/' ? here : here + '/').href : p; };\n"
                    f"    importScripts.apply(null, [{', '.join(json.dumps(x) for x in scripts)}].map(at));   /* from this file's own address */\n"
                    "  })();\n"
                    "}\n")
    return (header() +
            f"/* {key} {version}: Drishti Elements, a part of {self.name}. GENERATED by tools/elements/build.py from {self.name}/{spec['entry']} (edit\n"
            f"   the modules, then run the build; a static test refuses a stale file). A classic script: it registers as\n"
            f"   window.Drishti.elements.{short(self.name).replace('-', '_')}_{self.part} (and .libs[{json.dumps(key)}]) and reaches {self.name} through its bundle. */\n"
            + prologue +
            "(function (root, factory) {\n"
            "  'use strict';\n"
            "  var D = root.Drishti = root.Drishti || {}, E = D.elements = D.elements || {}, libs = E.libs = E.libs || {};\n"
            f"  var needs = {json.dumps(node_paths)};\n"
            "  var lib = function (name) {\n"
            "    if (libs[name]) { return libs[name]; }\n"
            "    if (typeof module === 'object' && module && typeof require === 'function' && needs[name]) { return require(needs[name]); }\n"
            f"    throw new Error({json.dumps(key)} + ' needs ' + name + ': load it first (Drishti.elements.load)');\n"
            "  };\n"
            "  var api = factory(lib);\n"
            f"  libs[{json.dumps(key)}] = api; E[{json.dumps(short(self.name).replace('-', '_') + '_' + self.part)}] = api;\n"
            "  if (typeof module === 'object' && module && module.exports) { module.exports = api; }\n"
            "})(typeof window !== 'undefined' ? window : globalThis, function (__lib) {\n"
            "  'use strict';\n"
            "  var __m = {};\n"
            + helper + "\n".join(parts) + "\n"
            f"  return Object.freeze(Object.assign({{ library: {json.dumps(key)}, version: {json.dumps(version)} }}, __m[{json.dumps(entry_rel)}]));\n"
            "});\n")


Library.render_part = _part_render


def part_files(name: str, spec: dict) -> dict[str, str]:
    """A library's parts: part name -> the file written beside its bundle."""
    return {k: v["file"] for k, v in (spec.get("parts") or {}).items()}


# -- legacy packs (3.7.0): an old name is one file holding the fine libraries that replaced it ------------------------------------------
def strip_header(text: str) -> str:
    h = header()
    return text[len(h):] if text.startswith(h) else text


def closure(names: list[str], specs: dict) -> list[str]:
    """The libraries named and everything they require, deepest first, each once."""
    out: list[str] = []

    def visit(n: str, trail: list[str]) -> None:
        if n in trail:
            raise BuildError("libraries require each other: " + " -> ".join(trail + [n]))
        if n not in specs:
            raise BuildError(f"{trail[-1] if trail else 'a pack'} needs {n}, which the manifest does not list")
        for r in specs[n].get("requires") or []:
            visit(r, trail + [n])
        if n not in out:
            out.append(n)

    for n in names:
        visit(n, [])
    return out


def legacy_entry_text(name: str, spec: dict) -> str:
    """The entry module of a legacy name: a real ES module that re-exports the fine libraries' entries (never edited by hand), and an ``install``
    that runs theirs (each old bundle had one; the members installed themselves as they loaded, and what they define they define once)."""
    lines, spaces = [], []
    for i, member in enumerate(spec["legacy"]):
        mspec = known()[member][1]
        lines.append(f"export * from '../../{member}/{mspec['entry']}';")
        spaces.append(f"import * as m{i} from '../../{member}/{mspec['entry']}';")
    ns = ", ".join(f"m{i}" for i in range(len(spec["legacy"])))
    return (gen_header(f"{name}: the old name, as a module", "the `legacy` list of its manifest")
            + "/* A page that still names this library gets the names of the libraries that replaced it, from one file (the pack). */\n" + "\n".join(lines) + "\n"
            + "\n".join(spaces) + "\n\n/**\n * Starts the libraries this old name holds (the pack calls it when it loads; each was started as it loaded, and defines what it defines once).\n"
            " * @param {Window} root\n * @returns {void}\n */\n"
            f"export function install(root) {{ [{ns}].forEach((m) => {{ if (m.install) {{ m.install(root); }} }}); }}\n")


def legacy_sheets_text(target: str, spec: dict) -> str:
    """An old name's style sheet: the fine sheets it was cut into, in the order they were cut, the licence header of the first only."""
    parts = [(ROOT / s).read_text(encoding="utf-8") for s in spec["legacySheets"][target]]
    h = header()
    return parts[0] + "".join(x[len(h):] if x.startswith(h) else x for x in parts[1:])


def check_pack(name: str, spec: dict, specs: dict) -> list[str]:
    """The members of a pack in the order they run; refuses what cannot be one file: a member that is itself a pack, a member's requirement
    that is neither a member nor required by the pack's own name (the loader would not have it on the page first)."""
    members = list(spec["legacy"])
    for mem in members:
        if mem not in specs:
            raise BuildError(f"{name}: its pack holds {mem}, which the manifest does not list")
        if specs[mem].get("legacy"):
            raise BuildError(f"{name}: its pack holds {mem}, which is itself a pack")
    outside = set(spec.get("requires") or []) - set(members)
    order = [m for m in closure(members, specs) if m in members]
    for mem in members:
        for r in specs[mem].get("requires") or []:
            if r not in members and r not in outside:
                raise BuildError(f"{name}: its pack holds {mem}, which requires {r}: name {r} in {name}'s requires, or hold it in the pack")
    return order


FACTORY_OPEN = "})(typeof window !== 'undefined' ? window : globalThis, function (__lib) {\n"
PACK_REGISTRY = (
    "  var D = root.Drishti = root.Drishti || {}, E = D.elements = D.elements || {}, libs = E.libs = E.libs || {};\n")
PACK_BASE = (
    "  var cs = typeof document !== 'undefined' && document.currentScript;\n"
    "  if (!E.base && cs && cs.src) { E.base = cs.src.replace(/[^/]*\\/[^/]*(\\?.*)?$/, ''); }   /* .../elements/ */\n")
def pack_member_fn(top: bool, quiet: bool = False) -> str:
    """The ``member`` function of a pack's (or an alias file's) prologue; ``top`` only in a pack (the old name is the file's module under Node); ``quiet`` only
    where a member says ``autoInstall: false`` (its ``install`` is the page's to call, as it was when it was a part)."""
    return ("  function member(name, glob, needs, factory" + (", top" if top else "") + (", quiet" if quiet else "") + ") {\n"
            "    if (libs[name]) { " + ("if (top && typeof module === 'object' && module) { module.exports = libs[name]; } " if top else "") + "return; }\n"
            "    var api = factory(function (n) {\n"
            "      if (libs[n]) { return libs[n]; }\n"
            "      if (typeof module === 'object' && module && typeof require === 'function' && needs[n]) { return require(needs[n]); }\n"
            "      throw new Error(name + ' needs ' + n + ': load it first');\n"
            "    });\n"
            "    libs[name] = api; E[glob] = api;\n"
            + ("    if (top && typeof module === 'object' && module && module.exports) { module.exports = api; }\n" if top else "") +
            "    if (" + ("!quiet && " if quiet else "") + "api.install) { api.install(root); }\n"
            "  }\n")


PACK_PROLOGUE = ("(function (root) {\n  'use strict';\n" + PACK_REGISTRY + PACK_BASE + pack_member_fn(True))
PACK_EPILOGUE = "})(typeof window !== 'undefined' ? window : globalThis);\n"


def pack_member(name: str, text: str, top: bool = False, quiet: bool = False, with_top: bool = False) -> str:
    """A pack's library without its own wrapper (the pack's prologue does the registering once): its factory, called as ``member(...)``. ``quiet``: its
    ``install`` is not run as it loads (``autoInstall: false``); ``with_top``: the file's ``member`` takes the ``top`` argument (a pack's does, an alias's does not)."""
    body = text[text.index(FACTORY_OPEN) + len(FACTORY_OPEN):].replace("  'use strict';\n", "", 1)     # the pack's own scope is strict already
    needs = re.search(r"^  var needs = (\{.*\});$", text, re.M).group(1)
    tail = "  }, true);\n" if top else (("  }, false, true);\n" if with_top else "  }, true);\n") if quiet else "  });\n")
    return f"  member({json.dumps(name)}, {json.dumps(short(name).replace('-', '_'))}, {needs}, function (__lib) {{\n" + body[:-len("});\n")] + tail


def render_pack(name: str, spec: dict, specs: dict) -> str:
    """A legacy library's file: each fine library (it registers as itself, through the pack's one prologue), then the old name's stub (it registers the union)."""
    members = check_pack(name, spec, specs)
    quiet = any(specs[m].get("autoInstall") is False for m in members)
    texts = [pack_member(m, strip_header(Library(m, specs[m], specs).render()), quiet=specs[m].get("autoInstall") is False, with_top=True) for m in members]
    own = pack_member(name, strip_header(Library(name, spec, specs).render()), True)
    version = manifest().get("elements") or own_manifest()["elements"]
    return (header() + f"/* {name} {version}: Drishti Elements. PACK: the old name is this one file: {', '.join(members)}, then the old name's own registration. A library whose\n"
            "   name is registered already keeps the first registration, so a page may mix old and new names. GENERATED by tools/elements/build.py. */\n"
            + PACK_PROLOGUE.replace(pack_member_fn(True), pack_member_fn(True, quiet)) + "".join(texts) + own + PACK_EPILOGUE)


def render_part_alias(name: str, spec: dict, part: str, specs: dict) -> str:
    """A part that became libraries: the libraries of its alias (those the page has not got from its library already), then the old key (the union of their APIs, the first of a name winning: a part keeps its `install`)."""
    p = spec["parts"][part]
    own = set(closure([name] + list(spec.get("legacy") or []), specs))
    need = [n for n in closure(list(p["alias"]), specs) if n not in own]
    quiet = any(specs[n].get("autoInstall") is False for n in need)
    texts = [pack_member(n, strip_header(Library(n, specs[n], specs).render()), quiet=specs[n].get("autoInstall") is False) for n in need]
    version = manifest().get("elements") or own_manifest()["elements"]
    key = f"{name}:{part}"
    glob = short(name).replace("-", "_") + "_" + part
    return (header() + f"/* ALIAS {key} {version}: the part became {', '.join(p['alias'])}; the old key (libs[{json.dumps(key)}], Drishti.elements.{glob}) is the union of their APIs. GENERATED by tools/elements/build.py. */\n"
            "(function (root) {\n"
            "  'use strict';\n"
            + PACK_REGISTRY + (pack_member_fn(False, quiet) + "".join(texts) if texts else "") +
            f"  var key = {json.dumps(key)};\n"
            "  if (!libs[key]) {\n"
            f"    var api = {{ library: key, version: {json.dumps(version)} }};\n"
            f"    {json.dumps(list(p['alias']))}.forEach(function (n) {{\n"
            "      var a = libs[n];\n"
            "      Object.keys(a).forEach(function (k) { if (k !== 'library' && k !== 'version') { api[k] = api[k] || a[k]; } });\n"
            "    });\n"
            f"    libs[key] = E[{json.dumps(glob)}] = Object.freeze(api);\n"
            "  }\n"
            "  if (typeof module === 'object' && module && module.exports) { module.exports = libs[key]; }\n"
            + PACK_EPILOGUE)


# -- the generated modules of drishti-core -------------------------------------------------------------------------------------------
def gen_header(what: str, source: str) -> str:
    return header() + f"/* {what}. GENERATED by tools/elements/build.py from {source}: do not edit (a static test refuses a stale copy). */\n"


def gen_manifest(m: dict) -> str:
    libs = {}
    for name, spec in m["libraries"].items():
        row = {"bundle": name + "/" + bundle_name(name),
               "entry": name + "/" + spec["entry"], "global": short(name).replace("-", "_"),
               "requires": list(spec.get("requires") or []), "css": list(spec.get("css") or []),
               "scripts": list(spec.get("scripts") or []), "module": str(spec.get("module") or "core")}
        # no `uses`: a build-time fact (each library's manifest and the index keep it for the guard, the pack and the docs); no code reads it at run time
        for k in ("needs", "legacy"):                         # present only where a library says something (the ten of 3.6.0 say nothing)
            if spec.get(k):
                row[k] = list(spec[k])
        if spec.get("provides"):
            row["provides"] = {pt: list(ns) for pt, ns in spec["provides"].items()}
        if spec.get("parts"):
            row["parts"] = {k: {"file": name + "/" + v["file"], "css": list(v.get("css") or [])} for k, v in spec["parts"].items()}
            for k, v in spec["parts"].items():
                if v.get("alias"):
                    row["parts"][k]["alias"] = list(v["alias"])
        # (no title: the title is for people and lives in the index file; 50 libraries' titles would cost the core 20 KB)
        # the runtime table is read by machines and every library adds a row to the core: a row says only what differs from the defaults that
        # LIBRARY_DEFAULTS (below) derives from the name, and the table the code sees is the full one
        for k, v in LIBRARY_DEFAULTS(name).items():
            if row.get(k) == v:
                del row[k]
        # a library's own style sheets are written relative to its folder ('./<file>'); expand puts 'elements/<library>/' back (parts too)
        own = "elements/" + name + "/"
        rel = lambda cs: ["." + c[len(own) - 1:] if c.startswith(own) else c for c in cs]   # noqa: E731
        if row.get("css"):
            row["css"] = rel(row["css"])
        for part in (row.get("parts") or {}).values():
            part["css"] = rel(part["css"])
        libs[name] = row
    rows = ",\n".join(f"    {json.dumps(n)}: {json.dumps(v, ensure_ascii=False)}" for n, v in libs.items())
    body = '{\n  "elements": ' + json.dumps(m["elements"]) + ',\n  "libraries": {\n' + rows + "\n  }\n}"
    return (gen_header("The Elements manifest: every library, its files and what it requires (and the one version of Elements)", "elements/drishti_elements.json")
            + "\n/** The libraries of Drishti Elements by name (all at the one Elements version, `elements`): bundle and entry (relative to the elements folder), global name, the\n"
            " *  libraries each requires, the style sheets and the vendored engine's scripts (both relative to the static root) it needs, and the\n"
            " *  module it ships with (core: every installation; a domain module's library is loaded only where that module is on for the person).\n"
            " *  A library's parts (files beside its bundle, loaded by loadPart) are named with their file and style sheets.\n"
            " *  @type {{elements: string, libraries: Object<string, {bundle: string, entry: string, global: string, requires: string[], css: string[], scripts: string[], module: string, parts: Object<string, {file: string, css: string[]}>}>}} */\n"
            f"export const MANIFEST = Object.freeze(expand({body}));\n\n"
            "/* A row names only what differs from the defaults of its name (bundle, entry, global, no requirements, sheets or scripts, module core); a\n"
            "   sheet of the library's own folder is written './<file>'. */\n"
            "function expand(t) {\n"
            "  Object.keys(t.libraries).forEach((n) => {\n"
            "    const g = n.slice(8).replace(/-/g, '_'), own = (cs) => cs.map((c) => (c[0] === '.' ? 'elements/' + n + c.slice(1) : c));\n"
            "    const l = t.libraries[n] = Object.assign({ bundle: n + '/drishti_' + g + '.js', entry: n + '/src/drishti_index.js', global: g, requires: [], css: [], scripts: [], module: 'core' }, t.libraries[n]);\n"
            "    l.css = own(l.css);\n"
            "    Object.keys(l.parts || {}).forEach((k) => { l.parts[k].css = own(l.parts[k].css || []); });\n"
            "  });\n"
            "  return t;\n"
            "}\n")


def LIBRARY_DEFAULTS(name: str) -> dict:
    """What a row of the runtime table need not say: the values the table's ``expand`` derives from the library's name."""
    return {"bundle": name + "/" + bundle_name(name), "entry": name + "/src/drishti_index.js", "global": short(name).replace("-", "_"),
            "requires": [], "css": [], "scripts": [], "module": "core"}


def gen_world_regions() -> str:
    import yaml                                          # only the generators that read a yaml file need it: a host build runs without PyYAML
    raw = yaml.safe_load(WORLD_REGIONS_YAML.read_text(encoding="utf-8"))
    subs = {k: {"name": v["name"], "continent": v["continent"], "countries": list(v["countries"])} for k, v in raw["subregions"].items()}
    by_country = {c: k for k, v in subs.items() for c in v["countries"]}
    body = json.dumps({"continents": raw["continents"], "subregions": subs, "byCountry": by_country}, indent=2, ensure_ascii=False)
    return (gen_header("The world's regions: continents, sub-regions and the countries in each", "data/world-regions.yaml")
            + "\n/** The one grouping of countries (ISO alpha-3) into sub-regions and continents, from Natural Earth (public domain): codes CT-<ABC> and SR-<NAME>.\n"
            " *  @type {{continents: Object<string, string>, subregions: Object<string, {name: string, continent: string, countries: string[]}>, byCountry: Object<string, string>}} */\n"
            f"export const WORLD_REGIONS = Object.freeze({body});\n")


def gen_formats() -> str:
    import yaml
    raw = yaml.safe_load(FORMATS_YAML.read_text(encoding="utf-8"))["formats"]
    table = {}
    for name in sorted(raw):
        f = raw[name] or {}
        table[name] = {"type": f.get("type", "number"), "decimals": int(f.get("decimals", 0)), "grouping": bool(f.get("grouping", True)),
                       "sign": f.get("sign", "auto"), "scale": float(f.get("scale", 1)), "suffix": f.get("suffix"), "pattern": f.get("pattern")}
        if f.get("maxDecimals") is not None:
            table[name]["maxDecimals"] = int(f["maxDecimals"])  # language level 1.7: up to this many decimals, none trailing below decimals
        if f.get("scaleUpTo") is not None:
            table[name]["scaleUpTo"] = float(f["scaleUpTo"])    # language level 1.7: scale only a figure of at most this size
        if f.get("since"):
            table[name]["since"] = str(f["since"])              # the Rachana language level that brought the name (a painter draws it from any view)
    body = json.dumps(table, indent=2, ensure_ascii=False)
    return (gen_header("The server's named formats (fmt: amount0, pct2, compact, dmy, ...)", "data/formats.yaml")
            + "\n/** The bundled named formats, exactly as the server reads them (Formats.java): a pack's or a site's formats are added at run\n"
            " *  time with defineFormats().\n"
            " *  @type {Object<string, {type: string, decimals: number, grouping: boolean, sign: string, scale: number, suffix: ?string, pattern: ?string, maxDecimals: (number|undefined), scaleUpTo: (number|undefined), since: (string|undefined)}>} */\n"
            f"export const SERVER_FORMATS = Object.freeze({body});\n")


THEME_BLOCK = re.compile(r"((?::root(?:\[data-theme=\"[\w-]+\"\])?\s*,?\s*)+)\{([^}]*)\}", re.S)


THEME_MARK = re.compile(r'/\*\s*@theme\s+([\w-]+)\s+"([^"]+)"\s+(\d+)\s*\*/')


def gen_theme_list() -> str:
    """The ONE list of theme names (themes.json, beside the generated table): id, label and light|dark of every theme, in menu order,
    from the ``@theme <id> "<label>" <position>`` line before each block of the token sheet. Every host (the console's menu and
    allow-list, the server, the GenUI sample, the tests) reads this list; none writes its own."""
    raw = TOKENS_CSS.read_text(encoding="utf-8")
    marks = {m.group(1): (m.group(2), int(m.group(3))) for m in THEME_MARK.finditer(raw)}
    table = json.loads(re.search(r"THEME_TABLE = Object\.freeze\((.*)\);\n", gen_themes(), re.S).group(1))
    missing = [t for t in table if t not in marks]
    if missing:
        raise BuildError(f"{TOKENS_CSS.name}: the theme block(s) {', '.join(missing)} have no `@theme <id> \"<label>\" <position>` line before them")
    positions = [marks[t][1] for t in table]
    if len(set(positions)) != len(positions):
        raise BuildError(f"{TOKENS_CSS.name}: two themes share a menu position")
    rows = sorted(table, key=lambda t: marks[t][1])
    body = {"about": "GENERATED by tools/elements/build.py from css/drishti_tokens.css (the @theme lines): do not edit. The one list of themes.",
            "default": next(iter(table)),
            "themes": [{"id": t, "label": marks[t][0], "scheme": "light" if table[t]["scheme"] == "light" else "dark"} for t in rows]}
    return json.dumps(body, indent=2, ensure_ascii=False) + "\n"


def gen_themes() -> str:
    css = re.sub(r"/\*.*?\*/", "", TOKENS_CSS.read_text(encoding="utf-8"), flags=re.S)
    themes: dict[str, dict] = {}
    order: list[str] = []
    for m in THEME_BLOCK.finditer(css):
        sel, decl = m.group(1), m.group(2)
        names = re.findall(r'data-theme="([\w-]+)"', sel)
        if not names:
            continue
        tokens, scheme = {}, None
        for d in decl.split(";"):
            if ":" not in d:
                continue
            k, v = (x.strip() for x in d.split(":", 1))
            if k.startswith("--d-"):
                tokens[k] = " ".join(v.split())
            elif k == "color-scheme":
                scheme = v
        for n in names:
            if n not in themes:
                themes[n] = {"scheme": None, "tokens": {}}
                order.append(n)
            themes[n]["tokens"].update(tokens)
            themes[n]["scheme"] = scheme or themes[n]["scheme"]
    base = dict(themes["terminal"]["tokens"])
    for n in order:                              # a theme names only what it changes; the rest is the default's (:root)
        themes[n]["tokens"] = {**base, **themes[n]["tokens"]}
        themes[n]["scheme"] = themes[n]["scheme"] or "dark"
    # compact, one theme a line: the table ships inside the kernel bundle, whose budget it must not eat
    body = "{\n" + ",\n".join(json.dumps(n) + ": " + json.dumps(themes[n], separators=(",", ":"), ensure_ascii=False) for n in order) + "\n}"
    return (gen_header("The themes and their colour tokens", "css/drishti_tokens.css, the one home of every colour")
            + "\n/** Every theme (data-theme on <html>): light or dark, and each --d-* token's value. The first is the default.\n"
            " *  @type {Object<string, {scheme: string, tokens: Object<string, string>}>} */\n"
            f"export const THEME_TABLE = Object.freeze({body});\n")


def gen_theme_boot() -> str:
    """The no-flash start of every page (``drishti_theme-boot.js``, a classic script a host includes in its <head>, before the stylesheet
    paints; no inline script, so a strict CSP allows it). It makes the one rule of drishti-kernel's chooseTheme before first paint: the
    person's preference the host put on <html> (data-user-theme), else the pick this browser kept, else the host's default
    (data-default-theme), else the sheet's default. It is the only other writer of data-theme besides setTheme; it is generated from the
    theme list, never edited."""
    table = json.loads(re.search(r"THEME_TABLE = Object\.freeze\((.*)\);\n", gen_themes(), re.S).group(1))
    schemes = {t: ("light" if v["scheme"] == "light" else "dark") for t, v in table.items()}
    return (gen_header("The theme at first paint", "css/drishti_tokens.css, the one home of every colour")
            + "(function () {\n  'use strict';\n"
            f"  var S = {json.dumps(schemes)}, D = {json.dumps(next(iter(table)))}, de = document.documentElement;\n"
            "  function ok(t) { return !!t && Object.prototype.hasOwnProperty.call(S, t); }\n"
            "  var t = de.getAttribute('data-user-theme');\n"
            "  if (!ok(t)) { try { t = localStorage.getItem('drishti.theme'); } catch (e) { t = null; } }\n"
            "  if (!ok(t)) { t = de.getAttribute('data-default-theme'); }\n"
            "  if (!ok(t)) { t = D; }\n"
            "  de.setAttribute('data-theme', t);\n"
            "  if (de.hasAttribute('data-bs-theme')) { de.setAttribute('data-bs-theme', S[t]); }\n"
            "})();\n")


def gen_views():
    """tools/views/gen.py: drishti-views-spec's compact ViewModel schema, from the pinned copy of drishti-rachana's specification."""
    import importlib.util
    path = HOME / "tools" / "views" / "gen.py"
    if not path.is_file():
        raise BuildError(f"{path} is not here: the release tree holds the built bundles only; build a host's libraries with --root and --manifest, "
                         "or build the Elements project itself from its repository")
    spec = importlib.util.spec_from_file_location("drishti_views_gen", path)
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


def outputs() -> dict[Path, str]:
    m = manifest()
    kernel, values = ELEMENTS / "drishti-kernel" / "src", ELEMENTS / "drishti-values" / "src"
    out: dict[Path, str] = {}
    if "drishti-kernel" in m["libraries"]:               # a host's own libraries have no generated modules: only this project's kernel, values and chart do
        out = {kernel / "drishti_manifest.js": gen_manifest(m), values / "drishti_formats-table.js": gen_formats(), kernel / "drishti_theme-table.js": gen_themes(),
               ELEMENTS / "drishti-kernel" / "drishti_themes.json": gen_theme_list(),
               ELEMENTS / "drishti-kernel" / "drishti_theme-boot.js": gen_theme_boot()}
        out[ELEMENTS / "drishti-maps" / "src" / "drishti_world-regions.js"] = gen_world_regions()
    if "drishti-views-spec" in m["libraries"] and ELEMENTS == OWN_ELEMENTS:
        views = gen_views()
        out[views.OUT] = views.render()
    if manifest_reader.library_files(ELEMENTS):          # the index is generated from the library manifests (a host's hand-written index is not)
        out[ELEMENTS / manifest_reader.INDEX_FILE] = manifest_reader.index_text(ELEMENTS, OWN_ELEMENTS)
    for name, spec in m["libraries"].items():
        if spec.get("legacy"):                           # an old name's entry module is generated from its pack list
            out[ELEMENTS / name / spec["entry"]] = legacy_entry_text(name, spec)
        for target in spec.get("legacySheets") or {}:    # an old sheet is the concatenation of the fine ones it was cut into (a pack's, or a library's whose rules moved)
            out[ROOT / target] = legacy_sheets_text(target, spec)
        out[ELEMENTS / name / bundle_name(name)] = None  # rendered after the generated modules are in place
    return out


def build(check: bool) -> int:
    planned = outputs()
    stale = []
    for p, text in planned.items():
        if text is None:
            continue
        if not p.is_file() or p.read_text(encoding="utf-8") != text:
            stale.append(p)
            if not check:
                p.parent.mkdir(parents=True, exist_ok=True)
                p.write_text(text, encoding="utf-8")
    m = manifest()
    for name, spec in m["libraries"].items():
        todo = [(ELEMENTS / name / bundle_name(name), None)] + [(ELEMENTS / name / f, k) for k, f in part_files(name, spec).items()]
        for p, part in todo:
            if spec.get("legacy") and not (ELEMENTS / name / spec["entry"]).is_file():
                stale.append(p)                     # check mode: the generated entry module is missing, so the pack cannot be rendered yet
                continue
            if spec.get("legacy") and part is None:
                text = render_pack(name, spec, m["libraries"])
            elif part and spec["parts"][part].get("alias"):
                text = render_part_alias(name, spec, part, m["libraries"])
            else:
                text = Library(name, spec, m["libraries"], part).render()
            if not p.is_file() or p.read_text(encoding="utf-8") != text:
                stale.append(p)
                if not check:
                    p.write_text(text, encoding="utf-8")
    for p in stale:
        print(("stale: " if check else "wrote: ") + str(p.relative_to(ROOT)))
    if check and stale:
        print("elements: run python3 tools/elements/build.py", file=sys.stderr)
        return 1
    return 0


# -- the minified bundles -------------------------------------------------------------------------------------------------------------
VENDORED_TERSER = HOME / "tools" / "vendor" / "terser"
MINIFY_DRIVER = Path(__file__).resolve().parent / "minify.cjs"
# what minify.cjs passes to the vendored terser, as the options of a terser command (the DRISHTI_TERSER override)
TERSER_OPTIONS = ("--compress", "--mangle", "--keep-classnames", "--keep-fnames", "--ecma", "2020", "--comments", "/PROPRIETARY/")
_minified: dict[str, tuple[bytes, bytes]] = {}


def override() -> str | None:
    """The terser command named by ``DRISHTI_TERSER``, or None: a build made with one is not reproducible."""
    return os.environ.get("DRISHTI_TERSER") or None


def terser_version() -> str:
    """The version of the minifier in use, marked when it is not the vendored one."""
    if not override():
        return json.loads((VENDORED_TERSER / "package.json").read_text(encoding="utf-8"))["version"]
    try:
        said = subprocess.run([override(), "--version"], capture_output=True, text=True, check=True).stdout.split()[-1]
    except (OSError, subprocess.CalledProcessError, IndexError) as e:
        raise BuildError(f"DRISHTI_TERSER ({override()}) is not a terser that runs: {e}") from e
    return said + " (DRISHTI_TERSER: not reproducible)"


def min_name(name: str) -> str:
    return name[:-len(".js")] + ".min.js"


def minify(path: Path) -> tuple[bytes, bytes]:
    """One classic script minified: (the ``.min.js`` bytes, its source map). The map names the readable file beside it and holds no copy of it."""
    text = path.read_bytes()
    key = hashlib.sha256((override() or "").encode() + b"\0" + path.name.encode() + b"\0" + text).hexdigest()
    if key not in _minified:
        out = min_name(path.name)
        if override():
            command = [override(), path.name, *TERSER_OPTIONS, "--source-map", f"url='{out}.map'", "--output", out]
        else:
            node = shutil.which("node")
            if not node:
                raise BuildError("the minifier needs Node, and there is no node on PATH")
            if not (VENDORED_TERSER / "terser.cjs").is_file():
                raise BuildError(f"the vendored minifier is missing: {VENDORED_TERSER}")
            command = [node, str(MINIFY_DRIVER), str(VENDORED_TERSER), path.name]
        with tempfile.TemporaryDirectory() as work:
            (Path(work) / path.name).write_bytes(text)
            try:
                r = subprocess.run(command, cwd=work, capture_output=True, text=True)
            except OSError as e:
                raise BuildError(f"the minifier {command[0]} does not run: {e}") from e
            if r.returncode:
                raise BuildError(f"terser could not minify {path.name}: {r.stderr.strip()[:600]}")
            _minified[key] = ((Path(work) / out).read_bytes(), (Path(work) / (out + ".map")).read_bytes())
    return _minified[key]


def minified_sources(lib: str, spec: dict, folder: Path) -> list[Path]:
    """The files of a library that have a minified form: its bundle and its parts (a part that is a worker or became a library has none)."""
    parts = [p["file"] for p in (spec.get("parts") or {}).values() if not p.get("worker") and not p.get("alias")]
    return [folder / f for f in [bundle_name(lib), *parts]]


def minify_all(paths: list[Path]) -> dict[Path, tuple[bytes, bytes]]:
    with ThreadPoolExecutor(max_workers=min(8, os.cpu_count() or 1)) as pool:
        return dict(zip(paths, pool.map(minify, paths)))


def write_minified() -> int:
    if override():
        print(f"elements: minifying with DRISHTI_TERSER ({override()}): these bytes are not reproducible", file=sys.stderr)
    paths = [f for lib, spec in manifest()["libraries"].items() for f in minified_sources(lib, spec, ELEMENTS / lib)]
    for f, (code, source_map) in minify_all(paths).items():
        f.with_name(min_name(f.name)).write_bytes(code)
        f.with_name(min_name(f.name) + ".map").write_bytes(source_map)
    print(f"elements: {len(paths)} minified files written")
    return 0


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    ap.add_argument("--root", help="the root the build reads from (default: this project's root)")
    ap.add_argument("--elements", help="this project's own elements/ folder, for the libraries a host's libraries require")
    ap.add_argument("--manifest", help="the manifest of the libraries to build (default: elements/drishti_elements.json under --root)")
    ap.add_argument("--header", help="the licence header file (default: config/license-header.txt under --root)")
    ap.add_argument("--check", action="store_true", help="exit 1 when a bundle or a generated module is out of date; write nothing")
    ap.add_argument("--minify", action="store_true", help="after the build, write drishti_<name>.min.js and its source map beside each bundle and part")
    a = ap.parse_args(argv)
    if a.check and a.minify:
        ap.error("--check writes nothing, so it does not take --minify")
    global ROOT, ELEMENTS, OWN_ELEMENTS, MANIFEST, HEADER_FILE
    if a.root:
        ROOT = Path(a.root).resolve()
    if a.elements:
        OWN_ELEMENTS = Path(a.elements).resolve()
    if a.manifest:
        MANIFEST = Path(a.manifest).resolve()
        ELEMENTS = MANIFEST.parent
    elif a.root:
        ELEMENTS = ROOT / "elements"
        MANIFEST = ELEMENTS / "drishti_elements.json"
    if a.header:
        HEADER_FILE = Path(a.header).resolve()
    elif a.root:
        HEADER_FILE = ROOT / "config" / "license-header.txt"
    try:
        code = build(a.check)
        return write_minified() if a.minify and code == 0 else code
    except BuildError as e:
        print(f"elements: {e}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
