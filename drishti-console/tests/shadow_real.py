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

"""The real shadows (i9d lane S1): for each captured page a ``.sutra.yaml`` under ``shadow/sutras/<family>/`` compiled by Rachana (``shadow_sutra``) over the
page's captured context. ``BINDS`` holds the host's binding of a page (the derived values a ``data:`` entry or the host would give the Sutra: counts
the console computed in its route, joined lists); a bind adds fields to the record, it never writes a ViewModel. ``SHADOWS`` is the map the shadow harness
reads (``page_shadow.MODULES``)."""
from __future__ import annotations

import re

import shadow_sutra as SS


def _count_types(rec: dict) -> dict:
    rows = rec.get("rows") or {}
    for g in rec.get("groups") or []:
        for t in g.get("types") or []:
            n = rows.get(t["id"])
            t["n"] = "–" if n is None else len(n)
    chosen = rec.get("chosen") or {}
    rec["chosen_group"] = next((g["label"] for g in rec.get("groups") or [] if g["id"] == chosen.get("group")), "")
    recent = (rows.get("recent") or [])[:3]
    rec["recent3"] = [{"name": it.get("name"), "href": it.get("href"), "words": f"{it.get('kind')} · {it.get('status')}"} for it in recent]
    waiting = rows.get("review") or []
    rec["waiting_text"] = f"{len(waiting)} to review" if waiting else ""
    return rec


def _build_new(rec: dict, cap: dict) -> dict:
    """The record the console's route gives the New screen Sutra (``core.sutra_pages.build_new_record``: the limits as words, the registry's options, the
    conditions); the designer's offer is on when the captured Jinja page carries it."""
    from core import sutra_pages
    return sutra_pages.build_new_record(rec.get("limits") or {}, rec.get("examples") or [], rec.get("sutras") or [], rec.get("studio_kind") or "",
                                        "data-describe-offer" in (cap.get("html") or ""))


def _search(rec: dict) -> dict:
    """The results of a search as flat rows (the host's table): the cells' texts by position, the entity each row opens; the page's heading and its status line."""
    import json
    data = json.loads(rec["data"]) if isinstance(rec.get("data"), str) else rec.get("data") or {}
    rows = json.loads(rec["rows"]) if isinstance(rec.get("rows"), str) else rec.get("rows") or []
    rec["results"] = [{"kind": r["ref"]["kind"], "id": r["ref"]["id"], **{f"c{i}": c[0] for i, c in enumerate(r["cells"])}} for r in rows]
    kind = data.get("kind") or "x"
    q = rec.get("q") or ""
    picking = bool(q) and " where " not in f" {q.lower()} "
    rec["heading"] = f"Pick {'an' if kind[0] in 'aeiou' else 'a'} {kind.replace('-', ' ')}" if picking and data else "Search by value"
    rec["status"] = f"{data.get('elapsedMs', 0)} ms" + (" Live" if (data.get("live") or {}).get("live") else "")
    rec["syntax"] = SYNTAX
    return rec


def _users(rec: dict) -> dict:
    """The people as the page words them: status, roles, packs, last sign-in (what the console's route computes for its table)."""
    for u in rec.get("users") or []:
        status = "disabled" if not u.get("enabled") else "locked" if u.get("locked") else "active"
        u["status_text"] = status + (" must change password" if u.get("mustChangePassword") else "")
        u["roles_text"] = " ".join(sorted(u.get("roles") or []))
        u["packs_text"] = ", ".join(sorted(u["packs"])) if u.get("packs") is not None else "default packs"
        u["last_text"] = (u.get("lastLoginAt") or "—")[:16].replace("T", " ")
    return rec


def _tokens(rec: dict) -> dict:
    for t in rec.get("tokens") or []:
        writes = [s for s in t.get("scopes") or [] if s != "read"]
        t["status_text"] = "active" if t.get("active") else "revoked" if t.get("revokedAt") else "expired"
        t["scopes_text"] = ", ".join(writes) if writes else "read only"
        t["created_text"] = (t.get("createdAt") or "")[:10]
        t["expires_text"] = (t.get("expiresAt") or "")[:10] or "never"
        t["used_text"] = t.get("lastUsedAt") or "—"
    return rec


def _bi_usage(rec: dict) -> dict:
    """The words the console's route writes around the usage numbers: the span, the layers, the other actions, how Python runs."""
    u, run = rec.get("usage"), rec.get("runner")
    if u:
        rec["hit_text"] = str(u.get("hitRate"))        # the number as the console's template prints it (0.0, not 0)
        if u.get("from"):
            rec["span"] = f"{u['from'][:16].replace('T', ' ')} to {u['to'][:16].replace('T', ' ')}"
        for m in u.get("models") or []:
            m["layers_text"] = " ".join(f"{k} {v}" for k, v in (m.get("layers") or {}).items())
        rec["other_text"] = " ".join(f"{o['action']} {o['count']}" for o in u.get("other") or [])
    if run:
        pins = ", ".join(f"{k} {v}" for k, v in (run.get("pins") or {}).items()) or ", ".join(run.get("packages") or [])
        rec["python_text"] = (f"Python runs on the compute pool {run.get('pool', 'python')}: {'yes' if run.get('mayRun') else 'no'}"
                              + f" · sandbox: {run.get('isolation')} · pinned: {pins} · {run.get('calls')} runs, {run.get('failures')} failed")
    else:
        rec["python_text"] = "The server did not say how Python runs."
    return rec


def _scopes(rec: dict) -> dict:
    for r in rec.get("rows") or []:
        r["shared_text"] = ", ".join(r.get("shared_with") or [])
    return rec


def _when_local(cap: dict, instant) -> str:
    """The console's ``when_local`` (core/app.py): a UTC instant in the zone of the top bar's business date, its label after it (the host's zoned-time datum)."""
    from core.asof import local_when, zone_label
    zone = (((cap.get("shell") or {}).get("inputs") or {}).get("business_date") or {}).get("zone") or "America/New_York"
    return local_when(instant, zone, zone_label(zone))


def _me(cap: dict) -> dict:
    """The signed-in user as the console host gives it to a page (``me``: ``user``, ``is_admin``, ``roles``, ``display``); the capture holds the shell model's ``admin``."""
    me = dict(((cap.get("shell") or {}).get("inputs") or {}).get("me") or {})
    me["is_admin"] = bool(me.get("is_admin", me.get("admin")))
    me.pop("token", None)
    me.pop("session", None)
    return me


def _product(cap: dict, words) -> str:
    return (words or "").replace("{product}", ((cap.get("shell") or {}).get("brand") or {}).get("product", ""))


def _pages(n: int) -> str:
    return f"{n} page{'' if n == 1 else 's'}"


def _help_index(rec: dict, cap: dict) -> dict:
    for sec in rec.get("sections") or []:
        sec["blurb_text"] = _product(cap, sec.get("blurb"))
        sec["pages_text"] = _pages(len(sec.get("guides") or []))
    rec["sub_text"] = (_pages(rec.get("count") or 0) + (" · the pages of engines not running here are left out" if rec.get("engines_hidden") else "")
                       + " · press F1 anywhere for help on the screen you are on")
    rec["product"] = ((cap.get("shell") or {}).get("brand") or {}).get("product", "")
    return rec


def _help_section(rec: dict, cap: dict) -> dict:
    el = rec.get("engines_line") or {}
    line = _pages(rec.get("count") or 0) + (" · each guide beside its tutorial" if rec.get("paired") else "")
    on, off = el.get("on") or [], el.get("off") or []
    if on or off:
        line += " · " + (f"this server runs {', '.join(on)}" if on else "") + ("; " if on and off else "") + (f"{', '.join(off)} runs on no server" if off else "")
    rec["line"] = line
    for g in rec.get("groups") or []:
        flat = []
        for r in g.get("rows") or []:
            gd, pr = r["guide"], r.get("pair")
            live = r.get("status") == "on"
            kind = gd.get("kind", "") + (f" · {pr['kind']}" if pr else "")
            titles = [gd["title"]] + ([pr["title"]] if pr else [])
            flat.append({"title_text": " · ".join(_product(cap, t) for t in titles), "guide_title": _product(cap, gd["title"]), "slug": gd["slug"],
                         "pair_title": _product(cap, pr["title"]) if pr and live else "", "pair_slug": pr["slug"] if pr and live else "", "summary_text": _product(cap, gd.get("summary")),
                         "note": kind if live else "not running on any server"})
        g["rows"] = flat
    return rec


def _reports(rec: dict, cap: dict) -> dict:
    inputs = (cap.get("shell") or {}).get("inputs") or {}
    rec["bi_on"] = bool((inputs.get("bi_me") or {}).get("enabled"))
    items = []
    for r in rec.get("rows") or []:
        last = (r.get("runs") or [None])[0]
        nxt = r.get("next") or ("after a data load" if "after-load" in (r.get("when") or "") else "—")
        items.append({"name": r.get("name"), "kind_text": ("subscription" if r.get("kind") == "subscription" else "report") + ("" if r.get("enabled") else " · paused"),
                      "what": r.get("what"), "note": r.get("note"), "when": r.get("when"), "to": r.get("to"), "to_note": r.get("to_note"), "base": r.get("base"),
                      "next_text": nxt[:16].replace("T", " "), "last_text": f"{last['status']} {last['at'][:16].replace('T', ' ')}" if last else "—"})
    rec["items"] = items
    return rec


def _alerts_all(rec: dict, cap: dict) -> dict:
    pf = rec.get("platform") or {}
    rec["people_rows"] = [{"id": a.get("id"), "owner": a.get("owner"), "name": a.get("name"), "label": a.get("label"), "describe": a.get("describe"),
                           "mode": (a.get("trigger") or {}).get("mode", ""), "standing": a.get("standing"), "last_text": (a.get("last") or {}).get("action") or "—"}
                          for a in rec.get("items") or []]
    rec["board_rows"] = [{"board": (b.get("board") or {}).get("board"), "title": b.get("title"), "describe": b.get("describe"), "mode": (b.get("trigger") or {}).get("mode", ""),
                          "active": str(b.get("activeFor")), "latest": "—"} for b in rec.get("boards") or []]
    opened = pf.get("open") or []
    rec["open_count"] = len(opened)
    rec["open_rows"] = [{"opened": _when_local(cap, o.get("openedAt")), "severity": o.get("severity"), "rule": o.get("rule"), "summary": o.get("summary")} for o in opened]
    if not pf.get("enabled"):
        rec["platform_text"] = "The platform alert rules are off on this server (drishti.metrics.alerts.enabled)."
    else:
        rec["platform_text"] = (f"The rules of {pf.get('file', '')}, read against this server's own meters" + (f" ({pf['member']})" if pf.get("member") else "")
                                + ". Acknowledge, snooze or assign an open one on Alerts." + ("" if opened else " None open."))
    return rec


def _boards(rec: dict) -> dict:
    for b in rec.get("boards") or []:
        b["life_text"] = "Kept" if b.get("kept") else b.get("expires", "")
        b["reads_text"] = ", ".join(b.get("tables") or [])
    return rec


def _embed(rec: dict, cap: dict) -> dict:
    rec["product"] = ((cap.get("shell") or {}).get("brand") or {}).get("product", "")
    return rec


SYNTAX = ("<mnemonic> <start of an id or a name> lists what it names (MX-2*0: * is any text) · <mnemonic> <field>=<value> lists by value · case never "
          "matters · one match opens at once. <mnemonic> [where] <condition> [order by <field> [desc]] [limit N] · fields by name or path (COUNTERPARTY, "
          "LEGS[0].NOTIONAL) · = != < <= > >= · and or not · contains · startswith · amounts 250k 1.5m 2bn. It follows the date in the top bar.")

#: {template: (family, bind(record) -> record | None)}
PAGES = {
    "build/new.html": ("build-designer", _build_new),
    "build/home.html": ("build-designer", _count_types),
    "admin/users.html": ("admin", _users),
    "admin/tokens.html": ("admin", _tokens),
    "bi/usage.html": ("bi", _bi_usage),
    "bi/runs_admin.html": ("bi", None),
    "admin/scopes.html": ("banking", _scopes),
    "terminal/var_reports.html": ("banking", None),
    "help/index.html": ("help", _help_index),
    "help/section.html": ("help", _help_section),
    "reports.html": ("personal", _reports),
    "alerts_all.html": ("personal", _alerts_all),
    "confirm_post.html": ("state-pages", None),
    "terminal/notfound.html": ("state-pages", None),
    "explain.html": ("state-pages", None),
    "genui/boards.html": ("genui", _boards),
    "genui/ask.html": ("genui", None),
    "auth/login.html": ("auth-embed", None),
    "embed/sign_in.html": ("auth-embed", _embed),
    "terminal/search.html": ("terminal-lists", _search),
    "terminal/form_index.html": ("terminal-lists", None),
}


def key_of(template: str) -> str:
    return re.sub(r"[^A-Za-z0-9_.-]", "_", template)


def _shadow(family: str, template: str, bind):
    def shadow(cap: dict) -> dict:
        import copy
        ctx = copy.deepcopy(cap["context"])
        ctx["me"] = _me(cap)
        if bind:
            ctx = bind(ctx, cap) if bind.__code__.co_argcount == 2 else bind(ctx)
        cap = {**cap, "context": ctx}
        return SS.compile_page(family, key_of(template), cap)
    return shadow


SHADOWS: dict = {}
for _template, (_family, _bind) in PAGES.items():
    SHADOWS.setdefault(_family, {})[_template] = _shadow(_family, _template, _bind)
