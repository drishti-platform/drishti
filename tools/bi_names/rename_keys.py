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
"""Apply the settings-key part of bi-renames.yaml (slices S3 and S4) to one repository: the settings keys (analytics, items, model and Rupaka's
ai and report keys), the console keys, the environment names of all of them and the test harness names (DRISHTI_BI_*_PORT, DRISHTI_BI_DELTA_ROOT); a retired name is only reported (the code that read it goes by hand).

    rename_keys.py --repo <path> [--write] [--remaining] [--table bi-renames.yaml]

Default is a dry run: counts per rule, nothing changes.
--write   rewrites every tracked text file (Java, YAML, ini, Python, JS, XML, docs); idempotent (a second run changes nothing).
--remaining   changes nothing; exits 1 if an old name of this slice remains outside the allowlist (check_skip_paths).

What it never touches: meter names (the 20 `drishti.bi.*` meters are wire names: dashboards read them) and browser-storage keys
(`drishti.bi.designer.hideFilters`, `drishti.bi.catalogue.tab.*`, `drishti.bi.studio.*`: kind browser-storage in the table).
The one spelling that is both a setting family and a meter, `drishti.bi.query`, is left alone where a meter API names it.
"""
import argparse
import os
import re
import sys

try:
    import yaml
except ImportError:  # the console interpreter has it; no installs here
    sys.exit("PyYAML missing: run with the console interpreter (DRISHTI_PYTHON)")

import rename  # git_files, read_text: the same file rules as the package tool

HERE = os.path.dirname(os.path.abspath(__file__))
OWNERS = ("analytics", "items", "model", "rupaka")           # who reads a key: the framework's capabilities and the Rupaka module
SERVER_OWNERS = ("analytics", "items", "model")             # the owners whose environment variables the SERVER reads (Rupaka's are the console's)
#: the one family head that is also a meter name: left alone where a meter API names it
AMBIGUOUS = {"drishti.bi.query"}
METER_CONTEXT = re.compile(r"(?:builder|find|get|counter|timer|gauge|summary)\(\s*\"$")
SERVER_TOKEN = re.compile(r"(?:(?<=-D)|(?<![A-Za-z0-9_.]))drishti\.bi\.[a-z][A-Za-z0-9-]*(?:\.[A-Za-z][A-Za-z0-9-]*)*")
CONSOLE_TOKEN = re.compile(r"(?<![A-Za-z0-9_./-])bi\.[a-z][a-z0-9_]*(?:\.[a-z][a-z0-9_]*)*(?![A-Za-z0-9_-])")
ENV_TOKEN = re.compile(r"(?<![A-Za-z0-9_])DRISHTI_BI_[A-Z0-9_]+(?![A-Za-z0-9_])")


class Keys:
    def __init__(self, path):
        d = yaml.safe_load(open(path, encoding="utf-8"))
        k = d["keys"]
        self.skip = tuple(d["allowlist"]["check_skip_paths"])
        self.exact, self.heads, self.kept, self.retired, self.console = {}, {}, set(), set(), {}
        self.harness = {}                                     # DRISHTI_BI_*_PORT, DRISHTI_BI_DELTA_ROOT: names of the test stacks, not settings (never refused)
        self.server_env, self.console_env = {}, {}
        for r in k["server"]:
            if r["kind"] == "metric":
                self.kept.add(r["old"])
            elif r.get("owner") == "retired":
                self.retired.add(r["old"])
            elif r.get("owner") in OWNERS and r["kind"] == "key":
                self.exact[r["old"]] = r["new"]
            elif r.get("owner") in OWNERS and r["kind"] == "family":
                self.heads[r["old"].rsplit(".", 1)[1]] = r["new"]
        for r in k["console"]:
            if r.get("owner") == "retired":
                self.retired.add(r["old"])
            else:
                self.exact[r["old"]] = r["new"]
                self.console[r["old"]] = r["new"]
        for r in k["env"]:
            if r.get("owner") == "retired":
                self.retired.add(r["old"])
            elif r["kind"] == "env" and r.get("owner") in OWNERS:
                self.exact[r["old"]] = r["new"]               # a rupaka ENV row is a console setting's variable
                (self.server_env if r.get("owner") in SERVER_OWNERS else self.console_env)[r["old"]] = r["new"]
            elif r["kind"] == "harness":
                self.exact[r["old"]] = r["new"]
                self.harness[r["old"]] = r["new"]

    def map(self, token):
        """The new spelling of a key, or None when the token stays (a meter, a Rupaka key, retired, unknown)."""
        if token in self.kept or token in self.retired:
            return None
        if token in self.exact:
            return self.exact[token]
        if token.startswith("drishti.bi."):
            head, _, rest = token[len("drishti.bi."):].partition(".")
            if head in self.heads:
                return self.heads[head] + ("." + rest if rest else "")
        return None


def skipped(f, T):
    return any(f == s or f.startswith(s) for s in T.skip) or f.startswith(("vendor/", "node_modules/")) or "/node_modules/" in f or "/vendor/" in f


def rewrite(text, T, stats):
    def server(m):
        tok = m.group(0)
        new = T.map(tok)
        if new is None or (tok in AMBIGUOUS and METER_CONTEXT.search(text[max(0, m.start() - 24):m.start()])):
            return tok
        stats["server"] = stats.get("server", 0) + 1
        return new

    def console(m):
        new = T.console.get(m.group(0))
        if new is None:
            return m.group(0)
        stats["console"] = stats.get("console", 0) + 1
        return new

    def env(m):
        new = T.exact.get(m.group(0))
        if new is None:
            return m.group(0)
        stats["env"] = stats.get("env", 0) + 1
        return new

    return ENV_TOKEN.sub(env, CONSOLE_TOKEN.sub(console, SERVER_TOKEN.sub(server, text)))


def run(repo, T, write):
    stats, files = {}, 0
    for f in rename.git_files(repo):
        if skipped(f, T):
            continue
        path = os.path.join(repo, f)
        t = rename.read_text(path)
        if t is None:
            continue
        s = {}
        new = rewrite(t, T, s)
        if new != t:
            files += 1
            for k, v in s.items():
                stats[k] = stats.get(k, 0) + v
            if write:
                open(path, "w", encoding="utf-8", newline="").write(new)
    print(f"{repo}: {sum(stats.values())} hit(s) in {files} file(s) ({', '.join(f'{k} {v}' for k, v in sorted(stats.items())) or 'none'}){'' if write else ' [dry run]'}")
    return 0


def check(repo, T):
    bad = []
    for f in rename.git_files(repo):
        if skipped(f, T):
            continue
        t = rename.read_text(os.path.join(repo, f))
        if t is None:
            continue
        for i, line in enumerate(t.splitlines(), 1):
            if rewrite(line, T, {}) != line:
                bad.append((f, i, line.strip()[:140]))
    for f, i, s in bad[:100]:
        print(f"{f}:{i}: {s}")
    print(f"check: {len(bad)} old key hit(s) in {repo}")
    return 1 if bad else 0


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--repo", required=True)
    p.add_argument("--table", default=os.path.join(HERE, "bi-renames.yaml"))
    p.add_argument("--write", action="store_true")
    p.add_argument("--remaining", action="store_true")
    a = p.parse_args(argv)
    T = Keys(a.table)
    return check(a.repo, T) if a.remaining else run(a.repo, T, a.write)


if __name__ == "__main__":
    sys.exit(main())
