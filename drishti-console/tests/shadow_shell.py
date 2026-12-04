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
component (design section 3): the Elements ``Shell`` draws the model, and a Sutra only asks of it (``page:``). The shadow is therefore the model itself and the
page's asks (``shellModel``, ``shellPage``), and the harness draws it through the vendored ``Shell`` part (``render_harness.shell_html``), as a host page does,
not through the painter's panels; its one panel is the host kind that names the Shell. The comparison reads everything outside ``main#main``."""
from __future__ import annotations

import shadow_lib as L


def shell(cap: dict) -> dict:
    """The chrome of any page, from its captured shell model: the model and the asks of the page, to be drawn by the Elements ``Shell``."""
    sh = cap.get("shell") or {}
    product = (sh.get("brand") or {}).get("product", "")
    host = L.panel("chrome", "host", {"kind": "shell", "options": {}, "alt": product}, product)
    return L.vm(product, [host], L.page(product, mode=sh.get("mode") or "full"), shell=True, shellModel=sh, shellPage=L.page(product, mode=sh.get("mode") or "full"))


SHADOWS = {"shell": {"terminal/home.html": shell, "admin/users.html": shell, "bi/workspace.html": shell}}
