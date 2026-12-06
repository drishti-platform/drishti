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

"""Checks a scratch application that imports a library it does not declare. Standard library only."""
from __future__ import annotations

import tempfile
from pathlib import Path

from drishti_sdk import conformance


def main() -> int:
    with tempfile.TemporaryDirectory() as tmp:
        app = Path(tmp)
        (app / "tools").mkdir()
        (app / "tools" / "drishti_sdk_path.py").write_text("# bootstrap\n", encoding="utf-8")
        (app / "main.py").write_text("import numpy\n", encoding="utf-8")
        print(conformance.count(app))
        return conformance.main([str(app)])


if __name__ == "__main__":
    raise SystemExit(main())
