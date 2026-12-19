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
"""The demo lake built once per hash of what makes it, reused by every test stack and check (docs/architecture/TEST_HARNESS.md, "The cached demo lake").

A lake lives in ``<cache>/<hash>/<name>/``: ``delta/`` the lake, ``data/`` and ``connectors/`` what the build wrote beside it. ``<hash>`` covers the
committed test data, its generators and the lake code (the working tree's edits included), so a change to any of them makes a new one and the old is
pruned. It also covers the loader that writes the lake: the pinned Lake version (``pom.xml``), the Lake wheel pin and the wheel file's digest, and the
loader host's source (``lake/drishti-lake-host/src/main``, in the sources above), so a Lake re-pin or a change of the loader makes a new lake. It never
covers a built jar (rebuilding the same commit gives other jar bytes and the same lake: the hash is the same across rebuilds); a development
``LAKE_CLASSPATH`` is covered by its files' names and sizes. Nothing else invalidates it. A build's output is kept as ``BUILD.log`` in the lake's folder (beside ``delta/``). ``<cache>`` is ``$DRISHTI_LAKE_CACHE``, else ``<repo>/data/tmp/lake-cache``. A cached lake is read-only by
contract: a test that writes to a lake builds its own.

    lake_cache.py hash
    lake_cache.py build [--only DATASETS] [--as-of DATE]     build unless cached; prints the lake's path
    lake_cache.py prune [--keep N]

Standard library only.
"""
from __future__ import annotations

import argparse
import fcntl
import hashlib
import os
import re
import shutil
import subprocess
import sys
import time
from pathlib import Path
from typing import Callable

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "tools"))
import wheelpin  # noqa: E402  (the one reader of lib/*-wheel.pin)
STORE_ENV = "APP_TEST_LANE_STORE"                   # the store the stack's lake lives in (tools/drillkit/store_stack.py sets it); unset: Delta
CONNECTION_ENV = "APP_TEST_LANE_STORE_CONNECTION"   # a database store's connection (JSON: url/schema/user or hosts/namespace); the password is in its own variable
SOURCES = ("data/testdata", "tools/testdata", "tools/pvgen", "tools/lake", "tools/drishti.py", "tools/build_demo_lakes.py", "tools/demonames.py", "config/demo",
           "modules/*/packs", "modules/*/module.yaml", "config/lakes", "tools/loaders", "tools/packlake.py", "tools/ingest_jsonl.py",
           "tools/dataloadcli.py", "tools/storeload.py", "tools/resolved.py", "tools/entitypath.py", "tools/packgen", "lake/drishti-lake-host/src/main")
DONE = "BUILT"
KEEP = 3


def cache_root(root: Path = ROOT) -> Path:
    return Path(os.environ.get("DRISHTI_LAKE_CACHE") or root / "data" / "tmp" / "lake-cache")


HASH_ENV = "DRISHTI_LAKE_HASH"      # the drill computes the hash once in the real checkout; its copies (no .git) use this value


def source_hash(root: Path = ROOT, sources: tuple[str, ...] = SOURCES) -> str:
    """The hash of the sources: the index's blob ids plus the content of every file edited or added in the working tree.
    ``$DRISHTI_LAKE_HASH`` (set by the drill, computed in the real checkout) wins: a drill's copy is not a repository. Without it, a tree that is not a
    git checkout fails with a message naming the variable, never a hash of something else."""
    given = os.environ.get(HASH_ENV)
    if given:
        return given
    if subprocess.run(["git", "rev-parse", "--git-dir"], cwd=root, capture_output=True, text=True).returncode != 0:
        raise RuntimeError(f"{root} is not a git checkout, so the lake hash cannot be computed here: set {HASH_ENV} (the drill exports it from the real checkout)")
    def git(*a: str) -> str:
        return subprocess.run(["git", *a], cwd=root, capture_output=True, text=True, check=True).stdout
    h = hashlib.sha256(git("ls-files", "-s", "--", *sources).encode())
    h.update(loader_key(root).encode())
    for line in sorted(set(git("ls-files", "-m", "--others", "--exclude-standard", "--", *sources).splitlines())):
        p = root / line
        h.update(line.encode())
        h.update(p.read_bytes() if p.is_file() else b"deleted")
    return h.hexdigest()[:16]


def loader_key(root: Path = ROOT) -> str:
    """What identifies the loader that writes the lake: the pinned Lake version, the wheel pin and the pinned wheel's SHA-256 (``-`` when it is absent),
    and the files (name and size) of a development ``LAKE_CLASSPATH``. Never a built jar's bytes (they differ between two builds of one commit)."""
    parts: list[str] = []
    pom = root / "pom.xml"
    m = re.search(r"<drishti\.lake\.version>([^<]+)</drishti\.lake\.version>", pom.read_text(encoding="utf-8")) if pom.is_file() else None
    parts.append("lake.version=" + (m.group(1) if m else "-"))
    found = wheelpin.pins(root / "lib")
    for name in ["lake", *sorted(n for n in found if n != "lake")]:          # Lake's two lines as they always were, then every other pin's
        pin = found.get(name, root / "lib" / f"{name}-wheel.pin")
        tag = "" if name == "lake" else "." + name
        parts.append(f"pin{tag}=" + (hashlib.sha256(pin.read_bytes()).hexdigest() if pin.is_file() else "-"))
        version = wheelpin.read_pin(pin).get("version")
        dist = wheelpin.DISTRIBUTIONS.get(name, name).replace("-", "_")
        wheel = root / "lib" / "wheels" / f"{dist}-{version}-py3-none-any.whl" if version else None
        parts.append(f"wheel{tag}=" + (hashlib.sha256(wheel.read_bytes()).hexdigest() if wheel and wheel.is_file() else "-"))
    for entry in sorted(filter(None, os.environ.get("LAKE_CLASSPATH", "").split(os.pathsep))):
        f = Path(entry)
        files = sorted(f.rglob("*")) if f.is_dir() else [f]
        for x in files:
            if x.is_file():
                parts.append(f"cp:{x}:{x.stat().st_size}")       # name and size, never the time: reproducible across rebuilds
    return "\n".join(parts)


def _safe(name: str) -> str:
    return "".join(c if c.isalnum() or c in "-_." else "_" for c in name)[:80] + "-" + hashlib.sha1(name.encode()).hexdigest()[:8]


def cached(name: str, build: Callable[[Path], None], root: Path = ROOT, in_place: bool = False) -> Path:
    """The folder of ``name`` for the current sources: ``build(folder)`` runs at most once per hash, under a lock held across processes.

    ``in_place``: the build runs in the final folder, not in ``<name>.building`` renamed afterwards. A lake whose files name each other by
    absolute path (an Iceberg table's metadata and manifests) is not relocatable: renamed, it points at a folder that is gone. The folder
    counts as built only when its ``BUILT`` file is there (written last), so a half-built one is removed and built again."""
    base = cache_root(root) / source_hash(root)
    base.mkdir(parents=True, exist_ok=True)
    folder = base / _safe(name)
    with open(base / f"{folder.name}.lock", "w") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX)
        if not (folder / DONE).exists():
            shutil.rmtree(folder, ignore_errors=True)
            if in_place:
                folder.mkdir()
                try:
                    build(folder)
                    (folder / DONE).write_text(time.strftime("%FT%T\n"), encoding="utf-8")
                except BaseException:
                    shutil.rmtree(folder, ignore_errors=True)
                    raise
                os.utime(base)
                return folder
            scratch = base / f"{folder.name}.building"
            shutil.rmtree(scratch, ignore_errors=True)
            scratch.mkdir()
            try:
                build(scratch)
                (scratch / DONE).write_text(time.strftime("%FT%T\n"), encoding="utf-8")
                scratch.rename(folder)
            finally:
                shutil.rmtree(scratch, ignore_errors=True)
    os.utime(base)                                  # the newest used hashes survive a prune
    return folder


NO_BUILD = "DRISHTI_LAKE_NO_BUILD"      # set by a drill once its gate has built the shared lake: a lane that finds a demo lake missing fails, never builds


def is_built(name: str, root: Path = ROOT) -> bool:
    """Whether ``name`` is cached for the current sources (nothing is built or locked)."""
    return (cache_root(root) / source_hash(root) / _safe(name) / DONE).exists()


def shared_name() -> str:
    """The cache name of the ONE shared lake: every dataset, ending on lane_profile.AS_OF, with its options (the lake of var_stack.shared_cache_folder)."""
    sys.path.insert(0, str(ROOT / "tools"))
    import lane_profile
    store = store_of_stack()
    return "|".join(("", lane_profile.AS_OF, *lane_profile.EXTRA, *((f"store={store}",) if store != "delta" else ())))


def store_of_stack() -> str:
    """The store the stack's lake lives in: ``$APP_TEST_LANE_STORE`` (the store stack harness), else delta."""
    return (os.environ.get(STORE_ENV) or "delta").strip().lower()


def demo_lake(only: str, as_of: str, extra: tuple[str, ...] = (), root: Path = ROOT, python: str = sys.executable) -> Path:
    """The folder of a demo lake of ``only`` ending ``as_of`` (``delta/`` inside), built once per hash by the default fast path (lake demo's parallel Java loader, several tables at a time). ``only``
    empty: every dataset of the saved test data (the full demo lake the sweeps run on, about 3 GB, minutes to build)."""
    store = store_of_stack()
    name = "|".join((only, as_of, *extra, *((f"store={store}",) if store != "delta" else ())))   # the hash of the lake covers its store
    if os.environ.get(NO_BUILD) and not is_built(name, root):
        raise RuntimeError(f"the demo lake '{name}' is not built and {NO_BUILD} is set: a drill builds the shared lake once, at its gate "
                           "(python3 tools/drillkit/lake_cache.py shared); a lane never builds one")

    def build(work: Path) -> None:
        log = work / "BUILD.log"                    # the build's own words (the per-group times too) stay with the lake it built
        cmd = [python, str(root / "tools" / "drishti.py"), "lake", "demo", "--lake", str(work / "delta"), "--data-dir", str(work / "data"),
               "--connectors-dir", str(work / "connectors"), "--as-of", as_of, *(("--only", only) if only else ()), "--no-signal", *extra]
        env = None
        if store != "delta":                        # the lake files of the store: the lake's own folder holds them, the server reads the same (lane_profile.env)
            sys.path.insert(0, str(root / "tools" / "lake"))
            import storelakes
            import json
            lakes = storelakes.prepare(work / "lakes", store, json.loads(os.environ.get(CONNECTION_ENV) or "null"), root / "config" / "lakes")
            env = {**os.environ, "LAKE_LAKES_DIR": str(lakes)}
        with open(log, "w", encoding="utf-8") as fh:
            fh.write(f"{time.strftime('%FT%T')} lake_cache: {' '.join(cmd)}" + (f" (store {store})" if env else "") + "\n")
            fh.flush()
            t0 = time.monotonic()
            r = subprocess.run(cmd, stdout=fh, stderr=subprocess.STDOUT, text=True, cwd=root, timeout=1500 if only else 3600, env=env)
            fh.write(f"{time.strftime('%FT%T')} lake_cache: exit {r.returncode} after {time.monotonic() - t0:.0f} s\n")
        if r.returncode != 0:
            kept = work.parent / (work.name.removesuffix(".building") + ".BUILD-failed.log")     # the scratch folder is removed: the log of a failed build stays beside it
            shutil.copyfile(log, kept)
            raise RuntimeError(f"lake demo failed (its log: {kept}): " + log.read_text(encoding="utf-8")[-800:])
        point_connectors(work / "connectors", work.with_name(work.name.removesuffix(".building")) / "delta")
    return cached(name, build, root, in_place=store == "iceberg")     # an Iceberg lake names its files by absolute path: built where it stays


def point_connectors(folder: Path, lake: Path) -> int:
    """Points the connector files a lake build wrote at ``lake``, where the lake is now: the build writes them while the lake is still in
    its ``<name>.building`` folder, which ``cached`` then renames, so they named a folder that no longer exists (drill of 2026-11-15).
    Every ``<...>.building/delta`` path in them becomes ``lake``. Returns the number of files changed."""
    changed = 0
    for f in sorted(folder.glob("*.yaml")) if folder.is_dir() else []:
        text = f.read_text(encoding="utf-8")
        new = re.sub(r"[^\s;:]+\.building/delta", lambda _m: str(lake), text)
        if new != text:
            f.write_text(new, encoding="utf-8")
            changed += 1
    return changed


def prune(keep: int = KEEP, root: Path = ROOT) -> list[str]:
    """Removes every hash folder but the ``keep`` newest; returns what it removed."""
    base = cache_root(root)
    if not base.is_dir():
        return []
    dirs = sorted((d for d in base.iterdir() if d.is_dir()), key=lambda d: d.stat().st_mtime, reverse=True)
    gone = []
    for d in dirs[keep:]:
        shutil.rmtree(d, ignore_errors=True)
        gone.append(d.name)
    return gone


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n", 1)[0])
    ap.add_argument("cmd", choices=("hash", "build", "prune", "shared", "check"),
                    help="shared: build or find the ONE shared lake (the drill's gate step); check: exit 1 when it is not built")
    ap.add_argument("--only", default="market-risk")
    ap.add_argument("--as-of", default="today")
    ap.add_argument("--keep", type=int, default=KEEP)
    a = ap.parse_args(argv)
    if a.cmd == "hash":
        print(source_hash())
    elif a.cmd == "check":
        if not is_built(shared_name()):
            print(f"lake_cache: the shared lake is not built for hash {source_hash()} (the drill's gate builds it: lake_cache.py shared)", file=sys.stderr)
            return 1
        print(cache_root() / source_hash() / _safe(shared_name()) / "delta")
    elif a.cmd == "shared":
        sys.path.insert(0, str(ROOT / "tools"))
        import lane_profile
        print(demo_lake("", lane_profile.AS_OF, lane_profile.EXTRA) / "delta")
    elif a.cmd == "prune":
        print("\n".join(prune(a.keep)))
    else:
        print(demo_lake(a.only, a.as_of) / "delta")
    return 0


if __name__ == "__main__":
    sys.exit(main())
