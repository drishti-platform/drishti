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


"""The server's lake-maintenance entry (``server/lakes/maintain``): the one place the settings file, schedules, ownership rule, history and a
run are handled for Admin -> Lakes -> Maintain. The server (Java) starts this as a supervised job per call, hands it a JSON request
(``--in``) and reads the JSON answer (``--out``); nothing here is a daemon, a web server or a second engine: the engine is ``maintain.py``
(Drishti Lake's LakeMaintain underneath), the file is ``<data>/lakes/lake-maintenance.yaml``, the same one ``drishti.py lake maintain`` reads.

    python tools/lake/maintapi.py <verb> --data <data> --in request.json --out answer.json [--cancel cancel-file]

Verbs: ``overview`` (tables with owner and settings, schedules, last 50 history entries), ``command`` (the ``lake maintain`` line for a
selection), ``settings`` (save per-table settings), ``schedule-add``, ``schedule-pause``, ``schedule-delete``, ``due`` (the after-build
schedules due now, marked as run, and the timed schedules), ``fire`` (a timed schedule the server's scheduler fired), ``run`` (a run: progress is written to ``--out`` after each table, the file's ``state`` ends at done, failed or
cancelled; ``--cancel`` names a file whose presence stops the run before its next table). An answer is the result, or
``{"error": {"status", "code", "detail"}}``. Roots the request names (``roots``) are the only ones touched: the server's own lake roots."""
from __future__ import annotations

import argparse
import json
import os
import re
import sys
import time
from datetime import datetime
from pathlib import Path
from zoneinfo import ZoneInfo

import maintconfig as mc
import maintain
import maintschedule as ms
import ownership as own

TABLE = re.compile(r"^[A-Za-z0-9][A-Za-z0-9_.-]{0,63}/[A-Za-z0-9][A-Za-z0-9_.-]{0,63}$")
SCHEDULE_NAME = re.compile(r"^[A-Za-z0-9][A-Za-z0-9 _.-]{0,47}$")


class ApiError(Exception):
    def __init__(self, status: int, detail: str, code: str = "DRS-5001"):
        super().__init__(detail)
        self.status, self.detail, self.code = status, detail, code


def human_bytes(n) -> str:
    if not n:
        return "0 B"
    n = float(n)
    for unit in ("B", "KB", "MB", "GB"):
        if n < 1024 or unit == "GB":
            return f"{n:,.0f} {unit}" if unit == "B" else f"{n:,.1f} {unit}"
        n /= 1024
    return str(n)


class Context:
    def __init__(self, data: Path, roots: list[str]):
        self.data, self.roots = data, [str(r) for r in roots]

    @property
    def config_file(self) -> Path:
        return mc.default_path(self.data)

    def config(self) -> dict:
        try:
            return mc.load(self.config_file)
        except ValueError as e:
            raise ApiError(409, f"{self.config_file}: {e}") from e

    def history_file(self, config=None) -> Path:
        return mc.history_path(config if config is not None else self.config(), self.data)

    def zone(self, config: dict) -> ZoneInfo:
        try:
            return ZoneInfo(str((config.get("schedule") or {}).get("zone") or "America/New_York"))
        except Exception:  # noqa: BLE001 - a bad zone name in the file: the default
            return ZoneInfo("America/New_York")

    def check_selection(self, selection, owned_only: bool = True) -> dict[str, list[str]]:
        if not isinstance(selection, dict) or not selection:
            raise ApiError(400, "pick at least one table")
        out = {}
        for root, names in selection.items():
            if str(root) not in self.roots:
                raise ApiError(400, "choose tables under the lake roots this server serves (its lake files, config/lakes/)")
            if not isinstance(names, list) or not names or not all(isinstance(n, str) and TABLE.match(n) for n in names):
                raise ApiError(400, "tables are named domain/table")
            if owned_only:
                built = own.built(root)
                foreign = [n for n in names if n not in built]
                if foreign:
                    raise ApiError(403, f"{', '.join(foreign)}: {own.FOREIGN}; this server never compacts or vacuums such a table", "DRS-5002")
            out[str(root)] = sorted(set(names))
        return out

    def edit(self, change) -> dict:
        config = self.config()
        out = change(config)
        mc.save(self.config_file, config)
        return out or {}


def overview(cx: Context, req: dict) -> dict:
    config = cx.config()
    built = {r: own.built(r) for r in cx.roots}
    rows = []
    for t in req.get("figures") or []:
        name, root = t.get("table"), t.get("root")
        if not name or root not in built:
            continue
        rec = built[root].get(name)
        rows.append({"root": root, "table": name, "lake": t.get("lake"), "name": t.get("name"), "domain": t.get("domain"), "format": t.get("format") or "delta",
                     "owned": rec is not None, "owner": rec, "reason": None if rec else own.FOREIGN, "settings": mc.table_settings(config, root, name),
                     "files": t.get("files"), "size": human_bytes(t.get("bytes")), "bytes": t.get("bytes"), "error": t.get("error")})
    zone = cx.zone(config)
    sched = ms.Scheduler(mc.state_path(config, cx.data))
    schedules = [{**s, "lastRun": sched.view(s).get("lastRun")} for s in mc.schedules(config)]
    return {"tables": rows, "schedules": schedules, "history": mc.history(cx.history_file(config), 50), "configFile": str(cx.config_file),
            "historyFile": str(cx.history_file(config)), "zone": str(zone), "vacuumSafeHours": mc.VACUUM_SAFE_HOURS, "defaults": mc.TABLE_DEFAULTS}


def command(cx: Context, req: dict) -> dict:
    sel = cx.check_selection(req.get("tables"), owned_only=False)
    return {"command": mc.command(cx.config_file, sel, bool(req.get("dryRun"))), "configFile": str(cx.config_file)}


def settings(cx: Context, req: dict) -> dict:
    sel = cx.check_selection(req.get("tables"))
    try:
        clean, warn = mc.clean_settings(req.get("settings") or {})
    except (TypeError, ValueError) as e:
        raise ApiError(400, str(e)) from e
    if not clean:
        raise ApiError(400, "send at least one setting")

    def change(config):
        for root, names in sel.items():
            for n in names:
                mc.set_table_settings(config, root, n, clean)
    cx.edit(change)
    return {"saved": clean, "warnings": warn, "tables": sum(len(v) for v in sel.values())}


def schedule_add(cx: Context, req: dict) -> dict:
    body = req.get("body") or {}
    sel = cx.check_selection(body.get("tables"))
    if len(sel) != 1:
        raise ApiError(400, "a schedule maintains tables of one lake: pick tables of one root")
    name = str(body.get("name") or "").strip()
    if not SCHEDULE_NAME.match(name):
        raise ApiError(400, "name the schedule (letters, digits, spaces, - _ .)")
    if req.get("whenError"):                                         # the server read the time (days and time, cron text or after-build)
        raise ApiError(400, f"the time: {req['whenError']}")
    when = " ".join(str(req.get("when") or "").split())
    if not when:
        raise ApiError(400, "the time: say when (days and a time, cron text, or after every build)")
    (root, names), = sel.items()

    def change(config):
        if any(s.get("name") == name for s in mc.schedules(config) if mc.same_root(s["root"], root)):
            raise ApiError(409, f"this lake already has a schedule named {name!r}", "DRS-5032")
        lake = mc.lake_entry(config, root, create=True)
        lake.setdefault("schedules", []).append({"name": name, "when": when, "tables": names, "paused": False, "by": req.get("by") or "admin",
                                                 "roles": sorted(req.get("roles") or []), "created": mc.now_iso()})
    cx.edit(change)
    return {"name": name, "when": when, "root": root, "tables": names}


def _find(config: dict, root: str, name: str) -> tuple[dict, dict]:
    lake = mc.lake_entry(config, root)
    for s in (lake or {}).get("schedules") or []:
        if s.get("name") == name:
            return lake, s
    raise ApiError(404, f"no schedule named {name!r} on this lake", "DRS-5033")


def _known_root(cx: Context, root: str) -> str:
    if root not in cx.roots:
        raise ApiError(400, "choose a schedule under the lake roots this server serves")
    return root


def schedule_pause(cx: Context, req: dict) -> dict:
    root, name = _known_root(cx, str(req.get("root") or "")), str(req.get("name") or "")

    def change(config):
        _find(config, root, name)[1]["paused"] = bool(req.get("paused"))
        return {"name": name, "paused": bool(req.get("paused"))}
    return cx.edit(change)


def schedule_delete(cx: Context, req: dict) -> dict:
    root, name = _known_root(cx, str(req.get("root") or "")), str(req.get("name") or "")

    def change(config):
        lake, s = _find(config, root, name)
        lake["schedules"].remove(s)
        if not lake["schedules"]:
            del lake["schedules"]
        return {"name": name, "deleted": True}
    return cx.edit(change)


def due(cx: Context, req: dict) -> dict:
    """The after-build schedules due now (those of this server's roots, not of a lake in ``busy``), each marked as run, and every timed
    schedule the server's scheduler fires: ``{due: [{root, tables, schedule, by, roles, note}], timed: [{root, name, when, since}], zone}``.
    An after-build schedule whose tables are none the lake tool built is marked run and not returned."""
    config = cx.config()
    schedules = [s for s in mc.schedules(config) if any(mc.same_root(s["root"], r) for r in cx.roots)]
    zone = cx.zone(config)
    if not schedules:
        return {"due": [], "timed": [], "zone": str(zone)}
    now = datetime.fromisoformat(req["now"]) if req.get("now") else datetime.now(zone)
    busy = set(req.get("busy") or [])
    built = {s["root"]: {k: v.get("lastBuild") for k, v in own.built(s["root"]).items()} for s in schedules}
    sched = ms.Scheduler(mc.state_path(config, cx.data))
    out = []
    for s, why in sched.due(schedules, now, built):
        root = next(r for r in cx.roots if mc.same_root(s["root"], r))
        if root in busy:
            continue                                                  # the next look tries again
        names = [n for n in s.get("tables") or [] if n in built.get(s["root"], {})]
        if names:
            out.append({"root": root, "tables": names, "schedule": s.get("name"), "by": s.get("by") or "schedule", "roles": s.get("roles") or ["admin"],
                        "note": None})
        sched.ran(s, now, built)
    timed = [{"root": next(r for r in cx.roots if mc.same_root(s["root"], r)), "name": s.get("name"), "when": s.get("when"), "since": sched.since(s)}
             for s in schedules if s.get("when") and s["when"] != ms.AFTER_BUILD and not s.get("paused")]
    return {"due": out, "timed": timed, "zone": str(zone)}


def fire(cx: Context, req: dict) -> dict:
    """A timed schedule the server's scheduler fired (``root``, ``name``): ``{fire: {root, tables, schedule, by, roles}}`` marked as run, or
    ``{fire: null, why}`` when it is gone, paused, after-build, or none of its tables is one the lake tool built here."""
    config = cx.config()
    root = _known_root(cx, str(req.get("root") or ""))
    name = str(req.get("name") or "")
    s = next((x for x in mc.schedules(config) if x.get("name") == name and mc.same_root(x["root"], root)), None)
    if s is None or s.get("paused") or not s.get("when") or s["when"] == ms.AFTER_BUILD:
        return {"fire": None, "why": f"no timed schedule named {name!r} runs on this lake"}
    built = {s["root"]: {k: v.get("lastBuild") for k, v in own.built(s["root"]).items()}}
    now = datetime.fromisoformat(req["now"]) if req.get("now") else datetime.now(cx.zone(config))
    ms.Scheduler(mc.state_path(config, cx.data)).ran(s, now, built)
    names = [n for n in s.get("tables") or [] if n in built.get(s["root"], {})]
    if not names:
        return {"fire": None, "why": "none of its tables is one the lake tool built here"}
    return {"fire": {"root": root, "tables": names, "schedule": name, "by": s.get("by") or "schedule", "roles": s.get("roles") or ["admin"]}}


def _slim(res: dict) -> dict:
    keep = ("name", "root", "before", "after", "estimate", "retention", "row-retention", "compact", "checkpoint", "vacuum", "error", "skipped", "forced", "signal", "dryRun")
    return {k: v for k, v in res.items() if k in keep}


def run(cx: Context, req: dict, out: Path, cancel: Path | None) -> dict:
    """A run, its progress kept in ``out`` (atomically replaced after each table)."""
    sel = cx.check_selection(req.get("tables"))
    dry = bool(req.get("dryRun"))
    state = {"id": req.get("id"), "by": req.get("by"), "dryRun": dry, "schedule": req.get("schedule"), "note": req.get("note"), "state": "running",
             "current": None, "results": [], "entry": None, "error": None, "signals": [], "total": sum(len(v) for v in sel.values()), "pid": os.getpid()}
    t0 = time.time()

    def write():
        state["seconds"] = round(time.time() - t0, 1)
        tmp = out.with_suffix(".part")
        tmp.write_text(json.dumps(state, default=str), encoding="utf-8")
        os.replace(tmp, out)
    write()
    started = mc.now_iso()
    try:
        config = cx.config()
        for root in sel:
            mc.lake_entry(config, root, create=True)               # a root the file does not list yet: its defaults

        def heard(event, res):
            if event == "start":
                state["current"] = res["name"]
            elif event in ("done", "skipped"):
                state["results"].append(_slim(res))
                state["current"] = None
            write()
        report = maintain.run_detailed(config, dry, None, False, tables_spec=sel, cancel=lambda: bool(cancel and cancel.exists()),
                                       on_event=heard, quiet=True)
        state["results"] = [_slim(t) for t in report["tables"]]
        if not dry:
            state["signals"] = [{"pack": p, "table": t, "body": b} for p, t, b in maintain.signal_bodies(report["tables"], "maintain-" + str(req.get("id")))]
        entry = maintain.history_entry(report, dry, req.get("by") or "admin", req.get("schedule"), req.get("note"), started)
        state["entry"] = entry
        mc.record(cx.history_file(config), entry)
        state["state"] = "cancelled" if report.get("cancelled") else "failed" if entry["outcome"] == "failed" else "done"
    except Exception as e:  # noqa: BLE001 - the page shows why
        state["error"], state["state"] = f"{type(e).__name__}: {e}", "failed"
    state["current"] = None
    write()
    return state


def check(cx: Context, req: dict) -> dict:
    return {"tables": cx.check_selection(req.get("tables"))}


VERBS = {"check": check, "overview": overview, "command": command, "settings": settings, "schedule-add": schedule_add, "schedule-pause": schedule_pause,
         "schedule-delete": schedule_delete, "due": due, "fire": fire}


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("verb", choices=sorted(VERBS) + ["run"])
    ap.add_argument("--data", required=True)
    ap.add_argument("--in", dest="inp", required=True)
    ap.add_argument("--out", required=True)
    ap.add_argument("--cancel", default=None)
    a = ap.parse_args(argv)
    req = json.loads(Path(a.inp).read_text(encoding="utf-8"))
    cx = Context(Path(a.data), req.get("roots") or [])
    out = Path(a.out)
    try:
        if a.verb == "run":
            run(cx, req, out, Path(a.cancel) if a.cancel else None)
            return 0
        answer = VERBS[a.verb](cx, req)
    except ApiError as e:
        answer = {"error": {"status": e.status, "code": e.code, "detail": e.detail}}
    tmp = out.with_suffix(".part")
    tmp.write_text(json.dumps(answer, default=str), encoding="utf-8")
    os.replace(tmp, out)
    return 0


if __name__ == "__main__":
    sys.exit(main())
