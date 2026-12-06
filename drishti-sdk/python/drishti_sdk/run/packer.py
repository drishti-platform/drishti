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

"""The one packer and verifier: ``java -jar <server jar> module ...``. Standard library only.

A module folder is packed into a ``.dmod`` by the Java packer (``module pack``); nothing is packed in Python. The JVM's scratch folder is
a fresh one under the Drishti temp folder (``run.java.tmp``), removed when the command ends."""
from __future__ import annotations

import os
import shutil
import subprocess
import tempfile
from collections.abc import Mapping, Sequence
from pathlib import Path

from drishti_sdk import paths
from drishti_sdk.run import java
from drishti_sdk.run.procs import LaunchError

__all__ = ["cli", "pack"]


def cli(args: Sequence[str], jar: Path | None = None, env: Mapping[str, str] | None = None) -> subprocess.CompletedProcess:
    """``module <args>`` run by the server jar (default: the one in ``<home>/lib``), output captured. ``LaunchError`` in words when there is
    no Java or no jar."""
    run_env = dict(os.environ if env is None else env)
    try:
        exe = java.find(None, None, run_env)
        server = Path(jar) if jar else paths.server_jar()
    except (java.JavaError, paths.Unbuilt) as e:
        raise LaunchError(str(e)) from None
    base = Path(run_env["DRISHTI_TMP_DIR"]) if (run_env.get("DRISHTI_TMP_DIR") or "").strip() else java.tmp(env=run_env) / "cli"
    base.mkdir(parents=True, exist_ok=True)
    scratch = Path(tempfile.mkdtemp(prefix="drishti-cli-", dir=base))
    try:
        cmd = java.command(exe, ["-jar", str(server), "module", *[str(x) for x in args]], tmp=scratch, env=run_env)
        return subprocess.run(cmd, capture_output=True, text=True, env=run_env)
    finally:
        shutil.rmtree(scratch, ignore_errors=True)


def pack(folder: Path, out: Path, jars: Sequence[Path] = (), kernel_build: str | None = None, jar: Path | None = None) -> Path:
    """Packs a module folder into ``out`` with the Java packer; returns the ``.dmod``. ``LaunchError`` with the packer's words."""
    args: list[str] = ["pack", str(Path(folder).resolve()), "--out", str(Path(out).resolve())]
    for j in jars:
        args += ["--jar", str(Path(j).resolve())]
    if kernel_build:
        args += ["--kernel-build", kernel_build]
    r = cli(args, jar)
    if r.returncode:
        raise LaunchError((r.stderr or r.stdout).strip() or f"module pack {folder} failed ({r.returncode})")
    said = [x for x in r.stdout.splitlines() if x.startswith("packed ")]
    if not said:
        raise LaunchError(f"module pack {folder} printed no 'packed' line: {r.stdout.strip()[:200]}")
    return Path(said[-1][len("packed "):].split(" (")[0])
