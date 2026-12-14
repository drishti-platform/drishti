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
"""Every test file carries the tag the rules of tools/test_tags.py give it (i9e phase 0): a new test without one fails here, with the command that tags it."""
import test_tags


def test_a_containers_only_java_test_belongs_to_the_containers_part():
    assert test_tags.part_owned(["containers"]) and not test_tags.part_owned(["containers", "kernel"]) and not test_tags.part_owned([]) and not test_tags.part_owned(None)


def test_every_test_file_is_tagged():
    bad, _ = test_tags.run(False)
    assert not bad, "run python3 tools/test_tags.py --write: " + "; ".join(bad[:10])


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
