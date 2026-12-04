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


# ---- build and designer ----------------------------------------------------------------------------------------------------------------------


# ---- banking -----------------------------------------------------------------------------------------------------------------------------------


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
    "bi": {},
    "banking": {},
    "auth-embed": {"auth/login.html": login, "embed/sign_in.html": embed_sign_in},
    "genui": {"genui/ask.html": genui_ask, "genui/boards.html": genui_boards},
}
