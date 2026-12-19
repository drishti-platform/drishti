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

"""The Python launch commands (tools/launch: drishti.py setup, build jar, start, stop, status) and the one Java, home and jar lookup
(tools/javacmd.py). Windows behaviour is checked with os.name mocked: no PowerShell, no .exe of our own."""
from __future__ import annotations

import os
import subprocess
import sys
import zipfile
from pathlib import Path
from unittest import mock

import pytest

TOOLS = Path(__file__).resolve().parent
ROOT = TOOLS.parent
for p in (str(TOOLS), str(TOOLS / "launch"), str(TOOLS / "lake")):
    if p not in sys.path:
        sys.path.insert(0, p)
import javacmd  # noqa: E402
import procs  # noqa: E402

DRISHTI = [sys.executable, str(TOOLS / "drishti.py")]


def fake_jdk(folder: Path, version: int) -> Path:
    """A JDK folder whose bin/java says it is ``version`` (POSIX shell script)."""
    b = folder / "bin"
    b.mkdir(parents=True)
    j = b / "java"
    j.write_text(f"#!/bin/sh\necho 'java.specification.version = {version}' >&2\n", encoding="utf-8")
    j.chmod(0o755)
    return folder


@pytest.fixture(autouse=True)
def _fresh_versions():
    javacmd._VERSIONS.clear()
    yield
    javacmd._VERSIONS.clear()


def env_of(**kw) -> dict:
    base = {k: v for k, v in os.environ.items() if k not in ("DRISHTI_JAVA_HOME", "JAVA_HOME", "DRISHTI_HOME", "DRISHTI_DATA_DIR",
                                                               "DRISHTI_MODULES_HOME", "DRISHTI_TMP_DIR")}
    base.update({k: str(v) for k, v in kw.items()})
    return base


# ---- the one Java lookup ----------------------------------------------------------------------------------------------------------------
@pytest.mark.skipif(os.name == "nt", reason="the fake JDKs are shell scripts")
def test_the_one_order_java_home_option_then_drishti_java_home_then_java_home_then_path(tmp_path):
    a, b, c, d = (fake_jdk(tmp_path / n, 25) for n in "abcd")
    env = env_of(DRISHTI_JAVA_HOME=b, JAVA_HOME=c, PATH=str(d / "bin"))
    assert javacmd.find_java(None, a, env) == str(a / "bin" / "java")
    assert javacmd.find_java(None, None, env) == str(b / "bin" / "java")
    env.pop("DRISHTI_JAVA_HOME")
    assert javacmd.find_java(None, None, env) == str(c / "bin" / "java")
    env.pop("JAVA_HOME")
    assert javacmd.find_java(None, None, env) == str(d / "bin" / "java")
    assert javacmd.locate_java(None, None, env)[1] == "java on the PATH"
    assert javacmd.find_java(str(a / "bin" / "java"), None, env_of(DRISHTI_JAVA_HOME=b)) == str(a / "bin" / "java")   # --java first


@pytest.mark.skipif(os.name == "nt", reason="the fake JDKs are shell scripts")
def test_the_settings_key_drishti_java_home_comes_after_the_option_and_before_the_variables(tmp_path):
    a, b, c, d = (fake_jdk(tmp_path / n, 25) for n in "abcd")
    env = env_of(DRISHTI_JAVA_HOME=b, JAVA_HOME=c, PATH=str(d / "bin"))
    javacmd.set_settings(str(tmp_path / "dev.ini"), {"drishti.java.home": str(d)})
    try:
        assert javacmd.find_java(None, None, env) == str(d / "bin" / "java")        # the key beats DRISHTI_JAVA_HOME and JAVA_HOME
        assert javacmd.locate_java(None, None, env)[1].startswith("drishti.java.home (settings file)")
        assert javacmd.find_java(None, a, env) == str(a / "bin" / "java")           # --java-home beats the key
        assert javacmd.find_java(str(c / "bin" / "java"), None, env) == str(c / "bin" / "java")   # --java beats it too
        (tmp_path / "empty").mkdir()
        javacmd.set_settings(str(tmp_path / "dev.ini"), {"drishti.java.home": str(tmp_path / "empty")})
        with pytest.raises(javacmd.JavaError, match=r"drishti\.java\.home \(settings file\) is .*empty.*JDK 25 folder"):
            javacmd.find_java(None, None, env)
    finally:
        javacmd.set_settings(None)
    assert javacmd.find_java(None, None, env) == str(b / "bin" / "java")           # no key: the variables as before


@pytest.mark.skipif(os.name == "nt", reason="the fake JDKs are shell scripts")
def test_an_old_java_is_refused_in_words_and_a_named_empty_home_is_never_skipped(tmp_path):
    old = fake_jdk(tmp_path / "jdk17", 17)
    with pytest.raises(javacmd.JavaError, match=r"Drishti runs on Java 25;.*DRISHTI_JAVA_HOME=.*is Java 17"):
        javacmd.find_java(None, None, env_of(DRISHTI_JAVA_HOME=old))
    retired = fake_jdk(tmp_path / "jdk-old", 21)              # i12: the previous production Java is refused in words too
    with pytest.raises(javacmd.JavaError, match=r"Drishti runs on Java 25;.*JAVA_HOME=.*is Java 21\. Fix: install Java 25"):
        javacmd.find_java(None, None, env_of(JAVA_HOME=retired))
    assert javacmd.describe_java(None, None, env_of(JAVA_HOME=retired))["problem"] == "Java 21 is older than 25"
    good = fake_jdk(tmp_path / "jdk25", 25)
    with pytest.raises(javacmd.JavaError, match="DRISHTI_JAVA_HOME is .*empty.*JDK 25 folder"):
        (tmp_path / "empty").mkdir()
        javacmd.find_java(None, None, env_of(DRISHTI_JAVA_HOME=tmp_path / "empty", JAVA_HOME=good))
    assert javacmd.find_java(None, None, env_of(PATH=str(tmp_path / "nothing")), required=False) is None
    with pytest.raises(javacmd.JavaError, match="no Java found"):
        javacmd.find_java(None, None, env_of(PATH=str(tmp_path / "nothing")))
    d = javacmd.describe_java(None, None, env_of(DRISHTI_JAVA_HOME=old))
    assert d["version"] == 17 and not d["ok"] and "older than 25" in d["problem"]


@pytest.mark.skipif(os.name == "nt", reason="the fake JDKs are shell scripts")
def test_lake_demo_runs_the_java_of_drishti_java_home(tmp_path, monkeypatch):
    """`lake demo --engine java` starts the parallel loader through javaload.command: DRISHTI_JAVA_HOME wins over JAVA_HOME."""
    import javaload
    mine, other = fake_jdk(tmp_path / "mine", 25), fake_jdk(tmp_path / "other", 25)
    jar = tmp_path / "drishti-server-9-exec.jar"
    with zipfile.ZipFile(jar, "w") as z:
        z.writestr(javaload.LOADER_CLASS, b"")
    monkeypatch.setenv("DRISHTI_JAVA_HOME", str(mine))
    monkeypatch.setenv("JAVA_HOME", str(other))
    monkeypatch.delenv("LAKE_CLASSPATH", raising=False)
    java, args = javaload.command(str(jar), None)
    assert java == str(mine / "bin" / "java") and args[-2:] == [str(jar), "load"]


def test_every_java_finder_is_the_one_in_javacmd():
    """No second Java lookup: the tools ask javacmd.find_java (no JAVA_HOME read and no /usr/lib/jvm guess of their own)."""
    for rel in ("tools/drishti.py", "tools/sutragen.py", "tools/lake/writers.py", "tools/launch/serverstart.py", "tools/launch/clusterctl.py"):
        text = (ROOT / rel).read_text(encoding="utf-8")
        assert "/usr/lib/jvm" not in text and 'environ.get("JAVA_HOME")' not in text, rel


# ---- the one home and the one jar place --------------------------------------------------------------------------------------------------
def test_the_home_is_the_tools_own_folder_another_explicit_is_refused_and_an_old_file_or_variable_warned(tmp_path, capsys):
    """--home naming another folder is refused; a settings file or DRISHTI_HOME naming one (an old copy) is a WARNING and not used."""
    assert javacmd.find_home(None, env_of(), {}) == (ROOT.resolve(), "the folder holding tools/drishti.py")
    assert javacmd.find_home(None, env_of(DRISHTI_HOME=ROOT), {})[1] == "DRISHTI_HOME"
    with pytest.raises(javacmd.HomeError, match="one release's tools never drive another"):
        javacmd.find_home(tmp_path, env_of(), {})
    home, why = javacmd.find_home(None, env_of(DRISHTI_HOME=tmp_path), {})
    assert home == ROOT.resolve() and "DRISHTI_HOME names" in why and "ignored" in why
    assert f"WARNING: DRISHTI_HOME={tmp_path.resolve()}" in capsys.readouterr().err
    home, why = javacmd.find_home(None, env_of(), {"drishti.home": str(tmp_path)})
    assert home == ROOT.resolve() and "drishti.home in the settings file names" in why


def test_a_relative_home_is_refused_as_relative_before_any_comparison():
    """Explicit paths: a relative home is refused for being relative (never resolved under the working folder first)."""
    for named in ({"DRISHTI_HOME": "drishti"}, {}):
        with pytest.raises(javacmd.HomeError, match="a relative path.*Fix: name the install folder as an absolute path"):
            javacmd.find_home(None if named else "drishti", env_of(**named), {})
    with pytest.raises(javacmd.HomeError, match="relative path"):
        javacmd.find_home(None, env_of(), {"drishti.home": "drishti"})


def test_a_list_of_modules_folders_passes_whole(tmp_path):
    """drishti.modules.home as a list (KERNEL_AND_MODULES.md 8.3): the first folder is the root a tool builds into, the whole list goes to the server."""
    fw, app = tmp_path / "fw" / "modules", tmp_path / "app" / "modules"
    r = javacmd.launch_roots(None, None, env_of(), {"drishti.modules.home": f"{fw},{app}"})
    assert r["modules"][0] == fw.resolve() and javacmd.modules_value(r) == f"{fw},{app}" and javacmd.modules_folders(r) == [fw.resolve(), app.resolve()]
    r = javacmd.launch_roots(None, None, env_of(DRISHTI_MODULES_HOME=f"{fw},{app}"), {})
    assert r["modules"][1] == "DRISHTI_MODULES_HOME" and javacmd.modules_value(r) == f"{fw},{app}"
    assert javacmd.modules_value(javacmd.launch_roots(None, None, env_of(), {})) == str(ROOT.resolve() / "modules")      # one folder: as before
    import sdkwheel  # noqa: F401  (the pinned Drishti API wheel on the path: tools/sdkwheel.py)
    from drishti_sdk import settings as drishti_settings
    with pytest.raises(drishti_settings.SettingsError, match="relative path"):
        javacmd.launch_roots(None, None, env_of(), {"drishti.modules.home": f"{fw},app/modules"})


def test_the_roots_and_where_each_came_from(tmp_path):
    r = javacmd.launch_roots(None, None, env_of(), {})
    assert r["data"] == (ROOT.resolve() / "data", "<home>/data") and r["modules"][0] == ROOT.resolve() / "modules"
    r = javacmd.launch_roots(None, None, env_of(DRISHTI_DATA_DIR=tmp_path / "env"), {"drishti.data.dir": str(tmp_path / "ini")})
    assert r["data"] == ((tmp_path / "env").resolve(), "DRISHTI_DATA_DIR")          # the environment beats the settings file
    r = javacmd.launch_roots(None, None, env_of(), {"drishti.data.dir": str(tmp_path / "ini")})
    assert r["data"] == ((tmp_path / "ini").resolve(), "drishti.data.dir in the settings file")
    r = javacmd.launch_roots(None, tmp_path / "opt", env_of(DRISHTI_DATA_DIR=tmp_path / "env"), {})
    assert r["data"] == ((tmp_path / "opt").resolve(), "--data-dir")
    assert javacmd.launch_roots(None, None, env_of(DRISHTI_DATA_DIR=tmp_path / "env"), {})["data"][1] == "DRISHTI_DATA_DIR"


def test_the_server_jar_is_found_in_home_lib_only(tmp_path):
    home = tmp_path / "home"
    (home / "kernel" / "drishti-server" / "target").mkdir(parents=True)
    (home / "kernel" / "drishti-server" / "target" / "drishti-server-1-exec.jar").write_bytes(b"x")   # Maven's output: never looked at
    with pytest.raises(javacmd.JarError, match=r"no server jar in .*lib .*\. Fix: .*drishti\.py build jar$"):
        javacmd.server_jar(None, home)
    (home / "lib").mkdir()
    (home / "lib" / "drishti-server-2-exec.jar").write_bytes(b"x")
    assert javacmd.server_jar(None, home) == home / "lib" / "drishti-server-2-exec.jar"
    (home / "lib" / "ext").mkdir()
    (home / "lib" / "ext" / "drishti-server-0-exec.jar").write_bytes(b"x")       # lib/ext is the site's: never looked at for the server
    assert javacmd.server_jar(None, home) == home / "lib" / "drishti-server-2-exec.jar"
    (home / "lib" / "drishti-server-1-exec.jar").write_bytes(b"x")             # an upgrade's stale old jar: refused, never guessed
    with pytest.raises(javacmd.JarError, match="holds 2 server jars.*Fix: remove all but the version to run"):
        javacmd.server_jar(None, home)
    with pytest.raises(javacmd.JarError, match="no such file"):
        javacmd.server_jar(tmp_path / "missing.jar")


def test_a_jar_of_another_version_than_the_checkout_is_refused(tmp_path):
    home = tmp_path / "home"
    (home / "lib").mkdir(parents=True)
    (home / ".mvn").mkdir()
    (home / ".mvn" / "maven.config").write_text("-Drevision=2.9.11.z9\n", encoding="utf-8")
    (home / "lib" / "drishti-server-2.9.11.g-exec.jar").write_bytes(b"x")
    with pytest.raises(javacmd.JarError, match=r"lib/ holds drishti-server-2.9.11.g-exec.jar but this checkout is 2.9.11.z9 .*\. Fix: .*drishti\.py build jar$"):
        javacmd.server_jar(None, home)
    (home / "lib" / "drishti-server-2.9.11.g-exec.jar").unlink()
    (home / "lib" / "drishti-server-2.9.11.z9-exec.jar").write_bytes(b"x")
    assert javacmd.server_jar(None, home).name == "drishti-server-2.9.11.z9-exec.jar"
    (home / "lib" / "drishti-server-2.9.11.g-exec.jar").write_bytes(b"x")          # two jars stay refused
    with pytest.raises(javacmd.JarError, match="holds 2 server jars"):
        javacmd.server_jar(None, home)


# ---- processes: pid files, never by name, Windows ---------------------------------------------------------------------------------------
def test_the_env_file_rules(tmp_path):
    f = tmp_path / "x.env"
    f.write_text("# c\n\nexport A=1\nB=\"two words\"\nC='3'\n9X=bad\nnot a pair\n", encoding="utf-8")
    assert procs.read_env_file(f) == {"A": "1", "B": "two words", "C": "3"}


def test_a_stale_pid_file_is_removed_and_nothing_is_killed(tmp_path):
    f = tmp_path / "run" / "server.pid"
    procs.write_pid(f, 999999, port=1, url="u")
    assert procs.read_pid(f) == (999999, {"port": "1", "url": "u"})
    with mock.patch.object(procs, "terminate") as kill:
        procs.stop_pid_file(f, "server", procs.SERVER_MARK, 1)
    kill.assert_not_called()
    assert not f.exists()


def test_a_process_that_is_not_drishtis_is_never_stopped(tmp_path):
    """Our own pid with a server's pid file: alive, but its command line has no -Ddrishti.data.dir=, so it is not ours."""
    f = tmp_path / "server.pid"
    procs.write_pid(f, os.getpid())
    with mock.patch.object(procs, "terminate") as kill:
        procs.stop_pid_file(f, "server", procs.SERVER_MARK, 1)
    kill.assert_not_called()


def _cp(out: str, code: int = 0) -> subprocess.CompletedProcess:
    return subprocess.CompletedProcess([], code, out, "")


def test_windows_identity_is_the_full_command_line_never_the_image_name(tmp_path):
    """Windows: a process is ours only when its command line (Get-CimInstance through PowerShell, else wmic) holds the mark and the pid file's
    data folder: another JVM that took the same process id is never taken for ours."""
    ours = r'"C:\jdk\bin\java.exe" -Ddrishti.data.dir=C:\d\data -jar C:\d\lib\drishti-server-1-exec.jar'
    other = r'"C:\jdk\bin\java.exe" -jar C:\tools\jenkins.jar'
    with mock.patch.object(procs, "windows", lambda: True), mock.patch.object(procs.subprocess, "run", return_value=_cp(ours + "\r\n")) as run:
        assert procs.alive(4242, procs.SERVER_MARK, procs.SERVER_MARK + r"C:\d\data")
        assert run.call_args[0][0][0] == "powershell" and "ProcessId=4242" in run.call_args[0][0][-1]
        assert not procs.alive(4242, procs.SERVER_MARK, procs.SERVER_MARK + r"C:\other\data")      # our JVM, another data folder
        assert not procs.alive(4242, procs.CONSOLE_MARK)
    with mock.patch.object(procs, "windows", lambda: True), mock.patch.object(procs.subprocess, "run", return_value=_cp(other)):
        assert not procs.alive(4242, procs.SERVER_MARK)                                              # a reused pid: another JVM
    with mock.patch.object(procs, "windows", lambda: True), mock.patch.object(procs.subprocess, "run", return_value=_cp("")):
        assert not procs.alive(4242, procs.SERVER_MARK)                                              # no such process
    calls = []

    def no_powershell(cmd, **kw):
        calls.append(cmd[0])
        if cmd[0] == "powershell":
            raise FileNotFoundError("powershell")
        return _cp("\r\n\r\nCommandLine=" + ours + "\r\n\r\n")
    with mock.patch.object(procs, "windows", lambda: True), mock.patch.object(procs.subprocess, "run", side_effect=no_powershell):
        assert procs.alive(4242, procs.SERVER_MARK) and calls == ["powershell", "wmic"]


def test_windows_terminate_only_forces_and_spawn_detaches(tmp_path):
    with mock.patch.object(procs, "windows", lambda: True), mock.patch.object(procs.subprocess, "run", return_value=_cp("")) as run:
        assert procs.terminate(4242) is False and not run.called                 # no plain taskkill: it cannot reach a windowless process
        assert procs.terminate(4242, force=True) is True
        assert run.call_args[0][0] == ["taskkill", "/F", "/PID", "4242"]
    with mock.patch.object(procs, "windows", lambda: True), mock.patch.object(procs.subprocess, "Popen") as popen:
        procs.spawn(["a-server", "--port=1"], tmp_path, {}, log=tmp_path / "logs" / "s.out")
        kw = popen.call_args.kwargs
        assert kw["creationflags"] == procs.CREATE_NEW_PROCESS_GROUP | procs.CREATE_NO_WINDOW and "start_new_session" not in kw
    with mock.patch.object(procs.subprocess, "Popen") as popen:
        if os.name != "nt":
            procs.spawn(["a-server"], tmp_path, {}, log=tmp_path / "s.out")
            assert popen.call_args.kwargs["start_new_session"] is True


def test_windows_stop_asks_over_http_first_then_forces_after_the_timeout(tmp_path):
    f = tmp_path / "run" / "server.pid"
    procs.write_pid(f, 4242, port=18999, data=r"C:\d\data", stop="k3y")
    if os.name != "nt":
        assert (f.stat().st_mode & 0o777) == 0o600                               # it holds the stop key
    events = []
    with mock.patch.object(procs, "windows", lambda: True), \
            mock.patch.object(procs, "alive", lambda pid, mark, also="": events.append(("alive", also)) or True), \
            mock.patch.object(procs, "ask_to_stop", lambda fields: events.append(("ask", fields["stop"], fields["port"])) or True), \
            mock.patch.object(procs, "running", side_effect=[True, True, False, False]), \
            mock.patch.object(procs, "terminate") as kill, mock.patch.object(procs.time, "sleep"):
        procs.stop_pid_file(f, "server", procs.SERVER_MARK, 5)
    assert events == [("alive", procs.SERVER_MARK + r"C:\d\data"), ("ask", "k3y", "18999")]
    kill.assert_not_called()                                                         # it stopped by itself
    assert not f.exists()
    procs.write_pid(f, 4242, port=18999, data="d", stop="k3y")
    with mock.patch.object(procs, "windows", lambda: True), mock.patch.object(procs, "alive", return_value=True), \
            mock.patch.object(procs, "ask_to_stop", return_value=True), mock.patch.object(procs, "running", return_value=True), \
            mock.patch.object(procs.subprocess, "run", return_value=_cp("")) as run, mock.patch.object(procs.time, "sleep"), \
            mock.patch.object(procs.time, "monotonic", side_effect=[0.0, 0.0, 99.0]):
        procs.stop_pid_file(f, "server", procs.SERVER_MARK, 5)
    assert run.call_args[0][0] == ["taskkill", "/F", "/PID", "4242"]                # forced after the timeout
    procs.write_pid(f, 4242, port=18999, data="d")                                  # no key (an older launcher): forced at once on Windows
    with mock.patch.object(procs, "windows", lambda: True), mock.patch.object(procs, "alive", return_value=True), \
            mock.patch.object(procs, "running", return_value=True), mock.patch.object(procs.subprocess, "run", return_value=_cp("")) as run, \
            mock.patch.object(procs.time, "sleep"), mock.patch.object(procs, "no_proxy_opener") as http:
        procs.stop_pid_file(f, "server", procs.SERVER_MARK, 5)
    http.assert_not_called()
    assert run.call_args[0][0] == ["taskkill", "/F", "/PID", "4242"]


def test_the_stop_request_carries_the_pid_files_key_to_this_machine_only(tmp_path):
    seen = {}

    class Answer:
        status = 202

        def __enter__(self):
            return self

        def __exit__(self, *a):
            return False

    def urlopen(req, timeout):
        seen.update(url=req.full_url, method=req.get_method(), key=req.get_header(procs.STOP_HEADER.capitalize()))
        return Answer()
    class Opener:                                   # Drishti's own address: the no-proxy opener (G5)
        open = staticmethod(urlopen)
    with mock.patch.object(procs, "no_proxy_opener", lambda: Opener()):
        assert procs.ask_to_stop({"port": "18480", "stop": "k3y"})
    assert seen == {"url": "http://127.0.0.1:18480/launcher/stop", "method": "POST", "key": "k3y"}
    assert not procs.ask_to_stop({"port": "18480"}) and not procs.ask_to_stop({"stop": "k"})
    env = {}
    key = procs.stop_key(env)
    assert env[procs.STOP_ENV] == key and len(key) >= 40 and procs.stop_key({}) != key


def test_a_reused_pid_on_linux_is_never_stopped(tmp_path):
    """POSIX: the identity is /proc/<pid>/cmdline; our own test process holds no -Ddrishti.data.dir=, so its pid in a server's pid file is
    not a Drishti server and nothing is signalled or asked."""
    f = tmp_path / "server.pid"
    procs.write_pid(f, os.getpid(), port=1, data=str(tmp_path), stop="k")
    with mock.patch.object(procs, "terminate") as kill, mock.patch.object(procs, "ask_to_stop") as ask:
        procs.stop_pid_file(f, "server", procs.SERVER_MARK, 1)
    kill.assert_not_called()
    ask.assert_not_called()
    assert not f.exists()


def test_windows_builds_with_mvnw_cmd_through_cmd(tmp_path):
    import envsetup
    (tmp_path / "mvnw.cmd").write_text("", encoding="utf-8")
    with mock.patch.object(procs, "windows", lambda: True):
        assert envsetup.maven_command(tmp_path) == ["cmd", "/c", str(tmp_path / "mvnw.cmd")]
    with mock.patch.object(procs, "windows", lambda: True), mock.patch.dict(os.environ, {"USERPROFILE": str(tmp_path / "me")}):
        assert envsetup.envs_dir() == tmp_path / "me" / "drishti-envs"


def test_the_settings_folder_is_the_envs_dir_option_then_drishti_envs_then_the_default(tmp_path):
    """setup honours DRISHTI_ENVS (a lane keeps its own settings folder); nothing here touches the real ~/drishti-envs."""
    import envsetup
    home = tmp_path / "home"
    lane = tmp_path / "lane-envs"
    assert envsetup.envs_dir({"HOME": str(home), "DRISHTI_ENVS": str(lane)}) == lane
    assert envsetup.envs_dir({"DRISHTI_ENVS": "  "}) == Path.home() / "drishti-envs"        # blank: unset (Path.home() is the test's own HOME, conftest)
    with mock.patch.dict(os.environ, {"DRISHTI_ENVS": str(lane)}):
        assert envsetup.envs_dir() == lane
    with mock.patch.dict(os.environ, {"DRISHTI_ENVS": ""}):
        assert envsetup.envs_dir() == Path.home() / "drishti-envs"


# ---- the commands ----------------------------------------------------------------------------------------------------------------------
def run(*args, env=None) -> subprocess.CompletedProcess:
    return subprocess.run([*DRISHTI, *args], capture_output=True, text=True, timeout=120, env=env or env_of(), cwd=str(ROOT))


def test_wrong_options_exit_2():
    assert run("start", "server", "--node", "a", "--advertise", "127.0.0.1").returncode == 2
    assert run("start", "server", "--seed", "10.0.0.1:18480").returncode == 2
    assert run("stop", "server", "--node", "a", "--all-nodes").returncode == 2
    r = run("status", env=env_of(DRISHTI_HOME="/somewhere/else"))
    assert r.returncode != 2 and "DRISHTI_HOME=/somewhere/else names" in r.stderr, "warn, never refuse"


def test_status_shows_the_roots_and_a_stale_pid(tmp_path):
    procs.write_pid(tmp_path / "run" / "console-risk.pid", 999999, port=17999, distribution="risk")
    r = run("status", "--data-dir", str(tmp_path))
    assert r.returncode == 1 and "stale pid" in r.stdout and "console-risk" in r.stdout
    assert "home " in r.stdout and "the folder holding tools/drishti.py" in r.stdout and "java " in r.stdout


def test_setup_check_changes_nothing_and_setup_is_idempotent(tmp_path):
    data, envs = tmp_path / "data", tmp_path / "envs"
    r = run("setup", "drishti", "--check", "--data-dir", str(data), "--envs-dir", str(envs))
    assert r.returncode == 1 and not data.exists() and not envs.exists(), r.stdout
    r = run("setup", "drishti", "--data-dir", str(data), "--envs-dir", str(envs))
    assert all((data / d).is_dir() for d in ("run", "logs", "tmp", "delta")), r.stdout + r.stderr
    assert not (data / "modules").exists(), "the modules are packages in <home>/modules, not a folder of the data folder"
    assert not (data / "lib").exists(), "every jar is under the home (lib, lib/ext), never the data folder"
    ini = (envs / "dev.ini").read_text(encoding="utf-8")
    assert f"drishti.home={ROOT.resolve().as_posix()}" in ini and f"drishti.data.dir={data.resolve().as_posix()}" in ini
    assert "/path/to/drishti" not in ini
    mine = ini + "# mine\n"                                        # this checkout's file with the user's own line: kept as it is
    (envs / "dev.ini").write_text(mine, encoding="utf-8")
    r = run("setup", "drishti", "--data-dir", str(data), "--envs-dir", str(envs))
    assert (envs / "dev.ini").read_text(encoding="utf-8") == mine and "kept as it is" in r.stdout
    assert not list(envs.glob("replaced-*")), "identical files and this checkout's dev.ini: nothing moved"
    assert "Environment variables seen" in r.stdout and "Next steps" in r.stdout


def test_build_jar_is_clean_package_never_install():
    r = run("build", "jar", "--dry-run")
    assert r.returncode == 0, r.stderr
    assert "clean package -DskipTests -pl :drishti-app -am" in r.stdout and " install" not in r.stdout


def test_the_shell_twins_are_gone():
    """No dual machinery, no shell (LAUNCHER_REVIEW.md D8): bin/ holds nothing (its README is part of docs/guides/OPERATIONS_GUIDE.md); the drain is drishti.py node and the server's own
    drain on a stop. The one shell script left in tools/ is tools/drill.sh, the internal test drill."""
    tracked = subprocess.run(["git", "ls-files", "bin"], cwd=ROOT, capture_output=True, text=True, check=True).stdout.split()
    assert tracked == []   # what git holds: a leftover __pycache__ is not a shell twin
    assert not (ROOT / "tools" / "windows").exists() and not (ROOT / "tools" / "rolling-upgrade.sh").exists()


def test_nothing_stops_a_process_by_name():
    for p in (TOOLS / "launch").glob("*.py"):
        text = p.read_text(encoding="utf-8")
        for bad in ("pkill", "killall", "taskkill /IM", '"/IM"', "pgrep"):
            assert bad not in text, (p.name, bad)


def test_a_cluster_files_jvm_flags_and_server_args_reach_the_server_options():
    """stack.yaml's jvm: and args: start with a dash: clusterctl hands them as --java-opt=FLAG and --server-arg=ARG, which parse."""
    import argparse
    import launchcli
    p = argparse.ArgumentParser()
    launchcli.add_options(p, "start", "server")
    a = p.parse_args(["--node", "b", "--java-opt=-XX:G1PeriodicGCInterval=60000", "--server-arg=--drishti.security.registered-users-only=false"])
    assert a.java_opt == ["-XX:G1PeriodicGCInterval=60000"] and a.server_arg == ["--drishti.security.registered-users-only=false"]
    text = (TOOLS / "launch" / "clusterctl.py").read_text(encoding="utf-8")
    assert 'f"--java-opt={flag}"' in text and 'f"--server-arg={arg}"' in text


# ---- the cluster's running jar and data folder ------------------------------------------------------------------------------------------
def _cluster_at(tmp_path, home: Path):
    import clusterctl
    at = clusterctl.Layout(str(tmp_path / "stack.yaml"), str(tmp_path / "data"))
    return clusterctl, at


def test_the_clusters_running_jar_follows_home_lib_by_content_never_by_time(tmp_path):
    """No jar in <home>/lib stops the start, whatever copy is left; a different jar there (name, size or content) replaces the copy even when
    it is OLDER by time; the same jar is not copied again."""
    home = tmp_path / "home"
    (home / "lib").mkdir(parents=True)
    clusterctl, at = _cluster_at(tmp_path, home)
    real = javacmd.server_jar
    with mock.patch.object(clusterctl, "at", at), mock.patch.object(javacmd, "server_jar", lambda *a, **k: real(None, home)):
        at.jar.parent.mkdir(parents=True)
        at.jar.write_bytes(b"a stale copy")
        with pytest.raises(SystemExit) as e:
            clusterctl.server_jar()
        assert "drishti.py build jar" in str(e.value)
        built = home / "lib" / "drishti-server-1-exec.jar"
        built.write_bytes(b"one")
        os.utime(built, (1, 1))                                      # older than the copy by time: copied all the same
        assert clusterctl.server_jar() == at.jar and at.jar.read_bytes() == b"one"
        assert (at.jar.parent / clusterctl.JAR_SOURCE).read_text(encoding="utf-8").startswith("drishti-server-1-exec.jar 3 ")
        at.jar.write_bytes(b"ONE")                                    # the copy is not looked at by time either: same source, kept
        clusterctl.server_jar()
        assert at.jar.read_bytes() == b"ONE"
        built.write_bytes(b"two")                                     # same name, same size, other content: copied
        os.utime(built, (1, 1))
        clusterctl.server_jar()
        assert at.jar.read_bytes() == b"two"


def test_the_clusters_data_folder_is_the_one_launch_roots_lookup(tmp_path):
    import clusterctl
    with mock.patch.dict(os.environ, {"DRISHTI_DATA_DIR": str(tmp_path / "env")}):
        assert clusterctl.Layout("", "", {"drishti.data.dir": str(tmp_path / "ini")}).data == (tmp_path / "env").resolve()   # the environment beats the file
        assert clusterctl.Layout("", "", {}).data == (tmp_path / "env").resolve()
        assert clusterctl.Layout("", str(tmp_path / "given"), {"drishti.data.dir": str(tmp_path / "ini")}).data == (tmp_path / "given").resolve()
    assert clusterctl.Layout("", "", {}).file == clusterctl.STACK / "stack.yaml"
    assert not hasattr(clusterctl, "OLD_STACK"), "the drishti-stack/ fallback of i4 is gone"


def test_start_server_iceberg_passes_settings_and_writes_nothing(tmp_path):
    """--iceberg: connectors read-only and the install never written; the location is given as settings, the warehouse under the data folder."""
    import argparse
    import serverstart
    home, data = tmp_path / "home", tmp_path / "data"
    roots = {"home": (home, ""), "data": (data, ""), "config": (home / "config", "")}
    env = {}
    serverstart.iceberg_settings(argparse.Namespace(iceberg_root=None), env, roots)
    assert env["DRISHTI_CONNECTORS_DIR"] == str(home / "config" / "connectors.examples" / "iceberg")
    assert env["DRISHTI_ICEBERG_ROOT"] == str(data / "iceberg") and env["DRISHTI_ICEBERG_ENGINE"] == "native"
    assert env["DRISHTI_BINDINGS_FILE"] == str(home / "config" / "bindings.yaml")
    assert not tmp_path.joinpath("home").exists() and not data.exists(), "nothing is written"
    env = {"DRISHTI_CONNECTORS_DIR": "/site/connectors"}
    serverstart.iceberg_settings(argparse.Namespace(iceberg_root="/wh"), env, roots)
    assert env["DRISHTI_CONNECTORS_DIR"] == "/site/connectors" and env["DRISHTI_ICEBERG_ROOT"] == "/wh"
    assert "connectors.examples" not in (TOOLS / "launch" / "serverstart.py").read_text(encoding="utf-8").split("def iceberg_settings")[0]


def test_on_windows_the_pid_file_is_this_users_alone(tmp_path):
    with mock.patch.object(procs, "windows", lambda: True), mock.patch.dict(os.environ, {"USERNAME": "me"}), \
            mock.patch.object(procs.subprocess, "run", return_value=_cp("")) as run:
        procs.write_pid(tmp_path / "server.pid", 1, stop="k")
    assert run.call_args[0][0] == ["icacls", str(tmp_path / "server.pid"), "/inheritance:r", "/grant:r", "me:F"]


def test_a_cluster_name_that_is_no_node_or_console_is_refused_in_words(tmp_path, capsys):
    """`start cluster deploy/stack/stack.yaml` (the file given as a name) once started nothing and said nothing (rc 0): a name that is no
    node and no console is refused with the names there are, before anything starts or stops."""
    clusterctl, at = _cluster_at(tmp_path, tmp_path / "home")
    at.file.write_text("nodes:\n  - {name: a, port: 18480}\n  - {name: b, port: 18481}\nconsole: {port: 17480}\n", encoding="utf-8")
    with mock.patch.object(clusterctl, "at", at), mock.patch.object(clusterctl, "start_node") as node, \
            mock.patch.object(clusterctl, "start_console") as console, mock.patch.object(clusterctl, "run_command") as run:
        assert clusterctl.start(["deploy/stack/stack.yaml"]) == 2
        out = capsys.readouterr().out
        assert "no node or console named deploy/stack/stack.yaml" in out and "--cluster FILE" in out and "a, b, console" in out
        assert clusterctl.stop(["c"]) == 2 and "the names are: a, b, console" in capsys.readouterr().out
        node.assert_not_called(), console.assert_not_called(), run.assert_not_called()
        assert clusterctl.unknown_names(clusterctl.load_stack(), ["a", "console"]) == ""


def test_the_dev_ini_gets_a_live_java_home_line_only_when_setup_found_a_jdk(tmp_path):
    import envsetup
    home = tmp_path / "home"
    (home / "config" / "settings.examples").mkdir(parents=True)
    (home / "config" / "settings.examples" / "dev.ini").write_text(
        (Path(__file__).resolve().parent.parent / "config" / "settings.examples" / "dev.ini").read_text(encoding="utf-8"), encoding="utf-8")
    with_jdk = envsetup.dev_ini_text(home, home / "data", home / "modules", tmp_path / "jdk-25")
    assert f"\ndrishti.java.home={(tmp_path / 'jdk-25').as_posix()}\n" in with_jdk
    without = envsetup.dev_ini_text(home, home / "data", home / "modules")
    assert "\n# drishti.java.home=C:/jdk-25" in without and "\ndrishti.java.home=" not in without


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]


# ---- host and ports of a cluster: command line > environment > cluster file > default ---------------------------------------------------
STACK_TEXT = """seed: a
nodes:
  - {name: a, port: 18480}
  - {name: node-b, port: 18791}
console: {port: 17480, servers: [a]}
"""


def _stack(tmp_path, monkeypatch, cli=None, env=None, text=STACK_TEXT):
    """The cluster file as clusterctl reads it, with the command line (cli) and environment (env) given."""
    import clusterctl
    for k in list(os.environ):
        if k.startswith(("DRISHTI_STACK_",)):
            monkeypatch.delenv(k)
    for k, v in (env or {}).items():
        monkeypatch.setenv(k, v)
    (tmp_path / "stack.yaml").write_text(text, encoding="utf-8")
    at = clusterctl.Layout(str(tmp_path / "stack.yaml"), str(tmp_path / "data"))
    cli = {"host": "", "ports": {}, "console_ports": {}, **(cli or {})}
    with mock.patch.object(clusterctl, "at", at), mock.patch.dict(clusterctl.CLI, cli):
        return clusterctl.load_stack(), clusterctl


def test_a_nodes_port_is_the_command_line_then_the_environment_then_the_cluster_file(tmp_path, monkeypatch):
    s, _ = _stack(tmp_path, monkeypatch)
    assert [n["port"] for n in s["nodes"]] == [18480, 18791] and s["console"]["port"] == 17480           # the file
    s, _ = _stack(tmp_path, monkeypatch, env={"DRISHTI_STACK_PORT_A": "19001", "DRISHTI_STACK_PORT_NODE_B": "19002", "DRISHTI_STACK_CONSOLE_PORT": "19003"})
    assert [n["port"] for n in s["nodes"]] == [19001, 19002] and s["console"]["port"] == 19003           # the environment beats the file
    s, _ = _stack(tmp_path, monkeypatch, cli={"ports": {"node-b": 19102}, "console_ports": {"": 19103}},
                  env={"DRISHTI_STACK_PORT_A": "19001", "DRISHTI_STACK_PORT_NODE_B": "19002", "DRISHTI_STACK_CONSOLE_PORT": "19003"})
    assert [n["port"] for n in s["nodes"]] == [19001, 19102] and s["console"]["port"] == 19103           # the command line beats the environment


def test_the_host_is_the_command_line_then_the_environment_then_the_cluster_file_then_the_detected_address(tmp_path, monkeypatch):
    with_host = STACK_TEXT + "host: 10.1.1.1\n"
    assert _stack(tmp_path, monkeypatch, text=with_host)[0]["host"] == "10.1.1.1"
    assert _stack(tmp_path, monkeypatch, env={"DRISHTI_STACK_HOST": "10.2.2.2"}, text=with_host)[0]["host"] == "10.2.2.2"
    s, c = _stack(tmp_path, monkeypatch, cli={"host": "10.3.3.3"}, env={"DRISHTI_STACK_HOST": "10.2.2.2"}, text=with_host)
    assert s["host"] == "10.3.3.3" and c.stack_host(s) == "10.3.3.3"
    s, c = _stack(tmp_path, monkeypatch)
    assert not s.get("host")                                                       # nothing given: detected by stack_host (hostaddr)
    with mock.patch.object(c.hostaddr, "primary_ipv4", lambda: "10.9.9.9"):
        assert c.stack_host(s) == "10.9.9.9"
    with pytest.raises(SystemExit) as e:                                            # a loopback is refused wherever it came from
        c.stack_host({"host": "127.0.0.1"})
    assert "loopback" in str(e.value)


def test_a_wrong_port_or_node_name_stops_with_its_source_named(tmp_path, monkeypatch):
    with pytest.raises(SystemExit) as e:
        _stack(tmp_path, monkeypatch, env={"DRISHTI_STACK_PORT_A": "http"})
    assert "environment" in str(e.value)
    with pytest.raises(SystemExit) as e:
        _stack(tmp_path, monkeypatch, cli={"ports": {"nobody": 19000}})
    assert "nobody" in str(e.value)
    import clusterctl
    assert clusterctl.parse_assignments(["a=1", "b=2"], "--port", False) == {"a": 1, "b": 2}
    assert clusterctl.parse_assignments(["7"], "--console-port", True) == {"": 7}
    with pytest.raises(SystemExit):
        clusterctl.parse_assignments(["7"], "--port", False)


def test_the_generated_net_files_hold_placeholders_and_a_kept_literal_port_is_refused(tmp_path, monkeypatch):
    s, c = _stack(tmp_path, monkeypatch, env={"DRISHTI_STACK_PORT_NODE_B": "19002"})
    node = s["nodes"][1]
    with mock.patch.object(c, "at", c.Layout(str(tmp_path / "stack.yaml"), str(tmp_path / "data"))):
        net = c.node_net(s, node)
        text = (net / "node.yaml").read_text(encoding="utf-8")
        assert "advertise-url: http://${DRISHTI_STACK_HOST}:${DRISHTI_PORT}" in text
        seed_file = (net / "peers" / "a.yaml").read_text(encoding="utf-8")
        assert "url: ${DRISHTI_STACK_SEED_URL}" in seed_file
        assert not any(ch.isdigit() for ln in (text + seed_file).splitlines() if "url:" in ln for ch in ln.split("#")[0])
        assert c.net_port_mismatch(s, node) == ""
        env, _ = c.node_env(s, node, {})
        assert env["DRISHTI_STACK_SEED_URL"].endswith(":18480") and env["DRISHTI_STACK_HOST"] == c.stack_host(s)
        (net / "node.yaml").write_text(text.replace("${DRISHTI_PORT}", "18791"), encoding="utf-8")   # a file of an older version
        why = c.net_port_mismatch(s, node)
        assert "18791" in why and "19002" in why and "${DRISHTI_PORT}" in why
        (net / "node.yaml").write_text(text.replace("${DRISHTI_PORT}", "19002"), encoding="utf-8")   # literal but right: kept
        assert c.net_port_mismatch(s, node) == ""


def test_no_file_of_deploy_stack_has_a_literal_port_in_a_url():
    """The shipped cluster's net files are placeholders (host, port and seed come from the effective settings at the start)."""
    import re
    literal = re.compile(r"https?://[^\s#]*:\d{2,5}\b")
    seen = 0
    for f in (ROOT / "deploy" / "stack").rglob("*"):
        if f.is_file() and f.suffix in (".yaml", ".yml", ".ini", ".env", ".example"):
            seen += 1
            for n, line in enumerate(f.read_text(encoding="utf-8").splitlines(), 1):
                assert not literal.search(line.split("#")[0]), f"{f.relative_to(ROOT)}:{n} has a literal port in a URL: {line}"
    assert seen >= 8


def test_the_cluster_commands_take_host_and_ports():
    import argparse
    import launchcli
    p = argparse.ArgumentParser()
    sub = p.add_subparsers()
    c = sub.add_parser("cluster")
    launchcli.clusterctl_net_options(c)
    a = p.parse_args(["cluster", "--host", "10.0.0.5", "--port", "a=1", "--port", "b=2", "--console-port", "3"])
    assert a.host == "10.0.0.5" and a.port == ["a=1", "b=2"] and a.console_port == ["3"]


# ---- every launch setting: command line > environment > settings file > default (procs.pick, one place) ------------------------------------
def test_pick_is_the_command_line_then_the_environment_then_the_settings_file_then_the_default():
    env, keys = {"DRISHTI_X": "env"}, {"x.key": "file"}
    assert procs.pick("cli", "DRISHTI_X", "x.key", "dflt", env, keys) == ("cli", "the command line")
    assert procs.pick(None, "DRISHTI_X", "x.key", "dflt", env, keys) == ("env", "DRISHTI_X")
    assert procs.pick(None, "DRISHTI_X", "x.key", "dflt", {}, keys) == ("file", "x.key in the settings file")
    assert procs.pick(None, "DRISHTI_X", "x.key", "dflt", {}, {}) == ("dflt", "the default")
    assert procs.pick("", "DRISHTI_X", "x.key", "dflt", {"DRISHTI_X": "  "}, {"x.key": ""}) == ("dflt", "the default")   # blank is not given


def test_a_wrong_port_names_its_source():
    for env, keys, cli, source in (({}, {}, 70000, "the command line"), ({"DRISHTI_PORT": "http"}, {"server.port": "19972"}, None, "DRISHTI_PORT"),
                                   ({}, {"server.port": "x"}, None, "server.port in the settings file")):
        with pytest.raises(procs.LaunchError) as e:
            procs.pick_port(cli, "DRISHTI_PORT", "server.port", 18480, env, keys, "the server's port")
        assert source in str(e.value) and e.value.code == 2


@pytest.mark.parametrize("env_name,key,default", [("DRISHTI_PORT", "server.port", 18480), ("DRISHTI_CONSOLE_PORT", "console.server.port", 17480)])
def test_a_port_is_the_option_then_the_variable_then_the_settings_file_then_the_default(env_name, key, default):
    env, keys = {env_name: "19971"}, {key: "19972"}
    assert procs.pick_port(19973, env_name, key, default, env, keys, "p") == 19973
    assert procs.pick_port(None, env_name, key, default, env, keys, "p") == 19971          # the variable beats the settings file
    assert procs.pick_port(None, env_name, key, default, {}, keys, "p") == 19972
    assert procs.pick_port(None, env_name, key, default, {}, {}, "p") == default


def test_start_server_and_start_all_resolve_their_ports_through_pick_port():
    """One resolver for the port: the three commands never again order the settings file above the variable."""
    for f in ("serverstart.py", "launchcli.py", "consolestart.py"):
        text = (TOOLS / "launch" / f).read_text(encoding="utf-8")
        assert "procs.pick_port(" in text, f
        assert 'keys.get("server.port")' not in text and 'keys.get("console.server.port")' not in text, f"{f} reads a port key by hand"


def test_the_roots_are_the_option_then_the_variable_then_the_settings_file(tmp_path):
    env, keys = {"DRISHTI_DATA_DIR": str(tmp_path / "e"), "DRISHTI_MODULES_HOME": str(tmp_path / "em")}, \
        {"drishti.data.dir": str(tmp_path / "f"), "drishti.modules.home": str(tmp_path / "fm")}
    r = javacmd.launch_roots(None, tmp_path / "o", env, keys)
    assert r["data"][1] == "--data-dir" and r["modules"] == ((tmp_path / "em").resolve(), "DRISHTI_MODULES_HOME")
    r = javacmd.launch_roots(None, None, env, keys)
    assert r["data"] == ((tmp_path / "e").resolve(), "DRISHTI_DATA_DIR")
    r = javacmd.launch_roots(None, None, {}, keys)
    assert r["data"][1].endswith("in the settings file") and r["modules"][0] == (tmp_path / "fm").resolve()


def test_the_home_is_the_option_then_the_variable_then_the_settings_file():
    names = [javacmd.find_home(None, {"DRISHTI_HOME": str(ROOT)}, {"drishti.home": str(ROOT)})[1],
             javacmd.find_home(None, {}, {"drishti.home": str(ROOT)})[1], javacmd.find_home(str(ROOT), {"DRISHTI_HOME": str(ROOT)}, {})[1]]
    assert names == ["DRISHTI_HOME", "drishti.home in the settings file", "--home"]


def test_a_variable_that_names_a_root_beats_the_settings_file_in_a_jvm_too(tmp_path):
    """The JVM reads the settings file as system properties (above its environment): the variable goes as an explicit -D."""
    with mock.patch.dict(javacmd._SETTINGS_KEYS, {"drishti.data.dir": str(tmp_path / "file")}):
        flags = javacmd.root_flags(["-jar", "drishti-server-1-exec.jar"], env={"DRISHTI_DATA_DIR": str(tmp_path / "env")})
        assert f"-Ddrishti.data.dir={tmp_path / 'env'}" in flags
        flags = javacmd.root_flags(["-jar", "drishti-server-1-exec.jar", f"-Ddrishti.data.dir={tmp_path / 'cli'}"], env={"DRISHTI_DATA_DIR": str(tmp_path / "env")})
        assert not any(f.startswith("-Ddrishti.data.dir=") and "env" in f for f in flags)
        assert not any(f.startswith("-Ddrishti.data.dir=") for f in javacmd.root_flags(["-jar", "drishti-server-1-exec.jar"], env={}))


def _node_ns(**kw):
    import argparse
    base = dict(node="n1", advertise=None, seed=None, node_dir=None, node_data=None)
    return argparse.Namespace(**{**base, **kw})


def test_a_cluster_nodes_inputs_are_the_option_then_the_variable():
    import serverstart
    env = {"DRISHTI_ADVERTISE_HOST": "10.1.1.1", "DRISHTI_NET_SEED": "10.1.1.2:18480,10.1.1.3:18480", "DRISHTI_NET_DIR": "/e/net", "DRISHTI_NODE_DATA": "/e/data"}
    got = serverstart.node_inputs(_node_ns(), env)
    assert (got.advertise, got.seed, got.node_dir, got.node_data) == ("10.1.1.1", ["10.1.1.2:18480,10.1.1.3:18480"], "/e/net", "/e/data")
    got = serverstart.node_inputs(_node_ns(advertise="10.2.2.2", seed=["h:1"], node_dir="/o/net", node_data="/o/data"), env)
    assert (got.advertise, got.seed, got.node_dir, got.node_data) == ("10.2.2.2", ["h:1"], "/o/net", "/o/data")
    got = serverstart.node_inputs(_node_ns(), {})
    assert (got.advertise, got.seed, got.node_dir, got.node_data) == (None, None, None, None)


def test_a_plain_servers_ignores_the_node_variables_and_a_loopback_one_is_refused_in_words():
    import serverstart
    got = serverstart.node_inputs(_node_ns(node=None), {"DRISHTI_NET_DIR": "/e/net", "DRISHTI_ADVERTISE_HOST": "10.1.1.1"})
    assert got.node_dir is None and got.advertise is None
    with pytest.raises(procs.LaunchError) as e:
        serverstart.node_inputs(_node_ns(), {"DRISHTI_ADVERTISE_HOST": "127.0.0.1"})
    assert "DRISHTI_ADVERTISE_HOST" in str(e.value) and e.value.code == 2


def test_the_node_commands_server_is_the_option_then_the_port_then_the_variables_then_the_settings_file(tmp_path):
    import argparse
    import nodecmd
    keys = {"server.port": "19972"}
    with mock.patch.object(javacmd, "settings", lambda: ("", keys)):
        ns = lambda **kw: argparse.Namespace(**{"server": None, "port": None, **kw})          # noqa: E731
        env = {"DRISHTI_PORT": "19971", "DRISHTI_SERVER": "http://h:1"}
        assert nodecmd.server(ns(server="http://s:2", port=19973), env) == "http://s:2"
        assert nodecmd.server(ns(port=19973), env) == "http://localhost:19973"
        assert nodecmd.server(ns(), env) == "http://h:1"
        assert nodecmd.server(ns(), {"DRISHTI_PORT": "19971"}) == "http://localhost:19971"          # the variable beats the settings file
        assert nodecmd.server(ns(), {}) == "http://localhost:19972"
    with mock.patch.object(javacmd, "settings", lambda: ("", {})):
        assert nodecmd.server(ns(), {}) == "http://localhost:18480"


def test_the_launch_options_exist_and_say_their_order():
    import argparse
    import launchcli
    for what, flag, order in (("console", "--host", "DRISHTI_CONSOLE_HOST"), ("server", "--port", "DRISHTI_PORT"), ("all", "--server-port", "DRISHTI_PORT")):
        p = argparse.ArgumentParser()
        launchcli.add_options(p, "start", what)
        action = next(a for a in p._actions if flag in a.option_strings)
        assert order in action.help, (what, flag)
    p = argparse.ArgumentParser()
    launchcli.add_options(p, "start", "server")
    for flag, var in (("--advertise", "DRISHTI_ADVERTISE_HOST"), ("--seed", "DRISHTI_NET_SEED"), ("--node-dir", "DRISHTI_NET_DIR"), ("--node-data", "DRISHTI_NODE_DATA")):
        assert var in next(a for a in p._actions if flag in a.option_strings).help


def test_start_server_hands_the_jvm_the_modules_the_environment_chose_over_the_settings_file():
    text = (TOOLS / "launch" / "serverstart.py").read_text(encoding="utf-8")
    assert '-Ddrishti.modules.home=' in text and "javacmd.modules_value(roots) != modules_given" in text
