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

"""Guards G14 to G18 of docs/plans (domain applications, phase 0): the framework's tree knows no domain. Each guard finds today's
violations; ``tools/domain_boundary.baseline`` lists them (one line each, ``<guard> <what>``) and only shrinks: a violation not in the
baseline is NEW (fix it, never add it), a baseline line no longer found is stale (delete it and lower its ceiling in
``tools/domain_boundary.ceilings``).

    G14  root config/, docs/guides/, tools/ and drishti-console/ hold no file owned by a domain (owners: tools/domain_boundary_owners.yaml)
    G15  the framework build depends on no domain artefact (no modules/<domain> in the root pom, none in packaging/dist)
    G16  the kernel starts with no module at all: no kernel project (kernel, compute, net, lake, plugins) depends on a module artefact, and the
         ``kernel`` distribution lists no module (the run itself, and the kernel lane without a module, are the drill's and the test round's)
    G17  the core's source names no word of a module's vocabulary (taken from the module's manifest: engine ids, connectors, packs, hyphenated
         kinds, function words of four letters or more), counted per file
    G18  no module source names a lake, a table path or a store format; no core source names a domain's lake
    G19  no framework file (code, tests, docs, config, data) names a domain application of its own repository (FOREIGN below); the baseline is
         empty and stays so. CHANGELOG.md and RELEASE_NOTES.md, the history of what shipped, are the only files exempt

    python3 tools/domain_boundary.py            # check
    python3 tools/domain_boundary.py --write    # write the baseline from the tree (once, on purpose, in review; ceilings are edited by hand)
"""
from __future__ import annotations

import fnmatch
import re
import sys
from pathlib import Path

import yaml

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent
sys.path.insert(0, str(HERE))
import domain_strings as ds  # noqa: E402

OWNERS = HERE / "domain_boundary_owners.yaml"
BASELINE = HERE / "domain_boundary.baseline"
CEILINGS = HERE / "domain_boundary.ceilings"
GUARDS = ("G14", "G15", "G16", "G17", "G18", "G19")
SKIP_DIRS = {"node_modules", "target", "__pycache__", ".pytest_cache", "vendor"}
MARK = ds.MARK


def _read(p: Path) -> str:
    return p.read_text(encoding="utf-8", errors="ignore")


def _files(base: Path):
    if base.is_file():
        yield base
        return
    for p in sorted(base.rglob("*")):
        if p.is_file() and not (set(p.relative_to(ROOT).parts) & SKIP_DIRS):
            yield p


# ---------------------------------------------------------------- owners and vocabulary

def owners() -> dict[str, list[str]]:
    return (yaml.safe_load(_read(OWNERS)) or {}).get("owners") or {}


def _glob_match(rel: str, pattern: str) -> bool:
    """``**`` crosses folders, ``*`` does not."""
    rx = re.escape(pattern).replace(r"\*\*/", "(?:.*/)?").replace(r"\*\*", ".*").replace(r"\*", "[^/]*")
    return re.fullmatch(rx, rel) is not None


def module_manifests() -> dict[str, dict]:
    out = {}
    for f in sorted((ROOT / "modules").glob("*/module.yaml")):
        try:
            out[f.parent.name] = yaml.safe_load(_read(f)) or {}
        except yaml.YAMLError:
            continue
    return out


def vocabulary(domain_modules: tuple[str, ...] = ("banking", "trading-systems")) -> dict[str, set[str]]:
    """Each domain module's words, read from its manifest: engine ids, connectors, packs, hyphenated kinds, function words (4+ letters)."""
    out: dict[str, set[str]] = {}
    for mid, m in module_manifests().items():
        if mid not in domain_modules:
            continue
        words: set[str] = set()
        c = m.get("compute") or {}
        for e in c.get("engines") or []:
            words.add(str(e.get("id") if isinstance(e, dict) else e))
        words.update(str(x) for x in c.get("connectors") or [])
        packs = m.get("packs")
        words.update(str(x) for x in (packs.get("list") if isinstance(packs, dict) else []) or [])
        for kinds in ((m.get("provides") or {}).get("kinds") or {}).values():
            words.update(str(k) for k in kinds or [] if "-" in str(k))
        for fn in m.get("functions") or []:
            w = str(fn.get("word") if isinstance(fn, dict) else fn)
            if len(w) >= 4 and w.isupper():
                words.add(w)
        out[mid] = {w for w in words if w and w not in GENERIC and not (mid == "trading-systems" and w in ("trading", "trade"))}
    return out


#: manifest words that are also plain English, the statistics function, or the name of a stock module: never counted by themselves (the
#: command-word forms of var, exposure and simm are rule 4's: tools/domain_strings.py)
GENERIC = {"market-data", "var", "exposure", "simm", "market-risk", "counterparty-risk", "PORT", "PLAY", "COLL"}


def _word_regex(words: set[str]) -> re.Pattern | None:
    ws = sorted((w for w in words), key=len, reverse=True)
    if not ws:
        return None
    return re.compile(r"(?<![A-Za-z0-9_-])(?:" + "|".join(re.escape(w) for w in ws) + r")(?![A-Za-z0-9_])")


# ---------------------------------------------------------------- G14

def g14() -> list[str]:
    found = []
    bases = [ROOT / "config", ROOT / "docs" / "guides", ROOT / "tools", ROOT / "drishti-console"]
    own = owners()
    for b in bases:
        for p in _files(b):
            rel = p.relative_to(ROOT).as_posix()
            for dom, pats in own.items():
                if any(_glob_match(rel, pt) for pt in pats):
                    found.append(f"G14 {rel} ({dom})")
                    break
    return found


# ---------------------------------------------------------------- G15

def g15() -> list[str]:
    found = []
    domain = set(owners())
    pom = _read(ROOT / "pom.xml")
    for m in re.findall(r"<module>(modules/[A-Za-z0-9_.-]+)</module>", pom):
        if m.split("/")[1] in domain:
            found.append(f"G15 pom.xml: <module>{m}</module>")
    dist = _read(ROOT / "packaging" / "dist" / "pom.xml")
    for aid in ("drishti-banking", "drishti-compute-banking", "drishti-market-data", "drishti-trading"):
        n = len(re.findall(rf"<artifactId>{re.escape(aid)}</artifactId>", dist))
        if aid != "drishti-market-data" and n:
            found.append(f"G15 packaging/dist/pom.xml: artifact {aid} ({n})")
    for m in sorted(domain):
        n = len(re.findall(rf"modules/{re.escape(m)}\b", dist))
        if n:
            found.append(f"G15 packaging/dist/pom.xml: modules/{m} ({n})")
    return found


# ---------------------------------------------------------------- G16

def g16() -> list[str]:
    found = []
    arts = ("drishti-banking", "drishti-compute-banking", "drishti-trading", "drishti-market-data")
    for sub in ("kernel", "compute", "net", "lake", "plugins"):
        for p in sorted((ROOT / sub).rglob("pom.xml")):
            if set(p.relative_to(ROOT).parts) & SKIP_DIRS:
                continue
            for a in arts:
                if re.search(rf"<artifactId>{re.escape(a)}</artifactId>", _read(p)):
                    found.append(f"G16 {p.relative_to(ROOT).as_posix()}: depends on {a}")
    kernel = yaml.safe_load(_read(ROOT / "config" / "distributions" / "kernel.yaml")) or {}
    for m in kernel.get("modules") or []:
        found.append(f"G16 config/distributions/kernel.yaml: lists module {m}")
    return found


# ---------------------------------------------------------------- G17

def g17() -> list[str]:
    words: set[str] = set()
    for ws in vocabulary().values():
        words |= ws
    rx = _word_regex(words)
    found = []
    if rx is None:
        return found
    for p in ds.core_files():
        n = sum(len(rx.findall(l)) for l in _read(p).splitlines() if MARK not in l)
        if n:
            found.append(f"G17 {p.relative_to(ROOT).as_posix()} ({n})")
    return found


# ---------------------------------------------------------------- G18

#: a store format, a table path, a storage scheme (module code asks the kernel by kind and never names where or how a table is kept)
STORE = re.compile(r"""(?x)
    \bDeltaTable\b | \bDeltaLog\b | \bIcebergTable\b | org\.apache\.iceberg | io\.delta | \bParquet(?:Writer|Reader|FileReader|FileWriter)\b
    | /delta/ | /iceberg/ | \bs3a?://""")


def lake_names() -> dict[str, str]:
    """Each lake definition file's name to its owner (a domain's own lake) or "" (a kernel or shared lake)."""
    own = owners()
    out = {}
    for f in sorted((ROOT / "config" / "lakes").glob("*.yaml")):
        rel = f.relative_to(ROOT).as_posix()
        out[f.stem] = next((d for d, pats in own.items() if any(_glob_match(rel, pt) for pt in pats)), "")
    for d in own:
        for f in sorted((ROOT / "modules" / d).rglob("lakes/*.yaml")) if (ROOT / "modules" / d).is_dir() else []:
            out.setdefault(f.stem, d)
    return out


def _module_sources(mid: str):
    base = ROOT / "modules" / mid
    for p in _files(base):
        rel = p.relative_to(base).parts
        if rel[0] in ("packs", "docs", "data", "elements") or p.suffix not in (".java", ".py", ".js", ".html"):
            continue
        if "src" in rel and "test" in rel[rel.index("src") + 1:rel.index("src") + 2]:
            continue
        yield p


def g18() -> list[str]:
    found = []
    lakes = lake_names()
    all_lakes = sorted(l for l in lakes if l not in ("demo",))
    lake_rx = re.compile(r"(?<![A-Za-z0-9_-])(?:" + "|".join(re.escape(l) for l in all_lakes) + r")(?![A-Za-z0-9_-])") if all_lakes else None
    for mid in sorted(m for m in module_manifests()):
        for p in _module_sources(mid):
            n = 0
            for l in _read(p).splitlines():
                if MARK in l:
                    continue
                n += len(STORE.findall(l)) + (len(lake_rx.findall(l)) if lake_rx else 0)
            if n:
                found.append(f"G18 {p.relative_to(ROOT).as_posix()} ({n})")
    domain_lakes = sorted(l for l, o in lakes.items() if o)
    drx = re.compile(r"(?<![A-Za-z0-9_-])(?:" + "|".join(re.escape(l) for l in domain_lakes) + r")(?![A-Za-z0-9_-])") if domain_lakes else None
    if drx:
        for p in ds.core_files():
            n = sum(len(drx.findall(l)) for l in _read(p).splitlines() if MARK not in l)
            if n:
                found.append(f"G18 {p.relative_to(ROOT).as_posix()} names a domain lake ({n})")
    return found


# ---------------------------------------------------------------- G19

#: the vocabulary of the applications that live in their own repositories (the framework is the mothership and names none of them)
FOREIGN = re.compile(r"genomic|helixlab|genomicist", re.IGNORECASE)
FOREIGN_EXEMPT = {"CHANGELOG.md", "RELEASE_NOTES.md", "tools/domain_boundary.py", "tools/test_domain_boundary.py"}


def _tracked() -> list[Path]:
    import subprocess
    try:
        out = subprocess.run(["git", "-C", str(ROOT), "ls-files", "-z"], capture_output=True, check=True).stdout.decode("utf-8", "ignore")
        return [ROOT / f for f in out.split("\0") if f]
    except (OSError, subprocess.CalledProcessError):
        return [p for p in _files(ROOT)]


def g19() -> list[str]:
    found = []
    for p in _tracked():
        rel = p.relative_to(ROOT).as_posix()
        if rel in FOREIGN_EXEMPT or not p.is_file() or p.stat().st_size > 5_000_000:
            continue
        try:
            raw = p.read_bytes()
        except OSError:
            continue
        if b"\0" in raw[:4096]:
            continue
        n = len(FOREIGN.findall(raw.decode("utf-8", "ignore")))
        if n or FOREIGN.search(rel):
            found.append(f"G19 {rel} ({n})")
    return found


# ---------------------------------------------------------------- the baseline

def found() -> list[str]:
    return sorted(set(g14() + g15() + g16() + g17() + g18() + g19()))


def baseline() -> list[str]:
    return [l.strip() for l in _read(BASELINE).splitlines() if l.strip() and not l.startswith("#")] if BASELINE.exists() else []


def ceilings() -> dict[str, int]:
    out = {}
    for l in _read(CEILINGS).splitlines() if CEILINGS.exists() else []:
        if l.strip() and not l.startswith("#"):
            k, v = l.split("=")
            out[k.strip()] = int(v)
    return out


def diff(now: list[str], base: list[str]) -> tuple[list[str], list[str]]:
    return sorted(set(now) - set(base)), sorted(set(base) - set(now))


def problems(now: list[str], base: list[str], ceil: dict[str, int]) -> list[str]:
    added, stale = diff(now, base)
    bad = [f"NEW: {l} (fix it; the baseline never takes new lines)" for l in added]
    bad += [f"STALE: {l} (no longer found: delete it from tools/domain_boundary.baseline and lower its ceiling)" for l in stale]
    for g in GUARDS:
        n = sum(1 for l in base if l.startswith(g + " "))
        if ceil.get(g) != n:
            bad.append(f"{g}: the baseline has {n} lines, its ceiling says {ceil.get(g)} (tools/domain_boundary.ceilings; the ceiling only goes down)")
    return bad


HEADER = ("# Today's violations of guards G14 to G19 (tools/domain_boundary.py). The list only shrinks: a NEW violation is fixed, never added here.\n")


def main(argv: list[str]) -> int:
    now = found()
    if "--write" in argv:
        BASELINE.write_text((ROOT / "config" / "license-header.txt").read_text(encoding="utf-8").strip().replace("\n", "\n# ").join(["# ", "\n\n"])
                            .replace("# \n", "#\n") + HEADER + "\n".join(now) + "\n", encoding="utf-8")
        counts = {g: sum(1 for l in now if l.startswith(g + " ")) for g in GUARDS}
        print(f"wrote {BASELINE.relative_to(ROOT)}: " + ", ".join(f"{g}={n}" for g, n in counts.items()))
        return 0
    bad = problems(now, baseline(), ceilings())
    for b in bad:
        print(b)
    print(f"{len(now)} violations (baseline {len(baseline())})" if not bad else f"{len(bad)} problems")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
