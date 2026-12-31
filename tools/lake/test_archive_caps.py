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
"""The archive caps (Drishti Lake's ``lake.archive.*``, the one definition) on the Python readers of loader input: the feed files' tar
members and .gz files, the JSON stream reader, convert's .gz input, load_rows.py's .gz input and the feeds' downloaded zips. A gzip bomb,
a tar with too many entries, a zip entry over the entry cap, a high-ratio stream and a traversal entry are refused, each naming its cap and
setting; a normal archive still reads."""
import gzip
import io
import os
import sys
import tarfile
import tempfile
import unittest
import zipfile
from pathlib import Path
from unittest import mock

HERE = Path(__file__).resolve().parent
TOOLS = HERE.parent
for p in (HERE, TOOLS, TOOLS / "loaders" / "common", TOOLS / "samplegen"):
    if str(p) not in sys.path:
        sys.path.insert(0, str(p))
import lakewheel  # noqa: F401,E402  (the drishti-lake wheel on the path: tools/lake/lakewheel.py)
from drishti_lake import archives  # noqa: E402
import feedfiles as FF  # noqa: E402
import jsonstream  # noqa: E402
import convertcmd  # noqa: E402
import pullkit  # noqa: E402

DAY = "2026-10-27"
MB = 1 << 20
BOMB = gzip.compress(b"\n" * (8 * MB), mtime=0)                     # 8 MB of blank lines in a few kB


def _tar(path: Path, members: dict) -> Path:
    with tarfile.open(path, "w") as t:
        for name, data in members.items():
            info = tarfile.TarInfo(name)
            info.size = len(data)
            t.addfile(info, io.BytesIO(data))
    return path


class ArchiveCapsTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.dir = Path(self.tmp.name)

    def tearDown(self):
        self.tmp.cleanup()

    def caps(self, **env):
        """The process's settings for one test: LAKE_ARCHIVE_* (the settings' environment names)."""
        return mock.patch.dict(os.environ, {f"LAKE_ARCHIVE_{k.upper()}": str(v) for k, v in env.items()})

    def assertCap(self, cm, cap):
        self.assertIsInstance(cm.exception, archives.LimitError)
        self.assertEqual(cm.exception.cap, cap)
        self.assertEqual(cm.exception.setting, "lake.archive." + cap)
        self.assertIn("lake.archive." + cap, str(cm.exception))

    def test_a_gzip_bomb_feed_file_is_stopped_as_it_is_read(self):
        f = self.dir / f"trade.{DAY}.jsonl.gz"
        f.write_bytes(BOMB)
        part = FF.Part(f, "trade", DAY)
        with self.caps(max_ratio=2), self.assertRaises(archives.LimitError) as cm:
            list(part.lines())
        self.assertCap(cm, "max-ratio")
        self.assertEqual(list(part.lines()), [])                          # within the defaults it reads

    def test_a_high_ratio_tar_member_is_stopped_and_an_entry_held_to_its_cap(self):
        tar = _tar(self.dir / "trade.tar", {f"trade/{DAY}/big.jsonl.gz": BOMB})
        part = FF.Part(tar, "trade", DAY, f"trade/{DAY}/big.jsonl.gz")
        with self.caps(max_ratio=2), self.assertRaises(archives.LimitError) as cm:
            list(part.lines())
        self.assertCap(cm, "max-ratio")
        with self.caps(max_member_mb=1), self.assertRaises(archives.LimitError) as cm:
            list(part.lines())
        self.assertCap(cm, "max-member-mb")

    def test_a_feed_line_over_the_line_cap_is_stopped_and_a_tars_parts_share_its_counts(self):
        f = self.dir / f"trade.{DAY}.jsonl"
        f.write_bytes(b" " * (3 << 20))                                   # three MB and no newline
        with self.caps(max_line_mb=1), self.assertRaises(archives.LimitError) as cm:
            list(FF.Part(f, "trade", DAY).lines())
        self.assertCap(cm, "max-line-mb")
        tar = _tar(self.dir / "two.tar", {f"trade/{DAY}/a.jsonl": b'{"id":"A"}\n', f"trade/{DAY}/b.jsonl": b'{"id":"B"}\n'})
        parts = FF.read_table(tar)[DAY]
        self.assertEqual(len(parts), 2)
        self.assertIs(parts[0].tally, parts[1].tally)
        self.assertEqual([l for p in parts for l in p.lines()], ['{"id":"A"}', '{"id":"B"}'])

    def test_a_tar_with_too_many_entries_is_refused(self):
        tar = _tar(self.dir / "trade.tar", {f"trade/{DAY}/p{i}.jsonl": b'{"id":"T"}\n' for i in range(5)})
        with self.caps(max_members=3), self.assertRaises(archives.LimitError) as cm:
            FF.read_table(tar)
        self.assertCap(cm, "max-members")

    def test_the_json_stream_reader_holds_a_gzip_file_to_the_caps(self):
        f = self.dir / f"trade.{DAY}.jsonl.gz"
        f.write_bytes(BOMB)
        with self.caps(max_ratio=2), self.assertRaises(archives.LimitError) as cm:
            list(jsonstream.Reader(f))
        self.assertCap(cm, "max-ratio")
        ok = self.dir / f"ok.{DAY}.jsonl.gz"
        ok.write_bytes(gzip.compress(b'{"id":"T1"}\n{"id":"T2"}\n'))
        self.assertEqual(len([d for d, _w in jsonstream.Reader(ok)]), 2)

    def test_convert_holds_a_gzip_input_to_the_caps(self):
        f = self.dir / "rows.csv.gz"
        f.write_bytes(gzip.compress(b"a,b\n" + b"1,2\n" * (2 * MB)))
        with self.caps(max_member_mb=1), self.assertRaises(archives.LimitError) as cm:
            list(convertcmd.csv_rows(f))
        self.assertCap(cm, "max-member-mb")
        small = self.dir / "small.csv.gz"
        small.write_bytes(gzip.compress(b"a,b\n1,2\n3,4\n"))
        self.assertEqual(len(list(convertcmd.csv_rows(small))), 2)

    def test_a_downloaded_zip_is_held_to_the_guards_and_caps(self):
        z = self.dir / "download.zip"
        with zipfile.ZipFile(z, "w", zipfile.ZIP_DEFLATED) as w:
            w.writestr("data.csv", b"a,b\n1,2\n")
            w.writestr("big.csv", b"\n" * (2 * MB))
        with zipfile.ZipFile(z) as f:
            with self.caps(max_member_mb=1), self.assertRaises(archives.LimitError) as cm:
                pullkit.open_zip(f, z.name, z.stat().st_size)
            self.assertCap(cm, "max-member-mb")
            with self.caps(max_members=1), self.assertRaises(archives.LimitError) as cm:
                pullkit.open_zip(f, z.name, z.stat().st_size)
            self.assertCap(cm, "max-members")
            with pullkit.open_zip(f, z.name, z.stat().st_size)("data.csv") as fh:
                self.assertEqual(fh.read(), b"a,b\n1,2\n")
        slip = self.dir / "slip.zip"
        with zipfile.ZipFile(slip, "w") as w:
            w.writestr("../escape.csv", b"x\n")
        with zipfile.ZipFile(slip) as f, self.assertRaisesRegex(archives.ArchiveError, "unsafe"):
            pullkit.open_zip(f, slip.name, slip.stat().st_size)

    def test_a_traversal_entry_in_a_feed_tar_is_refused(self):
        tar = _tar(self.dir / "slip.tar", {f"../trade/{DAY}/a.jsonl": b'{"id":"T"}\n'})
        with self.assertRaisesRegex(archives.ArchiveError, r"a '\.\.' in its path"):
            FF.read_table(tar)

    def test_a_normal_feed_tar_still_reads(self):
        tar = _tar(self.dir / "trade.tar", {f"trade/{DAY}/a.jsonl.gz": gzip.compress(b'{"id":"T1"}\n{"id":"T2"}\n'),
                                            f"trade/{DAY}/b.jsonl": b'{"id":"T3"}\n'})
        self.assertEqual([line for _d, line in FF.lines(tar)], ['{"id":"T1"}', '{"id":"T2"}', '{"id":"T3"}'])


if __name__ == "__main__":
    unittest.main()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
