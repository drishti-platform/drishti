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

"""A real scratch stack for the news-and-markets sample pack: the built server jar on :18993 with both on-demand connectors switched on and
pointed at two local fakes (a Google News RSS and a Yahoo chart endpoint, canned here), and the console on :17993. Nothing ever reaches Google or Yahoo.
Everything lives in a scratch directory; ports that are already in use are never touched (the stack refuses to start)."""
from __future__ import annotations

import glob
import json
import os
from testenv import clean_env  # noqa: E402 - the one environment scrub (tools/testenv.py)
import socket
import subprocess
import sys
import threading
import urllib.parse
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from java_launch import java_cmd, server_jars
from scratch_ports import worker_port
from rupaka_stack import wait_ready  # the one readiness wait (rupaka_stack.py)

ROOT = Path(__file__).resolve().parents[2]
CONSOLE = ROOT / "drishti-console"
# Each pytest-xdist worker collects every test file first, so the first file's setdefault of the ports wins on every worker:
# without an offset two workers would start (or reuse) one server on the same ports. gw0 keeps the ports, gw1 adds 100, …
SERVER_PORT = worker_port(int(os.environ.get("DRISHTI_NEWS_SERVER_PORT", 18993)))
CONSOLE_PORT = worker_port(int(os.environ.get("DRISHTI_NEWS_CONSOLE_PORT", 17993)))
SERVER = f"http://127.0.0.1:{SERVER_PORT}"
CONSOLE_URL = f"http://127.0.0.1:{CONSOLE_PORT}"
FORBIDDEN = {5432, 9092, 5672, 61616, 6379, 2181, 18480, 17480}


def listening(port: int) -> bool:
    with socket.socket() as s:
        s.settimeout(0.3)
        return s.connect_ex(("127.0.0.1", port)) == 0


def wait(url: str, seconds: float | None = None, proc=None) -> None:
    """rupaka_stack.wait: until the address answers, at most ``seconds`` (default its START_S), failing at once when ``proc`` has exited."""
    import rupaka_stack
    rupaka_stack.wait(url, rupaka_stack.START_S if seconds is None else seconds, proc)


def _esc(s: str) -> str:
    return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")


def rss(name: str) -> bytes:
    """A canned Google News answer for ``name``: three headlines that name it, one that does not, and a duplicate."""
    def item(title, link, date, source):
        return (f"<item><title>{_esc(title)} - {_esc(source)}</title><link>{link}</link><pubDate>{date}</pubDate><description>{_esc(title)}</description>"
                f"<source url=\"https://{source.lower().replace(' ', '-')}.example\">{_esc(source)}</source></item>")
    items = [item(f"{name} announces record quarter", "https://news.example/a1", "Fri, 09 Oct 2026 18:45:00 GMT", "Reuters"),
             item(f"{name} announces record quarter", "https://news.example/a1", "Fri, 09 Oct 2026 18:45:00 GMT", "Reuters"),
             item(f"Why {name} shares moved on Thursday", "https://news.example/b1", "Thu, 08 Oct 2026 07:15:00 GMT", "Bloomberg"),
             item(f"Analysts react to {name} guidance", "https://news.example/c1", "Wed, 07 Oct 2026 12:00:00 GMT", "Financial Times"),
             item("Markets close mixed ahead of the weekend", "https://news.example/d1", "Tue, 06 Oct 2026 08:30:00 GMT", "The Guardian")]
    return f'<?xml version="1.0" encoding="UTF-8"?><rss version="2.0"><channel><title>{_esc(name)} - Google News</title>{"".join(items)}</channel></rss>'.encode()


def chart(symbol: str) -> bytes:
    d = 1_790_000_000
    closes = [182.0 + i * 0.7 + (i % 3) for i in range(30)]
    doc = {"chart": {"result": [{"meta": {"currency": "USD", "symbol": symbol, "exchangeName": "NMS", "fullExchangeName": "NasdaqGS", "instrumentType": "EQUITY",
                                           "regularMarketTime": d + 29 * 86400, "gmtoffset": -14400, "exchangeTimezoneName": "America/New_York",
                                           "regularMarketPrice": closes[-1], "regularMarketDayHigh": closes[-1] + 1.1, "regularMarketDayLow": closes[-1] - 2.4,
                                           "regularMarketVolume": 51234567, "fiftyTwoWeekHigh": 230.5, "fiftyTwoWeekLow": 140.1, "longName": f"{symbol} Corporation"},
                                  "timestamp": [d + i * 86400 for i in range(30)],
                                  "indicators": {"quote": [{"open": closes, "high": [c + 1 for c in closes], "low": [c - 1 for c in closes], "close": closes,
                                                            "volume": [1000 * (i + 1) for i in range(30)]}]}}], "error": None}}
    return json.dumps(doc).encode()


class _Fake(BaseHTTPRequestHandler):
    requests: list[str] = []          # every request the fakes answered (offline mode must leave this empty)

    def log_message(self, *args):  # noqa: D401 - quiet
        pass

    def do_GET(self):  # noqa: N802
        _Fake.requests.append(self.path)
        url = urllib.parse.urlparse(self.path)
        if url.path.startswith("/rss/search"):
            q = urllib.parse.parse_qs(url.query).get("q", [""])[0]
            body, ctype = rss(q), "application/rss+xml"
        elif url.path.startswith("/v8/finance/chart/"):
            symbol = url.path.rsplit("/", 1)[1]
            body, ctype = chart(symbol), "application/json"
        else:
            self.send_response(404)
            self.end_headers()
            return
        self.send_response(200)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)


class Stack:
    def __init__(self, tmp: Path, connectors_on: bool = True, offline: bool = False, lake: bool = False, shared: Path | None = None):
        """``offline``: DRISHTI_OFFLINE=true over a demo lake of the news-and-markets pack built from the committed snapshot
        (the ONE shared read-only test lake, var_stack.shared_folder), with the live connectors still switched on in their files. ``lake``: the same
        demo lake with offline mode off (the live connectors as ``connectors_on`` says)."""
        self.tmp, self.procs, self.connectors_on, self.offline, self.lake, self.fake = tmp, {}, connectors_on, offline, lake or offline, None
        self.shared = shared            # the shared lake's cache folder (var_stack.shared_folder): its delta/ and connectors/

    def start(self) -> "Stack":
        for port in (SERVER_PORT, CONSOLE_PORT):
            assert port not in FORBIDDEN and not listening(port), f"port {port} is in use: stop whatever listens there"
        jars = server_jars()
        java = os.environ.get("JAVA_HOME", "/usr/lib/jvm/java-21-openjdk-amd64") + "/bin/java"
        if not jars or not Path(java).exists():
            raise FileNotFoundError("needs the built server: ./mvnw -o -q package -DskipTests -pl :drishti-app -am")
        _Fake.requests = []
        self.fake = ThreadingHTTPServer(("127.0.0.1", 0), _Fake)
        threading.Thread(target=self.fake.serve_forever, daemon=True).start()
        base = f"http://127.0.0.1:{self.fake.server_address[1]}"
        work = self.tmp / "server"
        work.mkdir(parents=True)
        on = "true" if self.connectors_on else "false"
        env = clean_env(DRISHTI_PACKS="news-and-markets", DRISHTI_PACKS_SAMPLES="visible",
                   DRISHTI_NEWS_ENABLED=on, DRISHTI_NEWS_URL=base + "/rss/search", DRISHTI_YFINANCE_ENABLED=on, DRISHTI_YFINANCE_URL=base + "/v8/finance/chart",
                   DRISHTI_CONNECTORS_DIR=str(work / "connectors"), DRISHTI_GRAPH_LINK_BUDGET="3s")
        if self.lake:
            from var_stack import SHARED_TODAY, shared_connectors
            folder = Path(self.shared)                                                      # the ONE shared read-only lake (var_stack.shared_folder)
            lake = folder / "delta"
            shared_connectors(folder, work / "connectors")
            env.update(DRISHTI_DELTA_ROOT=str(lake), DRISHTI_DATA_DIR=str(work / "data"), **SHARED_TODAY)   # its today: the lake's last date
            if self.offline:
                env["DRISHTI_OFFLINE"] = "true"
        self.procs["server"] = subprocess.Popen(java_cmd(java, ["-Xmx768m", "-jar", jars[0], f"--server.port={SERVER_PORT}"], tmp=self.tmp / "jvm-tmp", cwd=work, env=env), cwd=work, env=env,
                                                stdout=open(self.tmp / "server.log", "ab"), stderr=subprocess.STDOUT)
        wait_ready(SERVER, proc=self.procs["server"])
        cenv = clean_env()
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
        if self.fake:
            self.fake.shutdown()


if __name__ == "__main__":      # python news_stack.py: start the stack, print its addresses, stop on Enter
    import tempfile

    stack = Stack(Path(tempfile.mkdtemp(prefix="news-stack-")), connectors_on="off" not in sys.argv).start()
    print(CONSOLE_URL, SERVER)
    try:
        input()
    finally:
        stack.close()
