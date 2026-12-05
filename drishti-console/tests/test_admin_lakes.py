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

"""Admin → Data loads → Lakes: the lakes and tables are the SERVER's answers (``/api/v1/admin/lakes/tables``, ``…/tables/detail``, ``…/runs``,
``…/files``): the console opens no lake folder and no longer builds a lake itself (a file goes through the data inbox, Admin → Data loads →
Upload); lake maintenance is the server's too (test_admin_lake_maintain.py).

    python -m pytest drishti-console/tests/test_admin_lakes.py -q
"""
import pytest

from core.backend import BackendError
from core.lakes import figure_of

TABLE = {"lake": "demo", "root": "/srv/lakes/demo", "name": "book.deal", "kind": "deal", "location": "/srv/lakes/demo/book/deal", "format": "delta",
         "how": "configured", "domain": "book", "folder": "deal", "rows": 1200, "files": 6, "bytes": 3 << 20, "partitionBy": ["PRODUCT_TYPE"],
         "partitions": 6, "dates": 2, "firstDate": "2026-10-01", "latestDate": "2026-10-02", "version": 3, "lastBuild": "2026-10-02 21:30:00Z"}
DETAIL = {**TABLE, "partitionColumns": ["business_date", "PRODUCT_TYPE"], "idColumn": "id",
          "byDate": [{"date": "2026-10-02", "rows": 600, "files": 3, "bytes": 1 << 20, "partitions": [["PRODUCT_TYPE=Swap", 300], ["PRODUCT_TYPE=Future", 300]]},
                     {"date": "2026-10-01", "rows": 600, "files": 3, "bytes": 1 << 20, "partitions": []}],
          "columns": [{"name": "id", "type": "string", "partition": False, "promoted": False}, {"name": "doc", "type": "string", "partition": False, "promoted": False},
                      {"name": "NOTIONAL", "type": "double", "partition": False, "promoted": True},
                      {"name": "business_date", "type": "date", "partition": True, "promoted": False}],
          "history": [{"version": 3, "committed": "2026-10-02T21:30:00Z", "operation": "WRITE", "parameters": {"mode": "Append", "partitionBy": "[\"business_date\"]"},
                       "metrics": {"numFiles": "3", "numOutputRows": "600"}, "engine": "Drishti Lake 0.9.3"},
                      {"version": 2, "committed": "2026-10-01T21:30:00Z", "operation": "OPTIMIZE", "parameters": {}, "metrics": {"numRemovedFiles": "4"}, "engine": None}],
          "protocol": {"applicable": True, "readerVersion": 1, "writerVersion": 2, "readerFeatures": [], "writerFeatures": ["appendOnly"], "words": "Delta protocol 1/2"},
          "properties": {"delta.appendOnly": "false", "delta.logRetentionDuration": "interval 30 days"},
          "loads": [{"run": "r1", "startedAt": "2026-10-02T21:30:00Z", "status": "done", "mode": "overwrite-dates", "dates": "2026-10-02", "rows": 600,
                     "rejected": 0, "seconds": 2.5, "engine": "java", "error": None}]}


def fake(backend, monkeypatch, calls=None, tables=(TABLE,), detail=DETAIL, lake_files=None, connector=None):
    async def admin(method, path, ident, body=None, timeout=None, headers=None, **params):
        if calls is not None:
            calls.append((method, path))
        if path == "/status":
            return {}
        if path == "/lakes/tables":
            return {"tables": list(tables)}
        if path.startswith("/lakes/tables/detail"):
            if detail is None or "name=book.deal" not in path:
                raise BackendError(404, "DRS-1001", "no such table")
            return detail
        if path.startswith("/lakes/runs"):
            return {"runs": [{"lake": "demo", "line": "2026-10-02T21:30:00Z lake-build done book/deal rows=600"}]}
        if path == "/lakes/files":
            return lake_files if lake_files is not None else {"dir": "/srv/config/lakes", "lakes": [
                {"lake": "demo", "format": "delta", "root": "/srv/lakes/demo", "tables": [
                    {"name": "book.deal", "kind": "deal", "location": "/srv/lakes/demo/book/deal", "format": "delta", "contract": "deal@1", "how": "configured",
                     "partition-columns": ["PRODUCT_TYPE"], "promote": ["NOTIONAL"], "vectors": [], "id": "TRADE_ID", "load-mode": "replace-date"}]}]}
        if path == "/connectors" and method == "GET":
            return {"connectors": [{"name": "book-store", "plugin": "delta", "state": "RUNNING"}]}
        if path == "/connectors/book-store" and method == "GET":
            return connector or {"settings": {"lake": "demo", "lake-tables": "book.deal"}, "kinds": ["deal"]}
        return {}
    monkeypatch.setattr(backend, "admin", admin)


def test_the_page_lists_the_servers_tables_with_their_figures_and_points_to_the_upload(client, backend, monkeypatch):
    calls = []
    fake(backend, monkeypatch, calls)
    page = client.get("/admin/lakes")
    assert page.status_code == 200
    t = page.text
    for text in ("book.deal", "1,200", "2026-10-02", "2026-10-02 21:30:00Z", "lake-build done book/deal", "/admin/loads/upload", "Recent builds"):
        assert text in t, text
    assert "/admin/lakes/table?lake=demo&amp;table=book.deal" in t                       # the table's own page, by its symbolic name
    for gone in ("data-file", "Id field", "drishti_admin-lakes.js", "Bind the lake to the pack", "data-maint"):
        assert gone not in t, gone                                                       # no build wizard, no maintenance without tools
    assert {c[1] for c in calls} >= {"/lakes/tables", "/lakes/files"}
    assert 'href="/admin/lakes"' in client.get("/admin/loads").text


def test_a_table_the_server_cannot_read_says_why_beside_its_name(client, backend, monkeypatch):
    fake(backend, monkeypatch, tables=({**TABLE, "rows": None, "error": "the table is not on this server's local disk"},))
    assert "not on this server" in client.get("/admin/lakes").text


def test_a_table_opens_its_own_page_with_dates_columns_loads_and_readers(client, backend, monkeypatch):
    fake(backend, monkeypatch)
    page = client.get("/admin/lakes/table", params={"lake": "demo", "table": "book.deal"})
    assert page.status_code == 200
    t = page.text
    dates = t[t.index("data-lt-dates"):]
    assert dates.index("2026-10-02") < dates.index("2026-10-01")                         # each business date, newest first
    assert ">NOTIONAL<" in t and "promoted field" in t and "the whole document" in t    # columns and their roles
    assert "data-lt-loads" in t and "java" in t                                         # lake build's record of the load
    assert 'href="/admin/connectors/book-store"' in t                                   # the connector that names this table
    assert "/srv/lakes/demo/book/deal" in t
    assert client.get("/admin/lakes/table", params={"lake": "demo", "table": "book.nothing"}).status_code == 404


def test_the_old_build_routes_are_gone(client, backend, monkeypatch):
    fake(backend, monkeypatch)
    for method, path in (("post", "/admin/api/lakes/upload"), ("get", "/admin/api/lakes/targets"), ("post", "/admin/api/lakes/jobs")):
        assert getattr(client, method)(path).status_code in (404, 405), path


def test_figure_of_names_the_table_by_its_folder_and_derives_the_root():
    f = figure_of(TABLE)
    assert (f["table"], f["root"], f["size"]) == ("book/deal", "/srv/lakes/demo", "3.0 MB")
    assert "table" not in figure_of({**TABLE, "location": "s3://bucket/deal", "folder": None, "domain": None})      # an object store: no folder table



def test_a_tables_page_shows_its_commits_protocol_and_properties_as_the_server_read_them(client, backend, monkeypatch):
    """Delta commits, protocol and properties are the server's answer (Drishti Lake's table log); the console only lays them out."""
    fake(backend, monkeypatch)
    t = client.get("/admin/lakes/table", params={"lake": "demo", "table": "book.deal"}).text
    assert "data-lt-commits" in t and "data-lt-protocol" in t and "data-lt-properties" in t
    commits = t[t.index("data-lt-commits"):t.index("data-lt-protocol")]
    assert commits.index(">3<") < commits.index(">2<")                                  # newest first, as the server sent them
    assert "WRITE" in commits and "OPTIMIZE" in commits and "numOutputRows" in commits and "Drishti Lake 0.9.3" in commits
    proto = t[t.index("data-lt-protocol"):t.index("data-lt-properties")]
    assert "appendOnly" in proto and "Delta protocol 1/2" in proto
    props = t[t.index("data-lt-properties"):]
    assert "delta.logRetentionDuration" in props and "interval 30 days" in props


def test_a_store_without_a_table_log_says_so_in_words_not_with_an_empty_grid(client, backend, monkeypatch):
    files = {**DETAIL, "history": [], "properties": {}, "protocol": {"applicable": False, "words": "the files store keeps no protocol"}}
    fake(backend, monkeypatch, detail=files)
    t = client.get("/admin/lakes/table", params={"lake": "demo", "table": "book.deal"}).text
    assert "the files store keeps no protocol" in t and "No commits" in t and "No table properties" in t


def test_the_lakes_page_says_in_words_when_the_server_has_lake_maintenance_off(client, backend, monkeypatch):
    fake(backend, monkeypatch)
    was = backend.admin

    async def admin(method, path, ident, body=None, **kw):
        if path == "/lakes/maintenance":
            raise BackendError(503, "DRS-5062", "lake maintenance is off: no tools/lake/maintapi.py")
        return await was(method, path, ident, body, **kw)
    monkeypatch.setattr(backend, "admin", admin)
    t = client.get("/admin/lakes").text
    assert "Lake maintenance is off on the server" in t and "no tools/lake/maintapi.py" in t and "drishti_admin-lake-maintain.js" not in t


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
