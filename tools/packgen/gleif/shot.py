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

"""The picture of the gleif pack's guide (docs/guides/WORLD_DATA_GUIDE.md), written to its guides/images/.

This script starts its own scratch server and console with the pack on (18760/18761 unless
DRISHTI_SHOTS_SERVER_PORT / DRISHTI_SHOTS_CONSOLE_PORT say otherwise), takes the picture and stops them (build the server first):

    python3 tools/packgen/gleif/shot.py [--work DIR]
"""
from __future__ import annotations

import argparse
import os
import sys
import tempfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "docs"))
from shotlib import Ctx, start_pack_servers  # noqa: E402

ROOT = Path(__file__).resolve().parents[3]
PACKS = "core,us-equities,gleif"
SERVER_PORT = int(os.environ.get("DRISHTI_SHOTS_SERVER_PORT", 18760))
CONSOLE_PORT = int(os.environ.get("DRISHTI_SHOTS_CONSOLE_PORT", 18761))
sys.path.insert(0, str(ROOT / "tools"))
from resolved import pack_dir  # noqa: E402  (where a pack is: the Java resolver's answer, tools/resolved.py)
OUT = pack_dir("gleif") / "guides" / "images"
JPM = "8I5DZWZKVSZI1NUHU748"


def start_servers(work: Path) -> list:
    return start_pack_servers(work, PACKS, SERVER_PORT, CONSOLE_PORT, data_dir=work / "data")


def entity(c: Ctx):
    """JPMorgan Chase & Co.'s page with its first child opened beside the children table."""
    c.page.set_viewport_size({"width": 1600, "height": 1300})
    c.page.goto(c.base + "/v/lei-entity/" + JPM)
    c.page.locator("[data-panel]").first.wait_for(timeout=60000)
    c.page.wait_for_timeout(2500)
    rows = c.page.locator('[data-panel="children"] tbody tr')
    if rows.count():
        rows.first.click()
        c.page.wait_for_timeout(2500)
    OUT.mkdir(parents=True, exist_ok=True)
    c.page.screenshot(path=str(OUT / "gleif-entity.jpg"), type="jpeg", quality=84)
    print("wrote", (OUT / "gleif-entity.jpg").relative_to(ROOT))
    c.page.set_viewport_size({"width": 1440, "height": 900})


def main() -> int:
    ap = argparse.ArgumentParser(description="The gleif guide's picture")
    ap.add_argument("--work", type=Path, help="the scratch server's folder (default: a new temporary one)")
    a = ap.parse_args()
    work = a.work or Path(tempfile.mkdtemp(prefix="drishti-gleif-shot-"))
    work.mkdir(parents=True, exist_ok=True)
    from playwright.sync_api import sync_playwright
    procs = start_servers(work)
    try:
        with sync_playwright() as p:
            browser = p.chromium.launch()
            entity(Ctx(browser.new_page(viewport={"width": 1440, "height": 900}), f"http://127.0.0.1:{CONSOLE_PORT}"))
            browser.close()
    finally:
        for proc in procs:
            proc.terminate()
        for proc in procs:
            proc.wait(timeout=60)
    return 0


if __name__ == "__main__":
    __import__("sys").path.append(str(__import__("pathlib").Path(__file__).resolve().parents[2])); import javacmd; javacmd.use_drishti_tmp()   # the temp folder is Drishti's, never /tmp
    sys.exit(main())
