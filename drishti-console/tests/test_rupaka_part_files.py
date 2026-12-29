"""
Project Drishti · Any data. Any domain. One grammar.

Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
All rights reserved.

PROPRIETARY AND CONFIDENTIAL.

This file is the confidential and proprietary property of Ashutosh Sinha.
Unauthorised copying, use, modification, distribution or disclosure of this
file, via any medium, is strictly prohibited except with the express prior
written permission of the copyright holder.

See the LICENSE file in the root of this repository for the full terms.
"""
"""The guards that read the rupaka console part read its own files, never the build output its repository ignores (the Studio bundle)."""
import pytest

import rupaka_assets as RA

pytestmark = pytest.mark.static   # a quick file check: the drill's gate runs it (TEST_HARNESS.md, "Quick file checks")


def test_the_parts_files_leave_out_what_its_repository_ignores(tmp_path, monkeypatch):
    repo = tmp_path / "drishti-rupaka"
    part = repo / "console-plugin" / "rupaka"
    for rel in ("plugin.yaml", "static/js/drishti_rupaka-report.js", "static/studio/assets/bundle.js", "static/js/target/built.js", "templates/rupaka/a.html"):
        (part / rel).parent.mkdir(parents=True, exist_ok=True)
        (part / rel).write_text("x\n", encoding="utf-8")
    (repo / ".gitignore").write_text("target/\n__pycache__/\n*.pyc\n# a comment\nconsole-plugin/rupaka/static/studio/\n", encoding="utf-8")
    monkeypatch.setenv("APP_TEST_RUPAKA_PLUGIN", str(part))
    assert [p.relative_to(part).as_posix() for p in RA.part_files("static", "*.js")] == ["static/js/drishti_rupaka-report.js"]
    assert [p.name for p in RA.part_files("templates", "*.html")] == ["a.html"]
    (repo / ".gitignore").unlink()
    assert len(RA.part_files("static", "*.js")) == 3                       # no ignore file: every file counts
    monkeypatch.setenv("APP_TEST_RUPAKA_PLUGIN", str(tmp_path / "nowhere"))
    monkeypatch.delenv("APP_TEST_RUPAKA", raising=False)
    assert RA.part_files("static", "*.js") == [] or RA.plugin_root() is not None


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
