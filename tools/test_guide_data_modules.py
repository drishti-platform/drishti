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

"""The guide-data seam of the modules (tools/docs/guide_data.py): a module's own ``docs/guide_data.yaml`` is read beside the framework's,
its paths relative to its folder; its guide's markers are generated, and ``--check`` fails on a stale section, a missing contract, a sample
that matches nothing and a guide without markers. A fake module stands in (no module of a product is named)."""
from __future__ import annotations

import importlib.util
import sys
from pathlib import Path

import pytest

pytestmark = [pytest.mark.static, pytest.mark.kernel]

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))
_spec = importlib.util.spec_from_file_location("drishti_guide_data_seam", ROOT / "tools" / "docs" / "guide_data.py")
GD = importlib.util.module_from_spec(_spec)
sys.modules["drishti_guide_data_seam"] = GD
_spec.loader.exec_module(GD)

SPEC = """guides:
  - id: greetings
    file: guides/GREETER_GUIDE.md
    number: 3
    datasets:
      - kind: greeter-greeting
        title: The greeting
        sample: greeter/greeting/*.jsonl.gz
        required: yes
        for: what is said
        about: The first thing the module says.
"""
GUIDE = "# Greeter\n\n## 3. Data\n\n<!-- guide-data:begin greetings -->\nold\n<!-- guide-data:end -->\n"


@pytest.fixture
def module(tmp_path, monkeypatch):
    m = tmp_path / "greeter"
    (m / "docs" / "contracts" / "packs").mkdir(parents=True)
    (m / "guides").mkdir()
    (m / "data" / "testdata" / "greeter" / "greeting").mkdir(parents=True)
    (m / "data" / "testdata" / "greeter" / "greeting" / "a.jsonl.gz").write_bytes(b"")
    (m / "docs" / "guide_data.yaml").write_text(SPEC, encoding="utf-8")
    (m / "guides" / "GREETER_GUIDE.md").write_text(GUIDE, encoding="utf-8")
    (m / "docs" / "contracts" / "packs" / "greeter.md").write_text(
        "# Greeter\n\n## GRT: Greeting (`greeter-greeting`)\n\n<a id=\"example-greeter-greeting\"></a>\n", encoding="utf-8")
    contract = m / "packs" / "greeter" / "contracts" / "greeting.contract.yaml"
    contract.parent.mkdir(parents=True)
    contract.write_text("kind: greeter-greeting\n", encoding="utf-8")
    cons = {"greeter-greeting": {"kind": "greeter-greeting", "mnemonic": "GRT", "key": ["ID"], "fields": [{"name": "ID", "presence": "required"}],
                                 "_pack": "greeter", "_file": contract}}
    monkeypatch.setattr(GD, "contracts", lambda: cons)
    monkeypatch.setattr(GD, "load", lambda: [])               # the framework's own spec is another test's
    return m


def test_a_modules_spec_is_read_and_its_markers_are_generated_then_checked(module, capsys):
    assert GD.run(True, [module]) == 1 and "stale: " in capsys.readouterr().err, "the old section is stale"
    assert GD.run(False, [module]) == 0
    text = (module / "guides" / "GREETER_GUIDE.md").read_text(encoding="utf-8")
    assert "### 3.1 At a glance" in text and "### 3.2 `greeter-greeting`: The greeting" in text and "old\n" not in text
    assert "(../docs/contracts/packs/greeter.md#grt-greeting-greeter-greeting)" in text, "the contract's section on the module's own page"
    assert "../docs/contracts/packs/greeter.md#example-greeter-greeting" in text, "the example on the module's page"
    assert GD.run(True, [module]) == 0, "generated is checked clean"


def test_a_module_that_breaks_the_spec_fails_the_check(module, capsys):
    GD.run(False, [module])
    (module / "data" / "testdata" / "greeter" / "greeting" / "a.jsonl.gz").unlink()
    assert GD.run(True, [module]) == 1 and "no file matches" in capsys.readouterr().err
    (module / "data" / "testdata" / "greeter" / "greeting" / "a.jsonl.gz").write_bytes(b"")
    (module / "guides" / "GREETER_GUIDE.md").write_text("# Greeter\n", encoding="utf-8")
    assert GD.run(True, [module]) == 1 and "markers" in capsys.readouterr().err


def test_modules_without_a_spec_add_nothing(tmp_path, monkeypatch):
    (tmp_path / "docs").mkdir()
    monkeypatch.setattr(GD.resolved, "module_list", lambda: {"x": type("M", (), {"id": "x", "folder": tmp_path})()})
    assert GD.module_folders() == []


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
