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


"""Where the drishti-api checkout is: ONE named root, ``DRISHTI_API_HOME`` (env var), default the sibling folder ``drishti-api`` beside this
repository. The same rule as drishti-console/tests/api_client_home.py. Standard library only."""
from __future__ import annotations

import os
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]              # tools/ -> the drishti repository


def home() -> Path:
    given = os.environ.get("DRISHTI_API_HOME", "").strip()
    return Path(given).expanduser() if given else ROOT.parent / "drishti-api"


def module_folder() -> Path:
    """The drishti-api Java module (the one list the Java side and these tools read)."""
    return home() / "java" / "drishti-api"
