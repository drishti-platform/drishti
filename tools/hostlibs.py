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

"""Host libraries of the installed modules (``python.host-requires`` of module.yaml): does the node's one Python (``drishti.python``) have them?

One short run of that Python reports its version and the installed version of each name; the verdict is a row for ``doctor`` and ``setup``.
A miss prints the exact ``pip install`` command and **never runs it** (no auto-install, no venv, no registry; the owner rules).
The Java kernel does the same check at module start (``HostLibraries``, check ``PY``); the words are the same.
"""
from __future__ import annotations

import pathlib
import re
import subprocess
import zipfile

PACKAGE = ".dmod"
MANIFEST = "module.yaml"
CLAUSE = re.compile(r"\s*(>=|<=|==|>|<)\s*([0-9][A-Za-z0-9.+!-]*)\s*")

#: the script one probe runs (``-c``); the same as HostLibraries.SCRIPT of the kernel
SCRIPT = ("import sys\nsys.path[:] = [p for p in sys.path if p]\nfrom importlib import metadata\n"
          "print('py\\t%d.%d.%d\\t%s' % (sys.version_info[0], sys.version_info[1], sys.version_info[2], sys.executable))\n"
          "for n in sys.argv[1:]:\n    try:\n        v = metadata.version(n)\n    except Exception:\n        v = ''\n    print('lib\\t%s\\t%s' % (n, v))\n")


def release(v: str) -> tuple:
    """The release numbers of a version (``2.1.4rc1`` is ``(2, 1, 4)``), trailing zeros dropped so ``2.0`` equals ``2``."""
    m = re.match(r"[0-9]+(?:\.[0-9]+)*", (v or "").strip())
    nums = [int(x) for x in m.group(0).split(".")] if m else []
    while nums and nums[-1] == 0:
        nums.pop()
    return tuple(nums)


def satisfies(found: str, condition: str) -> bool:
    """True when ``found`` meets every clause of ``condition`` (``>=2.0,<3``)."""
    have = release(found)
    for clause in condition.split(","):
        m = CLAUSE.fullmatch(clause)
        if not m:
            return False
        op, want = m.group(1), release(m.group(2))
        if not {">=": have >= want, "<=": have <= want, "==": have == want, ">": have > want, "<": have < want}[op]:
            return False
    return True


def requirements(modules: pathlib.Path) -> list[dict]:
    """The host libraries every ``.dmod`` (and module folder) under ``modules`` declares: ``{id, version, python, requires: {name: condition}}``;
    only modules that declare some. A package that does not read is skipped (the kernel refuses it in its own words)."""
    import yaml
    out = []
    docs = []
    if not modules.is_dir():
        return out
    for pkg in sorted(modules.glob("*" + PACKAGE)):
        try:
            with zipfile.ZipFile(pkg) as z:
                docs.append(yaml.safe_load(z.read(MANIFEST)) or {})
        except (OSError, KeyError, zipfile.BadZipFile, yaml.YAMLError):
            continue
    for folder in sorted(p for p in modules.iterdir() if (p / MANIFEST).is_file()):
        try:
            docs.append(yaml.safe_load((folder / MANIFEST).read_text(encoding="utf-8")) or {})
        except (OSError, yaml.YAMLError):
            continue
    for m in docs:
        py = m.get("python") if isinstance(m, dict) else None
        need = (py or {}).get("host-requires") if isinstance(py, dict) else None
        if isinstance(need, dict) and need:
            out.append({"id": str(m.get("id")), "version": str(m.get("version", "")), "python": str(py.get("version", "")),
                        "requires": {str(k): str(v).replace(" ", "") for k, v in need.items()}})
    return out


def probe(python: str, names: list[str], run=subprocess.run) -> tuple[str, str, dict]:
    """(executable, version, {name: installed version or ''}) from one run of ``python``; raises OSError when it does not answer."""
    p = run([python, "-c", SCRIPT, *names], capture_output=True, text=True, timeout=30, check=False)
    exe, version, found = python, "", {}
    for line in (p.stdout or "").splitlines():
        f = line.split("\t")
        if len(f) == 3 and f[0] == "py":
            version, exe = f[1], f[2]
        elif len(f) == 3 and f[0] == "lib":
            found[f[1]] = f[2]
    if p.returncode != 0 or not version:
        raise OSError(((p.stderr or p.stdout or "").strip()[-200:]) or "it did not run the check")
    return exe, version, found


def rows(modules: pathlib.Path, python: str, run=subprocess.run) -> list[dict]:
    """One row per module that declares host libraries: ``{level, name, detail, fix}`` as doctor writes them; ``fix`` is the command to
    run yourself (printed, never run)."""
    need = requirements(modules)
    if not need:
        return []
    names = sorted({n for m in need for n in m["requires"]})
    try:
        exe, version, found = probe(python, names, run)
    except (OSError, subprocess.SubprocessError) as e:
        return [{"level": "fail", "name": f"host libraries of {m['id']}", "detail": f"{python}: {e}",
                 "fix": "set drishti.python (or DRISHTI_PYTHON) to a Python that has them"} for m in need]
    out = []
    for m in need:
        bad, install = [], []
        if m["python"] and release(version) < release(m["python"]):
            bad.append(f"is Python {version} (needs {m['python']} or later)")
        for name, cond in m["requires"].items():
            have = found.get(name, "")
            if not have:
                bad.append(f"lacks {name} {cond}")
                install.append(f'"{name}{cond}"')
            elif not satisfies(have, cond):
                bad.append(f"has {name} {have} (needs {cond})")
                install.append(f'"{name}{cond}"')
        label = f"host libraries of {m['id']} {m['version']}".rstrip()
        if bad:
            out.append({"level": "fail", "name": label, "detail": f"this node's Python ({exe}) " + ", ".join(bad),
                        "fix": (f"{exe} -m pip install {' '.join(install)}   (then: drishti.py module add {m['id']}; Drishti never runs this for you)"
                                if install else f"use a newer Python as drishti.python ({exe} is {version})")})
        else:
            out.append({"level": "ok", "name": label,
                        "detail": f"{exe} (Python {version}): " + ", ".join(f"{n} {found[n]}" for n in m["requires"])})
    return out
