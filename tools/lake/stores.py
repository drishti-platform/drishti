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
"""The native store helpers of the demo lake: ``--store`` values, where the Iceberg root is, and how a Drishti Lake Java main is started.

One way to write a store: ``lake demo`` / ``lake demo-all --store all=iceberg`` (``lake.format`` stated once, config/lakes/demo.yaml) builds every
table straight into the format, from the rows, and writes the connector files that read it (tools/lake/demo.py). There is no Delta-to-Iceberg
copy and no per-system connector switch any more (retired i12; the equality of the two ways was proven first, tools/lake/stack_parity.py).
"""
from __future__ import annotations

import os
import pathlib
import sys

HERE = pathlib.Path(__file__).resolve().parent
ROOT = HERE.parents[1]
sys.path.insert(0, str(HERE))

STORES = ("delta", "iceberg")
DOMAIN = "trading"


def parse_native(values: list[str] | None) -> dict[str, str]:
    """``--store`` values of ``lake demo`` (``endur=iceberg``, ``risk=iceberg``, ``all=iceberg``) to {name: format}. Raises ValueError."""
    out: dict[str, str] = {}
    for v in values or []:
        name, sep, fmt = v.strip().lower().partition("=")
        if not sep or not name or fmt not in STORES:
            raise ValueError(f"--store {v}: give <system|domain|all>=<format>, the format one of {', '.join(STORES)}")
        out[name] = fmt
    return out


def native_format(named: dict[str, str], domain: str, table_name: str) -> str:
    """The format a demo table is built in: its system's (trade_<system>), else its domain's, else ``all``'s, else delta."""
    system = table_name[len("trade_"):] if domain == DOMAIN and table_name.startswith("trade_") else None
    for key in (system, domain, "all"):
        if key and key in named:
            return named[key]
    return "delta"


def data_of(lake: pathlib.Path) -> pathlib.Path:
    """The data folder a Delta lake sits in: <data>/delta/<lake> (every lake's own folder) gives <data>; a root named delta (the older
    layout, or a DRISHTI_DELTA_ROOT such as /srv/data/delta) gives its parent; anything else, the folder holding it."""
    lake = pathlib.Path(lake)
    if lake.parent.name == "delta" and lake.name != "delta":
        return lake.parent.parent
    return lake.parent


def older_layout(lake: pathlib.Path, lakes_dir: pathlib.Path | None = None) -> list[str]:
    """The demo lake's table folders still directly in <data>/delta (the older layout) when ``lake`` is the demo lake's own folder
    <data>/delta/<name> and does not exist yet: building there now would leave two copies. Empty: nothing in the way."""
    import yaml
    lake = pathlib.Path(lake).resolve()
    placeholder = lake.is_dir() and [c.name for c in lake.iterdir()] == ["README.md"]   # kept in git with only its README.md
    if (lake.exists() and not placeholder) or lake.parent.name != "delta" or lake.name == "delta":
        return []
    f = pathlib.Path(lakes_dir or os.environ.get("LAKE_LAKES_DIR") or (ROOT / "config" / "lakes")) / f"{lake.name}.yaml"
    if not f.is_file():
        return []
    doc = yaml.safe_load(f.read_text(encoding="utf-8")) or {}
    tops = {(str((v or {}).get("path") or k.replace(".", "/", 1))).split("/")[0] for k, v in (doc.get("tables") or {}).items()}
    return sorted(t for t in tops if (lake.parent / t).is_dir())


def older_layout_words(lake: pathlib.Path, found: list[str]) -> str:
    return (f"the demo lake's tables are still directly in {pathlib.Path(lake).parent} ({', '.join(found[:6])}{' ...' if len(found) > 6 else ''}), "
            f"the older layout: delete them and build again into {lake} (drishti.py lake build), so the lake is not built twice")


def iceberg_root(lake: pathlib.Path) -> pathlib.Path:
    """Where the Iceberg tables go: DRISHTI_ICEBERG_ROOT, else <data>/iceberg beside the lakes' delta/ folder (data/delta/demo: data/iceberg)."""
    given = os.environ.get("DRISHTI_ICEBERG_ROOT")
    return pathlib.Path(given).expanduser().resolve() if given else data_of(lake) / "iceberg"


def table(store: str, system: str, lake: pathlib.Path, ice: pathlib.Path) -> pathlib.Path:
    """The folder of a system's trade table in a store."""
    return (ice if store == "iceberg" else lake) / DOMAIN / f"trade_{system}"


# ---- the loader --------------------------------------------------------------------------------------------------------------------------

def loader_command(data: pathlib.Path, jar: str | None = None, java: str | None = None, *, main: str) -> list[str]:
    """How to start one of Drishti Lake's Java mains (``main``: LakeUndo, LakeRetention, LakeRelocate): LAKE_CLASSPATH (development:
    ``-cp CP``), else the server's exec jar (``jar``, else the newest in <home>/lib), whose
    launcher starts the loader instead of the server (``-Dloader.main``)."""
    for p in (str(HERE), str(ROOT / "tools")):
        if p not in sys.path:
            sys.path.insert(0, p)
    import javacmd
    from javacmd import java_cmd
    java = javacmd.find_java(java, required=False)
    if not java:
        raise SystemExit("stores: no java (Java 21 or newer: drishti.java.home, DRISHTI_JAVA_HOME, JAVA_HOME or java on the PATH)")
    heap = "-Xmx" + os.environ.get("DRISHTI_LOADER_HEAP", "2g")
    cp = os.environ.get("LAKE_CLASSPATH")
    if cp:
        args = [heap, "-cp", cp, main]
    else:
        jar = javacmd.server_jar(jar, required=False)
        if not jar:
            raise SystemExit("stores: the lake tools run in the server's exec jar: none in <home>/lib: run "
                             "python tools/drishti.py build jar (or pass --jar)")
        args = [heap, f"-Dloader.main={main}", "-jar", str(jar)]
    return java_cmd(java, args, tmp=data / "tmp" / "server")
