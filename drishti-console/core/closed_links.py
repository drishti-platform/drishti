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

"""Links to addresses the server closes to the person, drawn disabled with the server's words (the server's DoorGate; GET /api/v1/me/console
answers ``closed``: [{address, prefix, reason}]). Every page the console draws passes through :func:`disable` in ``render``: a top-bar menu
entry, a Home card or a link inside a module's page to a closed address becomes ``<span class="link-off" aria-disabled="true" data-why=...>``,
never a live link that answers 403. The one sweep reads every way a page navigates: an anchor's ``href`` (double or single quoted), an element's
``data-href`` (dropped), a button's ``formaction`` (the button disabled) and a form's ``action`` (the form made inert); inline ``onclick``
navigation is not used in templates (tests/test_door_links_one_path.py refuses it). The console judges nothing itself: the list is the server's."""
from __future__ import annotations

import html
import re
import urllib.parse

ANCHOR = re.compile(r"""<a\b([^>]*?)\shref=(["'])(.*?)\2([^>]*)>(.*?)</a>""", re.S | re.I)
CLASS = re.compile(r"""\sclass=(["'])(.*?)\1""", re.I)
#: a tag that navigates through an attribute other than an anchor's href: data-href (a script follows it), formaction (a button), action (a form)
NAVIGATES = re.compile(r"""<([a-z][\w-]*)\b([^>]*?\s(?:data-href|formaction|action)=(?:"[^"]*"|'[^']*')[^>]*)>""", re.S | re.I)
ATTRIBUTE = re.compile(r"""\s(data-href|formaction|action)=(["'])(.*?)\2""", re.S | re.I)


def _query(q: str) -> dict:
    """A query's parameters decoded (``+`` a space), each name with its values in order (the server's DoorGate query rule)."""
    out: dict = {}
    for k, v in urllib.parse.parse_qsl(q, keep_blank_values=True):
        out.setdefault(k, []).append(v)
    return out


def covers(closed: dict, href: str) -> bool:
    """Whether one closed address (the server's ``{address, prefix}``) closes ``href`` (its path; query and fragment aside)."""
    address = str(closed.get("address") or "")
    if not address:
        return False
    if "?" in address:                          # one door of /doors/open: that address only, its query decoded (DoorGate.Closed.covers); prefix ignored
        a_path, a_query = address.split("?", 1)
        h = href.split("#", 1)[0]
        if "?" not in h:
            return False
        h_path, h_query = h.split("?", 1)
        return a_path == h_path and _query(a_query) == _query(h_query)
    path = re.split(r"[?#]", href, maxsplit=1)[0]
    if closed.get("prefix"):
        bare = address.rstrip("/")
        return path == bare or path.startswith(bare + "/")
    return path == address


def why(closed: list[dict], href: str, base: str = "") -> str:
    """The server's words for the first closed address covering ``href`` (BASE taken off first), or ''."""
    if not closed or not href.startswith("/"):
        return ""
    if base and (href == base or href.startswith(base + "/")):
        href = href[len(base):] or "/"
    return next((str(c.get("reason") or "not available to you") for c in closed if covers(c, href)), "")


def disable(page: str, closed: list[dict], base: str = "") -> str:
    """The page with every link to a closed address drawn disabled with the server's words."""
    if not closed or not ("<a" in page or "data-href" in page or "action=" in page):
        return page

    def one(m: re.Match) -> str:
        said = why(closed, html.unescape(m.group(3)), base)
        if not said:
            return m.group(0)
        c = CLASS.search(m.group(1) + " " + m.group(4))
        cls = ("link-off " + c.group(2)) if c else "link-off"
        words = html.escape(said, quote=True)
        return f'<span class="{html.escape(cls, quote=True)}" aria-disabled="true" data-why="{words}" title="{words}">{m.group(5)}</span>'

    def navigates(m: re.Match) -> str:
        tag, attrs = m.group(1), m.group(2)
        said, how = "", ""
        for a in ATTRIBUTE.finditer(attrs):
            name = a.group(1).lower()
            if name == "action" and tag.lower() != "form":
                continue
            said = why(closed, html.unescape(a.group(3)), base)
            if said:
                how = name
                break
        if not said:
            return m.group(0)
        if how == "data-href":                                   # nothing for a script to follow
            attrs = ATTRIBUTE.sub(lambda a: "" if a.group(1).lower() == "data-href" else a.group(0), attrs)
        c = CLASS.search(attrs)
        cls = ("link-off " + c.group(2)) if c else "link-off"
        attrs = CLASS.sub("", attrs, count=1) if c else attrs
        words = html.escape(said, quote=True)
        extra = " disabled" if how == "formaction" else " inert" if how == "action" else ""
        closing = " />" if attrs.rstrip().endswith("/") else ">"    # <input ... /> stays self-closed
        attrs = attrs.rstrip().rstrip("/").rstrip()
        return f'<{tag}{attrs} class="{html.escape(cls, quote=True)}" aria-disabled="true" data-why="{words}" title="{words}"{extra}{closing}'

    return NAVIGATES.sub(navigates, ANCHOR.sub(one, page))
