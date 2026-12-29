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


"""Joining Drishti Events (docs/guides/ADMIN_GUIDE.md "Drishti Events"; the person's side in USER_GUIDE.md "Drishti Events").

Drishti Events carries signals (a selection, a focus) between the applications one person has open. Whether this console joins is
configuration only, the ``events:`` block, OFF by default. Off means exactly as before: no Events button in the top bar, no script for it,
no ticket asked, no connection opened.

On, every page of a signed-in person draws one "Events" button in the top bar (a status dot, a small menu with the person's two switches
SHARE and RECEIVE). The page signs in to the Events server with a token from ``POST /api/events-ticket`` (the signed-in person only):

* ``oidc``: the person's single sign-on ID token, kept at sign-in in an HttpOnly cookie of its own (path ``/api/events-ticket``) while it
  is valid; the Events server accepts the same identity provider (its ``oidc.audience`` = the console's client id). The default when the
  console signs people in with single sign-on (``sign_in: auto``).
* ``ticket``: a five-minute ticket minted by the Drishti server through the Events Java client (``drishti.events.client.*``, the
  application key there). For a console with its own sign-in, and for demonstrations; also when a kept ID token has run out.

Nothing here is kept per person in a global: the settings are the instance's, the token is the request's own cookie or the server's answer.
"""
from __future__ import annotations

import base64
import json
import time
from urllib.parse import urlsplit, urlunsplit

#: the cookie that keeps a person's single sign-on ID token for Events (only when the instance joins and signs in with oidc)
SSO_COOKIE = "drishti_events_sso"
#: where the page asks for its token; the cookie is sent only here
TICKET_PATH = "/api/events-ticket"
#: an ID token closer than this to its end is not handed out (the page would be refused at once)
MARGIN_SECONDS = 30
MODES = ("auto", "oidc", "ticket")


class EventsJoin:
    """The instance's ``events:`` settings, read once. ``enabled`` is true only with a usable WebSocket address."""

    def __init__(self, settings, oidc_enabled: bool = False):
        url = str(settings.get("events.url", "") or "").strip()
        on = str(settings.get("events.enabled", False)).strip().lower() in ("true", "1", "yes", "on")
        self.url = url
        self.problem = ""
        if on and not url.startswith(("wss://", "ws://")):
            self.problem = "events.enabled is true but events.url is not a ws:// or wss:// address; the console does not join"
        self.enabled = on and not self.problem
        mode = str(settings.get("events.sign_in", "auto") or "auto").strip().lower()
        if mode not in MODES:
            mode = "auto"
        self.mode = ("oidc" if oidc_enabled else "ticket") if mode == "auto" else mode

    def switches_url(self) -> str:
        """The Events server's switches address, from its WebSocket address: wss://h/p/events -> https://h/p/api/v1/me/switches."""
        parts = urlsplit(self.url)
        scheme = "https" if parts.scheme == "wss" else "http"
        path = parts.path.rstrip("/")
        if path.endswith("/events"):
            path = path[: -len("/events")]
        return urlunsplit((scheme, parts.netloc, path + "/api/v1/me/switches", "", ""))

    def csp_sources(self) -> str:
        """What the pages' Content-Security-Policy adds to connect-src while joined: the Events server's WebSocket and HTTP origins."""
        if not self.enabled:
            return ""
        parts = urlsplit(self.url)
        http = "https" if parts.scheme == "wss" else "http"
        return f"{parts.scheme}://{parts.netloc} {http}://{parts.netloc}"

    def page(self, me, mode: str = "full") -> dict | None:
        """What the top bar needs to draw the Events button, or None (off, nobody signed in, or a page without the console's chrome)."""
        if not self.enabled or not me or mode not in ("full",):
            return None
        return {"url": self.url, "switches": self.switches_url(), "ticket": TICKET_PATH}


def token_expiry(token: str) -> int:
    """The ``exp`` of a JWT in seconds, read without checking it (the Events server checks it; the console only avoids handing out a dead
    one); 0 when it cannot be read."""
    try:
        payload = token.split(".")[1]
        body = json.loads(base64.urlsafe_b64decode(payload + "=" * (-len(payload) % 4)))
        return int(body.get("exp") or 0)
    except (IndexError, ValueError, TypeError, AttributeError):
        return 0


def kept_sso(cookie: str | None, now: float | None = None) -> dict | None:
    """The kept ID token as the page's answer ``{token, expiresAt}`` while it is valid for more than the margin, else None."""
    if not cookie:
        return None
    exp = token_expiry(cookie)
    if exp - MARGIN_SECONDS <= (time.time() if now is None else now):
        return None
    return {"token": cookie, "expiresAt": exp * 1000}
