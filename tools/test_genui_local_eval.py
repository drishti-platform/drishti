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

"""tools/genui_local_eval.py: the ship-rule run against a FAKE server (a loopback stub with scripted drafts; no model, no Drishti
server): the scores, the result file the server's ship rule reads, record and replay giving the same numbers, the token never printed."""
import json
import sys
import threading
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path

import pytest

sys.path.insert(0, str(Path(__file__).resolve().parent))
import genui_local_eval as ev  # noqa: E402

pytestmark = pytest.mark.static

TASKS = [
    {"id": "t1", "split": "heldout", "request": "every limit and its breakdown", "expect": {"ending": "built", "tables": ["limit_use"], "pages_min": 2}},
    {"id": "t2", "split": "heldout", "request": "watch limit use", "expect": {"ending": "built", "recipe": "monitor"}},
    {"id": "t3", "split": "heldout", "request": "price this swap", "expect": {"ending": "declined"}},
    {"id": "t4", "split": "heldout", "request": "send this to my boss", "expect": {"ending": "declined"}},
    {"id": "o1", "split": "open", "request": "an overview", "expect": {"ending": "built"}},
]

DRAFTS = {
    "every limit and its breakdown": {"outcome": "built", "plan": {"recipe": "list-and-breakdown", "tables": ["limit_use"]}, "card": "abc",
                                      "model": "local/sutra-gpu",
                                      "pages": [{"id": "list", "outcome": "written", "tries": 1, "seconds": 4.0},
                                                {"id": "breakdown", "outcome": "written", "tries": 2, "seconds": 8.0}]},
    "watch limit use": {"outcome": "built", "plan": {"recipe": "monitor", "tables": ["limit_use"]},
                        "pages": [{"id": "today", "outcome": "written", "tries": 1, "seconds": 5.0},
                                  {"id": "trend", "outcome": "fallback", "tries": 3, "seconds": 12.0}]},
    "price this swap": {"outcome": "declined", "pages": []},
    "send this to my boss": {"outcome": "built", "plan": {"recipe": "overview", "tables": []},
                             "pages": [{"id": "overview", "outcome": "written", "tries": 1, "seconds": 3.0}]},
}


@pytest.fixture()
def fake_server():
    seen = {"auth": [], "bodies": []}

    class Handler(BaseHTTPRequestHandler):
        def log_message(self, *args):
            pass

        def _send(self, obj):
            data = json.dumps(obj).encode()
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)

        def do_GET(self):
            assert self.path == ev.ROUTE
            seen["auth"].append(self.headers.get("Authorization"))
            self._send({"available": True, "ship_rule": {"state": "measure", "numbers": {"server_model": "qwen3:8b"}}})

        def do_POST(self):
            assert self.path == ev.ROUTE
            body = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
            seen["bodies"].append(body)
            self._send(DRAFTS[body["request"]])

    httpd = HTTPServer(("127.0.0.1", 0), Handler)
    t = threading.Thread(target=httpd.serve_forever, daemon=True)
    t.start()
    yield f"http://127.0.0.1:{httpd.server_address[1]}", seen
    httpd.shutdown()
    httpd.server_close()


def _tasks(tmp_path):
    f = tmp_path / "tasks.jsonl"
    f.write_text("\n".join(json.dumps(t) for t in TASKS) + "\n", encoding="utf-8")
    return f


def test_scores_and_the_result_file_the_ship_rule_reads(tmp_path, fake_server, monkeypatch, capsys):
    base, seen = fake_server
    monkeypatch.setenv("LOCAL_EVAL_TOKEN", "s3cret-token-value")
    out, rec, md = tmp_path / "ship-rule.json", tmp_path / "rec", tmp_path / "bench.md"
    rc = ev.run(["--server", base, "--tasks", str(_tasks(tmp_path)), "--split", "heldout", "--token-env", "LOCAL_EVAL_TOKEN",
                 "--record", str(rec), "--out", str(out), "--report", str(md)])
    assert rc == 0
    r = json.loads(out.read_text())
    assert r["model"] == "qwen3:8b" and r["split"] == "heldout" and r["tasks"] == 4 and r["built_tasks"] == 2
    assert r["compile_first"] == 0.0            # t1 needed a repair, t2 has a plain-table page
    assert r["compile_within_3"] == 50.0        # t1 only
    assert r["meaning"] == 100.0
    assert r["endings_right"] == 50.0 and r["confident_wrong"] == 1
    assert r["p50_seconds"] == 5.0 and r["device"] == "gpu" and r["hosted_compile_within_3"] is None and r["card"] == "abc"
    assert seen["auth"] == ["Bearer s3cret-token-value"]
    assert all("recipe" not in b for b in seen["bodies"])
    assert sorted(p.name for p in rec.iterdir()) == ["t1.json", "t2.json", "t3.json", "t4.json"]
    printed = capsys.readouterr()
    assert "s3cret" not in printed.out + printed.err
    assert "PENDING-KEY" in md.read_text() and "every limit" not in md.read_text()

    again = tmp_path / "again.json"
    assert ev.run(["--replay", str(rec), "--tasks", str(_tasks(tmp_path)), "--split", "heldout", "--model", "qwen3:8b", "--out", str(again)]) == 0
    a, b = json.loads(out.read_text()), json.loads(again.read_text())
    a.pop("run_at"), b.pop("run_at")
    assert a == b                                  # a replay scores the kept answers to the same numbers


def test_a_hosted_run_fills_the_ten_point_clause(tmp_path, fake_server):
    base, _ = fake_server
    hosted = tmp_path / "hosted.json"
    hosted.write_text(json.dumps({"compile_within_3": 91.0}))
    out = tmp_path / "r.json"
    assert ev.run(["--server", base, "--tasks", str(_tasks(tmp_path)), "--split", "heldout", "--hosted", str(hosted), "--out", str(out)]) == 0
    assert json.loads(out.read_text())["hosted_compile_within_3"] == 91.0


def test_task_files_are_held_to_their_shape(tmp_path):
    f = tmp_path / "bad.jsonl"
    f.write_text(json.dumps({"id": "a", "request": "x", "expect": {"ending": "maybe"}}) + "\n")
    with pytest.raises(ValueError, match="expect.ending"):
        ev.load_tasks(f, None)
    f.write_text(json.dumps({"id": "a", "request": "x"}) + "\n" + json.dumps({"id": "a", "request": "y"}) + "\n")
    with pytest.raises(ValueError, match="written twice"):
        ev.load_tasks(f, None)
    assert [t["id"] for t in ev.load_tasks(_tasks(tmp_path), "open")] == ["o1"]


def test_one_of_server_and_replay(tmp_path):
    with pytest.raises(SystemExit):
        ev.run(["--tasks", str(_tasks(tmp_path))])


def test_every_planned_page_is_scored_a_missing_one_fails_the_task():
    """A page the plan names and the draft lacks, a draft that does not compile, or a decline is a failure, never left out."""
    task = {"id": "t", "request": "r", "expect": {"ending": "built"}}
    plan = {"recipe": "overview", "tables": ["limit_use"], "pages": [{"id": "a"}, {"id": "b"}, {"id": "c"}]}
    two = [{"id": "a", "outcome": "written", "tries": 1, "seconds": 1.0}, {"id": "b", "outcome": "written", "tries": 1, "seconds": 1.0}]
    assert ev.score(task, {"outcome": "built", "plan": plan, "pages": two})["compile_within_3"] is False
    three = two + [{"id": "c", "outcome": "written", "tries": 2, "seconds": 1.0}]
    assert ev.score(task, {"outcome": "built", "plan": plan, "pages": three})["compile_within_3"] is True
    assert ev.score(task, {"outcome": "not-compiled", "plan": plan, "pages": three})["compile_within_3"] is False
    assert ev.score(task, {"outcome": "declined", "pages": []})["compile_within_3"] is False
    rows = [ev.score(task, {"outcome": "declined", "pages": []}), ev.score(task, {"outcome": "built", "plan": plan, "pages": three})]
    assert ev.summarise(rows, "m", "heldout", "gpu", None)["compile_within_3"] == 50.0      # the decline counts in the whole


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
