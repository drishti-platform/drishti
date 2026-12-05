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

"""No risk maths in the browser (owner rule: the server computes every risk number; the console only displays).

Calc's folder static/calc/ holds the Python runtime's modules only: drishti.py and drishti_bi.py (they ask the server) and
drishti_quant.py (the snippets' pricing maths and, until the market-risk engine serves them, the three VaR functions and Kupiec; test_quant.py allows those names only).
Console JS must not carry a risk formula, and the risk statistics Calc uses are the server's (drishti.stats)."""
import re
from pathlib import Path

WEB = Path(__file__).resolve().parents[1] / "web" / "static"
ALLOWED = {"drishti.py", "drishti_bi.py", "drishti_quant.py"}
RISK_NAMES = re.compile(r"\b(?:def\s+|function\s+)(historical_var|expected_shortfall|parametric_var|kupiec_pof|max_drawdown|"
                        r"frtb_bucket_charge|frtb_across_buckets|hhi|sharpe|histVar|expectedShortfall|kupiec)\b", re.I)


def test_the_calc_folder_holds_only_the_runtime_modules():
    assert {p.name for p in (WEB / "calc").iterdir() if p.is_file()} == ALLOWED


def test_quant_defines_no_risk_function_but_the_var_ones():
    defs = set(re.findall(r"^def (\w+)", (WEB / "calc" / "drishti_quant.py").read_text(encoding="utf-8"), re.M))
    assert {"historical_var", "expected_shortfall", "parametric_var", "kupiec_pof"} <= defs
    assert not defs & {"max_drawdown", "sharpe", "hhi", "frtb_bucket_charge", "frtb_across_buckets"}


def test_no_console_javascript_or_python_module_computes_risk():
    for f in [*(WEB / "js").glob("*.js"), WEB / "calc" / "drishti.py", WEB / "calc" / "drishti_bi.py"]:
        for n, line in enumerate(f.read_text(encoding="utf-8").splitlines(), 1):
            assert not RISK_NAMES.search(line), f"{f.name}:{n}: {line.strip()}"


def test_calc_asks_the_server_for_its_statistics():
    py = (WEB / "calc" / "drishti.py").read_text(encoding="utf-8")
    js = (WEB / "js" / "drishti_calc.js").read_text(encoding="utf-8")
    assert "def stats(" in py and "async def stats_async(" in py
    assert "/api/calc/stats/" in js
    assert "kupiec" not in py.lower().split("def stats(")[1].split("async def stats_async")[0]


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
