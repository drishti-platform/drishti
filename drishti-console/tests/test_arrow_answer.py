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

"""Arrow to the browser (DATA_GUIDE.md › Data formats, section 6; docs/architecture/DATA_ARCHITECTURE.md decided 5), the console's part (core/arrow_answer.py):
the server's stream (written here as the server writes it, tests/arrow_server_stream.py) reads back as the very JSON answer (nulls, dates
as text, decimals, integers past 2^53, unicode, a key left out of some records, repeated text as a dictionary); and the negotiation: Accept
names the Arrow stream, the server's Arrow is passed through as it came, a JSON answer goes as JSON (the console writes no Arrow), and
every old client gets JSON."""
import json
from pathlib import Path

import pytest

pa = pytest.importorskip("pyarrow")

from core import arrow_answer  # noqa: E402
from arrow_server_stream import server_stream  # noqa: E402

MEDIA = arrow_answer.MEDIA


def bi_answer(n=40):
    rows = [[f"T-{i}", None if i % 7 == 3 else ["DESK-FX", "DESK-FI", "Zürich ✓"][i % 3], "2026-10-08", i * 1.25 - 3.1, 9_007_199_254_740_000 + i if i == 5 else i]
            for i in range(n)]
    return {"columns": [{"name": "id", "type": "string"}, {"name": "desk", "type": "string"}, {"name": "day", "type": "string"},
                        {"name": "mtm", "type": "decimal"}, {"name": "n", "type": "integer"}],
            "rows": rows, "rowCount": n, "meta": {"layer": "base", "masked": []}, "totals": [{"by": [], "rows": [[1.5]]}]}


def test_a_bi_answer_reads_back_cell_for_cell_with_dictionaries():
    a = bi_answer()
    b = server_stream(a, "rows", "rows")
    t = pa.ipc.open_stream(b).read_all()
    assert pa.types.is_dictionary(t.schema.field("desk").type) and pa.types.is_dictionary(t.schema.field("day").type)
    assert pa.types.is_string(t.schema.field("id").type)                   # unique text stays plain
    assert arrow_answer.decode(b) == a


def test_records_keep_a_key_left_out_apart_from_a_null_and_arrays_round_trip():
    a = {"var": 1.2e6, "rows": [{"rank": 1, "date": "2020-03-16", "pnl": -1250000.5, "from": "Rates", "marginalPer1m": None, "partial": True},
                                {"rank": 2, "date": "2020-03-12", "pnl": -980000.0, "marginalPer1m": 12.5, "partial": False}]}
    back = arrow_answer.decode(server_stream(a, "records", "rows"))
    assert back == a and "from" not in back["rows"][1]
    p = {"var": 10.0, "series": [-5, 7, 0, 4_000_000_000], "scenarioDates": ["2024-01-02", "2024-01-03", "2024-01-04", "2024-01-05"], "rows": [{"rank": 1}]}
    assert arrow_answer.decode(server_stream(p, "arrays", "series,scenarioDates")) == p


@pytest.mark.parametrize("answer,shape,at", [
    ({"columns": [{"name": "ok"}], "rows": [[True], ["yes"]]}, "rows", "rows"),           # a boolean beside text
    ({"columns": [{"name": "x"}], "rows": [["a"], [1]]}, "rows", "rows"),                  # text and numbers in one column
    ({"columns": [{"name": "x"}], "rows": [[float("nan")]]}, "rows", "rows"),
    ({"columns": [{"name": "x"}], "rows": [[{"a": 1}]]}, "rows", "rows"),                  # an object
    ({"rows": [{"a": None}, {"b": 1}]}, "records", "rows"),                                # a null and a key left out, both
    ({"series": [1], "scenarioDates": ["a", "b"]}, "arrays", "series,scenarioDates"),     # arrays of different lengths
])
def test_what_arrow_is_not_written_with_goes_as_json(answer, shape, at):
    assert server_stream(answer, shape, at) is None
    assert not hasattr(arrow_answer, "encode"), "the console writes no Arrow from JSON"


def test_the_servers_stream_reads_the_same_here():
    """The server's ArrowAnswersTest leaves its stream in kernel/drishti-server/target (dictionaries written by ArrowIpcWriter): pyarrow reads it."""
    sample = Path(__file__).resolve().parents[2] / "kernel/drishti-server" / "target" / "arrow-answers-sample.arrow"
    if not sample.exists():
        pytest.skip("run the server's ArrowAnswersTest first")
    back = arrow_answer.decode(sample.read_bytes())
    assert len(back["rows"]) == 40 and back["rows"][2][1] == "Zürich ✓" and back["rows"][3][1] is None and back["rows"][1][3] == 1.25
    assert [r[5] for r in back["rows"][:5]] == [True, False, True, False, None]


# ---- negotiation --------------------------------------------------------------------------------------------------------------

class _Headers(dict):
    def get(self, k, d=None):
        return super().get(k.lower(), d)


def test_a_modules_tables_are_negotiated(client, backend, monkeypatch, tmp_path):
    """Through a module's API proxy: the browser's Accept goes to the server as it came and the server's answer comes back as it
    came, Arrow bytes or JSON, whichever the server chose; the console writes no Arrow."""
    from module_api_fake import Calls, Upstream, host_reports
    host_reports(client.app, monkeypatch, tmp_path)
    contrib = {"var": 12.0, "rows": [{"key": "T-1", "componentVar": 4.5, "partial": False}, {"key": "T-2", "componentVar": 7.5, "partial": True}]}
    calls = Calls(backend, monkeypatch, answer=lambda m, p: Upstream(json.dumps(contrib).encode()))        # the server answered JSON: it goes as JSON
    url = "/m/reports/api/scope/contributions?scope=BANK&by=trade"
    r = client.get(url, headers={"Accept": MEDIA + ", application/json;q=0.9"})
    assert r.headers["content-type"].startswith("application/json") and r.json() == contrib
    assert calls.last()[1] == "/reports/scope/contributions" and calls.last()[5]["Accept"] == MEDIA + ", application/json;q=0.9"
    r = client.get(url, headers={"Accept": "application/json"})
    assert r.headers["content-type"].startswith("application/json") and r.json() == contrib and calls.last()[5]["Accept"] == "application/json"

    stream = server_stream(contrib, "records", "rows")
    calls.answer = lambda m, p: Upstream(stream, media=MEDIA)
    r = client.get(url, headers={"Accept": MEDIA})
    assert r.headers["content-type"] == MEDIA and r.content == stream                                   # the server's bytes as they came

    mixed = json.dumps({"rows": [{"x": "a"}, {"x": 1}]}).encode()
    calls.answer = lambda m, p: Upstream(mixed)
    r = client.get(url, headers={"Accept": MEDIA})
    assert r.headers["content-type"].startswith("application/json") and r.json() == {"rows": [{"x": "a"}, {"x": 1}]}


def test_a_visual_is_negotiated_on_both_bi_paths(client, backend, monkeypatch):
    a = bi_answer(20)
    calls = []

    async def bi_accepting(path, ident, body, accept, wait=None, **params):
        calls.append(("sync", path, accept))
        return server_stream(a, "rows", "rows"), _Headers({"content-type": MEDIA})

    async def bi_async(method, path, ident, body, prefer, wait=None, **params):
        calls.append(("run", path))
        return 200, {"run": {"id": "R-1", "title": "Zürich"}, "answer": a}

    async def bi(method, path, ident, body=None, wait=None, **params):
        calls.append(("json", path))
        return a
    monkeypatch.setattr(backend, "bi_accepting", bi_accepting, raising=False)
    monkeypatch.setattr(backend, "bi_async", bi_async, raising=False)
    monkeypatch.setattr(backend, "bi", bi, raising=False)
    body = {"page": "p", "visual": "v", "state": {}}
    r = client.post("/bi/api/reports/file:report:x/query", json=body, headers={"Accept": MEDIA})
    assert r.headers["content-type"] == MEDIA and arrow_answer.decode(r.content) == a and calls[-1][0] == "sync"
    r = client.post("/bi/api/reports/file:report:x/query", json=body, headers={"Accept": MEDIA, "Prefer": "respond-async, wait=2"})
    assert r.headers["content-type"].startswith("application/json") and calls[-1][0] == "run"            # a run's answer: JSON as it came
    assert r.json() == {"run": {"id": "R-1", "title": "Zürich"}, "answer": a}
    r = client.post("/bi/api/reports/file:report:x/query", json=body, headers={"Accept": "application/json"})
    assert r.json() == a and calls[-1][0] == "json"                                                    # an old client: JSON, as before



def _two_batches():
    import io
    t = pa.table({"n": pa.array(list(range(10)) + [4294967295], pa.int64())})
    sink = io.BytesIO()
    with pa.ipc.new_stream(sink, t.schema) as w:
        w.write_table(t.slice(0, 5))
        w.write_table(t.slice(5))
    return sink.getvalue()


def test_a_stream_is_whole_only_with_its_end_marker_and_every_cut_is_not():
    """The framing is walked, never the last eight bytes compared: cut at every byte, at each message boundary and inside each message, a
    stream is not whole; the cut right after a batch whose last value is the int64 4294967295 ends in the marker's bytes and is not whole."""
    b = _two_batches()
    assert arrow_answer.whole(b)
    assert [c for c in range(len(b)) if arrow_answer.whole(b[:c])] == []
    eos = b"\xff\xff\xff\xff\x00\x00\x00\x00"
    assert b[-16:-8] == eos and not arrow_answer.whole(b[:-8])            # the batch ends in the marker's bytes
    assert not arrow_answer.whole(b + eos) and not arrow_answer.whole(eos) and not arrow_answer.whole(b"") and not arrow_answer.whole(None)
    f = arrow_answer.Framing()
    for i in range(0, len(b), 3):
        f.feed(b[i:i + 3])
    assert f.whole()
    assert arrow_answer.whole(server_stream(bi_answer(0), "rows", "rows")) and arrow_answer.whole(server_stream(bi_answer(70), "rows", "rows"))


def test_a_cut_stream_is_never_passed_on_as_a_shorter_table(client, backend, monkeypatch, tmp_path):
    """The BI paths answer 503 DRS-1032 in words for a cut stream; a module's API proxy breaks the answer off."""
    whole_stream = server_stream(bi_answer(20), "rows", "rows")
    cut = whole_stream[:-8]

    async def bi_accepting(path, ident, body, accept, wait=None, **params):
        return cut, _Headers({"content-type": MEDIA})

    async def bi_arrow(path, ident, body, wait=None, **params):
        return cut, _Headers({"content-type": MEDIA, "x-bi-rows": "20"})
    monkeypatch.setattr(backend, "bi_accepting", bi_accepting, raising=False)
    monkeypatch.setattr(backend, "bi_arrow", bi_arrow, raising=False)
    body = {"page": "p", "visual": "v", "state": {}}
    for url in ("/bi/api/reports/file:report:x/query", "/bi/api/reports/file:report:x/query?format=arrow"):
        r = client.post(url, json=body, headers={"Accept": MEDIA})
        assert r.status_code == 503 and r.json()["code"] == "DRS-1032" and MEDIA not in r.headers["content-type"], url

    from module_api_fake import Calls, Upstream, host_reports
    host_reports(client.app, monkeypatch, tmp_path)
    calls = Calls(backend, monkeypatch, answer=lambda m, p: Upstream(cut, media=MEDIA))
    url = "/m/reports/api/scope/contributions?scope=BANK&by=trade"
    try:
        r = client.get(url, headers={"Accept": MEDIA})
    except Exception as e:                                                  # broken off: the caller is told
        assert "end-of-stream" in str(e)
    else:
        assert not arrow_answer.whole(r.content)
    calls.answer = lambda m, p: Upstream(whole_stream, media=MEDIA)
    assert client.get(url, headers={"Accept": MEDIA}).content == whole_stream


def test_the_notebook_refuses_a_cut_stream():
    from core.notebook import NotebookError, from_arrow
    b = _two_batches()
    assert from_arrow(b, 100).total == 11
    with pytest.raises(NotebookError) as e:
        from_arrow(b[:-8], 100)
    assert e.value.code == "DRS-1032" and e.value.status == 503

# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
