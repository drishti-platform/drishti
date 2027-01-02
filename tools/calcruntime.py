#!/usr/bin/env python3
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

"""``drishti.py calc install``: installs the Python runtime of Calc (USER_GUIDE.md): Pyodide, CPython compiled to WebAssembly, which the
console serves from its own origin (never a CDN). Downloads the pinned release once, checks its SHA-256, and unpacks only the core runtime
and numpy, pandas, scipy, statsmodels and matplotlib with what they depend on into drishti-console/web/static/vendor/pyodide/
(git-ignored). Run it again and it does nothing unless the pin changed.

    python tools/drishti.py calc install                         download (cached in ~/.cache/drishti), verify, unpack
    python tools/drishti.py calc install --tarball FILE          an already downloaded pyodide-<version>.tar.bz2 (offline machines)
    python tools/drishti.py calc install --dest DIR --force      somewhere else; unpack again even if installed

The download, the checks and the unpacking are the one installer of the vendored Drishti Elements
(vendor/drishti-elements/<version>/tools/elements/python_runtime.py, profile ``calc``): the pinned release is named there.

Standard library only, so it also runs as ``python tools/calcruntime.py [the same options]`` where nothing else of Drishti is installed
(the console's Docker image runs it so at build time: a running console needs no internet)."""
from __future__ import annotations

import argparse
import importlib.util
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DEST = ROOT / "drishti-console" / "web" / "static" / "vendor" / "pyodide"


def _installer():
    """The vendored Elements' Python runtime installer (exactly one pinned version folder, as core/elements_pin.py reads it)."""
    found = sorted((ROOT / "vendor" / "drishti-elements").glob("*/tools/elements/python_runtime.py"))
    if len(found) != 1:
        raise RuntimeError(f"exactly one vendored Drishti Elements with tools/elements/python_runtime.py is expected, found {len(found)}")
    spec = importlib.util.spec_from_file_location("drishti_python_runtime", found[0])
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


R = _installer()
VERSION, SHA256, URL = R.VERSION, R.SHA256, R.URL
PACKAGES = R.PROFILES["calc"]
CORE, STAMP, InstallError = R.CORE, R.STAMP, R.InstallError
sha256, default_cache = R.sha256, R.default_cache


def unpack(tarball: Path, out: Path, wanted=PACKAGES) -> list[str]:
    """The core runtime and the closure of the wanted packages into ``out``, with a lock file listing only those; the packages kept."""
    return R.unpack(tarball, out, wanted)


def installed(dest: Path) -> bool:
    """Whether ``dest`` holds this pin with every package Calc needs."""
    return R.installed(Path(dest), "calc", SHA256)


def install(dest: Path = DEST, tarball: Path | None = None, cache: Path | None = None, force: bool = False, say=print) -> int:
    """Installs the pinned runtime into ``dest``; 0 done (or already there), 1 refused."""
    return R.install(dest, "calc", tarball, cache, force, say, sha=SHA256)


def add_arguments(p: argparse.ArgumentParser) -> None:
    p.add_argument("--dest", type=Path, default=DEST, help=f"where to unpack (default {DEST.relative_to(ROOT)})")
    p.add_argument("--tarball", type=Path, help=f"an already downloaded pyodide-{VERSION}.tar.bz2 (offline machines; its hash is still checked)")
    p.add_argument("--cache", type=Path, help="where the download is kept (default $XDG_CACHE_HOME/drishti, else ~/.cache/drishti)")
    p.add_argument("--force", action="store_true", help="unpack again even if this version is installed")


def register(groups) -> None:
    """Adds the ``calc`` group: ``calc install``."""
    g = groups.add_parser("calc", help="calc install: the Python runtime of Calc (Pyodide), pinned and verified, served by the console itself",
                          description=__doc__.split("\n\n")[0])
    sub = g.add_subparsers(dest="cmd", metavar="COMMAND", required=True)
    p = sub.add_parser("install", help="calc install: download (once), verify and unpack Pyodide for Calc",
                       description=__doc__.split("\n\n")[0], epilog=__doc__.split("\n\n")[1], formatter_class=argparse.RawDescriptionHelpFormatter)
    add_arguments(p)
    p.set_defaults(func=lambda a, extra=None: install(a.dest, a.tarball, a.cache, a.force))


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(prog="calcruntime.py", description=__doc__.split("\n\n")[0])
    add_arguments(ap)
    a = ap.parse_args(argv)
    return install(a.dest, a.tarball, a.cache, a.force)


if __name__ == "__main__":
    __import__("sys").path.append(str(__import__("pathlib").Path(__file__).resolve().parents[0])); import javacmd; javacmd.use_drishti_tmp()   # the temp folder is Drishti's, never /tmp
    sys.exit(main())
