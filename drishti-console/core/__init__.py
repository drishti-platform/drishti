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

"""Drishti console core: configuration, application factory, backend client.

Importing this package puts the pinned Drishti API wheel on the import path first (``tools/sdkwheel.py``, the one way the tools use too:
``lib/api-wheel.pin``, SHA-checked, nothing installed), so every console start reaches ``drishti_sdk``: ``run_drishti_web.py``, its
``factory`` under several workers, a bare ``import core.app``, the tests. An image that installed ``drishti-client`` from ``lib/wheels`` and
ships no ``tools/`` uses the installed copy."""
from __future__ import annotations

import pathlib as _pathlib
import sys as _sys

_TOOLS = _pathlib.Path(__file__).resolve().parents[2] / "tools"
if (_TOOLS / "sdkwheel.py").is_file():
    _had = _sys.path.count(str(_TOOLS))
    _sys.path.insert(0, str(_TOOLS))
    import sdkwheel  # noqa: E402,F401  (the pinned Drishti API wheel on the path; ImportError naming the pin when it is not there)
    while _sys.path.count(str(_TOOLS)) > _had:     # the copies added here and by sdkwheel go (the first ones); the wheel stays on the path
        _sys.path.remove(str(_TOOLS))
