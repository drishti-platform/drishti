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

"""The browser files' lake and VaR stack (docs/architecture/TEST_HARNESS.md, "The shared test lake"): every browser test reads ONE lake, the
full demo lake of the saved test data (every dataset, ending SHARED_AS_OF, the committed exposure run), built once per hash of the test
data, generators and loaders by the parallel Java loader (tools/drillkit/lake_cache.py) and reused across runs and drills. It is read
only: no test builds a lake of its own, takes a subset of it or copies it; a server over it writes to its own folders (own_folders). A
test that has to write to a lake does it under its own tmp or cache folder (Banking's trade_grain_stack.py is the example). A real server over it per file (wb_live's pool), the demo connector off.

"""
from __future__ import annotations

import datetime
import sys
from pathlib import Path

import pytest

import testenv  # noqa: E402 - the drill-aware skip (tools/testenv.py)

ROOT = Path(__file__).resolve().parents[2]
RISK = ("scenario-pv", "fx-scenario", "scenario-set")   # the system baskets are no data: seeded (DRISHTI_MODULE_BANKING_VAR_SYSTEM_BASKETS_SEED)


#: the trades every VaR browser file's lake holds, so one lake is built per run and shared by all of them
VAR_TRADES = ("trades/murex", "trades/endur")


#: the heap of a VaR file's server: both trade sets' P&L vectors, the official capture of the newest date it runs at start (every node,
#: written to its lake) and a page's bank-wide by-trade contributions at once pass 768 MB (heap at 95-99 % after collections, then
#: OutOfMemoryError: requests time out and the console's pages hang, as test_arrow_browser and test_var_explorer_browser saw)
VAR_HEAP = "1536m"


def var_data(*more: str, limits: bool = True) -> str:
    """The VaR datasets a file reads (the market-risk VaR tables, the limits when ``limits``, then ``more``): a statement of what it needs;
    the shared lake holds them all."""
    return ",".join([f"market-risk/{k}" for k in RISK + (("var-limit",) if limits else ())] + ["core/desk", "core/book", "core/legal-entity"] + list(more))


def last_weekday() -> str:
    """Today, or the Friday before on a weekend (yyyy-MM-dd)."""
    d = datetime.date.today()
    while d.weekday() >= 5:
        d -= datetime.timedelta(days=1)
    return d.isoformat()


#: the shared lake's last business date (fixed, so the visual snapshots and the walk's pages are the same every day) and its options
import lane_profile  # noqa: E402 - tools/: the lane profile holds the one definition
SHARED_AS_OF = lane_profile.AS_OF
SHARED_EXTRA = lane_profile.EXTRA

#: what every server over the shared lake is started with: its "today" is the lake's last date (drishti.business-date.today), so a live
#: read is for a date the lake holds on every day the tests run. With the clock's today, a snapshot read looks back at most its
#: connector's lookback-days (10) for the newest date, and eleven days after SHARED_AS_OF every live read found nothing (drill of 2026-11-17)
SHARED_TODAY = {"DRISHTI_BUSINESS_TODAY": SHARED_AS_OF}



def _lake_cache():
    if str(ROOT / "tools" / "drillkit") not in sys.path:
        sys.path.insert(0, str(ROOT / "tools" / "drillkit"))
    import lake_cache   # TEST_HARNESS.md, "The cached demo lake"
    return lake_cache


def shared_cache_folder() -> Path:
    """The shared lake's folder in the lake cache (built under the cache's lock when missing; a lookup takes milliseconds when it is there).
    RuntimeError when it cannot be built. For a file without pytest's tmp_path_factory; the others ask :func:`shared_folder`."""
    return _lake_cache().demo_lake("", SHARED_AS_OF, SHARED_EXTRA)


def shared_folder(tmp_path_factory) -> Path:
    """The shared lake's cache folder (``delta/`` the lake, ``connectors/`` the connector files the build wrote beside it): looked up once per
    run by the first worker that asks; skips when it cannot be built."""
    import browser_harness

    def make():
        try:
            return {"folder": str(shared_cache_folder()), "error": None}
        except RuntimeError as e:
            return {"folder": "", "error": "could not build the shared demo lake: " + str(e)}

    got = browser_harness.shared_once(browser_harness.run_dir(tmp_path_factory), "shared-lake", make)
    if got["error"]:
        testenv.missing(got["error"])
    return Path(got["folder"])


def shared_connectors(folder: Path, dest: Path) -> Path:
    """The connector files of the shared lake's cache folder ``folder`` (:func:`shared_folder`) written to ``dest`` (a server's own
    connectors folder; the cache is never written), each reading the shared lake where it is now (lake_cache.point_connectors: a lake
    cached before that fix names the folder it was built in)."""
    dest.mkdir(parents=True, exist_ok=True)
    for f in sorted((folder / "connectors").glob("*.yaml")):
        (dest / f.name).write_bytes(f.read_bytes())
    _lake_cache().point_connectors(dest, folder / "delta")
    return dest


def shared_lake(tmp_path_factory, needs: str = "market/ir-curve") -> Path:
    """The ONE shared lake (``delta/``), read only; fails when it lacks ``needs`` (a table folder a file reads)."""
    lake = shared_folder(tmp_path_factory) / "delta"
    assert lake_holds(lake, needs), f"the shared lake {lake} has no {needs}"
    return lake


def lake_holds(lake: Path, table: str) -> bool:
    """Whether the lake holds ``table`` (``domain/kind``): a folder of the lake; a postgres or aerospike lake writes no folder, its tables are named in
    the lake file it was built with (tools/lake/storelakes.py; tools/drillkit/store_stack.py compares their rows with the Delta run)."""
    lake_file = lake.parent / "lakes" / "demo.yaml"
    if lake_file.is_file():
        if str(ROOT / "tools" / "lake") not in sys.path:
            sys.path.insert(0, str(ROOT / "tools" / "lake"))
        import storelakes
        import yaml
        doc = yaml.safe_load(lake_file.read_text(encoding="utf-8")) or {}
        if doc.get("format") in storelakes.DATABASES:
            return table.replace("/", ".") in (doc.get("tables") or {})
    return (lake / table).is_dir()


def own_folders(tmp_path_factory, shared: bool = False) -> dict[str, str]:
    """The settings that keep a server's writes off its (cached, read-only) lake: its hot folder and the roots it publishes the official
    VaR and exposure results to. ``shared``: inside the server's scratch folder (the same settings for every file that shares it)."""
    if shared:
        return {"DRISHTI_HOT_DIR": "data/hot", "DRISHTI_VAR_OFFICIAL_ROOT": "data/var/official", "DRISHTI_CCR_EXPOSURE_OFFICIAL_ROOT": "data/ccr/official",
                "LAKE_VAR_OFFICIAL_ROOT": "data/var/official", "LAKE_CCR_OFFICIAL_ROOT": "data/ccr/official"}
    var_root, ccr_root = str(tmp_path_factory.mktemp("var-official")), str(tmp_path_factory.mktemp("ccr-official"))
    # the publisher (DRISHTI_*) and the readers (LAKE_*: var-results, exposure-results, the engine's var-history) are two settings: both set
    return {"DRISHTI_HOT_DIR": str(tmp_path_factory.mktemp("hot")), "DRISHTI_VAR_OFFICIAL_ROOT": var_root, "LAKE_VAR_OFFICIAL_ROOT": var_root,
            "DRISHTI_CCR_EXPOSURE_OFFICIAL_ROOT": ccr_root, "LAKE_CCR_OFFICIAL_ROOT": ccr_root}


def var_server(tmp_path_factory, lake: Path, shared: bool = False, auth: bool = False, heap: str = VAR_HEAP, route: str | None = None, own: bool = False,
               **env: str):
    """A real server and console over ``lake`` (the shared lake: its today is the lake's last date, :data:`SHARED_TODAY`), its VaR engine
    ready; ``env``: more DRISHTI_* settings. Its hot folder and the roots
    it publishes the official VaR and exposure results to (``<root>/risk-results``, VAR_GUIDE section 19, EXPOSURE_GUIDE section 20; the
    exposure root defaults to the lake's own) are its own: the lake is read, never written.

    ``auth``: sign-in on (the development administrator: drishti-dev-admin / drishti-dev-admin123).

    ``route``: ``"engine"`` or ``"in-tree"``: the three risk route switches (var, var consumers, exposure) set to it (i9a, T13); None leaves
    the shipped defaults (every risk route on the engine: the engine JARs must be in lib/engines). A switch named in ``env`` wins.

    ``shared``: the file only reads (TEST_HARNESS.md, "Shared read-only servers"): the next file on this worker asking for the same lake
    and settings gets this server without a start. Its own folders are then inside the server's scratch folder (relative to it), so the
    settings are the same for every file that asks, and the pool's guard fails a file that writes there.

    ``own``: a server of its own started at once, never the lane's or the pool's (the caller, wb_live.own_group_stack, keeps it for its
    group's files and holds the own-server slot)."""
    from wb_live import _stack

    folders = own_folders(tmp_path_factory, shared)
    if route is not None:
        env = {"DRISHTI_VAR_ROUTE": route, "DRISHTI_VAR_CONSUMERS_ROUTE": route, "DRISHTI_EXPOSURE_ROUTE": route, **env}

    def ready(st):   # once per start: the lake's connector answers, and what the server does by itself at start is done (_start_captures_done)
        lake_ready(st.server)
        _start_captures_done(st.server)

    # the application's own seed of the system baskets (lane_profile.BASKETS_ENV, as the lane's servers get it): the demo switch is off here, and the seed
    # follows it unless named, so a server of its own would hold no system basket (PORT:<id> 404). None in the framework alone; ``env`` wins.
    seed = {lane_profile.BASKETS_ENV: "true"} if lane_profile.BASKETS_ENV else {}
    settings = {"DRISHTI_DELTA_ROOT": str(lake), "DRISHTI_DEMO_ENABLED": "false", "DRISHTI_OFFLINE": "true",
                **lane_profile.store_lakes(lake), **SHARED_TODAY, **seed, **folders, **env}
    if own:
        from wb_live import own_stack
        yield from own_stack(tmp_path_factory, settings, auth=auth, heap=heap, ready=ready)
        return
    for st in _stack(tmp_path_factory, settings, auth=auth, heap=heap, shared=shared, ready=ready):
        yield st


def lake_ready(server: str, mnemonic: str = "CRV", seconds: float = 180) -> None:
    """Waits until the server reads the lake: a kind of the market_data pack (curves, CRV) answers rows. The Delta connector comes up a
    moment after the server, and until then a page draws "no data" instead of the rows the tests look for. With sign-in on (401/403 to
    an anonymous ask) the server is answering, which is all an anonymous caller can see."""
    import time
    import urllib.error
    from wb_live import lane_rows

    deadline = time.monotonic() + seconds
    while True:
        try:
            if lane_rows(server, mnemonic, limit=1):
                return
        except urllib.error.HTTPError as e:
            if e.code in (401, 403):
                return
        except (urllib.error.URLError, OSError, KeyError, ValueError):
            pass
        if time.monotonic() > deadline:
            pytest.fail(f"the server did not read {mnemonic} from the lake within {seconds} s")
        time.sleep(1)   # wait-ok: polling the connector's first answer, a deadline not a pause


def _start_captures_done(server: str, seconds: float = 180) -> None:
    """Waits for the official exposure capture a server makes of the newest date at start (EXPOSURE_GUIDE section 20; in the background,
    a few seconds after the engine answers): its files and its transaction are then in the folder before a shared server is watched for
    writes, never counted against the first file that shares it (drill of 2026-11-15). Returns at once when the exposure engine is not
    there to capture, or with sign-in on (any answer but "no official exposure record")."""
    import time
    import urllib.error
    import urllib.request

    deadline = time.monotonic() + seconds
    while True:
        try:
            with urllib.request.urlopen(server + "/api/v1/risk/exposure/official", timeout=30) as r:
                if r.status == 200:
                    return
        except urllib.error.HTTPError as e:
            if e.code != 404 or b"no official exposure record" not in e.read():
                return
        except (urllib.error.URLError, OSError):
            return
        if time.monotonic() > deadline:
            return                                        # not captured in time: the pool's guard names what it then writes
        time.sleep(1)   # wait-ok: polling the server's background capture at start


def signed_in(console: str, user: str = "drishti-dev-admin", password: str = "drishti-dev-admin123"):
    """A urllib opener signed in to a console with sign-in on (the development administrator by default): its session cookie on every ask.
    The console signs in through its server, which may still be coming up: tried until it answers, for up to two minutes."""
    import http.cookiejar
    import time
    import urllib.error
    import urllib.parse
    import urllib.request

    op = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))
    form = urllib.parse.urlencode({"user": user, "password": password}).encode()
    deadline = time.monotonic() + 120
    while True:
        try:
            op.open(urllib.request.Request(console + "/login", data=form), timeout=60).read()
            return op
        except (urllib.error.URLError, OSError):
            if time.monotonic() > deadline:
                raise
            time.sleep(1)   # wait-ok: the server behind the console is still coming up
