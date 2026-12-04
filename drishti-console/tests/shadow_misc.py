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


"""Shadow Sutras of the BI, build and designer, banking, sign-in and GenUI pages (i9d lane D3; families ``bi``, ``build-designer``, ``banking``,
``auth-embed``, ``genui``). Server-drawn parts are expressed as panels; what a page script fills is a host kind that mounts the same Elements component with the
same inputs (capability row 14), so the shadow shows the skeleton and names the component."""
from __future__ import annotations

import shadow_lib as L


# ---- bi ------------------------------------------------------------------------------------------------------------------------------------

def bi_usage(cap: dict) -> dict:
    """Admin, BI usage: the facts line, the questions by model, the busiest readers, other actions, how Python runs and the engine's counters; drawn by the server, no script."""
    c = cap["context"]
    u, run, eng = c.get("usage"), c.get("runner"), c.get("engine")
    intro = ("What BI is asked, by whom, and how it is answered: from the audit log (every model query, report visual and SQL statement), the engine's counters and the "
             "server's Python runtime. Use it to find the models that need a rollup (many questions, few from the cache), the busiest readers, and whether Python runs.")
    panels = [L.markdown("intro", "", intro), L.links("settings", "", [("BI settings", "BI settings", L.route("/admin/bi"))])]
    if u:
        span = f" ({u['from'][:16].replace('T', ' ')} to {u['to'][:16].replace('T', ' ')})" if u.get("from") else ""
        panels.append(L.markdown("facts", "", f"{u['total']} questions and {u['sql']} SQL statements in the last {u['events']} audit events{span}; {u['hitRate']} % answered from the cache."))
        models = [[m["model"], str(m["questions"]), str(m["sql"]), f"{m['hitRate']} %", str(m["avgRows"]), " ".join(f"{k} {v}" for k, v in (m.get("layers") or {}).items()), str(m["readers"])]
                  for m in u.get("models") or []]
        panels.append(L.table("models", "By model", ["Model or dataset", "Questions", "SQL", "From the cache", "Rows on average", "Layers", "Readers"], models) if models
                      else L.markdown("models", "By model", "No BI question in these events yet."))
        readers = [[r["reader"], str(r["questions"])] for r in u.get("readers") or []]
        panels.append(L.table("readers", "Busiest readers", ["Reader", "Questions"], readers) if readers else L.markdown("readers", "Busiest readers", "None."))
        if u.get("other"):
            panels.append(L.markdown("other", "Other BI actions", " ".join(f"{o['action']} {o['count']}" for o in u["other"])))
    else:
        panels.append(L.alert("none", "unavailable", f"The questions are not shown: {c.get('why') or 'the audit log could not be read'}.", tone="warn"))
    if run:
        pins = ", ".join(f"{k} {v}" for k, v in (run.get("pins") or {}).items())
        words = (f"Python runs on the compute pool {run.get('pool', '')}: {'yes' if run.get('runs') else 'no'}" + (f" ({run['why']})" if run.get("why") else "")
                 + f" · sandbox: {run.get('isolation')} · pinned: {pins} · {run.get('calls')} runs, {run.get('failures')} failed")
    else:
        words = "The server did not say how Python runs."
    panels.append(L.markdown("python", "Python on the server", words))
    if eng:
        panels.append(L.host_kind("engine", "json-tree", {"value": eng}, f"The engine {eng.get('engine', '')} · live tables, transforms, limits and connector pools"))
    return L.vm("BI usage", panels, L.page("BI usage", section="admin"), requires="admin")


def bi_runs_admin(cap: dict) -> dict:
    """Admin, BI runs: a skeleton its page script fills; the shadow mounts the runs list host kind."""
    return L.vm("BI runs", [L.host_kind("runs", "bi-runs-admin", {}, "BI runs", alt="Every BI run: who, what, how long, and whether it was cached.")],
                L.page("BI runs", section="admin"), requires="admin")


# ---- build and designer ----------------------------------------------------------------------------------------------------------------------

def build_home(cap: dict) -> dict:
    """The Build home: the rail of object types with their counts, the header (crumb, title, search, New), For you, and the task tiles."""
    c = cap["context"]
    groups, rows, chosen, q = c.get("groups") or [], c.get("rows") or {}, c.get("chosen") or {}, c.get("q") or ""
    rail = []
    for g in groups:
        for t in g.get("types") or []:
            n = rows.get(t["id"])
            rail.append((t["label"], f"{t['label']} {'–' if n is None else len(n)}", L.route("/build", type=t["id"])))
    rail.append(("Show the task tiles", "Show the task tiles", L.route("/build", tiles=1)))
    title = f"Everything matching “{q}”" if q else chosen.get("label") or "Build"
    crumb = "Build" + (" › Search" if q else f" › {next((g['label'] for g in groups if g['id'] == chosen.get('group')), '')}" if chosen else "")
    news = [(t.get("new_label") or t["label"], t.get("new_label") or t["label"], L.route(t["new"])) for t in c.get("news") or [] if t.get("new")]
    panels = [L.links("rail", "What you can build", rail), L.markdown("crumb", "", crumb)]
    panels.append(L.links("new", "New", news))
    if c.get("for_you"):
        panels.append(L.group("foryou", "For you", [(lb, [L.markdown(f"fy-{lb}", "", empty)]) for lb, empty in (
            ("Recent", "Nothing opened yet."), ("Favourites", "No favourites: use the star."), ("Certified for you", "Nothing certified for you yet."), ("Shared with me", "Nothing shared with you yet."))]))
    designs = c.get("designs") or []
    lim = c.get("limits") or {}
    panels.append(L.markdown("designs", "Screen designs", f"A design is your work on one screen: the data you brought, the Sutra, notes. Only you can open yours. They are kept on the server: up to {lim.get('maxPerUser')} named designs" + (" Nothing here yet." if not designs else "")))
    return L.vm(title, panels, L.page(title, section="build", crumbs=[("Build", L.route("/build"))]), controls=[L.control("q", "Search everything you can build", "search", q)])


def build_new(cap: dict) -> dict:
    """New screen: two steps, bring data (five ways) then choose what to start from; the page script runs the steps, the shadow mounts the designer's intake host kind."""
    c = cap["context"]
    lim = c.get("limits") or {}
    words = ("Two steps: bring data (any mix of the five ways below), then choose what to start from. What you bring is kept on the server in a design that only you can open, "
             "so you can leave and come back (see My designs). An unnamed design is forgotten after a day; a named one after 90 days untouched.")
    return L.vm("New screen", [L.markdown("steps", "", words), L.links("designs", "", [("My designs", "My designs", L.route("/build")),
                                                                                         ("Screen designer guide", "Screen designer guide", L.route("/help/rachana-reference-designer"))]),
                               L.host_kind("intake", "designer-intake", {"limits": lim, "examples": len(c.get("examples") or []), "sutras": len(c.get("sutras") or [])}, "1. Bring data",
                                           alt="JSON files or a folder, a pasted document, a sample from a pack, a record, a Sutra: five ways to bring data.")],
                L.page("New screen", section="build", crumbs=[("Build", L.route("/build"))]))


# ---- banking -----------------------------------------------------------------------------------------------------------------------------------

def var_reports(cap: dict) -> dict:
    """VaR regulatory reports, review and sign-off: the pack, the report as it is filed, the narrative, the sign-off, the checks, the lineage of the selected cell."""
    c = cap["context"]
    panels = [L.links("help", "VAR REPORT", [("Help", "Help", L.route("/help/context/var-reports"))]),
              L.host_kind("pack", "var-report-pack", {"period": c.get("period"), "report": c.get("report")}, "Pilot pack", alt="The pilot pack's reports and their status."),
              L.host_kind("sheet", "var-report-sheet", {"report": c.get("report")}, "as it will be filed; click a cell for its lineage", alt="The report's cells; each cell opens its lineage."),
              L.form_panel("narrative", "Narrative facts pre-filled; the text is the maker's", [L.field("narrative", "Narrative", "textarea")], submit="Save the narrative"),
              L.group("signoff", "Sign-off maker, checker, then the approver the definition names; a changed run needs a new sign-off", [("", [
                  L.links("approvals", "", [("Sign in Approvals", "Sign in Approvals", L.route("/approvals", kind="var-report"))]),
                  L.markdown("release", "", "Files are released after the last approval; a draft before it is marked so. Submission stays with the bank's reporting team.")])]),
              L.host_kind("checks", "var-report-checks", {"report": c.get("report")}, "Checks", alt="The report's checks and their results."),
              L.host_kind("lineage", "lineage-of-cell", {}, "Lineage of the selected cell every cell drills here", alt="Where the selected cell's number comes from.")]
    return L.vm("Reports · review and sign-off", panels, L.page("Reports · review and sign-off", section="risk"), module="banking")


def scopes(cap: dict) -> dict:
    """Admin, saved VaR baskets (Ad-hoc scopes): a filter and a table of baskets with a delete (and the reason the owner is told)."""
    c = cap["context"]
    words = ("The VaR baskets people saved from Construct your basket: named mixes of portfolios, trades, positions, counterparties and rules. Each is private to its owner, shared "
             "read-only with the people or roles named. You may delete any of them: the people it was shared with lose it too, the owner gets a notice in their inbox (with your reason, "
             "when you give one) and the deletion is in the audit log as var-basket-delete.")
    rows = [[r.get("owner"), r.get("name"), r.get("scope"), ", ".join(r.get("shared_with") or []), r.get("created"), r.get("updated"), str(r.get("size", ""))] for r in c.get("rows") or []]
    table = (L.table("baskets", "", ["Owner", "Name", "Scope", "Shared with", "Created", "Updated", "Size"], rows, row_actions=[L.action("delete", "Delete", confirm="Delete this basket?")])
             if rows else L.markdown("baskets", "", "Nobody has saved a basket yet."))
    return L.vm("Ad-hoc scopes", [L.markdown("what", "", words), table], L.page("Ad-hoc scopes", section="admin"),
                controls=[L.control("owner", "Owner", "text", c.get("owner") or "")], module="banking", requires="admin")


# ---- auth and embed ----------------------------------------------------------------------------------------------------------------------------

def login(cap: dict) -> dict:
    """Sign in: a credential form with its error, the way back; no chrome of its own use (page.chrome = bare). Single sign-on buttons come from the host's sign-in options."""
    c = cap["context"]
    f = L.form_panel("sign-in", "Sign in", [L.field("user", "User", "text", True), L.field("password", "Password", "password", True), L.field("next", "next", "hidden", default=c.get("next") or "")],
                     submit="Sign in", action_route=L.route("/login"))
    panels = ([L.alert("error", "error", str(c["error"]), tone="bad")] if c.get("error") else []) + [f, L.links("back", "", [("Back to the home page", "Back to the home page", L.route("/"))])]
    return L.vm("Sign in", panels, L.page("Sign in", mode="bare"))


def embed_sign_in(cap: dict) -> dict:
    """The page a partner's window shows after sign-in: the product, the result in words, and what to do on a refusal; no chrome (page.chrome = embed)."""
    c = cap["context"]
    brand = ((cap.get("shell") or {}).get("brand") or {}).get("product", "")
    if c.get("error"):
        p = L.alert("result", "error", f"{c.get('code', '')} {c['error']}".strip(), tone="bad", hint="Close this window and try again from the page; if it keeps failing, tell an administrator the code above.")
    else:
        p = L.alert("result", "info", "Signed in" + (f" as {c['user']}" if c.get("user") else "") + ". Returning to the page…", tone="ok")
    return L.vm(brand, [p], L.page(brand, mode="embed"))


# ---- genui ---------------------------------------------------------------------------------------------------------------------------------

def genui_ask(cap: dict) -> dict:
    """Ask: what was asked, a status line (composing, or the cost warning with its Ask button) and an outcome host the painter already fills."""
    c = cap["context"]
    q, auto = c.get("question") or "", bool(c.get("auto"))
    panels = [L.markdown("sub", "", "opened in place of the page you were on; Back returns to it")]
    if q:
        panels.append(L.markdown("asked", "", f"Asked: “{q}”"))
        if auto:
            panels.append(L.alert("status", "info", "Composing a view from the data you may read; the server checks it before you see it…", tone="ok"))
        else:
            ask = {"id": "go", "label": "Ask", "effects": [{"do": "host", "action": "genui.ask", "with": {"q": q}}]}
            panels.append(L.alert("status", "info", "Asking runs the model as you and may cost money. Nothing has been asked yet.", tone="warn", actions=[ask]))
    else:
        panels.append(L.alert("empty", "needs-args", "Type ask and your question in the command line, for example ask VaR by desk for the last 10 days vs limit.", tone="warn"))
    panels.append(L.host_kind("outcome", "genui-outcome", {"q": q}, "", alt="The view generated for the question."))
    return L.vm("Generated view", panels, L.page("Generated view", section="genui"))


def genui_boards(cap: dict) -> dict:
    """My boards: a list of the person's generated boards with Delete on each row, or the words for none or for a failure."""
    c = cap["context"]
    boards, fail = c.get("boards") or [], c.get("failure")
    panels = [L.markdown("sub", "", "Views generated for you and kept private to you. Ephemeral ones expire; Keep one to stop that.")]
    if fail:
        panels.append(L.alert("failed", "error", f"Your boards could not be listed: {fail.get('code', '')} {fail.get('detail', '')}", tone="bad"))
    elif not boards:
        panels.append(L.markdown("none", "", "You have no boards."))
    else:
        rows = [[L.cell("Board", b["name"], L.route(f"/genui/boards/{b['id']}")), str(b["version"]), b["when"], "Kept" if b.get("kept") else b.get("expires", ""), ", ".join(b.get("tables") or [])]
                for b in boards]
        panels.append(L.table("boards", "", ["Board", "Version", "Changed", "Life", "Reads"], rows, row_actions=[L.action("delete", "Delete", confirm="Delete this board?")]))
    return L.vm("My boards", panels, L.page("My boards", section="genui"))


SHADOWS = {
    "bi": {"bi/usage.html": bi_usage, "bi/runs_admin.html": bi_runs_admin},
    "build-designer": {"build/home.html": build_home, "build/new.html": build_new},
    "banking": {"terminal/var_reports.html": var_reports, "admin/scopes.html": scopes},
    "auth-embed": {"auth/login.html": login, "embed/sign_in.html": embed_sign_in},
    "genui": {"genui/ask.html": genui_ask, "genui/boards.html": genui_boards},
}
