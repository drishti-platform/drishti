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

"""The checkouts beside the framework that hold code the framework's documents still describe (i10: the API, the AI layer, the platform engines and
the rupaka module left the framework repository). The document guards (test_docs_rot, test_docs_error_codes) look for "exists in the code" in these too.

Each is found the way the other tests find it: ``DRISHTI_API_HOME`` (drishti-api), ``DRISHTI_AI_HOME`` (drishti-ai), ``DRISHTI_ENGINES_HOME`` (the platform engines), ``APP_TEST_RUPAKA`` (drishti-rupaka), else the folder of that name beside the
framework checkout. One that is not there is left out, and the guard then reports what only it could have answered."""
from __future__ import annotations

import functools
import os
import subprocess
from pathlib import Path

import rupaka_assets

ROOT = Path(__file__).resolve().parents[2]


def roots() -> dict[str, Path]:
    """name -> the checkout's folder, for the ones that exist."""
    given = {"drishti-api": os.environ.get("DRISHTI_API_HOME", "").strip(), "drishti-rupaka": os.environ.get("APP_TEST_RUPAKA", "").strip(),
             "drishti-ai": os.environ.get("DRISHTI_AI_HOME", "").strip(), "drishti-platform-engines": os.environ.get("DRISHTI_ENGINES_HOME", "").strip()}
    found: dict[str, Path] = {}
    for name in ("drishti-api", "drishti-ai", "drishti-platform-engines", "drishti-rupaka"):
        path = Path(given.get(name) or ROOT.parent / name).expanduser()
        if (path / ".git").exists():
            found[name] = path
    return found


@functools.lru_cache(maxsize=None)
def code_files() -> tuple[str, ...]:
    """The tracked files of the sibling checkouts, as paths relative to the framework root (``../drishti-api/java/...``): readable as ``ROOT / path``. No documents."""
    out: list[str] = []
    for name, path in sorted(roots().items()):
        listed = subprocess.run(["git", "ls-files"], cwd=path, capture_output=True, text=True, check=True).stdout.splitlines()
        out += [os.path.relpath(path / f, ROOT) for f in listed if f and not f.endswith(".md")]
    return tuple(out)
