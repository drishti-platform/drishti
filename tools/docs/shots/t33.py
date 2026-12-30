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

"""Pictures of tutorial 33, Data quality: checks, a data hold and an issue (docs/tutorials/), written to docs/tutorials/img/t33/.

The guide starts its own scratch stack, so run it with nothing listening on the scratch ports, after `drishti.py build all` and
`drishti.py lake demo`: the server reads a copy of the demo lake (hard links: the usual one is never written), with the override that
makes `link:ECONOMY` of the counterparty kind hold and the data inbox on. The pictures then do what the tutorial does: a day's
counterparty file, in which one row names an economy that does not exist, goes in by the data inbox, the load is checked, the date is held, and the hold is released."""
from __future__ import annotations

import gzip
import json
import os
import shutil
import subprocess
import sys
import time
from pathlib import Path

from _tut import ADMIN, ADMIN_PASSWORD, OUT, ROOT, Ctx, go, lake_days, light, login
from shotlib import CONSOLE_PORT, SERVER_PORT, register, start_servers as stack

shot = register("t33", OUT / "t33")
SERVER_ENV = {"DRISHTI_SECURITY_ENABLED": "true", "DRISHTI_AUTH_ENABLED": "true", "DRISHTI_SECURE_COOKIE": "false",
              "DRISHTI_TOKEN_SECRET": "tutorial-scratch-secret-0123456789abcdef-xyz",
              "DRISHTI_SESSION_SECRET": "tutorial-session-secret-0123456789abcdef-xyz", "DRISHTI_SEED_PASSWORD": ADMIN_PASSWORD,
              "DRISHTI_PACKS": "default", "DRISHTI_DEMO_ENABLED": "false", "DRISHTI_OFFLINE": "true",
              "DRISHTI_DATALOAD_ENABLED": "true", "DRISHTI_DATALOAD_OWNER": "true"}
OVERRIDE = """kinds:
  counterparty:
    owner: drishti-dev-admin
    rules:
      link:ECONOMY: { on-fail: hold }
"""
RULE = "link:ECONOMY"
_run: dict = {}                                  # the scratch data folder, the business date and the token


def _link(source: str, target: str):
    """A hard link where the file system allows one, else a copy: a load appends new files and never rewrites one."""
    try:
        os.link(source, target)
    except OSError:
        shutil.copy2(source, target)


def start_servers(work: Path) -> list:
    demo = ROOT / "data" / "delta" / "demo"
    if not demo.is_dir():
        sys.exit("build the demo lakes first: python tools/drishti.py lake demo")
    data = work / "data"
    lake = data / "delta" / "demo"
    shutil.rmtree(data, ignore_errors=True)
    shutil.copytree(demo, lake, copy_function=_link, ignore=shutil.ignore_patterns("_drishti-lake"))
    shutil.copytree(demo / "_drishti-lake", lake / "_drishti-lake")                 # rewritten in place: a copy of its own
    (data / "quality" / "config").mkdir(parents=True)
    (data / "quality" / "config" / "core.yaml").write_text(OVERRIDE)
    _run["data"] = data
    return stack(work, {**SERVER_ENV, "DRISHTI_DATA_DIR": str(data)})


def before(c: Ctx, name: str):
    if "data" not in _run:
        sys.exit(f"t33 starts its own scratch stack: stop what listens on :{CONSOLE_PORT} and :{SERVER_PORT} first")
    _run.setdefault("date", lake_days(1)[-1])
    light(c)


def drishti(*args: str) -> str:
    """The tutorial's own command, against the scratch server."""
    env = {**os.environ, "DRISHTI_SERVER": f"http://127.0.0.1:{SERVER_PORT}", "DRISHTI_TOKEN": _run["token"]}
    done = subprocess.run([sys.executable, str(ROOT / "tools" / "drishti.py"), *args], cwd=ROOT, env=env, capture_output=True, text=True, timeout=600)
    print(done.stdout.rstrip())
    return done.stdout


def token(c: Ctx):
    r = c.page.request.post(c.base + "/api/tokens", data=json.dumps({"name": "tutorial-33", "days": 1, "scopes": ["loads:write", "quality:write"]}),
                            headers={"Content-Type": "application/json"})
    _run["token"] = r.json()["secret"]


def bad_load(c: Ctx):
    """Step 3: the day's counterparties with one unknown economy, dropped in the data inbox."""
    day = _run["date"]
    source = sorted((ROOT / "data" / "testdata" / "core" / "counterparty").glob("counterparty.*.jsonl.gz"))[-1]
    rows = gzip.decompress(source.read_bytes()).decode().splitlines()
    first = json.loads(rows[0])
    first["ECONOMY"] = "ECON-XXX"                                       # no such economy
    inbox = _run["data"] / "dataload" / "inbox"
    inbox.mkdir(parents=True, exist_ok=True)
    name = f"counterparty.{day}.jsonl"
    (inbox / name).write_text("\n".join([json.dumps(first, separators=(",", ":")), *rows[1:]]) + "\n")
    drishti("dataload", "ready", "--inbox", name, "--mode", "replace-date", "--push", "--yes-replace")
    for _ in range(12):                                                  # the inbox waits for a file to be still (30 s by default)
        time.sleep(15)
        drishti("dataload", "run", "--wait")
        if ": held" in drishti("quality", "state", "counterparty", day):
            return
    raise RuntimeError("the date was not held: see the server log")


def page(c: Ctx, path: str, wait: str):
    go(c, path, height=900, wait=wait, settle=1500)


@shot("01-rules.jpg")
def rules(c: Ctx):
    login(c, height=900)
    token(c)
    page(c, f"/quality?kind=counterparty&date={_run['date']}", "[data-dq-rules]")
    c.page.locator(f'tr[data-dq-rule="{RULE}"]').scroll_into_view_if_needed()
    c.save("01-rules.jpg", locator="section[aria-labelledby=dqRules]")


@shot("02-held.jpg")
def held(c: Ctx):
    login(c, height=900)
    if "token" not in _run:
        token(c)
    bad_load(c)
    page(c, f"/quality?kind=counterparty&date={_run['date']}", "[data-dq-hold]")
    row = c.page.locator(f'tr[data-dq-rule="{RULE}"]')
    row.click()
    c.page.wait_for_timeout(500)
    more = c.page.locator("tr.dq-more:not([hidden])").first.bounding_box()
    c.save("02-held.jpg", clip={"x": 0, "y": 0, "width": c.page.viewport_size["width"], "height": more["y"] + more["height"] + 8})


@shot("03-issue.jpg")
def issue(c: Ctx):
    login(c, height=900)
    page(c, "/issues?kind=counterparty", "[data-iq-table]")
    c.page.locator("tr[data-iq-row]", has_text=RULE).locator("[data-iq-open]").click()
    c.page.wait_for_selector("[data-iq-drawer]:not([hidden]) [data-iq-facts] dd")
    c.page.fill("[data-iq-reason]", "looking at the feed")
    c.page.click('[data-iq-act="acknowledge"]')
    c.page.wait_for_timeout(2000)
    if c.page.locator("[data-iq-drawer]").is_hidden():
        c.page.locator("tr[data-iq-row]", has_text=RULE).locator("[data-iq-open]").click()
        c.page.wait_for_timeout(1500)
    c.save("03-issue.jpg", locator="[data-iq-drawer]")


@shot("04-release.jpg", also=("05-released.jpg",))
def release(c: Ctx):
    login(c, height=900)
    url = f"/quality?kind=counterparty&date={_run['date']}"
    page(c, url, "[data-dq-release]")
    c.page.locator("[data-dq-release]").first.click()
    c.page.fill("[data-dq-reason]", "the unknown economy was confirmed with the data owner")
    c.page.wait_for_timeout(500)
    c.save("04-release.jpg", locator="[data-dq-dialog]")
    c.page.click("[data-dq-ok]")
    c.page.wait_for_selector("[data-dq-hold]", state="detached", timeout=30000)
    c.page.wait_for_timeout(1500)
    c.save("05-released.jpg", locator="section[aria-labelledby=dqHistory]")
