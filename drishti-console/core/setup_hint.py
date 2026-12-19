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

"""The console's one line that says how to fix its settings or its libraries: the setup command, pasteable on this system, and the
``[FAIL]`` line of a settings file that cannot be used. Standard library only: it is said before any library is known to be there."""
from __future__ import annotations

from pathlib import Path


def setup_line() -> str:
    """The setup command, pasteable on this system: ``py -3.13 tools\\drishti.py setup`` on Windows (never ``python``, the Store stub
    there), else this Python's own path; the tool's path in full (tools/launch/procs.py command() is the same rule)."""
    import os
    import sys
    tool = str(Path(__file__).resolve().parents[2] / "tools" / "drishti.py")

    def q(w: str) -> str:
        return f'"{w}"' if " " in w else w
    if os.name == "nt":
        return f"py -{sys.version_info[0]}.{sys.version_info[1]} {q(tool)} setup"
    return f"{q(sys.executable)} {q(tool)} setup"


def fail(e) -> str:
    """The one line of a settings file that cannot be used: ``[FAIL] the settings file: <why>. Fix: <the setup line>``."""
    return f"[FAIL] the settings file: {str(e).rstrip('.')}. Fix: {setup_line()}"
