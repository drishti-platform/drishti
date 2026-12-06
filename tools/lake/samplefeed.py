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

"""The file connector's sample feed: <data>/feeds/fixing.jsonl, one rate fixing series a line (id SOFR-HISTORY and its daily rows), what
``FIX SOFR-HISTORY`` opens (the market-data pack's rate-fixing kind). Written by ``lake demo`` beside the lake; not in git, like everything
under data/."""
from __future__ import annotations

import json
import os
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]

SOFR_HISTORY = [("2026-09-01", 3.95, 1910), ("2026-09-02", 3.95, 1879), ("2026-09-03", 3.95, 1996), ("2026-09-04", 3.93, 2053),
                ("2026-09-07", 3.91, 2023), ("2026-09-08", 3.89, 1886), ("2026-09-09", 3.89, 2181), ("2026-09-10", 3.87, 1939),
                ("2026-09-11", 3.87, 2229), ("2026-09-14", 3.87, 2009), ("2026-09-15", 3.89, 1869), ("2026-09-16", 3.9, 1966),
                ("2026-09-17", 3.89, 1897), ("2026-09-18", 3.88, 2176), ("2026-09-21", 3.87, 2083), ("2026-09-22", 3.87, 1999),
                ("2026-09-23", 3.87, 1875), ("2026-09-24", 3.85, 1932), ("2026-09-25", 3.86, 2021), ("2026-09-28", 3.85, 2084),
                ("2026-09-29", 3.85, 1970), ("2026-09-30", 3.86, 2130)]


def data_dir() -> Path:
    """The data folder: --data-dir DIR, else DRISHTI_DATA_DIR, else the repository's data/ (QA2-21: never the repository's when either is given)."""
    if "--data-dir" in sys.argv:
        return Path(sys.argv[sys.argv.index("--data-dir") + 1])
    return Path(os.environ.get("DRISHTI_DATA_DIR") or (ROOT / "data"))


#: the CSV feed file earlier releases wrote (CSV input is deprecated): removed when the JSONL feed replaces it, if it is unchanged
OLD_FEED_CSV = "date,rate,volume_bn\n" + "".join(f"{d},{r},{v}\n" for d, r, v in SOFR_HISTORY)


def feed_text() -> str:
    """fixing.jsonl: one fixing series a line (id SOFR-HISTORY and its rows), what `FIX SOFR-HISTORY` opens."""
    rows = [{"date": d, "rate": r, "volume_bn": v} for d, r, v in SOFR_HISTORY]
    return json.dumps({"id": "SOFR-HISTORY", "rows": rows}, ensure_ascii=False, separators=(",", ":")) + "\n"


def write_feeds(root: Path, rewrite: bool = True) -> Path:
    """<data>/feeds (not in git, like everything under data/): the feed folder the shipped configuration serves, as JSON Lines
    (fixing.jsonl). rewrite=False writes it only when missing (a loader's run never rewrites it). The CSV of earlier releases goes."""
    f = root / "fixing.jsonl"
    text = feed_text()
    f.parent.mkdir(parents=True, exist_ok=True)
    if not f.exists() or rewrite and f.read_text(encoding="utf-8") != text:
        f.write_text(text, encoding="utf-8")
    old = root / "fixing" / "SOFR-HISTORY.csv"
    if old.is_file() and old.read_text(encoding="utf-8") == OLD_FEED_CSV:
        old.unlink()
        if not any(old.parent.iterdir()):
            old.parent.rmdir()
    return f
