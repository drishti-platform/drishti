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
"""The demo lake's files for one store (i12 storage T5): the folder of lake files a build and a server read when the whole demo lake lives in ``store``.

The lake file decides a table's store (docs/guides/DATA_LAKE_GUIDE.md section 2.1; the one plugin reads the store of each table). So the stack of a
store is the committed ``config/lakes`` copied with ``demo.yaml`` made a lake of that store:

- ``delta``, ``iceberg``, ``files``: every ``format:`` of the file is the store; the root and the tables' uris stay (a folder in the cached lake).
- ``postgres``, ``aerospike``: a database lake (Lake guide, "A postgres lake" and "An aerospike lake"): ``format``, a ``database:`` block, no root and no table uri.

One copy of the other lake files stays as they are (they read Delta in every stack). Standard library and PyYAML only; nothing here starts a server.
"""
from __future__ import annotations

import shutil
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]

#: the stores a whole stack can run on, the reference first
STORES = ("delta", "iceberg", "files", "postgres", "aerospike")
#: the stores that are a database, not a folder
DATABASES = ("postgres", "aerospike")
#: the environment variable that holds a database lake's password (the lake file names it, never holds it)
PASSWORD_ENV = {"postgres": "LAKE_PG_PASSWORD", "aerospike": "LAKE_AS_PASSWORD"}
#: the lake the stack reads
LAKE = "demo"


def check(store: str) -> str:
    if store not in STORES:
        raise ValueError(f"the store {store!r} is not one a stack runs on: one of {', '.join(STORES)}")
    return store


def database_block(store: str, connection: dict) -> dict:
    """The ``database:`` block of a database lake from ``connection`` (postgres: ``url`` jdbc:postgresql://host:port/db, ``schema``, ``user``;
    aerospike: ``hosts`` host:port, ``namespace``). The password is named by its environment variable, never held."""
    if store == "postgres":
        for k in ("url", "schema", "user"):
            if not connection.get(k):
                raise ValueError(f"a postgres lake needs {k}")
        return {"url": connection["url"], "schema": connection["schema"], "user": connection["user"], "password-env": PASSWORD_ENV["postgres"]}
    if store == "aerospike":
        for k in ("hosts", "namespace"):
            if not connection.get(k):
                raise ValueError(f"an aerospike lake needs {k}")
        return {"hosts": connection["hosts"], "namespace": connection["namespace"]}
    raise ValueError(f"{store} is not a database store")


def rewrite(doc: dict, store: str, connection: dict | None = None) -> dict:
    """``doc`` (the demo lake file as parsed) as a lake of ``store``; a new dict, ``doc`` is not changed."""
    check(store)
    out = {k: v for k, v in doc.items() if k not in ("root", "format")}
    out["format"] = store
    tables = {}
    for name, entry in (doc.get("tables") or {}).items():
        e = dict(entry or {})
        e["format"] = store
        if store in DATABASES:
            e.pop("uri", None)
        tables[name] = e
    out["tables"] = tables
    if store in DATABASES:
        out["database"] = database_block(store, connection or {})
    else:
        out["root"] = doc.get("root")
    return out


def prepare(dest: Path, store: str, connection: dict | None = None, source: Path | None = None) -> Path:
    """Copies the lake files (``source``, default this checkout's ``config/lakes``) to ``dest`` with the demo lake made a lake of ``store``.
    ``dest`` is what ``LAKE_LAKES_DIR`` names for the build and the server. The reference store, Delta, is the files as they are (a plain copy)."""
    import yaml
    check(store)
    src = source or ROOT / "config" / "lakes"
    if dest.exists():
        shutil.rmtree(dest)
    shutil.copytree(src, dest)
    if store == "delta":
        return dest
    f = dest / f"{LAKE}.yaml"
    doc = yaml.safe_load(f.read_text(encoding="utf-8")) or {}
    head = "".join(line for line in f.read_text(encoding="utf-8").splitlines(keepends=True) if line.startswith("#"))   # the licence header stays
    f.write_text(head + yaml.safe_dump(rewrite(doc, store, connection), sort_keys=False, width=1000), encoding="utf-8")
    return dest


def stores_of(folder: Path) -> dict[str, int]:
    """{format: tables} of the demo lake file in ``folder`` (what a stack check prints so a vacuous run is seen)."""
    import yaml
    doc = yaml.safe_load((folder / f"{LAKE}.yaml").read_text(encoding="utf-8")) or {}
    out: dict[str, int] = {}
    for entry in (doc.get("tables") or {}).values():
        fmt = str((entry or {}).get("format") or doc.get("format") or "delta")
        out[fmt] = out.get(fmt, 0) + 1
    return out
