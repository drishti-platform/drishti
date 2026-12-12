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

"""The loading step of tools/bench/schemagen.py for a benchmark that reads Parquet (the engines' direct lake route): the generator's JSON Lines
file becomes one zstd Parquet file, the column types those of the schema (int64, float64, string, date32, timestamp[us, UTC], bool).
Generating (JSON Lines, schemagen.py) and loading (this file) stay separate steps. Needs pyarrow (the console's environment)."""
from __future__ import annotations

import sys
from datetime import date, datetime
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import schemagen  # noqa: E402

BATCH = 100_000


def arrow_type(pa, t: str):
    return {"int": pa.int64(), "float": pa.float64(), "str": pa.string(), "date": pa.date32(), "ts": pa.timestamp("us", tz="UTC"),
            "bool": pa.bool_()}[t]


def _value(t: str, v):
    if v is None:
        return None
    if t == "date":
        return date.fromisoformat(v)
    if t == "ts":
        return datetime.fromisoformat(v)
    return v


def convert(schema, kind: str, src: Path, dst: Path, batch: int = BATCH) -> int:
    """src (a .jsonl or .jsonl.gz of the kind) as one Parquet file dst, a batch of rows at a time; returns the rows."""
    import pyarrow as pa
    import pyarrow.parquet as pq
    cols = schema.kinds[kind].columns
    arrow = pa.schema([(c.name, arrow_type(pa, c.type)) for c in cols])
    n, buf = 0, []
    with pq.ParquetWriter(str(dst), arrow, compression="zstd") as w:
        def flush():
            w.write_table(pa.table({c.name: [_value(c.type, r[c.name]) for r in buf] for c in cols}, schema=arrow))
        for r in schemagen.read_jsonl(src):
            buf.append(r)
            n += 1
            if len(buf) >= batch:
                flush()
                buf = []
        if buf:
            flush()
    return n
