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

"""`drishti.py quality ...` and `drishti.py issues ...`: data quality from the command line (docs/guides/DATA_QUALITY.md): a kind's
state on a date, its results and rules, "check again", the data holds (place, release) and the issues (list, show, acknowledge,
resolve, waive, reopen, assign, open). Exit codes: 0, 1 (the server said no, or `quality state` is held or failed), 2 (usage)."""
from __future__ import annotations

import urllib.parse

EPILOG = ("examples:\n  drishti.py quality state trade 2026-12-24\n  drishti.py quality results trade 2026-12-24\n"
          "  drishti.py quality run trade 2026-12-24\n  drishti.py quality holds\n"
          "  drishti.py quality hold trade 2026-12-24 --reason \"the feed looks short\"\n"
          "  drishti.py quality release H-MJ3K2-1 --reason \"checked with the desk\"")
ISSUE_EPILOG = ("examples:\n  drishti.py issues list --state open\n  drishti.py issues show ISS-42\n"
                "  drishti.py issues acknowledge ISS-42 --reason \"looking\"\n  drishti.py issues assign ISS-42 --to raj\n"
                "  drishti.py issues waive ISS-42 --reason \"known vendor gap\" --until 2027-01-15")
ACTIONS = ("acknowledge", "resolve", "waive", "reopen", "assign")


def register(groups, srv, ctx: dict) -> None:
    """Adds ``quality state|results|rules|run|holds|hold|release`` and ``issues list|show|open|acknowledge|resolve|waive|reopen|assign``."""
    import argparse

    Api, CliError, say_json, load_date = ctx["Api"], ctx["CliError"], ctx["say_json"], ctx["load_date"]
    q = lambda s: urllib.parse.quote(s, safe=":@~+")   # noqa: E731

    def quality(a, extra) -> int:
        api = Api.from_args(a)
        c = a.quality_cmd
        if c == "state":
            res = api.json("GET", "/api/v1/quality/state?" + urllib.parse.urlencode({"kind": a.kind, "date": load_date(a.date)}))
            if a.json:
                say_json(res)
            else:
                print(f"{res['kind']} {res['date']}: {res['state']}  ({res.get('fail', 0)} hold, {res.get('warn', 0)} warn, "
                      f"{res.get('notRun', 0)} not run, {res.get('pass', 0)} pass)" + (f"  checked {res['runAt'][:19]}" if res.get("runAt") else ""))
                for h in res.get("holds") or []:
                    print(f"  held {h['id']}: {h['reason']}")
            return 1 if res.get("state") in ("held", "failed") else 0
        if c == "results":
            res = api.json("GET", "/api/v1/quality/results?" + urllib.parse.urlencode({"kind": a.kind, "date": load_date(a.date)}))
            if a.json:
                say_json(res)
                return 0
            for r in res.get("results") or []:
                keys = "" if not r.get("sampleKeys") else "  e.g. " + ", ".join(r["sampleKeys"][:5])
                print(f"{r['state']:<8}{r['rule']:<32}{r['onFail']:<5} {r['words']}{keys}")
            if not res.get("results"):
                print("not checked yet")
            return 0
        if c == "rules":
            res = api.json("GET", "/api/v1/quality/rules?" + urllib.parse.urlencode({"kind": a.kind}))
            if a.json:
                say_json(res)
                return 0
            for r in res.get("rules") or []:
                print(f"{r['name']:<32}{r['onFail']:<5} {'(implied) ' if r.get('implied') else ''}{r.get('words', '')}")
            for p in res.get("problems") or []:
                print("problem: " + p)
            return 0
        if c == "run":
            res = api.json("POST", "/api/v1/quality/run", {"kind": a.kind, "date": load_date(a.date)})
            say_json(res) if a.json else print(f"{res['kind']} {res['date']}: {res['queued']}")
            return 0
        if c == "holds":
            qs = {"active": str(not a.all).lower()}
            if a.kind:
                qs["kind"] = a.kind
            res = api.json("GET", "/api/v1/quality/holds?" + urllib.parse.urlencode(qs))
            if a.json:
                say_json(res)
                return 0
            for h in res.get("holds") or []:
                print(f"{h['id']:<18}{h['kind']:<18}{h['date']:<12}{h['state']:<10}{h['placedBy']:<12}{h['reason']}")
            if not res.get("holds"):
                print("no data holds")
            return 0
        if not (a.reason or "").strip():
            raise CliError("say why: --reason \"...\"", 2)
        if c == "hold":
            res = api.json("POST", "/api/v1/quality/holds", {"kind": a.kind, "date": load_date(a.date), "reason": a.reason})
        else:
            res = api.json("DELETE", f"/api/v1/quality/holds/{q(a.id_)}?" + urllib.parse.urlencode({"reason": a.reason}))
        say_json(res) if a.json else print(f"{res['id']} {res['kind']} {res['date']}  {str(res['state']).upper()}")
        return 0

    def issues(a, extra) -> int:
        api = Api.from_args(a)
        c = a.issues_cmd
        if c == "list":
            qs = {k: v for k, v in (("state", a.state), ("kind", a.kind)) if v}
            if a.mine:
                qs["mine"] = "true"
            res = api.json("GET", "/api/v1/issues" + ("?" + urllib.parse.urlencode(qs) if qs else ""))
            if a.json:
                say_json(res)
                return 0
            for i in res.get("issues") or []:
                print(f"{'!' if i.get('overdue') else ' '} {i['id']:<10}{i['state']:<13}{i['severity']:<5} {i['kind']:<16}{i['date']:<12}"
                      f"{(i.get('owner') or '-'):<10}{i['title']}")
            if not res.get("issues"):
                print("no issues")
            return 0
        if c == "show":
            res = api.json("GET", f"/api/v1/issues/{q(a.id_)}")
            if a.json:
                say_json(res)
                return 0
            print(f"{res['id']} {res['title']}  [{res['state']}, {res['severity']}]  {res['kind']} {res['date']}  owner {res.get('owner') or '-'}  due {res.get('due') or '-'}")
            print(f"  {res.get('failingWords', '')}" + ("  e.g. " + ", ".join(res["sampleKeys"]) if res.get("sampleKeys") else ""))
            if res.get("reason"):
                print(f"  {res.get('reasonCode') or ''} {res['reason']}".rstrip())
            return 0
        if c == "open":
            body = {"kind": a.kind, "date": load_date(a.date), "title": a.title, "severity": a.severity}
            res = api.json("POST", "/api/v1/issues", body)
        else:
            body = {"reason": a.reason or "", "user": getattr(a, "owner", None), "until": getattr(a, "until", None) and load_date(a.until)}
            res = api.json("POST", f"/api/v1/issues/{q(a.id_)}/{c}", {k: v for k, v in body.items() if v})
        say_json(res) if a.json else print(f"{res['id']} {res['title']}  {str(res['state']).upper()}")
        return 0

    p = groups.add_parser("quality", help="quality: a kind's data quality on a date, its results and rules, check again, data holds",
                          description=__doc__.split("\n\n")[0], epilog=EPILOG, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = p.add_subparsers(dest="quality_cmd", required=True)
    for name, what in (("state", "the state of a kind on a date (exit 1 when held or failed)"), ("results", "the newest result of every rule"),
                       ("run", "check again (the quality:run permission)"), ("hold", "place a data hold by hand (quality:hold)")):
        s = sub.add_parser(name, help=what, description=f"quality {name}: {what}", parents=[srv])
        s.add_argument("kind")
        s.add_argument("date", help="the business date, yyyy-MM-dd (or today, yesterday)")
        if name == "hold":
            s.add_argument("--reason", required=True)
    s = sub.add_parser("rules", help="the rules of a kind (with the site's changes) and any problem compiling them", parents=[srv])
    s.add_argument("kind")
    s = sub.add_parser("holds", help="the data holds (active; --all for released too)", parents=[srv])
    s.add_argument("--kind")
    s.add_argument("--all", action="store_true")
    s = sub.add_parser("release", help="release a data hold (quality:release; with four-eyes on, asks for approval)", parents=[srv])
    s.add_argument("id_", metavar="ID")
    s.add_argument("--reason", required=True)
    p.set_defaults(func=quality, cmd=None)

    ip = groups.add_parser("issues", help="issues: data issues (list, show, open, acknowledge, resolve, waive, reopen, assign)",
                           description="issues: data issues raised by the checks, the load expectations and people", epilog=ISSUE_EPILOG,
                           formatter_class=argparse.RawDescriptionHelpFormatter)
    isub = ip.add_subparsers(dest="issues_cmd", required=True)
    s = isub.add_parser("list", help="the issues you may see, overdue first", parents=[srv])
    s.add_argument("--state", choices=["open", "acknowledged", "resolved", "waived", "live"])
    s.add_argument("--kind")
    s.add_argument("--mine", action="store_true", help="only the issues you own")
    s = isub.add_parser("show", help="one issue", parents=[srv])
    s.add_argument("id_", metavar="ID")
    s = isub.add_parser("open", help="open an issue by hand (issues:manage)", parents=[srv])
    s.add_argument("kind")
    s.add_argument("date")
    s.add_argument("--title", required=True)
    s.add_argument("--severity", choices=["warn", "hold"], default="warn")
    for name in ACTIONS:
        s = isub.add_parser(name, help=f"{name} an issue (issues:manage; a waive of a hold issue also needs quality:release)", parents=[srv])
        s.add_argument("id_", metavar="ID")
        s.add_argument("--reason", help="why (required to resolve, waive or reopen)")
        if name == "assign":
            s.add_argument("--to", dest="owner", required=True, metavar="USER", help="the person who owns the issue from now on")
        if name == "waive":
            s.add_argument("--until", help="the waiver ends on this date; a later failure reopens the issue")
    ip.set_defaults(func=issues, cmd=None)
