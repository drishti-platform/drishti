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
"""Generate the `keys` part of bi-renames.yaml from the code (decision 2 of i11a-bi-names-decisions.md).

Usage: gen_keys.py [--console-config FILE] <repo-dir> [<repo-dir> ...] > keys.yaml        (counts go to stderr; FILE is the console's settings tree: its `bi:` leaves are the console keys)

Sources scanned: every tracked text file of the given repositories except CHANGELOG.md / RELEASE_NOTES.md (history).
 - server keys   drishti.bi.<tail>        (code, application.yaml, CONFIGURATION.md, guides, tests)
 - console keys  bi.<tail> from the file --console-config names (a settings tree; the leaves are the keys)
 - environment   DRISHTI_BI_<TAIL>
The prefix follows the reader, the tail never changes (decision 2). A token that is the head of other tokens is a
`family`; micrometer names are `metric` (wire, kept); browser-storage names are `browser` (stored, kept).
"""
import re
import subprocess
import sys
from collections import OrderedDict

SKIP_FILES = ("CHANGELOG.md", "RELEASE_NOTES.md")
ANALYTICS = {"query", "exec", "plan", "live", "refresh", "sql", "transform", "runs", "sq", "cache", "admission",
             "layer", "parity", "expr"}
ITEMS = {"dir", "watch", "folder-refresh", "workspace-creation", "max-body-bytes", "versions-keep", "usage-days",
         "recent", "list-limit", "store", "store-list-ttl", "governance"}
RUPAKA = {"ai", "report", "studio", "designer", "catalogue", "python", "fragment", "refusals", "foundation"}
# micrometer meters: wire names (monitoring dashboards read them); kept (decision 4: wire names are kept)
METRICS = {"cache.requests", "python", "sq.active", "sq.lag.seconds", "sq.mode", "query", "query.rows",
           "admission.wait", "refusals", "fragment", "layer.rebuild", "runs.queue", "runs.running",
           "runs.submitted", "runs.finished", "runs.inline", "runs.reuse", "runs.seconds", "runs.estimate.ratio",
           "runs.cancel.release", "runs.store.bytes"}
# the meter and the setting share one spelling: the exact token is the meter only where the setting does not exist
SETTING_WINS = {"runs.store", "query"}
# documented only in history or docs of removed features: no code reads them
GONE = {"migrate.on-start": "boards migration finished in 2.x; no reader",
        "poc": "Rupaka proof of concept removed in 2.2", "poc.enabled": "Rupaka proof of concept removed in 2.2",
        "expr.legacy": "old expression syntax refused since 2.x; no reader"}
# keys with an explicit owner that the first-segment rule does not give
OWNER = {"enabled": ("retired", None), "mq": ("model", "drishti.model.mq"), "layer.rebuild": ("kept", None)}
HARNESS_ENV = {"SERVER_PORT", "CONSOLE_PORT", "GOV_SERVER_PORT", "GOV_CONSOLE_PORT", "LIVE_SERVER_PORT",
               "LIVE_CONSOLE_PORT", "REPORT_SERVER_PORT", "REPORT_CONSOLE_PORT", "DELTA_ROOT"}


def tracked_text(repo):
    out = subprocess.run(["git", "-C", repo, "ls-files", "-z"], capture_output=True).stdout.decode().split("\0")
    for f in filter(None, out):
        if f.endswith(SKIP_FILES) or f.startswith("docs/archive/"):
            continue
        try:
            b = open(f"{repo}/{f}", "rb").read()
        except OSError:
            continue
        if b"\0" in b[:4096]:
            continue
        yield f, b.decode("utf-8", "replace")


def owner_of(tail):
    if tail in OWNER:
        return OWNER[tail]
    first = tail.split(".")[0]
    if first == "mq":
        return "model", "drishti.model." + tail
    if first in ANALYTICS:
        return "analytics", "drishti.analytics." + tail
    if first in ITEMS or tail in ITEMS:
        return "items", "drishti.items." + tail
    if first in RUPAKA:
        return "rupaka", "drishti.rupaka." + tail
    return "unassigned", None


def reader(repo):
    """A repository as the readers list names it: the framework and Rupaka by name, any application as `the-application`."""
    return repo if repo in ("drishti", "drishti-rupaka") else "the-application"


def main(args):
    console_config = None
    if args and args[0] == "--console-config":
        console_config, args = args[1], args[2:]
    repos = args
    srv, env, camel = {}, {}, {}
    console = OrderedDict()
    rx = re.compile(r"drishti\.bi\.([a-z][a-z0-9]*(?:[.\-][a-z0-9]+)*)(?![A-Za-z0-9_])")
    rxc = re.compile(r"drishti\.bi\.[A-Za-z.]*[A-Z][A-Za-z.]*")
    rxe = re.compile(r"DRISHTI_BI_([A-Z0-9_]+)")
    for repo in repos:
        for f, t in tracked_text(repo):
            for m in rx.finditer(t):
                srv.setdefault(m.group(1), set()).add(repo.rstrip("/").split("/")[-1])
            for m in rxc.finditer(t):
                camel.setdefault(m.group(0), set()).add(f)
            for m in rxe.finditer(t):
                env.setdefault(m.group(1), set()).add(repo.rstrip("/").split("/")[-1])
        cf = console_config or ""
        try:
            import yaml
            tree = yaml.safe_load(open(cf, encoding="utf-8"))["bi"]
        except (OSError, KeyError, ImportError):
            tree = None
        if tree:
            def walk(x, p):
                for k, v in x.items():
                    if isinstance(v, dict):
                        walk(v, p + k + ".")
                    else:
                        console[p + k] = 1
            walk(tree, "bi.")
    families = {k for k in srv for o in srv if o != k and o.startswith(k + ".") and o not in METRICS}
    lines, counts = [], {"key": 0, "family": 0, "metric": 0, "retired": 0, "gone": 0}
    lines.append("keys:   # server: drishti.bi.<tail>; reader decides the new prefix (decision 2); every old name is refused at start")
    lines.append("  server:")
    for tail in sorted(srv):
        old = "drishti.bi." + tail
        if tail.endswith("-") or tail.endswith("."):
            continue
        if tail in GONE:
            lines.append(f"    - {{ old: {old}, kind: gone, note: \"{GONE[tail]}\" }}")
            counts["gone"] += 1
            continue
        if tail in METRICS and tail not in SETTING_WINS:
            lines.append(f"    - {{ old: {old}, kind: metric, new: kept, note: \"micrometer meter name (wire, kept)\" }}")
            counts["metric"] += 1
            continue
        who, new = owner_of(tail)
        if tail in families:
            if who == "unassigned":
                who, new = owner_of(tail + ".x")
                new = new[:-2] if new else None
            also = ", also_metric: true" if tail in METRICS else ""
            lines.append(f"    - {{ old: {old}, kind: family, owner: {who}, new: {new}{also} }}")
            counts["family"] += 1
            continue
        if who == "retired":
            lines.append(f"    - {{ old: {old}, kind: key, owner: retired, new: retired, "
                         f"note: \"no successor: the rupaka module switch is the one way (BEHAVIOUR CHANGE, owner OK)\" }}")
            counts["retired"] += 1
            continue
        extra = ""
        if tail in ("parity.record", "foundation.record"):
            extra = ", test: true"
        lines.append(f"    - {{ old: {old}, kind: key, owner: {who}, new: {new}{extra}"
                     f", readers: [{', '.join(sorted(reader(r) for r in srv[tail]))}] }}")
        counts["key"] += 1
    lines.append("  console:   # the console settings block `bi:` (leaves); the prefix follows the reader: Rupaka's console part")
    for k in console:
        if k == "bi.enabled":
            lines.append(f"    - {{ old: {k}, kind: key, owner: retired, new: retired, note: \"no successor: the rupaka module switch\" }}")
        else:
            lines.append(f"    - {{ old: {k}, kind: key, owner: rupaka, new: rupaka.{k[3:]} }}")
    lines.append("  env:   # DRISHTI_BI_<TAIL> -> DRISHTI_<OWNER>_<TAIL> (the env name of a setting follows its key; harness ports follow Rupaka)")
    skeys = {t: owner_of(t) for t in srv}
    for tail in sorted(env):
        old = "DRISHTI_BI_" + tail
        if tail in HARNESS_ENV:
            lines.append(f"    - {{ old: {old}, kind: harness, owner: rupaka, new: DRISHTI_RUPAKA_{tail}, note: \"test/stack port or data root, not a setting\" }}")
            continue
        if tail == "ENABLED":
            lines.append(f"    - {{ old: {old}, kind: env, owner: retired, new: retired }}")
            continue
        lowered = tail.lower().replace("_", "-")
        cand = [t for t in srv if t.replace(".", "-") == lowered or t.replace(".", "-").startswith(lowered + "-")]
        cons = [c for c in console if c[3:].replace(".", "-").replace("_", "-") == lowered]
        if tail == "NODE":
            who, newk = "analytics", "drishti.analytics.exec.node"
        elif cons:
            who, newk = "rupaka", "rupaka." + cons[0][3:]
        elif cand:
            who, newk = owner_of(sorted(cand)[0])
        else:
            who, newk = owner_of(lowered.replace("-", ".", 1))
        newenv = "DRISHTI_" + (who.upper()) + "_" + tail if who not in ("unassigned", "retired") else None
        lines.append(f"    - {{ old: {old}, kind: env, owner: {who}, new: {newenv} }}")
    lines.append("  browser:   # camelCase names are browser-storage keys (stored in the user's browser; kept)")
    for c in sorted(camel):
        lines.append(f"    - {{ old: {c}, kind: browser-storage, new: kept }}")
    print("\n".join(lines))
    print(f"server tokens {len(srv)} (leaf keys {counts['key']}, families {counts['family']}, metrics {counts['metric']}, "
          f"retired {counts['retired']}, gone {counts['gone']}); console keys {len(console)}; env {len(env)}; "
          f"browser-storage {len(camel)}", file=sys.stderr)
    unassigned = sorted(t for t in srv if owner_of(t)[0] == "unassigned" and t not in METRICS and t not in GONE
                        and not t.endswith(("-", ".")))
    if unassigned:
        print("UNASSIGNED:", " ".join(unassigned), file=sys.stderr)


if __name__ == "__main__":
    main(sys.argv[1:])
