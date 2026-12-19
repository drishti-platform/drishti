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
"""Where the ``drishti_sdk`` package (the Drishti API's Python SDK: the settings files and their layers, the product version) comes from,
for every tool and the console's own start. The wheel is the pinned one: ``lib/api-wheel.pin`` names the drishti-api ref, the exact
version and the SHA-256 of the ``drishti-client`` wheel built from it (how to build it is written there); the rest is ``tools/wheelpin.py``,
the same finder as the Lake wheel's (``tools/lake/lakewheel.py``). For development ``DRISHTI_API_HOME``, when it is SET, names a drishti-api
checkout whose ``python`` folder is used as it is; the sibling-folder default of ``tools/api_home.py`` is never used for imports (a silent
sibling would beat the pin). The pin and the wheel are THIS checkout's (the folder above this file): the code of a checkout imports the SDK its
own pin names, whatever DRISHTI_HOME says (a DRISHTI_HOME of another copy is warned about by the tools, never followed here). Importing this module is the one line a tool adds before its first ``from drishti_sdk import ...``;
``python tools/sdkwheel.py`` prints what is pinned and what is found. Standard library only."""
from __future__ import annotations

import pathlib
import sys

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import wheelpin  # noqa: E402

HOME = pathlib.Path(__file__).resolve().parents[1]
WHEELS = HOME / "lib" / "wheels"
PIN = HOME / "lib" / "api-wheel.pin"
WHEEL = wheelpin.Wheel(package="drishti_sdk", distribution="drishti-client", pin_file=PIN, wheels=WHEELS, dev_env="DRISHTI_API_HOME",
                       product="Drishti API", dev_sub="python", dev_hint="a drishti-api checkout")


def pin(path: pathlib.Path | None = None) -> dict[str, str]:
    """The pin's ``ref``, ``version`` and ``sha256``; ImportError naming the file when it is missing or incomplete."""
    return wheelpin.pin(path or PIN, "Drishti API")


def find() -> str | None:
    """The path to add for ``drishti_sdk`` (``DRISHTI_API_HOME``'s python folder, else the pinned wheel), or None when the wheel is not there."""
    return wheelpin.find(WHEEL)


def ensure() -> None:
    """Makes ``import drishti_sdk`` give the PINNED version (``lib/api-wheel.pin``), with no pip install, or raises ImportError saying what is
    wrong (:func:`wheelpin.ensure`)."""
    wheelpin.ensure(WHEEL)


if __name__ == "__main__":
    sys.exit(wheelpin.report(WHEEL))
else:
    ensure()
