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
"""Tests of rename_keys.py: the settings-key part (slice S3) of bi-renames.yaml, on a small fixture repository and on the real table."""
import os
import subprocess
import sys

import pytest
import yaml

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import rename_keys as rk  # noqa: E402

TABLE = """
version: 1
packages: []
classes: []
keys:
  server:
    - { old: drishti.bi.enabled, kind: key, owner: retired, new: retired, note: the module switch }
    - { old: drishti.bi.dir, kind: key, owner: items, new: drishti.items.dir }
    - { old: drishti.bi.query, kind: family, owner: analytics, new: drishti.analytics.query }
    - { old: drishti.bi.query.store-dir, kind: key, owner: analytics, new: drishti.analytics.query.store-dir }
    - { old: drishti.bi.query.rows, kind: metric, new: kept }
    - { old: drishti.bi.mq, kind: family, owner: model, new: drishti.model.mq }
    - { old: drishti.bi.mq.max-days, kind: key, owner: model, new: drishti.model.mq.max-days }
    - { old: drishti.bi.ai, kind: family, owner: rupaka, new: drishti.rupaka.ai }
    - { old: drishti.bi.ai.model, kind: key, owner: rupaka, new: drishti.rupaka.ai.model }
  console:
    - { old: bi.enabled, kind: key, owner: retired, new: retired }
    - { old: bi.notebook.max_rows, kind: key, owner: rupaka, new: rupaka.notebook.max_rows }
  env:
    - { old: DRISHTI_BI_DIR, kind: env, owner: items, new: DRISHTI_ITEMS_DIR }
    - { old: DRISHTI_BI_NODE, kind: env, owner: analytics, new: DRISHTI_ANALYTICS_NODE }
    - { old: DRISHTI_BI_SERVER_PORT, kind: harness, owner: rupaka, new: DRISHTI_RUPAKA_SERVER_PORT }
    - { old: DRISHTI_BI_ENABLED, kind: env, owner: retired, new: retired }
    - { old: DRISHTI_BI_BOARD_ROTATE_SECONDS, kind: env, owner: rupaka, new: DRISHTI_RUPAKA_BOARD_ROTATE_SECONDS }
  browser: []
allowlist:
  check_skip_paths: [CHANGELOG.md, tools/bi_names/]
"""


def w(root, rel, text):
    p = os.path.join(root, rel)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    open(p, "w", encoding="utf-8").write(text)


@pytest.fixture()
def table(tmp_path):
    p = tmp_path / "t.yaml"
    p.write_text(TABLE, encoding="utf-8")
    return rk.Keys(str(p))


@pytest.fixture()
def repo(tmp_path):
    r = str(tmp_path / "repo")
    os.makedirs(r)
    subprocess.run(["git", "-C", r, "init", "-q"], check=True)
    w(r, "a/App.java", '@ConfigurationProperties("drishti.bi.query") class A { String d = env.getProperty("drishti.bi.dir"); String s = "drishti.bi.query.store-dir"; }\n')
    w(r, "a/Metrics.java", 'Timer.builder("drishti.bi.query.rows"); Gauge.builder("drishti.bi.query")\n')
    w(r, "a/Rupaka.java", 'env.getProperty("drishti.bi.ai.model"); "drishti.bi.designer.hideFilters"\n')
    w(r, "conf/x.ini", "drishti.bi.dir=/x\ndrishti.bi.query.store-dir=/y\nDRISHTI_BI_NODE=n1\nDRISHTI_BI_SERVER_PORT=1\n")
    w(r, "docs/d.md", "Set `drishti.bi.mq.*` (`drishti.bi.mq.max-days`), see `drishti.bi.query.*`. End of sentence drishti.bi.dir.\n")
    w(r, "console/r.py", 'settings.get("bi.notebook.max_rows"); x = "bi.notebooks"; y = obj.bi.notebook.max_rows_x\n')
    w(r, "CHANGELOG.md", "history drishti.bi.dir\n")
    subprocess.run(["git", "-C", r, "add", "-A"], check=True)
    return r


def test_table_maps_the_keys_of_s3_and_s4(table):
    assert table.exact["drishti.bi.dir"] == "drishti.items.dir"
    assert table.exact["drishti.bi.query.store-dir"] == "drishti.analytics.query.store-dir"
    assert table.exact["DRISHTI_BI_NODE"] == "DRISHTI_ANALYTICS_NODE"
    assert table.exact["bi.notebook.max_rows"] == "rupaka.notebook.max_rows"
    assert table.exact["DRISHTI_BI_BOARD_ROTATE_SECONDS"] == "DRISHTI_RUPAKA_BOARD_ROTATE_SECONDS"
    assert table.exact["drishti.bi.ai.model"] == "drishti.rupaka.ai.model" and table.exact["DRISHTI_BI_SERVER_PORT"] == "DRISHTI_RUPAKA_SERVER_PORT"
    assert table.harness == {"DRISHTI_BI_SERVER_PORT": "DRISHTI_RUPAKA_SERVER_PORT"} and "DRISHTI_BI_SERVER_PORT" not in table.server_env | table.console_env
    assert table.heads == {"query": "drishti.analytics.query", "mq": "drishti.model.mq", "ai": "drishti.rupaka.ai"}
    assert table.retired == {"drishti.bi.enabled", "bi.enabled", "DRISHTI_BI_ENABLED"}
    assert "drishti.bi.query.rows" in table.kept


def test_map_token(table):
    assert table.map("drishti.bi.query.live-ttl") == "drishti.analytics.query.live-ttl"      # a family: the head moves, the tail never changes
    assert table.map("drishti.bi.query") == "drishti.analytics.query"
    assert table.map("drishti.bi.query.rows") is None                                         # a meter: the wire name stays
    assert table.map("drishti.bi.ai.model") == "drishti.rupaka.ai.model" and table.map("drishti.bi.ai.new-key") == "drishti.rupaka.ai.new-key"
    assert table.map("drishti.bi.designer.hideFilters") is None                               # a key of the browser's storage: not in the table
    assert table.map("drishti.bi.enabled") is None                                            # retired: no successor, handled by hand
    assert table.map("drishti.bi.mq.max-days") == "drishti.model.mq.max-days"


def test_dry_run_changes_nothing_and_counts(repo, table, capsys):
    before = open(os.path.join(repo, "conf/x.ini")).read()
    assert rk.run(repo, table, write=False) == 0
    assert open(os.path.join(repo, "conf/x.ini")).read() == before
    assert "hit(s)" in capsys.readouterr().out


def test_write_renames_keys_everywhere_but_meters_browser_storage_and_history(repo, table):
    assert rk.run(repo, table, write=True) == 0
    r = lambda p: open(os.path.join(repo, p), encoding="utf-8").read()
    assert 'ConfigurationProperties("drishti.analytics.query")' in r("a/App.java") and 'getProperty("drishti.items.dir")' in r("a/App.java")
    assert '"drishti.analytics.query.store-dir"' in r("a/App.java")
    assert r("a/Metrics.java") == 'Timer.builder("drishti.bi.query.rows"); Gauge.builder("drishti.bi.query")\n'       # a meter name is wire: even where it spells a family head
    assert r("a/Rupaka.java") == 'env.getProperty("drishti.rupaka.ai.model"); "drishti.bi.designer.hideFilters"\n'
    assert r("conf/x.ini") == "drishti.items.dir=/x\ndrishti.analytics.query.store-dir=/y\nDRISHTI_ANALYTICS_NODE=n1\nDRISHTI_RUPAKA_SERVER_PORT=1\n"
    assert "`drishti.model.mq.*` (`drishti.model.mq.max-days`)" in r("docs/d.md") and "`drishti.analytics.query.*`" in r("docs/d.md")
    assert "drishti.items.dir." in r("docs/d.md")                                             # the sentence's full stop is not part of the key
    assert 'settings.get("rupaka.notebook.max_rows")' in r("console/r.py") and '"bi.notebooks"' in r("console/r.py") and "obj.bi.notebook.max_rows_x" in r("console/r.py")
    assert r("CHANGELOG.md") == "history drishti.bi.dir\n"


def test_write_is_idempotent_and_check_passes_after(repo, table, capsys):
    rk.run(repo, table, write=True)
    snapshot = {p: open(os.path.join(repo, p), encoding="utf-8").read() for p in ("a/App.java", "conf/x.ini", "docs/d.md")}
    rk.run(repo, table, write=True)
    assert snapshot == {p: open(os.path.join(repo, p), encoding="utf-8").read() for p in snapshot}
    assert rk.check(repo, table) == 0


def test_check_fails_on_an_old_key(repo, table, capsys):
    assert rk.check(repo, table) == 1
    out = capsys.readouterr().out
    assert "drishti.bi.dir" in out and "CHANGELOG.md" not in out


def test_the_real_table_has_one_row_per_s3_key_and_unique_new_names():
    real = rk.Keys(os.path.join(HERE, "bi-renames.yaml"))
    assert len(set(real.exact.values())) == len(real.exact), "two old keys map to one new key"
    assert not (set(real.exact.values()) & set(real.exact)), "a new key is also an old key"
    assert real.retired == {"drishti.bi.enabled", "bi.enabled", "DRISHTI_BI_ENABLED", "drishti.bi.report.painter"}
    assert set(real.heads) == {"ai", "report", "exec", "expr", "governance", "live", "mq", "plan", "query", "refresh", "runs", "sql", "transform"}
    d = yaml.safe_load(open(os.path.join(HERE, "bi-renames.yaml"), encoding="utf-8"))
    rows = [r for r in d["keys"]["server"] if r.get("owner") in ("analytics", "items", "model") and r["kind"] == "key"]
    assert len(rows) == 76 + 20 + 8 and all(real.exact[r["old"]] == r["new"] for r in rows)
    mine = [r for r in d["keys"]["server"] if r.get("owner") == "rupaka" and r["kind"] == "key"]
    assert len(mine) == 10 + 8 + 1 and all(real.exact[r["old"]] == r["new"] and r["new"].startswith("drishti.rupaka.") for r in mine)
    assert {r["old"] for r in d["keys"]["server"] if r["kind"] == "browser-storage"} == {
        "drishti.bi.catalogue.tab", "drishti.bi.designer", "drishti.bi.studio.dock", "drishti.bi.studio.rail", "drishti.bi.studio.tabs"}
    assert all(not r["old"].endswith("_PORT") or r["old"] in real.harness for r in d["keys"]["env"] if r["kind"] == "harness")


def test_a_command_line_option_is_renamed_too(tmp_path, table):
    r = str(tmp_path / "r")
    os.makedirs(r)
    subprocess.run(["git", "-C", r, "init", "-q"], check=True)
    w(r, "t.py", 'args = ["--drishti.bi.query.store-dir=/x", "--drishti.bi.dir=/y", "--drishti.bi.ai.model=m"]\n')
    subprocess.run(["git", "-C", r, "add", "-A"], check=True)
    rk.run(r, table, write=True)
    assert open(os.path.join(r, "t.py")).read() == 'args = ["--drishti.analytics.query.store-dir=/x", "--drishti.items.dir=/y", "--drishti.rupaka.ai.model=m"]\n'


def test_a_system_property_option_is_renamed_too(tmp_path, table):
    r = str(tmp_path / "r")
    os.makedirs(r)
    subprocess.run(["git", "-C", r, "init", "-q"], check=True)
    w(r, "t.md", "mvn -Ddrishti.bi.dir=/z -Dxdrishti.bi.dir=/q\n")
    subprocess.run(["git", "-C", r, "add", "-A"], check=True)
    rk.run(r, table, write=True)
    assert open(os.path.join(r, "t.md")).read() == "mvn -Ddrishti.items.dir=/z -Dxdrishti.bi.dir=/q\n"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
