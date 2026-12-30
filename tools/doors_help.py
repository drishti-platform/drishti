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

"""The Help rows of the doors check (tools/doors_check.py; plans/s15-help-doors-rows.md): every Help page, anchor, F1 target, HELP <WORD>,
tool and download a person is offered (``GET /help/api/targets`` as that person) opens; a module's Help that is not the person's answers 404;
the Administer guides open by direct link for an ordinary person while their section stays hidden; and, asked for (``--hot <module>``), a
module switched off takes its Help with it and brings it back when switched on. Stdlib only, like the check."""
from __future__ import annotations

import json
import re
import time
import urllib.parse

#: the Administer guides a plain person opens by direct link (a guide's roles: are a secret, not a gate); their section and the capability
#: statement are not offered to them (404). From the Help design (plans/s15-help-doors-rows.md, 2026-12-30).
ADMINISTER = ("deployment-qa", "configuration", "configuration-how", "configuration-server", "configuration-connector-settings",
              "configuration-settings", "configuration-engines", "configuration-connectors", "configuration-packs", "configuration-variables",
              "admin", "table-catalogue", "data-guide", "docs-tutorials-15-connect-your-data", "stores-guide", "stores-aerospike", "stores-delta",
              "stores-files", "stores-iceberg", "stores-locations", "stores-memory", "stores-postgresql", "data-lake-guide", "load-guides",
              "load-market-data", "load-gleif", "load-funds", "load-us-equities", "load-central-banks", "load-national-statistics", "load-oecd",
              "load-world-economy", "load-world-development", "load-official-news", "load-news-and-markets", "load-gdelt-events", "loaders",
              "loaders-external", "loaders-news", "loaders-common", "operations", "operations-start", "operations-monitor",
              "operations-production", "cluster", "docs-tutorials-22-a-cluster-of-three", "benchmark")
NOT_OFFERED = ("/help/section/administer", "/help/capability-statement")
ANCHOR = re.compile(r'<a\b[^>]*href="(/help/[^"#?]*)#([^"]+)"')
#: links that leave Help on purpose are never followed as anchors: the licence and repository files drawn as text
LEAVES = re.compile(r"/help/(?:LICENSE|repo/)", re.I)


def targets(o) -> tuple[int, dict | None]:
    """The person's Help targets (``/help/api/targets``): (status, document or None)."""
    c, _, b = o.call(o.console + "/help/api/targets")
    try:
        return c, json.loads(b) if c == 200 else None
    except ValueError:
        return c, None


def _ok(o, address: str) -> tuple[bool, int, str, str]:
    c, url, body = o.page(address)
    landed = url.replace(o.console, "")
    if c != 200:
        return False, c, f"HTTP {c} at {landed}", body
    if "data-unavailable" in body:
        return False, c, f"{landed} draws a dead link (data-unavailable)", body
    return True, c, "", body


def rows(o, who, t, mine: dict, everyone: dict | None = None) -> None:
    """The Help rows for one person: ``mine`` is their targets; ``everyone`` the administrator's (for what must be refused to them)."""
    label = who.label
    bodies: dict[str, str] = {}
    for p in mine.get("pages") or []:
        ok, c, why, body = _ok(o, p)
        bodies[p] = body if ok else ""
        t.add(label, "help", "help-pages", p, p, ok, c, why)
    checked = set()
    for p, body in list(bodies.items()):
        for target, anchor in ANCHOR.findall(body):
            if LEAVES.search(target) or (target, anchor) in checked:
                continue
            checked.add((target, anchor))
            if target not in bodies:
                c, _, b = o.page(target)
                bodies[target] = b if c == 200 else ""
            ok = f'id="{anchor}"' in bodies[target]
            t.add(label, "help", "help-anchors", f"{p} -> {target}#{anchor}", target + "#" + anchor, ok, 200, f"{target} has no id=\"{anchor}\"")
    for screen, where in sorted((mine.get("contextual") or {}).items()):
        page, _, anchor = where.partition("#")
        ok, c, why, body = _ok(o, page)
        if ok and anchor and f'id="{anchor}"' not in body:
            ok, why = False, f"{page} has no id=\"{anchor}\""
        t.add(label, "help", "help-f1", screen, where, ok, c, why)
        ok, c, why, _ = _ok(o, "/help/context/" + urllib.parse.quote(screen))
        t.add(label, "help", "help-f1", screen + " (context)", "/help/context/" + screen, ok, c, why)
    for word in sorted(mine.get("words") or {}):
        c, url, _ = o.page("/go?q=" + urllib.parse.quote(f"HELP {word} <GO>"))
        landed = url.replace(o.console, "")
        t.add(label, "help", "help-words", "HELP " + word, "/go?q=HELP " + word, c == 200 and landed.startswith("/help/"), c,
              f"HELP {word} landed on {landed} (HTTP {c})")
    for p in list(mine.get("tools") or []) + list(mine.get("downloads") or []):
        c, url, body = o.page(p)
        ok = c == 200 and (not p.endswith(".pdf") or body.startswith("%PDF"))
        t.add(label, "help", "help-tools", p, p, ok, c, f"HTTP {c} at {url.replace(o.console, '')}" + ("" if c != 200 else ": not a PDF"))
    if everyone is None or who.admin:
        return
    theirs = set(mine.get("pages") or [])
    others = [p for p in everyone.get("pages") or [] if p not in theirs and p.rsplit("/", 1)[-1] not in ADMINISTER and p not in NOT_OFFERED]
    module_pages = [p for p in others if "/help/section/module-" in p or "/help/module-" in p]
    for p in (module_pages or others)[:1]:
        c, url, _ = o.page(p)
        t.add(label, "help", "help-off", p, p, c == 404, c, f"a Help page not offered to this person answers HTTP {c}, not 404", "not-for-you")
    if who.label.startswith("role:"):
        for slug in ADMINISTER:
            ok, c, why, _ = _ok(o, "/help/" + slug)
            t.add(label, "help", "help-admin", slug, "/help/" + slug, ok, c, why)
        for p in NOT_OFFERED:
            c, _, _ = o.page(p)
            t.add(label, "help", "help-admin", p, p, c == 404, c, f"{p} is offered to an ordinary person (HTTP {c}), not 404", "not-for-you")


def module_pages(doc: dict | None, module: str) -> list[str]:
    """A module's own Help pages among a person's targets (its section and its guides, named after it)."""
    return [p for p in (doc or {}).get("pages") or [] if p == f"/help/section/module-{module}" or p.startswith(f"/help/module-{module}")]


def hot(admin, o, who, t, module: str, wait: float = 90.0, step: float = 3.0) -> None:
    """help-module-hot: switch ``module`` off as the administrator (``admin`` holds the server token), its Help leaves the person's targets
    and its pages answer 404; switch it on again, its Help is offered again. The module is always switched back on."""
    label = who.label
    before = module_pages(targets(o)[1], module)
    t.add(label, module, "help-module-hot", "offered", f"/help/section/module-{module}", bool(before), 200, f"{module}'s Help is not offered while it is on")
    if not before:
        return
    c, _ = admin.api("/api/v1/admin/modules", {"module": module, "enabled": False}, "POST")
    try:
        gone, left = False, before
        until = time.monotonic() + wait
        while time.monotonic() < until:
            left = module_pages(targets(o)[1], module)
            if not left:
                gone = all(o.page(p)[0] == 404 for p in before)
                if gone:
                    break
            time.sleep(step)
        t.add(label, module, "help-module-hot", "off", before[0], c in (200, 202) and gone, c,
              f"switched off (HTTP {c}): still offered {left[:2]} or a page still opens")
    finally:
        c2, _ = admin.api("/api/v1/admin/modules", {"module": module, "enabled": True}, "POST")
    back = []
    until = time.monotonic() + wait
    while time.monotonic() < until and not back:
        back = module_pages(targets(o)[1], module)
        if not back:
            time.sleep(step)
    t.add(label, module, "help-module-hot", "on again", before[0], c2 in (200, 202) and bool(back) and all(_ok(o, p)[0] for p in back), c2,
          f"switched on again (HTTP {c2}): its Help is not offered again")
