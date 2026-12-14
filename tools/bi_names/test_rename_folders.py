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
"""Tests of rename_folders.py: the authored-folder part (slice S5) of bi-renames.yaml on a small fixture tree."""
import os
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import rename_folders as rf  # noqa: E402

MANIFEST = "id: x\nbi:\n  folders:\n  - bi\ndocs:\n  readme: README.md\n"


def w(root, rel, text="x: 1\n"):
    p = os.path.join(root, rel)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    open(p, "w", encoding="utf-8").write(text)


def tree(tmp_path):
    root = str(tmp_path)
    w(root, "modules/m1/module.yaml", MANIFEST)
    w(root, "modules/m1/bi/reports/a.report.yaml")
    w(root, "modules/m1/bi/themes/t.theme.yaml")
    w(root, "modules/m1/bi/tables/dom/t.table.yaml")
    w(root, "modules/m2/module.yaml", "id: y\n")
    w(root, "modules/m2/bi/tables/dom/u.table.yaml")
    w(root, "modules/m3/module.yaml", "id: z\n")                 # no bi folder: untouched
    w(root, "examples/e1/module.yaml", MANIFEST)
    w(root, "examples/e1/bi/notebooks/n.notebook.yaml")
    w(root, "notes/bi/keep.txt")                                  # not a module: untouched
    return root


def test_dry_run_changes_nothing_and_counts(tmp_path):
    root = tree(tmp_path)
    r = rf.run(root, write=False)
    assert r["folders"] == 3 and r["files"] == 5 and r["manifests"] == 2
    assert os.path.isdir(os.path.join(root, "modules/m1/bi/reports"))


def test_write_moves_items_to_rupaka_and_tables_to_the_modules_top(tmp_path):
    root = tree(tmp_path)
    rf.run(root, write=True)
    assert os.path.isfile(os.path.join(root, "modules/m1/rupaka/reports/a.report.yaml"))
    assert os.path.isfile(os.path.join(root, "modules/m1/rupaka/themes/t.theme.yaml"))
    assert os.path.isfile(os.path.join(root, "modules/m1/tables/dom/t.table.yaml"))
    assert os.path.isfile(os.path.join(root, "modules/m2/tables/dom/u.table.yaml"))
    assert not os.path.exists(os.path.join(root, "modules/m2/rupaka"))      # a module with only tables gets no empty rupaka folder
    assert os.path.isfile(os.path.join(root, "examples/e1/rupaka/notebooks/n.notebook.yaml"))
    assert not os.path.exists(os.path.join(root, "modules/m1/bi"))
    assert os.path.isfile(os.path.join(root, "notes/bi/keep.txt"))
    m = open(os.path.join(root, "modules/m1/module.yaml"), encoding="utf-8").read()
    assert m == "id: x\nrupaka:\n  folders:\n  - rupaka\ndocs:\n  readme: README.md\n"


def test_second_run_changes_nothing_and_remaining_is_clean(tmp_path):
    root = tree(tmp_path)
    assert rf.remaining(root)
    rf.run(root, write=True)
    r = rf.run(root, write=True)
    assert r == {"folders": 0, "files": 0, "manifests": 0}
    assert rf.remaining(root) == []


def test_it_works_inside_a_git_repository(tmp_path):
    root = tree(tmp_path)
    subprocess.run(["git", "init", "-q", root], check=True)
    subprocess.run(["git", "-C", root, "add", "-A"], check=True)
    rf.run(root, write=True)
    ls = subprocess.run(["git", "-C", root, "ls-files"], capture_output=True, text=True, check=True).stdout.split()
    assert "modules/m1/rupaka/reports/a.report.yaml" in ls and "modules/m1/tables/dom/t.table.yaml" in ls     # git mv: the index follows
    assert "modules/m1/bi/reports/a.report.yaml" not in ls
    assert not os.path.exists(os.path.join(root, "modules/m1/bi"))


def test_text_pass_rewrites_paths_named_in_text(tmp_path):
    root = str(tmp_path)
    w(root, "modules/m/README.md", "tables in `bi/tables/aml/`, items in bi/reports/x, themes at modules/m/bi/themes/t; config/tables/bi/x stays; kebab-bi/tables stays\n")
    w(root, "CHANGELOG.md", "bi/tables/old\n")
    w(root, "modules/m/docs/api.md", "POST /api/v1/bi/python/run and GET /bi/reports/x and /api/v1/bi/boards/convert\n")
    assert rf.text(root, write=False) == 1
    assert rf.text(root, write=True) == 1
    t = open(os.path.join(root, "modules/m/README.md"), encoding="utf-8").read()
    assert t == "tables in `tables/aml/`, items in rupaka/reports/x, themes at modules/m/rupaka/themes/t; config/tables/bi/x stays; kebab-bi/tables stays\n"
    assert open(os.path.join(root, "CHANGELOG.md")).read() == "bi/tables/old\n"
    assert open(os.path.join(root, "modules/m/docs/api.md")).read().startswith("POST /api/v1/bi/python/run and GET /bi/reports/x")
    assert rf.text(root, write=True) == 0


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
