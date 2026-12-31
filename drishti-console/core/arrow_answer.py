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

"""Arrow to the browser and to Python (DATA_GUIDE.md › Data formats, section 6; docs/architecture/DATA_ARCHITECTURE.md decided 5).

A browser that loaded Arrow JS asks with ``Accept: application/vnd.apache.arrow.stream``; the server answers with an Arrow IPC stream
written by the official Arrow Java library (``ArrowAnswers``): the answer's big table is the record batch, the rest of the answer rides in
the schema's metadata (``drishti.answer``, JSON), and ``drishti.table`` says where the table goes back. The console passes the server's
bytes through as they came, and only when the stream is whole (``whole``: else ``503 DRS-1032``). It never writes Arrow from JSON: when the server answers JSON (a question asked as a run, a table Arrow is
not written with), the browser gets that JSON, which it reads as well. Python reads Drishti's data through Arrow Flight
(DRISHTI_API_HOME/python/drishti_flight.py); ``decode`` stays for the tests and for a script that holds a stream.
"""
from __future__ import annotations

import json

MEDIA = "application/vnd.apache.arrow.stream"
ANSWER_KEY = b"drishti.answer"
TABLE_KEY = b"drishti.table"


def whole(content: bytes | None) -> bool:
    """True when ``content`` is a whole Arrow IPC stream (``Framing``): the end-of-stream marker as its last message, nothing after it."""
    f = Framing()
    f.feed(content or b"")
    return f.whole()


class Framing:
    """An Arrow IPC stream's framing walked as its bytes arrive, message by message (continuation ``FFFFFFFF``, metadata length, the body
    length from the message's metadata, the body counted, never kept); ``whole()`` is true only when the end-of-stream marker was the last
    message and nothing came after it. A stream the server stopped part-way has no marker. The last eight bytes are never compared alone
    (a body can end in them), and no batch is decoded."""

    def __init__(self):
        self._head = bytearray()          # the prefix and metadata of the message being read
        self._skip = 0                    # body bytes of the current message still to come
        self._messages = 0
        self._ended = False
        self._bad = False

    def feed(self, chunk: bytes) -> None:
        i, n = 0, len(chunk)
        while i < n and not self._bad:
            if self._ended:
                self._bad = True          # something after the marker
                return
            if self._skip:
                take = min(self._skip, n - i)
                self._skip -= take
                i += take
                continue
            need = 8 if len(self._head) < 8 else 8 + self._meta()
            take = min(need - len(self._head), n - i)
            self._head += chunk[i:i + take]
            i += take
            if len(self._head) == 8:
                if self._head[:4] != b"\xff\xff\xff\xff" or self._meta() < 0:
                    self._bad = True
                elif self._meta() == 0:
                    self._ended, self._bad = (True, False) if self._messages else (False, True)
                    self._head.clear()
            elif len(self._head) == need:
                body = _body_length(bytes(self._head), 8, self._meta())
                if body < 0:
                    self._bad = True
                self._skip, self._messages = max(body, 0), self._messages + 1
                self._head.clear()

    def _meta(self) -> int:
        return int.from_bytes(self._head[4:8], "little", signed=True)

    def whole(self) -> bool:
        return self._ended and not self._bad


def _body_length(b: bytes, at: int, size: int) -> int:
    """The ``bodyLength`` of the Message table in ``b[at:at + size]`` (0 when absent), or -1 when it is not a Message."""
    end = at + size
    if size < 4:
        return -1
    table = at + int.from_bytes(b[at:at + 4], "little")
    if table + 4 > end:
        return -1
    vt = table - int.from_bytes(b[table:table + 4], "little", signed=True)
    if vt < at or vt + 4 > end:
        return -1
    vt_size = int.from_bytes(b[vt:vt + 2], "little")
    if vt_size < 4 or vt + vt_size > end:
        return -1
    if vt_size < 12:                          # bodyLength is the Message's fourth field: its slot is at 4 + 3 * 2
        return 0
    off = int.from_bytes(b[vt + 10:vt + 12], "little")
    if off == 0:
        return 0
    if table + off + 8 > end:
        return -1
    return int.from_bytes(b[table + off:table + off + 8], "little", signed=True)


CUT = {"code": "DRS-1032", "detail": "the server's Arrow stream ended before its end-of-stream marker: nothing of it is passed on; ask again"}


def cut_answer():
    """``503 DRS-1032`` for an Arrow stream that is not whole: the browser never gets a valid shorter table."""
    from fastapi.responses import JSONResponse

    return JSONResponse(CUT, status_code=503, headers={"Cache-Control": "no-store"})


def wanted(accept: str | None) -> bool:
    """True when the ``Accept`` header names the Arrow stream."""
    return MEDIA in (accept or "").lower()


def decode(content: bytes) -> dict:
    """The answer rebuilt from a stream (what the browser's ``drishtiTable`` does): for the tests, and a Python client."""
    import pyarrow as pa

    t = pa.ipc.open_stream(content).read_all()
    meta = t.schema.metadata or {}
    answer = json.loads(meta[ANSWER_KEY])
    spec = json.loads(meta[TABLE_KEY])
    cols = {nm: t.column(nm).to_pylist() for nm in t.column_names}
    if spec["shape"] == "rows":
        answer[spec["at"]] = [list(r) for r in zip(*cols.values())] if cols else []
        if cols and not t.num_rows:
            answer[spec["at"]] = []
    elif spec["shape"] == "records":
        absent = set(spec.get("absent") or [])
        answer[spec["at"]] = [{k: v[i] for k, v in cols.items() if not (v[i] is None and k in absent)} for i in range(t.num_rows)]
    else:
        answer.update(cols)
    return answer


def _arrow_response(content: bytes, headers: dict | None = None):
    from fastapi.responses import Response

    return Response(content, media_type=MEDIA, headers={"Cache-Control": "no-store", "Vary": "Accept", **(headers or {})})


def pass_on(content: bytes, headers, shape: str = "", at: str = ""):
    """The server's answer to a call that asked for Arrow: its Arrow bytes as they came, else its JSON as it came (the console writes no
    Arrow of its own). ``shape`` and ``at`` are kept for the callers' sake: the server decides the table."""
    from fastapi.responses import JSONResponse, Response

    kind = (headers.get("content-type") or "").lower() if headers is not None else ""
    if MEDIA in kind:
        return _arrow_response(content) if whole(content) else cut_answer()
    if "json" not in kind:
        return Response(content, media_type=kind or "application/octet-stream", headers={"Cache-Control": "no-store"})
    return JSONResponse(json.loads(content) if content else None, headers={"Cache-Control": "no-store", "Vary": "Accept"})
