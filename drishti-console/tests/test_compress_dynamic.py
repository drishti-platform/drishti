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

"""Dynamic answers sent compressed (core/compress_dynamic.py): what is compressed, what never is, and that a stream is not held back.
The middleware is driven by the ASGI calls themselves, so the bytes are seen as the server would send them."""
import asyncio
import gzip
import zlib

import pytest

from core.compress_dynamic import CompressDynamic, accepts_gzip

BIG = b'{"rows": [' + b'"abcdefghij",' * 500 + b'""]}'
ARROW = "application/vnd.apache.arrow.stream"


def run(chunks, content_type="application/json", status=200, headers=(), method="GET", accept="gzip, deflate, br", path="/api/x",
        asked=(), length=True, **options):
    """One request through the middleware: (status, headers, the body messages as sent)."""
    head = [(b"content-type", content_type.encode())] + [(k.encode(), v.encode()) for k, v in headers]
    if length:
        head.append((b"content-length", str(sum(map(len, chunks))).encode()))

    async def app(scope, receive, send):
        await send({"type": "http.response.start", "status": status, "headers": head})
        for i, chunk in enumerate(chunks):
            await send({"type": "http.response.body", "body": chunk, "more_body": i < len(chunks) - 1})

    sent = []

    async def send(message):
        sent.append(message)

    request = [(b"accept-encoding", accept.encode())] + [(k.encode(), v.encode()) for k, v in asked]
    scope = {"type": "http", "method": method, "path": path, "headers": request}
    asyncio.run(CompressDynamic(app, **options)(scope, None, send))
    got = {k.decode(): v.decode() for k, v in sent[0]["headers"]}
    return sent[0]["status"], got, [m.get("body", b"") for m in sent[1:]]


@pytest.mark.parametrize("content_type", ["application/json", "text/html; charset=utf-8", "text/plain; charset=utf-8",
                                          "application/x-ndjson", "application/jsonl; charset=utf-8", ARROW])
def test_compresses_each_type(content_type):
    _, headers, body = run([BIG], content_type)
    assert headers["content-encoding"] == "gzip" and headers["vary"] == "Accept-Encoding"
    assert "content-length" not in headers
    assert gzip.decompress(b"".join(body)) == BIG and len(b"".join(body)) < len(BIG)


def test_a_streamed_body_is_compressed_chunk_by_chunk_with_a_flush():
    chunks = [b"first line\n", b"second line\n" * 20000, b"last\n", b""]
    _, headers, body = run(chunks, "application/x-ndjson", length=False)
    assert headers["content-encoding"] == "gzip" and len(body) == len(chunks)
    inflate = zlib.decompressobj(16 + zlib.MAX_WBITS)
    for given, packed in zip(chunks, body):
        assert inflate.decompress(packed) == given      # each chunk is readable as soon as it arrives
    assert inflate.eof


@pytest.mark.parametrize("kwargs", [
    {"content_type": "text/event-stream"},
    {"content_type": "application/zip"},
    {"content_type": "image/png"},
    {"content_type": "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"},
    {"content_type": "application/pdf"},
    {"headers": [("content-encoding", "br")]},
    {"headers": [("content-disposition", 'attachment; filename="rows.json"')]},
    {"headers": [("content-range", "bytes 0-99/6000")], "status": 206},
    {"headers": [("cache-control", "private, no-transform")]},
    {"asked": [("range", "bytes=0-99")]},
    {"status": 204},
    {"status": 304},
    {"path": "/static/data/x.json"},
    {"path": "/pyodide/repodata.json"},
    {"enabled": False},
], ids=str)
def test_never_touched(kwargs):
    status, headers, body = run([BIG[:100], BIG[100:]], **kwargs)
    assert b"".join(body) == BIG and len(body) == 2
    assert headers.get("content-encoding") in (None, "br") and headers["content-length"] == str(len(BIG))
    assert status == kwargs.get("status", 200) and "vary" not in headers


@pytest.mark.parametrize("kwargs", [{"accept": ""}, {"accept": "br"}, {"accept": "gzip;q=0, br"}, {"method": "HEAD"}, {"min_bytes": len(BIG) + 1}],
                         ids=str)
def test_as_written_but_vary_is_set(kwargs):
    _, headers, body = run([BIG], **kwargs)
    assert b"".join(body) == BIG and "content-encoding" not in headers
    assert headers["vary"] == "Accept-Encoding" and headers["content-length"] == str(len(BIG))


def test_small_body_stays():
    _, headers, body = run([b"{}"])
    assert body == [b"{}"] and "content-encoding" not in headers


def test_vary_is_added_to_not_replaced_and_etag_weakened():
    _, headers, _ = run([BIG], headers=[("vary", "Accept"), ("etag", '"abc"'), ("accept-ranges", "bytes")])
    assert headers["vary"] == "Accept, Accept-Encoding" and headers["etag"] == 'W/"abc"' and "accept-ranges" not in headers
    _, headers, _ = run([BIG], headers=[("vary", "Accept-Encoding")])
    assert headers["vary"] == "Accept-Encoding"


def test_the_first_event_is_not_delayed():
    """An event stream is passed on message by message while the application is still running."""
    sent, seen = [], []

    async def app(scope, receive, send):
        await send({"type": "http.response.start", "status": 200, "headers": [(b"content-type", b"text/event-stream")]})
        await send({"type": "http.response.body", "body": b"data: 1\n\n", "more_body": True})
        seen.extend(sent)                                # what had left when the application was still writing
        await send({"type": "http.response.body", "body": b"", "more_body": False})

    async def send(message):
        sent.append(message)

    scope = {"type": "http", "method": "GET", "path": "/api/live", "headers": [(b"accept-encoding", b"gzip")]}
    asyncio.run(CompressDynamic(app)(scope, None, send))
    assert [m.get("body") for m in seen] == [None, b"data: 1\n\n"]


def test_accept_encoding():
    assert accepts_gzip("GZIP") and accepts_gzip("br, *;q=0.1") and accepts_gzip("gzip;q=0.5")
    assert not accepts_gzip("") and not accepts_gzip("identity") and not accepts_gzip("*;q=1, gzip;q=0") and not accepts_gzip("gzip;q=x")


def test_through_the_application_stack():
    """With Starlette's own responses behind a BaseHTTPMiddleware (as the console's are): JSON compressed, a download byte-equal."""
    from starlette.applications import Starlette
    from starlette.middleware.base import BaseHTTPMiddleware
    from starlette.responses import JSONResponse, StreamingResponse
    from starlette.routing import Route
    from starlette.testclient import TestClient

    class Through(BaseHTTPMiddleware):
        async def dispatch(self, request, call_next):
            return await call_next(request)

    async def answer(request):
        return JSONResponse({"rows": ["abcdefghij"] * 500})

    async def download(request):
        return StreamingResponse(iter([BIG, BIG]), media_type="application/json", headers={"Content-Disposition": 'attachment; filename="a.json"'})

    app = Starlette(routes=[Route("/a", answer), Route("/d", download)])
    app.add_middleware(Through)
    app.add_middleware(CompressDynamic)
    with TestClient(app) as client:
        r = client.get("/a")
        assert r.headers["content-encoding"] == "gzip" and r.json() == {"rows": ["abcdefghij"] * 500}
        d = client.get("/d")
        assert "content-encoding" not in d.headers and d.content == BIG + BIG


def test_the_console_registers_it_with_its_settings():
    from pathlib import Path

    from core.app import create_app
    from core.config import load_settings

    settings = load_settings(Path(__file__).resolve().parents[1] / "config", [])
    mine = [m for m in create_app(settings).user_middleware if m.cls is CompressDynamic]
    assert len(mine) == 1 and mine[0].kwargs == {"enabled": True, "min_bytes": 1024}


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
