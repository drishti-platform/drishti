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

"""The ship-rule run of the local model on L1 applications (S16-10): every task of a task file through the server's own path,
``POST /api/v1/genui/local-app``, scored, and the numbers the server's ship rule reads (``drishti.genui.local-app.ship-rule``).

The server does the work (plan, one page at a time, the page's answer schema, the check, two repairs); this tool only asks and counts,
so the numbers are those of the code that ships. The model runs on an EXTERNAL model server the operator provides (Ollama first,
config/ai/sutra-local.yaml.example of Drishti AI); nothing here installs, pulls or starts one.

A measuring server has ``drishti.genui.local-app.enabled=true`` and ``drishti.genui.local-app.ship-rule=measure`` (offered while
the rule is measured: never on a server people use). The token is read from an environment variable (``--token-env``, default
DRISHTI_TOKEN; scope ``genui:use``) and never printed.

    python tools/genui_local_eval.py --server https://HOST:PORT --tasks heldout.jsonl --split heldout --device gpu --out ship-rule.json
    python tools/genui_local_eval.py --replay runs/2027-01-02 --tasks heldout.jsonl --split heldout --out ship-rule.json   (re-score, no server)

A task is one JSON line: ``{"id", "split": "open"|"heldout", "request", "recipe"?, "expect": {"ending": "built"|"declined"|"ask",
"pages_min"?, "tables"?: [...], "recipe"?}}``. Scores (memory local-sutra-model, i11 S1 table):

* ``compile_first`` / ``compile_within_3``: of the tasks that expect an application, the share whose every page was written by the
  model and passed the check on the first answer / within three answers (no page shown as the plain table);
* ``meaning``: of those, the share whose plan reads every expected table, holds at least ``pages_min`` pages and the expected recipe;
* ``endings_right`` / ``confident_wrong``: of the tasks that expect a decline or a question, the share that got it / that got an
  application instead (the worst failure, counted apart);
* ``p50_seconds`` / ``p95_seconds``: seconds per page over every page of every task.

``--out`` writes the result the server's ship rule reads (``model`` is the server's local model id, from GET /api/v1/genui/local-app;
``hosted_compile_within_3`` from ``--hosted``, a result file of the same tasks on a hosted model; none: that clause is pending).
``--report`` writes the Markdown rows for docs/admin/BENCHMARK.md. ``--record DIR`` keeps every answer as ``<id>.json`` for ``--replay``.
Standard library only.
"""
from __future__ import annotations

import argparse
import json
import os
import ssl
import statistics
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

ROUTE = "/api/v1/genui/local-app"
ENDINGS = ("built", "declined", "ask")


def load_tasks(path: Path, split: str | None) -> list[dict]:
    """The tasks of a JSONL file, of ``split`` when given; a line that is not a task stops the run with its line number."""
    tasks = []
    seen = set()
    for n, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
        if not line.strip():
            continue
        t = json.loads(line)
        if not isinstance(t, dict) or not t.get("id") or not isinstance(t.get("request"), str):
            raise ValueError(f"{path}:{n}: a task has an id and a request")
        if t["id"] in seen:
            raise ValueError(f"{path}:{n}: the task id {t['id']} is written twice")
        seen.add(t["id"])
        ending = (t.get("expect") or {}).get("ending", "built")
        if ending not in ENDINGS:
            raise ValueError(f"{path}:{n}: expect.ending is one of {ENDINGS}")
        if split is None or t.get("split") == split:
            tasks.append(t)
    return tasks


class Server:
    """The server's local-app route, as the token's owner."""

    def __init__(self, base: str, token: str | None, cafile: str | None = None, timeout: float = 900.0):
        self.base = base.rstrip("/")
        self.token = token
        self.timeout = timeout
        self.context = ssl.create_default_context(cafile=cafile) if self.base.startswith("https") else None

    def _call(self, method: str, body: dict | None = None) -> dict:
        data = None if body is None else json.dumps(body).encode("utf-8")
        req = urllib.request.Request(self.base + ROUTE, data=data, method=method)
        req.add_header("Accept", "application/json")
        if data is not None:
            req.add_header("Content-Type", "application/json")
        if self.token:
            req.add_header("Authorization", "Bearer " + self.token)
        try:
            with urllib.request.urlopen(req, timeout=self.timeout, context=self.context) as r:
                return json.loads(r.read().decode("utf-8"))
        except urllib.error.HTTPError as e:
            if e.code == 404:
                raise SystemExit(f"{self.base}{ROUTE} is absent (404): the server needs drishti.genui.enabled, drishti.ai.enabled and "
                                 "drishti.genui.local-app.enabled") from None
            raise SystemExit(f"{method} {ROUTE} answered {e.code}") from None

    def state(self) -> dict:
        return self._call("GET")

    def draft(self, task: dict) -> dict:
        body = {"request": task["request"]}
        if task.get("recipe"):
            body["recipe"] = task["recipe"]
        return self._call("POST", body)


def score(task: dict, draft: dict) -> dict:
    """One task's scores from the server's draft."""
    expect = task.get("expect") or {}
    want = expect.get("ending", "built")
    outcome = draft.get("outcome", "")
    pages = draft.get("pages") or []
    plan = draft.get("plan") or {}
    row = {"id": task["id"], "want": want, "outcome": outcome, "pages": len(pages),
           "seconds": [float(p.get("seconds", 0)) for p in pages]}
    if want == "built":
        # every planned page is scored: a page the plan names and the draft lacks, a plain-table page, a decline or a draft that does not compile
        # is a failure of the task, never left out (review S15 R1 7.8)
        planned = plan.get("pages") if isinstance(plan.get("pages"), list) else None
        whole = planned is None or len(pages) >= len(planned)
        written = outcome == "built" and bool(pages) and whole and all(p.get("outcome") == "written" for p in pages)
        row["compile_first"] = written and all(int(p.get("tries", 0)) == 1 for p in pages)
        row["compile_within_3"] = written and all(int(p.get("tries", 0)) <= 3 for p in pages)
        tables = set(plan.get("tables") or [])
        row["meaning"] = (outcome == "built" and set(expect.get("tables") or []) <= tables
                          and len(pages) >= int(expect.get("pages_min", 1))
                          and (not expect.get("recipe") or plan.get("recipe") == expect["recipe"]))
    else:
        row["ending_right"] = outcome == want
        row["confident_wrong"] = outcome == "built"
    return row


def pct(part: int, whole: int) -> float | None:
    return None if whole == 0 else round(100.0 * part / whole, 1)


def percentile(values: list[float], q: float) -> float | None:
    if not values:
        return None
    if len(values) == 1:
        return round(values[0], 3)
    return round(statistics.quantiles(values, n=100, method="inclusive")[int(q) - 1], 3)


def summarise(rows: list[dict], model: str, split: str | None, device: str, hosted: float | None, card: str = "") -> dict:
    """The run's numbers, in the shape the server's ship rule reads (GenUiShipRule)."""
    built = [r for r in rows if r["want"] == "built"]
    other = [r for r in rows if r["want"] != "built"]
    seconds = [s for r in rows for s in r["seconds"]]
    return {
        "model": model,
        "split": split or "all",
        "tasks": len(rows),            # every task scored; the ship rule counts built_tasks (a right decline is not a built task)
        "built_tasks": len(built),
        "compile_first": pct(sum(r["compile_first"] for r in built), len(built)),
        "compile_within_3": pct(sum(r["compile_within_3"] for r in built), len(built)),
        "meaning": pct(sum(r["meaning"] for r in built), len(built)),
        "ending_tasks": len(other),
        "endings_right": pct(sum(r["ending_right"] for r in other), len(other)),
        "confident_wrong": sum(r["confident_wrong"] for r in other),
        "p50_seconds": percentile(seconds, 50),
        "p95_seconds": percentile(seconds, 95),
        "device": device,
        "hosted_compile_within_3": hosted,
        "card": card,
        "run_at": time.strftime("%Y-%m-%dT%H:%M:%S%z"),
        "per_task": rows,
    }


def report(result: dict) -> str:
    """The Markdown rows for docs/admin/BENCHMARK.md (no request text, no Sutra)."""
    def f(v, unit=""):
        return "n/a" if v is None else f"{v}{unit}"
    hosted = "PENDING-KEY" if result.get("hosted_compile_within_3") is None else f(result["hosted_compile_within_3"], " %")
    return "\n".join([
        "| Model | Split | Tasks | Compile first | Compile within 3 | Meaning | Right endings | Confident wrong | p50 s/page | p95 s/page | Device | Hosted within 3 |",
        "|---|---|---|---|---|---|---|---|---|---|---|---|",
        f"| {result['model']} | {result['split']} | {result['tasks']} | {f(result['compile_first'], ' %')} | {f(result['compile_within_3'], ' %')} | "
        f"{f(result['meaning'], ' %')} | {f(result['endings_right'], ' %')} | {result['confident_wrong']} | {f(result['p50_seconds'])} | "
        f"{f(result['p95_seconds'])} | {result['device']} | {hosted} |",
        "",
    ])


def run(argv: list[str]) -> int:
    p = argparse.ArgumentParser(description="Run the local model's ship-rule tasks through the server and write the numbers the ship rule reads.")
    p.add_argument("--tasks", required=True, type=Path, help="the task file (JSONL)")
    p.add_argument("--split", default=None, help="only the tasks of this split (heldout for the ship rule)")
    p.add_argument("--server", help="the measuring server's address (https://HOST:PORT)")
    p.add_argument("--token-env", default="DRISHTI_TOKEN", help="the environment variable that holds the token (never printed)")
    p.add_argument("--cafile", help="the CA bundle of the server's certificate")
    p.add_argument("--device", default="gpu", choices=("gpu", "cpu"), help="what the model server runs the model on")
    p.add_argument("--model", help="the model id to record (default: the server's local model id)")
    p.add_argument("--hosted", type=Path, help="a result file of the same tasks on a hosted model (the 10-point clause)")
    p.add_argument("--record", type=Path, help="keep every answer as <id>.json in this folder")
    p.add_argument("--replay", type=Path, help="score the answers kept in this folder; no server is called")
    p.add_argument("--limit", type=int, default=0, help="the first N tasks only (a smoke run; the ship rule needs every held-out task)")
    p.add_argument("--out", type=Path, help="write the result file the ship rule reads")
    p.add_argument("--report", type=Path, help="write the Markdown rows for docs/admin/BENCHMARK.md")
    a = p.parse_args(argv)
    if bool(a.server) == bool(a.replay):
        p.error("give one of --server and --replay")
    tasks = load_tasks(a.tasks, a.split)
    if a.limit > 0:
        tasks = tasks[: a.limit]
    if not tasks:
        p.error("no task to run")
    model, card = a.model or "", ""
    server = None
    if a.server:
        server = Server(a.server, os.environ.get(a.token_env) or None, a.cafile)
        state = server.state()
        numbers = (state.get("ship_rule") or {}).get("numbers") or {}
        model = model or str(numbers.get("server_model", ""))
        if not state.get("available"):
            print(f"the server does not offer local-model applications: {state.get('reason', '')}", file=sys.stderr)
            return 2
    if a.record:
        a.record.mkdir(parents=True, exist_ok=True)
    rows = []
    for i, t in enumerate(tasks, 1):
        if server is not None:
            draft = server.draft(t)
            if a.record:
                (a.record / f"{t['id']}.json").write_text(json.dumps(draft, indent=1, sort_keys=True) + "\n", encoding="utf-8")
        else:
            kept = a.replay / f"{t['id']}.json"
            if not kept.is_file():
                print(f"no kept answer for {t['id']} in {a.replay}", file=sys.stderr)
                return 2
            draft = json.loads(kept.read_text(encoding="utf-8"))
        card = card or str(draft.get("card", ""))
        model = model or str(draft.get("model", ""))
        rows.append(score(t, draft))
        print(f"[{i}/{len(tasks)}] {t['id']}: {draft.get('outcome')} ({len(draft.get('pages') or [])} pages)", file=sys.stderr)
    hosted = None
    if a.hosted:
        hosted = json.loads(a.hosted.read_text(encoding="utf-8")).get("compile_within_3")
    result = summarise(rows, model, a.split, a.device, hosted, card)
    if a.out:
        a.out.write_text(json.dumps(result, indent=1) + "\n", encoding="utf-8")
    if a.report:
        a.report.write_text(report(result), encoding="utf-8")
    print(report(result))
    return 0


if __name__ == "__main__":
    sys.exit(run(sys.argv[1:]))
