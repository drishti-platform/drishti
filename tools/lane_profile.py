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

"""The lane profile: the ONE configuration of the drill's shared test servers (docs/architecture/TEST_HARNESS.md section 3.32). Every query and view test runs on a server started from one of the profiles below; a test never adds
settings of its own (wb_live.lane_stack refuses them), so no settings key ever starts another server. The profiles differ only where a
setting cannot be asked per request:

- ``auth``: sign-in on, the drill's common server S1 (the browser lane: each pytest worker signed in as its own seeded user; the console's
  other tests and the tools tests: token clients as their worker's user). ``open`` (sign-in off) is retired (the drill design of 2026-12-01
  08:46): every client sends a token;
- ``in-tree``: as ``auth`` with sign-in off and the three risk routes in-tree (the Java side-by-sides, the Python *_ROUTE files: S2);
- ``var-all``: as ``auth`` with the VaR scenario window ``all`` (allow-listed: only a file whose subject is that window).

What the profile holds, in one place:

- ``env(work, lake)``: the server's environment. The cached shared demo lake (read only; tools/drillkit/lake_cache.py), demo off, offline,
  the lake's business today, the system baskets seeded, the VaR hot folder and the official results inside the server's own folder, sign-in on
  with one token secret, compute on, Studio save and file binding with their folders inside the server's own folder, the data inbox on
  over a folder of its own, the Markets lens beside the default four, Arrow Flight on a free port with a throw-away TLS PKI (when the
  test Python has ``cryptography``).
- ``args(work)``: the server's command-line settings (anyone may sign in with a token: registered-users-only off; the BI refresh tick 2 s; the
  BI query store inside the server's folder).
- ``prepare(work)``: the server's own config folders: ``config/tables`` is a copy of the committed one and ``config/rupaka`` starts empty (a test adds its own
  named items there; the folder is watched), with the read-only test fixtures beside the shipped content: the connectors ``test-trades`` (60
  trades x 2 days under the tests' lower-case names, kind trade) and ``test-valuations`` (the same trades as valuations, kind
  trade-valuation), and the model ``test-trades-basic`` and report ``test-trades-overview`` (tools/lanefixture: the lane's own, over
  ``test-valuations``). The fixture kind ``trade`` (pack ``test-trades``) is the one kind a lane test reads that no stock pack holds: a
  record with a masked non-key field (TRADER_ID) and a quantity, on two more days (PIN_DAYS); ``prepare`` writes the pack and a route
  for it (config/bindings.yaml: trade reads ``test-trades-pin``, the same 60 trades on the two PIN_DAYS; ``test-trades`` keeps the October days). Every other kind reads the shared lake.
- ``ROLES`` and ``USERS``: the cast, seeded once when a sign-in server starts (wb_live): the BI people of the BI tests and one user per
  lane and worker, ``t-<lane>-<n>`` (an administrator, as the one desk user of sign-in off was), as whom a worker's browsers and API calls
  are signed in (the lane: DRILL_LANE, ``browser`` outside a drill).

The lake is ``tools/drillkit/lake_cache.demo_lake("", AS_OF, EXTRA)``, the one every VaR browser file already shares."""
from __future__ import annotations

import json
import os
import re
import shutil
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]

#: the profiles a lane may start; nothing else starts a lane server
PROFILES = ("auth", "in-tree", "var-all")
#: the profiles with sign-in on (the cast is seeded on them, each worker signs in)
SIGN_IN = {"auth", "var-all"}
#: the lanes whose workers get a user of their own on the sign-in servers
LANES = ("browser", "other", "tools-a", "tools-b", "java-it", "java-core")
#: the shared lake's last business date and build options (as var_stack.SHARED_AS_OF / SHARED_EXTRA)
#: an application whose test data ends on another day names it with APP_TEST_LANE_AS_OF (a name the console conftest's scrub of DRISHTI_* leaves alone; for example 2026-09-30); unset, the framework's day
AS_OF = os.environ.get("APP_TEST_LANE_AS_OF") or "2026-11-06"
EXTRA = ("--exposure", "committed")
#: one token secret for the lane's server and console (the console mints the tokens; the tests mint theirs with it)
TOKEN_SECRET = "browser-test-token-secret-0123456789abcdef"
SESSION_SECRET = "s" * 40
#: the password of every seeded user
PASSWORD = "long-enough-pass-1"
#: the common server's heap (replan section (a) / revision 5: 8 GB to start, lowered from the measured heap after collection)
HEAP = os.environ.get("DRILL_TEST_SERVER_HEAP") or os.environ.get("DRISHTI_LANE_HEAP", "8g")
#: the ceiling of the connectors' search indexes together (Admin -> Caches: each connector's size, ``stats.searchIndexBytes``), in MB, on the
#: committed-lake lane server: i9b D1 (the connectors' one search rule; an entry keeps no subtitle or lower-cased text). Measured 18.3 MB (2026-12-01), ceiling = +20%; before about 153 MB
SEARCH_INDEX_CEILING_MB = 22
#: how many pytest workers a lane may have: one desk user each
WORKERS = 12

#: role -> its definition (one definition per name for the whole lane)
ROLES = {
    "risk": {"kinds": ["*"], "raw": True, "bi": ["bi"]},
    "bi-writer": {"kinds": ["*"], "raw": True, "bi": ["bi", "bi-author"]},
    "bi-analyst": {"kinds": ["*"], "raw": False, "bi": ["bi"]},      # "analyst" is a built-in role of the default distribution
    # a reader without the raw power (masked columns stay masked)
    "risk-reader": {"kinds": ["*"], "raw": False, "bi": ["bi"]},
    "desk-head": {"kinds": ["*"], "raw": True, "bi": ["bi"]},
    "bi-none": {"kinds": ["*"], "raw": False, "bi": []},
    "bi-reader": {"kinds": ["*"], "raw": True, "bi": ["bi"]},
    "bi-reviewer": {"kinds": ["*"], "raw": True, "approve": True, "bi": ["bi", "bi-author"]},
    "bi-steward": {"kinds": ["*"], "raw": True, "bi": ["bi", "bi-steward"]},
    "bi-stew": {"kinds": ["*"], "bi": ["bi", "bi-steward"]},
    "operations": {"kinds": ["*"], "raw": False, "bi": []},          # the Home's restricted person: opens the operations Home, sees masked columns masked
}
#: the packs the cast sees; an application whose modules own more packs (the ``trading`` and risk packs) names them, comma-separated,
#: with APP_TEST_LANE_PACKS (as APP_TEST_LANE_AS_OF names its day), else every model of the application reads no rows
PACKS = ["core", "market_data"] + [p.strip() for p in (os.environ.get("APP_TEST_LANE_PACKS") or "").split(",") if p.strip() and p.strip() not in ("core", "market_data")]
#: user -> (roles, desk); the desk users are added by :func:`users`
CAST = {
    "wes": (["bi-writer"], ""), "rita": (["risk"], ""), "hana": (["desk-head"], "DESK-FX"), "ann": (["bi-analyst"], ""), "nobi": (["bi-none"], ""),
    "bob": (["bi-reviewer"], ""), "cat": (["bi-reader"], ""), "sue": (["bi-steward"], ""), "rex": (["risk", "bi-writer"], ""),
    "stew": (["bi-stew"], ""), "ada": (["admin"], ""), "root": (["admin"], ""), "rik": (["operations"], ""),
    "ana": (["risk-reader"], ""),
}



def lane() -> str:
    """This process's lane (DRILL_LANE; ``browser`` outside a drill)."""
    name = os.environ.get("DRILL_LANE") or "browser"
    return name if name in LANES else "browser"


def desk_user(worker: str | None = None, lane_name: str | None = None) -> str:
    """The user of a lane's worker on the sign-in servers (``gw3`` of the browser lane -> ``t-browser-3``; no worker -> ``...-0``)."""
    w = worker if worker is not None else (os.environ.get("PYTEST_XDIST_WORKER") or "gw0")
    n = w[2:] if w.startswith("gw") and w[2:].isdigit() else "0"
    return f"t-{lane_name or lane()}-{n}"


def users() -> dict[str, tuple[list[str], str]]:
    """Every seeded user: the cast and one desk user per worker (an administrator)."""
    return {**CAST, **{cast_user(u, f"gw{n}"): v for u, v in CAST.items() for n in range(1, WORKERS)},
            **{desk_user(f"gw{n}", ln): (["admin"], "") for ln in LANES for n in range(WORKERS)}}


def cast_user(name: str, worker: str | None = None) -> str:
    """The cast member ``name`` as this worker's own copy (same roles and desk): gw0 is the member itself, ``gw3`` is ``rita-w3``. Two workers signed in as
    one user on the one shared server cancel each other's runs of a page (a run supersedes the same owner's earlier run of the same visual, DRS-9083), so a
    test that draws report pages signs in as its worker's copy."""
    w = worker if worker is not None else (os.environ.get("PYTEST_XDIST_WORKER") or "gw0")
    n = w[2:] if w.startswith("gw") and w[2:].isdigit() else "0"
    return name if n == "0" else f"{name}-w{n}"


def _cast_base(name: str) -> str | None:
    """The cast member a name is (itself, or a worker's copy ``rita-w3``); None for any other user."""
    base = re.sub(r"-w\d+$", "", name)
    return base if base in CAST else None


#: the display name of every worker's desk user: the one desk user of sign-in off was "Ash", so the top bar the visual snapshots' goldens
#: hold (its account chip) is the same whichever worker draws it
DESK_NAME = "Ash"


def user_body(name: str, roles: list[str], desk: str) -> dict:
    """A seeded user: the BI people see the BI packs (PACKS); a worker's desk user, an administrator as the one desk user of sign-in off was,
    is given no pack list, so it sees the server's default packs (every pack that is on: a desk user opens every page, the world's too)."""
    body = {"username": name, "displayName": _cast_base(name).capitalize() if _cast_base(name) else DESK_NAME, "email": f"{name}@desk.test", "desk": desk,
            "roles": roles, "password": PASSWORD, "mustChangePassword": False}
    if _cast_base(name):
        body["packs"] = PACKS
    return body


# ---- the test fixtures' data: 60 trades on each of two business days ------------------------------------------------------------------

DESKS = ["DESK-FX", "DESK-FI", "DESK-EQD"]
BOOKS = ["BOOK-FX-1", "BOOK-FI-1", "BOOK-EQ-1"]
#: the two business days of the shared lake the fixture trades also hold (a test pins a view to a past date of the lake)
def _pin_days(as_of: str) -> tuple[str, str]:
    """The lake's last business day and the one before it (a weekend is skipped)."""
    import datetime
    d = datetime.date.fromisoformat(as_of)
    p = d - datetime.timedelta(days=1)
    while p.weekday() > 4:
        p -= datetime.timedelta(days=1)
    return p.isoformat(), as_of


PIN_DAYS = _pin_days(AS_OF)
#: the fixture trades' own two business days; a lane whose business date is earlier holds them on its last two days (a day in the future is refused, DRS-4003)
DAYS = ("2026-10-07", "2026-10-08") if AS_OF >= "2026-10-08" else PIN_DAYS
ROWS = 60
#: the trader names of the fixture trades (TRADER_ID is masked for a reader without the raw power)
TRADERS = ["FROSSI", "KUMAR", "NG"]


def trade(day: str, i: int) -> dict:
    """Trade ``i`` of ``day`` under the tests' own lower-case names (connector test-trades)."""
    n = 1000 + i
    tid = f"BBG-{day.replace('-', '')[4:]}{i:03d}"
    return {"id": tid, "tradeId": tid, "desk": DESKS[i % 3], "book": BOOKS[i % 3], "productType": ["FX_FORWARD", "GOVT_BOND", "EQ_OPTION"][i % 3],
            "currency": ["USD", "EUR", "GBP"][i % 3], "status": "Live", "notional": 1_000_000.0 * (1 + i % 7), "mtm": ((i % 9) - 4) * 25_000,
            "pnl1d": ((i % 5) - 2) * 4_000, "tradeDate": day, "n": n,
            "TRADER_ID": f"TRDR-{TRADERS[i % 3]}-{i:03d}", "QUANTITY": 100 * (1 + i % 11)}


def pin_trade(day: str, i: int) -> dict:
    """Trade ``i`` of ``day`` with its ``lines`` (connector test-trades-pin: the collab files): four records under the trade, so a view of it,
    inferred without a Sutra, holds a table whose ``status`` column repeats (test_share_view_state_browser.py filters that column)."""
    return {**trade(day, i), "lines": [{"line": n, "status": ["Open", "Closed"][n % 2], "amount": 1_000.0 * (n + 1 + i % 5)} for n in range(4)]}


def valuation(t: dict) -> dict:
    """A trade as a valuation (kind trade-valuation, UPPER_SNAKE names; connector test-valuations)."""
    return {"id": "TVAL-" + t["tradeId"], "VALUATION_ID": "TVAL-" + t["tradeId"], "TRADE_ID": t["tradeId"], "SOURCE_SYSTEM": "ENDUR", "DESK": t["desk"],
            "PORTFOLIO": t["book"], "PRODUCT_TYPE": t["productType"], "CURRENCY": t["currency"], "TRADE_STATUS": t["status"], "NOTIONAL": t["notional"],
            "MTM": t["mtm"], "PNL_1D": t["pnl1d"], "TRADE_DATE": t["tradeDate"]}


def write_lake(root: Path, days=DAYS, rows=ROWS, trade_days=PIN_DAYS) -> None:
    """``root/risk`` the valuations, ``root/trade`` the trades (JSON lines, one folder a business day); ``root/pin/<day>`` the SAME trades
    (those of ``trade_days[0]``: same ids, same tradeDate, with their lines: :func:`pin_trade`) on every day of ``trade_days`` (the connector test-trades-pin: the collab files)."""
    for day in days:
        for sub, name, row in (("risk", "trade-valuation.jsonl", valuation), ("trade", "trade.jsonl", lambda t: t)):
            folder = root / sub / day
            folder.mkdir(parents=True, exist_ok=True)
            with open(folder / name, "w", encoding="utf-8") as f:
                for i in range(rows):
                    f.write(json.dumps(row(trade(day, i))) + "\n")
    for day in trade_days:
        folder = root / "pin" / day
        folder.mkdir(parents=True, exist_ok=True)
        with open(folder / "trade.jsonl", "w", encoding="utf-8") as f:
            for i in range(rows):
                f.write(json.dumps(pin_trade(trade_days[0], i)) + "\n")


VALUATION_CONNECTOR = """plugin: file
kinds: [trade-valuation]
settings:
  root: {root}
  rescan-seconds: 3600
  layout:
    trade-valuation:
      columns: [VALUATION_ID, TRADE_ID, SOURCE_SYSTEM, DESK, PORTFOLIO, PRODUCT_TYPE, CURRENCY, TRADE_STATUS, NOTIONAL, MTM, PNL_1D, TRADE_DATE]
"""

TRADE_CONNECTOR = """plugin: file
kinds: [trade]
settings:
  root: {root}
  rescan-seconds: 3600
  layout:
    trade:
      columns: [tradeId, desk, book, productType, currency, status, notional, mtm, pnl1d, tradeDate, TRADER_ID, QUANTITY]
"""

#: the fixtures' names (a test opens these, never the shipped ones, when it checks figures of its own)
FIXTURE_MODEL = "test-trades-basic"
FIXTURE_TABLE = "bi.test_trades_basic_trade"
FIXTURE_REPORT = "test-trades-overview"


#: the fixtures' own model, table and report (read-only test content, never shipped)
FIXTURE_DIR = ROOT / "tools" / "lanefixture"


def fixture_content(config: Path, report: bool = True) -> None:
    """The model, its table and (unless ``report`` is false) the report over test-valuations (tools/lanefixture: the lane's own, never shipped) in ``config`` (a server's config folder)."""
    files = [(f"tables/bi/{FIXTURE_TABLE.split('.')[1]}.table.yaml", f"{FIXTURE_TABLE.split('.')[1]}.table.yaml"),
             (f"tables/bi/{FIXTURE_MODEL}.model.yaml", f"{FIXTURE_MODEL}.model.yaml")]
    if report:
        files.append((f"rupaka/reports/{FIXTURE_REPORT}.report.yaml", f"{FIXTURE_REPORT}.report.yaml"))
    for rel, name in files:
        (config / rel).parent.mkdir(parents=True, exist_ok=True)
        (config / rel).write_bytes((FIXTURE_DIR / name).read_bytes())


#: the pack of the fixture connectors' kinds (``trade``, ``trade-valuation``): a stack that announces a load of them (the alerts' stack) enables it beside the stock packs
FIXTURE_PACK = "test-trades"


def fixture_pack(config: Path) -> None:
    """Writes the fixture pack into ``config/packs`` (the site's packs folder): its two kinds, nothing else."""
    folder = config / "packs" / FIXTURE_PACK
    folder.mkdir(parents=True, exist_ok=True)
    (folder / "pack.yaml").write_text(f"pack: {FIXTURE_PACK}\nversion: 1.0.0\ntitle: Test trades\n"
                                      "description: The kinds of the lane fixture's connectors (60 trades and their valuations on two days).\n"
                                      "kinds: [trade, trade-valuation]\n", encoding="utf-8")
    samples = folder / "samples"                     # the kind's fields as a pack's sample documents (a Transform lists a kind that has fields)
    samples.mkdir(exist_ok=True)
    (samples / "trade.jsonl").write_text("".join(json.dumps(trade(DAYS[0], i)) + "\n" for i in range(2)), encoding="utf-8")


def fixture_route(config: Path) -> None:
    """``config/bindings.yaml``: the fixture kind ``trade`` reads the connector ``test-trades-pin`` (a site's own file, written once; an existing one is kept)."""
    f = config / "bindings.yaml"
    if not f.exists():
        f.write_text("format: 1\nbindings:\n  trade: { read: [test-trades-pin] }\n", encoding="utf-8")


#: the shared lake's lakes of their own beside its ``delta/`` (config/lakes: ${drishti.data.dir}/delta/<name>)
OWN_LAKES = ("worldlake", "newslake")


def lake_parts(work: Path, lake: Path) -> None:
    """The shared lake as the server reads it: the connector files its build wrote (every pack's store over ``lake``: the funds, the
    companies, the world's, the news...) in ``config/connectors``, each pointed at the lake where it is now, and the lakes of
    their own (OWN_LAKES) linked where config/lakes looks for them, in the server's data folder. The cache is never written."""
    folder = Path(lake).parent
    connectors = work / "config" / "connectors"
    connectors.mkdir(parents=True, exist_ok=True)
    for f in sorted((folder / "connectors").glob("*.yaml")):
        (connectors / f.name).write_bytes(f.read_bytes())
    if str(ROOT / "tools" / "drillkit") not in sys.path:
        sys.path.insert(0, str(ROOT / "tools" / "drillkit"))
    import lake_cache
    lake_cache.point_connectors(connectors, Path(lake))
    for name in OWN_LAKES:
        if (folder / name).is_dir():
            (work / "data" / "delta").mkdir(parents=True, exist_ok=True)
            (work / "data" / "delta" / name).symlink_to(folder / name, target_is_directory=True)


def prepare(work: Path, lake: Path | None = None) -> None:
    """The profile's part of the server's folder (called after the committed config parts are linked in, before the server starts):
    ``config/rupaka`` and ``config/tables`` as copies with the fixtures, the fixture lake and its connectors in ``config/connectors``, and
    with ``lake`` (the shared lake's ``delta/``) its connectors and its own lakes (:func:`lake_parts`)."""
    config = work / "config"
    (config / "rupaka").mkdir(parents=True, exist_ok=True)     # the site's own BI files: nothing ships in a site folder (a module ships its own)
    dst = config / "tables"
    if dst.is_symlink():
        dst.unlink()
    if not dst.exists():
        shutil.copytree(ROOT / "config" / "tables", dst, symlinks=False)
    fixture_content(config)
    fixture = work / "test-lake"                               # the fixture lake (never the ``lake`` parameter: the shared lake)
    write_lake(fixture)
    connectors = config / "connectors"
    connectors.mkdir(parents=True, exist_ok=True)
    (connectors / "test-valuations.yaml").write_text(VALUATION_CONNECTOR.format(root=fixture / "risk"), encoding="utf-8")
    (connectors / "test-trades.yaml").write_text(TRADE_CONNECTOR.format(root=fixture / "trade"), encoding="utf-8")
    (connectors / "test-trades-pin.yaml").write_text(TRADE_CONNECTOR.format(root=fixture / "pin"), encoding="utf-8")
    if not os.environ.get("APP_TEST_LANE_OWN_TRADES"):          # an application whose modules own the ``trade`` kind  names it: its trades are the lake's, never the fixture's
        fixture_pack(config)                                   # the pack of the fixture kinds, and the route of ``trade``
        fixture_route(config)
    if _tls_possible():
        flight_tls(work)
    if lake is not None:
        lake_parts(work, lake)


def _tls_possible() -> bool:
    try:
        import cryptography  # noqa: F401
        return True
    except ImportError:
        return False


def flight_tls(work: Path) -> None:
    """A throw-away PKI for the server's Arrow Flight service (a CA, a certificate for localhost and 127.0.0.1, its key) in
    ``work/flight-tls``: the Data out page shows the service with TLS (test_data_out_browser.py), as a site runs it."""
    import datetime
    import ipaddress

    from cryptography import x509
    from cryptography.hazmat.primitives import hashes, serialization
    from cryptography.hazmat.primitives.asymmetric import ec
    from cryptography.x509.oid import NameOID

    folder = work / "flight-tls"
    folder.mkdir(parents=True, exist_ok=True)
    now = datetime.datetime.now(datetime.timezone.utc)
    ca_key, key = ec.generate_private_key(ec.SECP256R1()), ec.generate_private_key(ec.SECP256R1())
    ca_name = x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, "drishti-test-ca")])
    ca = (x509.CertificateBuilder().subject_name(ca_name).issuer_name(ca_name).public_key(ca_key.public_key())
          .serial_number(x509.random_serial_number()).not_valid_before(now - datetime.timedelta(days=1))
          .not_valid_after(now + datetime.timedelta(days=2)).add_extension(x509.BasicConstraints(ca=True, path_length=None), critical=True)
          .sign(ca_key, hashes.SHA256()))
    cert = (x509.CertificateBuilder().subject_name(x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, "localhost")])).issuer_name(ca_name)
            .public_key(key.public_key()).serial_number(x509.random_serial_number()).not_valid_before(now - datetime.timedelta(days=1))
            .not_valid_after(now + datetime.timedelta(days=2))
            .add_extension(x509.SubjectAlternativeName([x509.DNSName("localhost"), x509.IPAddress(ipaddress.ip_address("127.0.0.1"))]), critical=False)
            .sign(ca_key, hashes.SHA256()))
    (folder / "ca.pem").write_bytes(ca.public_bytes(serialization.Encoding.PEM))
    (folder / "server.pem").write_bytes(cert.public_bytes(serialization.Encoding.PEM))
    (folder / "server.key").write_bytes(key.private_bytes(serialization.Encoding.PEM, serialization.PrivateFormat.PKCS8, serialization.NoEncryption()))


def store_lakes(lake: Path) -> dict[str, str]:
    """The settings with which a server reads a stack's lake on another store (tools/drillkit/store_stack.py): the lake files the lake was
    built with. Without them it reads config/lakes (Delta) and answers no row of that lake. A Delta lake has none: empty."""
    lakes = Path(lake).parent / "lakes"
    if not (lakes / "demo.yaml").is_file():
        return {}
    # a database lake's password: its variable, passed on as it is (never printed)
    return {"LAKE_LAKES_DIR": str(lakes), **{v: os.environ[v] for v in ("LAKE_PG_PASSWORD", "LAKE_AS_PASSWORD") if os.environ.get(v)}}


def env(profile: str, work: Path, lake: Path, python: str = sys.executable) -> dict[str, str]:
    """The server's environment for ``profile`` (its folder ``work``, the shared lake's ``delta/`` folder ``lake``)."""
    if profile not in PROFILES:
        raise ValueError(f"no lane profile {profile!r}: one of {PROFILES}")
    data = work / "data"
    out = {
        # the one lake, read only; the server's own results inside its folder
        "DRISHTI_DELTA_ROOT": str(lake), "DRISHTI_DEMO_ENABLED": "false", "DRISHTI_OFFLINE": "true", "DRISHTI_BUSINESS_TODAY": AS_OF,
        "DRISHTI_HOT_DIR": str(data / "hot"), "DRISHTI_VAR_OFFICIAL_ROOT": str(data / "var" / "official"),
        "LAKE_VAR_OFFICIAL_ROOT": str(data / "var" / "official"), "DRISHTI_CCR_EXPOSURE_OFFICIAL_ROOT": str(data / "ccr" / "official"),
        "LAKE_CCR_OFFICIAL_ROOT": str(data / "ccr" / "official"),
        # the engine's deadline is the load's, not a test's
        "DRISHTI_MARKET_RISK_REQUEST_SECONDS": "300",
        # sign-in (auth, var-all): one token secret; each worker signs in as its own user
        "DRISHTI_SECURITY_ENABLED": "true" if profile in SIGN_IN else "false", "DRISHTI_TOKEN_SECRET": TOKEN_SECRET,
        # Python on the server's compute pool (BI Python items, measures), in the test's interpreter
        "DRISHTI_COMPUTE_ENABLED": "true", "DRISHTI_PYTHON": os.environ.get("DRISHTI_PYTHON") or python,
        "DRISHTI_COMPUTE_FILE": str(ROOT / "config" / "compute" / "compute.yaml"),
        # Studio saving and development file binding, their folders inside the server's own
        "DRISHTI_STUDIO_SAVE": "true", "DRISHTI_BUILDER_FILE_BINDING": "true", "DRISHTI_SUTRAS": str(work / "sutras"),
        "DRISHTI_BUILDER_DEV_DIR": str(work / "dev-sutras"),
        "DRISHTI_ITEMS_DIR": str(work / "config" / "rupaka"), "DRISHTI_OVERRIDES_DIR": str(work / "overrides"),
        # the page walk's and the snapshots' set-up (the pristine phase): the data inbox on over an empty folder of the server's own (Admin ->
        # Data loads -> Inbox and Upload are its pages; nothing is dropped there), the Markets lens beside the four default ones
        "DRISHTI_DATALOAD_ENABLED": "true", "DRISHTI_DATALOAD_DIR": str(work / "dataload"),
        "DRISHTI_LENSES": "world,market,markets",
        # a share may carry a picture of the view (the share dialog's Include a picture: test_share_picture_browser.py)
        "DRISHTI_COLLAB_SNAPSHOTS_ENABLED": "true",
    }
    out.update(store_lakes(lake))
    if _tls_possible():                              # Arrow Flight on (a free port) with TLS (prepare writes the PKI): the Data out page's service
        out.update({"DRISHTI_FLIGHT_ENABLED": "true", "DRISHTI_FLIGHT_PORT": "0", "DRISHTI_FLIGHT_TLS_CERT": str(work / "flight-tls" / "server.pem"),
                    "DRISHTI_FLIGHT_TLS_KEY": str(work / "flight-tls" / "server.key")})
    if BASKETS_ENV:                                  # the application's own seed of the system baskets (none in the framework alone)
        out[BASKETS_ENV] = "true"
    if profile == "var-all":
        if not WINDOW_ENV:
            raise ValueError("the profile var-all needs the application whose VaR window it sets: DRISHTI_LANE_MODULE=<module id>")
        out[WINDOW_ENV] = "all"
    if profile == "in-tree":                         # the three risk route switches (var_stack.var_server's route="in-tree")
        out.update({k: "in-tree" for k in ("DRISHTI_VAR_ROUTE", "DRISHTI_VAR_CONSUMERS_ROUTE", "DRISHTI_EXPOSURE_ROUTE")})
    return out


def args(work: Path) -> list[str]:
    """The server's command-line settings."""
    return ["--drishti.security.registered-users-only=false", "--drishti.analytics.refresh.tick=2s", f"--drishti.analytics.query.store-dir={work / 'data' / 'bi-store'}"]


#: the module of the application whose lane servers the ``var-all`` profile starts, named by ``DRISHTI_LANE_MODULE`` (an application's own drill sets it:
#: the framework alone names none) and the module key of its VaR scenario window and its system baskets seed; the
#: name is the module's own setting (a module's manifest names it), built here so no framework variable index lists an application's key
LANE_MODULE = os.environ.get("DRISHTI_LANE_MODULE", "").strip().lower()
WINDOW_ENV = f"DRISHTI_MODULE_{LANE_MODULE.upper()}_VAR_WINDOW" if LANE_MODULE else ""
BASKETS_ENV = f"DRISHTI_MODULE_{LANE_MODULE.upper()}_VAR_SYSTEM_BASKETS_SEED" if LANE_MODULE else ""

#: the settings a not-yet-converted file may still pass to wb_live._stack(shared=True) and land on the common server: each is the
#: profile's own value (var_stack.var_server's); anything else is refused
SAME_AS_PROFILE = {"DRISHTI_DELTA_ROOT", "DRISHTI_DEMO_ENABLED", "DRISHTI_OFFLINE", BASKETS_ENV, "DRISHTI_BUSINESS_TODAY",
                   "DRISHTI_HOT_DIR", "DRISHTI_VAR_OFFICIAL_ROOT", "DRISHTI_CCR_EXPOSURE_OFFICIAL_ROOT", "LAKE_VAR_OFFICIAL_ROOT",
                   "LAKE_CCR_OFFICIAL_ROOT", "DRISHTI_SECURITY_ENABLED", "DRISHTI_TOKEN_SECRET", "LAKE_LAKES_DIR", "LAKE_PG_PASSWORD", "LAKE_AS_PASSWORD"} - {""}


def profile_of(extra_env: dict) -> str | None:
    """The profile a shared browser request's settings name: ``var-all`` for the VaR window ``all``, ``auth`` when every other setting is the
    profile's own; None when a setting is not the profile's (the file needs a server of its own)."""
    rest = {k: v for k, v in extra_env.items() if not (WINDOW_ENV and k == WINDOW_ENV)}
    if any(k not in SAME_AS_PROFILE for k in rest):
        return None
    window = extra_env.get(WINDOW_ENV) if WINDOW_ENV else None
    if window in (None, "250"):
        return "auth"
    return "var-all" if window == "all" else None
