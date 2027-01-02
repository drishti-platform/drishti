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

"""The one reader of the Elements manifests (3.7.0, package M01).

Each library owns ``elements/<library>/drishti_library.json`` (its entry, requirements, sheets, parts and BUDGET). The train's own header,
the one Elements version and the ``about`` text, is ``elements/drishti_train.json``. ``elements/drishti_elements.json`` is the INDEX: GENERATED
from those files (``python3 tools/elements/build.py``), never edited by hand (the build's stale check refuses a hand edit), so two lanes never
edit one file. The build, the distribution, the pack, the type declarations, the docs and the runtime manifest all read through ``load``;
the budget test reads ``budgets``.

A host's own libraries (``build.py --root DIR``) keep the same shape: ``DIR/elements/<library>/drishti_library.json`` each, no train file of their
own (the one Elements version is this project's: ``train_from``). A folder with no ``drishti_library.json`` (``--manifest FILE``) is read from that
hand-written index file as before."""
from __future__ import annotations

import json
from pathlib import Path

LIBRARY_FILE = "drishti_library.json"
TRAIN_FILE = "drishti_train.json"
INDEX_FILE = "drishti_elements.json"
#: Keys of a library manifest that belong to the manifest alone: the generated index (which the runtime and the release ship) never carries them.
MANIFEST_ONLY = ("name", "indexOrder", "budget", "since", "stability", "subpaths", "peers")   # subpaths, peers: read by the package file only
PART_MANIFEST_ONLY = ("budget",)
#: The stability tiers a library's manifest names one of (docs/POLICY.md says what each promises).
STABILITY = ("stable", "preview", "internal")


def library_files(elements: Path) -> list[Path]:
    return sorted(elements.glob("*/" + LIBRARY_FILE))


def raw_libraries(elements: Path) -> dict[str, dict]:
    """Every library manifest under ``elements`` as written, in index order (``indexOrder``, then name)."""
    libs = {}
    for f in library_files(elements):
        spec = json.loads(f.read_text(encoding="utf-8"))
        if spec.get("name") != f.parent.name:
            raise ValueError(f"{f}: name must be {f.parent.name!r}, not {spec.get('name')!r}")
        libs[spec["name"]] = spec
    return dict(sorted(libs.items(), key=lambda kv: (kv[1].get("indexOrder", 1_000_000), kv[0])))


def _index_spec(spec: dict) -> dict:
    out = {k: v for k, v in spec.items() if k not in MANIFEST_ONLY}
    if out.get("parts"):
        out["parts"] = {k: {a: b for a, b in p.items() if a not in PART_MANIFEST_ONLY} for k, p in out["parts"].items()}
    return out


def layers(libs: dict[str, dict]) -> dict[str, int]:
    """Each library's layer: 0 when it requires nothing, else one more than the highest layer it requires (an unknown or cyclic name counts 0). A
    library requires only lower layers by construction; the layer is read off the ``requires`` graph, never written by hand."""
    out: dict[str, int] = {}

    def depth(n: str, trail: tuple = ()) -> int:
        if n in out:
            return out[n]
        if n in trail or n not in libs:
            return 0
        ds = [depth(r, trail + (n,)) + 1 for r in libs[n].get("requires") or [] if r in libs]
        out[n] = max(ds, default=0)
        return out[n]

    for n in libs:
        depth(n)
    return out


def train_file(elements: Path, train_from: Path | None = None) -> Path:
    """The train file of a tree: its own, else (a host's libraries) the one of the Elements tree they are built against."""
    own = elements / TRAIN_FILE
    return own if own.is_file() or train_from is None else train_from / TRAIN_FILE


def generate(elements: Path, train_from: Path | None = None) -> dict:
    """The index, from the library manifests and the train file."""
    train = json.loads(train_file(elements, train_from).read_text(encoding="utf-8"))
    return {"elements": train["elements"], "about": train["about"],
            "libraries": {n: _index_spec(s) for n, s in raw_libraries(elements).items()}}


def index_text(elements: Path, train_from: Path | None = None) -> str:
    return json.dumps(generate(elements, train_from), indent=2, ensure_ascii=False) + "\n"


def load(elements: Path, index: Path | None = None, train_from: Path | None = None) -> dict:
    """The manifest of the libraries under ``elements``: generated from the library manifests when they exist (no file is read from the index),
    else the hand-written ``index`` (a host's own libraries)."""
    if library_files(elements) and train_file(elements, train_from).is_file():
        return generate(elements, train_from)
    return json.loads((index or elements / INDEX_FILE).read_text(encoding="utf-8"))


def budgets(elements: Path) -> dict:
    """Every budget the manifests state, in bytes: ``bundles`` {library: js}, ``sheets`` {sheet name: bytes} (a library's ``budget.css`` map of
    the shared sheets under css/), ``parts`` {"<library>/<file>": bytes} for each part's file and sheets; ``min`` {"<library>/<file>": bytes} the
    budget of each bundle's and part's minified form (``budget.min`` beside ``budget.js``)."""
    out = {"bundles": {}, "sheets": {}, "parts": {}, "min": {}}
    for n, s in raw_libraries(elements).items():
        b = s.get("budget") or {}
        if "js" in b:
            out["bundles"][n] = b["js"]
        if "min" in b:
            out["min"][f"{n}/drishti_{n.removeprefix('drishti-').replace('-', '_')}.js"] = b["min"]
        if isinstance(b.get("css"), dict):
            out["sheets"].update(b["css"])
        for p in (s.get("parts") or {}).values():
            pb = p.get("budget") or {}
            if "js" in pb:
                out["parts"][f"{n}/{p['file']}"] = pb["js"]
            if "min" in pb:
                out["min"][f"{n}/{p['file']}"] = pb["min"]
            if "css" in pb:
                (css,) = [c[len("elements/"):] for c in p.get("css") or []]
                out["parts"][css] = pb["css"]
    return out
