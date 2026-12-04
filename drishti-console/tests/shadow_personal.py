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


"""Shadow Sutras of the personal and collaboration pages (i9d lane D3; family ``personal``): lists with POST actions, settings forms, alert and report
pages. Reports and All alerts are the representatives: a record list with per-row actions (1.4 ``row-actions``), a settings form, and plain notes."""
from __future__ import annotations

import shadow_lib as L



def _next(r: dict) -> str:
    n = r.get("next") or ("after a data load" if "after-load" in (r.get("when") or "") else "—")
    return n[:16].replace("T", " ")


def reports(cap: dict) -> dict:
    """Reports and subscriptions: the explanation, the links, a finder, the list of what runs for the person, and the form that makes or changes a report."""
    c, me = cap["context"], (cap.get("shell") or {}).get("inputs", {}).get("me") or {}
    admin, bi_on = bool(me.get("is_admin")), bool(((cap.get("shell") or {}).get("inputs", {}).get("bi_me") or {}).get("enabled"))
    intro = ("Everything that runs for you on a schedule, in one list. A scheduled report is a search, run as you and delivered as a CSV or JSON Lines file: to the "
             "server's reports folder, or posted to a webhook your administrator allows. A subscription is a BI report, page or visual, or a view, sent by email on a "
             "schedule (or after the day's data lands), rendered for each recipient with their own masks and row rules. Press Subscribe on a report or a view to make one.")
    nav = [("My subscriptions", "My subscriptions", L.route("/reports#subscriptions")), ("My alerts", "My alerts", L.route("/alerts#measure"))]
    nav += [("BI reports and boards", "BI reports and boards", L.route("/bi/catalogue", kind="report"))] if bi_on else []
    nav += [("All subscriptions", "All subscriptions", L.route("/reports/all")), ("All alerts", "All alerts", L.route("/alerts/all"))] if admin else []
    rows = []
    for r in c.get("rows") or []:
        last = (r.get("runs") or [None])[0]
        acts = [L.action("run", "Run now", L.route(f"{r.get('base', '')}/run"))]
        if r.get("kind") == "subscription":
            acts.append(L.action("pause", "Resume" if not r.get("enabled") else "Pause", L.route(f"{r.get('base', '')}/{'resume' if not r.get('enabled') else 'pause'}")))
        acts.append(L.action("delete", "Delete", L.route(f"{r.get('base', '')}/delete")))
        rows.append([L.cell("Name", r.get("name"), sub=("subscription" if r.get("kind") == "subscription" else "report") + ("" if r.get("enabled") else " · paused")),
                     L.cell("What", r.get("what"), L.route(r.get("href", "")), sub=r.get("note")), r.get("when"), L.cell("To", r.get("to"), sub=r.get("to_note")), _next(r),
                     L.cell("Last run", (f"{last['status']} {last['at'][:16].replace('T', ' ')}" if last else "—"))])
    list_panel = (L.table("rows", "Your reports and subscriptions", ["Name", "What", "When", "To", "Next run (UTC)", "Last run"], rows,
                          row_actions=[L.action("run", "Run now"), L.action("pause", "Pause"), L.action("delete", "Delete")],
                          actions=[L.action("everyone", "Everyone's subscriptions", L.route("/reports/all"))] if admin else None)
                  if rows else L.markdown("rows", "Your reports and subscriptions",
                                          "None yet. Make a scheduled report below, press Schedule… on a search, or press Subscribe on a BI report or a view."))
    f = c.get("form") or {}
    form = L.form_panel("report", "New report, or change one (same name)", [
        L.field("name", "Name", "text", True, default=f.get("name") or ""), L.field("query", "Search", "text", True, default=f.get("query") or "", hint="TRD where mtm < -1000000"),
        L.field("schedule", "When", "text", True, options=c.get("when"), default=f.get("schedule") or ""),
        L.field("date", "Data for", "enum", options=[{"value": "today", "label": "the current business day"}, {"value": "previous", "label": "the business day before"}], default=f.get("date")),
        L.field("deliver", "Deliver to", "enum", options=[{"value": "folder", "label": "the reports folder"}, {"value": "webhook", "label": "a webhook"}], default=f.get("deliver")),
        L.field("format", "Format", "enum", options=[{"value": "csv", "label": "CSV"}, {"value": "jsonl", "label": "JSON Lines (one entity a line)"}], default=f.get("format")),
        L.field("webhook", "Webhook URL (if a webhook)", "text", default=f.get("webhook") or "", hint="https://hooks.example.com/drishti"),
        L.field("enabled", "Active", "boolean", default=True)], submit="Save report", action_route=L.route("/reports"))
    when = ("When: daily HH:MM, weekdays HH:MM, business-days HH:MM (skips holidays), hourly, or cron and six fields (a subscription also takes weekly mon HH:MM, monthly "
            "1|last HH:MM, each with business after it to move off a holiday, and after-load). Times are in the business-date zone. Email delivery needs SMTP settings on the server.")
    panels = [L.markdown("intro", "", intro), L.links("nav", "", nav)]
    panels += [L.alert("msg", "info", c["msg"], tone="ok")] if c.get("msg") else []
    panels += [L.alert("error", "error", c["error"], tone="bad")] if c.get("error") else []
    panels += [list_panel, form, L.markdown("when", "", when)]
    return L.vm("Reports and subscriptions", panels, L.page("Reports and subscriptions", section="personal"), controls=[L.control("find", "Find a report", "search", "")])


def alerts_all(cap: dict) -> dict:
    """All alerts (administrators): people's alerts, the board tiles that notify, the platform's own alerts; each a list with Pause and Delete on its rows."""
    c = cap["context"]
    pf = c.get("platform") or {}
    intro = ("Every person's alerts on numbers, and the board tiles that tell the people who read their board. Pause or remove any of them. You see names, states and the "
             "words of each message, which hold only what the person it was sent to may see; you do not see anyone's numbers by being here.")
    items = [[a.get("owner"), a.get("name"), a.get("label"), a.get("describe"), f"{(a.get('trigger') or {}).get('mode', '')}", L.cell("State", a.get("standing")),
              (a.get("last") or {}).get("action") or "—"] for a in c.get("items") or []]
    people = (L.table("people", "People's alerts", ["Owner", "Name", "Watching", "Tell when", "Look", "State", "Last"], items,
                      row_actions=[L.action("pause", "Pause"), L.action("delete", "Delete")], actions=[L.action("mine", "My alerts", L.route("/alerts"))])
              if items else L.markdown("people", "People's alerts", "Nobody has made an alert on a number yet."))
    boards = c.get("boards") or []
    tiles = (L.table("boards", "Board tiles that notify", ["Board", "Tile", "Tells when", "Look", "Told now", "Latest"],
                     [[b["board"]["board"], b.get("title"), b.get("describe"), (b.get("trigger") or {}).get("mode", ""), str(b.get("activeFor")), "—"] for b in boards])
             if boards else L.markdown("boards", "Board tiles that notify",
                                       "No published board has a tile with notify. Add notify: true to a tile's alert in the board's YAML."))
    opened = pf.get("open") or []
    if not pf.get("enabled"):
        plat = L.markdown("platform", "Platform alerts", "The platform alert rules are off on this server (drishti.metrics.alerts.enabled).")
    else:
        words = f"The rules of {pf.get('file', '')}, read against this server's own meters" + (f" ({pf['member']})" if pf.get("member") else "") + ". Acknowledge, snooze or assign an open one on Alerts."
        plat = L.group("platform", f"Platform alerts {len(opened)} open", [("", [L.markdown("rules", "", words)] + (
            [L.table("open", "", ["Opened", "Severity", "Rule", "Summary"], [[o.get("openedAt", "")[:16].replace("T", " "), L.cell("Severity", o.get("severity"), tone="warn"), o.get("rule"), o.get("summary")] for o in opened])]
            if opened else [L.markdown("none", "", "None open.")]))])
    panels = [L.markdown("intro", "", intro)]
    panels += [L.alert("msg", "info", c["msg"], tone="ok")] if c.get("msg") else []
    panels += [L.alert("error", "error", c["error"], tone="bad")] if c.get("error") else []
    panels += [people, tiles, plat]
    return L.vm("All alerts", panels, L.page("All alerts", section="personal"))


SHADOWS = {"personal": {"reports.html": reports, "alerts_all.html": alerts_all}}
