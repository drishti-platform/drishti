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


"""Shadow Sutras of the Admin pages (i9d lane D3; family ``admin``): the section tabs, tables of records with status chips and per-row actions
(Edit, Reset, Disable, Delete, disabled with a reason), dialogs holding forms, bodies refreshed in place. Users and API tokens are the representatives.
Admin is host-guarded by its route: the Sutra ``requires`` names the permission, and the section tabs are asked of the Shell (``page.section``)."""
from __future__ import annotations

import shadow_lib as L


def _day(v) -> str:
    return (v or "")[:10]


def users(cap: dict) -> dict:
    """Users: a search bar, New user, one row per person with chips and Edit, Reset password, Disable or Enable, Delete (the person's own row: Delete disabled with its reason)."""
    c = cap["context"]
    me = ((cap.get("shell") or {}).get("inputs") or {}).get("me") or {}
    rows = []
    for u in c.get("users") or []:
        status = "disabled" if not u.get("enabled") else "locked" if u.get("locked") else "active"
        if u.get("mustChangePassword"):
            status += " must change password"
        packs = ", ".join(sorted(u["packs"])) if u.get("packs") is not None else "default packs"
        rows.append([u.get("username"), u.get("displayName"), u.get("desk"), u.get("email"),
                     L.cell("Roles", " ".join(sorted(u.get("roles") or [])), sub=packs),
                     L.cell("Status", status, tone="ok" if status == "active" else "warn"),
                     (u.get("lastLoginAt") or "—")[:16].replace("T", " ")])
    mine = L.action("delete", "Delete", confirm="", requires="not-self")
    mine["disabledReason"] = "You cannot delete yourself"
    table = L.table("users", "", ["User", "Name", "Desk", "Email", "Roles", "Status", "Last sign-in"], rows,
                    row_actions=[L.action("edit", "Edit"), L.action("reset", "Reset password"), L.action("toggle", "Disable"), mine],
                    actions=[L.action("new", "New user", requires="admin")])
    if not rows:
        table = L.markdown("users", "", "No users match.")
    st = c.get("status") or {}
    dialog = {"id": "user", "title": "New user", "panels": [L.form_panel("user", "", [
        L.field("username", "User", "text", True), L.field("displayName", "Name"), L.field("desk", "Desk"), L.field("email", "Email"),
        L.field("password", "Password", "password", True), L.field("roles", "Roles", "checklist", options=c.get("roles") or []),
        L.field("packs", "Packs", "checklist", options=st.get("installedPacks") or [])], submit="Save", cancel="Cancel")]}
    return L.vm("Users", [table], L.page("Users", section="admin"), controls=[L.control("q", "Search users", "search", c.get("q") or "")], overlays=[dialog],
                requires="admin")


def tokens(cap: dict) -> dict:
    """API tokens: what a token is (words), and the list with a Revoke on each active one."""
    c = cap["context"]
    words = ("Tokens people made on My account for scripts, notebooks and spreadsheets. Each acts as its owner (their roles and packs at the time): a read token only reads, "
             "and a token with write scopes (bi:write, design:write …) may also change what those scopes name, and nothing else. A disabled user's tokens stop at once. "
             "Secrets are never stored, only their hashes. Every creation and revocation is in the audit log.")
    rows = []
    for t in c.get("tokens") or []:
        writes = [s for s in t.get("scopes") or [] if s != "read"]
        status = "active" if t.get("active") else "revoked" if t.get("revokedAt") else "expired"
        rows.append([t.get("user"), t.get("name"), t.get("id"), L.cell("Scopes", ", ".join(writes) if writes else "read only", tone="warn" if writes else None),
                     _day(t.get("createdAt")), _day(t.get("expiresAt")) or "never", t.get("lastUsedAt") or "—", L.cell("Status", status)])
    table = L.table("tokens", "", ["Owner", "Name", "Id", "Scopes", "Created", "Expires", "Last used", "Status"], rows, row_actions=[L.action("revoke", "Revoke")])
    return L.vm("API tokens", [L.markdown("what", "", words), L.links("audit", "", [("audit log", "audit log", L.route("/admin/audit"))]), table],
                L.page("API tokens", section="admin"), requires="admin")


SHADOWS = {"admin": {"admin/users.html": users, "admin/tokens.html": tokens}}
