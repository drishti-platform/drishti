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

"""The stress window selection (plugins/banking/routes/var_routes.py; modules/banking/guides/VAR_GUIDE.md section 18.9): SWIN opens /var/stress-window on the node
it names; the page is a shell; its JSON (the analysis, the proposals, the decision) goes to the engine as the user, nothing else."""
from plugins.banking.routes.var_routes import swin_command


def test_swin_opens_the_tool_on_the_node():
    assert swin_command(["SWIN"]) == "/var/stress-window?scope=BANK"
    assert swin_command("SWIN BANK <GO>".split()) == "/var/stress-window?scope=BANK"
    assert swin_command("swin desk desk-rates".split()) == "/var/stress-window?scope=DESK%3ADESK-RATES"
    assert swin_command("SWIN DESK:DESK-RATES".split()) == "/var/stress-window?scope=DESK%3ADESK-RATES"
    assert swin_command("SWIN LE LE-NY LEGAL".split()) == "/var/stress-window?scope=LE%3ALE-NY&hierarchy=LEGAL"
    assert swin_command("VAR BANK".split()) is None


def test_the_page_is_a_shell(client):
    r = client.get("/var/stress-window?scope=DESK:DESK-RATES&hierarchy=MGMT&length=250")
    assert r.status_code == 200
    assert 'data-swin' in r.text and 'data-scope="DESK:DESK-RATES"' in r.text and "drishti_stress-window.js" in r.text
    assert "Freeze and propose for sign-off" in r.text


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['module', 'module_banking']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
