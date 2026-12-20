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
webhook host: dist_stack, alerts_stack; the opt-in Arrow benchmark; the documentation pictures), listed in own-browser-servers.txt: the stock core and
market_data packs plus the lane fixture's own pack (``test-trades``: the kinds of the fixture connectors), the same fixture lake and content.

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
from rupaka_stack import FORBIDDEN, call, listening, wait, wait_ready  # noqa: F401  (call is re-created below for this stack's port)
import lane_profile  # noqa: E402 - tools/: the lane's one configuration
from lane_profile import BOOKS, DESKS, trade, valuation, write_lake  # noqa: E402,F401 - the fixtures' data, one definition
from java_launch import java_cmd, server_jars
from scratch_ports import worker_port

ROOT = Path(__file__).resolve().parents[2]
CONSOLE = ROOT / "drishti-console"
# Each pytest-xdist worker collects every test file first, so the first file's setdefault of the ports wins on every worker:
# without an offset two workers would start (or reuse) one server on the same ports. gw0 keeps the ports, gw1 adds 100, …
SERVER_PORT = worker_port(int(os.environ.get("DRISHTI_RUPAKA_REPORT_SERVER_PORT", 18990)))     # an own stack's ports (OwnReportStack)
CONSOLE_PORT = worker_port(int(os.environ.get("DRISHTI_RUPAKA_REPORT_CONSOLE_PORT", 17990)))
#: the server and console the tests talk to: set by the stack's start (the lane's common server, or an own stack's ports)
SERVER = f"http://127.0.0.1:{SERVER_PORT}"
CONSOLE_URL = f"http://127.0.0.1:{CONSOLE_PORT}"
#: true once a file has the lane's shared server (ReportStack.start): its cast has one copy per worker (lane_profile.cast_user); an own stack seeds the cast once
SHARED_LANE = False
SECRET = lane_profile.TOKEN_SECRET
PASSWORD = lane_profile.PASSWORD
#: the fixtures a test computes its figures from (tools/lane_profile.py)
REPORT = "file:report:" + lane_profile.FIXTURE_REPORT
MODEL = lane_profile.FIXTURE_MODEL
TABLE = lane_profile.FIXTURE_TABLE
#: the packs an own stack enables (and its people see): the stock ones and the fixture's own (lane_profile.FIXTURE_PACK)
PACKS = ["core", "market_data", lane_profile.FIXTURE_PACK]
PACKS_ENV = ",".join(PACKS)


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


CONNECTOR = lane_profile.VALUATION_CONNECTOR       # the fixture connectors (test-valuations, test-trades): the valuations and the trades, as the lane's own server serves them
TRADE_CONNECTOR = lane_profile.TRADE_CONNECTOR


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
    return {p: (p.stat().st_size, p.stat().st_mtime_ns) for d in ("rupaka", "tables") for p in (config / d).rglob("*.yaml") if p.is_file()}


class ReportStack:
    """The lane's common server for a report test file, with the file's own BI content (``prepare``) added under its own names.
    ``ReportStack(tmp_path_factory).start()``; ``close()`` lets go (the server stays for the lane)."""

    def __init__(self, tmp_path_factory):
        self.factory = tmp_path_factory
        self.tmp = tmp_path_factory.mktemp("bi-own")              # this file's own scratch (never the server's folder)
        self.work = None

    def prepare(self, work: Path) -> None:
        """Called with the server's folder once the file has the server: a file writes its own BI content into ``work/config/rupaka`` and
        ``work/config/tables`` here, under names no other file uses (the folders are watched: the stack waits until each item is served)."""

    def start(self) -> "ReportStack":
        global SERVER, CONSOLE_URL, SHARED_LANE
        import wb_live
        st = wb_live.lane_stack(self.factory)
        SERVER, CONSOLE_URL, self.work = st.server, str(st), st.work
        SHARED_LANE = True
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
    The data: the fixture lake of JSON lines behind the connectors ``test-valuations`` and ``test-trades`` (tools/lane_profile.py), served as
    the kinds of the lane fixture's own pack ``test-trades``, beside the stock ``core`` and ``market_data`` packs."""

    def __init__(self, tmp: Path):
        self.tmp, self.procs = tmp, {}
        self.server_args: list = []                               # extra command-line settings for the server (a test adds its SMTP host here)

    def prepare(self, work: Path) -> None:
        """Called with the server's scratch directory after the fixture content is copied in and before the server starts: a test changes the content here."""

    def start(self) -> "OwnReportStack":
        global SERVER, CONSOLE_URL, SHARED_LANE
        SERVER, CONSOLE_URL = f"http://127.0.0.1:{SERVER_PORT}", f"http://127.0.0.1:{CONSOLE_PORT}"
        SHARED_LANE = False                                       # an earlier file of this worker may have had the lane's server: this stack seeds the cast once, without copies
        try:
            return self._start()
        except BaseException:
            self.close()                                          # never leave a half-started stack listening
            raise

    def _start(self) -> "OwnReportStack":
        for port in (SERVER_PORT, CONSOLE_PORT):
            assert port not in FORBIDDEN and not listening(port), f"port {port} is in use: stop whatever listens there"
        jars = server_jars()
        java = os.environ.get("JAVA_HOME", "/usr/lib/jvm/java-25-openjdk-amd64") + "/bin/java"
        if not jars or not Path(java).exists():
            raise FileNotFoundError("needs the built server: ./mvnw -o -q package -DskipTests -pl :drishti-app -am")
        work = self.tmp / "server"
        config = work / "config"
        (config / "rupaka").mkdir(parents=True)
        lane_profile.fixture_content(config)                       # the model, its table and the report over test-valuations (tools/lanefixture)
        lane_profile.fixture_pack(config)                          # the pack of the fixture connectors' kinds
        shutil.copytree(__import__("rupaka_samples").SAMPLES / "themes", config / "rupaka" / "themes")          # the shipped themes (2.4.0): Corporate and Print
        self.prepare(work)
        env = clean_env(DRISHTI_SECURITY_ENABLED="true", DRISHTI_TOKEN_SECRET=SECRET, DRISHTI_PACKS=PACKS_ENV,
                   DRISHTI_ITEMS_DIR=str(config / "rupaka"), DRISHTI_DATA_DIR=str(work / "data"),
                   # Python (a Python item's check, its tests, Python measures) runs on the server's compute pool, in the interpreter running this test
                   DRISHTI_COMPUTE_ENABLED="true", DRISHTI_PYTHON=os.environ.get("DRISHTI_PYTHON") or sys.executable, DRISHTI_COMPUTE_FILE=str(ROOT / "config" / "compute" / "compute.yaml"))
        lake = self.tmp / "lake"
        write_lake(lake)
        (config / "connectors").mkdir(parents=True, exist_ok=True)
        (config / "connectors" / "test-valuations.yaml").write_text(CONNECTOR.format(root=lake / "risk"))
        (config / "connectors" / "test-trades.yaml").write_text(TRADE_CONNECTOR.format(root=lake / "trade"))
        self.procs["server"] = subprocess.Popen(java_cmd(java, ["-Xmx768m", "-jar", jars[0], f"--server.port={SERVER_PORT}", "--drishti.security.registered-users-only=false",
                                                 f"--drishti.analytics.query.store-dir={self.tmp / 'store'}", *self.server_args], tmp=self.tmp / "jvm-tmp", cwd=work, env=env), cwd=work, env=env, stdout=open(self.tmp / "server.log", "ab"), stderr=subprocess.STDOUT)
        wait_ready(SERVER, proc=self.procs["server"])           # the modules loaded: their engines and lakes are in
        seed(PACKS)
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
