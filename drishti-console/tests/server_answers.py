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


"""The server's recorded installation answers for the console's unit tests (docs/architecture/THIN_CONSOLE_DESIGN.md 5.2, "Recorded
answers"): ``tests/answers/bootstrap-<distribution>.json``, written by the server's own code (ConsoleAnswersRecordTest, which fails when one
is stale). One direction only: the server makes them, the console reads them; nothing here works a rule out."""
from __future__ import annotations

import copy
import hashlib
import io
import json
import zipfile
from functools import lru_cache
from pathlib import Path

ANSWERS = Path(__file__).resolve().parent / "answers"


@lru_cache(maxsize=8)
def _recorded(name: str) -> str:
    return (ANSWERS / f"bootstrap-{name}.json").read_text(encoding="utf-8")


@lru_cache(maxsize=1)
def _admin_pages() -> tuple:
    return tuple(json.loads((ANSWERS / "admin-pages.json").read_text(encoding="utf-8"))["admin-pages"])


def admin_modules() -> dict:
    """``GET /api/v1/admin/modules`` (contract admin-modules/2) as the server's own test recorded it: 3 nodes, 10 modules (AdminModulesRecordTest)."""
    return json.loads((ANSWERS / "admin-modules.json").read_text(encoding="utf-8"))


def admin_pages() -> list[str]:
    """The Admin pages the server's person answer lists for an administrator (``admin-pages``; recorded by ConsoleAnswersRecordTest)."""
    return list(_admin_pages())


def bootstrap(name: str = "all", lenses=None) -> dict:
    """The installation's answer of distribution ``name`` (``all``, ``risk``, ``finance``). ``lenses``: the lenses the server
    offers (its ``drishti.lenses``), else the distribution's own; each with the arrangement the server read from its file."""
    doc = json.loads(_recorded(name))
    d = doc["distribution"]
    specs = d["lenses"]["specs"]
    offered = [str(x) for x in (lenses if lenses is not None else d["lenses"]["offered"])]
    d["lenses"] = {"default": d["lenses"].get("default") if d["lenses"].get("default") in offered else "",
                   "offered": offered, "specs": {n: specs[n] for n in offered if n in specs}}
    doc["digest"] = hashlib.sha256(json.dumps(doc, sort_keys=True).encode()).hexdigest()[:16]
    return doc


def follow(app, about: dict) -> bool:
    """What the console does when its server answers: learn ``about`` (engines, modules, brand), then follow the installation answer of
    the distribution ``about`` names, offering the lenses ``about`` lists. True when anything changed."""
    eds = app.state.editions
    name = str(((about or {}).get("edition") or {}).get("name") or "")
    short = name[len("drishti."):] if name.startswith("drishti.") else "all"     # only a distribution says what exists; a lens's name is none
    changed = eds.learn(about)
    try:                                                  # asked of _recorded: an application's tests replace it with one that also reads their own recordings
        _recorded(short)
    except OSError:
        short = "all"
    doc = bootstrap(short, (about or {}).get("lenses") or [])
    return eds.follow(doc) or changed


def with_modules(doc: dict, keep) -> dict:
    """The answer with only the modules ``keep(id)`` holds (a module not installed on the server is not in its answer, nor are its packs'
    command words)."""
    out = copy.deepcopy(doc)
    out["modules"] = [m for m in out["modules"] if keep(m["id"])]
    out["commands"] = {w: c for w, c in (out.get("commands") or {}).items() if not c.get("module") or keep(c["module"])}
    out["digest"] = hashlib.sha256(json.dumps(out, sort_keys=True).encode()).hexdigest()[:16]
    return out


def module_zip(folder: Path) -> bytes:
    """A module's console part as the server hands it over (``/public/modules/console/<id>/<version>``): module.yaml, console/,
    elements/, docs/ and guides/ of its folder (ModulePublicController.consolePart)."""
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w") as z:
        for part in ("module.yaml", "console", "elements", "docs", "guides", "examples"):
            p = folder / part
            files = [p] if p.is_file() else sorted(f for f in p.rglob("*") if f.is_file()) if p.is_dir() else []
            for f in files:
                z.write(f, f.relative_to(folder).as_posix())
    return buf.getvalue()


@lru_cache(maxsize=1)
def _shipped() -> dict:
    """The product's own content modules shipped as folders with a console part and no code (``modules/<id>/module.yaml`` without a
    ``java:`` block, with ``console/plugin.yaml``): id -> (folder, version, title), as the server's module list (ModulePublicController) reads them."""
    import yaml

    out = {}
    import resolved                                         # the Java resolver says where every module is (tools/resolved.py)

    for f in sorted(m.home / "module.yaml" for m in resolved.repository().modules.values()):
        manifest = yaml.safe_load(f.read_text(encoding="utf-8")) or {}
        if manifest.get("java") is not None or not (f.parent / "console" / "plugin.yaml").is_file():
            continue
        mid = str(manifest.get("id") or f.parent.name)
        out[mid] = (f.parent, str(manifest.get("version") or "0"), str(manifest.get("title") or mid))
    return out


def shipped_listing(loaded) -> dict:
    """``GET /public/modules/console`` of a server with no module deployed: the shipped folder modules it loaded (``loaded``: the modules its
    about answer lists; None, every one), each active with its console part."""
    rows = [{"id": mid, "version": ver, "state": "active", "title": title, "console": True, "claims": []}
            for mid, (_, ver, title) in _shipped().items() if loaded is None or mid in loaded]
    return {"modules": rows, "fingerprint": "shipped|" + ",".join(r["id"] for r in rows)}


def shipped_part(mid: str, version: str) -> bytes | None:
    """``GET /public/modules/console/<id>/<version>`` of a shipped folder module (None: not one, or not that version)."""
    at = _shipped().get(mid)
    return module_zip(at[0]) if at is not None and at[1] == version else None


def doors_of(mid: str, plugin: dict) -> list[dict]:
    """The menu and card rows of ``GET /public/modules/doors`` for one module's plugin.yaml, as the server's table makes them (DeclaredDoors and
    ModuleDoors: a route's path with its ``params:``, an ``open:`` entry through /doors/open, ``href``, else the ``cmd`` typed; a route the plugin
    lacks is missing)."""
    import re
    from urllib.parse import quote

    routes = {str(r.get("id")): str(r.get("path") or "") for r in plugin.get("routes") or [] if isinstance(r, dict)}
    out = []
    for kind, items, key in (("menu", plugin.get("menus") or [], "label"), ("card", (plugin.get("home") or {}).get("cards") or [], "title")):
        for x in items:
            if not isinstance(x, dict) or not x.get(key):
                continue
            row = {"module": mid, "kind": kind, "id": str(x[key]), "title": str(x[key]), "address": None, "state": "open", "reason": None, "fix": None}
            if x.get("route"):
                path = routes.get(str(x["route"]))
                if path is None:
                    row.update(state="missing", reason=f"console/plugin.yaml: the {kind} '{x[key]}' names the route {x['route']}; the plugin has no such route")
                elif x.get("open"):
                    row["address"] = f"/doors/open?module={quote(mid)}&kind={kind}&id={quote(str(x[key]))}"
                else:
                    params = x.get("params") or {}
                    row["address"] = f"/m/{mid}" + re.sub(r"{(\w+)(\.\.\.)?}", lambda m: quote(str(params.get(m.group(1), "")), safe="/" if m.group(2) else ""), path)
            elif x.get("href"):
                row["address"] = str(x["href"])
            elif x.get("cmd"):
                row["address"] = "/go?q=" + quote(f"{x['cmd']} <GO>")
            else:
                row.update(state="missing", reason=f"console/plugin.yaml: the {kind} '{x[key]}' names no route, href or cmd")
            out.append(row)
    return out


def shipped_doors(loaded) -> dict:
    """``GET /public/modules/doors`` of a server with no module deployed: the shipped folder modules' menu and card doors."""
    import yaml

    rows = []
    for mid, (folder, _, _) in _shipped().items():
        if loaded is None or mid in loaded:
            rows += doors_of(mid, yaml.safe_load((folder / "console" / "plugin.yaml").read_text(encoding="utf-8")) or {})
    return {"doors": rows, "missing": [r for r in rows if r["state"] == "missing"], "counts": {}}


NAMES = ("product", "tagline", "owner", "copyright", "notice")      # pinned by the distribution file (ConsoleDistribution.NAMES)


def branded(name: str = "all", lenses=(), **brand) -> dict:
    """The installation's answer of distribution ``name`` as a site's own distribution file with ``brand:`` would compile it on the server
    (ConsoleDistribution): the names and notices pinned, every other brand key (``product_native``, ``logo``…) in the layer under the
    site's own settings; ``lenses``: the ones the file offers (none unless named). The console reads no distribution file; a rebranded
    console is one whose server says so."""
    doc = bootstrap(name, list(lenses))
    d = doc["distribution"]
    d["brand"] = {**{k: v for k, v in (d.get("brand") or {}).items() if k != "product_short"}, **brand}   # a site's own file names its own short name, or none
    settings = d.setdefault("settings", {})
    pinned = (settings.get("pinned") or {}).get("ui") or {}
    layer = {k: v for k, v in ((settings.get("layer") or {}).get("ui") or {}).items() if k != "product_short"}
    for k, v in brand.items():
        (pinned if k in NAMES else layer)[k] = v
    settings["pinned"], settings["layer"] = {"ui": pinned}, {"ui": layer}
    doc["digest"] = hashlib.sha256(json.dumps(doc, sort_keys=True).encode()).hexdigest()[:16]
    return doc


def installed(name: str = "all"):
    """The installation answer of distribution ``name`` as the console's sitemap reads it (core/menus.py ``spec_of``): each module's row
    by id, with its ``console-menus``, and the answer's digest, the way :class:`core.edition.Editions` keeps them after it follows."""
    from types import SimpleNamespace

    doc = bootstrap(name)
    return SimpleNamespace(server_modules={str(m["id"]): m for m in doc.get("modules") or [] if isinstance(m, dict) and m.get("id")},
                           _digest=doc["digest"])


def serve(app, doc: dict) -> None:
    """The console takes ``doc`` from its own server as it does in production (core/server_facts.py): the server's about answer names
    the installation's stamp, the console asks its bootstrap, keeps it for drawing (the commands each menu item needs) and its editions
    follow it."""
    import asyncio

    facts = app.state.server_facts

    async def get(url, headers):
        return 200, doc
    facts.get = get
    asyncio.run(facts.follow(app.state.servers.default, {"stamps": {"installation": doc["digest"]}}, "http://stand-in", {}))
