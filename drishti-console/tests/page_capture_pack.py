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


"""Builds the SMALL committed capture set (i9d lane D3) from the full local recording.

The full recording (the page walk's captures with the extra pages of test_page_capture_extra_browser.py and the synthetic ones of page_capture_synth.py: about 90 pages, 40 MB, the page as the
console drew it included) is never committed. ``COMMITTED`` names the one or two representative pages of each family; this script copies
exactly those into ``tests/fixtures/pages/<template>.json.gz`` (gzipped JSON), with:

- the settings reduced to the theme, and the shell model kept whole only for the pages of the shell family (``SHELL_PAGES``; every other page keeps
  the brand and the inputs the chrome reads), because the shell model is the same on every page and dominates the size;
- this machine's home folder replaced by ``/home/user`` in every text (a capture holds paths the server printed).

    python drishti-console/tests/page_capture_pack.py <full recording folder>      # the whole budget: under 3 MB (BUDGET_BYTES)

Refreshing the full recording is one command (see page_capture.py); then run this script and the shadow tests in record mode."""
from __future__ import annotations

import gzip
import json
import os
import re
import sys
from pathlib import Path

import page_capture as CAP

BUDGET_BYTES = 3 * 1024 * 1024
#: family -> the representative pages kept in the repository (capture template names)
COMMITTED = {
    "state-pages": ["confirm_post.html", "explain.html", "terminal/notfound.html"],
    "terminal-lists": ["terminal/search.html", "terminal/form_index.html"],
    "help": ["help/index.html", "help/section.html"],
    "personal": ["reports.html", "alerts_all.html"],
    "admin": ["admin/users.html", "admin/tokens.html"],
    "auth-embed": ["auth/login.html", "embed/sign_in.html"],
    "genui": ["genui/ask.html", "genui/boards.html"],
    "bi": ["bi/usage.html", "bi/runs_admin.html"],
    "build-designer": ["build/new.html", "build/home.html"],
    "banking": ["terminal/var_reports.html", "admin/scopes.html"],
}
#: the pages whose chrome the shell family compares (they keep the whole shell model): the full top bar, the Admin tabs, the BI rail
SHELL_PAGES = ["terminal/home.html", "admin/users.html", "bi/workspace.html"]


def slim(cap: dict, keep_shell: bool) -> dict:
    out = dict(cap)
    ctx = dict(out.get("context") or {})
    if "settings" in ctx:
        ctx["settings"] = {"theme": (ctx["settings"] or {}).get("theme")}
    out["context"] = ctx
    shell = dict(out.get("shell") or {})
    if not keep_shell:
        shell = {"brand": shell.get("brand") or {}, "mode": shell.get("mode"), "inputs": shell.get("inputs") or {}}
    out["shell"] = shell
    return out


def scrub(text: str) -> str:
    return re.sub(r"/home/[A-Za-z0-9_.-]+", "/home/user", text)


def pack(source: Path, target: Path = CAP.FIXTURES) -> int:
    have = CAP.captured(source)
    wanted = {t for ts in COMMITTED.values() for t in ts} | set(SHELL_PAGES)
    target.mkdir(parents=True, exist_ok=True)
    for old in list(target.glob("*.json.gz")) + list(target.glob("*.json")):
        old.unlink()
    total = 0
    for t in sorted(wanted):
        if t not in have:
            print(f"not in the recording: {t}", file=sys.stderr)
            continue
        body = scrub(json.dumps(slim(have[t], t in SHELL_PAGES), sort_keys=True, ensure_ascii=False, separators=(",", ":")))
        f = target / (CAP.file_name(t)[:-len(".json")] + ".json.gz")
        f.write_bytes(gzip.compress(body.encode("utf-8"), 9, mtime=0))
        total += f.stat().st_size
        print(f"{f.name:48} {f.stat().st_size // 1024:6} KB")
    print(f"total {total / 1024 / 1024:.2f} MB (budget {BUDGET_BYTES / 1024 / 1024:.0f} MB)")
    return total


if __name__ == "__main__":
    folder = Path(sys.argv[1] if len(sys.argv) > 1 else os.environ.get(CAP.ENV, ""))
    pack(folder)
