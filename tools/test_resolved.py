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

"""The resolver's cache key follows the modules the boot takes (i7a I5, KERNEL_AND_MODULES.md section 4.2.1): ``modules_fingerprint`` is
``ModuleHomes.fingerprint()`` worked out without the jar (the same vector as ``ModuleHomesTest``), and a rebuilt module changes it, so a
cached answer of an older module is never served."""
from __future__ import annotations

import hashlib
import os
import sys
import zipfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import resolved  # noqa: E402


def _dmod(path: Path, manifest: str, hashes: str) -> None:
    with zipfile.ZipFile(path, "w") as z:
        z.writestr("module.yaml", manifest)
        z.writestr("META-INF/DMOD.MF", hashes)


def test_the_fingerprint_is_the_java_formula(tmp_path):
    banking_mf = "# DMOD.MF format 1\n"
    _dmod(tmp_path / "banking-1.0.0.dmod", "id: banking\nversion: 1.0.0\n", banking_mf)
    content = hashlib.sha256(banking_mf.encode()).hexdigest()
    want = hashlib.sha256(f"banking 1.0.0 {content}\n".encode()).hexdigest()
    assert resolved.modules_fingerprint(tmp_path) == want
    # the vector ModuleHomesTest.theFingerprintIsTheSha256OfTheIdentityLines holds: one package, one development folder
    lines = "alpha 1.0.0 " + "a" * 64 + "\nsample 0.1.0 development\n"
    assert hashlib.sha256(lines.encode()).hexdigest() == "47b4af47ce5daf9163c8fdb2609c4fa7723803b6331bfb6304f8b70789b6c6b6"


def test_source_folders_count_when_there_is_no_package(tmp_path):
    (tmp_path / "capital-markets").mkdir()
    (tmp_path / "capital-markets" / "module.yaml").write_text("id: CapitalMarkets\nversion: 1.2.0\n")
    (tmp_path / "dist").mkdir()                                       # no module.yaml: not a module
    want = hashlib.sha256(b"capitalmarkets 1.2.0 development\n").hexdigest()
    assert resolved.modules_fingerprint(tmp_path) == want
    assert resolved.modules_fingerprint(tmp_path / "absent") == hashlib.sha256(b"").hexdigest()


def test_a_rebuilt_module_changes_the_key(tmp_path):
    f = tmp_path / "trading-1.0.0.dmod"
    _dmod(f, "id: trading\nversion: 1.0.0\n", "x  module.yaml\n")
    before = resolved.modules_fingerprint(tmp_path)
    _dmod(f, "id: trading\nversion: 1.0.0\n", "y  module.yaml\n")    # same name and version, new content
    os.utime(f, ns=(f.stat().st_atime_ns, f.stat().st_mtime_ns + 1_000_000))
    after = resolved.modules_fingerprint(tmp_path)
    assert after != before
    (tmp_path / "trading").mkdir()                                     # a source folder beside packages is not read
    (tmp_path / "trading" / "module.yaml").write_text("id: other\n")
    assert resolved.modules_fingerprint(tmp_path) == after


def test_a_module_rebuilt_in_a_folder_the_settings_file_names_is_asked_again(tmp_path, monkeypatch):
    second = tmp_path / "app-modules"
    second.mkdir()
    module = second / "trading-1.0.0.dmod"
    _dmod(module, "id: trading\nversion: 1.0.0\n", "x  module.yaml\n")
    asks = []
    monkeypatch.delenv("DRISHTI_MODULES_HOME", raising=False)
    monkeypatch.setenv("DRISHTI_RESOLVED_CACHE", str(tmp_path / "cache"))
    monkeypatch.setattr(resolved.javacmd, "settings", lambda: ("s.ini", {"drishti.modules.home": f"{second}"}))
    monkeypatch.setattr(resolved.javacmd, "server_jar", lambda **k: tmp_path / "server.jar")
    monkeypatch.setattr(resolved.javacmd, "find_java", lambda: "java")
    monkeypatch.setattr(resolved.javacmd, "java_cmd", lambda *a, **k: ["java"])
    monkeypatch.setattr(resolved.subprocess, "run", lambda *a, **k: asks.append(1) or resolved.subprocess.CompletedProcess(a, 0, "{}", ""))
    resolved._ask(())
    resolved._ask(())
    assert len(asks) == 1
    _dmod(module, "id: trading\nversion: 1.0.0\n", "y  module.yaml\n")
    os.utime(module, ns=(module.stat().st_atime_ns, module.stat().st_mtime_ns + 1_000_000))
    resolved._ask(())
    assert len(asks) == 2


def test_the_cache_key_carries_the_fingerprint():
    src = Path(resolved.__file__).read_text(encoding="utf-8")
    assert "_fingerprints(args)" in src.split("def _ask", 1)[1].split("def _resolution", 1)[0]


def test_the_module_resources_are_read_from_the_document():
    doc = {"resources": {"dirs": {"lenses": {"site": "/s/lenses", "kernel": None}},
                         "read": {"lenses": {"risk.yaml": [{"path": "/m/banking/lenses/risk.yaml", "rel": "risk.yaml", "layer": "module",
                                                             "module": "banking", "origin": "module:banking"}]},
                                  "engines": {"var.yaml": [{"path": "/m/banking/engines/var.yaml", "layer": "module", "module": "banking"},
                                                           {"path": "/s/engines/var.yaml", "layer": "site", "module": None}]}},
                         "off": {"feeds": {"example.yaml": "demo-module"}}, "upgrade": ["/s/lenses/banking/risk.yaml: identical: safe to delete"]}}
    r = resolved.Resolution(doc).resources
    assert r.find("lenses", "risk.yaml").origin == "module:banking"
    assert [x.layer for x in r.all("engines")] == ["module", "site"]
    assert r.find("engines", "var.yaml").path == resolved.Path("/s/engines/var.yaml")
    assert r.off["feeds"] == {"example.yaml": "demo-module"} and r.upgrade and r.dirs["lenses"][0] == resolved.Path("/s/lenses")
    assert r.find("lenses", "none.yaml") is None


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
