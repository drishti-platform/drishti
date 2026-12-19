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

"""The console boundary guard (tools/console_boundary.py): the counts of every reach across the console's boundary may only shrink against
``tools/console_boundary.baseline``; the pins and the permanent list are checked for their reasons."""
from __future__ import annotations

import re
import sys
from pathlib import Path

import pytest

sys.path.insert(0, str(Path(__file__).resolve().parent))
import console_boundary as cb  # noqa: E402

pytestmark = pytest.mark.static


def test_the_walk_skips_the_generated_sdk_folder_at_the_root_only(tmp_path, monkeypatch):
    (tmp_path / "sdk" / "x").mkdir(parents=True)
    (tmp_path / "sdk" / "x" / "gen.py").write_text("x = 1\n")
    (tmp_path / "core" / "sdk").mkdir(parents=True)
    (tmp_path / "core" / "sdk" / "own.py").write_text("x = 1\n")
    monkeypatch.setattr(cb, "ROOT", tmp_path)
    assert [p.relative_to(tmp_path).as_posix() for p in cb._walk(tmp_path, (".py",))] == ["core/sdk/own.py"]


def test_the_console_boundary_holds_no_new_reach_and_the_baseline_is_today():
    bad = cb.problems(cb.found(), cb.baseline())
    assert not bad, "\n".join(bad)


def test_the_check_names_a_new_a_higher_and_a_stale_line():
    empty = {r: {} for r in cb.RULES}
    assert any(b.startswith("NEW R3") for b in cb.problems({**empty, "R3": {"tools/x.py": 1}}, empty))
    assert any(b.startswith("MORE R4") for b in cb.problems({**empty, "R4": {"a": 2}}, {**empty, "R4": {"a": 1}}))
    assert any(b.startswith("STALE R6") for b in cb.problems(empty, {**empty, "R6": {"a": 1}}))
    assert not cb.problems({**empty, "R6": {"a": 1}}, {**empty, "R6": {"a": 1}})


def test_the_scanners_see_what_they_are_for(tmp_path):
    f = tmp_path / "x.py"
    f.write_text("import sys\nfrom pathlib import Path\nfrom core import x\nsys.path.insert(0, str(Path(__file__).parent / 'drishti-console' / 'core'))\n"
                 "P = Path(__file__).resolve().parent.parent.parent\n", encoding="utf-8")
    tree = cb._tree(f)
    assert [s for s, _ in cb._parent_steps(tree)] == [1, 3] or sorted(s for s, _ in cb._parent_steps(tree)) == [1, 3]
    assert cb._glob_match("tools/launch/a/b.py", "tools/launch/**") and not cb._glob_match("tools/launcher.py", "tools/launch/**")


def test_rule_5_reads_the_path_a_call_really_names(tmp_path, monkeypatch):
    """An entity path hole is ``{kind}/{id}`` (two segments), a two-word choice gives both paths, any other hole is one ``{}``."""
    src = tmp_path / "core" / "b.py"
    src.parent.mkdir()
    src.write_text("async def v(self, kind, id_, ident, resume, action):\n"
                   "    where, q = entity_path(kind, id_)\n"
                   "    await self._get(f'/views/{where}/explain', ident)\n"
                   "    await self._send('POST', f'/alerts/rules/{name}/{\"resume\" if resume else \"pause\"}', ident)\n"
                   "    await self._send('POST', f'/alerts/{action}', ident)\n"
                   "async def w(self, where):\n"
                   "    await self._get(f'/other/{where}')\n", encoding="utf-8")
    monkeypatch.setattr(cb, "console_sources", lambda: [src])
    assert cb.server_paths() == {"/views/{}/{}/explain", "/alerts/rules/{}/resume", "/alerts/rules/{}/pause", "/alerts/{}", "/other/{}"}


def test_rule_5_reads_every_path_of_a_reference_row(tmp_path, monkeypatch):
    """A row of several methods, a cell of several paths (a full path, or one segment in place of the first path's last)."""
    (tmp_path / "docs" / "guides").mkdir(parents=True)
    (tmp_path / "docs" / "guides" / "API_REFERENCE.md").write_text(
        "| `GET` | `/a/{id}?x=` | one |\n"
        "| `GET` · `PUT` | `/b/{name}` | two methods |\n"
        "| `GET` / `PUT` | `/c` | two methods |\n"
        "| `POST` | `/d/{id}/approve` · `/reject` | a segment in place of the last |\n"
        "| `POST` | `/e/{n}/pause` · `/e/{n}/resume` | full paths |\n"
        "`GET /f` in words is not a row\n", encoding="utf-8")
    monkeypatch.setattr(cb, "ROOT", tmp_path)
    assert cb.published_paths() == {"/a/{}", "/b/{}", "/c", "/d/{}/approve", "/d/{}/reject", "/e/{}/pause", "/e/{}/resume"}


def test_every_permanent_exception_has_a_reason_and_matches_a_file():
    for pattern, why in cb.PERMANENT:
        assert why.strip(), pattern
        assert any(cb._glob_match(p.relative_to(cb.ROOT).as_posix(), pattern) for p in cb.ROOT.glob("tools/**/*") if p.is_file()), f"no file matches {pattern}"


def test_rule_8_is_the_detached_test_s_known_readers_and_no_more():
    """One baseline for the run-time readers: the detached-console test's own list is the guard's R8 lines."""
    assert set(cb.known_readers()) == set(cb.baseline()["R8"])


def test_the_elements_pin_is_read_through_one_module_from_one_home():
    """CB10: the pin's home is ``vendor/drishti-elements/<version>/`` at the repository root; nothing of it is in the console's folder, and
    the Java build and the SDK typings read the same folder."""
    from_pin = (cb.ROOT / "vendor" / "drishti-elements")
    assert [p.name for p in from_pin.iterdir() if p.is_dir()] and not (cb.CONSOLE / "web" / "static" / "vendor" / "drishti-elements").exists()
    assert not [rel for rel in cb.rule4() if rel == "pom.xml"], "no pom names a path inside drishti-console/"
    assert 'TYPINGS_ELEMENTS = "vendor/drishti-elements"' in (cb.ROOT / "tools" / "launch" / "sdkbuild.py").read_text(encoding="utf-8")
    assert re.search(r"<drishti\.elements\.version>", (cb.ROOT / "pom.xml").read_text(encoding="utf-8"))


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
