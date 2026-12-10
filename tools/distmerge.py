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
"""Merging an application's distribution into the site's (the one install path of every module and application: ``tools/app.py install``).

An application ships a distribution file (``distribution/<id>.yaml``) that names its modules and lenses. The install used to copy that file
as the site's distribution, so a file holding only the installed module dropped the base set (the kernel's modules, the lenses the site
already offered). Now the installed file is the **merge**:

* **No file of the site yet** (first install): the base is the distribution the application's file names in ``base:`` (``base: drishti.all``: the
  framework's file of ``config/distributions``; ``--base-distribution`` overrides it); a file without ``base:`` is complete as written (Banking's
  lists its whole set, and a filter it is must stay one). The result takes the application's identity (``distribution``, ``brand``,
  ``theme``, ``docs`` ... as the application's file gives them; what it leaves out comes from the base), the base's modules first and the
  application's after them (no id twice, ``required`` kept if either says it), the lenses offered by both (the application's default, else the base's).
  A base of ``modules: all`` stays ``all``.
* **The site's file exists** (a later install, another module): it is the base and is kept as it is, apart from the modules and lenses the new file
  adds. A site's edit (brand, menus, home) survives.

Nothing but the destination file is written; the framework's files are only read.
"""
from __future__ import annotations

from pathlib import Path

import yaml

HEADER = ("# Written by the application's installer (tools/distmerge.py): the site's distribution, the base set merged with the installed modules and lenses.\n"
          "# A later install adds its modules and lenses here and changes nothing else; edit the rest freely.\n")


def find(name: str, framework: Path) -> Path:
    """The framework's distribution file of a name (``finance``, ``drishti.finance``) or a path."""
    p = Path(name).expanduser()
    if p.suffix in (".yaml", ".yml") and p.is_file():
        return p
    stem = name if name.startswith("drishti.") else f"drishti.{name}"
    for cand in (framework / "config" / "distributions" / f"{stem}.yaml", framework / "config" / "distributions" / f"{name}.yaml"):
        if cand.is_file():
            return cand
    raise SystemExit(f"no distribution {name} in {framework / 'config' / 'distributions'}: name one of its files or a path")


def _read(path: Path) -> dict:
    doc = yaml.safe_load(path.read_text(encoding="utf-8")) or {}
    if not isinstance(doc, dict):
        raise SystemExit(f"{path} is not a distribution file (a mapping)")
    return doc


def _entry(m) -> dict:
    return dict(m) if isinstance(m, dict) else {"id": str(m)}


def _modules(base, extra):
    """The module lists joined: ``all`` stays ``all``; else the base's entries first, the extra's after, no id twice (``required`` kept if either says it)."""
    if base == "all" or extra == "all":
        return "all"
    out: dict[str, dict] = {}
    for m in [*(base or []), *(extra or [])]:
        e = _entry(m)
        have = out.get(e["id"])
        if have and (have.get("required") or e.get("required")):
            e["required"] = True
        out[e["id"]] = {**have, **e} if have else e
    return list(out.values())


def _lenses(base: dict | None, extra: dict | None, prefer_extra_default: bool) -> dict:
    base, extra = dict(base or {}), dict(extra or {})
    offered = list(dict.fromkeys([*(base.get("offered") or []), *(extra.get("offered") or [])]))
    first, second = (extra, base) if prefer_extra_default else (base, extra)
    return {**base, **extra, "offered": offered, "default": first.get("default") or second.get("default") or ""}


def merge(base: dict, app: dict, site: bool) -> dict:
    """The merged document. ``site``: the base is the site's own file (kept as it is, plus the application's modules and lenses);
    else the base is a shipped distribution and the result is the application's file over it."""
    app = {k: v for k, v in app.items() if k != "base"}
    out = dict(app) if not site else dict(base)
    if not site:
        for k, v in base.items():
            out.setdefault(k, v)
    out["modules"] = _modules(base.get("modules"), app.get("modules"))
    if base.get("lenses") or app.get("lenses"):
        out["lenses"] = _lenses(base.get("lenses"), app.get("lenses"), prefer_extra_default=not site)
    return out


def install(src: Path, dest: Path, framework: Path, base_name: str | None = None) -> list[Path]:
    """Merges every distribution file of ``src`` (the application's ``distribution`` folder) into ``dest`` (the application's installed folder);
    returns the files written. A named base the framework does not hold refuses in words."""
    written = []
    dest.mkdir(parents=True, exist_ok=True)
    for f in sorted(Path(src).glob("*.yaml")):
        target = dest / f.name
        site = target.is_file()
        mine = _read(f)
        named = base_name or mine.get("base")
        if site:
            base = _read(target)
        else:
            base = _read(find(str(named), framework)) if named else {}
        merged = merge(base, mine, site)
        target.write_text(HEADER + yaml.safe_dump(merged, sort_keys=False, allow_unicode=True), encoding="utf-8")
        written.append(target)
    return written
