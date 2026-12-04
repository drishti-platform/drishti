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

"""Writes ``shadow/accepted.json`` from the gap files: the gaps the owner accepted on 2026-12-04 as migration-only (docs/plans/GAP_FORECAST.md, section 3),
each with its date, the word ``by: owner`` and its reason. A gap is matched by ``gap_forecast.tag`` (its ACCEPT bucket), so a gap that closes drops out
and a gap of another kind is never accepted by this script. Run it after a gap file is re-recorded:

    python drishti-console/tests/shadow_accept.py

``test_page_shadow_ratchet.py`` requires every accepted gap to be a listed one, so the file is rebuilt, never edited by hand; the drill gate
(``DRISHTI_TEST_DRILL_GATE=1``) refuses only the gaps that are not in it."""
from __future__ import annotations

import json
import sys

import gap_forecast as G
import page_compare as C

DATE = "2026-12-04"
REASONS = {
    "designer intake: example cards": "The designer's New screen page is a script-driven tool surface: its example cards are migration work, not content of a Sutra.",
    "designer intake: the five ways": "The designer's New screen page is a script-driven tool surface: the intake form, pack import and its prose are migration work.",
    "BI runs live tables": "Script-filled, host-drawn live tables and their live marker (tool surface).",
    "live marker": "Script-filled, host-drawn live tables and their live marker (tool surface).",
    "engine details toggle": "A disclosure of the engine's counters drawn by the host (tool surface).",
}


#: the per-panel "?" help link of the entity pages is NOT accepted (owner 2026-12-04): the Elements painter gets ``options.links.help(panel)`` and the entity harness
#: passes it (``/help/panels#<kind>``) when it is re-vendored; those gaps close then
NOT_ACCEPTED = ("per-panel help link",)


def reason_of(group: str) -> str:
    for key, words in REASONS.items():
        if group.startswith(key):
            return words
    raise SystemExit(f"no reason written for the accepted group: {group}")


def build() -> list[dict]:
    out = []
    for fam, page, gap in G.load():
        _cause, closer, group = G.tag(fam, page, gap)
        if closer == G.ACCEPT and not group.startswith(NOT_ACCEPTED) and group.startswith(tuple(REASONS)):   # only the groups the owner named
            stem = next(f.stem for f in (C.GAPS / fam).glob("*.json") if G.re.sub(r"\.html\.json$|\.json$", "", f.name) == page)   # the gap file's own name
            out.append({"family": fam, "page": stem, "gap": gap, "date": DATE, "by": "owner", "reason": reason_of(group)})
    return out


def main() -> int:
    rows = build()
    C.ACCEPTED.write_text(json.dumps(rows, indent=1, ensure_ascii=False) + "\n", encoding="utf-8")
    print(f"{len(rows)} accepted gaps written to {C.ACCEPTED}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
