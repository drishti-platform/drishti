#!/usr/bin/env python3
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

"""tools/bench/schemagen.py without a server and with at most 10,000 rows: the same seed makes the same bytes (and another seed does not), days
can be made in any order, every value has its column's type, keys are unique and relations hold (and a broken one is found), row counts,
the output folder is named and outside the repository, an expression may call only what the schema format allows, the workplan schema is
neutral, and the Parquet step (where pyarrow is present)."""
import copy
import gzip
import hashlib
import json
import sys
import tempfile
import unittest
from datetime import date
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import schemagen as sg  # noqa: E402

SMALL = {"vendors": 40, "projects": 12}
DAY = date(2026, 10, 30)


def digest(paths) -> str:
    h = hashlib.sha256()
    for p in sorted(paths):
        h.update(Path(p).name.encode())
        h.update(Path(p).read_bytes())
    return h.hexdigest()


class SchemagenTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.schema = sg.load("workplan")

    def make(self, d, **kw):
        args = dict(days=3, rows_per_day=100, params=SMALL, log=lambda *_: None)
        args.update(kw)
        return sg.generate(self.schema, Path(d), **args)

    def test_the_same_seed_makes_the_same_bytes_and_another_seed_does_not(self):
        with tempfile.TemporaryDirectory() as a, tempfile.TemporaryDirectory() as b, tempfile.TemporaryDirectory() as c:
            ma, mb, mc = self.make(a, seed=5), self.make(b, seed=5), self.make(c, seed=6)
            files = lambda m: [f for v in m.values() for f in v["files"]]
            self.assertEqual(digest(files(ma)), digest(files(mb)))
            self.assertNotEqual(digest(files(ma)), digest(files(mc)))

    def test_a_day_is_its_own_seed_so_days_can_be_made_in_any_order(self):
        one = list(self.schema.rows("task", seed=3, day=DAY, start=500, count=20, params=SMALL))
        sg_rows = self.schema.rows
        list(sg_rows("task", seed=3, day=date(2026, 10, 29), start=0, count=50, params=SMALL))     # another day first
        self.assertEqual(one, list(sg_rows("task", seed=3, day=DAY, start=500, count=20, params=SMALL)))
        self.assertNotEqual(one[0]["TASK_ID"], list(sg_rows("task", seed=3, day=DAY, start=0, count=1, params=SMALL))[0]["TASK_ID"])

    def test_every_value_has_the_type_of_its_column_and_dates_are_iso(self):
        checks = {"str": str, "int": int, "float": (int, float), "date": str, "ts": str, "bool": bool}
        for name, kind in self.schema.kinds.items():
            rows = list(self.schema.rows(name, seed=1, day=DAY if kind.daily else None, count=30 if kind.daily else None, params=SMALL))
            self.assertEqual(len(rows), 30 if kind.daily else self.schema.row_count(name, SMALL))
            for r in rows:
                self.assertEqual(list(r), kind.column_names())
                for c in kind.columns:
                    self.assertIsInstance(r[c.name], checks[c.type], f"{name}.{c.name}")
                    self.assertFalse(isinstance(r[c.name], bool) and c.type != "bool")
                    if c.type == "date":
                        date.fromisoformat(r[c.name])

    def test_a_value_of_the_wrong_type_is_refused_with_the_field_and_the_row(self):
        doc = copy.deepcopy(json.loads(Path(self.schema.source).read_text(encoding="utf-8")))
        doc["kinds"]["team"]["columns"][0]["type"] = "int"
        bad = sg.load(doc)
        with self.assertRaises(sg.SchemaError) as e:
            list(bad.rows("team", params=SMALL))
        self.assertIn("kinds.team.TEAM_ID", str(e.exception))
        self.assertIn("row 0", str(e.exception))

    def test_row_counts_keys_and_relations(self):
        with tempfile.TemporaryDirectory() as d:
            made = self.make(d, kinds=["team", "vendor", "project", "task"])
            self.assertEqual(made["team"]["rows"], 12)
            self.assertEqual(made["vendor"]["rows"], 40)
            self.assertEqual(made["project"]["rows"], 12)
            self.assertEqual(made["task"]["rows"], 300)                      # 3 days of 100
            self.assertEqual(len(made["task"]["files"]), 3)
            self.assertEqual(sorted(Path(f).name for f in made["task"]["files"]),
                             ["bench_task.2026-10-28.jsonl", "bench_task.2026-10-29.jsonl", "bench_task.2026-10-30.jsonl"])
            self.assertEqual(sg.check_relations(self.schema, made), [])
            ids = [r["TASK_ID"] for f in made["task"]["files"] for r in sg.read_jsonl(f)]
            self.assertEqual(len(set(ids)), 300, "ids do not repeat across days")

    def test_a_relation_that_does_not_hold_and_a_repeated_key_are_found(self):
        with tempfile.TemporaryDirectory() as d:
            made = self.make(d, kinds=["vendor", "team", "project", "task"])
            vendors = Path(made["vendor"]["files"][0])
            kept = vendors.read_text(encoding="utf-8").splitlines()[:5]
            vendors.write_text("\n".join(kept + [kept[0]]) + "\n", encoding="utf-8")        # a repeated key; most vendors gone
            problems = sg.check_relations(self.schema, made)
            self.assertTrue(any("VENDOR_ID" in p and "repeats" in p for p in problems))
            self.assertTrue(any("task.VENDOR -> vendor.VENDOR_ID" in p and "not found" in p for p in problems))

    def test_gzip_files_hold_the_same_lines(self):
        with tempfile.TemporaryDirectory() as a, tempfile.TemporaryDirectory() as b:
            plain, zipped = self.make(a, kinds=["task"], days=1), self.make(b, kinds=["task"], days=1, gz=True)
            self.assertTrue(zipped["task"]["files"][0].endswith(".jsonl.gz"))
            self.assertEqual(Path(plain["task"]["files"][0]).read_text(encoding="utf-8"),
                             gzip.open(zipped["task"]["files"][0], "rt", encoding="utf-8").read())

    def test_the_output_folder_is_named_and_not_inside_the_repository(self):
        with self.assertRaises(SystemExit) as e:
            sg.check_out_dir(None)
        self.assertIn("name the output folder", str(e.exception))
        with self.assertRaises(SystemExit) as e:
            sg.check_out_dir(sg.ROOT / "data" / "bench")
        self.assertIn("inside the repository", str(e.exception))
        with self.assertRaises(SystemExit):
            sg.main(["generate", "--schema", "workplan"])                      # --out is required: no default folder
        with tempfile.TemporaryDirectory() as d:
            out = Path(d) / "made" / "here"
            self.assertEqual(sg.main(["generate", "--schema", "workplan", "--out", str(out), "--kinds", "team,vendor,project", "--check",
                                      "--param", "vendors=30", "--param", "projects=8"]), 0)
            self.assertEqual(sorted(p.name for p in out.iterdir()), ["bench_project.jsonl", "bench_team.jsonl", "bench_vendor.jsonl"])

    def test_an_expression_may_call_only_the_functions_the_format_allows(self):
        def schema_with(gen):
            doc = {"schema_format": 1, "schema": "t", "kinds": {"k": {"rows": "3", "columns": [{"name": "A", "type": "str", "gen": gen}]}}}
            return sg.load(doc)
        for gen in ("open('x')", "__import__('os')", "'a'.upper()", "[x for x in (1, 2)]", "unknown + 1", "lambda: 1", "i.__class__"):
            with self.assertRaises(sg.SchemaError, msg=gen):
                schema_with(gen)
        self.assertEqual([r["A"] for r in schema_with("f'K{i:02d}'").rows("k")], ["K00", "K01", "K02"])
        doc = {"schema_format": 1, "kinds": {"k": {"rows": "3", "key": "NOPE", "columns": [{"name": "A", "type": "int", "gen": "i"}]}}}
        with self.assertRaises(sg.SchemaError):
            sg.load(doc)

    def test_a_field_that_draws_on_a_condition_draws_only_then(self):
        doc = {"schema_format": 1, "kinds": {"k": {"rows": "200", "columns": [
            {"name": "FLAG", "type": "bool", "gen": "i % 2 == 0"},
            {"name": "X", "type": "float", "gen": "round(uniform(0, 1), 3) if FLAG else 0.0"},
            {"name": "Y", "type": "float", "gen": "round(uniform(0, 1), 3)"}]}}}
        a = list(sg.load(doc).rows("k", seed=1))
        b = list(sg.load(doc).rows("k", seed=1))
        self.assertEqual(a, b)
        self.assertTrue(all(r["X"] == 0.0 for r in a if not r["FLAG"]))

    def test_the_workplan_schema_names_no_domain_but_work(self):
        text = Path(self.schema.source).read_text(encoding="utf-8").lower()
        for word in ("trade", "notional", "counterpart", "desk", "book", "dv01", "pnl", "mtm", "murex", "endur"):
            self.assertNotIn(word, text)
        self.assertEqual(set(self.schema.kinds), {"team", "vendor", "project", "task"})

    def test_a_small_run_of_the_workplan_schema_ten_thousand_rows(self):
        with tempfile.TemporaryDirectory() as d:
            made = sg.generate(self.schema, Path(d), kinds=["task"], days=5, rows_per_day=2_000, log=lambda *_: None)
            self.assertEqual(made["task"]["rows"], 10_000)
            first = next(sg.read_jsonl(made["task"]["files"][0]))
            self.assertEqual(len(first), 40)

    def test_parquet_has_the_types_of_the_schema(self):
        try:
            import pyarrow.parquet as pq
        except ImportError:
            self.skipTest("pyarrow is not in this interpreter")
        import schemagen_parquet
        with tempfile.TemporaryDirectory() as d:
            made = self.make(d, kinds=["task"], days=1, rows_per_day=250)
            src = Path(made["task"]["files"][0])
            dst = Path(d) / "task.parquet"
            self.assertEqual(schemagen_parquet.convert(self.schema, "task", src, dst, batch=100), 250)
            t = pq.read_table(dst)
            self.assertEqual(t.num_rows, 250)
            self.assertEqual(t.column_names, self.schema.kinds["task"].column_names())
            self.assertEqual(str(t.schema.field("BUSINESS_DATE").type), "date32[day]")
            self.assertEqual(str(t.schema.field("ESTIMATE").type), "double")
            self.assertEqual(str(t.schema.field("UNITS").type), "int64")
            self.assertEqual(t.column("TASK_ID")[0].as_py(), "WK-0000000000")


if __name__ == "__main__":
    unittest.main()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
