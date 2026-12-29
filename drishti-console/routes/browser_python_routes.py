# Project Drishti · Any data. Any domain. One grammar.
#
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
# All rights reserved.
#
# PROPRIETARY AND CONFIDENTIAL.
#
# This file is the confidential and proprietary property of Ashutosh Sinha.
# Copying, use, modification, distribution or disclosure of this
# file, via any medium, is strictly prohibited except with the express prior
# written permission of the copyright holder.
#
# See the LICENSE file in the root of this repository.


"""Python in the browser for previews (core/browser_python.py): the table a page gets and the accepted function files. Off unless
elements.python.enabled: every route here answers 404 then, as the runner's worker address does (core/app.py)."""
from __future__ import annotations

import re

from fastapi import APIRouter, Request
from fastapi.responses import FileResponse, JSONResponse, PlainTextResponse

from core import elements_pin
from routes.common import ident

router = APIRouter(include_in_schema=False)
PYTHON_WORKER_PATH = "elements/drishti-python/drishti_python-worker.js"   # core/app.py PYTHON_WORKER, under the pinned Elements
SHA = re.compile(r"^[0-9a-f]{64}$")
MODULE = re.compile(r"^[a-z][a-z0-9_-]{0,63}$")


def _off() -> PlainTextResponse:
    return PlainTextResponse("Not found", status_code=404, headers={"Cache-Control": "no-store"})


@router.get("/api/elements/python")
async def python_table(request: Request):
    """The host-set options of the runner: the runtime's address (Calc's), the worker's and the accepted functions of the active modules.
    404 while the switch is off; ``runtimeBase`` empty while no runtime is installed (the runner then says unavailable)."""
    st = request.app.state
    if not getattr(st, "python_enabled", False) or ident(request) is None:
        return _off()
    st.python_functions.refresh(st.module_parts)
    runtime = st.calc.runtime
    return JSONResponse({"runtimeBase": runtime.base if runtime.installed else "", "runtime": runtime.version,
                         "workerUrl": elements_pin.URL + "/" + PYTHON_WORKER_PATH, "functions": st.python_functions.table(), "preview": True},
                        headers={"Cache-Control": "private, no-store"})


@router.get("/static/modules/{module}/{sha}/{path:path}")
async def python_file(request: Request, module: str, sha: str, path: str):
    """An accepted browser function's file: immutable (its address names its SHA-256); anything else of a module is not served here."""
    st = request.app.state
    if not getattr(st, "python_enabled", False) or not MODULE.match(module) or not SHA.match(sha):
        return _off()
    st.python_functions.refresh(st.module_parts)
    f = st.python_functions.file(module, sha, path)
    if f is None or not f.is_file():
        return _off()
    return FileResponse(f, media_type="text/plain; charset=utf-8", headers={"Cache-Control": "public, max-age=31536000, immutable"})
