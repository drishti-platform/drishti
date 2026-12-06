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

"""Where this process's framework and application are (internal): the bootstrap of an application registers both once, and
``drishti_sdk.paths`` and ``drishti_sdk.settings`` read them. Nothing here reads the environment or searches a folder."""
from __future__ import annotations

from pathlib import Path

_framework: Path | None = None
_application: Path | None = None


def register(framework: str | Path, application: str | Path | None = None) -> None:
    """Records the framework folder and, for an application's tools, the application's root (the folder above its ``tools/``)."""
    global _framework, _application
    _framework = Path(framework).resolve()
    _application = Path(application).resolve() if application is not None else None


def framework() -> Path | None:
    return _framework


def application() -> Path | None:
    return _application
