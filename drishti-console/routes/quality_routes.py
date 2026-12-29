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

"""Data quality and data issues in the console (docs/guides/DATA_QUALITY.md section 6; the picked mock-ups 2A and 3A in
docs/lenses/mockups/quality/): the Data quality page of one kind and date (the state, the hold banner with Release, the last business
dates, one rules table with each rule's trend, the history) and the Issues inbox (filter chips, one table, the chosen issue in a drawer
with its facts, actions and thread). Both are drawn from the server's quality and issues APIs as the signed-in person: the server decides
who may see what (keys and masked figures are left out for a limited reader) and who may act; a refusal comes back in its words."""
from __future__ import annotations

import datetime as dt
import re

from fastapi import APIRouter, Request
from fastapi.responses import JSONResponse

from core.backend import BackendError
from core.csrf import json_body
from routes.common import bad_request, ident, local_zone, localise, problem, render

router = APIRouter(include_in_schema=False)
KIND = re.compile(r"^[a-z][a-z0-9_-]{0,63}$")
ID = re.compile(r"^[A-Za-z0-9._:-]{1,80}$")
DATE = re.compile(r"^\d{4}-\d{2}-\d{2}$")
ACTIONS = ("acknowledge", "resolve", "waive", "reopen", "assign")
#: the Issues inbox's chips: (key, words, the server's state filter, mine, overdue only)
CHIPS = (("live", "Open + acknowledged", "live", False, False), ("mine", "Mine", "live", True, False), ("overdue", "Overdue", "live", False, True),
         ("resolved", "Resolved", "resolved", False, False), ("waived", "Waived", "waived", False, False))
#: a result's state as the page draws it: glyph and words, never colour alone
GLYPH = {"pass": ("✓", "pass"), "warn": ("⚠", "warn"), "fail": ("✗", "fail"), "not-run": ("⊘", "not run")}
TREND_DAYS = 10
TREND_SPAN = 21                                   # calendar days read back for the last ten business dates


def _backend(request: Request):
    return request.app.state.backend


def _today(request: Request) -> str:
    current = (getattr(request.state, "business_date", None) or {}).get("current")
    return current if isinstance(current, str) and DATE.match(current) else dt.date.today().isoformat()


def _date(text: str) -> str | None:
    if not text or not DATE.match(text):
        return None
    try:
        return dt.date.fromisoformat(text).isoformat()
    except ValueError:
        return None


def _date_state(results: list) -> str:
    """One business date's word from its newest results: fail (a hold rule failed), warn, not-run, or pass."""
    states = {r.get("state") for r in results}
    for s in ("fail", "warn", "not-run"):
        if s in states:
            return s
    return "pass" if states else ""


def _newest_per_rule(rows: list) -> dict:
    out: dict = {}
    for r in rows:                                 # the newest run of a rule on a date wins
        key = (r.get("date"), r.get("rule"))
        if key not in out or str(r.get("at") or "") > str(out[key].get("at") or ""):
            out[key] = r
    return out


def build_page(state: dict, rules: dict, latest: list, trend_rows: list, holds: list, date: str) -> dict:
    """What the Data quality page draws, from the server's answers only (the page infers nothing the server did not say)."""
    newest = _newest_per_rule(trend_rows)
    dates = sorted({d for d, _ in newest} | {date})[-TREND_DAYS:]
    per_date = {d: _date_state([r for (rd, _), r in newest.items() if rd == d]) for d in dates}
    by_rule = {r.get("rule"): r for r in latest}
    rows, seen = [], set()
    for rule in rules.get("rules") or []:
        name = rule.get("name")
        seen.add(name)
        rows.append(_row(name, rule, by_rule.get(name), newest, dates))
    for name, res in by_rule.items():             # results with no rule in the contract: an engine's finding, the expected load
        if name not in seen:
            rows.append(_row(name, {"rule": res.get("ruleKind"), "onFail": res.get("onFail"), "words": ""}, res, newest, dates))
    order = {"fail": 0, "warn": 1, "not-run": 2, "pass": 3, "": 4}
    rows.sort(key=lambda r: (order.get(r["state"], 4), r["name"] or ""))
    active = [h for h in holds if h.get("state") in ("held", "releasing")]
    history = []
    for h in holds:
        history.append({"at": h.get("placedAt"), "what": f"Hold placed ({h.get('rule') or 'by hand'}): {h.get('reason') or ''}".strip(),
                        "who": h.get("placedBy")})
        if h.get("state") == "releasing":
            history.append({"at": h.get("releasedAt") or h.get("placedAt"), "what": "Release asked, waiting for approval", "who": h.get("releasedBy")})
        if h.get("releasedAt") and h.get("state") == "released":
            history.append({"at": h.get("releasedAt"), "what": f"Hold released: {h.get('releaseReason') or ''}".strip(), "who": h.get("releasedBy")})
    runs = sorted({(r.get("runId"), r.get("at"), r.get("loadId")) for r in latest if r.get("runId")}, key=lambda x: str(x[1] or ""))
    for run_id, at, load_id in runs:
        history.append({"at": at, "what": f"Checked (run {run_id}" + (f", load {load_id})" if load_id else ")"), "who": "rule"})
    history.sort(key=lambda e: str(e.get("at") or ""), reverse=True)
    return {"state": state, "rows": rows, "dates": [{"date": d, "state": per_date[d], "glyph": GLYPH.get(per_date[d], ("·", "not checked"))}
                                                     for d in dates],
            "holds": active, "history": history, "problems": rules.get("problems") or [], "owner": rules.get("owner")}


def _row(name: str, rule: dict, res: dict | None, newest: dict, dates: list) -> dict:
    state = (res or {}).get("state") or ""
    return {"name": name, "rule": rule.get("rule"), "onFail": rule.get("onFail") or (res or {}).get("onFail"), "words": rule.get("words") or "",
            "implied": bool(rule.get("implied")), "state": state, "glyph": GLYPH.get(state, ("·", "not checked")),
            "failing": (res or {}).get("failing"), "limit": (res or {}).get("limit"), "value": (res or {}).get("value"),
            "said": (res or {}).get("words") or "", "sampleKeys": (res or {}).get("sampleKeys") or [], "keysHidden": bool((res or {}).get("keysHidden")),
            "fields": (res or {}).get("fields") or rule.get("fields") or [],
            "trend": [GLYPH.get((newest.get((d, name)) or {}).get("state") or "", ("·", "not checked")) for d in dates]}


@router.get("/quality")
async def quality_page(request: Request, kind: str = "", date: str = ""):
    """The Data quality page of one kind and date (mock-up 2A); with no kind, the kind picker and the holds now in place."""
    day = _date(date) or _today(request)
    me, b = ident(request), _backend(request)
    ctx: dict = {"kind": kind if KIND.match(kind or "") else "", "date": day, "error": "", "page": None, "open_holds": []}
    try:
        if ctx["kind"]:
            k = ctx["kind"]
            start = (dt.date.fromisoformat(day) - dt.timedelta(days=TREND_SPAN)).isoformat()
            state = await b.quality_state(k, day, me)
            rules = await b.quality_rules(k, me)
            latest = (await b.quality_results(k, me, date=day)).get("results") or []
            trend = (await b.quality_results(k, me, start=start, end=day, limit=5000)).get("results") or []
            holds = (await b.quality_holds(k, day, me, active=False)).get("holds") or []
            ctx["page"] = localise(build_page(state, rules, latest, trend, holds, day), *local_zone(request))
        else:
            ctx["open_holds"] = localise((await b.quality_holds("", "", me)).get("holds") or [], *local_zone(request))
    except BackendError as e:
        ctx["error"] = e.detail or e.code
    return render(request, "quality.html", screen="quality", command_text="", **ctx)


@router.get("/issues")
async def issues_page(request: Request, chip: str = "live", kind: str = "", id: str = ""):
    """The Issues inbox (mock-up 3A): the chips, one table of the issues the person may see, overdue first; ``id`` opens one in the drawer."""
    chosen = next((c for c in CHIPS if c[0] == chip), CHIPS[0])
    k = kind if KIND.match(kind or "") else ""
    rows, error = [], ""
    try:
        got = await _backend(request).issues_list(ident(request), state=chosen[2], kind=k, mine=chosen[3])
        rows = [r for r in got.get("issues") or [] if not chosen[4] or r.get("overdue")]
    except BackendError as e:
        error = e.detail or e.code
    rows.sort(key=lambda r: (not r.get("overdue"), r.get("due") or "9999", r.get("id") or ""))
    return render(request, "issues.html", screen="issues", command_text="", chips=CHIPS, chip=chosen[0], kind=k, rows=rows, error=error,
                  open_id=id if ID.match(id or "") else "")


async def _answer(call):
    try:
        got = await call
    except BackendError as e:
        return problem(e)
    return JSONResponse(got if got is not None else {})


def _reason(body: dict, required: bool = True) -> str | None:
    text = str(body.get("reason") or "").strip()
    return text[:500] if text or not required else None


@router.post("/quality/api/run")
async def api_run(request: Request):
    body = await json_body(request)
    k, d = str(body.get("kind") or ""), _date(str(body.get("date") or ""))
    if not KIND.match(k) or not d:
        return bad_request("name a kind and a date (yyyy-MM-dd)")
    return await _answer(_backend(request).quality_run(k, d, ident(request)))


@router.post("/quality/api/holds")
async def api_place(request: Request):
    body = await json_body(request)
    k, d, why = str(body.get("kind") or ""), _date(str(body.get("date") or "")), _reason(body)
    if not KIND.match(k) or not d:
        return bad_request("name a kind and a date (yyyy-MM-dd)")
    if not why:
        return bad_request("a hold needs a reason")
    return await _answer(_backend(request).quality_place(k, d, why, ident(request)))


@router.post("/quality/api/holds/{hold_id}/release")
async def api_release(request: Request, hold_id: str):
    body = await json_body(request)
    why = _reason(body)
    if not ID.match(hold_id):
        return bad_request("not a hold id")
    if not why:
        return bad_request("a release needs a reason")
    return await _answer(_backend(request).quality_release(hold_id, why, ident(request)))


@router.get("/issues/api/{issue_id}")
async def api_issue(request: Request, issue_id: str):
    if not ID.match(issue_id):
        return bad_request("not an issue id")
    try:
        return JSONResponse(localise(await _backend(request).issue(issue_id, ident(request)), *local_zone(request)))
    except BackendError as e:
        return problem(e)


@router.post("/issues/api/{issue_id}/{action}")
async def api_issue_act(request: Request, issue_id: str, action: str):
    if not ID.match(issue_id) or action not in ACTIONS:
        return bad_request("an issue id and one of " + ", ".join(ACTIONS))
    body = await json_body(request)
    out = {"reason": _reason(body, required=False) or None, "user": str(body.get("user") or "").strip() or None,
           "until": _date(str(body.get("until") or "")) if body.get("until") else None}
    if action == "assign" and not out["user"]:
        return bad_request("assign names the person")
    return await _answer(_backend(request).issue_act(issue_id, action, {k: v for k, v in out.items() if v}, ident(request)))
