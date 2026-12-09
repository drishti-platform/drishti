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

"""Where the Python client lives (drishti-api/python): ONE named root, ``DRISHTI_API_HOME`` (the drishti-api checkout).

Unset, it is the sibling folder ``drishti-api`` beside this repository. A test that needs the client skips with a clear message when the folder
is absent (``skip_unless_present``). Standard library and pytest only.
"""
from __future__ import annotations

import os
from pathlib import Path

import pytest

REPO = Path(__file__).resolve().parents[2]          # drishti-console/tests -> the drishti repository


def home() -> Path:
    given = os.environ.get("DRISHTI_API_HOME", "").strip()
    return Path(given).expanduser() if given else REPO.parent / "drishti-api"


def python_dir() -> Path:
    return home() / "python"


def skip_unless_present(module: bool = False) -> None:
    """Skip the test (or, with ``module=True``, the whole module at import) when the client is not there."""
    if not (python_dir() / "drishti_client.py").is_file():
        message = f"the Python client is not at {python_dir()}: set DRISHTI_API_HOME to the drishti-api checkout"
        if module:
            pytest.skip(message, allow_module_level=True)
        pytest.skip(message)
