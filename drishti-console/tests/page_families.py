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

"""The page families of every Jinja template (i9d, lane D1; design: i9d-sutra-capability-design.md, sections 1 and 4).

``FAMILIES`` is the one explicit classification of every template file into the thirteen families; the coverage ratchet
(test_page_families.py) fails a template that is on disk and not listed here, and an entry whose file is gone. A template is named
``web/<path under web/templates>``, ``banking/<path under plugins/banking/templates>`` or ``mail/<file>`` (the collab mails, which
the server substitutes in Java and no browser draws).

``measure()`` reads each file once and reports what replaces the design's estimates: the kind of each file (page, partial, macro
file, layout, mail) and, of the pages, which are thin skeletons that their page scripts fill (the page has a script of its own and at
most ``SKELETON_LOGIC`` Jinja statements: nothing the server decides) and which are real server-drawn pages.

    python tests/page_families.py        # prints the table"""
from __future__ import annotations

import re
from pathlib import Path

CONSOLE = Path(__file__).resolve().parent.parent
TEMPLATES = CONSOLE / "web" / "templates"
BANKING = CONSOLE / "plugins" / "banking" / "templates"
MAILS = CONSOLE.parent / "kernel" / "drishti-server" / "src" / "main" / "resources" / "collab" / "templates"

#: a page with a script of its own (not the chrome scripts) and at most this many if/for/set/call statements is a skeleton: its script fills it
SKELETON_LOGIC = 3
LAYOUTS = {"web/base.html", "web/bi/shell.html", "web/kernel/page.html"}

FAMILIES: dict[str, list[str]] = {
    "shell": [  # 14
        "web/_dyk.html", "web/_footer.html", "web/_macros/house.html", "web/_macros/ui.html", "web/_nav_public.html",
        "web/_theme_menu.html", "web/admin/_nav.html", "web/base.html", "web/bi/shell.html", "web/help/_nav.html",
        "web/kernel/elements.html", "web/kernel/page.html", "web/kernel/phone.html", "web/terminal/_topbar.html",
    ],
    "entity-view": [  # 15
        "web/_macros/about.html", "web/_macros/panels.html", "web/_macros/phone.html", "web/_macros/view.html",
        "web/terminal/_about.html", "web/terminal/_discussion.html", "web/terminal/_grid.html", "web/terminal/_inactive.html",
        "web/terminal/_layout.html", "web/terminal/_live_attrs.html", "web/terminal/_nodata.html", "web/terminal/_phone.html",
        "web/terminal/_records.html", "web/terminal/_share.html", "web/terminal/view.html",
    ],
    "terminal-lists": [  # 13
        "web/terminal/_calc.html", "web/terminal/compare.html", "web/terminal/data.html", "web/terminal/datamap.html",
        "web/terminal/form.html", "web/terminal/form_index.html", "web/terminal/functions.html", "web/terminal/history.html",
        "web/terminal/home.html", "web/terminal/impact.html", "web/terminal/pack.html", "web/terminal/pivot.html",
        "web/terminal/search.html",
    ],
    "state-pages": [  # 12
        "web/admin/forbidden.html", "web/bi/denied.html", "web/bi/soon.html", "web/confirm_post.html", "web/explain.html",
        "web/module_unavailable.html", "web/needs_data.html", "web/terminal/missing.html", "web/terminal/not_known_yet.html",
        "web/terminal/notfound.html", "web/terminal/share_denied.html", "web/terminal/source_off.html",
    ],
    "admin": [  # 47
        "web/_macros/retry.html", "web/admin/_cache_dates.html", "web/admin/_cache_macros.html",
        "web/admin/_connector_dialogs.html", "web/admin/_health_body.html", "web/admin/_health_busy.html",
        "web/admin/_health_memory.html", "web/admin/_inbox_body.html", "web/admin/_lake_files.html",
        "web/admin/_lake_maintain.html", "web/admin/_lake_memory.html", "web/admin/_lakes_elsewhere.html",
        "web/admin/_loads_tabs.html", "web/admin/_native_banner.html", "web/admin/_net_modules.html",
        "web/admin/_uninstall_dialog.html", "web/admin/access.html", "web/admin/artifacts.html", "web/admin/audit.html",
        "web/admin/bindings.html", "web/admin/caches.html", "web/admin/capacity.html", "web/admin/collab.html",
        "web/admin/compute.html", "web/admin/configuration.html", "web/admin/connector_detail.html", "web/admin/connectors.html",
        "web/admin/data_out.html", "web/admin/edits.html", "web/admin/embedding.html", "web/admin/engines.html",
        "web/admin/feeds.html", "web/admin/health.html", "web/admin/inbox.html", "web/admin/lake_table.html",
        "web/admin/lakes.html", "web/admin/loads.html", "web/admin/loads_all.html", "web/admin/modules.html",
        "web/admin/net.html", "web/admin/pack_detail.html", "web/admin/packs.html", "web/admin/roles.html",
        "web/admin/tokens.html", "web/admin/upload.html", "web/admin/users.html", "web/admin/white_label.html",
    ],
    "bi": [  # 17
        "web/bi/catalogue.html", "web/bi/datasets.html", "web/bi/design.html", "web/bi/design_theme.html",
        "web/bi/designer.html", "web/bi/environments.html", "web/bi/item.html", "web/bi/layer_dataset.html",
        "web/bi/models.html", "web/bi/notebook.html", "web/bi/report.html", "web/bi/runs_admin.html", "web/bi/settings.html",
        "web/bi/transform.html", "web/bi/usage.html", "web/bi/workspace.html", "web/bi/workspaces.html",
    ],
    "build-designer": [  # 19
        "web/_designer_kit.html", "web/build/_designs.html", "web/build/_diff.html", "web/build/_evidence.html",
        "web/build/connector_designer.html", "web/build/design.html", "web/build/home.html", "web/build/new.html",
        "web/build/pack_designer.html", "web/build/shared.html", "web/build/start.html", "web/build/tables.html",
        "web/designer/_modes.html", "web/designer/describe.html", "web/designer/grid.html", "web/designer/outline.html",
        "web/studio/_preview.html", "web/studio/_summary.html", "web/sutra_page.html",
    ],
    "help": [  # 8
        "web/help/_developer.html", "web/help/_examples.html", "web/help/about.html", "web/help/configuration.html",
        "web/help/guide.html", "web/help/index.html", "web/help/search.html", "web/help/section.html",
    ],
    "personal": [  # 18
        "web/account.html", "web/alert_form.html", "web/alerts.html", "web/alerts_all.html", "web/approvals.html",
        "web/approvals_sutra.html", "web/inbox.html", "web/landing.html", "web/live/live.html", "web/monitor/index.html",
        "web/monitor/monitor.html", "web/reports.html", "web/reports_all.html", "web/role_home.html", "web/servers.html",
        "web/subscribe.html", "web/workspace/index.html", "web/workspace/workspace.html",
    ],
    "auth-embed": [  # 3
        "web/auth/login.html", "web/auth/logout.html", "web/embed/sign_in.html",
    ],
    "genui": [  # 3
        "web/genui/ask.html", "web/genui/board.html", "web/genui/boards.html",
    ],
    "banking": [  # 17
        "banking/admin/scopes.html", "banking/terminal/_mr_lens.html", "banking/terminal/_mr_panes.html",
        "banking/terminal/_risk_elements.html", "banking/terminal/_risk_elements_css.html", "banking/terminal/_smat_link.html",
        "banking/terminal/exposure.html", "banking/terminal/frtb.html", "banking/terminal/play.html",
        "banking/terminal/predeal.html", "banking/terminal/simm.html", "banking/terminal/smat.html",
        "banking/terminal/stress_window.html", "banking/terminal/var.html", "banking/terminal/var_backtesting.html",
        "banking/terminal/var_reports.html", "banking/terminal/var_statistics.html",
    ],
    "mail": [  # 8
        "mail/alert.html", "mail/digest.html", "mail/load.html", "mail/mention.html", "mail/reply.html", "mail/share.html",
        "mail/subscription.html", "mail/test.html",
    ],
}
OF = {t: f for f, ts in FAMILIES.items() for t in ts}
_LOGIC = re.compile(r"{%-?\s*(?:if|for|elif|set|call|macro)\b")
_SCRIPT = re.compile(r"<script[^>]*\ssrc=\"[^\"]*?([A-Za-z0-9_.-]+\.js)")
#: scripts every page of a family carries (the command line, the view's enhancers): not the page's own
CHROME_SCRIPTS = {"drishti_command.js", "drishti_view.js", "drishti_theme-init.js", "drishti_settled.js"}


def family_of_capture(name: str) -> str | None:
    """The family of a capture's template name (``terminal/search.html``: a console template, else the banking plug-in's)."""
    return OF.get(f"web/{name}") or OF.get(f"banking/{name}")


def path_of(template: str) -> Path:
    root, _, rel = template.partition("/")
    return {"web": TEMPLATES, "banking": BANKING, "mail": MAILS}[root] / rel


def discover() -> list[str]:
    """Every template file on disk, as ``FAMILIES`` names them."""
    out = [f"web/{p.relative_to(TEMPLATES).as_posix()}" for p in sorted(TEMPLATES.rglob("*.html"))]
    out += [f"banking/{p.relative_to(BANKING).as_posix()}" for p in sorted(BANKING.rglob("*.html"))] if BANKING.is_dir() else []
    out += [f"mail/{p.name}" for p in sorted(MAILS.glob("*.html"))] if MAILS.is_dir() else []
    return out


def kind_of(template: str) -> str:
    """page, partial (an include), macro (a macro file), layout or mail."""
    root, _, rel = template.partition("/")
    if root == "mail":
        return "mail"
    if template in LAYOUTS:
        return "layout"
    if rel.startswith("_macros/"):
        return "macro"
    if rel.rsplit("/", 1)[-1].startswith("_") or rel in ("kernel/elements.html", "kernel/phone.html"):
        return "partial"
    return "page"


def measure(template: str) -> dict:
    text = path_of(template).read_text(encoding="utf-8")
    kind = kind_of(template)
    logic = len(_LOGIC.findall(text))
    scripts = len([s for s in _SCRIPT.findall(text) if s not in CHROME_SCRIPTS])
    out = {"template": template, "family": OF.get(template), "kind": kind, "lines": text.count("\n") + 1, "logic": logic, "scripts": scripts}
    out["weight"] = ("skeleton" if scripts >= 1 and logic <= SKELETON_LOGIC else "real") if kind == "page" else kind
    return out


def table() -> dict:
    """{family: {"files", "pages", "skeleton", "real", "partial", "macro", "layout", "mail"}} over every family, plus a ``total`` row."""
    rows: dict = {}
    for t in discover():
        m = measure(t)
        r = rows.setdefault(m["family"] or "UNCLASSIFIED", dict.fromkeys(("files", "pages", "skeleton", "real", "partial", "macro", "layout", "mail"), 0))
        r["files"] += 1
        if m["kind"] == "page":
            r["pages"] += 1
            r[m["weight"]] += 1
        else:
            r[m["kind"]] += 1
    total = dict.fromkeys(next(iter(rows.values())), 0)
    for r in rows.values():
        for k, v in r.items():
            total[k] += v
    rows["total"] = total
    return rows


if __name__ == "__main__":
    cols = ("files", "pages", "skeleton", "real", "partial", "macro", "layout", "mail")
    print(f"{'family':<16}" + "".join(f"{c:>9}" for c in cols))
    for name, r in table().items():
        print(f"{name:<16}" + "".join(f"{r[c]:>9}" for c in cols))
