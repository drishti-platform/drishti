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

"""A real scratch stack for the report browser tests and the documentation pictures (Rupaka phase 3): the built server jar (security on, the trading and
counterparty-risk packs) on :18990, the console on :17990 with sign-in, and the three sample datasets and the three sample reports of ``config/bi``. The data is
a Delta lake made by ``tools/packgen/banking/make_data.py --lake`` (``DRISHTI_BI_DELTA_ROOT``; a few thousand rows, never millions), or, without one, a small
lake of JSON-lines files read through a file connector named ``risk-store`` (replacing the market-risk pack's Delta one of that name) that serves the first
sample (``trades-overview``) alone: trade valuations with the UPPER_SNAKE names the samples read since 2.3.0 (``valuation()``; ``trade()`` is the tests' own view). Everything lives in a
scratch directory; ports in use are never touched (the stack refuses to start).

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

from bi_stack import FORBIDDEN, call, listening, wait, wait_ready  # noqa: F401  (call is re-created below for this stack's port)
from java_launch import java_cmd, server_jars
from scratch_ports import worker_port
from pack_views import with_source_packs  # noqa: E402  (kind trade's routes are the source-system packs')

ROOT = Path(__file__).resolve().parents[2]
CONSOLE = ROOT / "drishti-console"
# Each pytest-xdist worker collects every test file first, so the first file's setdefault of the ports wins on every worker:
# without an offset two workers would start (or reuse) one server on the same ports. gw0 keeps the ports, gw1 adds 100, …
SERVER_PORT = worker_port(int(os.environ.get("DRISHTI_BI_REPORT_SERVER_PORT", 18990)))
CONSOLE_PORT = worker_port(int(os.environ.get("DRISHTI_BI_REPORT_CONSOLE_PORT", 17990)))
SERVER = f"http://127.0.0.1:{SERVER_PORT}"
CONSOLE_URL = f"http://127.0.0.1:{CONSOLE_PORT}"
SECRET = "bi-report-scratch-secret-0123456789abcdef"
PASSWORD = "long-enough-pass-1"
DESKS = ["DESK-FX", "DESK-FI", "DESK-EQD"]
BOOKS = ["BOOK-FX-1", "BOOK-FI-1", "BOOK-EQ-1"]


def make_lake(target: Path, days: int = 3) -> str | None:
    """A small Delta lake (a few thousand rows, never millions) made with ``tools/packgen/banking/make_data.py --lake``, which the cross-pack and the cashflow samples
    read. ``DRISHTI_BI_DELTA_ROOT`` names one that exists; else it is made with this Python (needs deltalake, pyarrow, pyyaml); None when neither works.
    A lake of its own: the BI tests make it under their own mktemp folder; the docs' screenshots (bi_report_shots.py) still use it."""
    have = os.environ.get("DRISHTI_BI_DELTA_ROOT")
    if have:
        return have
    py = sys.executable
    try:
        import deltalake, pyarrow, yaml  # noqa: F401
    except ImportError:
        return None
    # generate, then load (docs/guides/DATA_GUIDE.md): the history as JSONL rows beside the lake, then those rows into Delta
    rows = target.parent / "build" / "lake-rows"
    done = subprocess.run([py, str(ROOT / "tools/packgen/banking/make_data.py"), "--lake", str(target),
                           "--days", str(days), "--rows", str(rows), "--no-load", "--data-dir", str(target.parent)],
                          capture_output=True, text=True, timeout=600, cwd=ROOT)
    if done.returncode == 0:
        done = subprocess.run([py, str(ROOT / "tools/samplegen/load_rows.py"),
                               "--root", str(target), "--rows", str(rows / "banking-history.tar"), "--restated", str(rows / "banking-restated.tar")],
                              capture_output=True, text=True, timeout=600, cwd=ROOT)
    if done.returncode != 0 or not (target / "trading").exists():
        return None
    # the published official exposure the BI samples read since 2.9.0 (the lake has netting sets but no exposure paths): tests/bi_exposure_fixture.py
    pub = subprocess.run([py, str(CONSOLE / "tests" / "bi_exposure_fixture.py"), str(target)],
                         capture_output=True, text=True, timeout=300, cwd=ROOT)
    return str(target) if pub.returncode == 0 else None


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


def valuation(t: dict) -> dict:
    """One trade as the risk engine's valuation the samples read (market-risk kind trade-valuation, TVAL-<trade id>), with the UPPER_SNAKE names of 2.3.0."""
    return {"id": "TVAL-" + t["tradeId"], "VALUATION_ID": "TVAL-" + t["tradeId"], "TRADE_ID": t["tradeId"], "SOURCE_SYSTEM": "ENDUR", "DESK": t["desk"], "PORTFOLIO": t["book"],
            "PRODUCT_TYPE": t["productType"], "CURRENCY": t["currency"], "TRADE_STATUS": t["status"], "NOTIONAL": t["notional"], "MTM": t["mtm"], "PNL_1D": t["pnl1d"],
            "TRADE_DATE": t["tradeDate"]}


def write_lake(root: Path, days=("2026-10-07", "2026-10-08"), rows=60) -> None:
    """Two folders of one lake: ``risk/`` the valuations the shipped samples read (risk-store), ``trade/`` the same trades under the test's own lower-case names,
    which the datasets a test writes for itself read (trading-store)."""
    for day in days:
        for sub, name, row in (("risk", "trade-valuation.jsonl", valuation), ("trade", "trade.jsonl", lambda t: t)):
            folder = root / sub / day
            folder.mkdir(parents=True, exist_ok=True)
            with open(folder / name, "w") as f:
                for i in range(rows):
                    f.write(json.dumps(row(trade(day, i))) + "\n")


# the market-risk pack's risk-store (a Delta lake) replaced by this file connector of the same name: a site file replaces the pack's template
CONNECTOR = """plugin: file
kinds: [trade-valuation]
settings:
  root: {root}
  rescan-seconds: 3600
  layout:
    trade-valuation:
      columns: [VALUATION_ID, TRADE_ID, SOURCE_SYSTEM, DESK, PORTFOLIO, PRODUCT_TYPE, CURRENCY, TRADE_STATUS, NOTIONAL, MTM, PNL_1D, TRADE_DATE]
"""

# the trades under the test's own names, for a dataset a test writes for itself (source: { connector: trading-store, kind: trade })
TRADE_CONNECTOR = """plugin: file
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


class ReportStack:
    def __init__(self, tmp: Path, delta_root: str | None = None):
        self.tmp, self.procs, self.delta_root = tmp, {}, delta_root or os.environ.get("DRISHTI_BI_DELTA_ROOT")
        self.server_args: list = []                               # extra command-line settings for the server (a test adds its SMTP host here)

    def prepare(self, work: Path) -> None:
        """Called with the server's scratch directory after the sample content is copied in and before the server starts: a test changes the content here."""

    def start(self) -> "ReportStack":
        try:
            return self._start()
        except BaseException:
            self.close()                                          # never leave a half-started stack listening
            raise

    def _start(self) -> "ReportStack":
        for port in (SERVER_PORT, CONSOLE_PORT):
            assert port not in FORBIDDEN and not listening(port), f"port {port} is in use: stop whatever listens there"
        jars = server_jars()
        java = os.environ.get("JAVA_HOME", "/usr/lib/jvm/java-21-openjdk-amd64") + "/bin/java"
        if not jars or not Path(java).exists():
            raise FileNotFoundError("needs the built server: ./mvnw -o -q package -DskipTests -pl :drishti-app -am")
        work = self.tmp / "server"
        from bi_samples import copy_samples, shipped
        (work / "config" / "bi" / "datasets").mkdir(parents=True)
        copy_samples(work / "config" / "bi", ["trades-basic"] if not self.delta_root else ["trades-basic", "trading-risk", "trading-cashflows"])   # each model and its datasets
        reports = work / "config" / "bi" / "reports"
        reports.mkdir(parents=True)
        for name in ["trades-overview"] if not self.delta_root else ["trades-overview", "counterparty-risk", "cashflow-ladder"]:
            shutil.copy(shipped("reports", f"{name}.report.yaml"), reports)
        shutil.copytree(ROOT / "config" / "bi" / "themes", work / "config" / "bi" / "themes")          # the shipped themes (2.4.0): Corporate and Print
        self.prepare(work)
        env = clean_env(DRISHTI_SECURITY_ENABLED="true", DRISHTI_TOKEN_SECRET=SECRET,
                   DRISHTI_BI_DIR=str(work / "config" / "bi"), DRISHTI_DATA_DIR=str(work / "data"),
                   # Python (a Python item's check, its tests, Python measures) runs on the server's compute pool, in the interpreter running this test
                   DRISHTI_COMPUTE_ENABLED="true", DRISHTI_PYTHON=os.environ.get("DRISHTI_PYTHON") or sys.executable, DRISHTI_COMPUTE_FILE=str(ROOT / "config" / "compute" / "compute.yaml"))
        if self.delta_root:
            env["DRISHTI_PACKS"] = with_source_packs("trading,counterparty-risk,market-risk")
            env["DRISHTI_DELTA_ROOT"] = self.delta_root
        else:
            env["DRISHTI_PACKS"] = with_source_packs("trading,market-risk")                    # the valuations are market-risk's kind (2.3.0)
            lake = self.tmp / "lake"
            write_lake(lake)
            (work / "config" / "connectors").mkdir(parents=True, exist_ok=True)
            (work / "config" / "connectors" / "risk-store.yaml").write_text(CONNECTOR.format(root=lake / "risk"))
            (work / "config" / "connectors" / "trading-store.yaml").write_text(TRADE_CONNECTOR.format(root=lake / "trade"))
            # the trading pack's trade-endur (2.3.0: kind trade's route, a Delta lake) replaced by the same trades, so what is made from the kind
            # (the dataset wizard, the pack's dataset pack.trading.trade) reads the test's own trades
            if not (work / "config" / "connectors" / "trade-endur.yaml").exists():           # a stack's prepare() may name its own
                (work / "config" / "connectors" / "trade-endur.yaml").write_text(TRADE_CONNECTOR.format(root=lake / "trade"))
        self.procs["server"] = subprocess.Popen(java_cmd(java, ["-Xmx768m", "-jar", jars[0], f"--server.port={SERVER_PORT}", "--drishti.security.registered-users-only=false",
                                                 f"--drishti.bi.query.store-dir={self.tmp / 'store'}", *self.server_args], tmp=self.tmp / "jvm-tmp", cwd=work, env=env), cwd=work, env=env, stdout=open(self.tmp / "server.log", "ab"), stderr=subprocess.STDOUT)
        wait_ready(SERVER, proc=self.procs["server"])           # the modules loaded: their engines and lakes (ccr-official, var-official) are in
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
