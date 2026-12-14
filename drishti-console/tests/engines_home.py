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

"""Puts the worker package (``drishti_engine_python``, from the drishti-platform-engines checkout) on the module path: ONE named root,
``DRISHTI_ENGINES_HOME``, else the sibling folder ``drishti-platform-engines`` (or ``drishti-engines``). The same rule as tools/engines_home.py.
With none found a test FAILS in words (the package is the contract these tests hold). Standard library only."""
from __future__ import annotations

import os
import sys
from pathlib import Path

REPO = Path(__file__).resolve().parents[2]          # drishti-console/tests -> the drishti repository
SIBLINGS = ("drishti-platform-engines", "drishti-engines")


def worker_src() -> Path:
    given = os.environ.get("DRISHTI_ENGINES_HOME", "").strip()
    homes = [Path(given).expanduser()] if given else [REPO.parent / n for n in SIBLINGS]
    for h in homes:
        if (h / "python" / "worker" / "src" / "drishti_engine_python").is_dir():
            return h / "python" / "worker" / "src"
    raise AssertionError("the worker package drishti_engine_python was not found: set DRISHTI_ENGINES_HOME to the drishti-platform-engines checkout "
                         "(or put it beside this repository as drishti-platform-engines)")


def put_on_path() -> None:
    """Makes ``import drishti_engine_python`` work (the package needs pyarrow only for its table files; the items module does not import it)."""
    src = str(worker_src())
    if src not in sys.path:
        sys.path.insert(0, src)
