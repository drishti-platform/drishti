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

"""Dynamic answers sent compressed (``console.compress``; static files have their own path, core/staticzip.py). One pure ASGI
middleware: JSON, HTML, plain text, NDJSON and Arrow streams go out gzip-encoded to a caller that accepts it. A body is compressed
chunk by chunk as it arrives, each chunk flushed so that a streamed answer reaches the caller as it is written; nothing is buffered
whole. Left alone: event streams (not one of the types), an answer already encoded, attachments, Range requests and partial answers,
204 and 304, ``Cache-Control: no-transform``, a body whose ``Content-Length`` is under ``min_bytes``, and the static paths. ``HEAD``
is answered as the application wrote it. Every answer of a compressible type carries ``Vary: Accept-Encoding``."""
from __future__ import annotations

import zlib

import anyio
from starlette.datastructures import Headers, MutableHeaders

TYPES = frozenset({"application/json", "text/html", "text/plain", "application/x-ndjson", "application/ndjson", "application/jsonl",
                   "application/vnd.apache.arrow.stream"})
STATIC = ("/static/", "/pyodide/")          # served compressed by their own mounts, or as they are when static.compress is off
#: the headers of an answer that carries a token, ticket, client secret or signed address: never stored, and never compressed (a secret in a
#: compressed body beside text a caller chose can be measured out of its length)
SECRET_HEADERS = {"Cache-Control": "no-store, no-transform"}
LEVEL = 6
OFF_LOOP = 64 * 1024                        # a chunk this large is compressed on a worker thread, not on the event loop
GZIP_WINDOW = 16 + zlib.MAX_WBITS           # zlib writes the gzip header and trailer


def accepts_gzip(value: str) -> bool:
    """``Accept-Encoding`` names gzip (or ``*``) with a quality above zero."""
    quality = {}
    for part in value.lower().split(","):
        coding, _, params = part.partition(";")
        q = 1.0
        name, _, given = params.strip().partition("=")
        if name.strip() == "q":
            try:
                q = float(given)
            except ValueError:
                q = 0.0
        quality[coding.strip()] = q
    return quality.get("gzip", quality.get("*", 0.0)) > 0


def compressible(status: int, headers: Headers) -> bool:
    if status < 200 or status in (204, 206, 304):
        return False
    if "content-encoding" in headers or "content-range" in headers:
        return False
    if headers.get("content-disposition", "").strip().lower().startswith("attachment"):
        return False
    if "no-transform" in headers.get("cache-control", "").lower():
        return False
    return headers.get("content-type", "").split(";")[0].strip().lower() in TYPES


class CompressDynamic:
    def __init__(self, app, enabled: bool = True, min_bytes: int = 1024):
        self.app = app
        self.enabled = enabled
        self.min_bytes = max(0, int(min_bytes))

    async def __call__(self, scope, receive, send):
        if not self.enabled or scope["type"] != "http" or scope["path"].startswith(STATIC):
            return await self.app(scope, receive, send)
        asked = Headers(scope=scope)
        if "range" in asked:
            return await self.app(scope, receive, send)
        accepted = accepts_gzip(asked.get("accept-encoding", "")) and scope["method"] != "HEAD"
        if accepted and scope.get("extensions"):    # a file must come as body chunks, not be handed to the server to send by path
            scope = dict(scope, extensions={k: v for k, v in scope["extensions"].items()
                                            if k not in ("http.response.pathsend", "http.response.zerocopysend")})
        packer = None

        async def out(message):
            nonlocal packer
            if message["type"] == "http.response.start":
                message = dict(message, headers=list(message.get("headers", [])))
                headers = MutableHeaders(raw=message["headers"])
                if compressible(message["status"], headers):
                    if "accept-encoding" not in headers.get("vary", "").lower():
                        headers.add_vary_header("Accept-Encoding")
                    length = headers.get("content-length")
                    if accepted and (length is None or int(length) >= self.min_bytes):
                        packer = zlib.compressobj(LEVEL, zlib.DEFLATED, GZIP_WINDOW)
                        headers["content-encoding"] = "gzip"
                        del headers["content-length"]
                        del headers["accept-ranges"]
                        etag = headers.get("etag")
                        if etag and not etag.startswith("W/"):      # other bytes than the validator named
                            headers["etag"] = "W/" + etag
            elif message["type"] == "http.response.body" and packer is not None:
                body, more = message.get("body", b""), message.get("more_body", False)
                if body or not more:
                    if len(body) >= OFF_LOOP:
                        body = await anyio.to_thread.run_sync(_pack, packer, body, more)
                    else:
                        body = _pack(packer, body, more)
                message = dict(message, body=body)
            await send(message)

        await self.app(scope, receive, out)


def _pack(packer, body: bytes, more: bool) -> bytes:
    return packer.compress(body) + packer.flush(zlib.Z_SYNC_FLUSH if more else zlib.Z_FINISH)
