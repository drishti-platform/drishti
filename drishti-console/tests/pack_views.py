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

"""Every Sutra of every shipped pack bound on its own sample by a real server: the ViewModels the render parity suites draw
(test_render_parity_browser.py; docs/architecture/ARCHITECTURE.md section 30.8).

``drawable()`` lists, at collection, every pack Sutra that has a sample document (one test each). ``bind(server)`` asks a real server
for each one's ViewModel (POST /api/v1/studio/preview). The ``pack_views`` fixture (conftest.py) binds them once per test run for every
pytest worker (browser_harness.shared_once): the first worker that needs them starts a server, the others read its answer."""
from __future__ import annotations

import functools
import json
import os
import re
from pathlib import Path

from resolved import pack_dir, pack_dirs, repository

ROOT = Path(__file__).resolve().parents[2]


#: the modules the server of these tests loads (an application's distribution has fewer than the framework's folder holds; the packs of the
#: others cannot bind there): APP_TEST_SERVED_MODULES, comma-separated; unset, every module's packs
SERVED_ENV = "APP_TEST_SERVED_MODULES"


def served_modules() -> set[str] | None:
    names = {n.strip() for n in (os.environ.get(SERVED_ENV) or "").split(",") if n.strip()}
    return names or None


def _module_of(pack: str) -> str | None:
    found = repository().packs.find(pack)
    return found.module if found is not None else None


def pack_sutras() -> list[tuple[str, Path]]:
    served = served_modules()
    out = []
    for name, d in pack_dirs().items():
        if served is not None and _module_of(name) not in served:
            continue
        out += [(name, f) for f in sorted(d.glob("sutras/**/*.sutra.yaml"))]
    for f in sorted((ROOT / "docs" / "guides" / "examples").glob("*.sutra.yaml")):
        out.append(("examples", f))
    return out


_EQUALS = re.compile(r"\b([A-Z][A-Z0-9_]*)\s*==\s*'([^']*)'")


def _borrowed(pack: str, kind: str, text: str) -> tuple[str, dict] | None:
    """A pack that owns no sample of the kind (a source system's pack: Calypso, Murex, Endur) draws on the first row of the kind's sample, in
    its own module's other packs and then in the rest, that holds every ``FIELD == 'value'`` its Sutra's rule names (its SOURCE_SYSTEM,
    PRODUCT_TYPE); a Sutra naming none borrows nothing."""
    wanted = _EQUALS.findall(text)
    if not wanted:
        return None
    mine = _module_of(pack)
    others = sorted((n for n in pack_dirs() if n != pack), key=lambda n: (_module_of(n) != mine, n))
    for n in others:
        rows = pack_dir(n) / "samples" / f"{kind}.jsonl"
        if not rows.is_file():
            continue
        with rows.open(encoding="utf-8") as fh:
            for line in fh:
                if line.strip():
                    row = json.loads(line)
                    if all(str(row.get(k)) == v for k, v in wanted):
                        ident = next((str(v) for k, v in row.items() if k.endswith("_ID") and v), "SAMPLE")
                        return ident, row
    return None


def sample(pack: str, sutra: Path, kind: str, text: str) -> tuple[str, dict] | None:
    if pack == "examples":
        doc = sutra.with_name(sutra.name.replace(".sutra.yaml", ".json"))
        return ("SAMPLE", json.loads(doc.read_text(encoding="utf-8"))) if doc.exists() else None
    samples = pack_dir(pack) / "samples" / f"{kind}.jsonl"
    if not samples.exists():
        return _borrowed(pack, kind, text)
    m = re.search(r'"/v/[^/]+/([^"]+)"', text)
    want = m.group(1) if m else None
    first = None
    with samples.open(encoding="utf-8") as fh:
        for line in fh:
            if not line.strip():
                continue
            first = first or line
            if want and f'"{want}"' in line:
                return want, json.loads(line)
    return (want or "SAMPLE", json.loads(first)) if first else None


def _kind(text: str) -> str:
    import yaml
    y = yaml.load(text, Loader=getattr(yaml, "CSafeLoader", yaml.SafeLoader)) or {}
    kind = ((y.get("match") or {}).get("kind")) if isinstance(y.get("match"), dict) else None
    return kind or "trade"


@functools.lru_cache(maxsize=1)
def drawable() -> tuple[str, ...]:
    """Every pack Sutra (its path from the repository root) that has a sample to bind it on: one test per Sutra. Read at collection
    on every worker, so it depends on the files only."""
    out = []
    for pack, f in pack_sutras():
        text = f.read_text(encoding="utf-8")
        if sample(pack, f, _kind(text), text) is not None:
            out.append(str(f.relative_to(ROOT)))
    return tuple(out)


def test_id(rel: str) -> str:
    """A short test id: pack/sutra name (the pack is the folder after ``packs``: ``config/packs/<pack>`` or ``modules/<id>/packs/<pack>``)."""
    parts = Path(rel).parts
    pack = parts[parts.index("packs") + 1] if "packs" in parts[:-1] else "examples"
    return f"{pack}/{Path(rel).name.removesuffix('.sutra.yaml')}"


def every_pack() -> dict[str, str]:
    """The server's environment that turns every shipped pack on: the default list and the packs a module or the kernel leaves off by
    default (gleif, us-equities, funds: they read lakes built first), so each pack's own blocks are there when its Sutras are bound.
    The stock modules must be built (``python tools/drishti.py build modules``: their packages and modules/first-party.yaml): a server over
    unbuilt module folders loads no module, so no pack but the kernel's, and every Sutra of another pack is refused with DRS-2048 (no block)."""
    import testenv
    folders = {ROOT / "modules"} | {m.home.resolve().parent for m in repository().modules.values()}      # an application's checkout links the framework's module folders: the file is beside the real ones
    if not any((f / "first-party.yaml").is_file() for f in folders):
        testenv.missing("the stock modules are not built: python tools/drishti.py build modules")
    return {"DRISHTI_PACKS": ",".join(["default"] + sorted(pack_dirs()))}


def bind(server: str) -> dict:
    """{"views": {sutra path: ViewModel}, "skipped": [why]} for every pack Sutra with a sample document, from a real server."""
    import urllib.request
    got, skipped = {}, []
    for pack, f in pack_sutras():
        text = f.read_text(encoding="utf-8")
        kind = _kind(text)
        doc = sample(pack, f, kind, text)
        if not doc:
            skipped.append(str(f.relative_to(ROOT)))
            continue
        body = json.dumps({"yaml": text, "kind": kind, "id": doc[0], "document": doc[1]}).encode()
        req = urllib.request.Request(server + "/api/v1/studio/preview", data=body, headers={"Content-Type": "application/json"}, method="POST")
        try:
            with urllib.request.urlopen(req, timeout=60) as r:
                got[str(f.relative_to(ROOT))] = json.loads(r.read())
        except Exception as e:  # noqa: BLE001 - recorded: a Sutra the preview refuses is reported with the server's words, not drawn
            why = e.read().decode("utf-8", "replace")[:400] if hasattr(e, "read") else ""
            skipped.append(f"{f.relative_to(ROOT)}: {e} {why}")
    return {"views": got, "skipped": skipped}


def with_source_packs(packs: str) -> str:
    """A DRISHTI_PACKS list that names ``trading`` with the source-system packs beside it (Endur, Calypso, Murex, ...: the packs of the
    trading pack's own module, wherever the resolver finds it). Since the source-system modules, kind trade's routes and connectors are
    those packs' (one trade kind, a pack per trading system), so a stack that switches packs on by name and names only ``trading`` would
    serve no trade at all."""
    names = [p.strip() for p in packs.split(",") if p.strip()]
    if "trading" not in names:
        return packs
    home = pack_dir("trading").parent
    return ",".join(names + sorted(n for n, d in pack_dirs().items() if d.parent == home and n not in names))
