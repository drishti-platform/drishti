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

"""`production profile`: pins written, certificates copied, blocked engines named. Temp folders only."""
from __future__ import annotations

import hashlib
import json
import sys
import zipfile
from pathlib import Path

import pytest

sys.path.insert(0, str(Path(__file__).resolve().parent))
import production_profile as P  # noqa: E402

yaml = pytest.importorskip("yaml")


def make_jar(folder: Path, name="risk-1.jar", eid="market-risk", version="0.2.8") -> Path:
    folder.mkdir(parents=True, exist_ok=True)
    j = folder / name
    with zipfile.ZipFile(j, "w") as z:
        z.writestr(f"META-INF/drishti-engine/{eid}.engine.yaml", f"id: {eid}\nversion: {version}\nproduct: risk\n")
    return j


def cert(path: Path, eid: str, version: str, sha: str, tck="1.0.0") -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps({"engine": eid, "version": version, "jar-sha384": sha, "tck": tck}), encoding="utf-8")


def test_a_jar_is_pinned_and_its_certificate_copied(tmp_path):
    jar = make_jar(tmp_path / "lib")
    sha = hashlib.sha384(jar.read_bytes()).hexdigest()
    cert(tmp_path / "kit" / "market-risk" / "risk-1.jar.certificate.json", "market-risk", "0.2.8", sha)
    rep = P.profile(tmp_path / "site", [tmp_path / "lib"], [tmp_path / "kit"], [])
    assert rep["blocked"] == 0 and (tmp_path / "lib" / "risk-1.jar.certificate.json").is_file()
    pin = yaml.safe_load((tmp_path / "site/engines/market-risk.yaml").read_text())["drishti"]["engines"]["market-risk"]["engine"]
    assert pin == {"version": "0.2.8", "sha384": sha}
    assert P.profile(tmp_path / "site", [tmp_path / "lib"], [], [], write=False)["blocked"] == 0


def test_no_certificate_blocks_in_the_server_words(tmp_path):
    make_jar(tmp_path / "lib")
    rep = P.profile(tmp_path / "site", [tmp_path / "lib"], [], [])
    assert rep["blocked"] == 1 and "ENG-1012" in rep["engines"][0]["reason"]


def test_a_changed_jar_fails_the_check_until_renewed(tmp_path):
    jar = make_jar(tmp_path / "lib")
    cert(tmp_path / "kit/c.json", "market-risk", "0.2.8", hashlib.sha384(jar.read_bytes()).hexdigest())
    (tmp_path / "kit/c.json").rename(tmp_path / "kit/risk-1.jar.certificate.json")
    assert P.profile(tmp_path / "site", [tmp_path / "lib"], [tmp_path / "kit"], [])["blocked"] == 0
    make_jar(tmp_path / "lib", version="0.3.0")
    rep = P.profile(tmp_path / "site", [tmp_path / "lib"], [], [], write=False)
    assert rep["blocked"] == 1 and "ENG-1011" in rep["engines"][0]["reason"]


def test_a_python_engine_is_pinned_from_its_certificate_per_id_and_version(tmp_path):
    dmod = tmp_path / "price-0.2.0.dmod"
    with zipfile.ZipFile(dmod, "w") as z:
        z.writestr("engines/price.certificate.json", json.dumps({"engine": "price", "version": "1.4.0", "jar-sha384": "ab" * 48, "tck": "1.0.0"}))
        z.writestr("engines/other.certificate.json", json.dumps({"engine": "wrong-id", "version": "1", "jar-sha384": "cd" * 48}))
    rep = P.profile(tmp_path / "site", [tmp_path / "none"], [], [dmod])
    by = {e["id"]: e for e in rep["engines"]}
    assert by["price"]["state"] == "ok" and by["price"]["kind"] == "python" and by["other"]["state"] == "blocked"
    assert (tmp_path / "site/engines/price.certificate.json").is_file()


def test_a_pin_with_nothing_installed_is_named(tmp_path):
    P.write_pin(tmp_path / "site", "ghost", "1.0", "00")
    rep = P.profile(tmp_path / "site", [tmp_path / "none"], [], [], write=False)
    assert rep["engines"][0]["state"] == "blocked" and "no engine JAR" in rep["engines"][0]["reason"]


def test_an_engine_descriptor_that_is_not_strict_yaml_further_down_still_gives_its_identity(tmp_path):
    """A plain value holding ': ' (an engine's table about text) is no strict YAML; the profile reads the engine's id, version and product all the same."""
    import zipfile
    jar = tmp_path / "engine-capacity-0.6.0.jar"
    with zipfile.ZipFile(jar, "w") as z:
        z.writestr("META-INF/drishti-engine/capacity.engine.yaml",
                   "id: capacity\nversion: 0.6.0\nproduct: drishti-platform\ntables:\n  lines:\n    about: Every text of the plan: the settings and the warnings.\n")
    assert P.jar_engines(jar) == [{"id": "capacity", "version": "0.6.0", "product": "drishti-platform"}]


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
