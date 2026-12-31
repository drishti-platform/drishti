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

"""What lake maintenance schedules last did, and the ``after-build`` event, for the server's lake maintenance (``tools/lake/maintapi.py``);
``lake maintain`` from a terminal or cron runs once and has no scheduler.

A schedule is either a time, as five-field cron text (minute hour day-of-month month weekday, in the schedule zone ``schedule.zone``,
default America/New_York), which the server's scheduler (Drishti Jobs) reads and fires, missed runs caught up once at the next start; or
``after-build``: after every build of one of its tables (a new ``lastBuild`` in the lake tool's build record), which is decided here, on the
server's look every 30 seconds on the one node that owns the schedules."""
from __future__ import annotations

import json
import os
import pathlib
from datetime import datetime

AFTER_BUILD = "after-build"


def due(schedule: dict, state: dict, built: dict[str, str] | None = None) -> str | None:
    """Why the after-build ``schedule`` should run now, or None (a timed schedule is the server scheduler's). ``state`` is what was kept
    for it ({builds}); ``built`` the tables' lastBuild stamps ({"<domain>/<table>": iso})."""
    if schedule.get("paused") or (schedule.get("when") or "") != AFTER_BUILD:
        return None
    seen = state.get("builds") or {}
    new = [t for t in schedule.get("tables") or [] if (built or {}).get(t) and (built or {}).get(t) != seen.get(t)]
    if new:
        return "after the build of " + ", ".join(new)
    return None


class Scheduler:
    """The schedules' state ({"<root>|<name>": {created, lastRun, builds; lastFire as the lake's own scheduler last kept it}}), kept in a
    JSON file beside the history so a restart knows what ran. Used by the server's lake maintenance (maintapi.py)."""

    def __init__(self, path):
        self.path = pathlib.Path(path)
        try:
            self.state = json.loads(self.path.read_text(encoding="utf-8")) if self.path.is_file() else {}
        except ValueError:
            self.state = {}

    @staticmethod
    def key(s: dict) -> str:
        return f"{s.get('root')}|{s.get('name')}"

    def save(self) -> None:
        self.path.parent.mkdir(parents=True, exist_ok=True)
        tmp = self.path.with_name(self.path.name + ".writing")
        tmp.write_text(json.dumps(self.state, indent=2, sort_keys=True), encoding="utf-8")
        os.replace(tmp, self.path)

    def due(self, schedules: list[dict], now: datetime, built: dict[str, dict[str, str]]) -> list[tuple[dict, str]]:
        """The after-build schedules to run now with the reason; ``built`` is {root: {domain/table: lastBuild}}. A new schedule is
        remembered (created now; an after-build one remembers the current builds) and runs from its next build or time."""
        out, dirty = [], False
        live = {self.key(s) for s in schedules}
        for k in [k for k in self.state if k not in live]:
            del self.state[k]
            dirty = True
        for s in schedules:
            st = self.state.get(self.key(s))
            stamps = {t: v for t, v in (built.get(str(s.get("root"))) or {}).items() if t in (s.get("tables") or [])}
            if st is None:
                self.state[self.key(s)] = {"created": now.isoformat(), "builds": stamps}
                dirty = True
                continue
            why = due(s, st, built.get(str(s.get("root"))) or {})
            if why:
                out.append((s, why))
        if dirty:
            self.save()
        return out

    def ran(self, s: dict, now: datetime, built: dict[str, dict[str, str]]) -> None:
        st = self.state.setdefault(self.key(s), {"created": now.isoformat()})
        st["lastRun"] = now.isoformat()
        st["builds"] = {t: v for t, v in (built.get(str(s.get("root"))) or {}).items() if t in (s.get("tables") or [])}
        self.save()

    def view(self, s: dict) -> dict:
        return self.state.get(self.key(s)) or {}

    def since(self, s: dict) -> str | None:
        """The last fire a timed schedule is known to have had (its last run, or the lake's own scheduler's last fire), else when it was
        first seen: the server's scheduler catches up a fire missed after it."""
        st = self.view(s)
        known = [v for v in (st.get("lastFire"), st.get("lastRun")) if v]
        return max(known, key=lambda v: datetime.fromisoformat(v)) if known else st.get("created")
