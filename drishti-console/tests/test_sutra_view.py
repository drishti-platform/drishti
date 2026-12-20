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

"""The read-only Sutra page (/sutra/view): a Sutra's name is one path segment of the server's /sutras/ (never a path, a query or a fragment),
a bare name takes the newest loaded version, a version that is not plain digits is the problem page."""
import asyncio
import urllib.parse

import pytest

from core.backend import BackendClient, BackendError
from test_build_designs import _console, app_client  # noqa: F401  (the fixture)

HOSTILE = ["../x?y=", "../entities/x?y=", "a/../../b", "x#", "..", ".", "a b", "x%2Fy", "", "a\nb"]


class _Recorder:
    def __init__(self):
        self.paths = []

    async def _get(self, path, ident=None, **kw):
        self.paths.append(path)
        return "sutra: x\n"


@pytest.mark.parametrize("name", HOSTILE)
def test_the_backend_refuses_a_name_that_is_not_one_path_segment(name):
    rec = _Recorder()
    with pytest.raises(BackendError) as e:
        asyncio.run(BackendClient.sutra_source(rec, name, 1, None))
    assert e.value.status == 404 and e.value.code == "DRS-2003" and rec.paths == []


def test_a_good_name_is_quoted_into_exactly_the_sutras_path():
    rec = _Recorder()
    asyncio.run(BackendClient.sutra_source(rec, "irs-vanilla.v2_x", 3, None))
    assert rec.paths == ["/sutras/irs-vanilla.v2_x/3/source"]


@pytest.mark.parametrize("ask", ["../x?y=@1", "x@²", "x@", "@1", "x@1.5"])
def test_the_page_answers_the_problem_page_and_no_call_leaves_sutras(app_client, monkeypatch, ask):
    be, rec = app_client.app.state.backend, _Recorder()
    monkeypatch.setattr(be, "sutra_source", lambda name, version, ident=None: BackendClient.sutra_source(rec, name, version, ident), raising=False)
    r = app_client.get("/sutra/view?sutra=" + urllib.parse.quote(ask, safe="@"))
    assert r.status_code in (404, 400) and "data-sutra-view" not in r.text, (ask, r.status_code)
    assert all(p.startswith("/sutras/") and p.count("/") == 4 for p in rec.paths), rec.paths


def test_a_bare_name_takes_the_newest_loaded_version(app_client, monkeypatch):
    be, rec = app_client.app.state.backend, _Recorder()

    async def sutras(ident=None):
        # as the server lists them (GET /api/v1/sutras): one row a name, its versions and the latest, no "version"
        return [{"name": "x", "latest": 10, "versions": [2, 10], "kind": "trade"}, {"name": "y", "latest": 99, "versions": [99], "kind": "trade"}]

    monkeypatch.setattr(be, "sutras", sutras, raising=False)
    monkeypatch.setattr(be, "sutra_source", lambda name, version, ident=None: BackendClient.sutra_source(rec, name, version, ident), raising=False)
    r = app_client.get("/sutra/view?sutra=x")
    assert r.status_code == 200 and rec.paths == ["/sutras/x/10/source"] and "v10" in r.text
    assert app_client.get("/sutra/view?sutra=zzz").status_code == 404


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
