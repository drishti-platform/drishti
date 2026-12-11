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
"""The one list of themes. Drishti Elements generates ``elements/drishti-kernel/src/drishti_themes.json`` (id, label, light or dark, in menu
order, the default) from the ``@theme`` lines of its token sheet; the console reads that file from the pinned tree and keeps no list of
its own. The server reads the same file (a jar resource of the build); the tests read it through ``tests/theme_list.py``."""
from __future__ import annotations

import json

from core import elements_pin

#: the file in the pinned release tree
PATH = elements_pin.ROOT / "elements" / "drishti-kernel" / "src" / "drishti_themes.json"
_RAW = json.loads(PATH.read_text(encoding="utf-8"))
#: (id, label) in menu order
THEMES = tuple((t["id"], t["label"]) for t in _RAW["themes"])
#: the ids in menu order
IDS = tuple(i for i, _ in THEMES)
#: id -> "light" | "dark"
SCHEMES = {t["id"]: t["scheme"] for t in _RAW["themes"]}
#: the theme a fresh browser starts with
DEFAULT = _RAW["default"]
