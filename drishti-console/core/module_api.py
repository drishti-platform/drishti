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

"""A module's API through the console (docs/architecture/KERNEL_AND_MODULES.md section 9.5): ``/m/<id>/api/<path>`` forwarded to the server's
``/api/v1/<prefix>/<path>`` as the person, for the endpoints the module's ``console/plugin.yaml`` declares and no others::

    api:
      prefix: risk                      # the server's /api/v1/<prefix>/ (default: the module id)
      limits: {timeout: 60, max-body: 4194304}
      proxy:
        - GET /var/scope                # METHOD /path; {name} is one path segment
        - POST /var/baskets
        - DELETE /var/baskets/{owner}/{name}
        - {method: GET, path: /mr/versions, timeout: 120}
        - {method: POST, path: "/reports/{report}/runs/{period}/narrative", max-body: 16384,
           where: {report: "[a-z0-9][a-z0-9-]{0,63}", period: "FY\\d{4}(Q[1-4])?"}}    # a variable held to a pattern; a body held to a size

One piece of code for every module: no module's name, path or parameter is in it. A path that is not declared is 404 here, before the server is
asked. A write (POST, PUT, DELETE) is checked by the console's same-origin rule (core/csrf.py, for every non-GET request) and a body is JSON
(415 otherwise), at most ``limits.max-body`` bytes. The query string and the body go on as they came: the server checks every value and
applies its gates (module, function, permission, audit), so this adds nothing it could bypass. The answer is streamed back with its status and
media type (JSON, JSON Lines, CSV, Arrow, xlsx; an Arrow stream that ends without its end-of-stream marker is broken off), its ``Content-Disposition``, and a busy refusal's words and ``Retry-After``. Nothing about a
person is kept here: the person is the request's, the module's part is the app's.
"""
from __future__ import annotations

import re
import uuid
from dataclasses import dataclass, field
from urllib.parse import quote

from fastapi.responses import JSONResponse, Response, StreamingResponse
from starlette.background import BackgroundTask

from core import arrow_answer, busy
from core.backend import BackendError
from core.csrf import BodyError, limited_body
from core.ids import MODULE_ID

METHODS = ("GET", "POST", "PUT", "DELETE")
TIMEOUT = 60.0
MAX_BODY = 4 * 1048576
_PREFIX = MODULE_ID                                # the kernel's ModuleIds rule (core/ids.py, the console's one mirror)
_PARAM = re.compile(r"{(\w+)}")
_SEGMENT = re.compile(r"^(?:[A-Za-z0-9_.~:@!$&'()*+,;=-]|{\w+})+$")
_PASSED = ("content-type", "content-disposition")



@dataclass(frozen=True)
class Rule:
    """One declared endpoint: a method and a path pattern (``{name}`` one segment), with its own read timeout when it needs more."""
    method: str
    path: str
    rx: re.Pattern = field(hash=False, compare=False)
    timeout: float = TIMEOUT
    max_body: int = 0                    # 0: the API's limit

    def match(self, method: str, rest: str) -> bool:
        return method == self.method and self.rx.fullmatch("/" + rest) is not None


@dataclass(frozen=True)
class Api:
    """A module's declared API."""
    prefix: str
    rules: tuple = ()
    timeout: float = TIMEOUT
    max_body: int = MAX_BODY

    def match(self, method: str, rest: str) -> Rule | None:
        return next((r for r in self.rules if r.match(method, rest)), None)


def _entry(raw) -> tuple[str, str, dict, str]:
    """``(method, path, options, problem)`` of one ``proxy:`` entry: ``GET /x``, or ``{method, path, timeout, max-body, where}``
    (``where``: a regular expression each named variable must match whole)."""
    opts: dict = {}
    if isinstance(raw, str):
        parts = raw.split()
        if len(parts) != 2:
            return "", "", {}, f"api.proxy: '{raw}' is not 'METHOD /path'"
        method, path = parts
    elif isinstance(raw, dict):
        method, path = str(raw.get("method") or ""), str(raw.get("path") or "")
        opts = {k: raw[k] for k in ("timeout", "max-body", "where") if raw.get(k) is not None}
    else:
        return "", "", {}, f"api.proxy: {raw!r} is not 'METHOD /path'"
    method = method.upper()
    if method not in METHODS:
        return "", "", {}, f"api.proxy: '{method} {path}': the method is one of {', '.join(METHODS)}"
    segments = path.strip("/").split("/")
    if not path.startswith("/") or path == "/" or "?" in path or "//" in path or not all(_SEGMENT.match(s) and s not in (".", "..") for s in segments):
        return "", "", {}, f"api.proxy: '{method} {path}': a path of plain segments from /, {{name}} for a variable one"
    for k in ("timeout", "max-body"):
        try:
            if k in opts:
                opts[k] = float(opts[k]) if k == "timeout" else int(opts[k])
        except (TypeError, ValueError):
            return "", "", {}, f"api.proxy: '{method} {path}': {k} is a number"
    where = opts.get("where")
    if where is not None:
        names = set(_PARAM.findall(path))
        if not isinstance(where, dict) or not set(where) <= names:
            return "", "", {}, f"api.proxy: '{method} {path}': where names variables of the path ({', '.join(sorted(names)) or 'it has none'})"
        for name, rx in where.items():
            try:
                re.compile(str(rx))
            except re.error as e:
                return "", "", {}, f"api.proxy: '{method} {path}': where {name} is not a regular expression ({e})"
    return method, path, opts, ""


def problems(module: str, raw) -> list[str]:
    """Why a module's ``api:`` block may not be hosted (empty: it may, or there is none)."""
    if raw is None:
        return []
    if not isinstance(raw, dict):
        return ["api: must be a map (prefix, limits, proxy)"]
    out = []
    prefix = str(raw.get("prefix") or module)
    if not _PREFIX.match(prefix):
        out.append(f"api.prefix '{prefix}': lower case letters, digits, underscores (hyphens until i9f), at least one letter")
    if not isinstance(raw.get("proxy") or [], list):
        return out + ["api.proxy must be a list"]
    seen = set()
    for e in raw.get("proxy") or []:
        method, path, _o, why = _entry(e)
        if why:
            out.append(why)
        elif (method, _PARAM.sub("{}", path)) in seen:
            out.append(f"api.proxy: '{method} {path}' is declared twice")
        else:
            seen.add((method, _PARAM.sub("{}", path)))
    return out


def parse(module: str, raw) -> Api | None:
    """The module's declared API (None: it declares none, so nothing passes). Entries that ``problems`` names are not read."""
    if not isinstance(raw, dict):
        return None
    limits = raw.get("limits") if isinstance(raw.get("limits"), dict) else {}
    try:
        timeout = float(limits.get("timeout") or TIMEOUT)
        max_body = int(limits.get("max-body") or MAX_BODY)
    except (TypeError, ValueError):
        timeout, max_body = TIMEOUT, MAX_BODY
    rules = []
    for e in raw.get("proxy") or []:
        method, path, opts, why = _entry(e)
        if why:
            continue
        held = {k: str(v) for k, v in (opts.get("where") or {}).items()}
        rx = re.compile(_PARAM.sub(lambda m: f"(?P<{m.group(1)}>{held.get(m.group(1), '[^/]+')})", re.escape(path).replace(r"\{", "{").replace(r"\}", "}")))
        rules.append(Rule(method, path, rx, float(opts.get("timeout") or timeout), int(opts.get("max-body") or 0)))
    prefix = str(raw.get("prefix") or module)
    return Api(prefix if _PREFIX.match(prefix) else module, tuple(rules), timeout, max_body)


def _refusal(status: int, code: str, detail: str) -> JSONResponse:
    return JSONResponse({"code": code, "detail": detail}, status_code=status, headers={"Cache-Control": "no-store"})


def _upstream_path(api: Api, rest: str) -> str | None:
    """``/<prefix>/<rest>`` for the server, each segment quoted; None for a path that climbs or is empty-segmented."""
    segments = rest.split("/")
    if not rest or any(s in ("", ".", "..") or "\\" in s or any(ord(c) < 32 for c in s) for s in segments):
        return None
    return "/" + quote(api.prefix, safe="") + "/" + "/".join(quote(s, safe="") for s in segments)


async def forward(request, module: str, api: Api | None, rest: str, backend, ident):
    """The declared call of ``/m/<module>/api/<rest>`` made on the server as ``ident``, its answer streamed back."""
    rule = api.match(request.method, rest) if api is not None else None
    if rule is None:
        return _refusal(404, "DRS-1001", f"the module '{module}' declares no API endpoint {request.method} /{rest}")
    path = _upstream_path(api, rest)
    if path is None:
        return _refusal(400, "DRS-5001", "that path is not one the module's API can have")
    headers = {"Drishti-Module": module, "X-Request-Id": request.headers.get("x-request-id") or uuid.uuid4().hex}
    if request.headers.get("accept"):
        headers["Accept"] = request.headers["accept"]
    content = None
    if request.method != "GET":
        try:
            raw = await limited_body(request, rule.max_body or api.max_body, "the request")
        except BodyError as e:
            return _refusal(e.status, e.code, e.detail)
        if raw.strip():
            kind = (request.headers.get("content-type") or "").split(";")[0].strip().lower()
            if kind != "application/json" and not kind.endswith("+json"):
                return _refusal(415, "DRS-5001", "send JSON with Content-Type: application/json")
            headers["Content-Type"] = "application/json"
            content = raw
    try:
        upstream = await backend.open_stream(request.method, path, ident, params=list(request.query_params.multi_items()), content=content,
                                             headers=headers, read_timeout=rule.timeout)
    except BackendError as e:
        return busy.problem(e, e.status if 400 <= (e.status or 0) < 600 else 502)
    out = {"Cache-Control": "no-store", "Vary": "Accept"}
    for k in _PASSED:
        if upstream.headers.get(k):
            out[k] = upstream.headers[k]
    if upstream.status_code == 204 or request.method == "HEAD":
        await upstream.aclose()
        return Response(status_code=upstream.status_code, headers=out)
    body = upstream.aiter_bytes()
    if arrow_answer.MEDIA in (upstream.headers.get("content-type") or "").lower():
        body = _whole_arrow(body)
    return StreamingResponse(body, status_code=upstream.status_code, background=BackgroundTask(upstream.aclose), headers=out)


class CutStream(Exception):
    """An Arrow stream that ended before its end-of-stream marker: the answer is broken off, so the caller never takes it for a shorter table."""


async def _whole_arrow(chunks):
    """The upstream's Arrow bytes as they come, their framing walked (core/arrow_answer.py ``Framing``); a stream that ends without its marker
    is broken off rather than ended cleanly."""
    framing = arrow_answer.Framing()
    async for c in chunks:
        framing.feed(c)
        yield c
    if not framing.whole():
        raise CutStream(arrow_answer.CUT["detail"])
