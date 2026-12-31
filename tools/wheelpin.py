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
"""The one way a pure-Python wheel Drishti pins reaches the tools: ``lib/<name>-wheel.pin`` names the ref it is built from, the exact
version and the SHA-256 of the wheel (how to build it is written in the pin). Installed in the Python environment at the pinned version
(``pip install -r drishti-console/requirements.txt``), the package is simply imported. When it is not installed, or is another version (it
is never installed for you), ``lib/wheels/<distribution>-<pinned version>-py3-none-any.whl`` is put on the import path after its SHA-256 is
checked (a wheel is a zip of pure Python: Linux, macOS and Windows alike; no executable); any other wheel in the folder is never used. A
development override, an environment variable naming a source folder, is taken as it is. The path is also handed to the child processes
(``PYTHONPATH``). Two callers, one each pinned wheel: ``tools/lake/lakewheel.py`` (drishti-lake) and ``tools/sdkwheel.py`` (drishti-client,
the Drishti API's Python SDK). Standard library only."""
from __future__ import annotations

import hashlib
import os
import pathlib
import re
import sys
from dataclasses import dataclass


@dataclass(frozen=True)
class Wheel:
    """One pinned wheel: the package it provides, its distribution, its pin file and the folder of wheels, the development variable (and
    the sub-folder of the folder it names that holds the package), and the words the messages use (the product, how to set the variable)."""
    package: str
    distribution: str
    pin_file: pathlib.Path
    wheels: pathlib.Path
    dev_env: str
    product: str
    dev_sub: str = ""
    dev_hint: str = "the product's python folder"

    def wheel_name(self, version: str) -> str:
        return f"{self.distribution.replace('-', '_')}-{version}-py3-none-any.whl"

    def dev_path(self) -> str | None:
        """The folder the development variable names (its ``dev_sub``), when the package is there; else None."""
        given = os.environ.get(self.dev_env, "").strip()
        if not given:
            return None
        folder = pathlib.Path(given).expanduser() / self.dev_sub if self.dev_sub else pathlib.Path(given)
        return str(folder) if (folder / self.package).is_dir() else None


#: the distribution each pin file names (``lib/<name>-wheel.pin``)
DISTRIBUTIONS = {"lake": "drishti-lake", "api": "drishti-client"}


def pins(lib: pathlib.Path) -> dict[str, pathlib.Path]:
    """Every pin file of an install's ``lib`` folder by name (``lake`` for ``lake-wheel.pin``), in name order."""
    return {m.group(1): f for f in sorted(lib.glob("*-wheel.pin")) if (m := re.fullmatch(r"(.+)-wheel\.pin", f.name))}


def read_pin(path: pathlib.Path) -> dict[str, str]:
    """The ``key=value`` lines of a pin file (comments skipped); empty when the file is missing. No check: :func:`pin` checks."""
    out = {}
    if path.is_file():
        for ln in path.read_text(encoding="utf-8").splitlines():
            if "=" in ln and not ln.lstrip().startswith("#"):
                k, v = ln.split("=", 1)
                out[k.strip()] = v.strip()
    return out


def pin(path: pathlib.Path, product: str) -> dict[str, str]:
    """The pin's ``ref``, ``version`` and ``sha256``; ImportError naming the file when it is missing or incomplete."""
    try:
        rows = [ln.split("=", 1) for ln in path.read_text(encoding="utf-8").splitlines() if ln.strip() and not ln.lstrip().startswith("#") and "=" in ln]
    except OSError as e:
        raise ImportError(f"the {product} wheel pin {path} cannot be read: {e}") from e
    found = {k.strip(): v.strip() for k, v in rows}
    missing = [k for k in ("ref", "version", "sha256") if not found.get(k)]
    if missing:
        raise ImportError(f"the {product} wheel pin {path} lacks {', '.join(missing)}")
    return found


def digest(path: pathlib.Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def find(w: Wheel) -> str | None:
    """The path to add for the package (the development folder, else the pinned wheel), or None when the pinned wheel is not there. A wheel
    of the pinned version whose SHA-256 differs from the pin is refused by name (ImportError)."""
    dev = w.dev_path()
    if dev:
        return dev
    p = pin(w.pin_file, w.product)
    wheel = w.wheels / w.wheel_name(p["version"])
    if not wheel.is_file():
        return None
    if digest(wheel) != p["sha256"]:
        raise ImportError(f"{wheel} is not the pinned wheel: its SHA-256 is {digest(wheel)}, {w.pin_file} pins {p['sha256']} "
                          f"({w.product} {p['ref']}); build it again from that ref")
    return str(wheel)


def installed_version(w: Wheel, module=None) -> str | None:
    """The version of the imported package (its ``__version__``, else the distribution's metadata), or None when it says none."""
    if module is None:
        module = sys.modules.get(w.package)
    v = getattr(module, "__version__", None)
    if v:
        return str(v)
    try:
        from importlib import metadata
        return metadata.version(w.distribution)
    except Exception:  # noqa: BLE001 - no metadata: the version is unknown
        return None


def _purge(package: str) -> None:
    for name in [n for n in sys.modules if n == package or n.startswith(package + ".")]:
        del sys.modules[name]


def ensure(w: Wheel) -> None:
    """Makes ``import <package>`` give the PINNED version, with no pip install, or raises ImportError saying what is wrong. An installed
    copy of the pinned version is used as it is. One of another version is stepped over: the pinned wheel goes first on the import path and
    the package is imported again from it. With neither, it refuses by name. The development folder is taken as it is: when its variable is
    set, the package comes from it even when another copy is installed."""
    import importlib
    p = pin(w.pin_file, w.product)
    want = p["version"]
    dev = w.dev_path()
    have = None
    try:
        module = importlib.import_module(w.package)
        have = installed_version(w, module)
        if dev and _inside(module, dev) or have == want and not dev:
            return                                              # the development folder's own copy, or the pinned version installed
    except ImportError:
        pass
    path = find(w)
    wheel = w.wheels / w.wheel_name(want)
    if path is None:
        if have is None:
            raise ImportError(f"{w.package} is not installed and the pinned wheel {wheel} is not there: build it from {w.product} {p['ref']} "
                              f"(the commands are in {w.pin_file}) and put it there; for development set {w.dev_env} to {w.dev_hint}")
        raise ImportError(f"the installed {w.package} is {have} but this Drishti pins {want} ({w.product} {p['ref']}), and the pinned wheel {wheel} "
                          f"is not there: put that wheel there (the commands are in {w.pin_file}); nothing is installed for you")
    _purge(w.package)
    sys.path.insert(0, path)
    os.environ["PYTHONPATH"] = path + (os.pathsep + os.environ["PYTHONPATH"] if os.environ.get("PYTHONPATH") else "")
    try:
        module = importlib.import_module(w.package)
    except ImportError as e:
        raise ImportError(f"the pinned wheel {wheel} cannot be imported: {e}") from e
    got = installed_version(w, module)
    if path != dev and got != want:                                # the development folder is taken as it is (its version is its own)
        raise ImportError(f"{w.package} {got} is imported although {want} is pinned (installed: {have}; wheel: {wheel}): remove the other copy "
                          "from the import path")


def _inside(module, folder: str) -> bool:
    """True when ``module`` was imported from ``folder`` (the development folder), not from an installed copy elsewhere on the path."""
    f = getattr(module, "__file__", None)
    try:
        return f is not None and pathlib.Path(f).resolve().is_relative_to(pathlib.Path(folder).resolve())
    except OSError:
        return False


def report(w: Wheel) -> int:
    """``python tools/<caller>.py``: what is pinned and what is found; 0 when the pinned wheel is there with its SHA-256."""
    p = pin(w.pin_file, w.product)
    wheel = w.wheels / w.wheel_name(p["version"])
    state = "missing" if not wheel.is_file() else ("ok" if digest(wheel) == p["sha256"] else "WRONG SHA-256")
    print(f"pinned: {w.product} {p['ref']}, {w.distribution} {p['version']}, sha256 {p['sha256']}\nwheel:  {wheel} ({state})")
    return 0 if state == "ok" else 1
