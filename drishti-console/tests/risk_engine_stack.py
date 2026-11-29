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

"""The browser files' servers with the risk routes on the engines (docs/plans/I9A_ANALYSIS.md, section 6, T7 and T8; i9a lane T): the one place a
file asks for ``var.route``, ``var.consumers.route``, ``exposure.route`` and ``simm.route`` set to ``engine`` (the shipped defaults are
``in-tree``), so the harness cases of T13 are one function. The environment is the settings the shipped ``config/engines/*.yaml`` read; nothing else
is overridden and no shipped default is changed to make a test pass.

A case the engine is still short for is marked :data:`EXPECTED_RED` (a ``pytest.mark.xfail``, not a skip): a run reports it as ``xfailed``
(expected-red) with the cause, and as ``xpassed`` the day it passes (the lane that closes the cause removes the marker). The drill reads both."""
from __future__ import annotations

import pytest

from var_stack import shared_lake, var_server

#: every family of the risk routes on the engine
ENGINE_ROUTES = {"DRISHTI_VAR_ROUTE": "engine", "DRISHTI_VAR_CONSUMERS_ROUTE": "engine", "DRISHTI_EXPOSURE_ROUTE": "engine", "DRISHTI_SIMM_ROUTE": "engine"}


def routes(**families: str) -> dict[str, str]:
    """The settings of the route switches: ``routes(var="engine", simm="engine")``; the others keep the shipped default."""
    names = {"var": "DRISHTI_VAR_ROUTE", "consumers": "DRISHTI_VAR_CONSUMERS_ROUTE", "exposure": "DRISHTI_EXPOSURE_ROUTE", "simm": "DRISHTI_SIMM_ROUTE"}
    return {names[k]: v for k, v in families.items()}


def _red_errors() -> tuple[type[BaseException], ...]:
    """What a case that is short of the in-tree answer raises: a failed assertion, a page that never paints (Playwright's timeout), an HTTP error
    answer. A server that did not start or died (a RuntimeError, ``pytest.fail``, a refused connection) is none of these: it stays an ERROR, never an
    excused case (an xfail without ``raises`` would excuse that too)."""
    import urllib.error
    errors: list[type[BaseException]] = [AssertionError, urllib.error.HTTPError]
    try:
        from playwright.sync_api import TimeoutError as PlaywrightTimeout
        errors.append(PlaywrightTimeout)
    except ImportError:
        pass
    return tuple(errors)


def expected_red(cause: str, what: str = "the engine path is short of the in-tree answer's keys"):
    """The marker of a case red until its lane lands: ``@expected_red("V14")``; the drill's lane log lists every case it excused
    (tools/drillkit/drill_timings.py)."""
    return pytest.mark.xfail(strict=False, raises=_red_errors(), reason=f"EXPECTED-RED [{cause}] {what} (docs/plans/I9A_ANALYSIS.md)")


def engine_stack(tmp_path_factory, **more: str):
    """A server and console over the shared lake with every risk route on the engine (``more``: further settings, e.g. the synthetic history)."""
    yield from var_server(tmp_path_factory, shared_lake(tmp_path_factory), route="engine", DRISHTI_VAR_SCENARIO_WINDOW="all", **more)


class Faults:
    """What a page logs to its console as an error, and its uncaught errors: attach before the page loads, read after."""

    def __init__(self, pg):
        self.errors: list[str] = []
        pg.on("pageerror", lambda e: self.errors.append(f"pageerror: {e}"))
        pg.on("console", lambda m: self.errors.append(f"console: {m.text}") if m.type == "error" else None)
