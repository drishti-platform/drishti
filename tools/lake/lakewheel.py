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

"""Where the ``drishti_lake`` package (Drishti Lake's Python path: the business-date rule, the Python loader, the archive guards, the
Java tools' launcher) comes from, for every tool that imports it.

The wheel is the pinned one: ``lib/lake-wheel.pin`` names the Lake ref (a release tag, or the release commit until it is tagged), the exact version and the SHA-256 of the wheel built from it (how to
build it is written there). Installed in the Python environment (``pip install -r drishti-console/requirements.txt``) at the pinned version it is simply imported. When
it is not installed, or is another version (it is never installed for you), ``lib/wheels/drishti_lake-<pinned version>-py3-none-any.whl`` is put on the path after its SHA-256 is checked (a wheel is a zip of
pure Python: Linux, macOS and Windows alike; no executable); any other wheel in the folder is never used. For development ``LAKE_PYTHON``, the
product's ``python`` folder, is used as it is. The path is also handed to the child processes (``PYTHONPATH``). Importing this module is the one
line a tool adds before its first ``from drishti_lake import ...``; ``python tools/lake/lakewheel.py`` prints what is pinned and what is found. The
mechanism is ``tools/wheelpin.py`` (the one wheel finder; the Drishti API's SDK wheel is its other caller)."""
from __future__ import annotations

import os
import pathlib
import sys

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1]))       # tools/: the one wheel finder
import wheelpin  # noqa: E402

HOME = pathlib.Path(os.environ.get("DRISHTI_HOME") or pathlib.Path(__file__).resolve().parents[2])
WHEELS = HOME / "lib" / "wheels"
PIN = HOME / "lib" / "lake-wheel.pin"
WHEEL = wheelpin.Wheel(package="drishti_lake", distribution="drishti-lake", pin_file=PIN, wheels=WHEELS, dev_env="LAKE_PYTHON", product="Lake")


def pin(path: pathlib.Path | None = None) -> dict[str, str]:
    """The pin's ``ref``, ``version`` and ``sha256``; ImportError naming the file when it is missing or incomplete."""
    return wheelpin.pin(path or PIN, "Lake")


def wheel_name(version: str) -> str:
    return WHEEL.wheel_name(version)


digest = wheelpin.digest


def find() -> str | None:
    """The path to add for ``drishti_lake`` (``LAKE_PYTHON``, else the pinned wheel in ``lib/wheels``), or None when the pinned wheel is not there.
    A wheel of the pinned version whose SHA-256 differs from the pin is refused by name (ImportError)."""
    return wheelpin.find(WHEEL)


def installed_version(module=None) -> str | None:
    """The version of the imported ``drishti_lake`` (its ``__version__``, else the distribution's metadata), or None when it says none."""
    return wheelpin.installed_version(WHEEL, module)


def ensure() -> None:
    """Makes ``import drishti_lake`` give the PINNED version (``lib/lake-wheel.pin``), with no pip install, or raises ImportError saying what is wrong
    (:func:`wheelpin.ensure`)."""
    wheelpin.ensure(WHEEL)


if __name__ == "__main__":
    sys.exit(wheelpin.report(WHEEL))
else:
    ensure()
