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

"""Safety guard: the tests' default server URL is dead, a connection to the owner's live ports is refused, and no test config names them."""
import os
import re
import socket
from pathlib import Path

import pytest

from live_ports_guard import LIVE_PORTS, LivePortRefused

TESTS = Path(__file__).resolve().parent


def test_default_backend_is_dead():
    url = os.environ["DRISHTI_SERVER"]
    assert not any(f":{p}" in url for p in LIVE_PORTS), url


@pytest.mark.parametrize("port", sorted(LIVE_PORTS))
def test_connection_to_live_port_is_refused(port):
    with socket.socket() as s, pytest.raises(LivePortRefused):
        s.connect(("127.0.0.1", port))


def test_connection_to_live_port_by_lan_address_or_host_name_is_refused():
    import liveports
    extra = sorted(n for n in liveports.local_names() if n not in {"127.0.0.1", "localhost", "::1", "0.0.0.0", "::", ""})
    assert extra, "no LAN address or host name found: the guard cannot be checked here"
    for name in extra:
        with socket.socket(socket.AF_INET6 if ":" in name else socket.AF_INET) as s, pytest.raises(LivePortRefused):
            s.connect((name, 18480))


def test_no_test_config_names_a_live_port_on_loopback():
    """Test settings files and env values: no `127.0.0.1:<live port>` / `localhost:<live port>` (a test that must show one builds it from a name)."""
    pat = re.compile(r"(?:127\.0\.0\.1|localhost):(%s)\b" % "|".join(str(p) for p in LIVE_PORTS))
    bad = []
    for f in list(TESTS.glob("*.py")) + list(TESTS.glob("*.ini")) + list(TESTS.glob("*.yaml")) + list(TESTS.glob("fixtures/**/*.yaml")):
        if f.name in {"test_no_live_ports_guard.py", "live_ports_guard.py"}:
            continue
        for n, line in enumerate(f.read_text(errors="ignore").splitlines(), 1):
            if pat.search(line) and "FORBIDDEN" not in line and "--base" not in line:
                bad.append(f"{f.name}:{n}")
    assert not bad, bad


def test_the_browsers_refuse_the_live_ports_too():
    import select_helpers
    assert select_helpers._live_url("http://127.0.0.1:18480/x") and select_helpers._live_url("http://localhost:17480")
    assert not select_helpers._live_url("http://127.0.0.1:20000/") and not select_helpers._live_url("http://10.0.0.5:18480/")


def test_the_browser_pac_sends_live_ports_to_a_closed_port():
    import select_helpers
    pac = select_helpers.live_pac()
    for port in (18480, 18791, 18792, 17480):
        assert str(port) in pac
    assert "PROXY 127.0.0.1:9" in pac and "DIRECT" in pac
    assert select_helpers._with_live_block("chromium", {"args": ["--x"]}) == {"args": ["--x"]}      # Chromium's headless shell ignores a PAC: its pages are armed by CDP
    assert select_helpers._with_live_block("webkit", {}) == {}
    assert select_helpers._with_live_block("firefox", {})["firefox_user_prefs"]["network.proxy.type"] == 2
    pats = select_helpers.blocked_url_patterns()
    for port in (18480, 18791, 18792, 17480):
        assert f"*://127.0.0.1:{port}/*" in pats and f"*://localhost:{port}/*" in pats


def test_the_block_holds_on_a_stand_in_port_for_a_bare_launch_and_every_context_path():
    """Proof that does not need the owner's stack: a free port declared live is refused by a bare chromium.launch(), through new_page, new_context
    and a popup, while another free port is reached; the same on the async API."""
    sync_api = pytest.importorskip("playwright.sync_api")
    import asyncio, http.server, threading
    import liveports, select_helpers
    select_helpers.install_playwright_timeouts()

    def serve():
        with socket.socket() as probe:
            probe.bind(("127.0.0.1", 0))
            port = probe.getsockname()[1]
        srv = http.server.ThreadingHTTPServer(("127.0.0.1", port), http.server.SimpleHTTPRequestHandler)
        threading.Thread(target=srv.serve_forever, daemon=True).start()
        return srv, port
    (s1, free), (s2, standin) = serve(), serve()
    saved = liveports.LIVE_PORTS
    liveports.LIVE_PORTS = frozenset(saved | {standin})
    js = "async (u) => fetch(u, {mode: 'no-cors'}).then(() => 'reached', () => 'refused')"
    ok, bad = f"http://127.0.0.1:{free}/", f"http://127.0.0.1:{standin}/"
    try:
        with sync_api.sync_playwright() as p:
            try:
                b = p.chromium.launch()
            except Exception as e:
                pytest.skip(f"no chromium: {e}")
            page = b.new_page()
            page.goto(ok)
            ctx = b.new_context()
            page2 = ctx.new_page()
            page2.goto(ok)
            for pg in (page, page2):
                assert (pg.evaluate(js, ok), pg.evaluate(js, bad)) == ("reached", "refused")
            b.close()


        async def run_async():
            from playwright.async_api import async_playwright
            async with async_playwright() as ap:
                ab = await ap.chromium.launch()
                actx = await ab.new_context()
                apage = await actx.new_page()
                await apage.goto(ok)
                r = (await apage.evaluate(js, ok), await apage.evaluate(js, bad))
                await ab.close()
                return r
        assert asyncio.run(run_async()) == ("reached", "refused")
    finally:
        liveports.LIVE_PORTS = saved
        s1.shutdown()
        s2.shutdown()


def test_a_chromium_page_cannot_reach_a_live_port():
    """Proof in a real browser: a page on a free port fetches a live port and the connection fails (needs Playwright's Chromium)."""
    pytest = __import__("pytest")
    sync_api = pytest.importorskip("playwright.sync_api")
    import http.server, threading, socket
    import select_helpers
    select_helpers.install_playwright_timeouts()
    with socket.socket() as probe:
        probe.bind(("127.0.0.1", 0))
        free = probe.getsockname()[1]
    srv = http.server.ThreadingHTTPServer(("127.0.0.1", free), http.server.SimpleHTTPRequestHandler)
    threading.Thread(target=srv.serve_forever, daemon=True).start()
    try:
        with sync_api.sync_playwright() as p:
            try:
                b = p.chromium.launch()
            except Exception as e:
                pytest.skip(f"no chromium: {e}")
            page = b.new_page()
            page.goto(f"http://127.0.0.1:{free}/")
            outcomes = page.evaluate("""async (ports) => Promise.all(ports.map(p => fetch('http://127.0.0.1:' + p + '/', {mode: 'no-cors'}).then(() => 'reached', () => 'refused')))""",
                                     [18480, 18791, 18792, 17480])
            b.close()
        assert outcomes == ["refused"] * 4
    finally:
        srv.shutdown()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
