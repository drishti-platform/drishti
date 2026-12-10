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
"""Compares answer recordings (the folders the answer recorder writes) and lists the cases whose bits differ.

    answer_diff.py --out <folder> label=<recording> label=<recording> ...

Every pair of recordings is compared case by case (the *.jsonl.gz files, a line per case). A case differs when its canonical line differs.
For each differing case the walk finds where: a floating figure ({"$d": bits}) gives the absolute difference, the relative difference
(|a-b| / max(|a|,|b|)) and the ulps between the two; anything else (structure, text, count, a state's SHA-256) is "exact".
Writes <out>/differences.jsonl (a line per differing case and pair) and <out>/unstable.jsonl (a line per case that differs in any pair:
the pairs, the worst abs/rel/ulps, whether a non-float part differs) and prints the counts.
"""
import gzip
import itertools
import json
import os
import struct
import sys


def bits_to_double(h):
    return struct.unpack(">d", bytes.fromhex(h))[0]


def ordered(h):
    n = int(h, 16)
    return n if n < (1 << 63) else (1 << 63) - n  # monotonic over doubles (sign-magnitude -> two's complement order)


def load(folder):
    cases = {}
    for name in sorted(os.listdir(folder)):
        if not name.endswith(".jsonl.gz"):
            continue
        with gzip.open(os.path.join(folder, name), "rt", encoding="utf-8") as f:
            for line in f:
                d = json.loads(line)
                cases[name[:-9] + "|" + d["case"]] = line.rstrip("\n")
    return cases


def walk(a, b, path, out):
    """Collects (path, kind, abs, rel, ulps) of every leaf where a and b differ."""
    if isinstance(a, dict) and isinstance(b, dict):
        if "$d" in a and "$d" in b:
            if a["$d"] != b["$d"]:
                x, y = bits_to_double(a["$d"]), bits_to_double(b["$d"])
                diff = abs(x - y)
                scale = max(abs(x), abs(y))
                rel = diff / scale if scale else 0.0
                if x != x or y != y or diff != diff:
                    diff, rel = float("nan"), float("nan")
                out.append((path, "double", diff, rel, abs(ordered(a["$d"]) - ordered(b["$d"]))))
            return
        for k in sorted(set(a) | set(b)):
            if k not in a or k not in b:
                out.append((path + "/" + k, "exact", None, None, None))
            else:
                walk(a[k], b[k], path + "/" + k, out)
    elif isinstance(a, list) and isinstance(b, list):
        if len(a) != len(b):
            out.append((path, "exact", None, None, None))
            return
        for i, (x, y) in enumerate(zip(a, b)):
            walk(x, y, "%s[%d]" % (path, i), out)
    elif a != b:
        out.append((path, "exact", None, None, None))


def main(argv):
    if "--out" not in argv:
        print(__doc__)
        return 2
    i = argv.index("--out")
    out_dir = argv[i + 1]
    runs = [a.split("=", 1) for a in argv[:i] + argv[i + 2:]]
    os.makedirs(out_dir, exist_ok=True)
    loaded = {label: load(folder) for label, folder in runs}
    labels = [l for l, _ in runs]
    unstable = {}
    total = {l: len(c) for l, c in loaded.items()}
    with open(os.path.join(out_dir, "differences.jsonl"), "w") as dif:
        for a, b in itertools.combinations(labels, 2):
            ca, cb = loaded[a], loaded[b]
            for key in sorted(set(ca) | set(cb)):
                la, lb = ca.get(key), cb.get(key)
                if la == lb:
                    continue
                rec = {"case": key, "pair": a + " vs " + b}
                if la is None or lb is None:
                    rec["kind"] = "missing in " + (a if la is None else b)
                    leaves = []
                else:
                    leaves = []
                    walk(json.loads(la), json.loads(lb), "", leaves)
                    floats = [l for l in leaves if l[1] == "double"]
                    rec["exactDiffs"] = sum(1 for l in leaves if l[1] == "exact")
                    rec["floatDiffs"] = len(floats)
                    if floats:
                        rec["maxAbs"] = max(l[2] for l in floats)
                        rec["maxRel"] = max(l[3] for l in floats)
                        rec["maxUlps"] = max(l[4] for l in floats)
                    rec["firstPaths"] = [l[0] for l in leaves[:3]]
                dif.write(json.dumps(rec) + "\n")
                u = unstable.setdefault(key, {"case": key, "pairs": [], "exactDiffs": 0, "floatDiffs": 0, "maxAbs": 0.0, "maxRel": 0.0, "maxUlps": 0})
                u["pairs"].append(rec["pair"])
                u["exactDiffs"] = max(u["exactDiffs"], rec.get("exactDiffs", 1))
                u["floatDiffs"] = max(u["floatDiffs"], rec.get("floatDiffs", 0))
                for k in ("maxAbs", "maxRel", "maxUlps"):
                    if rec.get(k) == rec.get(k):  # not NaN
                        u[k] = max(u[k], rec.get(k, 0))
                u.setdefault("firstPaths", rec.get("firstPaths", []))
    worst_rel = 0.0
    with open(os.path.join(out_dir, "unstable.jsonl"), "w") as uf:
        for key in sorted(unstable):
            u = unstable[key]
            u["onlyFloats"] = u["exactDiffs"] == 0
            u["within1e-12"] = u["onlyFloats"] and u["maxRel"] <= 1e-12
            worst_rel = max(worst_rel, u["maxRel"])
            uf.write(json.dumps(u) + "\n")
    print("lines per recording:", total)
    print("cases that differ in some pair:", len(unstable))
    print("of which only floating figures differ:", sum(1 for u in unstable.values() if u["onlyFloats"]))
    print("of which within 1e-12 relative:", sum(1 for u in unstable.values() if u["within1e-12"]))
    print("worst relative difference:", worst_rel)
    by_cat = {}
    for key in unstable:
        by_cat[key.split("|")[0]] = by_cat.get(key.split("|")[0], 0) + 1
    print("by category:", json.dumps(by_cat, sort_keys=True))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
