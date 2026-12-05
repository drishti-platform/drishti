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

"""A real scratch stack for the streaming BI browser tests and the documentation pictures (Rupaka phase 5): the built server jar (security on, the trading and
counterparty-risk packs, the demo source ticking every 200 ms) on :18995, the console on :17995 with sign-in, and the shipped live content: the
models ``live-trading`` and ``live-exposure`` (``config/tables/bi``, with their tables), the reports ``live-trading-desk`` and ``live-exposure`` and the board ``desk-wall``. The live tables follow the
trades and netting sets the demo ticker moves (750 trades; never millions). Everything lives in a scratch directory; ports in use are never touched (the stack
refuses to start).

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

from bi_stack import FORBIDDEN, listening, wait
from java_launch import java_cmd, server_jars
from scratch_ports import worker_port
from pack_views import with_source_packs  # noqa: E402  (kind trade's routes are the source-system packs')

ROOT = Path(__file__).resolve().parents[2]
CONSOLE = ROOT / "drishti-console"
# Each pytest-xdist worker collects every test file first, so the first file's setdefault of the ports wins on every worker:
# without an offset two workers would start (or reuse) one server on the same ports. gw0 keeps the ports, gw1 adds 100, …
SERVER_PORT = worker_port(int(os.environ.get("DRISHTI_BI_LIVE_SERVER_PORT", 18995)))
CONSOLE_PORT = worker_port(int(os.environ.get("DRISHTI_BI_LIVE_CONSOLE_PORT", 17995)))
SERVER = f"http://127.0.0.1:{SERVER_PORT}"
CONSOLE_URL = f"http://127.0.0.1:{CONSOLE_PORT}"
SECRET = "bi-live-scratch-secret-0123456789abcdef"
PASSWORD = "long-enough-pass-1"
REPORT = "file:report:live-trading-desk"
EXPOSURE = "file:report:live-exposure"
BOARD = "file:report:desk-wall"                     # 2.4.0: the board is a report with board pages
# the demo source serves the market-risk pack's trade valuations, one a line (765 since 2.3.0); the live table holds all of them
# (the banking application's pack: in the framework alone there is none, and the stack says so at start instead of failing to collect)
_SAMPLES = next(ROOT.glob("modules/*/packs/market-risk/samples/trade-valuation.jsonl"), None)
_VALUATIONS = [json.loads(line) for line in _SAMPLES.open(encoding="utf-8") if line.strip()] if _SAMPLES else []
TRADES = len(_VALUATIONS)
TRADE_IDS = {v["TRADE_ID"] for v in _VALUATIONS}          # ids are text with no assumed prefix (2.3.0): ENDUR's are digits
# The shipped Desk wall warns when the net MTM is negative; the 2.3.0 valuations sum to a positive net MTM, so this stack's copy also warns on the
# losses tile from the first loss (the sample warns below -1.5 bn): a tile the data always trips, to see the colours, the words and the shadow
LOSSES_ALERT = ("alert: { on: Losses, warn: { op: lt, value: -1500000000 }, crit: { op: lt, value: -2500000000 } }",
                "alert: { on: Losses, warn: { op: lt, value: 0 }, crit: { op: lt, value: -1000000000000000 } }")
LIVE_FILES = {"reports": ["live-trading-desk", "live-exposure", "desk-wall"]}
LIVE_MODELS = ["live-trading", "live-exposure"]          # the table layer's models and their tables (config/tables/bi), as the reports read them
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
                                            "packs": ["trading", "counterparty-risk", "market-risk"], "password": PASSWORD, "mustChangePassword": False})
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
        if _SAMPLES is None:
            import pytest
            pytest.skip("the BI live stack serves the market-risk pack's trade valuations (the banking application's): not in the framework")
        for port in (SERVER_PORT, CONSOLE_PORT):
            assert port not in FORBIDDEN and not listening(port), f"port {port} is in use: stop whatever listens there"
        jars = server_jars()
        java = os.environ.get("JAVA_HOME", "/usr/lib/jvm/java-21-openjdk-amd64") + "/bin/java"
        if not jars or not Path(java).exists():
            raise FileNotFoundError("needs the built server: ./mvnw -o -q package -DskipTests -pl :drishti-app -am")
        work = self.tmp / "server"
        from bi_samples import shipped
        for kind, names in LIVE_FILES.items():
            folder = work / "config" / "bi" / kind
            folder.mkdir(parents=True)
            for name in names:
                suffix = {"reports": "report", "boards": "board"}[kind]
                shutil.copy(shipped(kind, f"{name}.{suffix}.yaml"), folder)
        from bi_samples import copy_samples
        copy_samples(work / "config" / "bi", LIVE_MODELS)        # the models (the datasets of before the table layer are gone)
        wall = work / "config" / "bi" / "reports" / "desk-wall.report.yaml"
        text = wall.read_text(encoding="utf-8")
        assert LOSSES_ALERT[0] in text, "the shipped Desk wall's losses alert changed: update LOSSES_ALERT"
        wall.write_text(text.replace(*LOSSES_ALERT), encoding="utf-8")
        env = clean_env(DRISHTI_PACKS=with_source_packs("trading,counterparty-risk,market-risk"), DRISHTI_SECURITY_ENABLED="true",
                   DRISHTI_TOKEN_SECRET=SECRET, DRISHTI_BI_DIR=str(work / "config" / "bi"), DRISHTI_DATA_DIR=str(work / "data"))
        self.procs["server"] = subprocess.Popen(java_cmd(java, ["-Xmx768m", "-jar", jars[0], f"--server.port={SERVER_PORT}", "--drishti.security.registered-users-only=false",
                                                 "--drishti.sources.plugins.demo.settings.tick-ms=200", f"--drishti.bi.query.store-dir={self.tmp / 'store'}", *self.extra], tmp=self.tmp / "jvm-tmp", cwd=work, env=env),
                                                cwd=work, env=env, stdout=open(self.tmp / "server.log", "ab"), stderr=subprocess.STDOUT)
        wait(SERVER + "/actuator/health/readiness", proc=self.procs["server"])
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
