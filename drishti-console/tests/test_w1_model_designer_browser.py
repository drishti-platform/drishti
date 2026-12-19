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

"""Wave W1 of the model layer in Chromium (docs/architecture/ARCHITECTURE.md §28 › The model layer: the specification of wave W1, section 9), over the real server and console on scratch ports 18918 and
17918 (security on, the trading and core packs, a small file lake of trades and desks): a pack-generated dataset is listed and browsable (grain,
keys, meanings, time mode); a new model takes it and the desks, the pack reference is suggested and accepted in one click; a measure gets its default
from the column; a role restricted on trades but not on desks raises the safeguard beside the Security tab and is resolved with one click; the model is
saved; a report started from it reads the model in its Fields pane; and the model query's answer equals the old dataset query over the same rows.

Skipped when Playwright, Chromium or the built server jar is missing, or a scratch port is in use. Each pytest-xdist worker adds 100 to the ports (tests/scratch_ports.py)."""
from __future__ import annotations

import glob
import json
import os
import testenv  # noqa: E402 - a missing artefact fails in a drill, skips elsewhere (tools/testenv.py)
from testenv import clean_env  # noqa: E402 - the one environment scrub (tools/testenv.py)
import subprocess
import sys
import urllib.error
import urllib.request
from pathlib import Path

import pytest

pytest.importorskip("playwright.sync_api", reason="needs Playwright (pip install playwright)")
from playwright.sync_api import expect, sync_playwright  # noqa: E402

from rupaka_stack import FORBIDDEN, listening, wait  # noqa: E402
from scratch_ports import worker_ports  # noqa: E402
from java_launch import java_cmd, server_jars
from pack_views import with_source_packs  # noqa: E402  (kind trade's routes are the source-system packs')

ROOT = Path(__file__).resolve().parents[2]
CONSOLE = ROOT / "drishti-console"
PORTS = worker_ports(18918, 17918)       # a file that reuses this stack names its own PORTS; the stack fixture switches to the running file's
SERVER_PORT, CONSOLE_PORT = PORTS
SERVER, CONSOLE_URL = f"http://127.0.0.1:{SERVER_PORT}", f"http://127.0.0.1:{CONSOLE_PORT}"


def use_ports(ports) -> None:
    """Points this module's stack and helpers at the given (server, console) ports: the file being run, never whichever file was imported last."""
    global SERVER_PORT, CONSOLE_PORT, SERVER, CONSOLE_URL
    SERVER_PORT, CONSOLE_PORT = ports
    SERVER, CONSOLE_URL = f"http://127.0.0.1:{SERVER_PORT}", f"http://127.0.0.1:{CONSOLE_PORT}"
SECRET = "w1-model-scratch-secret-0123456789abcdef"
PASSWORD = "long-enough-pass-1"
DESKS = [("DESK-FX", "Foreign exchange"), ("DESK-FI", "Fixed income"), ("DESK-EQD", "Equity derivatives")]
# The packs' own routes replaced by file connectors of the same names over this stack's synthetic data, in the 2.3.0 UPPER_SNAKE names: the trading
# pack's trade-endur (kind trade) and the core pack's reference-store (kinds desk and book: a dataset's implicit model brings the kinds its references
# name, DESK and PORTFOLIO, and a table whose connector does not serve its kind is DRS-9026). The test's trades also carry DESK and MTM (as the market-risk valuation
# does) so one fact answers every question; DESK is a pack reference to the desk kind, which the model designer suggests. Each file is an
# override of the shipped template of its name: it says enabled (the template's follows DRISHTI_LAKE_ENABLED, off here) and trade-endur drops the
# template's Endur field map (these rows are already in the trade contract's names), reference-store the template's effective-dated
# modes (these desks and books carry no effective dates).
TRADES = """plugin: file
enabled: true
kinds: [trade]
settings:
  map: null
  root: {root}
  rescan-seconds: 3600
  layout:
    trade:
      columns: [TRADE_ID, SOURCE_SYSTEM, DESK, PORTFOLIO, PRODUCT_TYPE, CURRENCY, TRADE_STATUS, NOTIONAL, MTM, PNL_1D, TRADE_DATE]
"""
DESKS_CONNECTOR = """plugin: file
enabled: true
kinds: [desk, book]
settings:
  mode: null
  root: {root}
  rescan-seconds: 3600
  layout:
    desk:
      columns: [DESK_ID, NAME, HEAD]
    book:
      columns: [BOOK_ID, NAME, DESK_NAME]
"""
# the market-risk valuations the shipped sample model trades-basic reads (risk-store), the same rows
VALUATIONS = """plugin: file
enabled: true
kinds: [trade-valuation]
settings:
  root: {root}
  rescan-seconds: 3600
  layout:
    trade-valuation:
      columns: [VALUATION_ID, TRADE_ID, SOURCE_SYSTEM, DESK, PORTFOLIO, PRODUCT_TYPE, CURRENCY, TRADE_STATUS, NOTIONAL, MTM, PNL_1D, TRADE_DATE]
"""


def api(method: str, path: str, user: str, roles: list, body=None):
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


def admin(method, path, body=None):
    return api(method, path, "drishti-dev-admin", ["admin"], body)


def trade(day: str, i: int) -> dict:
    """One synthetic trade (ids are text with no assumed prefix, as ENDUR's digits)."""
    tid = f"{day.replace('-', '')[4:]}{i:03d}"
    return {"TRADE_ID": tid, "SOURCE_SYSTEM": "ENDUR", "DESK": DESKS[i % 3][0], "PORTFOLIO": f"BOOK-{i % 3}", "PRODUCT_TYPE": ["FX_FORWARD", "GOVT_BOND", "EQ_OPTION"][i % 3],
            "CURRENCY": ["USD", "EUR", "GBP"][i % 3], "TRADE_STATUS": "VALIDATED", "NOTIONAL": 1_000_000.0 * (1 + i % 7), "MTM": ((i % 9) - 4) * 25_000,
            "PNL_1D": ((i % 5) - 2) * 4_000, "TRADE_DATE": day}


def write_lake(root: Path, days=("2026-10-07", "2026-10-08"), rows=60) -> None:
    """Three folders: trade/ (trade-endur), risk/ (risk-store: the same trades as valuations) and ref/ (reference-store: the desks and books)."""
    for day in days:
        for sub in ("trade", "risk", "ref"):
            (root / sub / day).mkdir(parents=True, exist_ok=True)
        with open(root / "trade" / day / "trade.jsonl", "w") as f, open(root / "risk" / day / "trade-valuation.jsonl", "w") as v:
            for i in range(rows):
                t = trade(day, i)
                f.write(json.dumps({"id": t["TRADE_ID"], **t}) + "\n")
                v.write(json.dumps({"id": "TVAL-" + t["TRADE_ID"], "VALUATION_ID": "TVAL-" + t["TRADE_ID"], **t}) + "\n")
        with open(root / "ref" / day / "desk.jsonl", "w") as f:
            for desk, name in DESKS:
                f.write(json.dumps({"id": desk, "DESK_ID": desk, "NAME": name, "HEAD": "H. " + name.split()[0]}) + "\n")
        with open(root / "ref" / day / "book.jsonl", "w") as f:
            for i, (_desk, name) in enumerate(DESKS):                                      # the trades' PORTFOLIO is BOOK-0, BOOK-1, BOOK-2
                f.write(json.dumps({"id": f"BOOK-{i}", "BOOK_ID": f"BOOK-{i}", "NAME": f"Book {i}", "DESK_NAME": name}) + "\n")


class Stack:
    def __init__(self, tmp: Path):
        self.tmp, self.procs = tmp, {}

    def start(self) -> "Stack":
        try:
            for port in (SERVER_PORT, CONSOLE_PORT):
                assert port not in FORBIDDEN and not listening(port), f"port {port} is in use"
            jars = server_jars()
            java = os.environ.get("JAVA_HOME", "/usr/lib/jvm/java-21-openjdk-amd64") + "/bin/java"
            if not jars or not Path(java).exists():
                raise FileNotFoundError("needs the built server: ./mvnw -o -q package -DskipTests -pl :drishti-app -am")
            work = self.tmp / "server"
            from rupaka_samples import copy_samples
            copy_samples(work / "config" / "rupaka", ["trades-basic"])         # the shipped sample: the model trades-basic and the dataset it reads
            lake = self.tmp / "lake"
            write_lake(lake)
            (work / "config" / "connectors").mkdir(parents=True)
            (work / "config" / "connectors" / "trade-endur.yaml").write_text(TRADES.format(root=lake / "trade"))
            (work / "config" / "connectors" / "reference-store.yaml").write_text(DESKS_CONNECTOR.format(root=lake / "ref"))
            (work / "config" / "connectors" / "risk-store.yaml").write_text(VALUATIONS.format(root=lake / "risk"))
            # which connector serves a kind is the site's bindings file (a connector file's kinds: is no longer read)
            (work / "config" / "bindings.yaml").write_text("format: 1\nbindings:\n  trade: { read: [trade-endur] }\n  desk: { read: [reference-store] }\n"
                                                           "  book: { read: [reference-store] }\n  trade-valuation: { read: [risk-store] }\n")
            env = clean_env(DRISHTI_PACKS=with_source_packs("trading,core,market-risk"), DRISHTI_LAKE_ENABLED="false",   # the packs' lakes off (the empty Calypso and Murex lakes would make every trade column text)
                       DRISHTI_SECURITY_ENABLED="true",
                       DRISHTI_TOKEN_SECRET=SECRET, DRISHTI_ITEMS_DIR=str(work / "config" / "rupaka"), DRISHTI_DATA_DIR=str(work / "data"))
            self.procs["server"] = subprocess.Popen(java_cmd(java, ["-Xmx768m", "-jar", jars[0], f"--server.port={SERVER_PORT}", "--drishti.security.registered-users-only=false",
                                                     f"--drishti.analytics.query.store-dir={self.tmp / 'store'}"], tmp=self.tmp / "jvm-tmp", cwd=work, env=env), cwd=work, env=env, stdout=open(self.tmp / "server.log", "ab"),
                                                    stderr=subprocess.STDOUT)
            wait(SERVER + "/actuator/health/readiness", proc=self.procs["server"])
            for role, bi, raw in [("bi-writer", ["bi", "bi-author"], True), ("desk-head", ["bi"], True)]:
                s, r = admin("PUT", f"/admin/role-definitions/{role}", {"kinds": ["*"], "raw": raw, "bi": bi})
                assert s == 200, r
            for user, role, desk in [("wes", "bi-writer", ""), ("hana", "desk-head", "DESK-FX")]:
                s, r = admin("POST", "/admin/users", {"username": user, "displayName": user.capitalize(), "email": f"{user}@desk.test", "desk": desk, "roles": [role],
                                                    "packs": ["trading", "core", "market-risk"], "password": PASSWORD, "mustChangePassword": False})
                assert s in (200, 201, 409), r
            cenv = clean_env(DRISHTI_AUTH_ENABLED="true", DRISHTI_SESSION_SECRET="s" * 40, DRISHTI_TOKEN_SECRET=SECRET, DRISHTI_SECURE_COOKIE="false",
                        DRISHTI_SESSION_RECHECK_SECONDS="1")
            self.procs["console"] = subprocess.Popen([sys.executable, str(CONSOLE / "run_drishti_web.py"), f"--server.port={CONSOLE_PORT}", f"--backend.url={SERVER}"],
                                                     env=cenv, stdout=open(self.tmp / "console.log", "ab"), stderr=subprocess.STDOUT)
            wait(CONSOLE_URL + "/healthz", proc=self.procs["console"])
            return self
        except BaseException:
            self.close()
            raise

    def close(self) -> None:
        for p in self.procs.values():
            p.terminate()
        for p in self.procs.values():
            try:
                p.wait(20)
            except subprocess.TimeoutExpired:
                p.kill()


@pytest.fixture(scope="module")
def stack(request, tmp_path_factory):
    use_ports(getattr(request.module, "PORTS", PORTS))
    from resolved import pack_dir
    if not (pack_dir("trading") / "pack.yaml").is_file():       # the stack serves packs a framework checkout lacks: without them it has nothing to serve
        pytest.skip("NEED trading pack: the framework ships none; the suite that ships it holds its own copy of this stack")
    for port in (SERVER_PORT, CONSOLE_PORT):
        if listening(port):
            testenv.missing(f"NEED free port: {port} is in use: stop whatever listens there")
    try:
        s = Stack(tmp_path_factory.mktemp("w1model")).start()
    except FileNotFoundError as e:
        testenv.missing(f"NEED built server: {e}")
    yield s
    s.close()


@pytest.fixture(scope="module")
def browser(stack):
    with sync_playwright() as p:
        try:
            b = p.chromium.launch()
        except Exception as e:  # noqa: BLE001
            testenv.missing(f"needs Playwright's Chromium: {str(e)[:100]}")
        yield b
        b.close()


VIOLATIONS = "window.__csp = []; document.addEventListener('securitypolicyviolation', e => window.__csp.push(e.violatedDirective + ' ' + e.blockedURI));"


def sign_in(browser, user, width=1400):
    context = browser.new_context(viewport={"width": width, "height": 900})
    context.add_init_script(VIOLATIONS)
    page = context.new_page()
    page.errors = []
    page.on("pageerror", lambda e: page.errors.append(str(e)))
    page.goto(CONSOLE_URL + "/login?next=/bi/models")
    page.fill("#lu", user)
    page.fill("#lp", PASSWORD)
    page.click("button[type=submit]")
    page.wait_for_url("**/bi/models")
    return page


def clean(page):
    assert page.evaluate("window.__csp") == [], "a policy violation"
    assert page.errors == [], page.errors


def fetch(page, method, path, body=None):
    return page.evaluate("""([m, p, b]) => fetch(p, {method: m, credentials: 'same-origin', headers: {'Content-Type': 'application/json', Accept: 'application/json'},
                              body: b === null ? undefined : JSON.stringify(b)}).then(r => r.json().then(j => ({status: r.status, body: j})))""", [method, path, body])


def test_a_pack_dataset_is_listed_read_only_and_certified_and_opens_with_its_facts(browser):
    """A model over pack datasets is written in Build › Tables & models now (the model designer is gone); its page and the reports on it are below."""
    page = sign_in(browser, "wes")
    # 1. the pack-generated datasets are listed, read-only and certified; one opens with its grain, keys, meanings and time mode
    expect(page.locator('[data-models-root][data-ready="yes"]')).to_have_count(1, timeout=30000)
    page.click('[data-pack-group="trading"] summary')                    # the packs' datasets are grouped by pack, collapsed
    card = page.locator('[data-layer-card="pack.trading.trade"]')
    expect(card).to_be_visible()
    expect(card).to_contain_text("certified")
    card.locator("h3 a").click()
    expect(page.locator('[data-layer-dataset][data-ready="yes"]')).to_have_count(1, timeout=20000)
    expect(page.locator('[data-fact="grain"]')).to_contain_text("One row per trade per business date")
    expect(page.locator('[data-fact="keys"]')).to_contain_text("id")
    expect(page.locator('[data-fact="time"]')).to_contain_text("snapshot")
    expect(page.locator('[data-column="DESK"]')).to_contain_text("desk →")
    expect(page.locator('[data-column="NOTIONAL"]')).to_contain_text("NOTIONAL")
    expect(page.locator("[data-yaml]")).to_contain_text("dataset: pack.trading.trade")
    clean(page)


def test_a_report_straight_from_a_dataset_reads_its_implicit_model_in_the_designer_and_the_viewer(browser):
    page = sign_in(browser, "wes")
    page.goto(CONSOLE_URL + "/bi/ds/pack.trading.trade")
    expect(page.locator('[data-layer-dataset][data-ready="yes"]')).to_have_count(1, timeout=20000)
    page.click("[data-use]")
    page.click("[data-ask-go]")
    page.wait_for_url("**/bi/design/**", timeout=20000)
    expect(page.locator('[data-model-header="implicit"]')).to_contain_text("Implicit model of Trade", timeout=30000)
    expect(page.locator("[data-make-model]")).to_be_visible()
    expect(page.locator('[data-field="desk.NAME"]')).to_be_visible()                  # the pack dimension came along, one hop
    page.drag_and_drop('[data-field="Sum of MTM"]', "[data-canvas-grid]", target_position={"x": 80, "y": 40})
    page.drag_and_drop('[data-field="desk.NAME"]', ".bi-dvis")
    expect(page.locator(".bi-dvis").first).to_contain_text("3 rows", timeout=15000)
    page.click("[data-save]")
    expect(page.locator(".bi-near").first).to_contain_text("Saved", timeout=15000)
    report = page.url.rsplit("/", 1)[-1]
    page.goto(CONSOLE_URL + "/bi/r/" + report)                                          # the viewer asks the same model query
    expect(page.locator(".bi-vis").first).to_be_visible(timeout=20000)
    expect(page.locator(".bi-vis canvas, .bi-vis svg").first).to_be_visible(timeout=15000)
    expect(page.locator(".bi-vis-error")).to_have_count(0)
    clean(page)
    page.context.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
