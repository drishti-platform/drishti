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


"""path-sum: the sum and the worst of a book's P&L strips, with pyarrow.compute only."""

import pyarrow as pa
import pyarrow.compute as pc

from drishti_engine_python import function


@function(name="path-sum", version=1, pure=True)
def path_sum(ctx, values):
    """One row: SUM and WORST (the smallest) of the PNL column; empty input gives nulls."""
    pnl = values["PNL"]
    return pa.table({"SUM": pa.array([pc.sum(pnl).as_py()], pa.float64()), "WORST": pa.array([pc.min(pnl).as_py()], pa.float64())})
