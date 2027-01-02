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

"""`drishti.py doctor`: is this machine ready to build, run and talk to Drishti?

Each check is one line: green (ok), yellow (warn: works, but something is missing or unusual) or red (fail: will not work) with
the fix. Nothing is changed or killed; ports are only checked with a GET of /actuator/health on localhost.
`run(env, ...)` returns a list of {level, name, detail, fix} dicts; `exit_code(results)` is 1 on any red.
"""
from __future__ import annotations

import importlib.util
import json
import os
import pathlib
import re
import subprocess
import sys
import urllib.error
import urllib.parse
import urllib.request

import javacmd


def _lakeconfig():
    """tools/lake/lakeconfig.py: where the lakes are."""
    p = str(pathlib.Path(__file__).resolve().parent / "lake")
    if p not in sys.path:
        sys.path.insert(0, p)
    import lakeconfig
    return lakeconfig


MIN_JAVA = 21
LIBS = (("yaml", "pyyaml", "every command that reads YAML (pack, sutra gen)"),
        ("deltalake", "deltalake", "data ingest --store delta"), ("pyarrow", "pyarrow", "data ingest --store delta"))
DIR_VARS = ((_lakeconfig().DEMO_ROOT_ENV, "the demo lake's root"), ("DRISHTI_FILES_ROOT", "files root"), ("DRISHTI_PACKS_INSTALLED", "installed packs"),
            ("DRISHTI_PACKS_DIR", "packs dir"))
PORTS = ((18480, "server"), (17480, "console"))
if os.environ.get("DRISHTI_DOCTOR_PORTS"):            # "18971:server,17971:console": check these instead (a machine whose defaults are not yours to probe)
    PORTS = tuple((int(x.split(":")[0]), x.split(":")[1]) for x in os.environ["DRISHTI_DOCTOR_PORTS"].split(",") if ":" in x)


def item(level: str, name: str, detail: str, fix: str = "") -> dict:
    return {"level": level, "name": name, "detail": detail, "fix": fix}


def java_check(java: str) -> dict:
    try:
        r = subprocess.run([java, "-XshowSettings:properties", "-version"], text=True, capture_output=True, timeout=30)
    except (OSError, subprocess.SubprocessError) as e:
        return item("fail", "java", f"cannot run {java}: {e}", f"install a JDK {MIN_JAVA}+ and set drishti.java.home in your settings file (or pass --java)")
    text = r.stderr + r.stdout
    m = re.search(r'version "(\d+)(?:\.(\d+))?', text)
    if not m:
        return item("fail", "java", f"{java} printed no version", "check the JDK installation")
    major = int(m.group(1)) if m.group(1) != "1" else int(m.group(2) or 8)
    vendor = re.search(r"java\.vendor = (.+)", text)
    detail = f"{java}: Java {m.group(0)[9:]} ({vendor.group(1).strip() if vendor else 'vendor unknown'})"
    if major < MIN_JAVA:
        return item("fail", "java", detail, f"Drishti needs Java {MIN_JAVA} or newer: install a JDK {MIN_JAVA} and set drishti.java.home in your settings file")
    return item("ok", "java", detail)


def jar_check(find_jar) -> dict:
    try:
        jar = find_jar(None)
    except javacmd.ResolveError as e:             # its parts, laid out here: the text already carries the fix once
        return item("fail", "server jar", f"{e.why}", e.fix)
    except Exception as e:                       # noqa: BLE001
        return item("fail", "server jar", str(e), "python tools/drishti.py build jar   (or pass --jar)")
    m = re.search(r"drishti-server-(.+?)-exec\.jar", os.path.basename(jar))
    return item("ok", "server jar", f"{jar} (version {m.group(1) if m else 'unknown'})")


#: the one Python floor: the same as MIN_PYTHON of tools/launch/envsetup.py (setup)
MIN_PYTHON = (3, 11)


def python_check() -> list[dict]:
    v = sys.version_info
    out = [item("ok" if v >= MIN_PYTHON else "fail", "python", f"{sys.executable}: Python {v.major}.{v.minor}.{v.micro}",
                "" if v >= MIN_PYTHON else f"the tools need Python {MIN_PYTHON[0]}.{MIN_PYTHON[1]}+ (the same floor as setup; the wheel packs are built for 3.13)")]
    for mod, pip, why in LIBS:
        if importlib.util.find_spec(mod):
            out.append(item("ok", f"python {pip}", "installed"))
        else:
            out.append(item("warn", f"python {pip}", f"not installed (needed for {why})",
                            "python tools/drishti.py setup   (checks this Python's libraries; you install what is missing with the pip commands it prints)"))
    return out


def layout_check(root: pathlib.Path) -> list[dict]:
    """P3: the shipped packs live in ``modules/<module>/packs/<pack>`` (a site's own folder is ``config/packs``): either layout passes."""
    mods = sorted(p.parent for p in (root / "modules").glob("*/packs") if p.is_dir())
    legacy = (root / "config" / "packs").is_dir()
    ok = bool(mods) or legacy
    where = str(root / "modules" / "<module>" / "packs") if mods else str(root / "config" / "packs")
    return [item("ok" if ok else "fail", "repo packs/", where,
                 "" if ok else "run from a Drishti checkout (modules/<module>/packs/ holds the shipped packs)")]


def dir_check(env) -> list[dict]:
    out = []
    for var, what in DIR_VARS:
        val = env.get(var)
        if not val:
            continue
        p = pathlib.Path(val)
        if not p.is_dir():
            out.append(item("warn", var, f"{val} ({what}) does not exist yet", f"mkdir -p {val}   (or fix {var})"))
            continue
        can_r, can_w = os.access(p, os.R_OK | os.X_OK), os.access(p, os.W_OK)
        if not can_r:
            out.append(item("fail", var, f"{val} ({what}) is not readable", f"chmod u+rx {val}"))
        elif not can_w:
            out.append(item("warn", var, f"{val} ({what}) is readable but not writable (fine for the server, not for ingest)", f"chmod u+w {val}"))
        else:
            out.append(item("ok", var, f"{val} ({what}) readable and writable"))
    if not out:
        out.append(item("ok", "configured directories", "none of " + ", ".join(v for v, _ in DIR_VARS[:3]) + " is set"))
    return out


def probe(port: int, timeout: float = 1.5) -> tuple[str, str]:
    """(state, detail) for localhost:port: free, drishti, other. Only a GET of /actuator/health."""
    try:
        with urllib.request.build_opener(urllib.request.ProxyHandler({})).open(f"http://localhost:{port}/actuator/health", timeout=timeout) as r:     # noqa: S310
            body = r.read(2000)
    except urllib.error.HTTPError as e:
        if e.code == 404:
            return "console", "answers 404 on /actuator/health, as the Drishti console does"
        return "other", f"answers HTTP {e.code} on /actuator/health"
    except (urllib.error.URLError, OSError, TimeoutError):
        return "free", ""
    try:
        return ("drishti", f"status {json.loads(body).get('status')}") if "status" in json.loads(body) else ("other", "answers, but not as Drishti")
    except ValueError:
        return "other", "answers, but not as Drishti"


def port_check(ports=PORTS) -> list[dict]:
    out = []
    for port, what in ports:
        state, detail = probe(port)
        if state == "free":
            out.append(item("ok", f"port {port}", f"free (the default {what} port)"))
        elif state in ("drishti", "console"):
            out.append(item("ok", f"port {port}", f"in use by Drishti: {detail}"))
        else:
            out.append(item("warn", f"port {port}", f"in use ({detail}); a {what} started on it would fail",
                            f"start on another port (server.port / the console's port), or stop what holds {port}; Drishti does not touch it"))
    return out


def server_check(api) -> list[dict]:
    out = []
    try:
        h = api.json("GET", "/api/v1/admin/health")
        v = h.get("server", {})
        out.append(item("ok" if h.get("status") == "UP" else "warn", "server", f"{api.base}: version {v.get('version')}, java {v.get('java')}, status {h.get('status')}"))
    except Exception as e:                       # noqa: BLE001
        status = getattr(e, "status", None)
        if status in (401, 403):
            out.append(item("ok", "server", f"{api.base} is reachable (the admin health needs an administrator)"))
        else:
            return [item("fail", "server", str(e), "start the server, or fix --server / DRISHTI_SERVER")]
    if not api.token:
        out.append(item("warn", "token", "none given: calls run anonymously or as --user", "set DRISHTI_TOKEN or --token-file (My account, API tokens)"))
        return out
    try:                                         # the token this very call used: exact id, scopes and expiry
        me = api.json("GET", "/api/v1/me/token")
        out.append(item("ok", "token", f"accepted; this token '{me.get('id')}' acts as {me.get('user')}: scopes {', '.join(me.get('scopes') or ['read'])}"
                        f", expires {me.get('expiresAt') or 'never'}"))
        return out
    except Exception as e:                       # noqa: BLE001
        status = getattr(e, "status", None)
        if status == 401:
            out.append(item("fail", "token", "the server rejected the token (401)", "make a new one: My account, API tokens; check it is not expired or revoked"))
            return out
        if status == 404:
            out.append(item("ok", "token", "accepted as a signed-in session (not a personal drk_ token): its power is the user's roles"))
            return out
    try:                                         # an older server without /me/token: guess from the token list
        toks = api.json("GET", "/api/v1/me/tokens")
    except Exception as e:                       # noqa: BLE001
        out.append(item("warn", "token", f"accepted, but its scopes could not be read: {str(e)[:100]}"))
        return out
    active = [t for t in toks if t.get("active")] if isinstance(toks, list) else []
    if not active:
        out.append(item("warn", "token", "accepted; this user lists no personal (drk_) token, so scopes are the user's roles"))
    else:
        used = max(active, key=lambda t: t.get("lastUsedAt") or "")
        out.append(item("ok", "token", f"accepted; most recently used personal token '{used.get('name')}': scopes {', '.join(used.get('scopes') or ['read'])}"
                        f", expires {used.get('expiresAt') or 'never'}"))
    return out


def lookup_check(api) -> list[dict]:
    """The live lookup's connectors (docs/guides/WORLD_DATA_GUIDE.md, "Live lookup"), checked WITHOUT fetching anything: the terms
    acknowledgement, the allow-list against the sources' addresses, the pack function and compute, the cache tables, offline mode. A site
    with the lookup off (as shipped) gets one green line: nothing it serves reaches outside."""
    try:
        doc = api.json("GET", "/api/v1/lookup")
    except Exception as e:                       # noqa: BLE001
        status = getattr(e, "status", None)
        if status in (401, 403):
            return [item("ok", "lookup", "not checked: the live lookup's checks need an administrator token")]
        if status == 404:
            return [item("ok", "lookup", "this server has no live lookup")]
        return [item("warn", "lookup", f"its checks could not be read: {str(e)[:120]}")]
    running = doc.get("running") or []
    if not running:
        return [item("ok", "lookup", "live lookup is off (DRISHTI_NEWS_LOOKUP_ENABLED): nothing this site serves is fetched from outside")]
    out = []
    for name in running:
        c = (doc.get("connectors") or {}).get(name) or {}
        for chk in c.get("checks") or []:
            level = chk.get("level", "warn")
            out.append(item(level if level in ("ok", "warn", "fail") else "warn", chk.get("name", "lookup"), chk.get("detail", ""),
                            "" if level == "ok" else "Admin -> Connectors, " + name + "; docs/guides/WORLD_DATA_GUIDE.md, Live lookup"))
        health = c.get("health", "UNKNOWN")
        if health != "UP":
            out.append(item("warn" if health == "DEGRADED" else "fail", "lookup health " + name, f"{health}: {'; '.join(c.get('reasons') or [])}"))
    return out


def lookup_probe(api, ref: str) -> list[dict]:
    """``doctor --lookup-probe QUOTE-MSFT``: fetches ONE id, on request only (the typed name leaves the site). ``kind/id`` names the kind;
    QUOTE- and NEWS- ids name theirs."""
    import urllib.parse
    kind, sep, ident = ref.partition("/")
    if not sep:
        ident = ref
        kind = "quote" if ref.upper().startswith("QUOTE-") else "news" if ref.upper().startswith("NEWS-") else ""
    if not kind or not ident:
        return [item("fail", "lookup probe", f"{ref}: name the kind (quote/QUOTE-MSFT), or give a QUOTE- or NEWS- id")]
    try:
        res = api.json("POST", f"/api/v1/lookup/{urllib.parse.quote(kind)}/{urllib.parse.quote(ident)}")
    except Exception as e:                       # noqa: BLE001
        return [item("fail", "lookup probe", f"{kind} {ident}: {str(e)[:200]}", "an administrator token; the lookup on (DRISHTI_NEWS_LOOKUP_ENABLED, DRISHTI_NEWS_LOOKUP_INTERNAL_OK)")]
    status = res.get("status")
    detail = f"{kind} {ident}: {status}" + (" (fetched)" if res.get("fetched") else " (from the cache)") + (f": {res.get('why')}" if res.get("why") else "")
    return [item("ok" if status == "ok" else "warn" if status == "unknown" else "fail", "lookup probe", detail)]


def host_library_check(env, modules: pathlib.Path | None, python: str | None = None) -> list[dict]:
    """A row per installed module that declares ``python.host-requires``: the node's Python (DRISHTI_PYTHON, else ``drishti.python``, else this
    Python) has the libraries, or the exact pip command to run yourself. Nothing is installed (hostlibs)."""
    import hostlibs
    if modules is None:
        return []
    py = (env.get("DRISHTI_PYTHON") or "").strip() or python or sys.executable
    return [item(r["level"], r["name"], r["detail"], r["fix"]) for r in hostlibs.rows(modules, py)]


def run(env, root: pathlib.Path, find_jar, find_java, api=None, java: str | None = None, scratch: bool = False,
        modules: pathlib.Path | None = None, python: str | None = None, lookup_probe_id: str | None = None) -> list[dict]:
    """``lookup_probe_id``: fetch that one id through the live lookup (on request only; with --server).
    ``scratch``: the run is on a scratch data folder (not this checkout's own): no server is probed unless one is named (``api``, or
    DRISHTI_DOCTOR_PORTS for the ports); the default ports are another instance's, not this run's to touch."""
    try:
        found = java_check(find_java(java))
    except javacmd.ResolveError as e:             # no Java, or one older than 21: its parts, the fix once
        found = item("fail", "java", e.why, e.fix)
    except Exception as e:                       # noqa: BLE001 - anything else, said in words
        found = item("fail", "java", str(e), f"install a JDK {MIN_JAVA} and set drishti.java.home in your settings file (or pass --java)")
    out = [found, jar_check(find_jar)]
    out += python_check() + layout_check(root) + dir_check(env) + (port_check() if not scratch or env.get("DRISHTI_DOCTOR_PORTS") else
                                                                     [item("ok", "ports", "not probed: a scratch data folder; name --server (or DRISHTI_DOCTOR_PORTS) to check one")])
    out += host_library_check(env, modules, python)
    if api is not None:
        out += server_check(api)
        out += lookup_check(api)
        if lookup_probe_id:
            out += lookup_probe(api, lookup_probe_id)
    elif lookup_probe_id:
        out.append(item("fail", "lookup probe", "--lookup-probe needs --server (and an administrator token)"))
    return out


def exit_code(results: list[dict]) -> int:
    return 1 if any(r["level"] == "fail" for r in results) else 0


def render(results: list[dict], say=print) -> None:
    if results and all(r.get("acceptance") for r in results):
        return render_acceptance(results, say)
    mark = {"ok": "GREEN ", "warn": "YELLOW", "fail": "RED   "}
    for r in results:
        say(f"{mark[r['level']]} {r['name']:<24}{r['detail']}")
        if r["fix"] and r["level"] != "ok":
            say(f"       {'':<24}fix: {r['fix']}")
    bad, warn = sum(r["level"] == "fail" for r in results), sum(r["level"] == "warn" for r in results)
    say(f"doctor: {'all clear' if not bad and not warn else f'{bad} red, {warn} yellow'}")


# ---- the acceptance check: the end-to-end proof a person (or the release workflow) runs after the demo stack is up ------------------

#: The checks beyond the kernel's own steps (health, console, sign-in) are DECLARED, never written here: each ``*.acceptance.yaml`` the one
#: resolver finds (module resource kind ``acceptance``, KERNEL_AND_MODULES.md 18.3): the release's own (config/acceptance) and each module's
#: that the running server loaded (``<module>/tests/<id>.acceptance.yaml``). A framework-only install passes on the kernel's file alone; an
#: application's figures live in the application.
ACCEPT_USER = "drishti-dev-admin"
ACCEPTANCE_KIND = "acceptance"
#: the kernel's own steps (not declared): the PASS line names the declared checks' figures, then these
_KERNEL_STEPS = ("server", "console", "console to server", "sign-in")


def _opener():
    """An HTTP opener for Drishti's own addresses: a cookie jar, and NO proxy (a company proxy never sits between Drishti and itself)."""
    import http.cookiejar
    return urllib.request.build_opener(urllib.request.ProxyHandler({}), urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))


def _procs():
    """tools/launch/procs.py: the one pasteable command (procs.command) and the one failure shape (procs.fail)."""
    p = str(pathlib.Path(__file__).resolve().parent / "launch")
    if p not in sys.path:
        sys.path.insert(0, p)
    import procs
    return procs


def _settings() -> tuple[str, dict]:
    """(the settings files this run was given, comma-joined; their keys), as tools/drishti.py handed them to javacmd; ("", {}) alone."""
    try:
        p = str(pathlib.Path(__file__).resolve().parent)
        if p not in sys.path:
            sys.path.insert(0, p)
        import javacmd
        return javacmd.settings()
    except Exception:                                   # noqa: BLE001 - doctor used as a library without the CLI
        return "", {}


def demo_profile(settings: str) -> bool:
    """The run names the demo profile (``--profile demo`` or ``start ... --demo``: config/profiles/demo.ini among the settings files)."""
    return any(pathlib.PurePath(f.strip()).name == "demo.ini" and pathlib.PurePath(f.strip()).parent.name == "profiles"
               for f in (settings or "").split(",") if f.strip())


def server_says_demo(op, server: str) -> bool:
    """The server at ``server`` tells in /public/about that it runs the demo profile (``"profile": "demo"``): a demo stack started in
    another window, with no --profile demo on this command."""
    code, body = _get(op, server.rstrip("/") + "/public/about", headers=_cred())
    if code != 200:
        return False
    try:
        doc = json.loads(body.decode("utf-8", "replace"))
    except ValueError:
        return False
    return isinstance(doc, dict) and str(doc.get("profile") or "").strip().lower() == "demo"


def own_settings(settings: str) -> str | None:
    """The person's own settings file(s) of ``settings``: the committed profiles taken out (a fix line names them by --profile)."""
    mine = [f for f in (settings or "").split(",") if f.strip() and pathlib.PurePath(f.strip()).parent.name != "profiles"]
    return ",".join(mine) or None


def _get(op, url: str, timeout: float = 5, headers: dict | None = None, limit: int = 20000) -> tuple[int, bytes]:
    """(status, body) of a GET, the body read up to ``limit`` bytes (-1: all of it); status 0 when nothing answers."""
    try:
        with op.open(urllib.request.Request(url, headers=headers or {}) if headers else url, timeout=timeout) as r:
            return r.status, r.read(limit)
    except urllib.error.HTTPError as e:
        return e.code, e.read(2000) if e.fp else b""
    except (OSError, ValueError):
        return 0, b""


def _sc():
    """tools/servicecred.py: the console's service credential for the public module reads."""
    p = str(pathlib.Path(__file__).resolve().parent)
    if p not in sys.path:
        sys.path.insert(0, p)
    import servicecred
    return servicecred


def _cred() -> dict:
    return _sc().headers()


def _a(level: str, name: str, detail: str, fix: str = "") -> dict:
    return {**item(level, name, detail, fix), "acceptance": True}


def acceptance(console: str, password: str | None = None, wait: int = 0, opener=None, server: str | None = None, settings: str | None = None,
               keys: dict | None = None, env=None, checks: list[dict] | None = None, expect: dict | None = None,
               module_packs: dict | None = None, doors: bool | None = None) -> list[dict]:
    """The end-to-end proof that a first run worked: the server answers its health, the console answers and reaches that server, the
    development administrator signs in to the console (ONLY under the demo profile; another profile needs DRISHTI_SEED_PASSWORD, and
    DRISHTI_SEED_USERNAME when not the development administrator), then every DECLARED check (:func:`declared_checks`: the release's and
    each loaded module's ``*.acceptance.yaml``) is asked, through the console (so the two are proved to share their secrets) or of the
    server, and each expected figure is compared. One result per step; drishti.py renders them as one PASS line, or one ``[FAIL] ... Fix:
    <command>`` per problem (exit 1). ``password``: what drishti.py found (the environment's, else the development one); used only as the
    rules above allow. ``checks``: the declared checks as read (a test's own; None = the resolver's). ``expect``: ``{"<check> <label>":
    value}`` overriding a declared figure (``--expect``). With the token secret set, :func:`platform_checks` follows (``module_packs``: a
    test's own {module: pack.yaml files}; None = the resolver's). Then the kernel step "module doors" (:func:`module_doors`; ``doors=False`` leaves it out;
    a test that hands its own ``checks`` asks for it with ``doors=True``). Every call is direct (no proxy)."""
    import time
    from urllib.parse import urlencode
    procs = _procs()
    env = os.environ if env is None else env
    if settings is None or keys is None:
        s, k = _settings()
        settings = s if settings is None else settings
        keys = k if keys is None else keys
    mine = own_settings(settings)
    cmd = lambda *a: procs.command(*a, settings=mine)            # noqa: E731 - every fix line pasteable as printed
    start_line = cmd("start", "all", "--demo")
    base = console.rstrip("/")
    port = (keys.get('server.port') or '').strip() or env.get('DRISHTI_PORT')
    profile = str(keys.get("drishti.profile") or env.get("DRISHTI_PROFILE") or "").strip().lower()
    if not server and not port and profile in ("production", "prod"):      # R1: under production the acceptance run has no default server
        return [_a("fail", "server", "no server is named under the production profile: the acceptance run has no default server (docs/admin/PRODUCTION_STANDARD.md, rule R1)",
                   "give --server or set DRISHTI_SERVER")]
    srv = (server or f"http://127.0.0.1:{port or 18480}").rstrip("/")
    explicit = (env.get("DRISHTI_SEED_PASSWORD") or "").strip()
    op = opener or _opener()
    if not demo_profile(settings) and not explicit and not server_says_demo(op, srv):
        return [_a("fail", "demo profile", "the development administrator signs in only under the demo profile, and this run names none "
                   "(nor DRISHTI_SEED_PASSWORD for another administrator)", cmd("--profile", "demo", "doctor", "--acceptance"))]
    user = ((env.get("DRISHTI_SEED_USERNAME") or "").strip() or ACCEPT_USER) if explicit else ACCEPT_USER
    password = explicit or password or ""
    if not password:
        sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent / "launch"))
        import devsecrets
        password = devsecrets.DEV["DRISHTI_SEED_PASSWORD"]
    out = []
    deadline = time.time() + max(0, wait)
    while True:                                    # both health checks, waiting up to --wait for them together
        s_code, s_body = _get(op, srv + "/actuator/health")
        c_code, _ = _get(op, base + "/healthz")
        s_up = s_code == 200 and b'"UP"' in s_body.replace(b" ", b"")
        if (s_up and c_code == 200) or time.time() >= deadline:
            break
        time.sleep(2)
    if not s_up:
        out.append(_a("fail", "server", f"{srv}/actuator/health " + (f"answers HTTP {s_code}" if s_code else "does not answer"), start_line))
    else:
        out.append(_a("ok", "server", f"{srv} is UP"))
    if c_code != 200:
        out.append(_a("fail", "console", f"{base}/healthz " + (f"answers HTTP {c_code}" if c_code else "does not answer"), start_line))
        return out
    out.append(_a("ok", "console", f"{base} answers"))
    if not s_up:
        return out
    while True:
        r_code, r_body = _get(op, base + "/readyz", 30)
        if r_code == 200 or time.time() >= deadline:
            break
        time.sleep(2)
    if r_code != 200:
        why = ""
        try:
            why = json.loads(r_body or b"{}").get("detail") or ""
        except ValueError:
            pass
        return out + [_a("fail", "console to server", f"{base} cannot reach its server" + (f" ({why[:160]})" if why else ""),
                         cmd("stop", "all") + "   then   " + start_line)]
    out.append(_a("ok", "console to server", "the console reaches its server"))
    try:
        with op.open(base + "/login", data=urlencode({"user": user, "password": password, "next": "/t"}).encode(), timeout=60) as r:
            page = r.read().decode("utf-8", "replace")
            landed = r.geturl()
    except urllib.error.HTTPError as e:
        refused = e.code == 401
        return out + [_a("fail", "sign-in", f"{user} was refused by the console (HTTP {e.code})" + (
            ": the server and the console were not started with the same secrets, or this is not the demo's store" if refused else ""),
            cmd("stop", "all") + "   then   " + start_line)]
    except OSError as e:
        return out + [_a("fail", "sign-in", f"{base}/login: {e}", cmd("status"))]
    if "/login" in landed and "password" in page.lower():
        return out + [_a("fail", "sign-in", f"{user} was refused", cmd("stop", "all") + "   then   " + start_line)]
    out.append(_a("ok", "sign-in", f"{user} signed in to the console"))
    given = checks is not None
    ready = wait_ready(op, srv, user, env, deadline)
    out.append(ready)
    if ready["level"] == "fail":
        return out
    if checks is None:
        try:
            seen = loaded_modules(op, srv)
            checks = declared_checks(seen)
        except _sc().Refused as e:                                   # the service credential: said in words, no traceback
            return out + [_a("fail", "service credential", str(e))]
        except Exception as e:                                       # noqa: BLE001 - said in words, with the fix
            return out + [_a("fail", "acceptance checks", f"the declared checks could not be read: {str(e)[:300]}", cmd("build", "jar"))]
        skipped = application_skipped(seen, env)
        if skipped:                                                  # said plainly, never a silent kernel-only PASS
            out.append(_a("skip", "application check", "DRISHTI_TOKEN_SECRET not set; the modules " + ", ".join(skipped)
                          + " were not asked for their checks (the server names its modules only to the service identity)",
                          "set DRISHTI_TOKEN_SECRET to the token secret the server runs with, then run again"))
    restart = "   then restart:   " + cmd("stop", "all") + "   then   " + start_line
    for c in checks:
        out += run_check(op, base, srv, c, cmd, restart, expect or {})
    if _sc().secret(env):                                            # the platform's own state, read as the administrator (the token secret signs it)
        out += platform_checks(srv, user, cmd, env, module_packs)
    if doors or (doors is None and not given):                       # a test that hands its own checks asks for the doors by name
        out += module_doors(base, srv, user, password, env)
    return out


#: how many door reds the acceptance run names one by one (the rest are counted; ``drishti.py doors --json`` writes them all)
DOORS_SHOWN = 25


def _demo_secret(password: str) -> str:
    """The development token secret when the run signs in with the development password: a demo stack (``start --demo``) takes the development
    secrets together, only where none is set (tools/launch/devsecrets.py), so the two go as a pair; any other run names its own secret."""
    sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent / "launch"))
    import devsecrets
    return devsecrets.DEV["DRISHTI_TOKEN_SECRET"] if password and password == devsecrets.DEV["DRISHTI_SEED_PASSWORD"] else ""


def module_doors(console: str, server: str, user: str, password: str, env=None, runner=None) -> list[dict]:
    """The kernel step "module doors": every door of every installed module opened, as the administrator and (with the token secret) as an ordinary
    role and a person with no role (tools/doors_check.py; KERNEL_AND_MODULES.md, "Doors"). Any red fails the run: a module whose button, menu entry,
    command word or playground does nothing is not accepted. It enumerates what the server answers; no module declares anything for it."""
    env = os.environ if env is None else env
    if runner is None:
        p = str(pathlib.Path(__file__).resolve().parent)
        if p not in sys.path:
            sys.path.insert(0, p)
        import doors_check
        runner = doors_check
    secret = _sc().secret(env) or _demo_secret(password)
    t = runner.run(console, server, runner.role_of(env), secret, password, "" if user == ACCEPT_USER else user,
                   people=("admin", "role", "none") if secret else ("admin",))
    reds = t.reds()
    out = [_a("fail", f"door {r['module']} {r['kind']} {r['door']}", f"{r['person']}: {r['address']}: {r['why']}"[:400],
              "python tools/drishti.py doors --json doors.json   (the whole table), then fix the module's declaration or the page the door names")
           for r in reds[:DOORS_SHOWN]]
    if len(reds) > DOORS_SHOWN:
        out.append(_a("fail", "module doors", f"{len(reds) - DOORS_SHOWN} more doors are red", "python tools/drishti.py doors --json doors.json"))
    for w in (t.warnings() if hasattr(t, "warnings") else []):          # told, never a red (a lens the lens list leaves out)
        out.append(_a("warn", f"door {w['module']} {w['kind']} {w['door']}", f"{w['person']}: {w['address']}: {w['state']}"[:400],
                      "name the lens in the lens list (drishti.lenses, or the distribution's lenses: offered) to offer it"))
    people = sorted({r["person"] for r in t.rows})
    if not reds:
        out.append(_a("ok", "module doors", f"{len(t.rows)} doors of {len({r['module'] for r in t.rows})} modules open for {', '.join(people)}"))
    if not secret:
        out.append(_a("skip", "module doors as other people", "DRISHTI_TOKEN_SECRET not set: only the administrator's doors were opened",
                      "set DRISHTI_TOKEN_SECRET to the token secret the server runs with, then run again"))
    return out


def wait_ready(op, server: str, user: str, env, deadline: float, sleep=None) -> dict:
    """Waits (until ``deadline``, the run's ``--wait``) for the server to say it is ready, before any check reads data: Health's ``ready``
    (Spring's readiness and this node's gates, the connectors still starting among them; ``readyWaitingFor`` says what it waits for),
    read as the administrator when the token secret is set, else ``/actuator/health/readiness``. A server that names no ``ready`` (one
    older than this check) counts as ready. One result: ok, or fail with what it still waits for."""
    import time
    sleep = sleep or time.sleep
    secret = _sc().secret(env)
    hdr = {"X-Drishti-User": user, "Authorization": "Bearer " + _sc().token_as(secret, user, ("admin",))} if secret else None
    srv = server.rstrip("/")
    while True:
        if hdr:
            code, body = _get(op, srv + "/api/v1/admin/health", 120, hdr, -1)
            try:
                doc = json.loads(body.decode("utf-8", "replace")) if code == 200 and body else {}
            except ValueError:
                doc = {}
            ok = code == 200 and isinstance(doc, dict) and doc.get("ready", True) is True
            why = ", ".join(str(w) for w in (doc.get("readyWaitingFor") or [])) if isinstance(doc, dict) else ""
            starting = (doc.get("connectorsStarting") or []) if isinstance(doc, dict) else []
            if not why and starting:
                why = "connectors still starting: " + ", ".join(map(str, starting))
        else:
            code, body = _get(op, srv + "/actuator/health/readiness")
            ok = code == 200 and b'"UP"' in body.replace(b" ", b"")
            why = body.decode("utf-8", "replace")[:300] if code else "it does not answer"
        if ok:
            return _a("ok", "ready", f"{srv} is ready")
        if time.time() >= deadline:
            return _a("fail", "ready", f"{srv} is not ready" + (f" (it waits for: {why[:300]})" if why else f" (HTTP {code})"),
                      "wait for it with --wait <seconds>, or see Admin -> Health")
        sleep(2)


#: the platform alert that says a source is down; a critical one for a source of a loaded module fails the run
SOURCE_DOWN = "source-down"


def module_packs_of(modules: list[str], resolution=None) -> dict[str, list[pathlib.Path]]:
    """{module: the pack.yaml files of its packs} for the loaded ``modules``, as the one resolver found them."""
    if resolution is None:
        import resolved
        resolution = resolved.current()
    out: dict[str, list[pathlib.Path]] = {}
    for pk in resolution.packs.all():
        if pk.module in modules:
            out.setdefault(pk.module, []).append(pathlib.Path(pk.manifest))
    return out


def module_proofs(modules: list[str], resolution=None) -> dict[str, list[dict] | None]:
    """{module: its declared acceptance proofs (``acceptance.proofs`` of its module.yaml), or None when it declares none} for the loaded
    ``modules``. A proof is ``{kind, query: "search <WORD>"}``, ``{kind, data: true}`` or ``{kind, computed: "<why>"}``, one per kind it provides."""
    import yaml
    if resolution is None:
        import resolved
        resolution = resolved.current()
    out: dict[str, list[dict] | None] = {}
    for mid in modules:
        m = resolution.modules.get(mid)
        f = (m.folder or m.home) / "module.yaml" if m is not None else None
        try:
            doc = yaml.safe_load(f.read_text(encoding="utf-8")) or {} if f is not None and f.is_file() else {}
        except (OSError, yaml.YAMLError):
            doc = {}
        proofs = (doc.get("acceptance") or {}).get("proofs") if isinstance(doc.get("acceptance"), dict) else None
        out[mid] = [x for x in proofs if isinstance(x, dict) and x.get("kind")] if isinstance(proofs, list) else None
    return out


def proof_check(get, proof: dict, module: str, status: str, served: dict, off: dict) -> dict:
    """One declared proof: a search, a DATA count or a computed kind (skipped with its reason); a kind whose connector is off is skipped."""
    kind = str(proof["kind"])
    if proof.get("computed"):
        return _a("skip", f"proof {kind}", f"computed on demand: {str(proof['computed'])[:160]} (the module {module})")
    if served.get(kind) and served[kind] in off:
        return _a("skip", f"proof {kind}", f"no record asked: its connector {served[kind]} ({off[served[kind]]}) of the module {module}")
    query = str(proof.get("query") or "")
    if query.lower().startswith("search "):
        got = search_check(get, query.split(None, 1)[1], kind, module, status)
    elif proof.get("data") or query.lower() == "data":
        got = data_check(get, "DATA", kind, module, status)
    else:
        return _a("fail", f"proof {kind}", f"the module {module}'s proof of {kind} names neither query: search <WORD>, data: true nor computed:", status)
    want = expected_rows(proof)
    if want and int(got.get("count") or 0) < want:                  # a declared figure the stack does not reach: a failure, never a warning
        return _a("fail", got["name"], f"{got.get('count') or 0} row(s) of the module {module}'s kind {kind}; its proof expects at least {want}"
                  f" (expect.rows): {got['detail']}", status)
    return _kind(got)


def expected_rows(proof: dict) -> int:
    """The rows a proof expects at least (``expect: {rows: N}``), or 0 when it names none."""
    e = proof.get("expect")
    n = e.get("rows") if isinstance(e, dict) else None
    return int(n) if isinstance(n, (int, float)) and not isinstance(n, bool) and n > 0 else 0


def platform_checks(server: str, user: str, cmd, env=None, module_packs: dict | None = None, opener=None) -> list[dict]:
    """The platform's own state after a start or an upgrade, beyond what a module declares, asked of the server as the administrator:
    every pack loaded (Health's ``packsNotLoaded``); every connector of a loaded module's packs running (Health's ``connectorsDown`` and
    ``connectorsOff`` of those packs), except one that is off in the settings or not configured (``off_reason``: a skip, never a fault, as
    every module starts with no network or outside service; a store is skipped only when its pack ships it off, ``shipped_off``); no open critical ``source-down`` alert for one of them; and one record of each
    kind of a loaded module's packs, except a kind whose every connector is a network feed off that way (a kind a store carries is always
    asked). A kind no connector carries, as the server lists them, is computed on demand and skipped; a kind its store indexes for search
    (``layout.<kind>.search``, the server's SearchScope rule over the connector's effective settings) is asked by a search ``<WORD>``; a
    stored kind not indexed is asked of DATA (``GET /api/v1/data/<kind>`` and its ``count`` on its latest day: at least one record). A store
    not running fails with its state and health text, except one whose every kind only lake feeds fill that the server lists off and never
    run (``feed_only_off``). One result per finding, or one ``ok`` per kind."""
    import yaml
    op = opener or _opener()
    srv = server.rstrip("/")
    hdr = {"X-Drishti-User": user, "Authorization": "Bearer " + _sc().token_as(_sc().secret(env), user, ("admin",))}
    status = cmd("status")
    out: list[dict] = []

    def get(path: str):
        code, body = _get(op, srv + path, 120, hdr, -1)                 # Health is a large document: read it whole
        try:
            return code, json.loads(body.decode("utf-8", "replace")) if body else None
        except ValueError:
            return code, None

    code, health = get("/api/v1/admin/health")
    if code != 200 or not isinstance(health, dict):
        return [_a("fail", "platform health", f"{srv}/api/v1/admin/health answered HTTP {code} to the administrator"
                   + (" with no JSON document" if code == 200 else ""), status)]
    for name, why in (health.get("packsNotLoaded") or {}).items():
        out.append(_a("fail", f"pack {name}", f"did not load: {str(why)[:300]}", status))
    proofs: dict[str, list[dict] | None] = {}
    if module_packs is None:
        try:
            module_packs = module_packs_of(loaded_modules(op, srv))
        except Exception as e:                                       # noqa: BLE001 - said in words
            return out + [_a("fail", "module packs", f"the loaded modules' packs could not be read: {str(e)[:200]}", cmd("build", "jar"))]
        try:
            proofs = module_proofs(list(module_packs))
        except Exception as e:                                       # noqa: BLE001 - said in words; the kinds are then asked by inference
            out.append(_a("warn", "module proofs", f"the loaded modules' acceptance proofs could not be read: {str(e)[:200]}"))
    manifests = {m: [yaml.safe_load(pathlib.Path(f).read_text(encoding="utf-8")) or {} for f in files] for m, files in module_packs.items()}
    rows = {str(r.get("name")): r for r in health.get("packs") or [] if isinstance(r, dict)}
    code, listed = get("/api/v1/admin/connectors")                     # each connector's own state: Health's connectorsOff cannot tell off from failed
    states = {str(c.get("name")): c for c in (listed.get("connectors") or [] if code == 200 and isinstance(listed, dict) else []) if isinstance(c, dict)}
    details: dict[str, dict | None] = {}

    def settings(name: str) -> dict | None:                          # a connector's effective settings, as the server shows them (None: unreadable)
        if name not in details:
            c, d = get("/api/v1/admin/connectors/" + urllib.parse.quote(name, safe=""))
            details[name] = d.get("settings") if c == 200 and isinstance(d, dict) and isinstance(d.get("settings"), dict) else None
        return details[name]
    feeds: dict = {}

    def feed_list() -> list | None:                                   # the server's resolved feeds, asked once (None: unreadable)
        if "list" not in feeds:
            c, d = get("/api/v1/admin/feeds?runs=0")
            feeds["list"] = d["feeds"] if c == 200 and isinstance(d, dict) and isinstance(d.get("feeds"), list) else None
        return feeds["list"]

    def lake_tables() -> list | None:                                 # the lakes' tables, as the server reads them, asked once (None: unreadable)
        if "tables" not in feeds:
            c, d = get("/api/v1/admin/lakes/tables")
            feeds["tables"] = d["tables"] if c == 200 and isinstance(d, dict) and isinstance(d.get("tables"), list) else None
        return feeds["tables"]
    off: dict[str, str] = {}                                         # {connector: why it is skipped}
    connectors: dict[str, str] = {}
    for module, docs in manifests.items():
        for doc in docs:
            pack = str(doc.get("pack") or "")
            row = rows.get(pack)
            if row is None:
                if pack not in (health.get("packsNotLoaded") or {}):
                    out.append(_a("fail", f"pack {pack}", f"of the module {module} is not among the server's packs", status))
                continue
            for c in row.get("connectors") or []:
                connectors[str(c)] = module
            for c in dict.fromkeys([*(row.get("connectorsDown") or []), *(row.get("connectorsOff") or [])]):
                st = states.get(str(c))
                if is_store(str(c), doc, states):
                    why = shipped_off(str(c), doc, st) or feed_only_off(str(c), st, settings(str(c)) if st else None, feed_list() if st else None,
                                                                        lake_tables() if st else None)
                else:
                    why = off_reason(str(c), st, row.get("connectorsNotConfigured") or [])
                if why:
                    off[str(c)] = why
                    out.append(_a("skip", f"connector {c}", f"of the module {module} (pack {pack}): {why}"))
                else:
                    said = "" if states else " (its state could not be read: GET /api/v1/admin/connectors answered HTTP " + str(code) + ")"
                    out.append(_a("fail", f"connector {c}", f"of the module {module} (pack {pack}) {down_words(st)}{said}", status))
    code, alerts = get("/api/v1/alerts")
    for a in alerts if code == 200 and isinstance(alerts, list) else []:
        text = json.dumps(a)
        hit = next((c for c in connectors if c in text), None)
        if hit and SOURCE_DOWN in text and "critical" in text.lower():
            out.append(_a("fail", f"alert {SOURCE_DOWN} {hit}", f"a critical platform alert is open for the source {hit} of the module {connectors[hit]}", status))
    code, ds = get("/api/v1/data")                                   # the stored kinds and the connector serving each (computed kinds are not listed)
    served = {str(d.get("kind")): str(d.get("connector") or "") for d in (ds.get("datasets") or [] if code == 200 and isinstance(ds, dict) else [])
              if isinstance(d, dict)}
    for module, declared in proofs.items():                          # a module that declares its proofs: those, and nothing inferred
        if declared is None:
            out.append(_a("warn", f"proofs {module}", f"the module {module} declares no acceptance proofs (acceptance.proofs of its module.yaml):"
                          " its kinds are asked by inference"))
            continue
        out += [proof_check(get, pr, module, status, served, off) for pr in declared]
    for module, docs in manifests.items():
        if proofs.get(module) is not None:
            continue
        for doc in docs:
            words = {}
            for word, d in (doc.get("mnemonics") or {}).items():
                if isinstance(d, dict) and d.get("kind"):
                    words.setdefault(str(d["kind"]), str(word))
            carriers = kind_connectors(doc, states, served)
            declared_carriers = kind_connectors(doc, {})               # the pack's own declaration
            for kind in doc.get("kinds") or []:
                word = words.get(str(kind))
                if not word:
                    continue
                by = carriers.get(str(kind)) or []
                if not by and states:                                # the server lists no connector for it
                    declared = declared_carriers.get(str(kind)) or []
                    if declared:                                     # the pack names a carrier the server does not list: a failure
                        out.append(_kind(_a("fail", f"{word} {kind}", f"no record of the module {module}'s kind {kind}: its connector(s) "
                                      + ", ".join(declared) + " are not among the server's connectors", status)))
                    else:                                            # computed, never stored
                        out.append(_a("skip", f"{word} {kind}", f"computed on demand: no stored record (no connector of the module {module} carries it)"))
                    continue
                if by and all(c in off for c in by):                 # nothing that runs carries the kind: no record is asked
                    out.append(_a("skip", f"{word} {kind}", "no record asked: its connector(s) " + ", ".join(f"{c} ({off[c]})" for c in by)
                                  + f" of the module {module}"))
                    continue
                if searched(str(kind), [c for c in by if c not in off], states, settings):
                    out.append(_kind(search_check(get, word, str(kind), module, status)))
                else:
                    out.append(_kind(data_check(get, word, str(kind), module, status)))
    return out


def _kind(result: dict) -> dict:
    """A kind record asked and none returned is a warning, never a failure: the packs, connectors and stores behind it are checked on
    their own (and those stay failures)."""
    return {**result, "level": "warn"} if result["level"] == "fail" else result


def search_check(get, word: str, kind: str, module: str, status: str) -> dict:
    """A kind indexed for search: a search ``<WORD>`` answers at least one row (on the kind's latest day when the business date has none)."""
    code, found = get("/api/v1/search?q=" + urllib.parse.quote(word))
    n = len(found.get("rows") or []) if code == 200 and isinstance(found, dict) else 0
    latest = ((found.get("noData") or {}).get("latestDate") or "") if not n and isinstance(found, dict) else ""
    if latest:                                                       # the kind's data is of another day than the business date: ask on its latest day
        code, found = get("/api/v1/search?q=" + urllib.parse.quote(word) + "&asOf=" + urllib.parse.quote(str(latest)))
        n = len(found.get("rows") or []) if code == 200 and isinstance(found, dict) else 0
    said = f" on its latest day {latest}" if latest else ""
    return {"count": n} | _a("ok" if n else "fail", f"{word} {kind}", f"{n} row(s){said}" if n else
              f"no record of the module {module}'s kind {kind} (search {word}{said}: HTTP {code}, no row"
              + (f"; {found.get('matched')} listed, partial" if isinstance(found, dict) and found.get("partial") else "") + ")",
              "" if n else status)


def data_check(get, word: str, kind: str, module: str, status: str) -> dict:
    """A stored kind not indexed for search, asked of DATA: ``GET /api/v1/data/<kind>`` (its dates and columns; 404 DRS-1002 when no running
    connector stores it), then ``GET /api/v1/data/<kind>/count`` on its latest day, one column read: ``total`` at least 1 passes."""
    path = "/api/v1/data/" + urllib.parse.quote(kind, safe="")
    code, ds = get(path)
    if code != 200 or not isinstance(ds, dict):
        why = str((ds or {}).get("detail") or "")[:200] if isinstance(ds, dict) else ""
        return _a("fail", f"{word} {kind}", f"no record of the module {module}'s kind {kind} (GET {path}: HTTP {code}" + (f", {why}" if why else "") + ")", status)
    dates = [str(d) for d in ds.get("dates") or []]
    cols = [str(c.get("name")) for c in ds.get("columns") or [] if isinstance(c, dict) and c.get("name")]
    q = [("date", dates[-1])] if dates else []
    q += [("columns", cols[0])] if cols else []
    code, n = get(path + "/count" + ("?" + urllib.parse.urlencode(q) if q else ""))
    total = int(n.get("total") or 0) if code == 200 and isinstance(n, dict) and isinstance(n.get("total"), (int, float)) else 0
    on = f" on {dates[-1]}" if dates else ""
    if total:
        return {"count": total} | _a("ok", f"{word} {kind}", f"{total}{'' if n.get('complete', True) else '+'} record(s){on} (DATA)")
    return _a("fail", f"{word} {kind}", f"no record of the module {module}'s kind {kind} (DATA {kind}{on}: HTTP {code}, no record)", status)


def down_words(state: dict | None) -> str:
    """How a connector that Health lists down is said: a store RUNNING but DEGRADED (Health counts it down, as meant) says its state and
    health text; one not running says so, with its state and health text when the server gives them."""
    if not isinstance(state, dict):
        return "is not running"
    s, h = str(state.get("state") or ""), str(state.get("health") or "")
    if s == "RUNNING":
        return f"is RUNNING, health {h or 'not UP'}"
    return "is not running" + (f" ({s}, health {h})" if h else "")


#: the plugins whose kinds are indexed for search by the connector's layout (the server's SearchScope: the lake plugin and its names, the file store)
SCOPED_PLUGINS = frozenset({"lake", "delta", "iceberg", "postgres", "aerospike", "files", "memory"})


def indexed(kind: str, settings: dict) -> bool | None:
    """The server's SearchScope.indexed over a connector's effective (flattened) settings, as far as the settings decide it:
    ``layout.<kind>.search`` decides when present; a non-empty ``layout.<kind>.type-ahead`` indexes; a layout that names some other kind
    leaves this one out. When the layout decides nothing, the server's answer also depends on its own list of bulk kinds, which the
    doctor does not copy: None (the kind is then asked of DATA, which answers for every stored kind)."""
    # FileSourcePlugin also maps layout.<kind>.title to type-ahead; no shipped file uses it, and a mismatch can only cause a false red
    s = settings.get(f"layout.{kind}.search")
    if s is not None:
        return str(s).strip().lower() == "true"
    ta = lambda v: any(x.strip() for x in str(v or "").split(","))   # noqa: E731
    if ta(settings.get(f"layout.{kind}.type-ahead")):
        return True
    decides = any(k.startswith("layout.") and (k.endswith(".search") or (k.endswith(".type-ahead") and ta(v))) for k, v in settings.items())
    return False if decides else None


def searched(kind: str, running: list[str], states: dict, settings) -> bool:
    """Whether the kind is asked by a search: True unless every running carrier is a lake or file store whose effective settings the server
    shows and whose layout leaves the kind out of the search index (then DATA is asked). Unknown is a search, as before."""
    if not running:
        return True
    for c in running:
        plugin = str((states.get(c) or {}).get("plugin") or "")
        st = settings(c) if plugin in SCOPED_PLUGINS else None
        if st is None or indexed(kind, st) is True:
            return True
    return False


def feed_only_off(name: str, state: dict | None, settings: dict | None, feeds: list | None, tables: list | None = None) -> str:
    """Why a store not running is skipped, or "" (a failure, the rule). All must hold: the store is not RUNNING (a DEGRADED store is never
    skipped); every kind it carries (the server's list) is a dataset of a lake feed whose ``lake`` is the store's ``settings.lake``; every such
    feed is off in the server's resolved feed list (GET /api/v1/admin/feeds: ``enabled`` false, not ``running``) and has no run in its ledger
    (``lastRun``, ``lastSuccess``, ``rows`` null); and the server proves the lake empty (``lake_empty``: the demo snapshot and a partial run
    leave rows with no ledger success). Unreadable state, settings, feed list or proof: a failure."""
    if not isinstance(state, dict) or str(state.get("state") or "") == "RUNNING" or not isinstance(settings, dict) or feeds is None:
        return ""
    lake, kinds = str(settings.get("lake") or ""), [str(k) for k in state.get("kinds") or []]
    off = str(state.get("state") or "") == "DISABLED" or state.get("enabled") is False
    if not kinds and off:                                            # a store off in the settings may list no kinds of its own: the packs' use of it names them
        kinds = list(dict.fromkeys(str(k) for u in state.get("usedBy") or [] if isinstance(u, dict) for k in u.get("kinds") or []))
    if not lake or not kinds:
        return ""
    ids: list[str] = []
    for k in kinds:
        fill = [f for f in feeds if isinstance(f, dict) and str(f.get("lake") or "") == lake and k in [str(x) for x in f.get("datasets") or []]]
        if not fill:
            return ""                                                # a kind no feed fills: the store holds committed data
        for f in fill:
            if f.get("enabled") is not False or f.get("running") or f.get("lastRun") or f.get("lastSuccess") or f.get("rows") is not None:
                return ""                                            # an enabled feed, or one that ran
            ids.append(str(f.get("feed")))
    if not lake_empty(lake, state, tables, settings.get("lake-tables")):
        return ""
    return f"its lake {lake} is filled only by the feed(s) {', '.join(dict.fromkeys(ids))}, off in the settings: no data expected"


def lake_empty(lake: str, state: dict, tables: list | None, own=None) -> bool:
    """The server's proof that the store's part of the lake holds nothing: the store's health line says its folder is missing (LakeStatus
    "no such folder"), or GET /api/v1/admin/lakes/tables (``tables``; None: unreadable) shows no table that exists among the store's own
    tables (``own``: its ``lake-tables`` setting, a list or comma-separated; each named table must have its row in the answer, else nothing is
    proven; unset: every table of the lake), each saying "no ... table at". Another module's tables in the same lake say nothing of this store."""
    if "no such folder" in str(state.get("health") or ""):
        return True
    if tables is None:
        return False
    rows = [t for t in tables if isinstance(t, dict) and str(t.get("lake") or "") == lake]
    names = {n.strip() for n in (own if isinstance(own, list) else str(own or "").split(",")) if str(n).strip()}
    if names:
        mine = [t for t in rows if str(t.get("name") or "") in names]
        if {str(t.get("name") or "") for t in mine} != names:     # a named table the server does not list: nothing proven
            return False
        rows = mine
    if not rows:            # no row of the lake at all proves nothing
        return False
    for t in rows:
        err = str(t.get("error") or "")
        if not (err.startswith("no ") and " table at " in err):
            return False
    return True


#: the plugins of a store (the one ``lake`` plugin and its names, PluginAliases; duckdb; iceberg-external): a module's own data, never skipped
STORE_PLUGINS = frozenset({"lake", "delta", "iceberg", "postgres", "aerospike", "files", "memory", "duckdb", "iceberg-external"})


def is_store(name: str, doc: dict, states: dict) -> bool:
    """Whether the connector ``name`` is a store (its plugin, as its pack declares it or the server lists it, is one of STORE_PLUGINS). A store
    not running always fails, whatever its state: a store left without its root, lake or format is IDLE (not configured), and with
    ``DRISHTI_LAKE_ENABLED`` false every module store is DISABLED; either way the module has no data, which is no PASS."""
    d = (doc.get("connectors") or {}).get(name)
    plugins = {str(d.get("plugin") or "") if isinstance(d, dict) else "", str((states.get(name) or {}).get("plugin") or "")}
    return bool(plugins & STORE_PLUGINS)


SHIPPED_OFF = re.compile(r"^\$\{([A-Za-z0-9_.]+):false\}$")


def shipped_off(name: str, doc: dict, state: dict | None) -> str:
    """Why the store ``name``, not running, is skipped because its pack ships it off: its ``enabled`` is a setting that defaults to false
    (``${SETTING:false}``, such as a live lookup's cache behind the site's terms acknowledgement) and the server lists it off in the settings
    (DISABLED, or not loaded with ``enabled`` false). "" otherwise: a store the pack ships on that is off (DRISHTI_LAKE_ENABLED=false), or
    one turned on that failed or is left without its lake, is a failure."""
    d = (doc.get("connectors") or {}).get(name)
    m = SHIPPED_OFF.match(str(d.get("enabled") or "").strip()) if isinstance(d, dict) else None
    if not m or not isinstance(state, dict):
        return ""
    s = str(state.get("state") or "")
    if s == "DISABLED" or (s == "NOT_LOADED" and state.get("enabled") is False):
        return f"off as shipped ({m.group(1)} turns it on)"
    return ""


#: a connector's state (``GET /api/v1/admin/connectors``) that is off by the settings, never a fault: {state: what the skip line says}
OFF_STATES = {"DISABLED": "off in the settings", "OFFLINE": "off in the settings (offline mode)", "IDLE": "not configured"}


def off_reason(name: str, state: dict | None, not_configured: list) -> str:
    """Why the connector ``name`` (a network feed or other non-store connector: a store is never asked, ``is_store``), not running, is skipped rather than failed; "" when it counts as a failure. Skipped: one with nothing
    defined (Health's ``connectorsNotConfigured`` of its pack), one whose state is DISABLED, OFFLINE or IDLE, or one not loaded whose
    resolved ``enabled`` is false. Failed: one enabled that failed or did not start, one waiting for approval, and one whose state is unknown."""
    if name in not_configured:
        return "not configured"
    if not isinstance(state, dict):
        return ""
    s = str(state.get("state") or "")
    if s in OFF_STATES:
        return OFF_STATES[s]
    if s == "NOT_LOADED" and state.get("enabled") is False:
        return OFF_STATES["DISABLED"]
    return ""


def kind_connectors(doc: dict, states: dict, served: dict | None = None) -> dict[str, list[str]]:
    """{kind: the connectors that carry it}. When the server's connector list was read: each listed connector of the pack (or carrying one
    of its kinds) by its ``kinds`` as the server lists them, and the connector DATA names for a stored kind (``served``: {kind: connector},
    GET /api/v1/data). Otherwise each connector's ``kinds`` as the pack declares them. A connector switched off whose kinds other connectors
    serve (the server's ``servedBy``) is left out: its stand-ins carry the kind."""
    out: dict[str, list[str]] = {}
    if states:
        kinds_of = {str(k) for k in doc.get("kinds") or []}
        for name, st in states.items():
            if st.get("servedBy"):
                continue
            for k in dict.fromkeys(str(x) for x in st.get("kinds") or []):
                if name in (doc.get("connectors") or {}) or k in kinds_of:
                    out.setdefault(k, []).append(name)
        for k, c in (served or {}).items():
            if k in kinds_of and c and c not in out.get(k, []) and not (states.get(c) or {}).get("servedBy"):
                out.setdefault(k, []).append(c)
        return out
    for name, d in (doc.get("connectors") or {}).items():
        for k in dict.fromkeys(str(x) for x in ((d or {}).get("kinds") or [] if isinstance(d, dict) else [])):
            out.setdefault(k, []).append(str(name))
    return out


def loaded_modules(op, server: str) -> list[str]:
    """The modules the running server loaded (``modules`` of its /public/about, asked as the console's service identity); [] when it names
    none. Raises servicecred.Refused, in words, when the server refuses the credential or none is configured."""
    code, body = _get(op, server.rstrip("/") + "/public/about", headers=_cred())
    _sc().check(code, "/public/about")
    try:
        doc = json.loads(body.decode("utf-8", "replace")) if code == 200 else {}
    except ValueError:
        doc = {}
    mods = doc.get("modules") if isinstance(doc, dict) else None
    return [str(m) for m in mods] if isinstance(mods, list) else []


def application_skipped(seen: list[str], env=None, resolution=None) -> list[str]:
    """The application modules (installed here, with declared checks) whose checks were not asked: the server named none (``seen`` empty)
    because no service credential is configured. [] when the server named modules, when a secret is set, or when no application declares checks."""
    if seen or _sc().secret(env):
        return []
    import resolved
    if resolution is None:
        resolution = resolved.current()
    return sorted({r.module for r in resolution.resources.all(ACCEPTANCE_KIND) if r.module})


def declared_checks(modules: list[str], resolution=None) -> list[dict]:
    """The checks of every ``*.acceptance.yaml`` the one resolver finds (kind ``acceptance``): the release's and the site's files, then those
    of the loaded ``modules`` (a module's file of a module the server did not load is not asked). Each check carries ``source`` (its file)."""
    import yaml
    if resolution is None:
        import resolved
        resolution = resolved.current()
    out = []
    for r in resolution.resources.all(ACCEPTANCE_KIND):
        if r.module and r.module not in modules:
            continue
        doc = yaml.safe_load(pathlib.Path(r.path).read_text(encoding="utf-8")) or {}
        for c in ((doc.get("acceptance") or {}).get("checks") or []):
            if isinstance(c, dict) and c.get("name") and c.get("get"):
                out.append({**c, "source": str(r.path), "module": r.module})
    return out


def _field(doc, path: str):
    """``a.b.c`` of a JSON answer (a list index as a number); None when absent."""
    for part in str(path).split("."):
        if isinstance(doc, dict):
            doc = doc.get(part)
        elif isinstance(doc, list) and part.isdigit() and int(part) < len(doc):
            doc = doc[int(part)]
        else:
            return None
    return doc


def _number(v) -> bool:
    return isinstance(v, (int, float)) and not isinstance(v, bool)


def run_check(op, console: str, server: str, check: dict, cmd, restart: str, expect: dict) -> list[dict]:
    """One declared check: its ``open`` pages (what a person opens first) and its ``get`` answer, through the console (``via: console``, the
    default, signed in) or of the server (``via: server``); one result per ``expect`` entry (``field``, and ``equals`` (a number compared
    whole, else text), else non-empty), or one for the answer itself when it expects nothing. A failure's fix: the check's ``fix`` (a
    drishti.py command) then a restart, else ``status``."""
    name = str(check["name"])
    base = (server if str(check.get("via") or "console") == "server" else console).rstrip("/")
    timeout = float(check.get("timeout") or 60)
    fix_line = (cmd(*str(check["fix"]).split()) + restart) if check.get("fix") else cmd("status")
    try:
        for page in check.get("open") or []:
            with op.open(base + str(page), timeout=timeout) as r:
                r.read()
        with op.open(base + str(check["get"]), timeout=timeout) as r:
            raw = r.read()
    except urllib.error.HTTPError as e:
        detail = ""
        try:
            detail = json.loads(e.read(4000) or b"{}").get("detail") or ""
        except (ValueError, OSError, AttributeError):
            pass
        return [_a("fail", name, f"the {'server' if base == server.rstrip('/') else 'console'} answered HTTP {e.code}"
                   + (f": {detail[:200]}" if detail else ""), fix_line)]
    except OSError as e:
        return [_a("fail", name, f"no answer from {base}: {e}", cmd("status"))]
    wants = [w for w in check.get("expect") or [] if isinstance(w, dict) and w.get("field")]
    if not wants:
        return [_a("ok", name, f"{check['get']} answers")]
    try:
        doc = json.loads(raw.decode("utf-8", "replace"))
    except ValueError:
        return [_a("fail", name, f"{check['get']} answered no JSON", fix_line)]
    out = []
    for w in wants:
        label = f"{name} {w.get('label') or w['field']}"
        got = _field(doc, w["field"])
        want = expect.get(label, w.get("equals"))
        if want is None:
            good = got not in (None, "", [], {})
        elif _number(want):
            good = _number(got) and round(got) == round(want)
        else:
            good = str(got) == str(want)
        shown = f"{got:,.0f}" if _number(got) else ("no figure" if got is None else str(got))
        wanted = f"{want:,}" if _number(want) else str(want)
        out.append(_a("ok" if good else "fail", label, shown if good else
                      (f"{shown}; the release's figure is {wanted}" if want is not None else f"{shown}: empty") + f" ({pathlib.Path(check.get('source') or '').name or 'declared'})",
                      "" if good else fix_line))
    return out


def render_acceptance(results: list[dict], say=print) -> None:
    """One ``[WARN] <what>: <why>`` line per warning (a kind that returned no record), then one PASS line, or one ``[FAIL] <what>: <why>.
    Fix: <command>`` line per problem; nothing else. A warning never fails the run (:func:`exit_code`)."""
    bad = [r for r in results if r["level"] == "fail"]
    warns = [r for r in results if r["level"] == "warn"]
    for r in warns:
        say(f"[WARN] {r['name']}: {r['detail']}")
    if bad:
        procs = _procs()
        for r in bad:
            say(procs.fail(r["name"], r["detail"], r["fix"] or "see the line above"))
        return
    skips = [r for r in results if r["level"] == "skip"]
    for r in skips:
        say(f"{r['name']} skipped: {r['detail']}")
    got = {r["name"]: r["detail"] for r in results}
    who = next((d.split(" signed in")[0] for n, d in got.items() if n == "sign-in"), ACCEPT_USER)
    declared = [f"{r['name']} {r['detail']}" for r in results if r["name"] not in _KERNEL_STEPS and r["level"] == "ok"]
    notes = ["kernel only; application check skipped"] if any(r["name"] == "application check" for r in skips) else []   # an off connector is no gap
    notes += [f"{len(warns)} kind check(s) to review"] if warns else []
    head = f"PASS ({'; '.join(notes)})" if notes else "PASS"
    say(f"{head}  Drishti acceptance: {' and '.join(declared) or 'the kernel steps'}; "
        f"{got.get('server', '')}, console {got.get('console', '')}, signed in as {who}")
