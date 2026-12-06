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

"""``drishti.py build sdk``: copies the Python SDK of this checkout (``drishti-sdk/python``) to ``<home>/sdk/python`` as plain files and
writes the checkout's revision into the copy's ``__version__``. Always run, never optional: every install carries the SDK. The copy is
exact (a file the source no longer has is removed from the target's ``drishti_sdk`` folder); nothing else under ``<home>/sdk`` is touched.
Standard library only. Wiring into ``drishti.py`` is one line: ``sdkbuild.main(argv)`` for the ``build sdk`` verb."""
from __future__ import annotations

import argparse
import re
import shutil
import sys
from pathlib import Path

SOURCE = ("drishti-sdk", "python")
_VERSION = re.compile(r'^__version__: str = ".*"$', re.MULTILINE)


def revision(home: Path) -> str:
    """The revision in ``.mvn/maven.config`` of the checkout, else ``dev``."""
    try:
        m = re.search(r"-Drevision=(\S+)", (home / ".mvn" / "maven.config").read_text(encoding="utf-8"))
    except OSError:
        return "dev"
    return m.group(1) if m else "dev"


def build(home: Path, target: Path | None = None) -> Path:
    """The SDK copied into ``target`` (default ``<home>/sdk/python``); returns the target. ``ValueError`` in words when the source is missing."""
    src = home.joinpath(*SOURCE)
    if not (src / "drishti_sdk" / "__init__.py").is_file():
        raise ValueError(f"{src} holds no drishti_sdk package: run this from a framework checkout")
    out = target or home / "sdk" / "python"
    pkg = out / "drishti_sdk"
    if pkg.exists():
        shutil.rmtree(pkg)
    shutil.copytree(src / "drishti_sdk", pkg, ignore=shutil.ignore_patterns("__pycache__", "*.pyc"))
    for name in ("drishti_sdk_path.py", "drishti_sdk_path.sha256"):
        shutil.copy2(src / name, out / name)
    init = pkg / "__init__.py"
    text = init.read_text(encoding="utf-8")
    if not _VERSION.search(text):
        raise ValueError(f"{init} has no __version__ line to write the revision into")
    init.write_text(_VERSION.sub(f'__version__: str = "{revision(home)}"', text, count=1), encoding="utf-8")
    return out


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(prog="drishti.py build sdk", description=__doc__.split("\n\n")[0])
    ap.add_argument("--home", required=True, help="the framework checkout (an absolute path)")
    ap.add_argument("--target", help="the folder to copy into (default <home>/sdk/python)")
    a = ap.parse_args(argv)
    home = Path(a.home)
    if not home.is_absolute():
        print("--home must be an absolute path", file=sys.stderr)
        return 2
    try:
        print(f"SDK copied to {build(home, Path(a.target) if a.target else None)}")
    except ValueError as e:
        print(e, file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
