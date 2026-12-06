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

"""Pictures of tutorial 14, Load files with the data inbox (docs/tutorials/14-load-files-with-the-data-inbox.md), written to
docs/tutorials/img/t36/, in the light theme: Admin -> Engines with the Data inbox on, and Admin -> Loads -> Inbox (its rules, and the screen with
nothing waiting). The server is a scratch one started with the demo profile (the inbox is on there) and sign-in on; the pictures only read it, so
nothing is moved into the inbox and no rule is written."""
from __future__ import annotations

from _tut import OUT, SERVER_ENV, light, login  # noqa: F401
from shotlib import ROOT, Ctx, out_dir, register

shot = register("t36", OUT / "t36")
WIDE, HIGH = 1440, 900


def before(c: Ctx, _name: str) -> None:
    light(c)
    login(c, width=WIDE, height=HIGH)


def _inbox(c: Ctx, heading: str = "", wait_ms: int = 1500, name: str = "", above: int = 80) -> None:
    """The Inbox screen; with `heading` and `name`, a window-sized picture from just above that section (cut from the whole page: the
    screen redraws itself, so it is not scrolled)."""
    light(c)
    c.page.set_viewport_size({"width": WIDE, "height": HIGH})
    c.page.goto(c.base + "/admin/loads/inbox")
    c.page.wait_for_timeout(wait_ms)
    if heading:
        c.until("(() => { const h = document.getElementById(%r); return h && h.getBoundingClientRect().height > 0; })()" % heading, 60)
        c.page.wait_for_timeout(1500)
        y = c.page.evaluate("(h) => document.getElementById(h).getBoundingClientRect().top + window.scrollY", heading)
        c.hush()
        d = out_dir(c.guide)
        c.page.screenshot(path=str(d / name), type="jpeg", quality=84, full_page=True, clip={"x": 0, "y": max(0, y - above), "width": WIDE, "height": HIGH})
        print("  wrote", (d / name).relative_to(ROOT))


@shot("01-engine-on.jpg")
def engine_on(c: Ctx):
    c.page.goto(c.base + "/admin/engines")
    c.page.wait_for_timeout(2000)
    c.page.evaluate("""() => { const e = Array.from(document.querySelectorAll('td, th, b, strong, span, div')).find(x => x.children.length === 0
        && /^Data inbox$/.test(x.textContent.trim())); if (e) { e.scrollIntoView({block: 'center'}); } }""")
    c.page.wait_for_timeout(600)
    c.save("01-engine-on.jpg")


@shot("02-rules.jpg")
def rules(c: Ctx):
    _inbox(c, "ib-rules-h", name="02-rules.jpg")


@shot("03-inbox.jpg")
def inbox_screen(c: Ctx):
    _inbox(c)
    c.save("03-inbox.jpg")
