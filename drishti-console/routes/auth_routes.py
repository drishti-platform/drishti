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

"""Sign-in, sign-out and the account page (profile and password change).

Each sign-in opens a session on the server; sign-out (a POST) ends it there, so a copy of the cookie is useless after.
"""
from __future__ import annotations

from urllib.parse import parse_qs, quote

import httpx
from fastapi import APIRouter, Request
from fastapi.responses import JSONResponse, RedirectResponse

from core.backend import BackendError
from core.oidc import COOKIE as OIDC_COOKIE
from core.oidc import TTL as OIDC_TTL
from core.oidc import OidcError
from core.csrf import json_body
from core.events_join import SSO_COOKIE as EVENTS_SSO
from core.events_join import TICKET_PATH as EVENTS_PATH
from core.events_join import seal_sso
from core.nextpath import safe_next
from routes.common import ident, render

router = APIRouter(include_in_schema=False)
NO_STORE = {"Cache-Control": "no-store"}


def _safe_next(target: str | None) -> str:
    return safe_next(target)


@router.get("/login")
async def login_form(request: Request, next: str | None = None, error: str | None = None):
    """The sign-in form. Someone already signed in never sees it: they are sent on (303, so the address of the form is replaced) to the page asked for, else home,
    which is also what Back from the landing page does after a sign-in, since the form is never kept in the browser's cache. No sign-in model changes."""
    me = getattr(request.state, "identity", None)
    if request.app.state.auth.enabled and me is not None and not error:
        target = "/account?must=1" if getattr(me, "must_change", False) else (_safe_next(next) if next else "/")
        return RedirectResponse(target, status_code=303, headers=NO_STORE)
    r = render(request, "auth/login.html", next=_safe_next(next), error=error)
    r.headers.update(NO_STORE)
    return r


@router.post("/login")
async def login(request: Request):
    form = parse_qs((await request.body()).decode(), keep_blank_values=True)
    user = (form.get("user") or [""])[0].strip()
    password = (form.get("password") or [""])[0]
    target = _safe_next((form.get("next") or ["/t"])[0])
    auth = request.app.state.auth
    try:
        profile = await request.app.state.backend.login(user, password, auth.service())
    except BackendError as e:
        from core.busy import fields, problem as busy_problem
        busy = fields(e)
        if busy:                       # busy protection: sign-ins wait a moment; the page counts down and signs in by itself
            if request.headers.get("x-drishti-busy") == "1":
                return busy_problem(e)
            busy["code"] = e.code
            r = render(request, "auth/login.html", status_code=503, next=target, busy=busy, user=user)
            r.headers["Retry-After"] = str(busy["retryAfterSeconds"])
            return r
        msg = {"DRS-6005": "This account is locked after repeated failures. Try again later or ask an administrator."}.get(
            e.code, "Unknown user or wrong password." if e.status in (401, 404) else f"Sign-in unavailable: {e.detail}")
        return render(request, "auth/login.html", status_code=401 if e.status < 500 else 503, next=target, error=msg)
    try:
        session = await _open(request, profile)
    except BackendError as e:
        return render(request, "auth/login.html", status_code=503, next=target, error=f"Sign-in unavailable: {e.detail}")
    r = RedirectResponse("/account?must=1" if profile.get("mustChangePassword") else await _landing(request, profile, target), status_code=303)
    _keep(r, auth, profile, session)
    return r


async def _open(request: Request, profile: dict) -> str:
    """Opens the server's session for a user it has just verified; its id goes into the cookie."""
    auth = request.app.state.auth
    opened = await request.app.state.backend.open_session(profile["username"], auth.session_ttl, auth.service())
    profile["admin"] = bool(opened.get("admin"))         # the server's decision (THIN_CONSOLE_DESIGN.md step S4), kept in the cookie
    return opened["id"]


def _keep(response, auth, profile: dict, session: str | None) -> None:
    response.set_cookie(auth.cookie, auth.session_for(profile, session), httponly=True, samesite="lax", secure=auth.secure_cookie,
                        max_age=auth.session_ttl)


@router.get("/auth/oidc/login")
async def oidc_login(request: Request, next: str = "/t"):
    oidc = request.app.state.oidc
    if not oidc.enabled:
        return RedirectResponse("/login", status_code=303)
    try:
        url, sealed = await oidc.start(str(request.base_url), _safe_next(next))
    except (OidcError, httpx.HTTPError) as e:
        return render(request, "auth/login.html", status_code=503, next=_safe_next(next), error=f"Single sign-on is unavailable: {e}")
    r = RedirectResponse(url, status_code=303)
    r.set_cookie(OIDC_COOKIE, sealed, httponly=True, samesite="lax", secure=request.app.state.auth.secure_cookie, max_age=OIDC_TTL,
                 path="/auth/oidc")
    return r


@router.get("/auth/oidc/callback")
async def oidc_callback(request: Request, code: str = "", state: str = "", error: str = "", error_description: str = ""):
    oidc, auth = request.app.state.oidc, request.app.state.auth
    if error:
        return render(request, "auth/login.html", status_code=401, next="/t", error=f"The sign-in provider said: {error_description or error}")
    try:
        id_token, nonce, target = await oidc.finish(str(request.base_url), request.cookies.get(OIDC_COOKIE), code, state)
        profile = await request.app.state.backend.oidc_login(id_token, nonce, auth.service())
        session = await _open(request, profile)
    except OidcError as e:
        return render(request, "auth/login.html", status_code=401, next="/t", error=str(e))
    except httpx.HTTPError:
        return render(request, "auth/login.html", status_code=503, next="/t", error="The sign-in provider is unavailable.")
    except BackendError as e:
        return render(request, "auth/login.html", status_code=401 if e.status < 500 else 503, next="/t",
                      error=e.detail if e.status < 500 else f"Sign-in unavailable: {e.detail}")
    r = RedirectResponse(await _landing(request, profile, _safe_next(target)), status_code=303)
    r.delete_cookie(OIDC_COOKIE, path="/auth/oidc")
    _keep(r, auth, profile, session)
    events = request.app.state.events
    if events.enabled and events.mode == "oidc":           # Drishti Events: keep the ID token, sealed, for the server-to-server ticket
        r.set_cookie(EVENTS_SSO, seal_sso(id_token, auth.session_secret), httponly=True, samesite="strict", secure=auth.secure_cookie, max_age=auth.session_ttl, path=EVENTS_PATH)
    return r


@router.get("/logout")
async def logout_form(request: Request):
    """Signing out changes state, so it is a POST (the user menu posts it); a link here only asks."""
    if request.state.identity is None or not request.app.state.auth.enabled:
        return RedirectResponse("/", status_code=303)
    return render(request, "auth/logout.html")


@router.post("/logout")
async def logout(request: Request):
    """Signs out of the current server only (sessions on other servers stay): the server ends the session, so a copy of
    the cookie no longer signs anyone in, on any console."""
    auth = request.app.state.auth
    claimed = auth.identity(request.cookies.get(auth.cookie)) if auth.enabled else None
    if claimed is not None and claimed.session:
        try:
            await request.app.state.backend.end_session(claimed.session, auth.service())
        except BackendError:
            pass                                         # already ended, or the server is down: the cookie goes anyway
        auth.forget(user=claimed.user, session=claimed.session)   # every worker of this console drops its check at once (QA3A-04)
        from core import servers
        from routes.api_routes import end_channels

        end_channels(request.app, servers.current(), claimed.user, claimed.session)   # its live channels here end now; other workers' at
        #                                                                                their next session re-check (auth.recheck_seconds)
    r = RedirectResponse("/?signedout=1" if auth.enabled else "/", status_code=303)
    r.delete_cookie(auth.cookie)
    r.delete_cookie(EVENTS_SSO, path=EVENTS_PATH)
    # what pages kept in this browser (a basket, drafts, filters: window.Drishti.key) goes too: the next person starts clean. The theme
    # comes back from the next person's settings (data-user-theme) when they sign in
    r.headers["Clear-Site-Data"] = '"storage"'
    return r


@router.get("/account")
async def account(request: Request, saved: int = 0, error: str = ""):
    me = ident(request)
    try:
        profile = await request.app.state.backend.me(me)
    except BackendError:
        profile = {"username": me.user, "displayName": me.display, "desk": me.desk, "roles": list(me.roles)}
    try:
        aliases = await request.app.state.backend.aliases(me)
    except BackendError:
        aliases = {}
    try:
        tokens = await request.app.state.backend.my_tokens(me)
    except BackendError:
        tokens = []
    try:
        choices = await request.app.state.backend.token_scopes(me)
    except BackendError:
        choices = {"scopes": [], "writeMaxDays": 90}
    return render(request, "account.html", profile=profile, must=me.must_change, saved=bool(saved), error=error,
                  zones=ZONES, aliases=aliases, tokens=tokens, token_scopes=choices, api_base=request.app.state.settings.get("backend.url"))


ZONES = ["America/New_York", "America/Chicago", "America/Toronto", "America/Sao_Paulo", "Europe/London", "Europe/Frankfurt", "Europe/Paris",
         "Europe/Zurich", "Asia/Dubai", "Asia/Kolkata", "Asia/Singapore", "Asia/Hong_Kong", "Asia/Shanghai", "Asia/Tokyo", "Australia/Sydney", "UTC"]


@router.post("/account/settings")
async def save_settings(request: Request):
    """Personal settings from the account page (W21); the server validates every value."""
    me = ident(request)
    form = {k: v[0] for k, v in parse_qs((await request.body()).decode(), keep_blank_values=True).items()}
    changes = {"theme": form.get("theme") or None, "clockZone": form.get("clockZone") or None, "locale": (form.get("locale") or "").strip() or None, "density": form.get("density") or None,
               "flash": form.get("flash") == "on", "landing": form.get("landing") or "/t"}
    if form.get("notifyForm"):                           # the email opt-outs (ARCHITECTURE.md §31, build step 4/6): an unticked box is off
        changes["notify"] = {"email": {e: form.get(f"notify_email_{e}") == "on" for e in ("share", "mention", "reply")}}
    if form.get("searchLimit", "").isdigit():
        changes["searchLimit"] = int(form["searchLimit"])
    try:
        await request.app.state.backend.patch_settings(changes, me)
    except BackendError as e:
        return RedirectResponse(f"/account?error={quote(e.detail)}#settings", status_code=303)
    request.app.state.user_settings.forget(me.user, request)
    return RedirectResponse("/account?saved=1#settings", status_code=303)


async def _landing(request: Request, profile: dict, target: str) -> str:
    """Where to go after signing in: the page asked for, or the user's chosen landing page when none was. The role Homes (Your Home, ``/home``)
    are opt-in: a person reaches them from Home's picker or sets ``/home`` as their landing page."""
    if target != "/t":
        return target
    who = request.app.state.auth.identity_for(profile)
    try:
        return _safe_next((await request.app.state.backend.settings(who)).get("landing") or "/t")
    except Exception:  # noqa: BLE001 - a missing landing page never blocks a sign-in
        return target


@router.post("/account/password")
async def change_password(request: Request):
    body = await json_body(request)
    me = ident(request)
    try:
        profile = await request.app.state.backend.change_password(body.get("current", ""), body.get("next", ""), me)
    except BackendError as e:
        return JSONResponse({"code": e.code, "detail": e.detail}, status_code=e.status)
    r = JSONResponse({"ok": True})
    auth = request.app.state.auth
    if auth.enabled:
        auth.forget(session=me.session)                  # the next request reads the cleared "change your password" flag
        _keep(r, auth, profile, me.session)
    return r
