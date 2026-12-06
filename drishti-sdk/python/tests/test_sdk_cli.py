"""drishti_sdk.cli against a recorded-style local HTTP server (loopback, in-process thread): no network, no Drishti server."""
from __future__ import annotations

import json
import threading
from http.server import BaseHTTPRequestHandler, HTTPServer

import pytest

from drishti_sdk import cli


class _H(BaseHTTPRequestHandler):
    calls: list = []

    def log_message(self, *a):
        pass

    def _send(self, status, body, extra=None):
        raw = json.dumps(body).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        for k, v in (extra or {}).items():
            self.send_header(k, v)
        self.send_header("Content-Length", str(len(raw)))
        self.end_headers()
        self.wfile.write(raw)

    def do_GET(self):
        _H.calls.append((self.path, self.headers.get("Authorization"), self.headers.get("X-Drishti-User")))
        if self.path == "/ok":
            self._send(200, {"api": "1.0"})
        elif self.path == "/denied":
            self._send(403, {"code": "DRS-1", "detail": "DRS-1 no way"})
        elif self.path == "/busy":
            self._send(503, {"code": "DRS-9501", "detail": "DRS-9501 busy now", "busy": True, "retryAfterSeconds": 1})
        else:
            self._send(404, {})

    def do_POST(self):
        n = int(self.headers.get("Content-Length") or 0)
        self._send(200, {"echo": json.loads(self.rfile.read(n)), "type": self.headers.get("Content-Type")})


@pytest.fixture()
def server():
    _H.calls = []
    s = HTTPServer(("127.0.0.1", 0), _H)
    t = threading.Thread(target=s.serve_forever, daemon=True)
    t.start()
    yield f"http://127.0.0.1:{s.server_port}"
    s.shutdown()


def test_json_and_identity_headers(server):
    assert cli.Api(server, token="T").json("GET", "/ok") == {"api": "1.0"}
    assert cli.Api(server, user="u").json("GET", "/ok") == {"api": "1.0"}
    assert _H.calls == [("/ok", "Bearer T", None), ("/ok", None, "u")]
    assert cli.Api(server).json("POST", "/x", {"a": 1}) == {"echo": {"a": 1}, "type": "application/json"}


def test_error_answers(server):
    with pytest.raises(cli.ApiError) as e:
        cli.Api(server).request("GET", "/denied")
    assert e.value.status == 403 and e.value.drs == "DRS-1" and e.value.code == cli.EXIT_REFUSED
    assert "DRS-1 no way" not in str(e.value) and "no way" in str(e.value) and "scope" in str(e.value)
    with pytest.raises(cli.ApiError, match="add --wait"):
        cli.Api(server).request("GET", "/busy")


def test_busy_wait_retries_then_gives_up(server, monkeypatch):
    slept = []
    monkeypatch.setattr(cli.time, "sleep", slept.append)
    with pytest.raises(cli.ApiError):
        cli.Api(server, wait=True).request("GET", "/busy")
    assert slept == [1, 1, 1] and len(_H.calls) == 4


def test_unreachable_is_a_cli_error():
    with pytest.raises(cli.CliError, match="cannot reach") as e:
        cli.Api("http://127.0.0.1:1", timeout=1).request("GET", "/x")
    assert e.value.code == cli.EXIT_REFUSED


def test_helpers(capsys):
    assert cli.money(1234567.4) == "1,234,567" and cli.money(None) == "—" and cli.money(True) == "—"
    out = []
    cli.table([["name", "n"], ["a", "10"], ["bb", "2"]], out.append)
    assert out == ["name  n", "----  --", "a     10", "bb     2"]
    cli.ruled_table([["x", None]], ["h1", "h2"])
    assert capsys.readouterr().out.splitlines() == ["  h1  h2", "  --  --", "  x"]
    assert cli.q("a/b c") == "a%2Fb%20c"
    cli.say_json({"é": 1})
    assert json.loads(capsys.readouterr().out) == {"é": 1}


def test_entity_url():
    assert cli.entity_url("/api/v1/views/", "trade", "T 1") == "/api/v1/views/trade/T%201"
    assert cli.entity_url("/api/v1/views", "risk-factor", "CM/PRICE/BRENT", "", {"asOf": "2026-11-06", "x": ""}) == \
        "/api/v1/views/risk-factor/~?asOf=2026-11-06&id=CM%2FPRICE%2FBRENT"
    assert cli.entity_url("/p", "k", "~", "/s").startswith("/p/k/~/s?id=")


def test_context_is_frozen_and_shared_dict():
    from pathlib import Path
    ctx = cli.Context(cli.Api, cli.ApiError, cli.CliError, cli.say_json, Path("/fw"))
    ctx.shared["play"] = 1
    assert cli.Context(cli.Api, cli.ApiError, cli.CliError, cli.say_json, Path("/fw")).shared == {}
    with pytest.raises(AttributeError):
        ctx.framework = Path("/x")
