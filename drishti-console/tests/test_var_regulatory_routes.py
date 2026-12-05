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

"""Regulatory VaR's screens (plugins/banking/routes/var_regulatory_routes.py; VAR_GUIDE.md sections 18.10, 18.11 and 18.14): the commands VAR <scope> BACKTEST,
VAR <scope> STATS <period> and VAR REPORT <report> <period> open their pages; the pages are shells; their JSON and files are the module's API
(tests/test_module_api_proxy.py: the report and period grammar, the narrative's size)."""
from plugins.banking.routes.var_routes import var_command
from plugins.banking.routes.var_regulatory_routes import regulatory_command


def test_the_commands_open_their_pages():
    assert var_command("VAR BANK BACKTEST".split(), "asha") == "/var/backtesting?scope=BANK"
    assert var_command("VAR DESK RATES BACKTEST <GO>".split(), "asha") == "/var/backtesting?scope=DESK%3ARATES"
    assert var_command("VAR NODE MGMT~DIV-MARKETS BACKTEST".split(), "asha") == "/var/backtesting?scope=NODE%3AMGMT~DIV-MARKETS"
    assert var_command("VAR BANK STATS FY2026".split(), "asha") == "/var/statistics?scope=BANK&period=FY2026"
    assert var_command("var bank stats fy2026q1".split(), "asha") == "/var/statistics?scope=BANK&period=FY2026Q1"
    assert var_command("VAR REPORT annual-report-var FY2026".split(), "asha") == "/var/reports/annual-report-var?period=FY2026"
    assert var_command("VAR REPORTS".split(), "asha") == "/var/reports"
    assert var_command("VAR BANK".split(), "asha") == "/var?scope=BANK"                       # the explorer as before
    assert regulatory_command("VAR POS X BACKTEST".split()) is None                           # a position has no official record


def test_the_pages_are_shells(client):
    for url, marker in (("/var/backtesting?scope=BANK", "data-backtesting"), ("/var/statistics?scope=BANK&period=FY2026", "data-statistics"),
                        ("/var/reports", "data-reports"), ("/var/reports/annual-report-var?period=FY2026", 'data-report="annual-report-var"')):
        r = client.get(url)
        assert r.status_code == 200 and marker in r.text, url
    assert client.get("/var/reports/Bad Name").status_code == 404


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['module', 'module_banking']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
