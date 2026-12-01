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

"""A real scratch stack for the dataset browser test and the tutorial pictures (Rupaka phase 2): the built server jar (security on, the trading pack) on
:18989, the console on :17989 with sign-in. The data is a small lake of JSON-lines files read through a file connector named ``trading-store`` (the name
the shipped sample datasets use), so the sample ``trades-basic`` runs unchanged: 2 business days of 60 trades. With ``DRISHTI_BI_DELTA_ROOT`` set to a
Delta lake made by ``tools/packgen/banking/make_data.py --lake`` the stack serves that instead (core and counterparty-risk too), which the other two
samples need. Everything lives in a scratch directory; ports in use are never touched (the stack refuses to start).

Users (password ``long-enough-pass-1``): wes writes (bi, bi-author), rita is risk (bi, raw), hana is a desk head (bi, raw, desk DESK-FX), ann is an analyst
(bi, no raw: masked columns read the mask), nobi has no BI power; the built-in admin ``drishti-dev-admin`` holds everything."""
from __future__ import annotations

import glob
import json
import os
from testenv import clean_env  # noqa: E402 - the one environment scrub (tools/testenv.py)
import shutil
import subprocess
import sys
import time
from pathlib import Path

from bi_stack import FORBIDDEN, call, listening, wait  # noqa: F401  (call is re-created below for this stack's port)
from java_launch import java_cmd, server_jars
from scratch_ports import worker_port
from pack_views import with_source_packs  # noqa: E402  (kind trade's routes are the source-system packs')

ROOT = Path(__file__).resolve().parents[2]
CONSOLE = ROOT / "drishti-console"
# Each pytest-xdist worker collects every test file first, so the first file's setdefault of the ports wins on every worker:
# without an offset two workers would start (or reuse) one server on the same ports. gw0 keeps the ports, gw1 adds 100, …
SERVER_PORT = worker_port(int(os.environ.get("DRISHTI_BI_DATA_SERVER_PORT", 18989)))
CONSOLE_PORT = worker_port(int(os.environ.get("DRISHTI_BI_DATA_CONSOLE_PORT", 17989)))
SERVER = f"http://127.0.0.1:{SERVER_PORT}"
CONSOLE_URL = f"http://127.0.0.1:{CONSOLE_PORT}"
SECRET = "bi-data-scratch-secret-0123456789abcdef"
PASSWORD = "long-enough-pass-1"
DESKS = ["DESK-FX", "DESK-FI", "DESK-EQD"]
BOOKS = ["BOOK-FX-1", "BOOK-FI-1", "BOOK-EQ-1"]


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


def trade(day: str, i: int) -> dict:
    n = 1000 + i
    return {"id": f"BBG-{day.replace('-', '')[4:]}{i:03d}", "tradeId": f"BBG-{day.replace('-', '')[4:]}{i:03d}", "desk": DESKS[i % 3], "book": BOOKS[i % 3],
            "productType": ["FX_FORWARD", "GOVT_BOND", "EQ_OPTION"][i % 3], "currency": ["USD", "EUR", "GBP"][i % 3], "status": "Live", "notional": 1_000_000.0 * (1 + i % 7),
            "mtm": ((i % 9) - 4) * 25_000, "pnl1d": ((i % 5) - 2) * 4_000, "tradeDate": day, "n": n}


def write_lake(root: Path, days=("2026-10-07", "2026-10-08"), rows=60) -> None:
    """As tests/bi_report_stack.py: ``risk/`` the valuations the shipped samples read (2.3.0 UPPER_SNAKE names), ``trade/`` the same trades under the test's own names."""
    from bi_report_stack import valuation
    for day in days:
        for sub, name, row in (("risk", "trade-valuation.jsonl", valuation), ("trade", "trade.jsonl", lambda t: t)):
            folder = root / sub / day
            folder.mkdir(parents=True, exist_ok=True)
            with open(folder / name, "w") as f:
                for i in range(rows):
                    f.write(json.dumps(row(trade(day, i))) + "\n")


CONNECTOR = """plugin: file
kinds: [trade]
settings:
  root: {root}
  rescan-seconds: 3600
  layout:
    trade:
      columns: [tradeId, desk, book, productType, currency, status, notional, mtm, pnl1d, tradeDate]
"""


def seed(packs: list) -> None:
    for role, bi, raw in [("risk", ["bi"], True), ("bi-writer", ["bi", "bi-author"], True), ("analyst", ["bi"], False), ("desk-head", ["bi"], True), ("bi-none", [], False)]:
        s, r = admin("PUT", f"/admin/role-definitions/{role}", {"kinds": ["*"], "raw": raw, "bi": bi})
        assert s == 200, r
    for user, role, desk in [("wes", "bi-writer", ""), ("rita", "risk", ""), ("hana", "desk-head", "DESK-FX"), ("ann", "analyst", ""), ("nobi", "bi-none", "")]:
        s, r = admin("POST", "/admin/users", {"username": user, "displayName": user.capitalize(), "email": f"{user}@desk.test", "desk": desk, "roles": [role],
                                            "packs": packs, "password": PASSWORD, "mustChangePassword": False})
        assert s in (200, 201, 409), r                                # 409: already seeded (a server the previous file left running)


class DataStack:
    def __init__(self, tmp: Path, delta_root: str | None = None):
        self.tmp, self.procs, self.delta_root = tmp, {}, delta_root or os.environ.get("DRISHTI_BI_DELTA_ROOT")

    def start(self) -> "DataStack":
        try:
            return self._start()
        except BaseException:
            self.close()                                          # never leave a half-started stack listening
            raise

    def _start(self) -> "DataStack":
        for port in (SERVER_PORT, CONSOLE_PORT):
            assert port not in FORBIDDEN and not listening(port), f"port {port} is in use: stop whatever listens there"
        jars = server_jars()
        java = os.environ.get("JAVA_HOME", "/usr/lib/jvm/java-21-openjdk-amd64") + "/bin/java"
        if not jars or not Path(java).exists():
            raise FileNotFoundError("needs the built server: ./mvnw -o -q package -DskipTests -pl :drishti-app -am")
        work = self.tmp / "server"
        from bi_samples import copy_samples
        (work / "config" / "bi" / "datasets").mkdir(parents=True)
        wanted = ["trades-basic"] if not self.delta_root else ["trades-basic", "trading-risk", "trading-cashflows", "live-trading", "live-exposure"]   # every shipped sample, as a learner sees them
        copy_samples(work / "config" / "bi", wanted)                     # a model and its datasets (the two live samples: their 2.1 datasets until W3)
        env = clean_env(DRISHTI_SECURITY_ENABLED="true", DRISHTI_TOKEN_SECRET=SECRET,
                   DRISHTI_BI_DIR=str(work / "config" / "bi"), DRISHTI_DATA_DIR=str(work / "data"))
        if self.delta_root:
            env["DRISHTI_PACKS"] = with_source_packs("trading,counterparty-risk,market-risk")
            env["DRISHTI_DELTA_ROOT"] = self.delta_root
        else:
            env["DRISHTI_PACKS"] = with_source_packs("trading,market-risk")                    # the valuations are market-risk's kind (2.3.0)
            lake = self.tmp / "lake"
            write_lake(lake)
            from bi_report_stack import CONNECTOR as RISK_CONNECTOR
            (work / "config" / "connectors").mkdir(parents=True)
            (work / "config" / "connectors" / "trading-store.yaml").write_text(CONNECTOR.format(root=lake / "trade"))
            (work / "config" / "connectors" / "risk-store.yaml").write_text(RISK_CONNECTOR.format(root=lake / "risk"))
        self.procs["server"] = subprocess.Popen(java_cmd(java, ["-Xmx768m", "-jar", jars[0], f"--server.port={SERVER_PORT}", "--drishti.security.registered-users-only=false",
                                                 f"--drishti.bi.query.store-dir={self.tmp / 'store'}"], tmp=self.tmp / "jvm-tmp", cwd=work, env=env), cwd=work, env=env, stdout=open(self.tmp / "server.log", "ab"), stderr=subprocess.STDOUT)
        wait(SERVER + "/actuator/health/readiness", proc=self.procs["server"])
        seed(['trading', 'counterparty-risk', 'market-risk'] if self.delta_root else ['trading', 'market-risk'])
        cenv = clean_env(DRISHTI_AUTH_ENABLED="true", DRISHTI_SESSION_SECRET="s" * 40, DRISHTI_TOKEN_SECRET=SECRET, DRISHTI_SECURE_COOKIE="false",
                    DRISHTI_SESSION_RECHECK_SECONDS="1")
        self.procs["console"] = subprocess.Popen([sys.executable, str(CONSOLE / "run_drishti_web.py"), f"--server.port={CONSOLE_PORT}", f"--backend.url={SERVER}"], env=cenv,
                                                 stdout=open(self.tmp / "console.log", "ab"), stderr=subprocess.STDOUT)
        wait(CONSOLE_URL + "/healthz", proc=self.procs["console"])
        return self

    def close(self) -> None:
        for p in self.procs.values():
            p.terminate()
        for p in self.procs.values():
            try:
                p.wait(20)
            except subprocess.TimeoutExpired:
                p.kill()
