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
"""Tests of rename_paths.py: the path-name part (slice S6) on a small git fixture."""
import os
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import rename_paths as rp  # noqa: E402


def w(root, rel, text="x\n"):
    p = os.path.join(root, rel)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    open(p, "w", encoding="utf-8").write(text)


def repo(tmp_path):
    root = str(tmp_path)
    subprocess.run(["git", "init", "-q", root], check=True)
    w(root, "docs/guides/bi/README.md", "see [calc](bi/CALC.md) and bi_stack and /bi/datasets\n")
    w(root, "docs/guides/bi/CALC.md")
    w(root, "console/web/static/js/drishti_bi-lib.js")
    w(root, "console/web/templates/bi/shell.html", "{% extends 'bi/base.html' %}\n")
    w(root, "console/web/templates/bi/base.html")
    w(root, "console/tests/bi_stack.py")
    w(root, "console/tests/test_x.py", "from bi_stack import S\nsrc = 'static/js/drishti_bi-lib.js'\nfolder = 'bi/shell.html'\n")
    w(root, "config/tables/bi/a.table.yaml")                           # table domain: data, keeps its name
    w(root, "res/folders/Case/bi/b.table.yaml")                        # a test case's tables folder: the same
    w(root, "console/web/static/calc/drishti_bi.py")                   # the Calc module users import
    w(root, "vendor/x/gallery-bi.js")                                  # vendored
    w(root, "CHANGELOG.md", "bi/CALC.md\n")
    subprocess.run(["git", "-C", root, "add", "-A"], check=True)
    return root


def test_new_path_renames_the_word_and_keeps_the_allowlisted_paths():
    assert rp.new_path("docs/guides/bi/CALC.md") == "docs/guides/rupaka/CALC.md"
    assert rp.new_path("a/drishti_bi-lib.js") == "a/drishti_rupaka-lib.js"
    assert rp.new_path("a/test_bi_live.py") == "a/test_rupaka_live.py"
    assert rp.new_path("a/bi__usage.html.json.gz") == "a/rupaka__usage.html.json.gz"
    assert rp.new_path("a/NetLiveBiTest.java") == "a/NetLiveBiTest.java"          # not the word
    assert rp.new_path("a/lib.py") == "a/lib.py" and rp.new_path("a/abi.py") == "a/abi.py"
    for keep in ("config/tables/bi/a.table.yaml", "res/folders/Case/bi/b.table.yaml", "x/drishti_bi.py", "vendor/x/gallery-bi.js",
                 "CHANGELOG.md", "tools/bi_names/bi-renames.yaml"):
        assert rp.new_path(keep) == keep, keep


def test_write_moves_files_and_rewrites_the_texts(tmp_path):
    root = repo(tmp_path)
    assert rp.main(["--repo", root, "--remaining"]) == 1
    assert rp.main(["--repo", root, "--write"]) == 0
    assert rp.main(["--repo", root, "--remaining"]) == 0
    assert os.path.isfile(os.path.join(root, "docs/guides/rupaka/CALC.md"))
    assert os.path.isfile(os.path.join(root, "config/tables/bi/a.table.yaml"))
    assert open(os.path.join(root, "docs/guides/rupaka/README.md")).read() == "see [calc](rupaka/CALC.md) and rupaka_stack and /bi/datasets\n"
    assert open(os.path.join(root, "console/tests/test_x.py")).read() == \
        "from rupaka_stack import S\nsrc = 'static/js/drishti_rupaka-lib.js'\nfolder = 'rupaka/shell.html'\n"
    assert open(os.path.join(root, "CHANGELOG.md")).read() == "bi/CALC.md\n"       # history stays
    assert "rupaka/base.html" in open(os.path.join(root, "console/web/templates/rupaka/shell.html")).read()


def test_a_second_run_changes_nothing(tmp_path):
    root = repo(tmp_path)
    rp.main(["--repo", root, "--write"])
    before = subprocess.run(["git", "-C", root, "status", "--porcelain"], capture_output=True, text=True).stdout
    assert rp.main(["--repo", root, "--write"]) == 0
    assert subprocess.run(["git", "-C", root, "status", "--porcelain"], capture_output=True, text=True).stdout == before


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
