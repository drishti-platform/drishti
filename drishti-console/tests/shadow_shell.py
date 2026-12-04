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


"""Shadow Sutra of the page chrome (i9d lane D3; family ``shell``): the top bar, its menus, the business date, the account and theme menus, the section tabs
(Admin) or the rail (BI), the notices and the footer, drawn from the shell model the server builds once per request (core/shell_model.py). Chrome is a host
component (design section 3): the Elements ``Shell`` draws the model, and a Sutra only asks of it (``page:``). Until the Shell part exists (lane E4) the shadow shows
the model's parts as navigation panels so that the harness measures what is missing; the comparison reads everything outside ``main#main``."""
from __future__ import annotations

import shadow_lib as L


def _link(item: dict) -> tuple:
    return (item["label"], item["label"], L.route(item.get("href", "")))


def shell(cap: dict) -> dict:
    """The chrome of any page, from its captured shell model."""
    sh = cap.get("shell") or {}
    brand, user, bd, foot = sh.get("brand") or {}, sh.get("user") or {}, sh.get("business_date") or {}, sh.get("footer") or {}
    panels = [L.links("brand", "", [(brand.get("product", ""), brand.get("product", ""), L.route("/"))])]
    for i, m in enumerate(sh.get("menus") or []):
        items = [_link(it) for col in m.get("columns") or [] for it in col.get("items") or []]
        panels.append(L.links(f"menu-{i}", m.get("label", ""), items))
    if bd:
        panels.append(L.kv("business-date", "Business date", [("As of", bd.get("current", "")), ("Calendar", bd.get("calendar", ""))]))
    if user.get("signed_in"):
        panels.append(L.links("account", user.get("display", ""), [_link(x) for x in user.get("links") or []]))
    else:
        panels.append(L.links("public", "", [(p["label"], p["label"], L.route(p["href"])) for p in sh.get("public_nav") or []]))
    panels.append(L.links("themes", "Theme", [(t["label"], t["label"], L.route("/theme", id=t["id"])) for t in sh.get("themes") or []]))
    if sh.get("section_tabs"):
        panels.append(L.links("section-tabs", "", [_link(t) for t in sh["section_tabs"]]))
    if sh.get("rail"):
        panels.append(L.links("rail", "", [_link(t) for t in sh["rail"]]))
    for n in sh.get("notices") or []:
        panels.append(L.alert(f"notice-{n.get('id', '')}", "info", n.get("text", ""), tone="warn"))
    panels.append(L.links("footer", foot.get("fine", ""), [_link(x) for x in foot.get("links") or []]))
    panels.append(L.markdown("fine", "", f"{foot.get('notice', '')} {foot.get('version', '')}".strip()))
    return L.vm(brand.get("product", ""), panels, L.page(brand.get("product", ""), mode=sh.get("mode") or "full"), shell=True)


SHADOWS = {"shell": {"terminal/home.html": shell, "admin/users.html": shell, "bi/workspace.html": shell}}
