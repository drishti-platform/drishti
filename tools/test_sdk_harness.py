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

"""The SDK start harness (tools/sdk_harness.py): its pure parts, and the kernel-only start (G16): the kernel boots with no module at all.

The start itself is heavy (a JVM): it runs only with a built server jar in lib/ and is one at a time on the tools lane."""
from __future__ import annotations

import sys
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))
import sdk_harness as H  # noqa: E402

pytestmark = [pytest.mark.kernel]


def test_the_environment_drops_every_inherited_drishti_and_lake_setting():
    env = H.environment({"PATH": "/bin", "DRISHTI_DATA_DIR": "/owner", "LAKE_X": "1", "HOME": "/h"}, 4242, "kernel")
    assert env["PATH"] == "/bin" and env["HOME"] == "/h" and "LAKE_X" not in env and "DRISHTI_DATA_DIR" not in env
    assert env["DRISHTI_PORT"] == "4242" and env["DRISHTI_DISTRIBUTION"] == "kernel" and env["DRISHTI_DEMO_ENABLED"] == "false"


def test_the_command_reads_the_install_and_writes_only_under_the_scratch_folder(tmp_path):
    home, work = tmp_path / "home", tmp_path / "work"
    (home / "lib").mkdir(parents=True)
    (home / "lib" / "drishti-server-1.0-exec.jar").write_text("x")
    cmd = H.command(home, work, "java")
    assert f"-Ddrishti.data.dir={work / 'data'}" in cmd and f"-Ddrishti.modules.home={work / 'modules'}" in cmd and cmd[-1].endswith("-exec.jar")
    assert f"-Ddrishti.home={home}" in cmd


def test_no_server_jar_is_refused_by_name(tmp_path):
    with pytest.raises(SystemExit, match="no server jar"):
        H.server_jar(tmp_path)


def test_the_checks_name_each_failure():
    about, man = {"product": "X"}, {"modules": [{"id": "sample"}, {"id": "banking"}]}
    assert H.check(about, man, ["sample", "banking"], True, []) == []
    assert H.check(about, man, ["sample"], True, []) == ["module 'banking' is loaded but not expected"]
    assert "module 'trading' is not loaded" in H.check(about, man, ["trading"], False, [])[0]
    assert H.check(about, {"modules": []}, [], True, ["var"], text="no words here") == []
    assert H.check(about, {"modules": []}, [], True, ["VaR"], text="the VAR desk") == ["the public answers name 'VaR'"]
    assert H.check({}, {"modules": []}, [], True, []) == ["the about answer is empty"]


def test_the_kernel_distribution_lists_no_module_and_no_pack():
    import yaml
    d = yaml.safe_load((ROOT / "config" / "distributions" / "drishti.kernel.yaml").read_text(encoding="utf-8"))
    assert d["distribution"] == "drishti.kernel" and d["modules"] == [] and d["kernel-packs"] == []


@pytest.mark.needs_jar
@pytest.mark.skipif(not list((ROOT / "lib").glob("drishti-server-*-exec.jar")), reason="needs the server jar in lib/ (python tools/drishti.py build jar)")
def test_the_kernel_starts_with_no_module_at_all():
    """G16: the install of this checkout, the kernel distribution, no .dmod dropped in: it is ready, lists no module and names no domain word."""
    code = H.main(["start-check", "--home", str(ROOT), "--distribution", "kernel", "--only-modules", "--forbid-word", "frtb",
                   "--forbid-word", "counterparty"])
    assert code == 0


def test_a_refused_module_is_a_failure_by_its_log_line():
    log = "x INFO loaded\nWARN ... ModuleRuntime : module refused: banking 1.0.0: no first-party list\nok"
    assert H.refused(log) == ["banking 1.0.0: no first-party list"]
    assert H.refused("all fine") == []


# --- catalogue leak tests (i9e): what a distribution's catalogue answers may name ---
WORDS = [("identity", "Alpha Suite", "word"), ("identity", "alpha", "word_any"), ("foreign", "zeta", "sub_any")]


def test_leak_words_match_whole_words_by_mode():
    assert H.leaks("the Alpha Suite", WORDS) == ["identity:Alpha Suite", "identity:alpha"]
    assert H.leaks("alphabet only", WORDS) == []                             # whole word: "alphabet" is not "alpha"
    assert H.leaks("ALPHA desk", WORDS) == ["identity:alpha"]                  # any case
    assert H.leaks("alpha suite", WORDS) == ["identity:alpha"]                 # as written: not the lower-case form
    assert H.leaks("a Zeta5 table", WORDS) == ["foreign:zeta"]                 # substring, any case


def test_probe_failures_name_the_probe_and_the_word():
    ok = [("!GET /a", 200, "nothing here"), ("GET /b", 404, "")]
    assert H.probe_failures(ok, WORDS) == []
    bad = [("!GET /a", 200, "has Zeta in it"), ("!GET /c", 404, ""), ("GET /d", 500, ""), ("GET /e", 0, "")]
    out = H.probe_failures(bad, WORDS)
    assert "probe GET /a names foreign:zeta" in out
    assert "probe GET /c answered 404 (required)" in out and "probe GET /d answered 500" in out and "probe GET /e answered nothing" in out


def test_probe_specs_and_the_default_set():
    assert H.parse_probe("/x?y=1", True) == ("GET", "/x?y=1", True)
    assert H.parse_probe("POST:/x", False) == ("POST", "/x", False)
    kinds = " ".join(p for _, p, _ in H.DEFAULT_PROBES)
    for part in ("bi/catalogue", "homes", "commands", "ui-kit", "lakes/tables", "genui/fragments", "me/console"):
        assert part in kinds                                                  # BI, Homes, mnemonics, kit, tables, GenUI tools, menus/lenses/modules


def test_the_sdk_leak_words_come_from_the_one_reviewed_list(tmp_path):
    sys.path.insert(0, str(ROOT / "tools" / "launch"))
    import json
    import sdkbuild
    f = tmp_path / "leak-words.json"
    f.write_text(sdkbuild.leak_words_json(ROOT), encoding="utf-8")
    ident, foreign = H.load_leak_words(["identity"], f), H.load_leak_words(["foreign"], f)
    assert len(ident) > 20 and foreign and {c for c, _, _ in ident} == {"identity"}
    assert json.loads(f.read_text()).keys() == {"identity", "foreign"}
    with pytest.raises(SystemExit, match="no leak class"):
        H.load_leak_words(["nope"], f)


@pytest.mark.needs_jar
@pytest.mark.skipif(not list((ROOT / "lib").glob("drishti-server-*-exec.jar")), reason="needs the server jar in lib/ (python tools/drishti.py build jar)")
@pytest.mark.slow_test(seconds=100, reason="JVM catalogue commands: a Spring boot of the whole server (modules, connectors) per JVM command, about 20 s each alone on a quiet machine (measured 25 s); over 60 s only under load")
def test_leak_kernel_only_shows_no_domain_in_any_catalogue(tmp_path):
    """The kernel with no module: the BI catalogue, Homes, commands (mnemonics), UI kit, lake tables, GenUI fragments and the console facts name
    no word of either class. Heavy (one JVM): one at a time, in the drill's tools part."""
    words = tmp_path / "leak-words.json"
    sys.path.insert(0, str(ROOT / "tools" / "launch"))
    import sdkbuild
    words.write_text(sdkbuild.leak_words_json(ROOT), encoding="utf-8")
    code = H.main(["start-check", "--home", str(ROOT), "--distribution", "kernel", "--only-modules", "--probe-defaults", "--leak-class", "identity",
                   "--leak-class", "foreign", "--leak-words", str(words), "--work", str(tmp_path / "w"), "--keep"])
    assert code == 0


def test_a_failed_start_names_the_refusal_above_the_tail():
    trace = "\n".join(f"\tat x.Y.m{i}(Y.java:{i})" for i in range(400))
    log = ("12:00 INFO starting\n12:01 ERROR DRS-1044 lake 'demo' is held by two layers\n"
           "org.springframework.beans.factory.BeanCreationException: Error creating bean 'lakes': the distribution 'other' is not installed\n"
           + trace + "\n")
    out = H.not_ready_report(log)
    assert "DRS-1044 lake 'demo'" in out and "the distribution 'other' is not installed" in out
    assert out.index("why:") < out.index("last 1500 characters")
    assert "why: no refusal line" in H.not_ready_report("12:00 INFO starting\n")


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
