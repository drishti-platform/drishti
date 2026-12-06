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

"""The module model's pending parts: the one adapter behind every Admin → Modules part and My modules switch whose server side is not built yet
(i9f module model, section 10). Each part names its work package and the endpoint shape it will read; the adapter asks the server for it and,
while the server does not know it (404, 405 or 501), says so in the one sentence of drishti-modules ("Not available on this server yet"). It never
makes data up: nothing here has a default answer, and a server that answers is drawn as it answers.

The documented shapes (the spec's sections 2, 3 and 4):

* ``available``  MM05/MM06  ``GET /api/v1/admin/modules/available``  ->  ``{available: [{id, title, about, family, version, origin, requires: [],
  dataSources: [], landing, placedIn}]}`` : packages found in the module folders that are not part of the set;
* ``access``     MM10       ``GET /api/v1/admin/modules/access``     ->  ``{roles: [], modules: [{id, entitled: [role], denied: [role],
  policy: "always"|"on"|"off"}]}`` : the modules x roles grid with the activation policy column;
* ``setup``      MM05/MM06  the guided setup's Add and Grant steps read ``available`` and ``access`` and write ``POST /api/v1/admin/modules/{id}/add``
  and ``POST /api/v1/admin/modules/{id}/grant``;
* ``switching``  MM11       ``PUT /api/v1/modules/mine/{id}`` ``{active}`` : the person's own switch (the word ``MODULE <id> ON|OFF`` stores the same row).
"""
from __future__ import annotations

from dataclasses import dataclass

from core.backend import BackendError


@dataclass(frozen=True)
class Pending:
    """One part whose server side is not built: its work package, what it needs and the endpoint it will read."""
    key: str
    work: str
    title: str
    needs: str
    endpoint: str

    def as_dict(self) -> dict:
        return {"key": self.key, "work": self.work, "title": self.title, "needs": self.needs, "endpoint": self.endpoint}


PENDING = {p.key: p for p in (
    Pending("available", "MM05, MM06", "Available modules", "Placing a package in a module folder and adding it to a running install.",
            "GET /api/v1/admin/modules/available"),
    Pending("access", "MM10, MM11", "Access: modules by roles", "Entitlement per role and the activation policy of each module.",
            "GET /api/v1/admin/modules/access"),
    Pending("setup-add", "MM05, MM06", "Add modules", "Adding a placed package to the running install.", "POST /api/v1/admin/modules/{id}/add"),
    Pending("setup-grant", "MM10", "Grant modules to roles", "Entitlement per role.", "POST /api/v1/admin/modules/{id}/grant"),
    Pending("setup-check", "MM10, MM11", "Check what a role sees", "The effective set of a person of a role.", "GET /api/v1/admin/modules/access"),
    Pending("switching", "MM11", "Switching modules for yourself", "The activation policy and the person's activation row.",
            "PUT /api/v1/modules/mine/{id}"),
)}

#: statuses that mean "this server does not know the endpoint yet"
NOT_BUILT = (404, 405, 501)


async def read(backend, key: str, ident) -> dict:
    """Asks the server for a pending part's data: ``{state: "ready", data}`` when it answers, ``{state: "unavailable", pending}`` when it does not know
    the endpoint yet, ``{state: "error", pending, detail}`` for any other failure. Only the administrator parts are read (``available``, ``access``)."""
    pending = PENDING[key]
    path = pending.endpoint.split(" ", 1)[1].replace("/api/v1/admin", "", 1)
    try:
        return {"state": "ready", "data": await backend.admin("GET", path, ident)}
    except BackendError as e:
        if e.status in NOT_BUILT:
            return {"state": "unavailable", "pending": pending.as_dict()}
        return {"state": "error", "pending": pending.as_dict(), "detail": e.detail}
