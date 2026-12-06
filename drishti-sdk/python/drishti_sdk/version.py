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

"""The product version and the API handshake rule (the HTTP call stays in the console). Standard library only.

The product version is read from its one home, ``.mvn/maven.config`` (``-Drevision=<version>``) of the install; the tag form of
``2.9.11.i5`` is ``v2.9.11.i_5``. The server reports its API version as ``major.minor``: a minor step only adds, a major step may
remove or change. ``drishti_sdk.API`` is a different number: the SDK's own surface level."""
from __future__ import annotations

import re
from pathlib import Path

__all__ = ["API_MAX", "API_MIN", "api_problem", "api_supported", "parse_api", "product", "tag_of"]

#: the lowest and the highest server API this framework's Python speaks (inclusive)
API_MIN: str = "1.0"
API_MAX: str = "1.99"

_CONFIG = Path(".mvn") / "maven.config"
_REVISION = re.compile(r"-Drevision=(\S+)")
_INCREMENT = re.compile(r"\.i(\d+[a-z]?)$")
_API = re.compile(r"^(\d+)\.(\d+)$")


def _root(start: Path | None) -> Path | None:
    """The install root: the nearest folder at or above ``start`` (the SDK's own place by default) that holds the version file."""
    here = (start or Path(__file__)).resolve()
    for folder in (here, *here.parents):
        if (folder / _CONFIG).is_file():
            return folder
    return None


def product(start: Path | None = None, default: str = "dev") -> str:
    """The version in ``.mvn/maven.config`` of the install, or ``default`` when there is none."""
    base = _root(start)
    if base is None:
        return default
    found = _REVISION.search((base / _CONFIG).read_text(encoding="utf-8"))
    return found.group(1) if found else default


def tag_of(version: str) -> str:
    """The release tag of a version: ``v`` plus the version, the increment letter's number set off by an underscore."""
    return "v" + _INCREMENT.sub(lambda m: ".i_" + m.group(1), version)


def parse_api(text: object) -> tuple[int, int] | None:
    """``"1.4"`` as ``(1, 4)``; None for anything that is not ``major.minor``."""
    m = _API.match(str(text or "").strip())
    return (int(m.group(1)), int(m.group(2))) if m else None


def api_supported() -> str:
    """The range in words: ``1.0 to 1.99``."""
    return f"{API_MIN} to {API_MAX}"


def api_problem(api: object, url: str = "the server") -> str | None:
    """Why a server that reports API version ``api`` cannot be used, in one line; None when it can. None or empty: a server older than
    the versioned API."""
    got = parse_api(api)
    low, high = parse_api(API_MIN), parse_api(API_MAX)
    assert low is not None and high is not None
    if got is None:
        if api in (None, ""):
            return (f"the server at {url} reports no API version (it is older than API {API_MIN}): this framework supports API "
                    f"{api_supported()}; use the release of the server, or upgrade the server")
        return f"the server at {url} reports the API version {api!r}, which is not major.minor: this framework supports API {api_supported()}"
    if low <= got <= high:
        return None
    side = "newer" if got > high else "older"
    return (f"the server at {url} speaks API {api}, {side} than this framework supports (API {api_supported()}): "
            f"use the release of the server" + (", or upgrade this framework" if side == "newer" else ", or upgrade the server"))
