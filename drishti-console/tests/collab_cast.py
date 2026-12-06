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

"""The collaboration files' people and trade on the lane's common server (TEST_HARNESS 3.32: isolation of saves, assertions on own items).

The collaboration browser files (comments, shares, discussions, pictures, view states) used a server each, with the people ann, ravi, rng and
cmp and the demo's trade 1000001. On the lane's common server S1 every worker of every file runs at once, so each file and worker gets:

- its own people: ``ann`` is ``ann-<tag>`` (``tag``: 6 hex of the lane, the worker and the file), with the same display names (Ann Author,
  Ravi Kumar, Rachel Ng, Cora Compliance); a test signs in and picks them by their own names, never by a prefix two workers share;
- its own trade, so its threads, shares and bells are its own: a trade of the lane fixture (kind ``trade`` of the pack ``test-trades``,
  its TRADER_ID masked for a reader without raw), the ``FILES.index(file) + len(FILES) * worker``-th of them; its TRADER_ID is the file's
  SECRET;
- the lane's own roles and packs (tools/lane_profile.py ROLES, PACKS), never an application's: RAW for a person who sees TRADER_ID
  as it is (the author), MASKED for one who sees it masked; :func:`user` is the body every file's ``people`` fixture posts;
- the pinned date ``PIN``: the shared lake's business date before its last (the demo's 2026-09-29 is not in the lake).

Each file binds them with :func:`bind` in a module fixture (its module's TRADE, SECRET, PIN, ANN, RAVI, RNG, CMP and AUDITOR)."""
from __future__ import annotations

import hashlib
import os

import lane_profile

#: the files that share this scheme (the order gives each its own trade)
FILES = ("test_collab_polish_browser.py", "test_discussion_browser.py", "test_share_browser.py", "test_share_picture_browser.py",
         "test_share_view_state_browser.py")
#: the shared lake's business date before its last (lane_profile.AS_OF): a past date the trades hold
PIN = "2026-11-05"
#: the lane fixture's kind (tools/lane_profile.py: pack test-trades) and the trades of it a file may take: one book, on the pinned date (a reader
#: without raw sees its TRADER_ID masked)
KIND = "trade"
LIKE = {"book": "BOOK-FX-1", "tradeDate": PIN}
#: the lane roles of the cast (tools/lane_profile.py ROLES; both may collaborate, the default of a role): RAW opens every kind and sees masked
#: fields as they are; MASKED opens every kind and sees them masked. Moderation is the administrator's; the compliance hold a file's own role's
RAW, MASKED = "risk", "risk-reader"
#: the packs of the cast: the lane's people's framework packs (lane_profile.PACKS); the fixture pack is not an installed pack of the lane's
#: server, so no pack owns the kind ``trade`` there and every role that lists it opens it
PACKS = list(lane_profile.PACKS)


def user(name: str, display: str, roles: list[str], password: str) -> dict:
    """The body of ``POST /admin/api/users`` for one person of the cast (the lane's packs, enabled, no password change asked)."""
    return {"username": name, "displayName": display, "roles": roles, "packs": PACKS, "enabled": True, "password": password,
            "mustChangePassword": False}


def _worker() -> int:
    w = os.environ.get("PYTEST_XDIST_WORKER") or "gw0"
    return int(w[2:]) if w[2:].isdigit() else 0


def tag(module_file: str) -> str:
    """6 hex of the lane, the worker and the file: the suffix of this file's people on this worker."""
    return hashlib.sha1(f"{lane_profile.lane()}|{_worker()}|{os.path.basename(module_file)}".encode()).hexdigest()[:6]


def subject(server: str, module_file: str) -> tuple[str, str]:
    """(trade id, its TRADER_ID): this file's own trade on this worker."""
    from wb_live import lane_rows
    rows = sorted((r for r in lane_rows(server, KIND, 1000) if all(r.get(k) == v for k, v in LIKE.items()) and r.get("TRADER_ID")),
                  key=lambda r: r["tradeId"])
    assert rows, f"the lane fixture holds no trade like {LIKE}"
    lanes = lane_profile.LANES
    i = FILES.index(os.path.basename(module_file)) + len(FILES) * (_worker() + lane_profile.WORKERS * lanes.index(lane_profile.lane()))
    row = rows[i % len(rows)]
    return row["tradeId"], row["TRADER_ID"]


def bind(request, stack) -> None:
    """Sets the module's TRADE, SECRET, PIN and its people's names (ANN, RAVI, RNG, CMP) for this worker."""
    m = request.module
    t = tag(m.__file__)
    m.TRADE, m.SECRET = subject(stack.server, m.__file__)
    m.PIN = PIN
    m.ANN, m.RAVI, m.RNG, m.CMP = (f"{n}-{t}" for n in ("ann", "ravi", "rng", "cmp"))
    m.AUDITOR = f"auditor-{t}"                       # cmp's compliance role, this file's own
