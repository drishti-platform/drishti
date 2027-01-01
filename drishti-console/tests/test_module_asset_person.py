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
"""A request for a domain module's static file asks who the person is to know whether the module is on for them; the person's answer is bound
only while that check runs and never stays bound afterwards (it would be read by whatever runs next in the same context)."""
import asyncio
from types import SimpleNamespace

from core import app as console_app
from core import modules

ANSWER = {"off": {}, "lenses": [], "modules": [{"id": "energy"}], "mine": [{"id": "energy", "active": True}]}


def _request():
    async def current(cookie, backend):
        return {"user": "ann", "roles": ["viewer"]}

    async def decisions(backend, who):
        return {"modules": ANSWER}

    state = SimpleNamespace(auth=SimpleNamespace(cookie="drishti_session", current=current), backend=object(),
                            packs=SimpleNamespace(decisions=decisions))
    return SimpleNamespace(cookies={"drishti_session": "s"}, app=SimpleNamespace(state=state))


def test_a_module_files_check_leaves_no_person_bound(monkeypatch):
    monkeypatch.setattr(modules, "asset_module", lambda rel: SimpleNamespace(id="energy", title="Energy"))

    async def ask():
        before = modules.person()
        refused = await console_app._module_asset_refused(_request(), "js/drishti_energy-charts.js")
        return before, refused, modules.person()

    before, refused, after = asyncio.run(ask())
    assert before is None
    assert refused is None                                           # the module is on for the person: the file is served
    assert after is None, "the person's answer stayed bound after the file's check"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
