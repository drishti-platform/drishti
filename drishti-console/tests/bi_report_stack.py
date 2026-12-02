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

"""The report browser tests' stack (Rupaka phase 3). ``ReportStack`` is the lane's common server (docs/architecture/TEST_HARNESS.md section 3.32:
tools/lane_profile.py, sign-in on, compute on, every shipped BI sample over the shared lake) with a file's own BI content added under its own
names: the profile's fixtures are what a test computes its figures from (the connectors ``test-trades`` and ``test-valuations``: 60 trades on
each of two business days; the model ``test-trades-basic`` and the report ``test-trades-overview``: the shipped trades-basic and
trades-overview over those valuations). ``OwnReportStack`` is the stack of its own a file keeps only for a setting fixed at start (an SMTP or
webhook host: dist_stack, alerts_stack; the opt-in Arrow benchmark; the documentation pictures), listed in own-browser-servers.txt.

Users (password ``long-enough-pass-1``, the lane's cast): wes writes (bi, bi-author), rita is risk (bi, raw), hana is a desk head (bi, raw,
desk DESK-FX), ann is an analyst (bi, no raw: masked columns read the mask), nobi has no BI power; the built-in admin ``drishti-dev-admin``
holds everything."""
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

sys.path.append(str(Path(__file__).resolve().parents[2] / "tools"))      # lane_profile (conftest does it for a test run; the documentation pictures run alone)
from bi_stack import FORBIDDEN, call, listening, wait, wait_ready  # noqa: F401  (call is re-created below for this stack's port)
import lane_profile  # noqa: E402 - tools/: the lane's one configuration
from lane_profile import BOOKS, DESKS, trade, valuation, write_lake  # noqa: E402,F401 - the fixtures' data, one definition
from java_launch import java_cmd, server_jars
from scratch_ports import worker_port
from pack_views import with_source_packs  # noqa: E402  (kind trade's routes are the source-system packs')

ROOT = Path(__file__).resolve().parents[2]
CONSOLE = ROOT / "drishti-console"
# Each pytest-xdist worker collects every test file first, so the first file's setdefault of the ports wins on every worker:
# without an offset two workers would start (or reuse) one server on the same ports. gw0 keeps the ports, gw1 adds 100, …
SERVER_PORT = worker_port(int(os.environ.get("DRISHTI_BI_REPORT_SERVER_PORT", 18990)))     # an own stack's ports (OwnReportStack)
CONSOLE_PORT = worker_port(int(os.environ.get("DRISHTI_BI_REPORT_CONSOLE_PORT", 17990)))
#: the server and console the tests talk to: set by the stack's start (the lane's common server, or an own stack's ports)
SERVER = f"http://127.0.0.1:{SERVER_PORT}"
CONSOLE_URL = f"http://127.0.0.1:{CONSOLE_PORT}"
SECRET = lane_profile.TOKEN_SECRET
PASSWORD = lane_profile.PASSWORD
#: the fixtures a test computes its figures from (tools/lane_profile.py)
REPORT = "file:report:" + lane_profile.FIXTURE_REPORT
MODEL = lane_profile.FIXTURE_MODEL
TABLE = lane_profile.FIXTURE_TABLE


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


def _item_id(config: Path, f: Path) -> str | None:
    """The BI item a content file of the server's config folder is (``file:<kind>:<name>``), None for a file that is no item."""
    rel = f.relative_to(config).as_posix()
    kinds = {"reports": "report", "notebooks": "notebook", "python": "python", "themes": "theme", "boards": "board"}
    if rel.startswith("bi/") and rel.split("/")[1] in kinds and f.name.endswith(".yaml"):
        kind = kinds[rel.split("/")[1]]
        return f"file:{kind}:" + f.name.removesuffix(f".{kind}.yaml")
    if rel.startswith("tables/") and f.name.endswith(".model.yaml"):
        return "file:model:" + f.name.removesuffix(".model.yaml")
    if rel.startswith("tables/") and f.name.endswith(".table.yaml"):
        import re
        m = re.search(r"^table:\s*([A-Za-z0-9_.-]+)", f.read_text(encoding="utf-8"), flags=re.M)
        return "file:table:" + m.group(1) if m else None
    return None


def _content(config: Path) -> dict[Path, tuple[int, int]]:
    return {p: (p.stat().st_size, p.stat().st_mtime_ns) for d in ("bi", "tables") for p in (config / d).rglob("*.yaml") if p.is_file()}


class ReportStack:
    """The lane's common server for a report test file, with the file's own BI content (``prepare``) added under its own names.
    ``ReportStack(tmp_path_factory).start()``; ``close()`` lets go (the server stays for the lane)."""

    def __init__(self, tmp_path_factory):
        self.factory = tmp_path_factory
        self.tmp = tmp_path_factory.mktemp("bi-own")              # this file's own scratch (never the server's folder)
        self.work = None

    def prepare(self, work: Path) -> None:
        """Called with the server's folder once the file has the server: a file writes its own BI content into ``work/config/bi`` and
        ``work/config/tables`` here, under names no other file uses (the folders are watched: the stack waits until each item is served)."""

    def start(self) -> "ReportStack":
        global SERVER, CONSOLE_URL
        import wb_live
        st = wb_live.lane_stack(self.factory)
        SERVER, CONSOLE_URL, self.work = st.server, str(st), st.work
        config = Path(st.work) / "config"
        before = _content(config)
        self.prepare(Path(st.work))
        added = [f for f, stamp in _content(config).items() if before.get(f) != stamp]
        self._served([i for i in (_item_id(config, f) for f in added) if i])
        return self

    def _served(self, ids: list[str], seconds: float = 60) -> None:
        """Waits until the server serves each item the file added (its folder watch picks a file up within a moment)."""
        deadline = time.monotonic() + seconds
        for iid in ids:
            while True:
                s, r = admin("GET", f"/bi/items/{iid}")
                if s == 200:
                    break
                assert time.monotonic() < deadline, f"the server did not pick up {iid}: {s} {r}"
                time.sleep(0.5)   # wait-ok: polling the BI folder's watch, a deadline not a pause

    def close(self) -> None:
        """The lane's server stays up for the other files (its folder is thrown away with the lane)."""


class OwnReportStack:
    """A report stack of its own (its own server and console on this worker's scratch ports): only for a setting fixed at start (an SMTP
    or webhook host, the Arrow benchmark's row limit, the documentation pictures); every such file is listed in own-browser-servers.txt.
    The data: a Delta lake (``delta_root``) or the fixture lake of JSON lines behind ``risk-store``, ``trading-store`` and ``trade-endur``."""

    def __init__(self, tmp: Path, delta_root: str | None = None):
        self.tmp, self.procs, self.delta_root = tmp, {}, delta_root or os.environ.get("DRISHTI_BI_DELTA_ROOT")
        self.server_args: list = []                               # extra command-line settings for the server (a test adds its SMTP host here)

    def prepare(self, work: Path) -> None:
        """Called with the server's scratch directory after the sample content is copied in and before the server starts: a test changes the content here."""

    def start(self) -> "OwnReportStack":
        global SERVER, CONSOLE_URL
        SERVER, CONSOLE_URL = f"http://127.0.0.1:{SERVER_PORT}", f"http://127.0.0.1:{CONSOLE_PORT}"
        try:
            return self._start()
        except BaseException:
            self.close()                                          # never leave a half-started stack listening
            raise

    def _start(self) -> "OwnReportStack":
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
