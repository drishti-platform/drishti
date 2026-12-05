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

"""The lake-maintenance YAML (one file for ``drishti.py lake maintain --config`` and Admin → Lakes) and the history of runs.

    schedule: {zone: America/New_York}                    # the zone the schedules' times and the retention's "today" are read in
    history: data/lakes/maintenance-history.jsonl         # optional; default <data>/lakes/maintenance-history.jsonl
    lakes:
      - root: data/delta
        format: delta                 # delta (the default) or iceberg; auto finds Iceberg tables under a local root too
        domains: ["*"]
        keep-business-days: null      # lake defaults; null keeps every business date
        target-file-mb: 128
        checkpoint: true
        vacuum-hours: 168
        tables:                       # per table, over the lake's defaults
          trading/trade_endur: {keep-business-days: 260, target-file-mb: 64, checkpoint: true, vacuum-hours: 168}
        schedules:
          - name: nightly
            when: "30 2 * * 2-6"      # cron (minute hour day month weekday), or after-build
            tables: [trading/trade_endur]
            paused: false
            by: admin

The default file is ``<data>/lakes/lake-maintenance.yaml`` (``<data>`` is DRISHTI_DATA_DIR, else the repository's data folder). Saving writes a new file
and renames it over the old one, keeping every key this module does not know."""
from __future__ import annotations

import json
import os
import pathlib
import re
import shlex
from datetime import datetime

import yaml

SETTINGS = ("keep-business-days", "target-file-mb", "checkpoint", "vacuum-hours", "row-retention")
TABLE_DEFAULTS = {"row-retention": None, "keep-business-days": None, "target-file-mb": 128, "checkpoint": True, "vacuum-hours": 168}
#: settings Drishti no longer applies: refused where a file or a form names them, with what replaces each
RETIRED = {"orphan-hours": "orphan-hours is retired: Lake's vacuum removes the files no snapshot names once they are older than the table's "
                           "vacuum-hours (Lake never goes under its own 72-hour floor); set vacuum-hours instead and delete orphan-hours"}


def refuse_retired(mapping, where: str) -> None:
    """A mapping that names a retired setting is refused, naming what replaces it (never silently accepted)."""
    for k, why in RETIRED.items():
        if isinstance(mapping, dict) and k in mapping:
            raise ValueError(f"{where}: {why}")
VACUUM_SAFE_HOURS = 168
HISTORY_KEEP = 2000
#: the domains whose dates and time travel are kept at least this many years, whatever a table's settings say (the risk lake's inputs
#: and the published official results: 7 years, modules/banking/guides/VAR_GUIDE.md section 23.1 question 10). A lake's ``retain-years:`` mapping
#: changes it per domain (0: no floor).
RETAIN_YEARS = {"risk": 7, "risk-results": 7}
BUSINESS_DAYS_A_YEAR = 261


def retain_days(years: int) -> int:
    """Calendar days in ``years`` whole years, with their leap days (7 years: 2,557 days)."""
    return years * 365 + (years + 3) // 4


def retention_floor(name: str, conf: dict, retain: dict | None = None) -> tuple[dict, list[str]]:
    """A table's settings with its domain's floor applied (``name`` is <domain>/<table>): vacuum never removes a file younger than the
    kept years, and retention never deletes a business date younger than them; what was raised is said. Other domains: unchanged."""
    years = {**RETAIN_YEARS, **(retain or {})}.get(name.split("/")[0])
    if not years:
        return conf, []
    out, notes = dict(conf), []
    hours = retain_days(int(years)) * 24
    if conf.get("vacuum-hours") is not None and int(conf["vacuum-hours"]) < hours:
        out["vacuum-hours"] = hours
        notes.append(f"vacuum-hours {conf['vacuum-hours']} raised to {hours}: the {name.split('/')[0]} domain keeps {years} years of time travel")
    rr = conf.get("row-retention")
    if rr:        # rows are never dropped inside the kept years: the ttl is raised to them, and a row cap (which could drop younger rows) is not applied
        floor_ttl = f"{retain_days(int(years))}d"
        raised = not rr.get("ttl") or ttl_seconds(rr["ttl"]) < retain_days(int(years)) * 86400
        out["row-retention"] = {**{k: v for k, v in rr.items() if k != "max-rows"}, "ttl": floor_ttl if raised else rr["ttl"]}
        if raised or rr.get("max-rows"):
            notes.append(f"row-retention limited to ttl {floor_ttl}, no max-rows: the {name.split('/')[0]} domain keeps {years} years of rows")
    days = int(years) * BUSINESS_DAYS_A_YEAR
    if conf.get("keep-business-days") is not None and int(conf["keep-business-days"]) < days:
        out["keep-business-days"] = days
        notes.append(f"keep-business-days {conf['keep-business-days']} raised to {days}: the {name.split('/')[0]} domain keeps {years} years of dates")
    return out, notes


def ttl_seconds(ttl: str) -> float:
    """A row retention's ttl (``500ms``, ``30s``, ``15m``, ``8h``, ``1d``) in seconds."""
    t = str(ttl).strip().lower()
    unit = "ms" if t.endswith("ms") else t[-1]
    return int(t[:-len(unit)]) * {"ms": 0.001, "s": 1, "m": 60, "h": 3600, "d": 86400}[unit]


def hours_of(text) -> int | None:
    """A lake file's age (``168h``, ``7d``, ``7y``, or a number of hours) in hours; None when not given."""
    if text is None or str(text).strip() == "":
        return None
    t = str(text).strip().lower()
    unit = t[-1] if t[-1] in "hdy" else "h"
    n = float(t[:-1] if t[-1] in "hdy" else t)
    return int(n if unit == "h" else n * 24 if unit == "d" else retain_days(int(n)) * 24)


def from_lake_entry(entry: dict) -> tuple[dict, list[str]]:
    """The maintenance settings a lake file's table entry gives (docs/guides/DATA_LAKE_GUIDE.md section 2: ``retention``, ``maintenance``,
    ``time-travel``), in this module's keys, and notes for what it cannot act on. ``retention``: ``260`` or ``260d`` business dates,
    ``7y`` years; ``maintenance``: ``compaction`` (true/false), ``target-file-mb``, ``vacuum`` or ``expire-snapshots`` (an age: 168h, 7d),
    ``vacuum-hours``, ``checkpoint`` (true/false), ``checkpoint-interval`` (the writers' table property; here a
    checkpoint each run); ``time-travel``: old versions kept readable at least this long (vacuum and expire-snapshots never go below)."""
    out: dict = {}
    notes: list[str] = []
    refuse_retired(entry, "a lake file's table entry")
    refuse_retired(entry.get("maintenance"), "a lake file's table entry, maintenance")
    r = entry.get("retention")
    if r not in (None, ""):
        t = str(r).strip().lower()
        out["keep-business-days"] = int(float(t[:-1])) * BUSINESS_DAYS_A_YEAR if t.endswith("y") else int(float(t.rstrip("d")))
    rr = entry.get("row-retention") or {}      # retention: {ttl, on, max-rows}: rows dropped for their age (maintain_rows.py)
    if rr:
        out["row-retention"] = {k: rr[k] for k in ("ttl", "on", "max-rows") if rr.get(k) not in (None, "")}
    m = entry.get("maintenance") or {}
    truthy = lambda v: str(v).strip().lower() in ("true", "yes", "on", "1")   # noqa: E731
    if "compaction" in m:
        out["compact"] = truthy(m["compaction"])
    for k in ("target-file-mb", "vacuum-hours"):
        if m.get(k) not in (None, ""):
            out[k] = int(float(m[k]))
    for k in ("vacuum", "expire-snapshots"):
        if m.get(k) not in (None, ""):
            out["vacuum-hours"] = hours_of(m[k])
    if "checkpoint" in m:
        out["checkpoint"] = truthy(m["checkpoint"])
    if m.get("checkpoint-interval") not in (None, ""):
        out["checkpoint"] = True
        notes.append(f"checkpoint-interval {m['checkpoint-interval']}: the writers set it as the table's delta.checkpointInterval; maintenance "
                     "checkpoints each run")
    unknown = sorted(set(m) - {"compaction", "target-file-mb", "vacuum-hours", "vacuum", "expire-snapshots", "checkpoint",
                               "checkpoint-interval", "statistics"})
    if unknown:
        notes.append(f"maintenance keys not acted on: {unknown}")
    tt = hours_of(entry.get("time-travel"))
    if tt is not None:
        out["time-travel-hours"] = tt
    return out, notes


def with_time_travel(conf: dict) -> dict:
    """vacuum-hours raised to the lake file's time-travel (old versions readable that long): vacuum or expire-snapshots never go below."""
    tt = conf.pop("time-travel-hours", None)
    if tt is not None and conf.get("vacuum-hours") is not None and int(conf["vacuum-hours"]) < tt:
        conf["vacuum-hours"] = tt
    return conf


def lake_file_settings(root: str, lakes: list[dict] | None = None) -> dict[str, dict]:
    """``<domain>/<table>`` -> the lake file's entry, for the lake whose root is ``root`` (the lake files read by the one reader,
    tools/lake/lakeconfig.py; ``lakes`` is its dump, given by a caller that read it once). {} when no lake file describes the root or
    there is no reader (maintenance then goes by this file alone)."""
    if lakes is None:
        try:
            import lakeconfig
            lakes = lakeconfig.dump().get("lakes") or []
        except Exception:  # noqa: BLE001 - no Java reader: maintenance by the maintenance file alone
            return {}
    out: dict[str, dict] = {}
    for lake in lakes:
        if lake.get("root") and same_root(str(lake["root"]), root):
            for t in lake.get("tables") or []:
                out[t["path"]] = t
    return out


def floor_days(name: str, retain: dict | None = None) -> int:
    """The calendar days the table's domain keeps whatever its settings say (risk, risk-results: 2,557), or 0: what an Iceberg table's
    maintenance is given as --floor-days, so the Java side never drops a date or expires a snapshot inside it either."""
    years = {**RETAIN_YEARS, **(retain or {})}.get(name.split("/")[0])
    return retain_days(int(years)) if years else 0


def data_dir() -> pathlib.Path:
    """DRISHTI_DATA_DIR, else the repository's data folder (never ./data of wherever the command was started)."""
    import lakeconfig
    return lakeconfig.data_dir()


def default_path(data: pathlib.Path | None = None) -> pathlib.Path:
    return (data or data_dir()) / "lakes" / "lake-maintenance.yaml"


def history_path(config: dict, data: pathlib.Path | None = None) -> pathlib.Path:
    h = config.get("history")
    return pathlib.Path(str(h)) if h else (data or data_dir()) / "lakes" / "maintenance-history.jsonl"


def state_path(config: dict, data: pathlib.Path | None = None) -> pathlib.Path:
    """What the schedules last did (the server's lake maintenance keeps it), beside the history."""
    return history_path(config, data).parent / "maintenance-schedule-state.json"


def load(path: pathlib.Path) -> dict:
    if not path.is_file():
        return {}
    doc = yaml.safe_load(path.read_text(encoding="utf-8")) or {}
    if not isinstance(doc, dict):
        raise ValueError(f"{path} is not a lake-maintenance file (a mapping with lakes:)")
    refuse_retired(doc, str(path))
    for lake in doc.get("lakes") or []:
        refuse_retired(lake, f"{path}, lake {lake.get('root') if isinstance(lake, dict) else lake}")
        for t, v in ((lake.get("tables") or {}).items() if isinstance(lake, dict) else []):
            refuse_retired(v, f"{path}, table {t}")
    return doc


HEADER = ("# Delta Lake maintenance: drishti.py lake maintain --config <this file>, and Admin -> Lakes (both read and write it).\n"
          "# Guide: docs/guides/OPERATIONS_GUIDE.md\n")


def save(path: pathlib.Path, config: dict) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_name(path.name + ".writing")
    tmp.write_text(HEADER + yaml.safe_dump(config, sort_keys=False, default_flow_style=False, allow_unicode=True), encoding="utf-8")
    os.replace(tmp, path)


def lake_entry(config: dict, root: str, create: bool = False) -> dict | None:
    """The lakes[] entry whose root is ``root`` (paths compared resolved); with ``create`` a new one is added."""
    for lake in config.setdefault("lakes", []) if create else config.get("lakes") or []:
        if same_root(str(lake.get("root")), root):
            return lake
    if not create:
        return None
    lake = {"root": root, "domains": ["*"]}
    config["lakes"].append(lake)
    return lake


def same_root(a: str, b: str) -> bool:
    if "://" in a or "://" in b:
        return a.rstrip("/") == b.rstrip("/")
    return pathlib.Path(a).expanduser().resolve() == pathlib.Path(b).expanduser().resolve()


def table_settings(config: dict, root: str, table: str) -> dict:
    """The settings a table is maintained with: its own over its lake's over the defaults (``source`` says which were its own)."""
    lake = lake_entry(config, root) or {}
    own = ((lake.get("tables") or {}).get(table) or {})
    out = {k: own[k] if k in own else lake.get(k, TABLE_DEFAULTS[k]) for k in SETTINGS}
    out["own"] = sorted(k for k in SETTINGS if k in own)
    return out


def clean_settings(s: dict) -> tuple[dict, list[str]]:
    """Validated settings from a form ({setting: value}; blank retention keeps all) and the warnings to show beside them."""
    refuse_retired(s, "settings")
    out, warn = {}, []
    if "keep-business-days" in s:
        v = s["keep-business-days"]
        if v in (None, ""):
            out["keep-business-days"] = None
        else:
            n = int(v)
            if n < 1:
                raise ValueError("retention is a number of business days, 1 or more (blank keeps every date)")
            out["keep-business-days"] = n
    if "target-file-mb" in s:
        n = int(s["target-file-mb"] or TABLE_DEFAULTS["target-file-mb"])
        if not 1 <= n <= 4096:
            raise ValueError("the target file size is 1 to 4,096 MB")
        out["target-file-mb"] = n
    if "checkpoint" in s:
        out["checkpoint"] = bool(s["checkpoint"]) and str(s["checkpoint"]).lower() not in ("false", "0", "off", "no")
    if "vacuum-hours" in s:
        v = s["vacuum-hours"]
        if v in (None, ""):
            out["vacuum-hours"] = None
        else:
            n = int(v)
            if n < 0:
                raise ValueError("vacuum hours are 0 or more (blank: no vacuum)")
            out["vacuum-hours"] = n
            if n < VACUUM_SAFE_HOURS:
                warn.append(f"vacuum below {VACUUM_SAFE_HOURS} hours (7 days) removes files a reader or a 'known at' view may still need")
    if "row-retention" in s:
        rr = s["row-retention"] or {}
        keep = {k: str(rr[k]).strip() for k in ("ttl", "on", "max-rows") if rr.get(k) not in (None, "")}
        if keep.get("ttl") and not re.fullmatch(r"\d+(ms|s|m|h|d)", keep["ttl"].lower()):
            raise ValueError("a row retention's ttl is a time such as 30s, 15m, 8h or 1d")
        if keep.get("max-rows") and (not keep["max-rows"].isdigit() or int(keep["max-rows"]) < 1):
            raise ValueError("a row retention's max-rows is a whole number, 1 or more")
        out["row-retention"] = keep or None
    return out, warn


def set_table_settings(config: dict, root: str, table: str, settings: dict) -> None:
    lake = lake_entry(config, root, create=True)
    tables = lake.setdefault("tables", {})
    cur = tables.get(table) or {}
    cur.update(settings)
    tables[table] = cur


def schedules(config: dict) -> list[dict]:
    """Every schedule with its lake root."""
    return [{**s, "root": str(lake.get("root"))} for lake in config.get("lakes") or [] for s in lake.get("schedules") or []]


def command(config_file: pathlib.Path, selection: dict[str, list[str]], dry_run: bool = False) -> str:
    """The CLI line doing what the page does for these tables ({root: [domain/table]})."""
    parts = ["python3", "tools/drishti.py", "lake", "maintain", "--config", str(config_file), "--once"]
    names = [t if len(selection) == 1 else f"{r}|{t}" for r, ts in selection.items() for t in ts]
    if names:
        parts += ["--tables", ",".join(names)]
    if dry_run:
        parts.append("--dry-run")
    return " ".join(shlex.quote(p) for p in parts)


# ------------------------------------------------------------------------------------------------ history

def record(path: pathlib.Path, entry: dict) -> None:
    """Appends one run to the history (JSON Lines), keeping the last HISTORY_KEEP runs."""
    path.parent.mkdir(parents=True, exist_ok=True)
    with open(path, "a", encoding="utf-8") as fh:
        fh.write(json.dumps(entry, default=str) + "\n")
    try:
        lines = path.read_text(encoding="utf-8").splitlines()
    except OSError:
        return
    if len(lines) > HISTORY_KEEP * 1.2:
        tmp = path.with_name(path.name + ".writing")
        tmp.write_text("\n".join(lines[-HISTORY_KEEP:]) + "\n", encoding="utf-8")
        os.replace(tmp, path)


def history(path: pathlib.Path, limit: int = 50) -> list[dict]:
    """The last ``limit`` runs, newest first."""
    if not path.is_file():
        return []
    out = []
    for line in path.read_text(encoding="utf-8").splitlines()[-limit:]:
        try:
            out.append(json.loads(line))
        except ValueError:
            continue
    return out[::-1]


def history_text(rows: list[dict]) -> str:
    if not rows:
        return "no maintenance run yet"
    lines = []
    for r in rows:
        tabs = r.get("tables") or []
        after = "estimate" if r.get("dryRun") else "after"
        mb = [(t.get("before") or {}).get("mb", 0) for t in tabs], [(t.get(after) or {}).get("mb", 0) for t in tabs]
        files = [(t.get("before") or {}).get("files", 0) for t in tabs], [(t.get(after) or {}).get("files", 0) for t in tabs]
        lines.append(f"{r.get('at', '')}  {r.get('outcome', ''):<9} {'dry run' if r.get('dryRun') else 'run':<7} by {r.get('by') or '-'}"
                     + (f" (schedule {r['schedule']})" if r.get("schedule") else "")
                     + f"  {len(tabs)} table(s)  files {sum(files[0])} -> {sum(files[1])}  MB {sum(mb[0]):.2f} -> {sum(mb[1]):.2f}"
                     + (f"  note: {r['note']}" if r.get("note") else ""))
        for t in tabs:
            if t.get("error"):
                lines.append(f"    {t.get('name')}: {t['error']}")
    return "\n".join(lines)


def now_iso() -> str:
    return datetime.now().astimezone().isoformat(timespec="seconds")
