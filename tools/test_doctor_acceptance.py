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

"""``drishti.py doctor --acceptance`` (docs/plans/FIRST_RUN_ROBUSTNESS.md D9, matrix row 01): the server's health, the console and its way
to the server, the development administrator's sign-in ONLY under the demo profile, then every DECLARED check (the release's
config/acceptance/*.acceptance.yaml and each loaded module's tests/<id>.acceptance.yaml, found by the one resolver) with its figures exact;
one PASS line or one ``[FAIL] ... Fix: <command>`` per problem; exit 0 or 1.

The unit tests run against a small stand-in server and console on free loopback ports (never the owner's 18480/17480/18791/18792).
``test_e2e_first_run_on_linux`` is the one Linux end-to-end run (row 01 with 02, 10, 12, 56, 67, 69 under the three oracles); it needs a
built jar and the modules, takes some minutes and runs only with DRISHTI_FIRSTRUN_E2E=1."""
from __future__ import annotations

import http.server
import io
import json
import os
import shutil
import socket
import subprocess
import sys
import threading
import time
from pathlib import Path
from urllib.parse import parse_qs, urlparse

import pytest

TOOLS = Path(__file__).resolve().parent
for p in (str(TOOLS), str(TOOLS / "launch")):
    if p not in sys.path:
        sys.path.insert(0, p)
import devsecrets  # noqa: E402
import doctor  # noqa: E402
import matrix_oracles as mo  # noqa: E402

DEMO = "/home/x/dev.ini,/install/drishti/config/profiles/demo.ini"
PASSWORD = devsecrets.DEV["DRISHTI_SEED_PASSWORD"]
FIGURE, OTHER = 1_234_567, 7_654_321
#: a module's declared check (as a module's tests/sample.acceptance.yaml holds it) and the release's own
MODULE_CHECK = {"name": "FIG ALL", "open": ["/go?q=FIG%20ALL"], "get": "/m/sample/api/figures?scope=ALL", "timeout": 30,
                "fix": "lake demo --engine java", "source": "sample.acceptance.yaml", "module": "sample",
                "expect": [{"label": "first", "field": "figure", "equals": FIGURE}, {"label": "second", "field": "other", "equals": OTHER}]}
KERNEL_CHECKS = [{"name": "about", "via": "server", "get": "/public/about", "expect": [{"field": "product"}], "source": "kernel.acceptance.yaml"},
                 {"name": "home", "get": "/t", "source": "kernel.acceptance.yaml"}]


def free_port() -> int:
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        port = s.getsockname()[1]
    assert port not in mo.OWNER_PORTS
    return port


class Stand:
    """A stand-in server (/actuator/health, /public/about) and console (/healthz, /readyz, /login, /go, /m/sample/api/figures) on two loopback ports."""

    def __init__(self, var=FIGURE, es=OTHER, server_up=True, ready=True, password=PASSWORD, var_status=200, profile=None):
        self.profile = profile
        self.var, self.es, self.server_up, self.ready, self.password, self.var_status = var, es, server_up, ready, password, var_status
        self.seen = []
        self.not_ready = 0                                  # how many readiness answers say DOWN (connectors still starting) before UP
        stand = self

        class H(http.server.BaseHTTPRequestHandler):
            def log_message(self, *a):
                pass

            def send(self, code, body=b"", ctype="application/json", headers=()):
                self.send_response(code)
                self.send_header("Content-Type", ctype)
                for k, v in headers:
                    self.send_header(k, v)
                self.send_header("Content-Length", str(len(body)))
                self.end_headers()
                self.wfile.write(body)

            def do_GET(self):
                u = urlparse(self.path)
                stand.seen.append(("GET", self.server.server_port, u.path))
                signed = "session=ok" in (self.headers.get("Cookie") or "")
                if self.server.server_port == stand.sport and u.path == "/public/about":
                    return self.send(200, json.dumps({"product": "Drishti", "modules": ["sample"], **({"profile": stand.profile} if stand.profile else {})}).encode())
                if self.server.server_port == stand.sport and u.path == "/actuator/health/readiness" and stand.not_ready > 0:
                    stand.not_ready -= 1
                    return self.send(503, json.dumps({"status": "DOWN", "details": {"waitingFor": ["connectors: still starting refdata"]}}).encode())
                if self.server.server_port == stand.sport:
                    return self.send(200 if stand.server_up else 503, json.dumps({"status": "UP" if stand.server_up else "DOWN"}).encode())
                if u.path == "/healthz":
                    return self.send(200, b'{"status":"UP"}')
                if u.path == "/readyz":
                    return self.send(200 if stand.ready else 503, json.dumps({"status": "UP"} if stand.ready else {"status": "DOWN", "detail": "connect refused"}).encode())
                if u.path in ("/t", "/login"):
                    return self.send(200, b"<html>home</html>" if signed else b"<form>password</form>", "text/html")
                if not signed:
                    return self.send(303, b"", headers=[("Location", "/login")])
                if u.path == "/go":
                    return self.send(200, b"<html>figures</html>", "text/html")
                if u.path == "/m/sample/api/figures" and parse_qs(u.query).get("scope") == ["ALL"]:
                    if stand.var_status != 200:
                        return self.send(stand.var_status, b'{"code":"DRS-1","detail":"no demo lake"}')
                    return self.send(200, json.dumps({"scope": "ALL", "figure": stand.var, "other": stand.es}).encode())
                return self.send(404)

            def do_POST(self):
                body = parse_qs(self.rfile.read(int(self.headers.get("Content-Length") or 0)).decode())
                stand.seen.append(("POST", self.server.server_port, self.path, body.get("user", [""])[0]))
                if body.get("password", [""])[0] == stand.password:
                    return self.send(303, b"", headers=[("Location", "/t"), ("Set-Cookie", "session=ok; Path=/")])
                return self.send(401, b"<form>Unknown user or wrong password. password</form>", "text/html")

        self.servers = []
        for _ in range(2):
            s = http.server.ThreadingHTTPServer(("127.0.0.1", free_port()), H)
            threading.Thread(target=s.serve_forever, daemon=True).start()
            self.servers.append(s)
        self.sport, self.cport = self.servers[0].server_port, self.servers[1].server_port

    def close(self):
        for s in self.servers:
            s.shutdown()
            s.server_close()

    def check(self, settings=DEMO, env=None, wait=0, checks=None, **kw):
        return doctor.acceptance(f"http://127.0.0.1:{self.cport}", PASSWORD, wait=wait, server=f"http://127.0.0.1:{self.sport}",
                                 settings=settings, keys={}, env=env or {}, checks=KERNEL_CHECKS + [MODULE_CHECK] if checks is None else checks, **kw)


@pytest.fixture()
def stand():
    made = []

    def make(**kw):
        s = Stand(**kw)
        made.append(s)
        return s
    yield make
    for s in made:
        s.close()


def lines(results) -> list[str]:
    out = []
    doctor.render(results, say=out.append)
    return out


def test_row01_the_declared_figures_give_one_pass_line_and_exit_0(stand):
    s = stand()
    res = s.check()
    out = lines(res)
    assert doctor.exit_code(res) == 0 and len(out) == 1 and out[0].startswith("PASS"), out
    assert "1,234,567" in out[0] and "7,654,321" in out[0] and "drishti-dev-admin" in out[0] and "about product Drishti" in out[0]
    assert ("POST", s.cport, "/login", "drishti-dev-admin") in s.seen and ("GET", s.cport, "/m/sample/api/figures") in s.seen
    assert ("GET", s.cport, "/go") in s.seen and ("GET", s.cport, "/t") in s.seen
    assert ("GET", s.sport, "/actuator/health") in s.seen and ("GET", s.cport, "/readyz") in s.seen


def test_a_framework_install_passes_on_the_kernel_checks_alone(stand):
    """B1 (i9e): a framework-only install declares no module's check: the kernel's steps and the release's own file pass, no figure asked."""
    s = stand()
    res = s.check(checks=KERNEL_CHECKS)
    out = lines(res)
    assert doctor.exit_code(res) == 0 and len(out) == 1 and out[0].startswith("PASS"), out
    assert not [x for x in s.seen if x[2].startswith("/m/")], "no module's answer is asked"


@pytest.mark.parametrize("var, es, bad", [(FIGURE + 1, OTHER, "first"), (FIGURE, 0, "second"), (None, None, "first")])
def test_a_figure_that_is_not_the_releases_is_one_fail_with_the_lake_line(stand, var, es, bad):
    res = stand(var=var, es=es).check()
    out = lines(res)
    assert doctor.exit_code(res) == 1 and all(l.startswith("[FAIL] ") and "Fix: " in l for l in out)
    assert any(bad in l and "lake demo --engine java" in l for l in out)
    assert len(out) == (2 if var is None else 1), "one line per wrong figure, nothing else"


def test_the_dev_admin_signs_in_only_under_the_demo_profile(stand):
    s = stand()
    res = s.check(settings="/home/x/dev.ini")
    out = lines(res)
    assert doctor.exit_code(res) == 1 and len(out) == 1 and out[0].startswith("[FAIL] demo profile: ")
    assert "--profile demo doctor --acceptance" in out[0] and "--settings /home/x/dev.ini" in out[0]
    assert not [x for x in s.seen if x[0] == "POST"], "no sign-in was tried"
    res = s.check(settings="/home/x/dev.ini", env={"DRISHTI_SEED_PASSWORD": PASSWORD, "DRISHTI_SEED_USERNAME": "admin2"})
    assert ("POST", s.cport, "/login", "admin2") in s.seen and doctor.exit_code(res) == 0, "another profile: the administrator named by the environment"


def test_a_wrong_password_is_one_fail_naming_the_secrets(stand):
    res = stand(password="something else").check()
    out = lines(res)
    assert len(out) == 1 and out[0].startswith("[FAIL] sign-in: drishti-dev-admin was refused") and "start all --demo" in out[0]


def test_server_down_and_console_down_are_one_fail_each(stand):
    s = stand(server_up=False)
    out = lines(s.check())
    assert len(out) == 1 and out[0].startswith("[FAIL] server: ") and "start all --demo" in out[0]
    gone = free_port()
    res = doctor.acceptance(f"http://127.0.0.1:{gone}", PASSWORD, server=f"http://127.0.0.1:{free_port()}", settings=DEMO, keys={}, env={})
    out = lines(res)
    assert [l.split(":")[0] for l in out] == ["[FAIL] server", "[FAIL] console"] and doctor.exit_code(res) == 1


def test_a_console_that_cannot_reach_its_server_is_named(stand):
    out = lines(stand(ready=False).check())
    assert len(out) == 1 and out[0].startswith("[FAIL] console to server: ") and "connect refused" in out[0]


def test_an_error_answer_for_var_bank_names_the_servers_words(stand):
    out = lines(stand(var_status=503).check())
    assert len(out) == 1 and out[0].startswith("[FAIL] FIG ALL: the console answered HTTP 503: no demo lake")


def test_wait_waits_for_the_server_to_come_up(stand):
    s = stand(server_up=False)
    threading.Timer(1.0, lambda: setattr(s, "server_up", True)).start()
    assert doctor.exit_code(s.check(wait=20)) == 0


def test_the_checks_wait_for_readiness_and_a_server_still_starting_its_connectors_fails_without_wait(stand):
    s = stand()
    s.not_ready = 10**6                                      # never ready: no data check is asked, one fail says what it waits for
    res = s.check(checks=KERNEL_CHECKS)
    bad = [r for r in res if r["name"] == "ready"]
    assert bad and bad[0]["level"] == "fail" and "connectors: still starting refdata" in bad[0]["detail"]
    assert not any(r["name"] in ("about", "home") for r in res)
    assert ("GET", s.sport, "/public/about") not in s.seen
    s2 = stand()
    s2.not_ready = 2                                          # ready on the third look: --wait waits for it, then the checks run
    res2 = s2.check(checks=KERNEL_CHECKS, wait=30)
    assert [r["level"] for r in res2 if r["name"] == "ready"] == ["ok"], res2
    assert all(r["level"] == "ok" for r in res2), res2
    assert s2.not_ready == 0


def test_wait_ready_reads_healths_ready_and_what_it_waits_for_with_the_token_secret(monkeypatch):
    answers = [(200, json.dumps({"ready": False, "readyWaitingFor": ["connectors: still starting refdata"], "connectorsStarting": ["refdata"]}).encode()),
               (200, json.dumps({"ready": True, "connectorsStarting": []}).encode())]
    asked = []

    def fake_get(op, url, timeout=5, headers=None, limit=20000):
        asked.append((url, bool(headers)))
        return answers.pop(0) if len(answers) > 1 else answers[0]
    monkeypatch.setattr(doctor, "_get", fake_get)
    monkeypatch.setattr(doctor._sc(), "secret", lambda env: "s" * 40)
    monkeypatch.setattr(doctor._sc(), "token_as", lambda *a: "t")
    r = doctor.wait_ready(None, "http://h:1", "u", {}, time.time() + 60, sleep=lambda s: None)
    assert r["level"] == "ok" and asked[0] == ("http://h:1/api/v1/admin/health", True) and len(asked) == 2
    answers[:] = [(200, json.dumps({"ready": False, "readyWaitingFor": [], "connectorsStarting": ["refdata"]}).encode())]
    r = doctor.wait_ready(None, "http://h:1", "u", {}, 0, sleep=lambda s: None)
    assert r["level"] == "fail" and "connectors still starting: refdata" in r["detail"]


def test_the_ports_come_from_the_settings_files_and_no_proxy_is_used(stand, monkeypatch):
    s = stand()
    monkeypatch.setenv("HTTP_PROXY", mo.DEAD)
    monkeypatch.setenv("http_proxy", mo.DEAD)
    monkeypatch.setenv("NO_PROXY", "")
    monkeypatch.setenv("no_proxy", "")
    res = doctor.acceptance(f"http://127.0.0.1:{s.cport}", PASSWORD, settings=DEMO, keys={"server.port": str(s.sport)}, env={}, checks=KERNEL_CHECKS)
    assert doctor.exit_code(res) == 0, lines(res)


def test_json_output_carries_every_step():
    res = [doctor._a("ok", "server", "x"), doctor._a("fail", "console", "y", "z")]
    assert json.loads(json.dumps({"ok": doctor.exit_code(res) == 0, "checks": res}))["checks"][1]["fix"] == "z"


def test_the_cli_names_the_acceptance_and_its_options():
    r = subprocess.run([sys.executable, str(TOOLS / "drishti.py"), "doctor", "--help"], capture_output=True, text=True, timeout=120)
    assert r.returncode == 0 and "--acceptance" in r.stdout and "--wait" in r.stdout and "--expect" in r.stdout


def test_the_cli_refuses_the_dev_admin_without_the_demo_profile(tmp_path):
    """A stack that answers but is not a demo stack (its /public/about names no demo profile): the dev administrator is never tried."""
    env = mo.oracle_env(tmp_path)
    stand = Stand(profile=None)
    try:
        r = mo.drishti("doctor", "--acceptance", "--console", f"http://127.0.0.1:{stand.cport}", "--server", f"http://127.0.0.1:{stand.sport}", env=env)
    finally:
        stand.close()
    assert r.returncode == 1 and "[FAIL] demo profile:" in r.stdout and "--profile demo doctor --acceptance" in r.stdout
    assert not any(s[0] == "POST" for s in stand.seen)
    assert not mo.output_problems(r.stdout + r.stderr) and not mo.calls(tmp_path)


# ---- the one Linux end-to-end run (section E-full on Linux; plan B1 "E") ------------------------------------------------------------------

E2E = os.environ.get("DRISHTI_FIRSTRUN_E2E") == "1"
SPORT, CPORT = int(os.environ.get("DRISHTI_FIRSTRUN_SERVER_PORT", "18991")), int(os.environ.get("DRISHTI_FIRSTRUN_CONSOLE_PORT", "17991"))


def _copy_checkout(dest: Path) -> None:
    """This checkout as a person unzips it (tracked and new files, no .git), with the built jar and modules (the build's outputs)."""
    files = subprocess.run(["git", "-C", str(mo.ROOT), "ls-files", "-co", "--exclude-standard", "-z"], capture_output=True, check=True).stdout
    for rel in filter(None, files.decode().split("\0")):
        src = mo.ROOT / rel
        if src.is_file() and not src.is_symlink():
            (dest / rel).parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(src, dest / rel)
    for pat in ("lib/drishti-server-*-exec.jar", "modules/*.dmod", "modules/first-party.yaml"):
        for f in mo.ROOT.glob(pat):
            shutil.copy2(f, dest / f.relative_to(mo.ROOT))


def _printed_offline_command(text: str) -> tuple[Path, list[list[str]]]:
    """(the folder, the commands) of the offline pip commands setup printed for the owner (``cd <folder>   then   <python> -m pip
    install --no-index --find-links <pack> -r requirements.txt   then   ... -r ../config/compute/locks/python.lock``)."""
    import shlex
    for line in text.splitlines():
        if "--no-index" in line and "-m pip install" in line:
            part = line[line.index("cd "):].split("   or   ")[0]
            cd, *cmds = part.split("   then   ")
            return Path(shlex.split(cd)[1]), [shlex.split(c) for c in cmds]
    raise AssertionError("setup printed no offline pip command:\n" + text[-3000:])


@pytest.mark.skipif(not E2E, reason="NEED DRISHTI_FIRSTRUN_E2E: the Linux end-to-end run (the built jar and modules; minutes)")
def test_e2e_first_run_on_linux():
    """The owner's way, on a fresh Python: setup checks and prints the pip command (it installs nothing); the owner runs it; setup is
    ready; a second setup changes no byte; lake demo; start all --demo; doctor --acceptance PASS; stop all. The Python is the one the owner
    configures (DRISHTI_PYTHON) behind a script that lands his pip installs in a scratch folder; no environment is made."""
    assert not ({SPORT, CPORT} & set(mo.OWNER_PORTS))
    scratch = Path(os.environ.get("DRISHTI_FIRSTRUN_SCRATCH") or (Path.home() / "drishti-bench-scratch" / "firstrun-e2e"))
    pack_src = Path(os.environ.get("DRISHTI_FIRSTRUN_PACK") or (Path.home() / "drishti-bench-scratch" / "firstrun-pack"))
    base = os.environ.get("DRISHTI_PYTHON") or ""
    assert pack_src.is_dir() and any(pack_src.glob("*.whl")), f"the harness's wheel pack ({pack_src}): pip download the requirements into it once"
    if not base:
        pytest.skip("no interpreter configured: set DRISHTI_PYTHON to the owner's Python 3.10+ (no environment is made for it)")
    shutil.rmtree(scratch, ignore_errors=True)
    owner_bin = scratch.parent / (scratch.name + "-py")              # the owner's interpreter as configured: a script, outside the scratch home
    site = scratch.parent / (scratch.name + "-site")                 # where the owner's own pip installs land (PIP_TARGET), seen through PYTHONPATH
    shutil.rmtree(owner_bin, ignore_errors=True)
    shutil.rmtree(site, ignore_errors=True)
    home = scratch / "John Smith"
    checkout = home / "IdeaProjects" / "drishti-platform (1)" / "drishti"
    old = scratch / "old clone"
    assert list(mo.ROOT.glob("lib/drishti-server-*-exec.jar")), "build the jar first (build jar)"
    system_before = mo.system_python_state()                         # the owner's operating-system Python, before the whole run
    owner_bin.mkdir(parents=True)
    site.mkdir(parents=True)
    wrapper = owner_bin / "python3"                                   # Drishti runs Python isolated (-I, no PYTHONPATH): the script lets the owner's folder through
    wrapper.write_text('#!/bin/bash\nargs=()\nfor a in "$@"; do\n  [ "$a" = -I ] && a=-s\n  args+=("$a")\ndone\n'
                       f"export PIP_TARGET='{site}' PYTHONPATH='{site}'\nexec '{base}' \"${{args[@]}}\"\n", encoding="utf-8")
    wrapper.chmod(0o755)
    py = str(wrapper)
    _copy_checkout(checkout)
    shutil.copytree(pack_src, home / "drishti-wheels")                # the owner unzipped the pack where START_HERE says
    (home / "drishti-envs").mkdir(parents=True)
    (home / "drishti-envs" / "dev.ini").write_text(f"[drishti]\ndrishti.home={old}\ndrishti.data.dir={old}/data\n", encoding="utf-8")
    env = mo.oracle_env(scratch, home=home, DRISHTI_PYTHON=py, DRISHTI_HOME=old, DRISHTI_DATA_DIR=old / "data",
                        DRISHTI_MODULES_HOME=old / "modules", DRISHTI_TMP_DIR=old / "tmp", DRISHTI_LIB_PATH=old / "lib")
    run = lambda *a, t=1800: mo.drishti(*a, env=env, python=py, home=checkout, cwd=checkout, timeout=t)   # noqa: E731
    problems = []
    try:
        bare = mo.snapshot(site)
        r0 = run("setup")                                            # a fresh Python: checked, NOTHING installed, the command printed
        if r0.returncode == 0:
            pytest.skip("the configured interpreter already holds Drishti's libraries: this run needs one lacking them")
        assert r0.returncode == 1 and "[FAIL] libraries" in r0.stdout and r0.stdout.rstrip().splitlines()[-1].startswith("Drishti is NOT ready:")
        assert "[move]" in r0.stdout and mo.snapshot(site) == bare, "setup installed nothing into the Python"
        folder, commands = _printed_offline_command(r0.stdout)
        assert folder == checkout / "drishti-console" and len(commands) == 2 and all(c[0] == py for c in commands)
        assert commands[0][-2:] == ["-r", "requirements.txt"] and commands[1][-2:] == ["-r", "../config/compute/locks/python.lock"]
        for words in commands:                                         # the owner runs them himself, in turn
            owner = subprocess.run(words, cwd=folder, env=env, capture_output=True, text=True, timeout=1800)
            assert owner.returncode == 0, owner.stdout[-2000:] + owner.stderr[-2000:]
        r1 = run("setup")
        assert r1.returncode == 0 and "Drishti is ready." in r1.stdout, r1.stdout + r1.stderr
        problems += mo.output_problems(r1.stdout, setup=True)
        before, installed = mo.snapshot(scratch, skip=("/oracle/",)), mo.snapshot(site)
        r2 = run("setup")
        assert r2.returncode == 0 and r2.stdout.rstrip().endswith("Drishti is ready."), r2.stdout + r2.stderr
        assert "[made]" not in r2.stdout and "[move]" not in r2.stdout
        assert mo.changed(before, mo.snapshot(scratch, skip=("/oracle/",))) == [], "the second setup changed no byte"
        assert mo.snapshot(site) == installed, "setup left the Python's site-packages byte-identical"
        ini = home / "drishti-envs" / "dev.ini"                      # the person picks ports of their own (the owner's are in use)
        ini.write_text(ini.read_text(encoding="utf-8") + f"\n[server]\nserver.port={SPORT}\n\n[console.server]\nport={CPORT}\n", encoding="utf-8")
        r3 = run("lake", "demo", "--engine", "java")
        assert r3.returncode == 0, r3.stdout[-3000:] + r3.stderr[-3000:]
        r4 = run("start", "all", "--demo", "--server-port", SPORT, "--console-port", CPORT, t=900)
        assert r4.returncode == 0, r4.stdout[-3000:] + r4.stderr[-3000:]
        problems += mo.output_problems(r4.stdout + r4.stderr)
        r5 = run("--profile", "demo", "doctor", "--acceptance", "--console", f"http://127.0.0.1:{CPORT}", "--wait", "300", t=900)
        out = r5.stdout.strip().splitlines()
        assert r5.returncode == 0 and len(out) == 1 and out[0].startswith("PASS"), r5.stdout + r5.stderr
        assert "about product" in out[0], "the release's own checks ran"
    finally:
        r6 = run("stop", "all", t=300)
    assert r6.returncode == 0, r6.stdout + r6.stderr
    assert not old.exists(), "nothing was made in the old clone's folder"
    assert not [p for p in scratch.rglob("pyvenv.cfg")] and not [p for p in scratch.rglob("." + "venv")], "no virtual environment"
    assert not mo.net(scratch), mo.net(scratch)
    assert not [c for c in mo.calls(scratch) if c.split()[0] in ("pip", "pip3", "python", "python3", "git", "curl", "wget")], mo.calls(scratch)
    assert not problems, problems
    system_after = mo.system_python_state()
    assert system_after == system_before, {k: (system_before.get(k), v) for k, v in system_after.items() if system_before.get(k) != v}
    print(f"system Python untouched: {', '.join(system_before)}")


def test_a_demo_stack_started_elsewhere_passes_without_the_demo_profile_when_the_server_says_demo(stand):
    """D9: no --profile demo on this command, but the server's /public/about says profile demo (and --server names it): sign in; else the clear [FAIL]."""
    s = stand(profile="demo")
    res = s.check(settings="/home/x/dev.ini")
    assert doctor.exit_code(res) == 0 and lines(res)[0].startswith("PASS")
    other = stand()
    res = other.check(settings="/home/x/dev.ini")
    assert doctor.exit_code(res) == 1 and "demo profile" in lines(res)[0] and not [x for x in other.seen if x[0] == "POST"]



def test_an_expected_figure_given_on_the_command_line_replaces_the_declared_one(stand):
    res = stand(var=42).check(expect={"FIG ALL first": 42})
    assert doctor.exit_code(res) == 0, lines(res)


class _Res:
    """A stand-in resolution: the resolver's files of the kind ``acceptance``."""

    def __init__(self, rows):
        self.resources = self
        self.rows = rows

    def all(self, kind):
        assert kind == doctor.ACCEPTANCE_KIND
        return self.rows


def test_the_declared_checks_are_the_releases_and_the_loaded_modules_only(tmp_path):
    from types import SimpleNamespace as NS
    kernel = tmp_path / "kernel.acceptance.yaml"
    kernel.write_text("acceptance:\n  checks:\n    - {name: about, via: server, get: /public/about}\n")
    mod = tmp_path / "sample.acceptance.yaml"
    mod.write_text("acceptance:\n  checks:\n    - {name: FIG, get: /m/sample/api/f, expect: [{field: figure, equals: 3}]}\n")
    other = tmp_path / "other.acceptance.yaml"
    other.write_text("acceptance:\n  checks:\n    - {name: OTHER, get: /m/other/api/f}\n")
    res = _Res([NS(path=kernel, module=None), NS(path=mod, module="sample"), NS(path=other, module="other")])
    assert [c["name"] for c in doctor.declared_checks(["sample"], res)] == ["about", "FIG"]
    assert [c["name"] for c in doctor.declared_checks([], res)] == ["about"], "a kernel-only server: the release's checks alone"


def test_the_release_declares_its_own_checks_and_names_no_module():
    import yaml
    files = sorted((TOOLS.parent / "config" / "acceptance").glob("*.acceptance.yaml"))
    assert files, "config/acceptance holds the release's checks"
    for f in files:
        checks = yaml.safe_load(f.read_text(encoding="utf-8"))["acceptance"]["checks"]
        assert checks and all(c.get("name") and c.get("get") for c in checks)
        assert not [c for c in checks if str(c["get"]).startswith("/m/")], f"{f.name}: the release asks no module's answer"
    import module_layout
    layout = yaml.safe_load(module_layout.LAYOUT.read_text(encoding="utf-8"))
    kind = next(r for r in layout["resources"] if r["kind"] == doctor.ACCEPTANCE_KIND)
    assert kind["module"] in layout["content"] and kind["site"]["default"] == "config:acceptance"


def test_the_doctor_holds_no_modules_figures():
    text = (TOOLS / "doctor.py").read_text(encoding="utf-8")
    assert "/m/" + "banking" not in text and "167" + "_372" not in text and "VAR " + "BANK" not in text


def test_a_module_proves_each_kind_it_declares_and_nothing_is_inferred_for_it(tmp_path):
    from types import SimpleNamespace
    (tmp_path / "m").mkdir()
    (tmp_path / "m" / "module.yaml").write_text("id: m\nacceptance:\n  proofs:\n    - {kind: trade, query: search TRD}\n    - {kind: pv, data: true}\n"
                                                "    - {kind: var, computed: from the positions}\n    - {kind: feed, query: search FD}\n", encoding="utf-8")
    res = SimpleNamespace(modules={"m": SimpleNamespace(folder=tmp_path / "m", home=tmp_path / "m"), "n": SimpleNamespace(folder=None, home=tmp_path / "n")})
    got = doctor.module_proofs(["m", "n"], res)
    assert got["n"] is None and [p["kind"] for p in got["m"]] == ["trade", "pv", "var", "feed"]

    def get(path):
        if path.startswith("/api/v1/search"):
            return 200, {"rows": [{"id": "T1"}]}
        if path.endswith("/count") or "/count?" in path:
            return 200, {"total": 3}
        return 200, {"dates": ["2026-12-30"], "columns": [{"name": "id"}]}
    levels = [doctor.proof_check(get, p, "m", "st", {"feed": "fd-conn"}, {"fd-conn": "off in the settings"})["level"] for p in got["m"]]
    assert levels == ["ok", "ok", "skip", "skip"]
    assert doctor.proof_check(get, {"kind": "x"}, "m", "st", {}, {})["level"] == "fail"


def test_a_proofs_expected_rows_are_compared_and_too_few_is_a_failure():
    def get(path):
        if path.startswith("/api/v1/search"):
            return 200, {"rows": [{"id": "T1"}, {"id": "T2"}]}
        if path.endswith("/count") or "/count?" in path:
            return 200, {"total": 3}
        return 200, {"dates": ["2026-12-30"], "columns": [{"name": "id"}]}
    assert doctor.proof_check(get, {"kind": "trade", "query": "search TRD", "expect": {"rows": 2}}, "m", "st", {}, {})["level"] == "ok"
    short = doctor.proof_check(get, {"kind": "trade", "query": "search TRD", "expect": {"rows": 5}}, "m", "st", {}, {})
    assert short["level"] == "fail" and "expects at least 5" in short["detail"]
    assert doctor.proof_check(get, {"kind": "pv", "data": True, "expect": {"rows": 4}}, "m", "st", {}, {})["level"] == "fail"
    assert doctor.proof_check(get, {"kind": "pv", "data": True, "expect": {"rows": 3}}, "m", "st", {}, {})["level"] == "ok"
    assert doctor.expected_rows({"expect": {"rows": True}}) == 0 and doctor.expected_rows({}) == 0


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]


def _installed_application(module="sample-app"):
    """A resolution stand-in that holds one application's acceptance file (the module's own declared checks)."""
    from types import SimpleNamespace
    res = SimpleNamespace(module=module, path=f"/x/{module}/tests/sample.acceptance.yaml")
    return SimpleNamespace(resources=SimpleNamespace(all=lambda kind: [res] if kind == doctor.ACCEPTANCE_KIND else []))


def test_the_application_check_is_skipped_only_without_a_secret_and_without_modules():
    """Item 3 (i10): no module named by the server and no DRISHTI_TOKEN_SECRET: the installed application's checks are reported as skipped."""
    installed = _installed_application()
    assert doctor.application_skipped([], {}, installed) == ["sample-app"]
    assert doctor.application_skipped([], {"DRISHTI_TOKEN_SECRET": "s3cret"}, installed) == []      # the secret lets the server name them
    assert doctor.application_skipped(["sample-app"], {}, installed) == []                           # the server named them: nothing skipped
    assert doctor.application_skipped([], {}, _installed_application(module=None)) == []          # no application declares checks


def test_a_kernel_only_pass_says_the_application_check_was_skipped(stand, monkeypatch):
    """Item 3 (i10): an installed application with no DRISHTI_TOKEN_SECRET is said plainly, in the skip line and in the final PASS line."""
    import resolved
    s = stand()
    monkeypatch.setattr(doctor, "loaded_modules", lambda op, srv: [])
    monkeypatch.setattr(doctor, "declared_checks", lambda modules, resolution=None: KERNEL_CHECKS)
    monkeypatch.setattr(resolved, "current", lambda: _installed_application())
    res = doctor.acceptance(f"http://127.0.0.1:{s.cport}", PASSWORD, server=f"http://127.0.0.1:{s.sport}", settings=DEMO, keys={}, env={}, doors=False)
    out = lines(res)
    assert doctor.exit_code(res) == 0, res
    assert out[0].startswith("application check skipped: DRISHTI_TOKEN_SECRET not set"), out
    assert out[-1].startswith("PASS (kernel only; application check skipped)"), out
    assert len(out) == 2, out
    assert not [x for x in s.seen if x[2].startswith("/m/")], "no module's answer is asked"


class _Doors:
    """A stand-in for tools/doors_check.py: the table it would answer."""

    def __init__(self, rows):
        self.rows, self.asked = rows, []

    def role_of(self, env=None):
        return ""

    def run(self, console, server, role, secret, password, user, people=()):
        self.asked.append((console, server, secret, people))
        rows = self.rows
        from types import SimpleNamespace
        return SimpleNamespace(rows=rows, reds=lambda: [r for r in rows if not r["ok"]])


def _door(ok, module="sa_cva_py", kind="viewas", why=""):
    return {"person": "admin", "module": module, "kind": kind, "door": module, "address": "POST /api/home/state viewas " + module, "ok": ok, "why": why}


def test_module_doors_is_a_kernel_step_and_any_red_fails_the_run():
    """The kernel step "module doors": a door that does nothing when pressed fails the acceptance run, named with what to run; all open is one ok line."""
    red = _Doors([_door(True, "market_data"), _door(False, why="HTTP 400: no Home sa_cva_py is offered to you")])
    res = doctor.module_doors("http://c", "http://s", doctor.ACCEPT_USER, PASSWORD, {"DRISHTI_TOKEN_SECRET": "s3cret"}, runner=red)
    assert doctor.exit_code(res) == 1
    assert [r["name"] for r in res if r["level"] == "fail"] == ["door sa_cva_py viewas sa_cva_py"]
    assert "no Home sa_cva_py is offered" in res[0]["detail"] and "drishti.py doors" in res[0]["fix"]
    assert red.asked[0][3] == ("admin", "role", "none"), "with the token secret, the three people are asked"
    green = _Doors([_door(True), _door(True, "market_data", "home")])
    res = doctor.module_doors("http://c", "http://s", doctor.ACCEPT_USER, "another-password", {}, runner=green)
    assert doctor.exit_code(res) == 0 and [r["level"] for r in res] == ["ok", "skip"], res
    assert green.asked[0][3] == ("admin",), "without the secret only the administrator, and the skip says so"
    demo = _Doors([_door(True), _door(True, "market_data", "home")])
    res = doctor.module_doors("http://c", "http://s", doctor.ACCEPT_USER, PASSWORD, {}, runner=demo)
    assert demo.asked[0][3] == ("admin", "role", "none") and demo.asked[0][2] == devsecrets.DEV["DRISHTI_TOKEN_SECRET"], \
        "the development password goes with the development token secret (a demo stack takes them as a pair)"
    many = _Doors([_door(False, f"m{i}") for i in range(doctor.DOORS_SHOWN + 3)])
    res = doctor.module_doors("http://c", "http://s", doctor.ACCEPT_USER, PASSWORD, {"DRISHTI_TOKEN_SECRET": "s3cret"}, runner=many)
    assert len(res) == doctor.DOORS_SHOWN + 1 and "3 more doors are red" in res[-1]["detail"]


class _Platform(http.server.BaseHTTPRequestHandler):
    """A stand-in server's platform reads: Health, the open alerts and a search, as the administrator."""
    answers: dict = {}
    seen: list = []

    def log_message(self, *a):
        pass

    def do_GET(self):
        u = urlparse(self.path)
        _Platform.seen.append((u.path, self.headers.get("X-Drishti-User"), (self.headers.get("Authorization") or "")[:7]))
        key = u.path + ("?" + u.query if u.path == "/api/v1/search" else "")
        body = json.dumps(_Platform.answers.get(key, {"rows": []} if u.path == "/api/v1/search" else {})).encode()
        self.send_response(200 if key in _Platform.answers or u.path == "/api/v1/search" else 404)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)


def test_a_connector_off_in_the_settings_or_not_configured_is_skipped_and_one_that_failed_fails(tmp_path):
    """Every module starts with no network or outside service: a feed off in the settings (or with nothing defined) is a skip, and so is a
    kind only it carries; a connector enabled that failed to start, and a local store that cannot reach its lake, still fail."""
    pack = tmp_path / "pack.yaml"
    pack.write_text("pack: sample_py\nkinds: [sample-capital, sample-prices, sample-quotes]\n"
                    "mnemonics:\n  SMPL: {kind: sample-capital}\n  SMPX: {kind: sample-prices}\n  SMPQ: {kind: sample-quotes}\n"
                    "connectors:\n  sample_py_store: {plugin: delta, kinds: [sample-capital]}\n"
                    "  sample-feed: {plugin: http, enabled: '${SAMPLE_FEED:false}', kinds: [sample-prices]}\n"
                    "  sample-quotes-feed: {plugin: http, kinds: [sample-quotes]}\n  sample-extra: {plugin: http, kinds: [sample-quotes]}\n", encoding="utf-8")
    refs = ["sample_py_store", "sample-feed", "sample-quotes-feed", "sample-extra"]
    health = {"packsNotLoaded": {}, "packs": [{"name": "sample_py", "connectors": refs, "connectorsDown": [],
                                              "connectorsOff": ["sample-feed", "sample-quotes-feed", "sample-extra"], "connectorsNotConfigured": ["sample-extra"]}]}
    listed = {"connectors": [{"name": "sample_py_store", "state": "RUNNING", "enabled": True, "kinds": ["sample-capital"]},
                             {"name": "sample-feed", "state": "DISABLED", "enabled": False, "kinds": ["sample-prices"]},
                             {"name": "sample-quotes-feed", "state": "OFFLINE", "enabled": True, "kinds": ["sample-quotes"]}]}
    good = {"/api/v1/admin/health": health, "/api/v1/admin/connectors": listed, "/api/v1/alerts": [], "/api/v1/search?q=SMPL": {"rows": [{"id": "SMPL-1"}]}}
    s = http.server.ThreadingHTTPServer(("127.0.0.1", free_port()), _Platform)
    threading.Thread(target=s.serve_forever, daemon=True).start()
    run = lambda: {r["name"]: (r["level"], r["detail"]) for r in doctor.platform_checks(   # noqa: E731
        f"http://127.0.0.1:{s.server_port}", "drishti-dev-admin", lambda *a: "drishti.py " + " ".join(a),
        env={"DRISHTI_TOKEN_SECRET": "t" * 40}, module_packs={"sample_py": [pack]})}
    try:
        _Platform.answers = good
        said = run()
        assert said["connector sample-feed"] == ("skip", "of the module sample_py (pack sample_py): off in the settings"), said
        assert said["connector sample-quotes-feed"][0] == "skip" and "offline mode" in said["connector sample-quotes-feed"][1]
        assert said["connector sample-extra"] == ("skip", "of the module sample_py (pack sample_py): not configured"), "nothing defined: a skip"
        assert said["SMPX sample-prices"][0] == "skip" and "sample-feed (off in the settings)" in said["SMPX sample-prices"][1], "only an off feed carries it"
        assert said["SMPQ sample-quotes"][0] == "skip", "every connector of the kind is off or not configured"
        assert said["SMPL sample-capital"] == ("ok", "1 row(s)")
        assert not [n for n, (lvl, _) in said.items() if lvl == "fail"], said
        out: list[str] = []
        doctor.render_acceptance([doctor._a(lvl, n, d) for n, (lvl, d) in said.items()], out.append)
        assert out[-1].startswith("PASS  Drishti acceptance") and "connector sample-feed skipped: of the module sample_py" in out[0], out

        failed = {**listed, "connectors": [{**c, "state": "FAILED", "enabled": True} if c["name"] == "sample-feed" else c for c in listed["connectors"]]}
        _Platform.answers = {**good, "/api/v1/admin/connectors": failed}
        said = run()
        assert said["connector sample-feed"] == ("fail", "of the module sample_py (pack sample_py) is not running"), "enabled and failed: a failure"
        assert said["SMPX sample-prices"][0] == "warn", "its kind is asked, and has no record: a warning"
        never = {**listed, "connectors": [{**c, "state": "NOT_LOADED", "enabled": True} if c["name"] == "sample-feed" else c for c in listed["connectors"]]}
        _Platform.answers = {**good, "/api/v1/admin/connectors": never}
        assert run()["connector sample-feed"][0] == "fail", "enabled and never started: a failure"

        down = {**health, "packs": [{**health["packs"][0], "connectorsDown": ["sample_py_store"]}]}
        store = {**listed, "connectors": [{**c, "state": "FAILED"} if c["name"] == "sample_py_store" else c for c in listed["connectors"]]}
        _Platform.answers = {**good, "/api/v1/admin/health": down, "/api/v1/admin/connectors": store, "/api/v1/search?q=SMPL": {"rows": []}}
        said = run()
        assert said["connector sample_py_store"][0] == "fail" and said["SMPL sample-capital"][0] == "warn", "a local store that fails, fails"

        idle = {**listed, "connectors": [{**c, "state": "IDLE", "enabled": True} if c["name"] == "sample_py_store" else c for c in listed["connectors"]]}
        _Platform.answers = {**good, "/api/v1/admin/health": {**health, "packs": [{**health["packs"][0], "connectorsOff": [*health["packs"][0]["connectorsOff"], "sample_py_store"]}]},
                             "/api/v1/admin/connectors": idle, "/api/v1/search?q=SMPL": {"rows": []}}
        said = run()
        assert said["connector sample_py_store"][0] == "fail", "a store left without its root, lake or format is IDLE: never skipped"
        assert said["SMPL sample-capital"][0] == "warn", "the kind a store carries is asked"

        lake_off = {"connectors": [{**c, "state": "DISABLED", "enabled": False} for c in listed["connectors"]]}   # DRISHTI_LAKE_ENABLED=false: every store off
        _Platform.answers = {**good, "/api/v1/admin/health": {**health, "packs": [{**health["packs"][0], "connectorsOff": refs}]},
                             "/api/v1/admin/connectors": lake_off, "/api/v1/search?q=SMPL": {"rows": []}}
        res = doctor.platform_checks(f"http://127.0.0.1:{s.server_port}", "drishti-dev-admin", lambda *a: "drishti.py " + " ".join(a),
                                     env={"DRISHTI_TOKEN_SECRET": "t" * 40}, module_packs={"sample_py": [pack]})
        said = {r["name"]: (r["level"], r["detail"]) for r in res}
        assert said["connector sample_py_store"][0] == "fail" and said["SMPL sample-capital"][0] == "warn", "a store off in the settings is no PASS"
        assert said["connector sample-feed"][0] == "skip" and said["SMPX sample-prices"][0] == "skip", "a feed off in the settings still is a skip"
        out = []
        doctor.render_acceptance(res, out.append)
        assert not [x for x in out if x.startswith("PASS")], out

        _Platform.answers = {k: v for k, v in good.items() if k != "/api/v1/admin/connectors"}
        said = run()
        assert said["connector sample-feed"][0] == "fail" and "could not be read" in said["connector sample-feed"][1], "state unknown: a failure"
        assert said["connector sample-extra"][0] == "skip", "nothing defined is known from Health itself"
    finally:
        s.shutdown()
        s.server_close()


def test_a_store_is_known_by_its_plugin():
    doc = {"connectors": {"s": {"plugin": "delta"}, "f": {"plugin": "rest"}, "d": {"plugin": "duckdb"}}}
    assert doctor.is_store("s", doc, {}) and doctor.is_store("d", doc, {}) and not doctor.is_store("f", doc, {})
    assert doctor.is_store("x", doc, {"x": {"plugin": "iceberg"}}), "the server's list names the plugin of a connector the pack does not"
    assert not doctor.is_store("y", doc, {})


def test_off_reason_reads_the_state_and_the_switch():
    assert doctor.off_reason("a", {"state": "DISABLED"}, []) == "off in the settings"
    assert doctor.off_reason("a", {"state": "NOT_LOADED", "enabled": False}, []) == "off in the settings"
    assert doctor.off_reason("a", {"state": "IDLE"}, []) == "not configured"
    assert doctor.off_reason("a", None, ["a"]) == "not configured"
    for st in ({"state": "FAILED", "enabled": True}, {"state": "NOT_LOADED", "enabled": True}, {"state": "NOT_APPROVED"}, None):
        assert doctor.off_reason("a", st, []) == "", st


def test_the_platform_checks_fail_on_a_pack_a_connector_or_an_alert_and_warn_on_a_kind_with_no_record(tmp_path):
    pack = tmp_path / "pack.yaml"
    pack.write_text("pack: sample_py\nkinds: [sample-capital, sample-exposures]\nmnemonics:\n  SMPL: {kind: sample-capital}\n  SMPEX: {kind: sample-exposures}\n", encoding="utf-8")
    good = {"/api/v1/admin/health": {"packsNotLoaded": {}, "packs": [{"name": "sample_py", "connectors": ["sample_py_store"], "connectorsDown": [], "connectorsOff": []}]},
            "/api/v1/alerts": [], "/api/v1/search?q=SMPL": {"rows": [{"id": "SMPL-1"}]}, "/api/v1/search?q=SMPEX": {"rows": [{"id": "EXP-1"}]}}
    s = http.server.ThreadingHTTPServer(("127.0.0.1", free_port()), _Platform)
    threading.Thread(target=s.serve_forever, daemon=True).start()
    run = lambda: doctor.platform_checks(f"http://127.0.0.1:{s.server_port}", "drishti-dev-admin", lambda *a: "drishti.py " + " ".join(a),   # noqa: E731
                                         env={"DRISHTI_TOKEN_SECRET": "t" * 40}, module_packs={"sample_py": [pack]})
    try:
        _Platform.answers = good
        res = run()
        assert [r["level"] for r in res] == ["ok", "ok"] and {r["name"] for r in res} == {"SMPL sample-capital", "SMPEX sample-exposures"}
        assert ("/api/v1/admin/health", "drishti-dev-admin", "Bearer ") in _Platform.seen, "asked as the administrator, with a token"
        bad = {**good, "/api/v1/search?q=SMPEX": {"rows": []},
               "/api/v1/admin/health": {"packsNotLoaded": {"other": "field COUNTERPARTY_ID is defined by both pack 'a' and pack 'b'"},
                                        "packs": [{"name": "sample_py", "connectors": ["sample_py_store"], "connectorsDown": [], "connectorsOff": ["sample_py_store"]}]},
               "/api/v1/alerts": [{"rule": "source-down", "severity": "critical", "subject": "sample_py_store"}, {"rule": "source-down", "severity": "critical", "subject": "elsewhere"}]}
        _Platform.answers = bad
        res = run()
        failed = {r["name"]: r["detail"] for r in res if r["level"] == "fail"}
        assert set(failed) == {"pack other", "connector sample_py_store", "alert source-down sample_py_store"}, failed
        assert [r["name"] for r in res if r["level"] == "warn"] == ["SMPEX sample-exposures"], "a kind with no record: a warning"
        assert "did not load" in failed["pack other"] and "not running" in failed["connector sample_py_store"]
        _Platform.answers = {**good, "/api/v1/search?q=SMPL": {"rows": [], "noData": {"latestDate": "2026-12-04", "businessDate": "2026-12-18"}},
                             "/api/v1/search?q=SMPL&asOf=2026-12-04": {"rows": [{"id": "SMPL-1"}]}}
        said = {r["name"]: (r["level"], r["detail"]) for r in run()}
        assert said["SMPL sample-capital"] == ("ok", "1 row(s) on its latest day 2026-12-04"), "data of an earlier day is asked on that day"
        _Platform.answers = {**good, "/api/v1/admin/health": {"packsNotLoaded": {"sample_py": "refused"}, "packs": []}}
        failed = [r for r in run() if r["level"] == "fail" and r["name"].startswith("pack ")]
        assert [(r["name"], r["detail"]) for r in failed] == [("pack sample_py", "did not load: refused")], "said once, as the server says it"
    finally:
        s.shutdown()
        s.server_close()


def _platform_server():
    s = http.server.ThreadingHTTPServer(("127.0.0.1", free_port()), _Platform)
    threading.Thread(target=s.serve_forever, daemon=True).start()
    return s


def test_a_computed_kind_is_skipped_a_stored_kind_not_searched_is_asked_of_data_and_a_down_or_degraded_store_fails(tmp_path):
    """The kind loop: no connector carries it (the server's list) -> computed on demand, skipped; its store indexes it for search
    (layout.<kind>.search) -> a search, as before; stored but not indexed -> DATA (GET /api/v1/data/<kind>, then its count) must hold a
    record. A store Health lists down fails in every branch, saying its state and health text (RUNNING but DEGRADED included)."""
    pack = tmp_path / "pack.yaml"
    pack.write_text("pack: sample_py\nkinds: [sample-capital, sample-vectors, sample-result]\n"
                    "mnemonics:\n  SMPL: {kind: sample-capital}\n  SMPV: {kind: sample-vectors}\n  SMPR: {kind: sample-result}\n"
                    "connectors:\n  sample_py_store: {plugin: delta, kinds: [sample-capital, sample-vectors]}\n", encoding="utf-8")
    health = {"packsNotLoaded": {}, "packs": [{"name": "sample_py", "connectors": ["sample_py_store"], "connectorsDown": [], "connectorsOff": []}]}
    store = {"name": "sample_py_store", "plugin": "delta", "state": "RUNNING", "enabled": True, "health": "UP", "kinds": ["sample-capital", "sample-vectors"]}
    good = {"/api/v1/admin/health": health, "/api/v1/admin/connectors": {"connectors": [store]}, "/api/v1/alerts": [],
            "/api/v1/admin/connectors/sample_py_store": {"name": "sample_py_store", "settings": {"lake": "demo", "layout.sample-capital.search": "true"}},
            "/api/v1/data": {"datasets": [{"kind": "sample-capital", "connector": "sample_py_store"}, {"kind": "sample-vectors", "connector": "sample_py_store"}]},
            "/api/v1/data/sample-vectors": {"kind": "sample-vectors", "dated": True, "dates": ["2026-12-03", "2026-12-04"], "columns": [{"name": "ID"}]},
            "/api/v1/data/sample-vectors/count": {"rows": 3, "total": 3, "complete": True},
            "/api/v1/search?q=SMPL": {"rows": [{"id": "SMPL-1"}]}}
    s = _platform_server()
    run = lambda: {r["name"]: (r["level"], r["detail"]) for r in doctor.platform_checks(   # noqa: E731
        f"http://127.0.0.1:{s.server_port}", "drishti-dev-admin", lambda *a: "drishti.py " + " ".join(a),
        env={"DRISHTI_TOKEN_SECRET": "t" * 40}, module_packs={"sample_py": [pack]})}
    try:
        _Platform.answers, _Platform.seen = good, []
        said = run()
        assert said["SMPR sample-result"][0] == "skip" and said["SMPR sample-result"][1].startswith("computed on demand: no stored record"), said
        assert said["SMPV sample-vectors"] == ("ok", "3 record(s) on 2026-12-04 (DATA)"), said
        assert said["SMPL sample-capital"] == ("ok", "1 row(s)"), "a search kind is asked by its search, as before"
        asked = [p for p, _, _ in _Platform.seen]
        assert "/api/v1/data/sample-capital" not in asked and "/api/v1/search" in asked
        assert not [n for n, (lvl, _) in said.items() if lvl == "fail"], said

        _Platform.answers = {**good, "/api/v1/data/sample-vectors/count": {"rows": 3, "total": 3, "complete": False}}
        assert run()["SMPV sample-vectors"] == ("ok", "3+ record(s) on 2026-12-04 (DATA)"), "the count budget ran out: at least that many"
        _Platform.answers = {**good, "/api/v1/admin/connectors": {"connectors": [{**store, "kinds": ["sample-capital"]}]},
                             "/api/v1/data": {"datasets": [{"kind": "sample-capital", "connector": "sample_py_store"}]}}
        said = run()
        assert said["SMPV sample-vectors"][0] == "warn" and "not among the server's connectors" in said["SMPV sample-vectors"][1], \
            "a carrier the pack declares that the server does not list is a warning, never a computed skip"
        _Platform.answers = {**good, "/api/v1/data/sample-vectors/count": {"rows": 0, "total": 0, "complete": True}}
        assert run()["SMPV sample-vectors"][0] == "warn", "a stored kind with no record is a warning"
        _Platform.answers = {k: v for k, v in good.items() if k != "/api/v1/data/sample-vectors"}
        assert run()["SMPV sample-vectors"][0] == "warn", "DATA does not list it (DRS-1002): a warning"

        down = {**health, "packs": [{**health["packs"][0], "connectorsDown": ["sample_py_store"]}]}
        dead = {**store, "state": "FAILED", "health": "DOWN: cannot reach the lake demo"}
        _Platform.answers = {**good, "/api/v1/admin/health": down, "/api/v1/admin/connectors": {"connectors": [dead]},
                             "/api/v1/data/sample-vectors/count": {"total": 0}, "/api/v1/search?q=SMPL": {"rows": []}}
        said = run()
        assert said["connector sample_py_store"] == ("fail", "of the module sample_py (pack sample_py) is not running (FAILED, health DOWN: cannot reach the lake demo)"), said
        assert said["SMPL sample-capital"][0] == "warn" and said["SMPV sample-vectors"][0] == "warn", "its kinds are warnings; the store fails"

        sick = {**store, "health": "DEGRADED: 2 tables unreadable"}
        _Platform.answers = {**good, "/api/v1/admin/health": down, "/api/v1/admin/connectors": {"connectors": [sick]}}
        said = run()
        assert said["connector sample_py_store"] == ("fail", "of the module sample_py (pack sample_py) is RUNNING, health DEGRADED: 2 tables unreadable"), said
    finally:
        s.shutdown()
        s.server_close()


def test_the_search_index_rule_is_the_servers():
    assert doctor.indexed("a", {"layout.a.search": "TRUE"}) and not doctor.indexed("a", {"layout.a.search": "false"})
    assert not doctor.indexed("b", {"layout.a.search": "true"}), "a layout that names some kind decides: b is left out"
    assert doctor.indexed("b", {"layout.b.type-ahead": "NAME"})
    assert doctor.indexed("b", {}) is None, "a layout that decides nothing leaves it to the server's own list: undecided"
    assert doctor.indexed("bulk", {"layout.bulk.search": "true"}) is True, "search: true indexes any kind"
    assert doctor.indexed("b", {"layout.b.type-ahead": " , "}) is None, "a blank type-ahead does not decide"
    assert not doctor.searched("b", ["s"], {"s": {"plugin": "lake"}}, lambda c: {}), "an undecided kind of a lake store is asked of DATA"
    assert not doctor.indexed("b", {"layout.b.type-ahead": " ", "layout.a.search": "true"}), "a blank type-ahead with a layout elsewhere: left out"


def test_searched_falls_back_to_a_search_when_the_server_cannot_say():
    off = {"layout.k.search": "false"}
    states = {"s": {"plugin": "delta"}, "h": {"plugin": "http"}}
    assert not doctor.searched("k", ["s"], states, lambda c: off), "a lake store whose layout leaves the kind out: DATA"
    assert doctor.searched("k", ["s"], states, lambda c: None), "settings unreadable: a search"
    assert doctor.searched("k", ["s"], {}, lambda c: off), "the connector list unreadable (no plugin known): a search"
    assert doctor.searched("k", ["s", "h"], states, lambda c: off), "a carrier that is not a lake store: a search"
    assert doctor.searched("k", [], states, lambda c: off)


def test_a_store_off_as_shipped_is_skipped_and_a_store_on_as_shipped_but_off_still_fails(tmp_path):
    """A store whose pack ships it off (its ``enabled`` a setting that defaults to false, such as a live lookup's cache behind the site's terms
    acknowledgement) is skipped while it is off in the settings: a default install has it off by design. A store the pack ships on (no
    ``enabled``, or one defaulting to true) that is off in the settings (DRISHTI_LAKE_ENABLED=false) still fails: the module has no data."""
    pack = tmp_path / "pack.yaml"
    pack.write_text("pack: news-and-markets\nkinds: [news, lookup-news]\nmnemonics:\n  NEWS: {kind: news}\n"
                    "connectors:\n  news-store: {plugin: lake, enabled: '${SAMPLE_NEWS_STORE:true}', kinds: [news]}\n"
                    "  news-lookup-cache: {plugin: lake, enabled: '${SAMPLE_LOOKUP_ENABLED:false}', kinds: [lookup-news]}\n", encoding="utf-8")
    refs = ["news-store", "news-lookup-cache"]
    health = {"packsNotLoaded": {}, "packs": [{"name": "news-and-markets", "connectors": refs, "connectorsDown": [], "connectorsOff": ["news-lookup-cache"]}]}
    store = {"name": "news-store", "plugin": "lake", "state": "RUNNING", "enabled": True, "health": "UP", "kinds": ["news"]}
    cache = {"name": "news-lookup-cache", "plugin": "lake", "state": "DISABLED", "enabled": False, "kinds": ["lookup-news"]}
    good = {"/api/v1/admin/health": health, "/api/v1/admin/connectors": {"connectors": [store, cache]}, "/api/v1/alerts": [],
            "/api/v1/search?q=NEWS": {"rows": [{"id": "NEWS-1"}]}}
    s = _platform_server()
    run = lambda: {r["name"]: (r["level"], r["detail"]) for r in doctor.platform_checks(   # noqa: E731
        f"http://127.0.0.1:{s.server_port}", "drishti-dev-admin", lambda *a: "drishti.py " + " ".join(a),
        env={"DRISHTI_TOKEN_SECRET": "t" * 40}, module_packs={"news_and_events": [pack]})}
    try:
        _Platform.answers = good
        said = run()
        assert said["connector news-lookup-cache"] == ("skip", "of the module news_and_events (pack news-and-markets): off as shipped "
                                                       "(SAMPLE_LOOKUP_ENABLED turns it on)"), said
        assert not [n for n, (lvl, _) in said.items() if lvl == "fail"], said

        _Platform.answers = {**good, "/api/v1/admin/connectors": {"connectors": [store, {**cache, "state": "NOT_LOADED"}]}}
        assert run()["connector news-lookup-cache"][0] == "skip", "not loaded, its enabled false: off as shipped"
        _Platform.answers = {**good, "/api/v1/admin/connectors": {"connectors": [store, {**cache, "state": "FAILED", "enabled": True}]}}
        assert run()["connector news-lookup-cache"][0] == "fail", "turned on and failed: a failure"
        _Platform.answers = {**good, "/api/v1/admin/connectors": {"connectors": [store, {**cache, "state": "IDLE", "enabled": True}]}}
        assert run()["connector news-lookup-cache"][0] == "fail", "turned on, left without its lake: a failure"

        lake_off = {"connectors": [{**store, "state": "DISABLED", "enabled": False}, cache]}      # DRISHTI_LAKE_ENABLED=false
        _Platform.answers = {**good, "/api/v1/admin/health": {**health, "packs": [{**health["packs"][0], "connectorsOff": refs}]},
                             "/api/v1/admin/connectors": lake_off}
        said = run()
        assert said["connector news-store"][0] == "fail", "a store the pack ships on, off in the settings: still a failure"
        assert said["connector news-lookup-cache"][0] == "skip", said
    finally:
        s.shutdown()


def test_a_store_only_lake_feeds_fill_is_skipped_when_they_are_off_and_never_ran(tmp_path):
    """A store DOWN is skipped only when every kind it carries is a dataset of a lake feed on the store's lake, every such feed is off in the
    server's resolved feed list (GET /api/v1/admin/feeds ``enabled``) and none ever loaded. Never filled is read from the feed list's own
    ledger fields (``lastSuccess`` and ``rows`` null), so the store's health text ("no such folder") is not needed as the fallback."""
    pack = tmp_path / "pack.yaml"
    pack.write_text("pack: central-banks\nkinds: [central-bank, rate-series]\nmnemonics:\n  CB: {kind: central-bank}\n  RATE: {kind: rate-series}\n"
                    "connectors:\n  centralbank-store: {plugin: lake, kinds: [central-bank, rate-series], settings: {lake: worldlake}}\n", encoding="utf-8")
    health = {"packsNotLoaded": {}, "packs": [{"name": "central-banks", "connectors": ["centralbank-store"], "connectorsDown": ["centralbank-store"], "connectorsOff": []}]}
    store = {"name": "centralbank-store", "plugin": "lake", "state": "FAILED", "enabled": True, "kinds": ["central-bank", "rate-series"],
             "health": "DOWN: cannot reach worldlake: central-bank: no such folder. Check config/lakes/worldlake"}
    feed = {"feed": "central-banks", "lake": "worldlake", "enabled": False, "datasets": ["central-bank", "rate-series"], "running": False,
            "lastSuccess": None, "rows": None}
    other = {"feed": "world-economy", "lake": "worldlake", "enabled": True, "datasets": ["economy"], "lastSuccess": "2026-12-01T18:00:00Z", "rows": 9}
    good = {"/api/v1/admin/health": health, "/api/v1/admin/connectors": {"connectors": [store]}, "/api/v1/alerts": [],
            "/api/v1/admin/connectors/centralbank-store": {"settings": {"lake": "worldlake"}},
            "/api/v1/admin/feeds": {"feeds": [feed, other], "runs": []}}
    s = _platform_server()
    run = lambda: {r["name"]: (r["level"], r["detail"]) for r in doctor.platform_checks(   # noqa: E731
        f"http://127.0.0.1:{s.server_port}", "drishti-dev-admin", lambda *a: "drishti.py " + " ".join(a),
        env={"DRISHTI_TOKEN_SECRET": "t" * 40}, module_packs={"economy": [pack]})}
    try:
        _Platform.answers = good
        said = run()
        assert said["connector centralbank-store"] == ("skip", "of the module economy (pack central-banks): its lake worldlake is filled only by the "
                                                       "feed(s) central-banks, off in the settings: no data expected"), said
        assert said["CB central-bank"][0] == "skip" and said["RATE rate-series"][0] == "skip" and "no record asked" in said["CB central-bank"][1]
        assert not [n for n, (lvl, _) in said.items() if lvl == "fail"], said

        _Platform.answers = {**good, "/api/v1/admin/feeds": {"feeds": [{**feed, "enabled": True}, other]}}
        assert run()["connector centralbank-store"][0] == "fail", "a feed that is on: the store must run"
        _Platform.answers = {**good, "/api/v1/admin/connectors": {"connectors": [{**store, "kinds": [*store["kinds"], "stress-result"]}]}}
        assert run()["connector centralbank-store"][0] == "fail", "a kind no feed fills (a risk-store kind): committed data, a failure"
        _Platform.answers = {**good, "/api/v1/admin/feeds": {"feeds": [{**feed, "lastSuccess": "2026-12-02T18:15:00Z", "rows": 120}, other]}}
        assert run()["connector centralbank-store"][0] == "fail", "the lake was once filled: data now unreachable is a failure"
        _Platform.answers = {**good, "/api/v1/admin/feeds": {"feeds": [{**feed, "lake": "otherlake"}, other]}}
        assert run()["connector centralbank-store"][0] == "fail", "a feed of another lake does not fill this store"
        _Platform.answers = {k: v for k, v in good.items() if k != "/api/v1/admin/feeds"}
        said = run()
        assert said["connector centralbank-store"][0] == "fail" and said["CB central-bank"][0] == "warn", "the feed list unreadable: never a skip"
        _Platform.answers = {k: v for k, v in good.items() if k != "/api/v1/admin/connectors/centralbank-store"}
        assert run()["connector centralbank-store"][0] == "fail", "the store's settings unreadable: never a skip"
        _Platform.answers = {**good, "/api/v1/admin/feeds": {"feeds": [{**feed, "running": True}, other]}}
        assert run()["connector centralbank-store"][0] == "fail", "a feed running now: never a skip"
        _Platform.answers = {**good, "/api/v1/admin/feeds": {"feeds": [{**feed, "lastRun": "2026-12-02T18:15:00Z", "lastStatus": "partial"}, other]}}
        assert run()["connector centralbank-store"][0] == "fail", "a partial run leaves rows with no success: a failure"
        sick = {**store, "state": "RUNNING", "health": "DEGRADED: central-bank: no such folder"}
        _Platform.answers = {**good, "/api/v1/admin/connectors": {"connectors": [sick]}}
        said = run()
        assert said["connector centralbank-store"] == ("fail", "of the module economy (pack central-banks) is RUNNING, health DEGRADED: central-bank: no such folder"), \
            "a RUNNING store (DEGRADED) is never skipped"

        # the lake proven empty only by the server: the health line ("no such folder") or no table of the lake in GET /api/v1/admin/lakes/tables
        other_down = {**store, "health": "DOWN: the lake format is refused"}
        demo = {"tables": [{"lake": "worldlake", "name": "central-bank", "rows": 31}, {"lake": "demo", "name": "x", "error": "no table at /d/x"}]}
        _Platform.answers = {**good, "/api/v1/admin/connectors": {"connectors": [other_down]}, "/api/v1/admin/lakes/tables": demo}
        assert run()["connector centralbank-store"][0] == "fail", "filled by `lake demo` (no ledger entry), feeds off, the store FAILED otherwise: a failure"
        empty = {"tables": [{"lake": "worldlake", "name": "central-bank", "error": "no delta table at /w/central-bank"}, {"lake": "demo", "name": "x", "rows": 5}]}
        _Platform.answers = {**good, "/api/v1/admin/connectors": {"connectors": [other_down]}, "/api/v1/admin/lakes/tables": empty}
        assert run()["connector centralbank-store"][0] == "skip", "no table of the lake exists: proven empty"
        _Platform.answers = {**good, "/api/v1/admin/connectors": {"connectors": [other_down]}}
        assert run()["connector centralbank-store"][0] == "fail", "no health proof and the tables unreadable: never a skip"
    finally:
        s.shutdown()
        s.server_close()


def test_a_lake_the_table_list_does_not_name_is_not_proven_empty():
    """No row of the lake in the table list proves nothing: only the store's missing folder or every row of the lake saying no table."""
    tables = [{"lake": "otherlake", "error": "no delta table at /x"}]
    assert doctor.lake_empty("worldlake", {"health": "DOWN"}, tables) is False
    assert doctor.lake_empty("worldlake", {"health": "DOWN"}, tables + [{"lake": "worldlake", "error": "no delta table at /y"}]) is True
    assert doctor.lake_empty("worldlake", {"health": "DOWN: no such folder"}, []) is True


def test_a_kind_warning_with_a_store_down_still_fails_and_says_both():
    """A kind with no record is a warning; a store down is a failure: exit 1, the WARN line and the FAIL line both said, no PASS."""
    res = [doctor._a("ok", "server", "http://h:1 is UP"), doctor._a("warn", "SMPL sample-capital", "no record of the module sample_py's kind sample-capital"),
           doctor._a("fail", "connector sample_py_store", "of the module sample_py (pack sample_py) is not running", "drishti.py status")]
    out: list[str] = []
    doctor.render_acceptance(res, out.append)
    assert doctor.exit_code(res) == 1
    assert "[WARN] SMPL sample-capital: no record of the module sample_py's kind sample-capital" in out, out
    assert any("connector sample_py_store" in x and "FAIL" in x for x in out), out
    assert not [x for x in out if x.startswith("PASS")], out


def test_a_warning_only_run_passes_with_the_warn_lines_and_the_count():
    """Warnings alone: exit 0, one ``[WARN]`` line each before the PASS line, whose head counts them; --json carries the level."""
    res = [doctor._a("ok", "server", "http://h:1 is UP"), doctor._a("ok", "console", "http://h:2 answers"),
           doctor._a("ok", "sign-in", "drishti-dev-admin signed in to the console"),
           doctor._a("warn", "SMPL sample-capital", "no record (search)"), doctor._a("warn", "SMPV sample-vectors", "no record (DATA)")]
    out: list[str] = []
    doctor.render_acceptance(res, out.append)
    assert doctor.exit_code(res) == 0
    assert out[:2] == ["[WARN] SMPL sample-capital: no record (search)", "[WARN] SMPV sample-vectors: no record (DATA)"], out
    assert out[-1].startswith("PASS (2 kind check(s) to review)  Drishti acceptance"), out
    assert [r["level"] for r in json.loads(json.dumps({"checks": res}))["checks"]].count("warn") == 2


def test_a_stores_own_tables_decide_whether_its_part_of_a_shared_lake_is_empty():
    """Another module's tables filled in the same lake (a Python module loading capitalmarket) say nothing of an off store's own table."""
    state = {"state": "FAILED", "health": "DOWN"}
    tables = [{"lake": "capitalmarket", "name": "us-equities.price-history", "error": "no delta table at /c/us-equities/price-history"},
              {"lake": "capitalmarket", "name": "energy.power-price", "rows": 4000}]
    assert doctor.lake_empty("capitalmarket", state, tables, "us-equities.price-history")
    assert doctor.lake_empty("capitalmarket", state, tables, ["us-equities.price-history"])
    assert not doctor.lake_empty("capitalmarket", state, tables), "no own tables named: the whole lake, as before"
    assert not doctor.lake_empty("capitalmarket", state, tables, "us-equities.price-history,us-equities.quotes"), \
        "every named own table must have its row: one the server does not list proves nothing"
    assert not doctor.lake_empty("capitalmarket", state, tables, "price-history"), "a name not in the lake file's form proves nothing"
    filled = [{**tables[0], "error": None, "rows": 9}] + tables[1:]
    assert not doctor.lake_empty("capitalmarket", state, filled, "us-equities.price-history"), "its own table has rows: not empty"


def test_a_store_off_in_the_settings_is_judged_by_the_kinds_its_packs_use():
    """The server lists a DISABLED pack store with no kinds of its own (kinds: []) and names them in usedBy: the feed-only rule reads those,
    as the clean-room install's answers show (us-equities-price-store after the Python modules were installed)."""
    state = {"name": "us-equities-price-store", "plugin": "lake", "kinds": [], "enabled": False, "state": "DISABLED", "health": None,
             "usedBy": [{"pack": "us-equities", "kinds": ["price-history"]}]}
    settings = {"may-be-empty": "true", "lake": "capitalmarket", "lake-tables": "us-equities.price-history", "mode.price-history": "effective"}
    feeds = [{"feed": "yahoo-prices", "lake": "capitalmarket", "enabled": False, "datasets": ["price-history"], "lastRun": None, "lastSuccess": None,
              "rows": None, "running": False}]
    tables = [{"lake": "capitalmarket", "name": "us-equities.price-history", "kind": "price-history",
               "error": "no table at /h/data/delta/capitalmarket/us-equities/price-history"}]
    why = doctor.feed_only_off("us-equities-price-store", state, settings, feeds, tables)
    assert "filled only by the feed(s) yahoo-prices" in why, why
    assert doctor.feed_only_off("us-equities-price-store", {**state, "usedBy": []}, settings, feeds, tables) == "", "no kind known: a failure"
    waiting = {**state, "enabled": True, "state": "NOT_LOADED"}
    assert doctor.feed_only_off("us-equities-price-store", waiting, settings, feeds, tables) == "", "not off: the packs' use is no stand-in"
