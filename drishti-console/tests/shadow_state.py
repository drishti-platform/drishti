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


"""Shadow Sutras of the state pages (i9d lane D3; family ``state-pages``): a heading, one alert with words and sometimes a code, a hint, one or two
links back. Each is the Sutra ``alert`` fragment (1.4 ``page-state``) over the captured context. ``explain`` is a skeleton the page script fills:
its shadow is the host kind that mounts Explain with the same inputs."""
from __future__ import annotations

import shadow_lib as L

FAMILY = "state-pages"


def confirm_post(cap: dict) -> dict:
    """A change asked for by a link is made by POST only: the page asks for the confirmation (title, words, the button, a way out)."""
    c = cap["context"]
    title = c.get("title", "")
    act = L.action("confirm", title, L.route(c.get("action", "")), tone="accent")
    act["effects"] = [{"do": "host", "action": "post", "with": {"route": L.route(c.get("action", ""))}}]
    p = L.alert("confirm", "info", c.get("text", ""), heading=title, tone="ok", links_=[("Not now", L.route("/"))], actions=[act])
    return L.vm(title, [p], L.page(title, mode="full"))


def explain(cap: dict) -> dict:
    """Explain, the full page: filled by the page script from /api/explain; its shadow is the host kind with the same inputs."""
    c = cap["context"]
    back = L.action("back", "Back to the screen", L.route(c.get("back") or "/"))
    print_ = {"id": "print", "label": "Print", "effects": [{"do": "host", "action": "print"}]}
    p = L.host_kind("explain", "explain", {"request": c.get("explain_request", ""), "tab": c.get("explain_tab", ""), "part": "all"}, "Explain",
                    alt="One number's four parts at once: formula, inputs and lineage, why it moved, workbook.", actions=[print_, back])
    return L.vm("explaining…", [p], L.page("Explain", mode="full"))


def not_found(cap: dict) -> dict:
    c = cap["context"]
    words = f"The console has no page at {c.get('path', '')}." + (f" {c['detail']}" if c.get("detail") else "")
    p = L.alert("state", "not-found", words, heading="Page not found", hint="Check the address, or type part of an identifier in the command line to see what exists.",
                links_=[("Back to the terminal", L.route("/t"))])
    return L.vm("Page not found", [p], L.page("Page not found"))


def needs_data(cap: dict) -> dict:
    c = cap["context"]
    need = c.get("need") or {}
    title = f"{need.get('title', '')} needs data"
    p = L.alert("state", "needs-data", need.get("text", ""), heading=title, hint=f"{need.get('title', '')} is installed and on; it starts as soon as its data is bound.",
                tone="warn", links_=[("Admin › Data bindings", L.route("/admin/bindings")), ("Help: data bindings", L.route("/help", q="data bindings")),
                                      ("Go to Home", L.route("/"))])
    return L.vm(title, [p], L.page(title))


SHADOWS = {FAMILY: {"confirm_post.html": confirm_post, "explain.html": explain, "terminal/notfound.html": not_found, "needs_data.html": needs_data}}
