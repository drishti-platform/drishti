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

"""What ``drishti.py start``, ``stop`` and ``status`` share: the env-file, this machine's real address, pid files, health, starting a
process in the background and stopping one by its pid file. Standard library only; Linux, macOS and Windows alike.

Processes are tracked by pid files under the data folder (``<data>/run/server[-<node>].pid``, ``<data>/run/console[-<name>].pid``, mode
600): the first line the process id, then ``key=value`` lines (port, url, health, data, distribution, stop). A process is stopped ONLY
through its pid file and only when the process with that id is still OURS: its full command line (``/proc/<pid>/cmdline`` or ``ps``; on
Windows ``Get-CimInstance Win32_Process`` through PowerShell, else ``wmic``) holds the mark (``-Ddrishti.data.dir=`` for a server, with
the pid file's data folder; ``run_drishti_web.py`` for a console), so a reused process id never stops another JVM; never by name or pattern.

The stop is the same on every operating system: the process is asked over HTTP, ``POST http://127.0.0.1:<port>/launcher/stop`` with the
key the launcher made at start (``DRISHTI_STOP_KEY``, kept in the pid file as ``stop=``), and shuts down gracefully by itself; after the
timeout it is forced (SIGKILL; Windows ``taskkill /F /PID``). On POSIX a process the key does not reach (started before the key existed) is
sent SIGTERM; on Windows, where a background process has no console and no window (``CREATE_NEW_PROCESS_GROUP``, ``CREATE_NO_WINDOW``)
and ``taskkill`` without ``/F`` cannot reach it, such a process is forced at once."""
from __future__ import annotations

import os
import secrets
import signal
import socket
import subprocess
import sys
import time
import urllib.request
from pathlib import Path

TOOLS = Path(__file__).resolve().parents[1]
ROOT = TOOLS.parent
if str(TOOLS) not in sys.path:
    sys.path.insert(0, str(TOOLS))
import hostaddr  # noqa: E402

DEFAULT_SERVER_PORT = 18480
DEFAULT_CONSOLE_PORT = 17480
#: the settings of the launch commands, in descending priority (the one rule, docs/admin/CONFIGURATION.md "Precedence"): the command line, the
#: environment variable, the settings file's key, the default; :func:`pick` is the one place that applies it
SOURCE_ORDER = "command line > environment > settings file > default"
SERVER_MARK = "-Ddrishti.data.dir="          # every server the launcher starts names its data folder on its command line
CONSOLE_MARK = "run_drishti_web.py"
#: the launcher's stop (docs/DEPLOYMENT_AND_QA_GUIDE.md section 7.1): the key's variable, the pid file's field, the path and the header
STOP_ENV = "DRISHTI_STOP_KEY"
STOP_FIELD = "stop"
STOP_PATH = "/launcher/stop"
STOP_HEADER = "X-Drishti-Stop-Key"
#: Windows process creation flags (subprocess has them only on Windows)
CREATE_NEW_PROCESS_GROUP = 0x00000200
CREATE_NO_WINDOW = 0x08000000


def pick(cli, env_name: str, file_key: str, default, env: dict, keys: dict) -> tuple:
    """(value, source) of a launch setting: the command line (``cli``), else the environment variable ``env_name``, else the settings
    file's ``file_key``, else ``default``; blank is not given. ``source`` names the winner for an error ("the command line", "DRISHTI_PORT",
    "server.port in the settings file", "the default"). ``env_name`` or ``file_key`` None: that layer does not exist for the setting."""
    for value, source in ((cli, "the command line"), ((env.get(env_name) if env_name else None), env_name),
                          ((keys.get(file_key) if file_key else None), f"{file_key} in the settings file")):
        if value is not None and str(value).strip() != "":
            return (value if not isinstance(value, str) else value.strip()), source
    return default, "the default"


def pick_port(cli, env_name: str, file_key: str, default: int, env: dict, keys: dict, what: str) -> int:
    """:func:`pick` as a port 1-65535; a wrong value stops (exit 2) naming where it came from."""
    value, source = pick(cli, env_name, file_key, default, env, keys)
    try:
        port = int(str(value).strip())
    except ValueError:
        port = 0
    if not 0 < port < 65536:
        raise LaunchError(f"{what}: {value!r} (from {source}) is not a port number (1-65535)", 2)
    return port


class LaunchError(Exception):
    """A failure said in one line; ``code``: 1 failed, 2 a wrong option, 3 already running or the port in use."""

    def __init__(self, message: str, code: int = 1):
        super().__init__(message)
        self.code = code


def say(text: str) -> None:
    print(text, flush=True)


def warn(text: str) -> None:
    print(f"warning: {text}", file=sys.stderr, flush=True)


def windows() -> bool:
    return os.name == "nt"


# ---- the env-file -----------------------------------------------------------------------------------------------------------------------
def read_env_file(path) -> dict:
    """KEY=VALUE lines (blank lines, # comments and a leading ``export `` allowed; one pair of quotes around the value removed). Lines that
    are not a variable assignment are skipped with a warning. The values are never printed."""
    p = Path(path)
    if not p.is_file():
        raise LaunchError(f"no env-file {p}", 2)
    out = {}
    for raw in p.read_text(encoding="utf-8").splitlines():
        line = raw.rstrip("\r").strip()
        if not line or line.startswith("#"):
            continue
        if line.startswith("export "):
            line = line[len("export "):]
        if "=" not in line:
            warn(f"{p}: a line without KEY=VALUE was skipped")
            continue
        key, value = line.split("=", 1)
        key = key.strip()
        if not key or key[0].isdigit() or not all(c.isalnum() or c == "_" for c in key):
            warn(f"{p}: '{key}' is not a variable name; skipped")
            continue
        value = value.strip()
        if len(value) >= 2 and value[0] == value[-1] and value[0] in "\"'":
            value = value[1:-1]
        out[key] = value
    return out


def load_env_file(path, env: dict, quiet: bool = False) -> None:
    """Puts an env-file's settings into ``env`` (the environment of the process to start)."""
    values = read_env_file(path)
    env.update(values)
    if not quiet:
        say(f"env-file {path}: {len(values)} setting(s) read (values not shown)")


# ---- addresses, ports, health ------------------------------------------------------------------------------------------------------------
def lan_ip() -> str:
    """This machine's primary IPv4 address (tools/hostaddr.py), never a loopback or wildcard one; "" when it has none."""
    ip = hostaddr.primary_ipv4() or ""
    return "" if hostaddr.loopback_or_wildcard(ip) else ip


def loopback_or_wildcard(host: str) -> bool:
    return not host or hostaddr.loopback_or_wildcard(host) or host.startswith("169.254.")


def advertise_host(given: str = "") -> str:
    """``given`` (--advertise) or this machine's real address; a loopback or wildcard one is refused."""
    if given:
        if loopback_or_wildcard(given):
            raise LaunchError(f"--advertise {given} is a loopback or wildcard address: members advertise an address other machines can call"
                              + (f" ({lan_ip()})" if lan_ip() else ""), 2)
        return given
    ip = lan_ip()
    if not ip:
        raise LaunchError("this machine has no address but loopback: give the one to advertise with --advertise <ip>")
    return ip


def http_ok(url: str, timeout: float = 3) -> bool:
    try:
        with no_proxy_opener().open(url, timeout=timeout) as r:       # Drishti's own address: never through a proxy
            return 200 <= r.status < 300
    except Exception:  # noqa: BLE001 - any failure is "not answering"
        return False


def port_in_use(port: int) -> bool:
    with socket.socket() as s:
        s.settimeout(0.5)
        return s.connect_ex(("127.0.0.1", int(port))) == 0


# ---- pid files ---------------------------------------------------------------------------------------------------------------------------
def read_pid(file) -> tuple:
    """(the process id or None, the key=value fields) of a pid file; (None, {}) when there is none."""
    try:
        lines = Path(file).read_text(encoding="utf-8").splitlines()
    except OSError:
        return None, {}
    digits = "".join(c for c in (lines[0] if lines else "") if c.isdigit())
    fields = dict(x.split("=", 1) for x in lines[1:] if "=" in x)
    return (int(digits) if digits else None), fields


def write_pid(file, pid: int, **fields) -> None:
    """The pid file, readable by its owner only (it holds the stop key): mode 600; on Windows an ACL of this user alone."""
    p = Path(file)
    p.parent.mkdir(parents=True, exist_ok=True)
    old = os.umask(0o077)
    try:
        p.write_text(f"{pid}\n" + "".join(f"{k}={v}\n" for k, v in fields.items()), encoding="utf-8")
    finally:
        os.umask(old)
    try:
        p.chmod(0o600)
    except OSError:
        pass
    if windows():                                    # chmod is not an ACL there: this user only, nothing inherited (icacls ships with Windows)
        user = os.environ.get("USERNAME") or ""
        if user:
            subprocess.run(["icacls", str(p), "/inheritance:r", "/grant:r", f"{user}:F"], capture_output=True, check=False)


def stop_key(env: dict) -> str:
    """A fresh key for the launcher's stop, put into the process's environment (``DRISHTI_STOP_KEY``); the caller keeps it in the pid file."""
    key = secrets.token_urlsafe(32)
    env[STOP_ENV] = key
    return key


def ask_to_stop(fields: dict) -> bool:
    """Asks the process of a pid file to stop itself over HTTP (``POST /launcher/stop`` on 127.0.0.1 with the key of the pid file); True when
    it took the request (202)."""
    key, port = fields.get(STOP_FIELD), fields.get("port")
    if not key or not port:
        return False
    req = urllib.request.Request(f"http://127.0.0.1:{int(port)}{STOP_PATH}", data=b"", method="POST", headers={STOP_HEADER: key})
    try:
        with no_proxy_opener().open(req, timeout=10) as r:
            return r.status == 202
    except Exception:  # noqa: BLE001 - refused, not answering, gone: not asked
        return False


def _windows_command_line(pid: int) -> str | None:
    """The full command line of a Windows process (PowerShell's Get-CimInstance, else wmic; both ship with Windows), or None when there is
    no such process or it cannot be read (then it is never taken for ours)."""
    queries = (["powershell", "-NoProfile", "-NonInteractive", "-Command",
                f"(Get-CimInstance Win32_Process -Filter 'ProcessId={int(pid)}').CommandLine"],
               ["wmic", "process", "where", f"ProcessId={int(pid)}", "get", "CommandLine", "/value"])
    for q in queries:
        try:
            r = subprocess.run(q, capture_output=True, text=True, timeout=30)
        except (OSError, subprocess.SubprocessError):
            continue                                     # not on this machine: the next way
        if r.returncode != 0:
            continue
        out = r.stdout.strip()
        if q[0] == "wmic":
            out = out.partition("CommandLine=")[2].strip() if "CommandLine=" in out else ""
        return out or None
    return None


def _command_line(pid: int) -> str | None:
    """The process's full command line, or None when no such process runs (or it cannot be read)."""
    if windows():
        return _windows_command_line(pid)
    try:
        os.kill(pid, 0)
    except ProcessLookupError:
        return None
    except PermissionError:
        pass
    try:
        return Path(f"/proc/{pid}/cmdline").read_bytes().replace(b"\0", b" ").decode("utf-8", "replace")
    except OSError:
        try:
            out = subprocess.run(["ps", "-p", str(pid), "-o", "command="], capture_output=True, text=True, timeout=15).stdout
            return out or None
        except (OSError, subprocess.SubprocessError):
            return None


def _all_command_lines() -> dict:
    """{pid: command line} of every process this user can see (Linux /proc, else ps; Windows PowerShell, java and python only)."""
    out = {}
    if windows():
        try:
            r = subprocess.run(["powershell", "-NoProfile", "-NonInteractive", "-Command",
                                "Get-CimInstance Win32_Process -Filter \"Name='java.exe' or Name='javaw.exe' or Name='python.exe' or Name='py.exe'\" | "
                                "ForEach-Object { \"$($_.ProcessId)`t$($_.CommandLine)\" }"], capture_output=True, text=True, timeout=60)
            for line in r.stdout.splitlines():
                pid, _, cmd = line.partition("\t")
                if pid.strip().isdigit():
                    out[int(pid)] = cmd
        except (OSError, subprocess.SubprocessError):
            pass
        return out
    proc = Path("/proc")
    if proc.is_dir():
        for d in proc.iterdir():
            if d.name.isdigit():
                try:
                    out[int(d.name)] = (d / "cmdline").read_bytes().replace(b"\0", b" ").decode("utf-8", "replace")
                except OSError:
                    continue
        return out
    try:
        for line in subprocess.run(["ps", "-axww", "-o", "pid=,command="], capture_output=True, text=True, timeout=30).stdout.splitlines():
            pid, _, cmd = line.strip().partition(" ")
            if pid.isdigit():
                out[int(pid)] = cmd
    except (OSError, subprocess.SubprocessError):
        pass
    return out


def drishti_processes(home) -> list[dict]:
    """The servers and consoles of this install that run now, however they were started (an IDE, a terminal, drishti.py start): each
    {pid, kind (server or console), cmd, port}. A server runs a jar of <home>/lib; a console <home>/drishti-console/run_drishti_web.py.
    The port: the command line's, else server.port (console.server.port) of the settings files it names, else the default."""
    h = str(Path(home).resolve()).replace("\\", "/")
    norm = (lambda s: s.replace("\\", "/").lower()) if windows() else (lambda s: s.replace("\\", "/"))
    out = []
    for pid, cmd in sorted(_all_command_lines().items()):
        c = norm(cmd)
        if pid == os.getpid():
            continue
        if norm(h + "/lib/drishti-server") in c and ".jar" in c:
            kind = "server"
        elif norm(h + "/drishti-console/run_drishti_web.py") in c:
            kind = "console"
        else:
            continue
        out.append({"pid": pid, "kind": kind, "cmd": cmd, "port": _port_of(cmd, kind)})
    return out


def _port_of(cmd: str, kind: str) -> int:
    """The port a Drishti process listens on, from its command line: --server.port / -Dserver.port, else the settings files it names
    (-Ddrishti.settings.file= or --settings, and a console's --profile), else the default."""
    import re
    m = re.search(r"(?:--|-D)server\.port=(\d+)", cmd)
    if m:
        return int(m.group(1))
    files = []
    m = re.search(r'(?:-Ddrishti\.settings\.file=|--settings[= ])"?([^"\s]+)', cmd)
    if m:
        files += m.group(1).split(",")
    pm = re.search(r"--profile[= ]([\w,-]+)", cmd)
    if pm:
        files += [str(Path(__file__).resolve().parents[2] / "config" / "profiles" / f"{n}.ini") for n in pm.group(1).split(",")]
    if files:
        try:
            import sdkwheel  # noqa: F401  (the pinned Drishti API wheel on the path: tools/sdkwheel.py)
            from drishti_sdk import settings as drishti_settings
            v = str(drishti_settings.read_all(",".join(f for f in files if Path(f).is_file())).get("server.port" if kind == "server" else "console.server.port") or "")
            if v.strip().isdigit():
                return int(v)
        except Exception:  # noqa: BLE001 - an unreadable file: the default
            pass
    return DEFAULT_SERVER_PORT if kind == "server" else DEFAULT_CONSOLE_PORT


def running(pid) -> bool:
    """Whether a process of that id exists at all (cheap: POSIX signal 0, Windows tasklist); identity is :func:`alive`'s job."""
    if not pid:
        return False
    if windows():
        try:
            out = subprocess.run(["tasklist", "/FI", f"PID eq {int(pid)}", "/FO", "CSV", "/NH"], capture_output=True, text=True, timeout=15).stdout
        except (OSError, subprocess.SubprocessError):
            return False
        return any(f'"{int(pid)}"' in line for line in out.splitlines())
    try:
        os.kill(int(pid), 0)
    except ProcessLookupError:
        return False
    except PermissionError:
        return True
    return True


def alive(pid, mark: str, also: str = "") -> bool:
    """The process runs and is OURS: its full command line holds ``mark`` (and ``also``, e.g. the pid file's data folder), on every operating
    system, so a reused process id (another JVM, another Python) is never taken for ours."""
    if not pid:
        return False
    cmd = _command_line(int(pid))
    return cmd is not None and mark in cmd and (not also or also in cmd)


def terminate(pid: int, force: bool = False) -> bool:
    """Signals the one process: SIGTERM, or SIGKILL with ``force``; on Windows only the forced stop exists (``taskkill /F /PID``: a background
    process has no console or window a plain ``taskkill`` could reach; it is asked over HTTP instead, :func:`ask_to_stop`). Whether a
    signal was sent."""
    if windows():
        if force:
            subprocess.run(["taskkill", "/F", "/PID", str(pid)], capture_output=True, check=False)
        return force
    try:
        os.kill(pid, signal.SIGKILL if force else signal.SIGTERM)
    except ProcessLookupError:
        pass
    return True


def stop_pid_file(file, name: str, mark: str, seconds: int) -> None:
    """Stops the one process of a pid file, when it is ours: asked over HTTP first (every operating system; POSIX: SIGTERM when the key does
    not reach it), forced after ``seconds``; then the pid file is removed. Never by name."""
    file = Path(file)
    if not file.is_file():
        say(f"{name}: not running (no {file})")
        return
    pid, fields = read_pid(file)
    also = f"{SERVER_MARK}{fields['data']}" if mark == SERVER_MARK and fields.get("data") else ""
    if not alive(pid, mark, also):
        file.unlink(missing_ok=True)
        say(f"{name}: not running (pid {pid or '?'} is gone or is not Drishti's); stale {file} removed")
        return
    asked = ask_to_stop(fields) or terminate(pid)
    deadline = time.monotonic() + (seconds if asked else 0)
    while time.monotonic() < deadline and running(pid):
        time.sleep(0.5)  # wait-ok: the process drains and closes
    if running(pid):
        terminate(pid, force=True)
        time.sleep(1)  # wait-ok: the forced stop lands
        say(f"{name}: stopped by force {'after ' + str(seconds) + ' s' if asked else '(it has no stop key: started by an older launcher)'} (pid {pid})")
    else:
        say(f"{name}: stopped (pid {pid})")
    file.unlink(missing_ok=True)


def wait_health(url: str, seconds: float, proc: subprocess.Popen | None = None) -> bool:
    """Waits until ``url`` answers; False when the process ends first or the time is up."""
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        if proc is not None and proc.poll() is not None:
            return False
        if http_ok(url):
            return True
        time.sleep(2)  # wait-ok: the process is starting
    return False


# ---- starting a process ------------------------------------------------------------------------------------------------------------------
def spawn(cmd: list, cwd, env: dict, log=None) -> subprocess.Popen:
    """Starts ``cmd``. With ``log`` (background): detached from this terminal, output appended to the log, its own process group (POSIX: a
    new session; Windows: CREATE_NEW_PROCESS_GROUP and no window). Without: in the foreground, sharing this terminal."""
    kw: dict = {"cwd": str(cwd), "env": env}
    if log is None:
        return subprocess.Popen(cmd, **kw)
    Path(log).parent.mkdir(parents=True, exist_ok=True)
    out = open(log, "ab")  # noqa: SIM115 - handed to the child, closed here once it is started
    try:
        if windows():
            kw["creationflags"] = CREATE_NEW_PROCESS_GROUP | CREATE_NO_WINDOW
        else:
            kw["start_new_session"] = True
        return subprocess.Popen(cmd, stdin=subprocess.DEVNULL, stdout=out, stderr=subprocess.STDOUT, **kw)
    finally:
        out.close()


def run_foreground(proc: subprocess.Popen, pid_file: Path, on_up=None) -> int:
    """Waits for a foreground process; Ctrl+C asks it to stop and waits for it. The pid file is removed when it ends."""
    try:
        if on_up:
            on_up()
        return proc.wait()
    except KeyboardInterrupt:
        if not windows():                # Windows: the process shares this console and had the Ctrl+C itself
            terminate(proc.pid)
        try:
            return proc.wait()
        except KeyboardInterrupt:
            terminate(proc.pid, force=True)
            return proc.wait()
    finally:
        Path(pid_file).unlink(missing_ok=True)


# ---- Python ------------------------------------------------------------------------------------------------------------------------------
def tools_python(env=None, keys: dict | None = None) -> tuple[str, str]:
    """The one Python Drishti runs its Python work with, and where it came from: DRISHTI_PYTHON, else ``drishti.python`` of the settings
    files (``keys``; default those given to this process), else this Python. Drishti never makes a virtual environment and names none: a
    user who wants one makes it and runs Drishti with it, or names it in drishti.python."""
    env = os.environ if env is None else env
    if (env.get("DRISHTI_PYTHON") or "").strip():
        return env["DRISHTI_PYTHON"].strip(), "DRISHTI_PYTHON"
    if keys is None:
        import javacmd
        keys = javacmd.settings()[1]
    if (keys.get("drishti.python") or "").strip():
        return keys["drishti.python"].strip(), "drishti.python of your settings file"
    return sys.executable, "the Python running drishti.py"


# ---- the one way a command is printed for a person to paste (E2 of docs/plans/FIRST_RUN_ROBUSTNESS.md) -----------------------------
def _q(word: str, win: bool) -> str:
    """One word quoted when it holds a space or a shell character (a path with a space stays whole)."""
    if word and not any(c in word for c in " &()<>|^;\"'"):
        return word
    return '"' + word.replace('"', '\\"') + '"' if win else "'" + word.replace("'", "'\\''") + "'"


def interpreter(win: bool | None = None) -> str:
    """How a person starts THIS Python on this system: ``py -3.13`` on Windows (never ``python``, the Store stub there), else this
    interpreter's own path."""
    win = windows() if win is None else win
    if win:
        return f"py -{sys.version_info[0]}.{sys.version_info[1]}"
    return _q(sys.executable, False)


def command(*args: str, settings: str | None = None, win: bool | None = None, cwd: Path | None = None) -> str:
    """``tools/drishti.py`` with ``args``, as a pasteable line for this system: the running interpreter, the system's separators,
    quotes around a word with a space; the tool's path relative when the person is in the install folder, else absolute."""
    win = windows() if win is None else win
    here = Path.cwd() if cwd is None else cwd
    try:
        same = here.resolve() == ROOT.resolve()
    except OSError:
        same = False
    tool = ("tools\\drishti.py" if win else "tools/drishti.py") if same else str(ROOT / "tools" / "drishti.py")
    words = [interpreter(win), _q(tool, win)] + ([f"--settings", _q(settings, win)] if settings else []) + [_q(a, win) for a in args]
    return " ".join(words)


def setup_line(settings: str | None = None) -> str:
    """The one line that prepares this machine (the Python running it gets the libraries from the offline wheel pack)."""
    return command("setup", settings=settings)


def fail(what: str, why: str, fix: str) -> str:
    """The one shape of a failure a person reads: ``[FAIL] <what>: <why>. Fix: <command>``."""
    return f"[FAIL] {what}: {why.rstrip('.')}. Fix: {fix}"


def no_proxy_opener():
    """urllib for Drishti's own addresses: never through a proxy (the environment's or, on Windows, the registry's)."""
    return urllib.request.build_opener(urllib.request.ProxyHandler({}))
