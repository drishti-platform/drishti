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

"""The contract behind ``cli:`` in ``module.yaml``: what a command file defines (``register``), what it is given (``Context``), the
command line's connection to one server (``Api``) and the printing helpers of the reports. Standard library only.

A command file is run straight out of a ``.dmod``; it may import only the standard library and the SDK's standard-library modules
(conformance rule P7)::

    def register(groups, srv, ctx):
        p = groups.add_parser("hello", help="say hello")
        p.set_defaults(run=lambda a: print(ctx.Api(a.server).json("GET", "/api/v1/version")))
"""
from __future__ import annotations

import argparse
import json
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from collections.abc import Callable, Mapping
from dataclasses import dataclass, field
from pathlib import Path
from typing import Protocol

__all__ = ["Api", "ApiError", "CliError", "Context", "EXIT_OK", "EXIT_REFUSED", "EXIT_USAGE", "entity_url", "money", "q", "register",
           "ruled_table", "say_json", "table"]

EXIT_OK: int = 0
EXIT_REFUSED: int = 1
EXIT_USAGE: int = 2

_BUSY = ("DRS-9501", "DRS-9502", "DRS-9503", "DRS-9504", "DRS-9505", "DRS-9507")
_BUSY_TRIES = 3
_MARK = "~"


class CliError(Exception):
    """A usage problem, with its exit code (1 problems, 2 usage)."""

    def __init__(self, message: str, code: int = EXIT_USAGE):
        super().__init__(message)
        self.code = code


class ApiError(CliError):
    """The server said no: ``status``, its ``DRS-`` code and detail, with a hint for 401 and 403; ``body`` is the whole problem document."""

    HINTS = {401: " (no or bad token: set DRISHTI_TOKEN or --token-file)",
             403: " (your role, a server setting or the scope of your token does not allow it)"}

    def __init__(self, status: int, code: str | None, detail: str):
        if code and detail and detail.startswith(code + " "):
            detail = detail[len(code) + 1:]                          # the code is said once
        super().__init__(f"the server said {status}{' ' + code if code else ''}: {detail}{self.HINTS.get(status, '')}", EXIT_REFUSED)
        self.status = status
        self.drs = code
        self.body: dict | None = None
        self.retry_after = 0


def _problem(status: int, raw: bytes, headers: Mapping[str, str] | None, reason: str = "") -> ApiError:
    try:
        j = json.loads(raw)
        j = j if isinstance(j, dict) else {}
    except ValueError:
        j = {}
    code, detail = j.get("code"), j.get("detail") or j.get("message") or j.get("title")
    err = ApiError(status, code, detail or raw[:200].decode("utf-8", "replace") or reason)
    err.body = j or None
    try:
        err.retry_after = max(1, int((headers or {}).get("Retry-After") or j.get("retryAfterSeconds") or 0))
    except (TypeError, ValueError):
        err.retry_after = 30
    if status == 503 and (j.get("busy") or str(code or "") in _BUSY):
        err.args = (f"{(detail or '').split(str(code) + ' ', 1)[-1]} ({code}; add --wait, or set DRISHTI_WAIT_BUSY=1, to try again by itself)",)
    return err


class Api:
    """The command line's connection to one server: a Bearer token (never printed) or a user name, JSON in and out."""

    def __init__(self, base: str, token: str | None = None, user: str | None = None, timeout: float = 60, wait: bool = False):
        self.base, self.token, self.user, self.timeout = base.rstrip("/"), token, user, timeout
        self.wait = wait                                           # a busy refusal is waited for (its Retry-After) and tried again
        self.headers: Mapping[str, str] = {}                       # the last answer's headers

    def _busy(self, err: ApiError, tries: int) -> bool:
        if not self.wait or tries >= _BUSY_TRIES or err.status != 503:
            return False
        body = err.body or {}
        if not (body.get("busy") or str(err.drs or "") in _BUSY):
            return False
        because = str(body.get("because") or body.get("title") or "the server is busy")
        secs = err.retry_after or 30
        print(f"{because[:1].upper() + because[1:]}; trying again in {secs} s ({err.drs}) ...", file=sys.stderr)
        time.sleep(secs)
        return True

    def request(self, method: str, path: str, body: object = None, data: bytes | None = None, ctype: str | None = None,
                extra: dict | None = None) -> tuple[int, bytes]:
        """One call: ``body`` sent as JSON (or ``data`` as ``ctype``), ``extra`` headers added; the status and the raw answer.
        ``ApiError`` for an error answer, ``CliError`` when the server cannot be reached."""
        headers = {"Accept": "application/json, application/zip;q=0.9"}
        if self.token:
            headers["Authorization"] = "Bearer " + self.token
        elif self.user:
            headers["X-Drishti-User"] = self.user
        if body is not None:
            data, ctype = json.dumps(body).encode("utf-8"), "application/json"
        if ctype:
            headers["Content-Type"] = ctype
        tries = 0
        while True:
            req = urllib.request.Request(self.base + path, data=data, method=method, headers={**headers, **(extra or {})})
            try:
                loop = urllib.parse.urlsplit(self.base).hostname in ("localhost", "127.0.0.1", "::1")
                opener = urllib.request.build_opener(urllib.request.ProxyHandler({})) if loop else urllib.request.build_opener()
                with opener.open(req, timeout=self.timeout) as r:  # the operator's own --server; this machine's never through a proxy
                    self.headers = r.headers
                    return r.status, r.read()
            except urllib.error.HTTPError as e:
                err = _problem(e.code, e.read(), e.headers, str(e.reason))
                if self._busy(err, tries):
                    tries += 1
                    continue
                raise err from None
            except urllib.error.URLError as e:
                raise CliError(f"cannot reach {self.base}: {e.reason}; is the server running? (--server / DRISHTI_SERVER)", EXIT_REFUSED) from None
            except OSError as e:
                raise CliError(f"cannot reach {self.base}: {e}", EXIT_REFUSED) from None

    def json(self, method: str, path: str, body: object = None, **kw: object) -> object:
        """One call (as ``request``), its answer parsed as JSON; ``{}`` for an empty answer."""
        _, raw = self.request(method, path, body, **kw)          # type: ignore[arg-type]
        return json.loads(raw) if raw.strip() else {}


def say_json(obj: object) -> None:
    """Prints a value as JSON."""
    print(json.dumps(obj, indent=2, ensure_ascii=False))


@dataclass(frozen=True)
class Context:
    """What a command file is given. Attributes, frozen; ``shared`` is the one mutable dict the command files of an install share."""
    Api: type[Api]
    ApiError: type[ApiError]
    CliError: type[CliError]
    say_json: Callable[[object], None]
    framework: Path
    shared: dict[str, object] = field(default_factory=dict)


class register(Protocol):
    """What a module command file defines; conformance rule P7 pins the three parameter names."""

    def __call__(self, groups: argparse._SubParsersAction, srv: argparse.ArgumentParser, ctx: Context) -> None: ...  # noqa: SLF001


def money(v: object) -> str:
    """A figure as the reports print it: thousands separators, no decimals; a dash for anything that is not a number."""
    return "—" if not isinstance(v, (int, float)) or isinstance(v, bool) else f"{v:,.0f}"


def table(rows: list[list[str]], say: Callable[[str], None]) -> None:
    """Rows as aligned columns: the first row is the header, then a rule; numbers to the right."""
    if not rows:
        return
    widths = [max(len(r[i]) for r in rows) for i in range(len(rows[0]))]
    for n, r in enumerate(rows):
        say("  ".join(c.rjust(widths[i]) if i and n else c.ljust(widths[i]) for i, c in enumerate(r)).rstrip())
        if n == 0:
            say("  ".join("-" * w for w in widths))


def ruled_table(rows: list[list], headers: list[str], say: Callable[[str], None] = print) -> None:
    """Headers, a rule, then the rows, every column left-aligned."""
    cells = [[str(c if c is not None else "") for c in r] for r in rows]
    w = [max([len(h)] + [len(r[i]) for r in cells]) for i, h in enumerate(headers)]
    say("  " + "  ".join(h.ljust(w[i]) for i, h in enumerate(headers)).rstrip())
    say("  " + "  ".join("-" * x for x in w))
    for r in cells:
        say("  " + "  ".join(r[i].ljust(w[i]) for i in range(len(headers))).rstrip())


def q(s: str) -> str:
    """One URL path segment, every reserved character escaped."""
    return urllib.parse.quote(s, safe="")


def entity_url(prefix: str, kind: str, id_: str, suffix: str = "", params: Mapping[str, object] | None = None) -> str:
    """``prefix/kind/id[suffix][?query]``. An id a path cannot carry (``/``, ``\\``, ``.``, ``..``, ``~``) goes in the query as ``id`` with
    ``~`` in its place, the form every ``{kind}/{id}`` endpoint of the server accepts. Empty parameters are dropped."""
    pairs = [(k, v) for k, v in (params or {}).items() if v not in (None, "")]
    if "/" in id_ or "\\" in id_ or id_ in (".", "..", _MARK):
        where = f"{q(kind)}/{_MARK}"
        pairs.append(("id", id_))
    else:
        where = f"{q(kind)}/{q(id_)}"
    return f"{prefix.rstrip('/')}/{where}{suffix}" + ("?" + urllib.parse.urlencode(pairs) if pairs else "")
