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

"""Pictures of the Rupaka report page and of Rachana Studio, for three repositories' documents (the i10b pictures). The Simple theme, 1440 px wide
(390 for the phone), on the shipped demo data of a stack with the module distribution:

    python3 tools/docs/screenshots.py --guide i10b --base http://127.0.0.1:<console port>

Each picture is written where the document that shows it lives: the Rupaka module's docs/img, Rachana's docs/img/studio and this repository's
docs/guides/bi/img (the sibling checkouts sit beside this one). The pictures make two small items of the signed-in person's workspace (a report, a Sutra
draft; the YAML is in i10b_fixtures/) and delete what an earlier run made."""
from __future__ import annotations

import json
from pathlib import Path

from _rupaka import MARK, bi, clean_items
from _tut import call, login, simple
from shotlib import ROOT, Ctx, register

shot = register("i10b", ROOT / "docs" / "guides" / "rupaka" / "img")
FIX = Path(__file__).parent / "i10b_fixtures"
RUPAKA = ROOT.parent / "drishti-rupaka" / "modules" / "rupaka" / "docs" / "img"
RACHANA = ROOT.parent / "drishti-rachana" / "docs" / "img" / "studio"
REPORTS = ROOT / "docs" / "guides" / "rupaka" / "img"
REPORT_TITLE, DRAFT_TITLE, SECOND_DRAFT = "Desk screens", "Desk overview", "Rates desk notes"
_state: dict = {}


def save(c: Ctx, name: str, *dirs: Path, locator=None, clip=None):
    """The picture, as a JPEG, in each directory (c.save only writes below this repository)."""
    c.hush()
    for d in dirs:
        d.mkdir(parents=True, exist_ok=True)
        path = d / name
        if locator is not None:
            c.page.locator(locator).first.screenshot(path=str(path), type="jpeg", quality=84)
        else:
            c.page.screenshot(path=str(path), clip=clip, type="jpeg", quality=84)
        print("  wrote", path)


def fixtures(c: Ctx) -> dict:
    """The two items (a report, a Sutra draft), made once per run; returns their ids."""
    if _state.get("ids"):
        return _state["ids"]
    login(c)
    clean_items(c, REPORT_TITLE, DRAFT_TITLE, SECOND_DRAFT, "Desk screens sutra")
    ids = {}
    for key, kind, title, f in (("report", "report", REPORT_TITLE, "desk-screens.report.yaml"), ("draft", "report", DRAFT_TITLE, "desk-overview.sutra.yaml"),
                                ("second", "report", SECOND_DRAFT, "desk-overview.sutra.yaml")):
        ids[key] = bi(c, "POST", "/workspaces/me/items", {"kind": kind, "title": title, "body": (FIX / f).read_text()})["id"]
    _state["ids"] = ids
    return ids


def settle_report(c: Ctx, path: str, width: int = 1440, height: int = 900, wait: int = 5000):
    simple(c)
    if not _state.get("alias"):
        c.page.context.add_init_script("var _t = setInterval(function () { var E = window.Drishti && Drishti.elements; if (E && E.views_core && !E.views) { E.views = E.views_core; clearInterval(_t); } }, 2);")
        _state["alias"] = True
    c.page.set_viewport_size({"width": width, "height": height})
    c.page.goto(c.base + path)
    c.page.wait_for_selector("[data-ready=yes]", timeout=30000)
    c.page.wait_for_timeout(wait)
    # The report page reads its card and star from `Drishti.elements.views`; the console's page loads the libraries one by one and exposes only `views_core`
    # (the init script above aliases it as soon as it exists).


def mark_point(c: Ctx, visual: str, category: str) -> dict:
    return c.page.evaluate(MARK, [visual, category])


def open_card(c: Ctx, width: int = 1440, height: int = 900):
    ids = fixtures(c)
    settle_report(c, "/bi/r/" + ids["report"], width, height)
    c.page.locator('[data-visual="by-desk"]').scroll_into_view_if_needed()
    c.page.wait_for_timeout(800)
    pt = mark_point(c, "by-desk", "DESK-RATES")
    c.page.mouse.click(pt["x"], pt["y"])
    c.page.wait_for_function("() => document.body.innerText.includes('Drill through')", timeout=20000)
    c.page.wait_for_timeout(1200)


@shot("report-cross-filter.jpg")
def cross_filter(c: Ctx):
    ids = fixtures(c)
    settle_report(c, "/bi/r/" + ids["report"])
    pt = mark_point(c, "by-desk", "DESK-RATES")
    c.page.mouse.click(pt["x"], pt["y"])
    c.page.wait_for_timeout(2500)
    c.page.keyboard.press("Escape")
    c.page.wait_for_timeout(500)
    c.page.mouse.move(5, 5)
    save(c, "report-cross-filter.jpg", RUPAKA, clip={"x": 240, "y": 160, "width": 1200, "height": 640})


@shot("report-first-n.jpg")
def first_n(c: Ctx):
    ids = fixtures(c)
    settle_report(c, "/bi/r/" + ids["report"])
    panel = c.page.locator('[data-visual="rows"]').first
    panel.scroll_into_view_if_needed()
    c.page.wait_for_timeout(1500)
    save(c, "report-first-n.jpg", RUPAKA, locator='[data-visual="rows"]')


@shot("report-matrix.jpg")
def matrix(c: Ctx):
    settle_report(c, "/bi/r/file:report:trades-overview/products", wait=8000)
    panel = c.page.locator(".bi-vis", has_text="Trades and MTM by desk and currency").first
    panel.scroll_into_view_if_needed()
    save(c, "report-matrix.jpg", RUPAKA, locator=".bi-vis:has-text('Trades and MTM by desk and currency')")


@shot("report-tooltip-card.jpg")
def tooltip_card(c: Ctx):
    open_card(c)
    save(c, "report-tooltip-card.jpg", RUPAKA, REPORTS, clip={"x": 240, "y": 160, "width": 1200, "height": 740})


@shot("report-card-sheet.jpg")
def card_sheet(c: Ctx):
    open_card(c, 390, 844)
    save(c, "report-card-sheet.jpg", RUPAKA, REPORTS)


@shot("report-star-menu.jpg")
def star_menu(c: Ctx):
    ids = fixtures(c)
    settle_report(c, "/bi/r/" + ids["report"])
    c.page.locator("[data-bookmarks]").first.click()
    c.page.wait_for_timeout(1200)
    save(c, "report-star-menu.jpg", RUPAKA, REPORTS, clip={"x": 900, "y": 150, "width": 540, "height": 340})


# ---- Studio ------------------------------------------------------------------------------------------------------------------------------

PASSAGE = {"state": "ready", "words": "The passage is bound to the model; nothing is open.",
           "passage": "Four cards across the top: Trades, Notional, Mark to market and Average MTM per trade.\n\nA bar chart of MTM by desk.\n\nA line chart of notional by trade date.",
           "answer": {"state": "ready", "questions": [],
                      "plan": {"entries": [{"intent": "card", "subject": "Trades", "chosen": "trades-basic · Trades"}, {"intent": "card", "subject": "Notional", "chosen": "trades-basic · Notional"},
                                           {"intent": "card", "subject": "Mark to market", "chosen": "trades-basic · MTM"}, {"intent": "bar", "subject": "MTM by desk", "chosen": "trade.DESK · MTM"},
                                           {"intent": "line", "subject": "Notional by trade date", "chosen": "trade.TRADE_DATE · Notional"}]},
                      "report": [{"intent": i, "subject": s, "state": "exact", "open": False} for i, s in (("card", "Trades"), ("card", "Notional"), ("card", "Mark to market"), ("bar", "MTM by desk"), ("line", "Notional by trade date"))]}}


def studio(c: Ctx, width: int = 1440, height: int = 1000, plan: bool = False, select: str = ""):
    ids = fixtures(c)
    simple(c)
    c.page.set_viewport_size({"width": width, "height": height})
    if plan:
        c.page.route("**/studio/passage", lambda r: r.fulfill(status=200, content_type="application/json", body=json.dumps(PASSAGE)))
    c.page.goto(c.base + "/bi/studio/" + ids["draft"])
    c.page.wait_for_selector("[data-rs=stage] [data-panel], [data-rs=stage] .di-panel, [data-rs=stage]", timeout=30000)
    c.page.wait_for_timeout(4500)
    if select:
        c.page.locator(select).first.click()
        c.page.wait_for_timeout(1500)


@shot("studio-start-page.jpg")
def start_page(c: Ctx):
    fixtures(c)
    simple(c)
    c.page.set_viewport_size({"width": 1440, "height": 900})
    c.page.goto(c.base + "/bi/studio")
    c.page.wait_for_timeout(4000)
    save(c, "studio-start-page.jpg", RUPAKA)


@shot("studio-canvas-b.jpg")
def canvas_b(c: Ctx):
    studio(c)
    save(c, "studio-canvas-b.jpg", RACHANA)


@shot("studio-properties.jpg")
def properties(c: Ctx):
    studio(c, select='[data-rs=stage] :text("Mark to market")')
    save(c, "studio-properties.jpg", RACHANA, RUPAKA)


@shot("studio-passage-plan.jpg")
def passage_plan(c: Ctx):
    studio(c, plan=True)
    save(c, "studio-passage-plan.jpg", RACHANA, RUPAKA)


@shot("studio-phone.jpg")
def phone(c: Ctx):
    studio(c, 390, 844)
    save(c, "studio-phone.jpg", RACHANA)
