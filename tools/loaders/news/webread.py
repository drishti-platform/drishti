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
"""What the two live sources of the news-and-markets pack share: one polite HTTP reader, a small cache, the health of the
last call and the pack's field names.

    Web        one GET with a time limit and a size limit; 429 and 5xx and network errors are tried again with a growing wait,
               any other status is final (WebError.status says which)
    Cache      the newest answers by key, at most `size` of them, each good for `ttl` seconds
    Health     up or down, since when, and why: what `health()` of a source returns
    upper_snake_keys   the pack's documents carry UPPER_SNAKE names (newsId becomes NEWS_ID, return1m RETURN_1M)

Nothing here knows about news or quotes. A proxy is the settings' `proxy` (an http or https address) or, without it, the
machine's own (HTTPS_PROXY and NO_PROXY, as for every feed)."""
from __future__ import annotations

import random
import re
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
from collections import OrderedDict
from datetime import datetime, timezone

_UPPER = re.compile(r"^[A-Z0-9_]+$")
_CAMEL = re.compile(r"(?<=[a-z])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])")
_DIGITS = re.compile(r"(?<=[A-Za-z])(?=\d)")
_DURATION = re.compile(r"^\s*(\d+(?:\.\d+)?)\s*(ms|s|m)?\s*$")


class SettingsError(ValueError):
    """A setting that cannot be used; the message names the source, the setting and the value."""


class WebError(OSError):
    """A fetch that failed. `status` is the HTTP status (0 when there was none); `permanent` says repeating cannot help."""

    def __init__(self, message: str, permanent: bool, status: int = 0):
        super().__init__(message)
        self.permanent, self.status = permanent, status


def upper_snake(name: str) -> str:
    """One name in UPPER_SNAKE; a name already so, or one starting with an underscore, is returned as it is."""
    if not name or name.startswith("_") or _UPPER.match(name):
        return name
    s = _DIGITS.sub("_", _CAMEL.sub("_", name))
    return re.sub(r"^_|_$", "", re.sub(r"_+", "_", s)).upper()


def upper_snake_keys(value):
    """Every key of a JSON-like value in UPPER_SNAKE, in its order; other values as they are."""
    if isinstance(value, dict):
        return {upper_snake(str(k)): upper_snake_keys(v) for k, v in value.items()}
    if isinstance(value, list):
        return [upper_snake_keys(v) for v in value]
    return value


def url_encode(text: str) -> str:
    """A query value: letters, digits and . - * _ stay, a space becomes +, the rest is percent-encoded as UTF-8."""
    return urllib.parse.quote_plus(text, safe="*").replace("~", "%7E")


def pick(settings: dict, key: str, default: str) -> str:
    v = settings.get(key)
    return default if v is None or not str(v).strip() else str(v).strip()


def whole(settings: dict, source: str, key: str, default: int, low: int, high: int) -> int:
    v = settings.get(key)
    if v is None or not str(v).strip():
        return default
    try:
        n = int(str(v).strip())
    except ValueError:
        raise SettingsError(f"{source}: {key} is not a whole number: {v}") from None
    if n < low or n > high:
        raise SettingsError(f"{source}: {key} must be between {low} and {high}, not {n}")
    return n


def seconds(text, source: str, key: str) -> float:
    """A wait as seconds: 300ms, 3s, 2m, or a bare number of seconds."""
    m = _DURATION.match(str(text))
    if not m:
        raise SettingsError(f"{source}: {key} is not a duration (300ms, 3s): {text}")
    return float(m.group(1)) * {"ms": 0.001, "s": 1.0, "m": 60.0, None: 1.0}[m.group(2)]


def http_address(settings: dict, source: str, default: str) -> str:
    base = pick(settings, "base-url", default)
    if not base.startswith(("http://", "https://")):
        raise SettingsError(f"{source}: base-url must be an http or https address, not {base}")
    return base


class Health:
    """Whether the last call to the source worked. A source that has not been asked yet is up: nothing is fetched at start."""

    def __init__(self, address: str, proxy: str = ""):
        self.address, self.proxy = address, proxy
        self.status, self.at, self.note = "up", datetime.now(timezone.utc), ""

    def up(self) -> None:
        self.status, self.at, self.note = "up", datetime.now(timezone.utc), ""

    def down(self, why: str) -> None:
        self.status, self.at, self.note = "down", datetime.now(timezone.utc), f"{why} (tried again on the next request)"

    def to_dict(self) -> dict:
        host = urllib.parse.urlsplit(self.address).hostname or ""
        out = {"status": self.status, "at": self.at.isoformat(timespec="seconds").replace("+00:00", "Z"), "address": host}
        if self.proxy:
            out["proxy"] = urllib.parse.urlsplit(self.proxy).hostname or ""       # never the proxy's user or password
        if self.note:
            out["note"] = self.note
        return out


class Cache:
    """The newest answers by key: at most `size`, the least recently used leaves first; `fresh` is younger than `ttl` seconds."""

    def __init__(self, size: int, ttl: float, clock=time.monotonic):
        self.size, self.ttl, self.clock = max(1, size), ttl, clock
        self._held: OrderedDict = OrderedDict()
        self._lock = threading.Lock()

    def get(self, key: str):
        """(value, fresh) or None when the key is not held."""
        with self._lock:
            hit = self._held.get(key)
            if hit is None:
                return None
            self._held.move_to_end(key)
            return hit[0], self.clock() - hit[1] < self.ttl

    def put(self, key: str, value) -> None:
        with self._lock:
            self._held[key] = (value, self.clock())
            self._held.move_to_end(key)
            while len(self._held) > self.size:
                self._held.popitem(last=False)

    def clear(self) -> None:
        with self._lock:
            self._held.clear()

    def __len__(self) -> int:
        return len(self._held)


class Web:
    """GET with the source's limits. `settings` are the connector's own: timeout-seconds, max-bytes, user-agent, retries,
    retry-initial, retry-max, retry-factor, retry-jitter, proxy."""

    def __init__(self, source: str, settings: dict, accept: str, timeout: float, max_bytes: int, user_agent: str, retries: int,
                 retry_defaults: tuple[str, str], opener=None, sleep=time.sleep):
        self.source, self.accept, self.timeout, self.max_bytes = source, accept, timeout, max_bytes
        self.user_agent, self.retries, self.sleep = user_agent, retries, sleep
        self.initial = seconds(settings.get("retry-initial") or retry_defaults[0], source, "retry-initial")
        self.longest = seconds(settings.get("retry-max") or retry_defaults[1], source, "retry-max")
        try:
            self.factor = float(settings.get("retry-factor") or 2)
            self.jitter = float(settings.get("retry-jitter") or 0.2)
        except ValueError:
            raise SettingsError(f"{source}: retry-factor and retry-jitter are numbers") from None
        self.proxy = pick(settings, "proxy", "")
        if self.proxy and not self.proxy.startswith(("http://", "https://")):
            raise SettingsError(f"{source}: proxy must be an http or https address")
        if opener is None:
            handlers = [urllib.request.ProxyHandler({"http": self.proxy, "https": self.proxy})] if self.proxy else []
            opener = urllib.request.build_opener(*handlers).open
        self.opener = opener
        self.calls = 0

    def wait(self, attempt: int) -> float:
        """The wait before the given retry (1 is the first): initial x factor^(attempt-1), at most retry-max, spread by the jitter."""
        base = min(self.longest, self.initial * self.factor ** (attempt - 1))
        return max(0.0, base * (1 + self.jitter * (2 * random.random() - 1)))

    def get(self, url: str) -> bytes:
        last = None
        for attempt in range(self.retries + 1):
            if attempt:
                self.sleep(self.wait(attempt))
            try:
                return self._once(url)
            except WebError as e:
                last = e
                if e.permanent:
                    break
        raise last

    def _once(self, url: str) -> bytes:
        host = urllib.parse.urlsplit(url).hostname or ""
        req = urllib.request.Request(url, headers={"User-Agent": self.user_agent, "Accept": self.accept})
        self.calls += 1
        end = time.monotonic() + self.timeout
        try:
            with self.opener(req, timeout=self.timeout) as r:
                body = bytearray()
                while True:
                    chunk = r.read(8192)
                    if not chunk:
                        return bytes(body)
                    body += chunk
                    if len(body) > self.max_bytes:
                        raise WebError(f"the response from {host} is larger than max-bytes ({self.max_bytes})", True)
                    if time.monotonic() > end:
                        raise WebError(f"timed out reading the response from {host}", False)
        except urllib.error.HTTPError as e:
            code = e.code
            e.close()
            raise WebError(f"HTTP {code} from {host}", not (code == 429 or code // 100 == 5), code) from None
        except WebError:
            raise
        except TimeoutError:
            raise WebError(f"timed out after {self.timeout:g} s waiting for {host}", False) from None
        except (urllib.error.URLError, OSError) as e:
            why = getattr(e, "reason", e)
            if isinstance(why, TimeoutError):
                raise WebError(f"timed out after {self.timeout:g} s waiting for {host}", False) from None
            raise WebError(f"{type(why).__name__}: {why}", False) from None

