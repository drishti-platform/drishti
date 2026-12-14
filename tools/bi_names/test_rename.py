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
"""Tests of rename.py on a small fixture repository (a throwaway git repo in tmp_path)."""
import os
import subprocess
import sys

import pytest

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import rename  # noqa: E402

P = "com.ash.drishtiplatform.framework"
TABLE = f"""
version: 1
packages:
  - {{ old: {P}.server.bi.mq, new: {P}.server.model.mq }}
  - {{ old: {P}.server.bi, new: {P}.server.analytics.items }}
  - {{ old: {P}.identity.bi, new: {P}.identity.items }}
classes:
  - {{ old: {P}.server.bi.BiService, new: {P}.server.items.ItemService }}
  - {{ old: {P}.identity.bi.BiStore, new: {P}.identity.items.ItemStore, collides: {P}.tables.ItemStore }}
allowlist:
  check_skip_paths: [CHANGELOG.md, tools/bi_names/]
"""


def w(root, rel, text):
    p = os.path.join(root, rel)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    open(p, "w", encoding="utf-8").write(text)


@pytest.fixture()
def repo(tmp_path):
    r = str(tmp_path / "repo")
    os.makedirs(r)
    subprocess.run(["git", "-C", r, "init", "-q"], check=True)
    base = "m/src/main/java/" + P.replace(".", "/")
    w(r, f"{base}/server/bi/BiService.java",
      f"package {P}.server.bi;\nimport {P}.server.bi.mq.MqRunner;\npublic class BiService {{ MqRunner r; BiConfig c; }}\n")
    w(r, f"{base}/server/bi/BiConfig.java", f"package {P}.server.bi;\npublic class BiConfig {{ BiService s; }}\n")
    w(r, f"{base}/server/bi/mq/MqRunner.java", f"package {P}.server.bi.mq;\npublic class MqRunner {{}}\n")
    w(r, f"{base}/identity/bi/BiStore.java", f"package {P}.identity.bi;\npublic interface BiStore {{}}\n")
    w(r, f"{base}/server/Other.java",
      f"package {P}.server;\nimport {P}.server.bi.BiService;\nimport {P}.identity.bi.BiStore;\nclass Other {{ BiService s; BiStore t; }}\n")
    w(r, "m/src/main/resources/META-INF/services/x.Spi", f"{P}.server.bi.mq.MqRunner\n")
    w(r, "conf/app.yaml", f"bean: {P}.server.bi.BiService\nnote: keep /api/v1/bi/ and drishti_bi_item\n")
    w(r, "CHANGELOG.md", f"history {P}.server.bi.BiService\n")
    subprocess.run(["git", "-C", r, "add", "-A"], check=True)
    t = str(tmp_path / "t.yaml")
    open(t, "w").write(TABLE)
    return r, t


def run(r, t, *flags):
    return rename.main_args(["--repo", r, "--table", t, *flags])


def read(r, rel):
    return open(os.path.join(r, rel), encoding="utf-8").read()


def test_dry_run_changes_nothing(repo):
    r, t = repo
    assert run(r, t) == 0
    assert "server.bi.mq" in read(r, "conf/app.yaml") or "server.bi.BiService" in read(r, "conf/app.yaml")
    assert run(r, t, "--remaining") == 1


def test_write_moves_rewrites_and_is_idempotent(repo):
    r, t = repo
    base = "m/src/main/java/" + P.replace(".", "/")
    assert run(r, t, "--write") == 0
    assert os.path.exists(os.path.join(r, f"{base}/server/items/ItemService.java"))
    assert os.path.exists(os.path.join(r, f"{base}/server/model/mq/MqRunner.java"))
    assert os.path.exists(os.path.join(r, f"{base}/server/analytics/items/BiConfig.java"))
    assert os.path.exists(os.path.join(r, f"{base}/identity/items/ItemStore.java"))
    assert not os.path.exists(os.path.join(r, f"{base}/server/bi"))
    svc = read(r, f"{base}/server/items/ItemService.java")
    assert f"package {P}.server.items;" in svc and f"import {P}.server.model.mq.MqRunner;" in svc
    assert "class ItemService" in svc
    # BiConfig was a sibling of BiService in the old package: it now needs an import (and so does the service)
    assert f"import {P}.server.analytics.items.BiConfig;" in svc
    cfg = read(r, f"{base}/server/analytics/items/BiConfig.java")
    assert f"import {P}.server.items.ItemService;" in cfg
    assert read(r, "m/src/main/resources/META-INF/services/x.Spi").strip() == f"{P}.server.model.mq.MqRunner"
    yml = read(r, "conf/app.yaml")
    assert f"{P}.server.items.ItemService" in yml
    assert "/api/v1/bi/" in yml and "drishti_bi_item" in yml          # wire and stored names untouched
    assert P + ".server.bi.BiService" in read(r, "CHANGELOG.md")        # history untouched
    assert run(r, t, "--remaining") == 0
    before = subprocess.run(["git", "-C", r, "status", "--porcelain"], capture_output=True, text=True).stdout
    assert run(r, t, "--write") == 0
    after = subprocess.run(["git", "-C", r, "status", "--porcelain"], capture_output=True, text=True).stdout
    assert before == after


def test_check_reports_old_name(repo):
    r, t = repo
    run(r, t, "--write")
    w(r, "conf/late.yaml", f"x: {P}.server.bi.mq.MqRunner\n")
    subprocess.run(["git", "-C", r, "add", "-A"], check=True)
    assert run(r, t, "--remaining") == 1


def test_collision_is_written_with_the_full_name(repo, capsys):
    r, t = repo
    base = "m/src/main/java/" + P.replace(".", "/")
    w(r, f"{base}/server/Two.java",
      f"package {P}.server;\nimport {P}.identity.bi.BiStore;\nimport {P}.tables.ItemStore;\nclass Two implements ItemStore {{ BiStore s; /** {{@link BiStore}} */ }}\n")
    w(r, f"{base}/tables/Same.java", f"package {P}.tables;\nimport {P}.identity.bi.BiStore;\nclass Same {{ BiStore s; ItemStore o; }}\n")
    w(r, f"{base}/tables/ItemStore.java", f"package {P}.tables;\npublic interface ItemStore {{}}\n")
    subprocess.run(["git", "-C", r, "add", "-A"], check=True)
    assert run(r, t, "--write") == 0
    assert "COLLISIONS" in capsys.readouterr().out
    two = read(r, f"{base}/server/Two.java")
    assert f"import {P}.identity.items.ItemStore;" not in two and f"import {P}.tables.ItemStore;" in two
    assert f"implements ItemStore {{ {P}.identity.items.ItemStore s;" in two
    same = read(r, f"{base}/tables/Same.java")
    assert f"{P}.identity.items.ItemStore s; ItemStore o;" in same and "import " + P + ".identity.items.ItemStore" not in same
    other = read(r, f"{base}/server/Other.java")                       # no collision: the plain import and the simple name
    assert f"import {P}.identity.items.ItemStore;" in other and "ItemStore t;" in other
    assert run(r, t, "--remaining") == 0


def test_escaped_dots_keep_their_escaping(repo):
    r, t = repo
    base = "m/src/main/java/" + P.replace(".", "/")
    esc = P.replace(".", "\\\\.")                                      # a Java string holding the package as an escaped regex
    w(r, f"{base}/server/Rx.java", f'package {P}.server;\nclass Rx {{ String a = "{esc}\\\\.server\\\\.bi\\\\.mq\\\\."; String b = "{P.replace(".", chr(92) + ".")}.server.bi.mq"; }}\n')
    subprocess.run(["git", "-C", r, "add", "-A"], check=True)
    assert run(r, t, "--write") == 0
    got = read(r, f"{base}/server/Rx.java")
    assert "server\\\\.model\\\\.mq\\\\." in got and "server\\.model\\.mq" in got and "server\\\\.bi" not in got


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
