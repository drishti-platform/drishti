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

"""A test engine that answers one table of many rows (more than one record batch of 65,536 rows), so the host's reader is seen to take every batch."""
from __future__ import annotations

from drishti_engine_python import Engine, Result


class BigEngine(Engine):
    kinds = ("big",)
    version = "test"

    def compute(self, req, inputs, progress):
        import pyarrow as pa
        n = int(req.param("rows", 150000))
        return Result(rows=[{"rows": n}], tables={"big": pa.table({"I": pa.array(range(n), pa.int64()), "X": pa.array([i * 0.5 for i in range(n)], pa.float64())})})
