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

"""The bootstrap an application copies to ``tools/drishti_sdk_path.py`` (byte-checked by conformance rule P6). Standard library only.

    import drishti_sdk_path
    sdk = drishti_sdk_path.use()          # or use(framework_folder) from a --framework option

It is the one place an application reads ``DRISHTI_FRAMEWORK`` or ``DRISHTI_HOME`` and the one place it changes ``sys.path``."""
from __future__ import annotations

import os
import sys
import types
from pathlib import Path


class BootstrapError(RuntimeError):
    """The framework cannot be found or its SDK is not usable; the text says what to do."""


def use(framework: str | os.PathLike[str] | None = None) -> types.ModuleType:
    """Puts ``<framework>/sdk/python`` on ``sys.path`` and returns the ``drishti_sdk`` package. The framework is the folder given (an
    application's ``--framework`` option), else ``DRISHTI_FRAMEWORK``, else ``DRISHTI_HOME``. Nothing else is searched. Records the
    application root (the folder above this file's folder) for ``paths.application()``."""
    given = str(framework).strip() if framework else ""
    named = given or os.environ.get("DRISHTI_FRAMEWORK", "").strip() or os.environ.get("DRISHTI_HOME", "").strip()
    if not named:
        raise BootstrapError("no framework is named: set DRISHTI_FRAMEWORK (or DRISHTI_HOME) to the framework install this application "
                             "is pinned to, or pass --framework <folder>")
    root = Path(named).expanduser().resolve()
    sdk = root / "sdk" / "python"
    if not (sdk / "drishti_sdk" / "__init__.py").is_file():
        raise BootstrapError(f"{root} has no sdk/python/drishti_sdk: run `python tools/drishti.py build sdk` in that framework, "
                             "or name the right folder")
    loaded = sys.modules.get("drishti_sdk")
    if loaded is not None:
        here = Path(getattr(loaded, "__file__", "") or "").resolve()
        if sdk.resolve() not in here.parents:
            raise BootstrapError(f"drishti_sdk is already imported from {here.parent}, not from {sdk}: start the process again with "
                                 "nothing of the SDK imported before the bootstrap")
    elif str(sdk) not in sys.path:
        sys.path.insert(0, str(sdk))
    import drishti_sdk
    from drishti_sdk import _where
    _where.register(root, Path(__file__).resolve().parents[1])
    return drishti_sdk
