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

"""A real scratch stack for the streaming BI browser tests and the documentation pictures (Rupaka phase 5): the built server jar (security on, the stock ``core`` and
``market_data`` packs, the demo source ticking every 200 ms) on :18995, the console on :17995 with sign-in, and the live content of tools/lanefixture: the
models ``live-bonds`` and ``live-fx`` (with their tables, over the pack's live bond and FX spot samples), the reports ``live-bond-desk`` and ``live-fx-pairs``
and the board ``market-wall``. The live tables follow the 32 bonds and 12 FX pairs the demo ticker moves; never millions. Everything lives in a scratch
directory; ports in use are never touched (the stack refuses to start).

Users (password ``long-enough-pass-1``): rita is risk (bi, raw), ann is an analyst (bi, no raw: masked columns read the mask), wes writes (bi, bi-author), nobi has
no BI power; the built-in admin ``drishti-dev-admin`` holds everything."""
from __future__ import annotations

import glob
import json
import os
from testenv import clean_env  # noqa: E402 - the one environment scrub (tools/testenv.py)
import shutil
import subprocess
import sys
from pathlib import Path

from rupaka_stack import FORBIDDEN, listening, wait, wait_ready
from java_launch import java_cmd, server_jars
from scratch_ports import worker_port

ROOT = Path(__file__).resolve().parents[2]
CONSOLE = ROOT / "drishti-console"
# Each pytest-xdist worker collects every test file first, so the first file's setdefault of the ports wins on every worker:
# without an offset two workers would start (or reuse) one server on the same ports. gw0 keeps the ports, gw1 adds 100, …
SERVER_PORT = worker_port(int(os.environ.get("DRISHTI_RUPAKA_LIVE_SERVER_PORT", 18995)))
CONSOLE_PORT = worker_port(int(os.environ.get("DRISHTI_RUPAKA_LIVE_CONSOLE_PORT", 17995)))
SERVER = f"http://127.0.0.1:{SERVER_PORT}"
CONSOLE_URL = f"http://127.0.0.1:{CONSOLE_PORT}"
SECRET = "bi-live-scratch-secret-0123456789abcdef"
PASSWORD = "long-enough-pass-1"
PACKS = ["core", "market_data"]                         # the stock packs the stack enables (and its users see)
REPORT = "file:report:live-bond-desk"
FX = "file:report:live-fx-pairs"
BOARD = "file:report:market-wall"                   # the board is a report with board pages
# the demo source serves the market_data pack's live samples, one document a line: the bonds and the FX spot pairs the live tables hold
_SAMPLES = ROOT / "modules" / "market_data" / "packs" / "market_data" / "samples"


def _ids(kind: str, key: str) -> set:
    with (_SAMPLES / f"{kind}.jsonl").open(encoding="utf-8") as f:
        return {json.loads(line)[key] for line in f if line.strip()}


BOND_IDS = _ids("bond", "ISIN")                        # the keys of the bonds table
BONDS = len(BOND_IDS)
PAIRS = len(_ids("fx-spot", "PAIR"))
FIXTURE = ROOT / "tools" / "lanefixture"
LIVE_TABLES = ["live_bonds_bond", "live_fx_pair"]                        # the table layer's tables and models (config/tables/bi), as the reports read them
LIVE_MODELS = ["live-bonds", "live-fx"]
LIVE_REPORTS = ["live-bond-desk", "live-fx-pairs", "market-wall"]
ROLES = {"live-risk": (["bi"], True), "live-analyst": (["bi"], False), "live-writer": (["bi", "bi-author"], True), "live-none": ([], False)}
USERS = {"rita": "live-risk", "ann": "live-analyst", "wes": "live-writer", "nobi": "live-none"}


def api(method: str, path: str, user: str, roles: list, body=None):
    """The server's API as ``user`` on this stack's port. Returns (status, json)."""
    import urllib.error
    import urllib.request

    sys.path.insert(0, str(CONSOLE))
    from core.auth import mint_token

    data = None if body is None else json.dumps(body).encode()
    req = urllib.request.Request(SERVER + "/api/v1" + path, data, {"Authorization": "Bearer " + mint_token(user, roles, SECRET, 300), "Content-Type": "application/json"}, method=method)
    try:
        with urllib.request.urlopen(req, timeout=60) as r:
            raw = r.read()
            return r.status, (json.loads(raw) if raw else {})
    except urllib.error.HTTPError as e:
        raw = e.read()
        return e.code, (json.loads(raw) if raw else {})


def admin(method: str, path: str, body=None):
    return api(method, path, "drishti-dev-admin", ["admin"], body)


def seed() -> None:
    for role, (bi, raw) in ROLES.items():
        s, r = admin("PUT", f"/admin/role-definitions/{role}", {"kinds": ["*"], "raw": raw, "bi": bi})
        assert s == 200, r
    for user, role in USERS.items():
        s, r = admin("POST", "/admin/users", {"username": user, "displayName": user.capitalize(), "email": f"{user}@desk.test", "roles": [role],
                                            "packs": PACKS, "password": PASSWORD, "mustChangePassword": False})
        assert s in (200, 201, 409), r                                # 409: already seeded (a server the previous file left running)


class LiveStack:
    def __init__(self, tmp: Path, extra_args: list[str] | None = None):
        self.tmp, self.procs, self.extra = tmp, {}, extra_args or []

    def start(self) -> "LiveStack":
        try:
            return self._start()
        except BaseException:
            self.close()                                          # never leave a half-started stack listening
            raise

    def _start(self) -> "LiveStack":
        for port in (SERVER_PORT, CONSOLE_PORT):
            assert port not in FORBIDDEN and not listening(port), f"port {port} is in use: stop whatever listens there"
        jars = server_jars()
        java = os.environ.get("JAVA_HOME", "/usr/lib/jvm/java-21-openjdk-amd64") + "/bin/java"
        if not jars or not Path(java).exists():
            raise FileNotFoundError("needs the built server: ./mvnw -o -q package -DskipTests -pl :drishti-app -am")
        work = self.tmp / "server"
        tables, reports = work / "config" / "tables" / "bi", work / "config" / "rupaka" / "reports"
        tables.mkdir(parents=True)
        reports.mkdir(parents=True)
        for name in ("modules", "lib"):    # the module folders (the stock modules' packs, the kernel's jars) beside the config, as the server reads them (wb_live._prepare_work)
            if (ROOT / name).exists() and not (work / name).exists():
                (work / name).symlink_to(ROOT / name, target_is_directory=True)
        for name in LIVE_TABLES:
            shutil.copy(FIXTURE / f"{name}.table.yaml", tables)
        for name in LIVE_MODELS:
            shutil.copy(FIXTURE / f"{name}.model.yaml", tables)
        for name in LIVE_REPORTS:
            shutil.copy(FIXTURE / f"{name}.report.yaml", reports)
        env = clean_env(DRISHTI_PACKS=",".join(PACKS), DRISHTI_SECURITY_ENABLED="true",
                   DRISHTI_TOKEN_SECRET=SECRET, DRISHTI_ITEMS_DIR=str(work / "config" / "rupaka"), DRISHTI_DATA_DIR=str(work / "data"))
        self.procs["server"] = subprocess.Popen(java_cmd(java, ["-Xmx768m", "-jar", jars[0], f"--server.port={SERVER_PORT}", "--drishti.security.registered-users-only=false",
                                                 "--drishti.sources.plugins.demo.settings.tick-ms=200", f"--drishti.analytics.query.store-dir={self.tmp / 'store'}", *self.extra], tmp=self.tmp / "jvm-tmp", cwd=work, env=env),
                                                cwd=work, env=env, stdout=open(self.tmp / "server.log", "ab"), stderr=subprocess.STDOUT)
        wait_ready(SERVER, proc=self.procs["server"])
        seed()
        self._start_console()
        return self

    def _start_console(self) -> None:
        cenv = clean_env(DRISHTI_AUTH_ENABLED="true", DRISHTI_SESSION_SECRET="s" * 40, DRISHTI_TOKEN_SECRET=SECRET, DRISHTI_SECURE_COOKIE="false",
                    DRISHTI_SESSION_RECHECK_SECONDS="1")
        self.procs["console"] = subprocess.Popen([sys.executable, str(CONSOLE / "run_drishti_web.py"), f"--server.port={CONSOLE_PORT}", f"--backend.url={SERVER}"], env=cenv,
                                                 stdout=open(self.tmp / "console.log", "ab"), stderr=subprocess.STDOUT)
        wait(CONSOLE_URL + "/healthz", proc=self.procs["console"])

    def stop_console(self) -> None:
        """Ends the console (not the server): every open stream of every browser drops, as when the console is restarted."""
        p = self.procs.pop("console")
        p.terminate()
        try:
            p.wait(20)
        except subprocess.TimeoutExpired:
            p.kill()

    def start_console(self) -> None:
        self._start_console()

    def close(self) -> None:
        for p in self.procs.values():
            p.terminate()
        for p in self.procs.values():
            try:
                p.wait(20)
            except subprocess.TimeoutExpired:
                p.kill()
