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

"""`drishti.py doors`: every door of every installed module opens, for every kind of person (docs/architecture/KERNEL_AND_MODULES.md, "Doors").

A door is a way a person reaches a module: its landing (the switcher entry and ``MODULE <id>``), its Home (the page under ``/home/`` named by its id, and the View as row),
its lens (the lens's Home), the top-bar menu entries and Home cards that point into it, its command words and its playgrounds. This check asks
the running stack, as each person, for the doors it offers and then OPENS every one, the way a click would:

* every landing and Home address answers a page (no redirect to ``/?home=none``, ``/modules?open=`` or ``/t?error=``); a Home page names the
  Home it was asked for;
* the administrator's actions on every Home: ``viewas <id>`` answers that Home, the Home's layout is accepted, and back to their own;
* every lens that names a Home shows it on ``/home``; the person's own lens is put back afterwards;
* every link on each landing and Home page (menus, cards, tables) answers, and none is a dead ``#``;
* every command word of every module, through the command line (``/go?q=<WORD> <GO>``), lands on a page and not on a refusal;
* ``PLAY`` and ``PLAY <MEASURE>`` for the playgrounds the modules declare;
* the server's doors table (``GET /api/v1/modules/doors``): a declared door with no address is red, two modules naming one playground measure
  is red, and a door whose module's data could not be told (``unknown``: a source failed or ran out of time) is red.

A door the server offered a person (their landing, Home, word, menu entry or card) that answers HTTP 403 is red; a link the console drew disabled
because the server closes its address to the person (``span.link-off`` with the server's words, core/closed_links.py) is not-for-you, green. Without the token secret the
administrator's pass runs as the real administrator and changes nothing of theirs: no View as, no Home layout, no lens switch (said, skipped);
a list the server refuses (HTTP 401 from /api/v1/modules without the secret) is red, said plainly: a door never checked is never a pass.

People: the administrator (the development administrator, or DRISHTI_SEED_USERNAME / DRISHTI_SEED_PASSWORD), and with the token secret two
short-lived check accounts it makes and removes again: one with an ordinary role (``--role``) and one entitled to no module, so a door a person
may not use is proved to answer the gate's words and never a blank or a dead click. Module-agnostic: it enumerates what the server answers, no
per-module list. Any red fails the run (exit 1); ``--json`` writes the whole table (module x kind x person x state x HTTP) and its warnings.
A lens of a module that is on which the lens list leaves out (``drishti.lenses``, a distribution's ``lenses: offered``) is a warning, never a
red: the list wins, so the lens is not offered (read from the bootstrap with the token secret; skipped without it).
Standard library only (the browser half, ``--browser``, needs Playwright and says skipped when it is not there).
"""
from __future__ import annotations

import argparse
import html
import html.parser
import http.cookiejar
import json
import os
import pathlib
import re
import secrets
import sys
import urllib.error
import urllib.parse
import urllib.request

HERE = pathlib.Path(__file__).resolve().parent
#: where a dead click lands: the product's Home after a refused Home, My modules, or the command line's refusal
DEAD_ENDS = (re.compile(r"[?&]home=none\b"), re.compile(r"/modules\?open="), re.compile(r"/t\?error="), re.compile(r"/playgrounds\?missing="))   # the last: PLAY <MEASURE> nothing opens
#: a console page that is the error page or the sign-in form, not the door's page
#: the error page's marks; a title counts only as the document's own (the first one, in the head): a chart's SVG tooltip on a working page
#: (Health's "3 errors" in a minute) is not the page's title
ERROR_PAGE = re.compile(r"There is no page|data-error-page", re.I)
ERROR_TITLE = re.compile(r"(?:Error|Not found)", re.I)


def error_page(body: str) -> bool:
    """Whether a page is the console's error page: its marks, or the document's own title saying Error or Not found."""
    if ERROR_PAGE.search(body):
        return True
    head = body.split("</head>", 1)[0] if "</head>" in body else ""
    m = re.search(r"<title>([^<]*)</title>", head, re.I)
    return bool(m and ERROR_TITLE.search(m.group(1)))
CHECK_PREFIX = "doors-check-"
ADMIN_USER = "drishti-dev-admin"


class Opener:
    """One person's console session (a cookie jar) and their server token; every call direct (no proxy)."""

    def __init__(self, console: str, server: str, user: str, roles=(), secret: str = ""):
        self.console, self.server, self.user, self.roles, self.secret = console.rstrip("/"), server.rstrip("/"), user, tuple(roles), secret
        self.jar = http.cookiejar.CookieJar()
        self.op = urllib.request.build_opener(urllib.request.ProxyHandler({}), urllib.request.HTTPCookieProcessor(self.jar))
        self.csrf = ""
        self.landed = ""

    def _token(self) -> dict:
        if not self.secret:
            return {}
        sys.path.insert(0, str(HERE))
        import servicecred
        return {"X-Drishti-User": self.user, "Authorization": "Bearer " + servicecred.token_as(self.secret, self.user, self.roles or ("*",), 600)}

    def call(self, url: str, data: bytes | None = None, headers: dict | None = None, method: str | None = None, timeout: float = 120):
        """(status, final URL, body text); status 0 when nothing answers."""
        req = urllib.request.Request(url, data=data, headers=headers or {}, method=method)
        try:
            with self.op.open(req, timeout=timeout) as r:
                return r.status, r.geturl(), r.read().decode("utf-8", "replace")
        except urllib.error.HTTPError as e:
            return e.code, e.geturl() or url, (e.read().decode("utf-8", "replace") if e.fp else "")
        except (OSError, ValueError) as e:
            return 0, url, str(e)

    def api(self, path: str, body=None, method: str | None = None):
        """The server's API as this person: (status, JSON or None)."""
        h = {**self._token(), **({"Content-Type": "application/json"} if body is not None else {})}
        c, _, b = self.call(self.server + path, None if body is None else json.dumps(body).encode(), h, method)
        try:
            return c, json.loads(b) if b else None
        except ValueError:
            return c, None

    def page(self, path: str):
        c, url, b = self.call(self.console + path)
        m = re.search(r'<meta name="csrf-token" content="([^"]*)"', b)
        if m:
            self.csrf = m.group(1)
        return c, url, b

    def post(self, path: str, body: dict | None = None, form: dict | None = None):
        h = {"X-CSRF-Token": self.csrf, "Origin": self.console, "Referer": self.console + "/home"}
        if form is not None:
            data = urllib.parse.urlencode({**form, "csrf_token": self.csrf}).encode()
            h["Content-Type"] = "application/x-www-form-urlencoded"
        else:
            data = json.dumps(body or {}).encode()
            h["Content-Type"] = "application/json"
        return self.call(self.console + path, data, h)

    def sign_in(self, password: str) -> str | None:
        """None when signed in, else why not."""
        self.page("/login")
        c, url, b = self.call(self.console + "/login", urllib.parse.urlencode({"user": self.user, "password": password, "next": "/home"}).encode())
        if c >= 400 or ("/login" in url and "password" in b.lower()):
            return f"{self.user} could not sign in to the console (HTTP {c})"
        self.page("/home")
        return None


class Links(html.parser.HTMLParser):
    """Every ``a[href]`` of a page, with whether it sits in the top bar's menus (``nav``) and its text; and every link the console drew
    disabled because the server closes its address to the person (``span.link-off``, its words in ``data-why``: core/closed_links.py)."""

    def __init__(self):
        super().__init__()
        self.out, self._nav, self._a = [], 0, None
        self.off: list[dict] = []

    def handle_starttag(self, tag, attrs):
        a = dict(attrs)
        if tag in ("nav", "header"):
            self._nav += 1
        if tag == "span" and "link-off" in (a.get("class") or "").split():
            self.off.append({"why": a.get("data-why") or "", "nav": self._nav > 0, "text": (a.get("title") or "")[:80]})
        if tag == "a" and "href" in a:
            self._a = {"href": a.get("href") or "", "nav": self._nav > 0, "text": "", "disabled": "aria-disabled" in a or "data-disabled" in a,
                       "role": a.get("role") or "", "js": any(k.startswith("data-") and k not in ("data-module",) for k in a),
                       "target": a.get("target") or "", "rel": (a.get("rel") or "").split(), "external": "data-external" in a}
            self.out.append(self._a)

    def handle_endtag(self, tag):
        if tag in ("nav", "header") and self._nav:
            self._nav -= 1
        if tag == "a":
            self._a = None

    def handle_data(self, data):
        if self._a is not None:
            self._a["text"] = (self._a["text"] + " " + data.strip()).strip()[:80]


def outside_fault(a: dict) -> str:
    """Why a link out of Drishti is not drawn as one ('' when it is): it is https, opens in a new tab with ``rel="noopener noreferrer"``, and
    says so (``data-external``: the icon and the words "opens outside Drishti"). Never an internal-looking link."""
    href = a.get("href") or ""
    if not href.startswith("https://"):
        return "a link out of Drishti that is not https"
    if a.get("target") != "_blank" or not {"noopener", "noreferrer"} <= set(a.get("rel") or []):
        return 'a link out of Drishti that does not open in a new tab with rel="noopener noreferrer"'
    if not a.get("external") and "opens outside Drishti" not in (a.get("text") or ""):
        return "a link out of Drishti drawn as an internal link (no icon, no words)"
    return ""


class Table:
    """The doors table: one row per door per person, red or green."""

    def __init__(self):
        self.rows: list[dict] = []

    def add(self, person: str, module: str, kind: str, door: str, address: str, ok: bool, http: int = 0, why: str = "", state: str = "open",
            landed: str = ""):
        self.rows.append({"person": person, "module": module, "kind": kind, "door": door, "address": address, "state": state,
                          "http": http, "landed": landed, "ok": bool(ok), "why": "" if ok else why})
        return ok

    def reds(self) -> list[dict]:
        return [r for r in self.rows if not r["ok"]]

    def warnings(self) -> list[dict]:
        """The rows that are told, never a red: a lens of a module that is on which the lens list leaves out."""
        return [r for r in self.rows if r["ok"] and str(r["state"]).startswith("warning")]


def dead_end(url: str, asked: str = "/home") -> str:
    """The dead end a final URL is, or ''. The product's landing (``/?home=none``) is a dead end only for an address that asked for a Home."""
    for rx in DEAD_ENDS:
        if rx is DEAD_ENDS[0] and not re.match(r"^/(home(/|$|\?)|go\?q=MODULE)", asked):
            continue
        if rx.search(url):
            return urllib.parse.unquote(url.split("://", 1)[-1].split("/", 1)[-1])[:220]
    return ""


#: the gate's own sentence for a door that is not this person's (said in words: the door is "not-for-you", never a dead click)
GATE_WORDS = re.compile(r"may not open|not available to you|is not yours|not entitled|ask your administrator|There is no page for", re.I)


def opened(o: Opener, address: str, want_home: str = "", person_admin: bool = True, offered: bool = True) -> tuple[bool, int, str]:
    """Opens an address as a click would (redirects followed): (ok, status, why). For a person who is not an administrator, a command
    refused in the gate's words is a door that is not theirs, said: ``why`` then starts with ``not-for-you:`` and ok is True. An HTTP 403 is
    that only for a door the person was NOT offered (``offered=False``); a door the server offered them (a landing, Home, word, menu entry or
    card of their own) that answers 403 is red: the offer and the gate disagree."""
    c, url, body = o.page(address)
    o.landed = url.replace(o.console, "")
    if c == 403:
        words = re.sub(r"\s+", " ", re.sub(r"<[^>]+>", " ", body))[:160].strip()
        if not offered and not person_admin:
            return True, c, "not-for-you: " + words
        return False, c, f"HTTP 403 on a door this person was offered: {words}"
    if address.startswith("/go?") and re.search(r"/s\?words=", url):
        return False, c, f"the command was not understood: it became a search of the words ({o.landed[:120]})"
    if c != 200:
        return False, c, f"HTTP {c} at {url.replace(o.console, '')}: {re.sub(r'<[^>]+>', ' ', body)[:200].strip()}"
    if (d := dead_end(url, address)):
        words = urllib.parse.unquote_plus(url.split("error=", 1)[1]) if "error=" in url else ""
        if not person_admin and words and GATE_WORDS.search(words):
            return True, c, "not-for-you: " + words[:200]
        return False, c, f"landed on /{d}"
    if "/login" in urllib.parse.urlparse(url).path:
        return False, c, "landed on the sign-in page"
    if error_page(body):
        return False, c, "the page is the error page"
    if want_home:
        m = re.search(r'data-role-home="([^"]*)"', body)
        if not m or m.group(1) != want_home:
            return False, c, f"the page shows the Home {m.group(1) if m else '(none)'}, not {want_home}"
    return True, c, ""


def mine(o: Opener) -> dict:
    c, d = o.api("/api/v1/modules")
    return d if c == 200 and isinstance(d, dict) else {}




def home_owner(home: str, modules: list[str]) -> str:
    """The module a Home is named after, else 'core' (a role Home; the table names it by its id)."""
    return home if home in modules else "core"


def home_data(page: str) -> dict:
    """The Home's ViewModel the page carries (``#role-home-data``), or {}."""
    m = re.search(r'id="role-home-data"[^>]*data-home="([^"]*)"', page) or re.search(r'data-home="([^"]*)"[^>]*id="role-home-data"', page)
    try:
        return json.loads(html.unescape(m.group(1))) if m else {}
    except ValueError:
        return {}


def commands_in(node, out: list) -> list:
    """The commands a Home's panels run when clicked (their ``open`` actions and figure events: ``command`` / ``cmd`` values)."""
    if isinstance(node, dict):
        for k, v in node.items():
            if k in ("command", "cmd") and isinstance(v, str) and v.strip() and v.strip() not in out:
                out.append(v.strip())
            else:
                commands_in(v, out)
    elif isinstance(node, list):
        for v in node:
            commands_in(v, out)
    return out


class Who:
    """The person a pass is for: their label in the table and whether they are an administrator."""

    def __init__(self, label: str, admin: bool, mutate: bool = True):
        self.label, self.admin, self.mutate = label, admin, mutate     # mutate: may change their View as, layouts and lens (a check account)


def add_open(o: Opener, t: Table, who: Who, module: str, kind: str, door: str, address: str, want_home: str = "") -> bool:
    ok, c, why = opened(o, address, want_home, who.admin)
    state = "not-for-you" if ok and why.startswith("not-for-you") else "open"
    return t.add(who.label, module, kind, door, address, ok, c, why, state, o.landed)


def unlisted(who: Who, t: Table, what: str, path: str, c: int) -> None:
    """A list the server would not give (its doors are then never opened): red, said plainly, never a pass."""
    cause = "the token secret is missing (DRISHTI_TOKEN_SECRET)" if c == 401 else "the server refused or did not answer"
    t.add(who.label, "core", "list", what, "GET " + path, False, c, f"could not list the {what} (HTTP {c}: {cause}): none of their doors was checked")


def check_person(o: Opener, who: Who, t: Table, lenses: list[str], lens_specs: dict) -> None:
    c, got = o.api("/api/v1/modules")
    if c != 200 or not isinstance(got, dict):
        unlisted(who, t, "modules", "/api/v1/modules", c)
        got = {}
    mods = [m for m in got.get("modules") or [] if m.get("id") != "core"]
    ids = [m["id"] for m in mods]
    # landing: the switcher entry and the word MODULE <id>
    for m in mods:
        land = m.get("landing")
        if land:
            add_open(o, t, who, m["id"], "landing", m["id"], land, land.split("/home/", 1)[1] if land.startswith("/home/") else "")
        add_open(o, t, who, m["id"], "word", "MODULE " + m["id"], "/go?q=" + urllib.parse.quote(f"MODULE {m['id']} <GO>"))
    # home: every Home offered, its address, its layout, and the administrator's View as
    c, hd = o.api("/api/v1/homes")
    if c != 200 or not isinstance(hd, dict):
        unlisted(who, t, "Homes", "/api/v1/homes", c)
    offered = (hd or {}).get("homes") or [] if c == 200 and isinstance(hd, dict) else []
    viewas = who.admin and len(offered) > 1 and who.mutate
    clicks: dict[str, list[str]] = {}
    for h in offered:
        hid = h.get("home") or ""
        mod = home_owner(hid, ids)
        if not add_open(o, t, who, mod, "home", hid, "/home/" + urllib.parse.quote(hid), hid):
            continue
        _, _, page = o.page("/home/" + urllib.parse.quote(hid))
        data = home_data(page)
        clicks[hid] = commands_in(data.get("view") or {}, [])
        if viewas:
            c, _, b = o.post("/api/home/state", {"action": "viewas", "panel": hid, "keys": []})
            try:
                ans = json.loads(b)
            except ValueError:
                ans = {}
            got_home = ans.get("home") if isinstance(ans, dict) else None
            t.add(who.label, mod, "viewas", hid, "POST /api/home/state viewas " + hid, c == 200 and got_home == hid, c,
                  f"HTTP {c}: {(ans.get('detail') if isinstance(ans, dict) else '') or b[:160]}" if c != 200 else f"answered the Home {got_home}")
        for lay in (data.get("layouts") or [])[:4] if who.mutate else []:
            c, _, b = o.call(o.console + "/api/home/state?home=" + urllib.parse.quote(hid), json.dumps({"action": "layout", "panel": lay, "keys": [hid]}).encode(),
                             {"Content-Type": "application/json", "X-CSRF-Token": o.csrf, "Origin": o.console})
            t.add(who.label, mod, "layout", f"{hid}:{lay}", "POST /api/home/state layout " + lay, c == 200, c, f"HTTP {c}: {b[:160]}")
        if data.get("layout") and (data.get("layouts") or []) and data["layout"] != (data.get("layouts") or [None])[-1]:
            o.call(o.console + "/api/home/state?home=" + urllib.parse.quote(hid), json.dumps({"action": "layout", "panel": data["layout"], "keys": [hid]}).encode(),
                   {"Content-Type": "application/json", "X-CSRF-Token": o.csrf, "Origin": o.console})       # the person's own pick back
    if viewas:
        c, _, b = o.post("/api/home/state", {"action": "viewas", "panel": "", "keys": []})
        t.add(who.label, "core", "viewas", "(own Home)", "POST /api/home/state viewas ''", c == 200, c, b[:160])
    # what a Home's panels run when clicked (an open button, a figure's event): through the command line, as the page does
    ran: set[str] = set()
    for hid, cmds in clicks.items():
        for cmd in cmds[:60]:
            if cmd not in ran:                     # a command many Homes share (a panel of the kernel's library) is asked once
                ran.add(cmd)
                add_open(o, t, who, home_owner(hid, ids), "card", f"{hid}: {cmd}", "/go?q=" + urllib.parse.quote(cmd))
    if not who.mutate:
        t.add(who.label, "core", "viewas", "(skipped)", "-", True, 0, state="skipped: no token secret, so no check administrator: the real "
              "administrator's View as, Home layouts and lens are never changed (their Homes, links, words and playgrounds are still opened)")
        lenses = []
    # lens: a lens whose file names a Home shows that Home on /home; the person's own lens is put back
    _, _, page = o.page("/home")
    before = next((x.get("id") for x in page_lenses(page) if x.get("current")), None)
    for name in lenses:
        want = str(((lens_specs.get(name) or {}).get("home") or {}).get("home") or "")
        owner = name if name in ids else next((m for m in ((lens_specs.get(name) or {}).get("modules") or []) if m in ids), "core")
        c, url, b = o.post("/lens/" + urllib.parse.quote(name), form={})
        if c != 200 or dead_end(url, "/lens"):
            t.add(who.label, owner, "lens", name, "POST /lens/" + name, False, c, f"HTTP {c} {dead_end(url, '/lens') or b[:120]}", landed=url.replace(o.console, ""))
            continue
        _, url, page = o.page("/home")
        m = re.search(r'data-role-home="([^"]*)"', page)
        shown = m.group(1) if m else ""
        if want and want not in [h.get("home") for h in offered]:
            t.add(who.label, owner, "lens", name, f"/lens/{name} then /home", True, 200, state="not-for-you: the lens's Home is not offered to this person",
                  landed=url.replace(o.console, ""))
        elif want:
            t.add(who.label, owner, "lens", name, f"/lens/{name} then /home", shown == want, 200, f"/home shows {shown or '(no Home)'}, the lens names {want}",
                  landed=url.replace(o.console, ""))
        else:
            t.add(who.label, owner, "lens", name, f"/lens/{name} then /home", True, 200, landed=url.replace(o.console, ""))
    if lenses:
        o.post("/lens/" + urllib.parse.quote(before) if before else "/lens/leave", form={})
    # words and playgrounds of every module the person has
    for mid in ids:
        c, wd = o.api(f"/api/v1/modules/{urllib.parse.quote(mid)}/commands")
        if c != 200:
            unlisted(who, t, f"words of {mid}", f"/api/v1/modules/{mid}/commands", c)
        for f in (wd or {}).get("functions") or [] if c == 200 and isinstance(wd, dict) else []:
            w = str(f.get("word") or "")
            if w:
                kind = "playground" if str(f.get("opens") or "").startswith("page:play") or "PLAY" in w else "word"
                add_open(o, t, who, mid, kind, w, "/go?q=" + urllib.parse.quote(f"{w} <GO>"))
    # links: every link on each landing and Home page (top-bar menus, cards, tables)
    seen: set[str] = set()
    pages = [m["landing"] for m in mods if m.get("landing")] + ["/home/" + h["home"] for h in offered if h.get("home") in ids] + ["/home"]
    for src in pages:
        _, url, body = o.page(src)
        p = Links()
        p.feed(body)
        for a in p.off:                            # drawn disabled: OK with the server's words, red without them
            t.add(who.label, module_of(src, ids) or "core", "menu" if a["nav"] else "card", a["why"][:60] or "(disabled link)", src + " span.link-off",
                  bool(a["why"]), 0, "a link drawn disabled with no reason (data-why)", "not-for-you: " + a["why"] if a["why"] else "open")
        for a in p.out:
            href = a["href"].strip()
            if href in ("#", "") and not a["js"] and not a["disabled"] and a["role"] != "button":
                t.add(who.label, module_of(src, ids) or "core", "menu" if a["nav"] else "card", a["text"] or "(no text)", src + ' a[href="#"]', False, 0,
                      "a dead link: its href is # and nothing handles it")
                continue
            if href.startswith(("http://", "https://", "//")):
                why = outside_fault(a)
                t.add(who.label, module_of(src, ids) or "core", "menu" if a["nav"] else "card", a["text"] or href, href, not why, 0,
                      f"{why} (from {src})", "open: opens outside Drishti" if not why else "open")
                continue
            if not href.startswith("/") or href in seen or skip_link(href):
                continue
            seen.add(href)
            ok, c, why = opened(o, href, "", who.admin)
            t.add(who.label, module_of(href, ids) or module_of(src, ids) or "core", "menu" if a["nav"] else "card", a["text"] or href, href, ok, c,
                  f"{why} (from {src})", "not-for-you" if ok and why.startswith("not-for-you") else "open", o.landed)


def server_doors(o: Opener, who: Who, t: Table) -> None:
    """The server's doors table as this person (``GET /api/v1/modules/doors``, ModuleDoors): a door a module declares that has no address
    (``missing``) is red with the server's reason and fix; two modules naming one playground measure (``PLAY <MEASURE>`` cannot tell which)
    is red (a lens the lens list hides is told by :func:`hidden_lenses`). Skipped, said once, on a server without the table."""
    c, d = o.api("/api/v1/modules/doors")
    if c == 404:
        t.add(who.label, "core", "doors-table", "/api/v1/modules/doors", "GET /api/v1/modules/doors", True, c, state="skipped: no doors table here (HTTP 404)")
        return
    if c != 200 or not isinstance(d, dict):
        unlisted(who, t, "doors table", "/api/v1/modules/doors", c)
        return
    rows = [r for r in d.get("doors") or [] if isinstance(r, dict)]
    for r in rows:
        if r.get("state") == "missing":
            t.add(who.label, str(r.get("module")), str(r.get("kind")), str(r.get("id")), "GET /api/v1/modules/doors", False, c,
                  f"declared but has no address: {r.get('reason') or ''}" + (f" (fix: {r['fix']})" if r.get("fix") else ""), "missing")
        elif r.get("state") == "unknown":                        # whether the module has data could not be told: never a pass
            t.add(who.label, str(r.get("module")), str(r.get("kind")), str(r.get("id")), "GET /api/v1/modules/doors", False, c,
                  f"unknown: {r.get('reason') or 'whether the module has data could not be told'}", "unknown")
    for measure, mods in play_clashes(rows).items():
        t.add(who.label, ",".join(mods), "playground", "PLAY " + measure, "GET /api/v1/modules/doors", False, c,
              f"PLAY {measure} is ambiguous: the modules {', '.join(mods)} each name the measure {measure}")


def play_clashes(rows: list[dict]) -> dict[str, list[str]]:
    """{measure: the modules naming it} for every playground measure more than one module declares (the doors table's playground rows)."""
    by: dict[str, list[str]] = {}
    for r in rows:
        if r.get("kind") == "playground" and r.get("module") and r.get("id"):
            mods = by.setdefault(str(r["id"]).upper(), [])
            if str(r["module"]) not in mods:
                mods.append(str(r["module"]))
    return {m: sorted(v) for m, v in by.items() if len(v) > 1}


def page_lenses(page: str) -> list[dict]:
    """The lenses the top bar's switcher offers on a page (``data-lenses``)."""
    m = re.search(r'data-lenses="([^"]*)"', page)
    try:
        got = json.loads(html.unescape(m.group(1))) if m else []
    except ValueError:
        got = []
    return [x for x in got if isinstance(x, dict) and x.get("id")]


def module_of(address: str, ids: list[str]) -> str:
    m = re.match(r"^/(?:m|home)/([a-z0-9_]+)", address)
    return m.group(1) if m and m.group(1) in ids else ""


def skip_link(href: str) -> bool:
    """Links that change state, sign out, download, or leave the console: never followed by a check."""
    path = href.split("?", 1)[0]
    return bool(re.match(r"^/(logout|signout|static/|vendor/|api/|lens/|home/landing/|theme|admin/.*/(delete|remove)|download|export)", path)) or \
        path.endswith((".xlsx", ".csv", ".zip", ".pdf", ".png", ".svg", ".js", ".css"))


def playgrounds(o: Opener, who: Who, t: Table, measures: list[str]) -> None:
    """PLAY alone lists the playgrounds; PLAY <MEASURE> opens one (each measure asked for)."""
    for q in ["PLAY"] + [f"PLAY {m}" for m in measures]:
        add_open(o, t, who, "core", "playground", q, "/go?q=" + urllib.parse.quote(q + " <GO>"))


def make_person(admin: Opener, user: str, roles: list[str]) -> str:
    """A short-lived check account (removed at the end); its password, never printed."""
    pw = secrets.token_urlsafe(18) + "aA1!"
    admin.api("/api/v1/admin/users/" + user, method="DELETE")
    c, d = admin.api("/api/v1/admin/users", {"username": user, "displayName": "Doors check", "email": "", "desk": "", "roles": roles, "enabled": True,
                                             "password": pw, "mustChangePassword": False})
    if c not in (200, 201):
        raise RuntimeError(f"the check account {user} could not be made: HTTP {c} {str(d)[:200]}")
    return pw


def distribution(o: Opener) -> dict:
    """The distribution as the console's own bootstrap has it (read with the service identity), or {} without the token secret."""
    if not o.secret:
        return {}
    sys.path.insert(0, str(HERE))
    import servicecred
    c, _, b = o.call(o.server + "/api/v1/console/bootstrap", headers=servicecred.headers({"DRISHTI_TOKEN_SECRET": o.secret}))
    try:
        d = json.loads(b) if c == 200 else {}
    except ValueError:
        d = {}
    return d.get("distribution") or {} if isinstance(d, dict) else {}


def lens_specs(o: Opener, dist: dict | None = None) -> dict:
    """{lens: its file as the server resolves it}, or {} without the token secret."""
    return (((distribution(o) if dist is None else dist).get("lenses") or {}).get("specs")) or {}


def hidden_lenses(t: Table, dist: dict, secret: bool) -> None:
    """A lens of a module that is on which the lens list (drishti.lenses, a distribution's lenses: offered) leaves out: the list wins, so the lens
    is not offered and a direct /lens/<name> answers as for any lens the server does not offer. A warning row each, never a red."""
    if not secret:
        t.add("admin", "core", "lens-list", "hidden lenses", "-", True, 0, state="skipped: no token secret, so the lenses the list hides are not read")
        return
    did = str(dist.get("id") or "")
    source = f"drishti.lenses (distribution {did})" if did and not dist.get("all") else "drishti.lenses"
    for name in ((dist.get("lenses") or {}).get("hidden") or []):
        t.add("admin", str(name), "lens", str(name), "/lens/" + urllib.parse.quote(str(name)), True, 0, state=f"warning: hidden by the lens list {source}")
    for line in ((dist.get("lenses") or {}).get("notices") or []):   # "Lens X is listed but its module is not installed" (or switched off)
        name = str(line).split()[1] if len(str(line).split()) > 1 else str(line)
        t.add("admin", name, "lens", name, "/lens/" + urllib.parse.quote(name), True, 0, state=f"warning: {line} ({source})")


def help_pass(o: Opener, who: Who, t: Table, everyone: dict | None) -> dict | None:
    """The Help rows (tools/doors_help.py) for one person; their targets, or None when this console offers none (said once, skipped)."""
    import doors_help
    c, doc = doors_help.targets(o)
    if doc is None:
        t.add(who.label, "help", "help-pages", "targets", "/help/api/targets", True, c, state=f"skipped: no Help targets here (HTTP {c})")
        return None
    doors_help.rows(o, who, t, doc, everyone)
    return doc


def devsecrets_pw() -> str:
    """The development administrator's password (tools/launch/devsecrets.py)."""
    sys.path.insert(0, str(HERE / "launch"))
    import devsecrets
    return devsecrets.DEV["DRISHTI_SEED_PASSWORD"]


def run(console: str, server: str, role: str = "", secret: str = "", password: str = "", user: str = "", measures=(), people=("admin", "role", "none"),
        keep: bool = False, hot: str = "") -> Table:
    t = Table()
    everyone = None
    admin = Opener(console, server, user or ADMIN_USER, ("admin",), secret)
    why = admin.sign_in(password)
    if why:
        t.add("admin", "core", "sign-in", admin.user, "/login", False, 0, why)
        return t
    dist = distribution(admin)
    specs = lens_specs(admin, dist)
    hidden_lenses(t, dist, bool(secret))
    role = site_role(admin, role) if secret else role
    made = []
    try:
        # the administrator's pass runs as a fresh check administrator when the token secret is there: no start Home chosen, nothing viewed as,
        # so the lens's Home applies and the real administrator's own Home state is never touched
        a_op = admin
        if secret and "admin" in people:
            name = CHECK_PREFIX + "admin"
            pw = make_person(admin, name, ["admin"])
            made.append(name)
            a_op = Opener(console, server, name, ("admin",), secret)
            why = a_op.sign_in(pw)
            if why:
                t.add("admin", "core", "sign-in", name, "/login", False, 0, why)
                a_op = admin
        if "admin" in people:
            _, _, page = a_op.page("/home")
            a = Who("admin", True, a_op is not admin)       # the real administrator (no token secret): nothing of theirs is changed
            check_person(a_op, a, t, [x["id"] for x in page_lenses(page)], specs)
            server_doors(a_op, a, t)
            playgrounds(a_op, a, t, list(measures))
            everyone = help_pass(a_op, a, t, None)
            if hot and everyone is not None:
                import doors_help
                doors_help.hot(admin, a_op, a, t, hot)
        for kind in people:
            if kind == "admin":
                continue
            label = f"role:{role}" if kind == "role" else "no-role"
            if not secret:
                t.add(label, "core", "sign-in", kind, "-", True, 0, state="skipped: no token secret, so no check account")
                continue
            roles = [role] if kind == "role" and role else []
            name = CHECK_PREFIX + ("role" if kind == "role" else "none")
            pw = make_person(admin, name, roles)
            made.append(name)
            o = Opener(console, server, name, roles or ("doors-check-none",), secret)
            why = o.sign_in(pw)
            if why:
                t.add(label, "core", "sign-in", name, "/login", False, 0, why)
                continue
            _, _, page = o.page("/home")
            w = Who(label, False)
            check_person(o, w, t, [x["id"] for x in page_lenses(page)], specs)
            server_doors(o, w, t)
            playgrounds(o, w, t, list(measures))
            help_pass(o, w, t, everyone)
            # a door of a module this person does not have: the gate's words, never a blank page or a dead click
            theirs = {m["id"] for m in mine(o).get("modules") or []}
            for m in mine(admin).get("modules") or []:
                if m["id"] not in theirs and m["id"] != "core" and m.get("landing"):
                    c, url, body = o.page(m["landing"])
                    words = urllib.parse.unquote_plus(url.split("error=", 1)[1]) if "error=" in url else ""
                    t.add(label, m["id"], "landing", m["id"], m["landing"], c == 403 or bool(GATE_WORDS.search(words)) or "/modules?open=" in url, c,
                          f"HTTP {c} at {url.replace(console, '')}: a module this person does not have answers the gate's words", "not-for-you",
                          url.replace(console, ""))
    finally:
        if not keep:
            for name in made:
                c, _ = admin.api("/api/v1/admin/users/" + name, method="DELETE")
                if c not in (200, 204, 404):            # a check account left behind (one of them is an administrator) is a red row
                    t.add("admin", "core", "cleanup", name, "DELETE /api/v1/admin/users/" + name, False, c,
                          f"HTTP {c}: the check account {name} was not deleted; delete it by hand")
    return t


#: the ordinary role the second check person holds when none is named: the first of these the site defines (DRISHTI_DOORS_ROLE names another)
ORDINARY_ROLES = ("risk-manager", "market-risk", "analyst", "viewer")


def role_of(env=None) -> str:
    """The ordinary role named for the check (DRISHTI_DOORS_ROLE), else '' (run() then takes the first of ORDINARY_ROLES the server has)."""
    return str((os.environ if env is None else env).get("DRISHTI_DOORS_ROLE") or "").strip()


def site_role(admin: Opener, wanted: str) -> str:
    """The role the ordinary check person holds: the one asked for, else the first of ORDINARY_ROLES the server defines, else none."""
    c, roles = admin.api("/api/v1/admin/roles")
    have = [str(r) for r in roles] if c == 200 and isinstance(roles, list) else []
    if wanted:
        return wanted
    return next((r for r in ORDINARY_ROLES if r in have), next((r for r in have if r != "admin"), ""))


def render(t: Table) -> str:
    reds, warns = t.reds(), t.warnings()
    lines = []
    for r in reds:
        lines.append(f"[RED] {r['person']:<18} {r['module']:<20} {r['kind']:<10} {r['door']:<28} {r['why']}")
    if warns:
        lines.append(f"warnings ({len(warns)}, not red):")
        for r in warns:
            lines.append(f"[WARN] {r['person']:<17} {r['module']:<20} {r['kind']:<10} {r['door']:<28} {r['state']}")
    n = len(t.rows)
    lines.append(("PASS" if not reds else "FAIL") + f" doors: {n - len(reds)} of {n} open"
                 + (f", {len(reds)} red" if reds else "") + (f", {len(warns)} warning{'s' if len(warns) != 1 else ''}" if warns else "")
                 + f" ({len({r['module'] for r in t.rows})} modules, people: {', '.join(sorted({r['person'] for r in t.rows}))})")
    return "\n".join(lines)


def as_json(t: Table) -> dict:
    """The whole table and its warnings (the --json file)."""
    return {"rows": t.rows, "warnings": t.warnings(), "reds": len(t.reds())}


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(prog="drishti.py doors", description=__doc__.split("\n\n")[0])
    ap.add_argument("--console", default=os.environ.get("DRISHTI_CONSOLE_URL", "http://127.0.0.1:17480"))
    ap.add_argument("--server", default=os.environ.get("DRISHTI_SERVER", "http://127.0.0.1:18480"))
    ap.add_argument("--role", default="", help="the ordinary role of the second check person (default: DRISHTI_DOORS_ROLE, else the first of "
                    + ", ".join(ORDINARY_ROLES) + " the site defines)")
    ap.add_argument("--measure", action="append", default=[], help="a playground measure to open with PLAY <MEASURE> (repeatable)")
    ap.add_argument("--people", default="admin,role,none", help="who is asked: admin, role, none (comma list)")
    ap.add_argument("--json", help="write the whole doors table here")
    ap.add_argument("--keep", action="store_true", help="keep the check accounts (debugging)")
    ap.add_argument("--hot", default="", help="help-module-hot: switch this module off and on again and check its Help leaves and comes back "
                    "(changes the stack while it runs: a test or clean-room stack, never a live one)")
    a = ap.parse_args(argv)
    sys.path.insert(0, str(HERE / "launch"))
    pw = (os.environ.get("DRISHTI_SEED_PASSWORD") or "").strip()
    if not pw:
        import devsecrets
        pw = devsecrets.DEV["DRISHTI_SEED_PASSWORD"]
    secret = (os.environ.get("DRISHTI_TOKEN_SECRET") or "").strip()
    if not secret and pw == devsecrets_pw():                     # the development password: a demo stack, which took the development secrets as a pair
        import devsecrets
        secret = devsecrets.DEV["DRISHTI_TOKEN_SECRET"]
    t = run(a.console, a.server, a.role or role_of(), secret, pw, (os.environ.get("DRISHTI_SEED_USERNAME") or "").strip(),
            a.measure, tuple(x.strip() for x in a.people.split(",") if x.strip()), a.keep, a.hot)
    if a.json:
        pathlib.Path(a.json).write_text(json.dumps(as_json(t), indent=1), encoding="utf-8")
    print(render(t))
    return 1 if t.reds() else 0


if __name__ == "__main__":
    sys.exit(main())
