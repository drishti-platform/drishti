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

"""Where the drishti-platform-engines checkout is: ONE named root, ``DRISHTI_ENGINES_HOME`` (env var), else the sibling folder
``drishti-engines`` beside this repository (the mirror folder; the GitHub repository is drishti-platform-engines). The Python worker package (``drishti_engine_python``) is read
from ``<home>/python/worker/src``. With none found it fails in words. The same rule as tools/api_home.py. Standard library only."""
from __future__ import annotations

import os
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]              # tools/ -> the drishti repository
SIBLINGS = ("drishti-engines",)


def home() -> Path:
    given = os.environ.get("DRISHTI_ENGINES_HOME", "").strip()
    if given:
        return Path(given).expanduser()
    for name in SIBLINGS:
        if (ROOT.parent / name / "python" / "worker" / "src").is_dir():
            return ROOT.parent / name
    raise SystemExit("the drishti-platform-engines checkout was not found: set DRISHTI_ENGINES_HOME, or put it beside this repository as "
                     + " or ".join(SIBLINGS))


def worker_src() -> Path:
    """The folder that holds ``drishti_engine_python/`` (the worker package's sources)."""
    src = home() / "python" / "worker" / "src"
    if not (src / "drishti_engine_python").is_dir():
        raise SystemExit(f"the worker package is not at {src}: set DRISHTI_ENGINES_HOME to the drishti-platform-engines checkout")
    return src
