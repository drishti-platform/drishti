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
"""Per-person module activation in the console (i9f MM11): activation only decides what is LISTED. A module that is entitled but not in the person's
Drishti is out of the menus, the type-ahead, the lens links and Home's rooms, while the door (``module_on``) still answers; and two people with different
activations at once never see each other's lists (the person is a context variable set per request, nothing per person is global)."""
import asyncio

from core import modules

ANN = {"off": {}, "lenses": [], "modules": [{"id": "geography"}, {"id": "energy"}], "mine": [{"id": "geography", "active": True}, {"id": "energy", "active": False}]}
BOB = {"off": {}, "lenses": [], "modules": [{"id": "geography"}, {"id": "energy"}], "mine": [{"id": "geography", "active": False}, {"id": "energy", "active": True}]}


def _as(answer):
    return modules.use_person(answer)


def test_an_entitled_but_inactive_module_is_not_listed_but_the_door_answers():
    token = _as(ANN)
    try:
        assert modules.module_on("energy") is True                 # the door: activation is a preference, not a permission
        assert modules.module_listed("energy") is False            # the lists: menus, Home rooms, Help sections, requires: module:<id>
        assert modules.module_listed("geography") is True
        assert modules.tag_unlisted("energy") is True and modules.tag_hidden("energy") is False
        assert modules.module_listed(None) is True and modules.module_listed(modules.CORE) is True
    finally:
        modules.reset_person(token)


def test_without_the_persons_answer_nothing_is_unlisted():
    assert modules.module_listed("energy") is True and modules.word_unlisted("EXP") is False


def test_a_lens_the_server_calls_unlisted_is_not_offered():
    token = _as({**ANN, "lenses": [{"id": "energy-desk", "modules": ["energy"], "listed": False}, {"id": "geo", "modules": ["geography"], "listed": True}]})
    try:
        assert modules.lens_listed("energy-desk") is False and modules.lens_listed("geo") is True
    finally:
        modules.reset_person(token)


def test_two_people_at_once_see_their_own_lists():
    async def person(answer, module):
        token = _as(answer)
        try:
            seen = []
            for _ in range(5):
                await asyncio.sleep(0)                              # the other person's request runs in between
                seen.append(modules.module_listed(module))
            return seen
        finally:
            modules.reset_person(token)

    async def both():
        return await asyncio.gather(person(ANN, "energy"), person(BOB, "energy"), person(ANN, "geography"), person(BOB, "geography"))
    ann_energy, bob_energy, ann_geo, bob_geo = asyncio.run(both())
    assert ann_energy == [False] * 5 and bob_energy == [True] * 5
    assert ann_geo == [True] * 5 and bob_geo == [False] * 5
    assert modules.person() is None                                 # nothing is left behind for the next request


def test_a_word_of_an_inactive_module_is_not_offered_in_the_type_ahead_but_still_runs():
    st = modules.state()
    before = st.owns
    modules.take([{"id": "energy", "words": ["EXP"], "features": []}, {"id": "geography", "words": ["GEOC"], "features": []}], st)
    token = _as(ANN)
    try:
        assert modules.word_unlisted("EXP") is True and modules.word_unlisted("GEOC") is False
        items = [{"complete": "EXP BANK", "mnemonic": "EXP"}, {"complete": "GEOC CA", "mnemonic": "GEOC"}, {"id": "page-1", "title": "A page"}]
        assert [i.get("mnemonic") or i.get("id") for i in modules.allowed(items)] == ["GEOC", "page-1"]
        assert modules.word_refusal("EXP") is None                 # typed or opened by address: the door answers
    finally:
        modules.reset_person(token)
        st.owns = before


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
