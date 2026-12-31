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
"""The pack function ``news-and-markets/lookup@1``: one quote or one name's headlines, looked up live.

The host calls it as the pack's own code when a person with the permission data:lookup asks for an id that no store holds. Python keeps
every rule of the two sources (the id, the address, the parse, the five headline steps, the analytics); the bytes are fetched by the host's
``host/web-get@1`` (``ctx.call``), which holds the allow-list, the limits, the pause after a 429 and the proxy: the worker opens no socket.

The answer is one row: STATUS (ok, unknown, refused or failed), DOC (the document as JSON, the same shape the feed loads), WHY (words for a
person when it is not ok) and SOURCE (news or quotes). It never raises for a web failure: the host shows WHY and the chain goes on.

    run(kind, id_, settings, opener)   the logic, with any opener (the tests replay recorded answers through it)
    host_opener(call, source, ...)     an opener over the host call, in the shape urllib's opener has
"""
from __future__ import annotations

import base64
import io
import json
import re
import urllib.error
from datetime import datetime, timezone

import headlines as H
import quotes as Q
import webread as W

#: the catalogue function that fetches for us (the host's egress broker)
WEB_GET = "host/web-get@1"
#: the id checks, before anything is built (the address's host comes from the settings only)
TICKER = re.compile(r"[A-Z0-9.^=-]{1,12}")
MAX_NAME = 80
#: what one lookup may cost: one GET 4 s, one retry, a quote 256 KB, headlines 1 MB
LIMITS = {"quote": {"timeout-seconds": 4, "retries": 1, "max-bytes": 262_144},
          "news": {"timeout-seconds": 4, "retries": 1, "max-bytes": 1_048_576}}
SOURCES = {"quote": "quotes", "news": "news"}


class _Body:
    """A response in the shape urllib's has (read, a context manager): what webread reads."""

    def __init__(self, body: bytes):
        self._b = io.BytesIO(body)

    def read(self, n: int = -1) -> bytes:
        return self._b.read(n)

    def __enter__(self):
        return self

    def __exit__(self, *exc) -> bool:
        return False


def host_opener(call, source: str, max_bytes: int):
    """An opener (``opener(request, timeout=...)``) that asks the host for the bytes: ``call`` is ``ctx.call``. A status of 400 or more is
    urllib's HTTPError (so webread's rules on 404, 429 and 5xx hold); the host's refusal (not on the allow-list, paused, over a limit,
    offline) is a WebError that repeating cannot help."""

    def open_(req, timeout=None):
        url = req.full_url if hasattr(req, "full_url") else str(req)
        accept = req.get_header("Accept") if hasattr(req, "get_header") else None
        try:
            answer = call(WEB_GET, url=url, source=source, accept=accept or "*/*", max_bytes=int(max_bytes))
        except Exception as e:                      # noqa: BLE001 - the host's words, as a permanent failure of this lookup
            raise W.WebError(str(e), True) from None
        data = json.loads(answer) if isinstance(answer, (str, bytes)) else dict(answer or {})
        status = int(data.get("status") or 0)
        if status >= 400:
            raise urllib.error.HTTPError(url, status, data.get("why") or f"HTTP {status}", None, io.BytesIO(b""))
        return _Body(base64.b64decode(data.get("body") or ""))

    return open_


def check(kind: str, id_: str) -> str | None:
    """Why the id cannot be looked up (words), or None when it can."""
    if kind == "quote":
        if not id_.upper().startswith("QUOTE-") or not TICKER.fullmatch(id_[6:].strip().upper()):
            return f"{id_} is not a quote id: QUOTE- and a ticker of 1 to 12 letters, digits or . ^ = -"
        return None
    if kind == "news":
        name = id_[5:] if id_.upper().startswith("NEWS-") else ""
        if not name.strip():
            return f"{id_} is not a headlines id: NEWS- and a name"
        if len(name) > MAX_NAME:
            return f"a name of at most {MAX_NAME} characters is looked up ({len(name)} given)"
        return None
    return f"kind {kind} is not looked up (news and quote are)"


def _settings(kind: str, settings: dict) -> dict:
    own = {str(k): v for k, v in (settings.get(SOURCES[kind]) or {}).items()}
    own.update(LIMITS[kind])                            # the lookup's own limits, whatever the feed's settings say
    own["cache-ttl-seconds"] = 0                        # the host keeps the answer; a fork child keeps nothing
    return own


def run(kind: str, id_: str, settings: dict, opener, now=lambda: datetime.now(timezone.utc)) -> dict:
    """The lookup of one id: {status, doc, why, source}. ``settings`` holds the two sources' settings under ``news`` and ``quotes``."""
    source = SOURCES.get(kind, "")
    why = check(kind, id_)
    if why:
        return {"status": "refused", "doc": None, "why": why, "source": source}
    try:
        own = _settings(kind, settings)
        if kind == "quote":
            doc = Q.Quotes(own, opener=opener, sleep=lambda s: None, now=now).document(id_)
            if doc is None:
                return {"status": "unknown", "doc": None, "why": f"the quote service knows no {id_[6:].upper()}", "source": source}
        else:
            doc = H.Headlines(own, opener=opener, sleep=lambda s: None, now=now).document(id_)
            if doc is None:
                return {"status": "refused", "doc": None, "why": f"{id_} names nothing to look up", "source": source}
    except W.SettingsError as e:
        return {"status": "failed", "doc": None, "why": f"a setting of the lookup cannot be used: {e}", "source": source}
    except (OSError, ValueError) as e:                  # the web failed, or answered something that is not the service's shape
        return {"status": "failed", "doc": None, "why": str(e), "source": source}
    return {"status": "ok", "doc": doc, "why": "", "source": source}


def lookup(ctx, kind: str, id: str, settings: str = "{}"):  # noqa: A002 - the parameter's declared name
    """The pack function: one row (STATUS, DOC, WHY, SOURCE)."""
    import pyarrow as pa
    conf = json.loads(settings or "{}")
    limit = LIMITS.get(kind, LIMITS["news"])["max-bytes"]
    out = run(kind, id, conf, host_opener(ctx.call, SOURCES.get(kind, "news"), limit))
    doc = json.dumps(out["doc"], ensure_ascii=False, separators=(",", ":")) if out["doc"] is not None else ""
    return pa.table({"STATUS": pa.array([out["status"]], pa.string()), "DOC": pa.array([doc], pa.string()),
                     "WHY": pa.array([out["why"]], pa.string()), "SOURCE": pa.array([out["source"]], pa.string())})


try:                                                    # the worker's decorator, when the SDK is there (a test imports run without it)
    from drishti_engine_python import function as _function
    lookup = _function(name="lookup", version=1)(lookup)
except ImportError:                                     # pragma: no cover - outside a worker
    pass
