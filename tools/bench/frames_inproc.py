#!/usr/bin/env python3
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

"""The Polars frame engine run in process, for the frame-engine benchmark (docs/admin/BENCHMARK.md, "Frame engines"): every query of the benchmark's
manifest is run ``--runs`` times (after one warm-up run that fills the file cache) by ``drishti_engine_python.frame_cli`` on the benchmark's Arrow files,
and one JSON line is printed per run: the time of the collect and, apart, the write of the answer. The difference between this and the same plan through the
frames pool is the cost of the hop to the worker. Each run is a fresh interpreter, so the first collect of a run also pays Polars' thread-pool start; the
benchmark states it.

    DRISHTI_ENGINES_HOME=<the drishti-platform-engines checkout> DRISHTI_PYTHON=<python with polars> \\
        python3 tools/bench/frames_inproc.py --dir <the benchmark's folder for one size> [--queries Q1,Q2] [--runs 3]

``DRISHTI_ENGINES_HOME`` is the drishti-platform-engines checkout (the SDK is its ``python/worker/src``); ``DRISHTI_PYTHON`` is an interpreter with
polars and pyarrow (the benchmark's own, never installed by this script). ``--dir`` holds ``manifest.json`` and the Arrow files the benchmark wrote."""
from __future__ import annotations

import argparse
import json
import os
import subprocess
import sys
from pathlib import Path

LAUNCH = "import sys; sys.path.insert(0, {sdk!r}); from drishti_engine_python.frame_cli import main; sys.exit(main())"


def refuse(words: str) -> int:
    print("frames_inproc: " + words, file=sys.stderr)
    return 2


def check_polars(python: str) -> str | None:
    """The reason this interpreter cannot run the Polars engine, or None."""
    try:
        r = subprocess.run([python, "-I", "-B", "-c", "import polars, pyarrow; print(polars.__version__)"], capture_output=True, text=True, timeout=120)
    except OSError as e:
        return f"the interpreter {python} cannot be started ({e})"
    if r.returncode != 0:
        return (f"the interpreter {python} has no polars or no pyarrow; point DRISHTI_PYTHON at one that has both "
                f"(this script installs nothing): {r.stderr.strip().splitlines()[-1] if r.stderr.strip() else 'import failed'}")
    return None


def one_run(python: str, sdk: str, base: Path, name: str, q: dict, out: Path) -> dict:
    cmd = [python, "-I", "-B", "-c", LAUNCH.format(sdk=sdk), "--plan", str(base / q["plan"]), "--out", str(out)]
    for src, file in q["sources"].items():
        cmd += ["--source", f"{src}={base / file}"]
    if q.get("streaming"):
        cmd.append("--streaming")
    r = subprocess.run(cmd, capture_output=True, text=True, timeout=1800)
    if r.returncode != 0:
        raise RuntimeError(f"{name} failed ({r.returncode}): {r.stderr.strip()[-400:]}")
    return json.loads(r.stdout.strip().splitlines()[-1])


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(prog="frames_inproc", description="Runs the frame benchmark's plans in process on Polars and prints one JSON line per run.")
    ap.add_argument("--dir", required=True, help="the benchmark's folder for one size (manifest.json and the Arrow files)")
    ap.add_argument("--queries", default="", help="comma-separated query names (default: every query of the manifest)")
    ap.add_argument("--runs", type=int, default=3, help="measured runs per query (after one warm-up run)")
    ap.add_argument("--keep-answers", action="store_true", help="keep the last answer of each query as inproc-answer-<query>.arrow in --dir, for a comparison")
    a = ap.parse_args(argv)
    python = os.environ.get("DRISHTI_PYTHON", "")
    home = os.environ.get("DRISHTI_ENGINES_HOME", "")
    if not python:
        return refuse("DRISHTI_PYTHON names no interpreter; set it to one with polars and pyarrow")
    sdk = Path(home) / "python" / "worker" / "src"
    if not home or not (sdk / "drishti_engine_python" / "frame_cli.py").is_file():
        return refuse("DRISHTI_ENGINES_HOME must be the drishti-platform-engines checkout (python/worker/src/drishti_engine_python/frame_cli.py was not found there)")
    why = check_polars(python)
    if why:
        return refuse(why)
    base = Path(a.dir)
    manifest = json.loads((base / "manifest.json").read_text(encoding="utf-8"))
    names = [n for n in a.queries.split(",") if n] or list(manifest["queries"])
    for n in names:
        if n not in manifest["queries"]:
            return refuse(f"query {n} is not in {base / 'manifest.json'}; it has {', '.join(manifest['queries'])}")
    for n in names:
        q = manifest["queries"][n]
        out = base / f"inproc-answer-{n}.arrow"
        try:
            one_run(python, str(sdk), base, n, q, out)                       # the warm-up run fills the file cache
            for i in range(a.runs):
                line = one_run(python, str(sdk), base, n, q, out)
                print(json.dumps({"engine": "polars-inproc", "query": n, "rows": manifest["rows"], "run": i + 1, **line}), flush=True)
        finally:
            if not a.keep_answers:
                out.unlink(missing_ok=True)
    return 0


if __name__ == "__main__":
    sys.exit(main())
