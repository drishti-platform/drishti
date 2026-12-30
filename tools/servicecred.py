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
"""The console's service credential for the tools that read ``/public/about`` and ``/public/modules/*``: the server names its modules only to
the console's service identity (sub ``console``, role ``service``) or a signed-in session, so a tool that asks anonymously gets none or a 401
when sign-in is on. The credential is minted exactly as the console does (drishti-console/core/auth.py ``mint_token``: HS256, signed with
the token secret the server and the console share, ``DRISHTI_TOKEN_SECRET``); the secret comes from the environment only, is never written
anywhere and never printed. Standard library only (the SDK harness ships it)."""
from __future__ import annotations

import base64
import hashlib
import hmac
import json
import os
import time

SECRET = "DRISHTI_TOKEN_SECRET"
USER, ROLES = "console", ("service",)


class Refused(Exception):
    """The server did not answer a public module read; the message says in words what to do."""


def secret(env=None) -> str:
    return str((os.environ if env is None else env).get(SECRET) or "").strip()


def _b64(raw: bytes) -> str:
    return base64.urlsafe_b64encode(raw).rstrip(b"=").decode()


def token_as(key: str, user: str, roles, ttl: int = 300) -> str:
    """A token for ``user`` with ``roles``, as the console mints one for a signed-in person (doctor's platform read as the administrator)."""
    head = _b64(json.dumps({"alg": "HS256", "typ": "JWT"}, separators=(",", ":")).encode())
    claims = _b64(json.dumps({"sub": user, "roles": list(roles), "exp": int(time.time()) + ttl}, separators=(",", ":")).encode())
    return f"{head}.{claims}.{_b64(hmac.new(key.encode(), f'{head}.{claims}'.encode(), hashlib.sha256).digest())}"


def token(key: str, ttl: int = 300) -> str:
    return token_as(key, USER, ROLES, ttl)


def headers(env=None) -> dict:
    """The request headers of the service identity; empty when no token secret is configured (the call then goes as a first visitor)."""
    key = secret(env)
    return {"X-Drishti-User": USER, "Authorization": "Bearer " + token(key)} if key else {}


def explain(status: int, path: str, env=None) -> str:
    """In clear words why a public module read was refused (401/403); "" for any other answer."""
    if status not in (401, 403):
        return ""
    if not secret(env):
        return (f"the server refused {path} (HTTP {status}): it names its modules only to the console's service identity or a signed-in "
                f"session, and no service credential is configured here. Set {SECRET} to the server's token secret (the same value the "
                f"server and the console were started with) and run again.")
    return (f"the server refused {path} (HTTP {status}) although {SECRET} is set: it is not the token secret this server runs with. "
            f"Use the value the server and the console were started with.")


def check(status: int, path: str, env=None) -> None:
    """Raises :class:`Refused` with the words of :func:`explain` when the answer is a refusal."""
    why = explain(status, path, env)
    if why:
        raise Refused(why)
