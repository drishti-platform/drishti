# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved.
# Drishti platform. Proprietary: see the LICENSE file at the root of this repository.
"""Whole-table ``replace`` is not a load mode on any store: the tools refuse it in the same words, naming the three modes."""
import argparse
import pathlib
import sys

import pytest

HERE = pathlib.Path(__file__).resolve().parent
sys.path[:0] = [str(HERE), str(HERE.parent)]
import ingest_jsonl  # noqa: E402
import loaderows  # noqa: E402

WORDS = "--mode replace (the whole table) is not a load mode: use replace-date, append or overwrite-partitions"


@pytest.mark.parametrize("fmt", ["delta", "iceberg", "files", "postgres", "aerospike"])
def test_the_loader_refuses_a_whole_table_replace_for_every_store_in_the_same_words(fmt, tmp_path):
    with pytest.raises(loaderows.LoadError) as e:
        loaderows.load([], tmp_path, "d", "t", tmp_path, fmt=fmt, mode="replace")
    assert str(e.value) == WORDS


def test_the_ingest_tool_refuses_it_naming_the_modes():
    with pytest.raises(argparse.ArgumentTypeError, match="is not a load mode: use replace-date, append or overwrite-partitions"):
        ingest_jsonl._mode("replace")
    assert ingest_jsonl._mode("append") == "append"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
