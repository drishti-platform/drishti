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


"""The newest Rachana language level: the one place the generators take it from (owner rule 2026-12-10: every Sutra writer uses the LATEST level).

It is read from the language table the Rachana checkout generates from its compiler (`spec/1/rachana.lang.json`, key `language`: Core's
`Grammar.DEFAULT_LEVEL`), never written as a literal in a generator. The checkout is `DRISHTI_RACHANA_HOME`, else the folder `drishti-rachana`
beside this repository's folder (the layout of the host folder and of a lane)."""
from __future__ import annotations

import json
import os
from pathlib import Path


def rachana_home() -> Path:
    given = os.environ.get("DRISHTI_RACHANA_HOME")
    return Path(given) if given else Path(__file__).resolve().parents[3].parent / "drishti-rachana"


def latest() -> str:
    table = rachana_home() / "spec" / "1" / "rachana.lang.json"
    if not table.is_file():
        raise SystemExit(f"the newest Rachana language level is read from {table}: set DRISHTI_RACHANA_HOME to a Rachana checkout")
    return str(json.loads(table.read_text(encoding="utf-8"))["language"])
