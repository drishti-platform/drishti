"""drishti_sdk.docs.guards on scratch repositories (no git: every file under the root)."""
from __future__ import annotations

from pathlib import Path

import pytest

from drishti_sdk.docs import guards

HDR = "<!-- Copyright (c) 2026 Ashutosh Sinha -->\n"


def repo(root: Path, files: dict[str, str]) -> Path:
    for rel, text in files.items():
        p = root / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(text, encoding="utf-8")
    return root


def test_clean(tmp_path):
    r = repo(tmp_path, {"README.md": HDR + "# R\n[g](docs/g.md#the-guide) ![i](docs/i.png)\n", "docs/g.md": HDR + "# The guide\n[r](../README.md)\n",
                        "docs/i.png": "x"})
    assert guards.check(r) == []
    assert guards.main([str(r)]) == 0


def test_links_and_anchors_are_two_rules(tmp_path):
    r = repo(tmp_path, {"README.md": HDR + "[a](docs/none.md) [b](docs/g.md#nope) [c](#also-no) [d](https://x.y/z) ```\n[e](zz.md)\n```\n",
                        "docs/g.md": HDR + "# G\n[r](../README.md)\n"})
    assert [x.split(":")[0] for x in guards.check(r, ["links"])] == ["links README.md"]
    assert sorted(x.split(":")[0] for x in guards.check(r, ["anchors"])) == ["anchors README.md"] * 2


def test_headers(tmp_path):
    r = repo(tmp_path, {"a.py": "x = 1\n", "b.py": "# Copyright (c) 2026 Ashutosh Sinha\n", "c.txt": "none"})
    assert guards.check(r, ["headers"]) == ["headers a.py: no copyright header"]


def test_rot(tmp_path):
    r = repo(tmp_path, {"README.md": HDR + "TODO later\nsee [x](../drishti-core/a.md)\n[l](docs/linked.md)\n", "docs/linked.md": HDR + "# L\n",
                        "docs/orphan.md": HDR + "# O\n", "docs/README.md": HDR + "# idx\n"})
    got = guards.check(r, ["rot"])
    assert any("README.md:2: unfinished marker" in x for x in got) and any("README.md:3: a link into a checkout" in x for x in got)
    assert any("docs/orphan.md: no document links to it" in x for x in got) and not any("linked.md" in x or "docs/README.md" in x for x in got)


def test_machine_paths(tmp_path):
    r = repo(tmp_path, {"a.py": "p = '/home/someone/x'\nq = '/opt/ok'\n", "n.md": "C:\\Users\\me\\x\n", "d.json": '{"k": "~/drishti-envs"}'})
    got = guards.check(r, ["machine-paths"])
    assert len(got) == 3 and any("a.py:1" in x for x in got)


def test_pdf_needs_the_pdf_module(tmp_path):
    r = repo(tmp_path, {"g.md": HDR + "# G\n", "g.pdf": "%PDF"})
    assert "cannot be checked" in guards.check(r, ["pdf"])[0]
    assert guards.check(repo(tmp_path / "o", {"g.md": HDR + "# G\n"}), ["pdf"]) == []


def test_allowance_only_shrinks(tmp_path):
    r = repo(tmp_path, {"a.py": "x\n", "b.py": "y\n"})
    (r / "docs-allowance.txt").write_text("a.py | headers | 1 | old\nb.py | headers | 2 | old\n")
    got = guards.check(r, ["headers"])
    assert len(got) == 1 and "allowance says 2 but 1" in got[0]


def test_unknown_rule_and_usage(tmp_path, capsys):
    with pytest.raises(ValueError, match="no such rule"):
        guards.check(tmp_path, ["nope"])
    assert guards.main([str(tmp_path / "none")]) == 2
    assert guards.main(["--rule", "bogus", str(tmp_path)]) == 2
    repo(tmp_path, {"a.py": "x\n"})
    assert guards.main([str(tmp_path), "--rule", "headers"]) == 1
