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

"""A real scratch stack for the BI browser tests and the documentation pictures: the built server jar (security on, the stock core and market_data packs) on :18983, the
console on :17983 with sign-in, and the people and content Rupaka phase 1 needs (roles with BI powers, five users, a shared workspace with published
items, a shipped file). Everything lives in a scratch directory; ports that are already in use are never touched (the stack refuses to start).

Users (password ``long-enough-pass-1``): ann writes (bi, bi-author), bob reviews (bi, bi-author, approve), cat reads (bi), sue stewards (bi, bi-steward),
nobi has no BI power; the built-in admin ``drishti-dev-admin`` holds everything."""
from __future__ import annotations

import glob
import json
import os
from testenv import clean_env  # noqa: E402 - the one environment scrub (tools/testenv.py)
import socket
import subprocess
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path
from java_launch import java_cmd, server_jars
from scratch_ports import worker_port

ROOT = Path(__file__).resolve().parents[2]
CONSOLE = ROOT / "drishti-console"
# Each pytest-xdist worker collects every test file first, so the first file's setdefault of the ports wins on every worker:
# without an offset two workers would start (or reuse) one server on the same ports. gw0 keeps the ports, gw1 adds 100, …
SERVER_PORT = worker_port(int(os.environ.get("DRISHTI_RUPAKA_SERVER_PORT", 18983)))
CONSOLE_PORT = worker_port(int(os.environ.get("DRISHTI_RUPAKA_CONSOLE_PORT", 17983)))
SERVER = f"http://127.0.0.1:{SERVER_PORT}"
CONSOLE_URL = f"http://127.0.0.1:{CONSOLE_PORT}"
SECRET = "bi-scratch-secret-0123456789abcdef0123"
PASSWORD = "long-enough-pass-1"
PACKS = ["core", "market_data"]                                  # the stock packs the stack enables (and its users see)
FORBIDDEN = {5432, 9092, 5672, 61616, 6379, 2181, 18480, 17480}

SHIPPED = {"reports/liquidity-daily.report.yaml": "title: Liquidity daily\ndescription: Shipped with the site, read-only\nowner: treasury\ntags: [liquidity, daily]\nendorsement: promoted\npages: []\n",
           # a table of the table layer, shipped with the site (the tables folder beside the BI folder)
           "../tables/bi/trades.table.yaml": "rachana: 3\ntable: bi.trades\nversion: 1.0.0\ntitle: Trades (shipped)\ndescription: The trades table, shipped\nowner: treasury\n"
                                              "tags: [trades]\nfrom: { kind: trade }\ncolumns:\n  TRADE_ID: { path: \"$.TRADE_ID\", type: string }\n"}


def listening(port: int) -> bool:
    with socket.socket() as s:
        s.settimeout(0.3)
        return s.connect_ex(("127.0.0.1", port)) == 0


#: the longest a scratch server or console is waited for. A deadline, never a pause: the wait ends as soon as the address answers. A cold
#: start beside the drill's other workers takes minutes (wb_live.py waits as long); a process that has exited is not waited for.
START_S = 600.0


def wait(url: str, seconds: float = START_S, proc: subprocess.Popen | None = None) -> None:
    """Polls ``url`` until it answers (any HTTP status: the process is listening). Fails at once when ``proc`` has exited."""
    end = time.time() + seconds
    while time.time() < end:
        if proc is not None and proc.poll() is not None:
            raise RuntimeError(f"{url} did not come up: its process exited with {proc.returncode}")
        try:
            urllib.request.urlopen(url, timeout=2).read()
            return
        except urllib.error.HTTPError:
            return
        except Exception:  # noqa: BLE001 - not up yet
            time.sleep(0.4)
    raise RuntimeError(f"{url} did not come up")


def wait_ready(server: str, seconds: float = START_S, proc: subprocess.Popen | None = None) -> None:
    """Polls the server's readiness until it answers 200: Spring's own state turns ready only once the modules loaded at start (the application modules,
    its engines and lakes) are in, which is after the server listens and /actuator/health answers. Fails at once when ``proc`` has exited."""
    url, end = server.rstrip("/") + "/actuator/health/readiness", time.time() + seconds
    while time.time() < end:
        if proc is not None and proc.poll() is not None:
            raise RuntimeError(f"{url} did not come up: its process exited with {proc.returncode}")
        try:
            urllib.request.urlopen(url, timeout=2).read()
            return
        except Exception:  # noqa: BLE001 - not listening yet, or 503 while the modules load
            time.sleep(0.4)   # wait-ok: polling a server's readiness, a deadline not a pause
    raise RuntimeError(f"{url} did not answer ready")


def call(method: str, path: str, user: str, roles: list, body=None):
    """The server's API as ``user`` (the stack's secret signs the token, as the console's does). Returns (status, json)."""
    sys.path.insert(0, str(CONSOLE))
    from core.auth import mint_token

    data = None if body is None else json.dumps(body).encode()
    req = urllib.request.Request(SERVER + "/api/v1" + path, data, {"Authorization": "Bearer " + mint_token(user, roles, SECRET, 300), "Content-Type": "application/json"}, method=method)
    try:
        with urllib.request.urlopen(req, timeout=20) as r:
            raw = r.read()
            return r.status, (json.loads(raw) if raw else {})
    except urllib.error.HTTPError as e:
        raw = e.read()
        return e.code, (json.loads(raw) if raw else {})


def admin(method: str, path: str, body=None):
    return call(method, path, "drishti-dev-admin", ["admin"], body)


ROLES = {"bi-reader": ["bi"], "bi-writer": ["bi", "bi-author"], "bi-reviewer": ["bi", "bi-author"], "bi-steward": ["bi", "bi-steward"], "bi-none": []}
USERS = {"ann": "bi-writer", "bob": "bi-reviewer", "cat": "bi-reader", "sue": "bi-steward", "nobi": "bi-none"}


def seed() -> dict:
    """Roles, users, a shared workspace 'rates-desk' (ann admin, bob member, cat viewer) with published, certified and draft items."""
    for role, bi in ROLES.items():
        s, r = admin("PUT", f"/admin/role-definitions/{role}", {"kinds": ["*"], "approve": role == "bi-reviewer", "bi": bi})
        assert s == 200, r
    for user, role in USERS.items():
        s, r = admin("POST", "/admin/users", {"username": user, "displayName": user.capitalize(), "email": f"{user}@desk.test", "roles": [role], "packs": PACKS,
                                            "password": PASSWORD, "mustChangePassword": False})
        assert s in (200, 201, 409), r                                # 409: already seeded (a server the previous file left running)
    ann = lambda m, p, b=None: call(m, p, "ann", ["bi-writer"], b)          # noqa: E731
    sue = lambda m, p, b=None: call(m, p, "sue", ["bi-steward"], b)         # noqa: E731
    s, ws = ann("POST", "/bi/workspaces", {"name": "Rates Desk", "description": "Rates trading: P&L, exposure and liquidity"})
    assert s == 201, ws
    ann("PUT", "/bi/workspaces/rates-desk/members/bob", {"role": "member"})
    ann("PUT", "/bi/workspaces/rates-desk/members/cat", {"role": "viewer"})
    ids = {}
    for key, kind, title, desc, tags, body, publish, audience in [
        ("pnl", "report", "Desk P&L", "Daily P&L by book and trader, with the day's movers", ["pnl", "daily"], "report: desk-pnl\nmodel: test-trades-basic@1\npages:\n  - id: overview\n    title: Overview\n    visuals: []\n", True, ["bi-reader", "bi-steward"]),
        ("exposure", "board", "Counterparty exposure", "Live exposure by counterparty against limits", ["exposure", "credit"], "board: exposure\npages:\n  - id: p\n    tiles:\n      - { report: desk-pnl, visual: v, at: { x: 0, y: 0, w: 4, h: 3 } }\n", True, ["bi-reader"]),
        ("trades", "table", "Trades dataset", "The trades table with desk and book relationships", ["trades"], "rachana: 3\ntable: bi.rates_trades_ds\nversion: 1.0.0\n"
         "title: Trades dataset\nfrom: { kind: trade }\ncolumns:\n  TRADE_ID:     { path: \"$.TRADE_ID\", type: string }\n  PORTFOLIO:    { path: \"$.PORTFOLIO\", type: string }\n"
         "  COUNTERPARTY: { path: \"$.COUNTERPARTY\", type: string }\n", False, []),   # a table of the table layer
        ("risk", "report", "Risk ladder", "DV01 ladder by bucket", ["risk", "dv01"], "report: risk-ladder\nmodel: test-trades-basic@1\npages:\n  - id: ladder\n    title: Ladder\n    visuals: []\n", True, ["bi-steward"])]:
        s, it = ann("POST", "/bi/workspaces/rates-desk/items", {"kind": kind, "title": title, "description": desc, "tags": tags, "body": body, "audienceRoles": audience})
        assert s == 201, it
        ids[key] = it["id"]
        if publish:
            s, r = ann("POST", f"/bi/items/{it['id']}/publish", {"note": "first version"})
            assert s == 200, r
    s, r = sue("POST", f"/bi/items/{ids['pnl']}/endorse", {"level": "certified"})
    assert s == 200, r
    s, r = ann("POST", f"/bi/items/{ids['exposure']}/endorse", {"level": "promoted"})
    assert s == 200, r
    return ids


class Stack:
    def __init__(self, tmp: Path):
        self.tmp, self.procs, self.ids = tmp, {}, {}

    def start(self) -> "Stack":
        try:
            return self._start()
        except BaseException:
            self.close()                                             # a failed start must not leave a server holding the ports for the next file
            raise

    def _start(self) -> "Stack":
        for port in (SERVER_PORT, CONSOLE_PORT):
            assert port not in FORBIDDEN and not listening(port), f"port {port} is in use: stop whatever listens there"
        jars = server_jars()
        java = os.environ.get("JAVA_HOME", "/usr/lib/jvm/java-25-openjdk-amd64") + "/bin/java"
        if not jars or not Path(java).exists():
            raise FileNotFoundError("needs the built server: ./mvnw -o -q package -DskipTests -pl :drishti-app -am")
        work = self.tmp / "server"
        (work / "config" / "rupaka").mkdir(parents=True)
        for rel, text in SHIPPED.items():
            (work / "config" / "rupaka" / rel).parent.mkdir(parents=True, exist_ok=True)
            (work / "config" / "rupaka" / rel).write_text(text)
        sys.path.append(str(ROOT / "tools"))
        import lane_profile
        lane_profile.fixture_content(work / "config", report=False)                  # publishing checks a report can be drawn: the model it names must exist (the lane fixture's)
        env = clean_env(DRISHTI_PACKS=",".join(PACKS), DRISHTI_SECURITY_ENABLED="true", DRISHTI_TOKEN_SECRET=SECRET,
                   DRISHTI_ITEMS_DIR=str(work / "config" / "rupaka"))
        self.procs["server"] = subprocess.Popen(java_cmd(java, ["-Xmx768m", "-jar", jars[0], f"--server.port={SERVER_PORT}", "--drishti.security.registered-users-only=false"], tmp=self.tmp / "jvm-tmp", cwd=work, env=env), cwd=work,
                                                env=env, stdout=open(self.tmp / "server.log", "ab"), stderr=subprocess.STDOUT)
        wait_ready(SERVER, proc=self.procs["server"])
        self.ids = seed()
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
