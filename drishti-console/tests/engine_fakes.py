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

"""The tests' stand-in for the core client's one engine call (``BackendClient.engine``, KERNEL_AND_MODULES.md C7): a test writes its fake per
engine, as the engine sees the path (``var(method, "/scope", ident, **params)``), and this hands each call of the module's API
(``/risk/var/scope``) to it. ``patch`` puts the call on a real backend; ``method`` is the call for a fake backend class
(``engine = engine_fakes.method``)."""
from __future__ import annotations

#: (the module's prefix after /api/v1, the fake's name, what the fake's path starts with)
ROUTES = (("/risk/var", "var", ""), ("/risk/exposure", "exposure", ""), ("/risk/mr", "pivot", "/mr"), ("/risk/simm", "simm", "/simm"),
          ("/risk/frtb", "frtb", "/frtb"), ("/risk/sensitivities", "frtb", "/sensitivities"), ("/risk/risk-factors", "frtb", "/risk-factors"))


def _route(path: str):
    for prefix, name, keep in ROUTES:
        if path == prefix or path.startswith(prefix + "/") or path.startswith(prefix + "?"):
            return name, keep + path[len(prefix):]
    raise AssertionError(f"no fake engine for {path}")


async def _call(fns: dict, method_: str, path: str, ident, body=None, raw=False, accept="", timeout=None, **params):
    name, sub = _route(path)
    fn = fns.get(name)
    if fn is None:
        raise AssertionError(f"the test gave no fake {name} for {path}")
    kw = dict(params)
    if body is not None:
        kw["body"] = body
    if raw:
        kw["raw"] = True
    if accept:
        kw["accept"] = accept
    return await fn(method_, sub, ident, **kw)


def _params(pairs) -> dict:
    """A call's query pairs as the fakes read them: a repeated parameter becomes a list."""
    out: dict = {}
    for k, v in pairs or []:
        out[k] = (out[k] + [v] if isinstance(out[k], list) else [out[k], v]) if k in out else v
    return out


def _upstream(path: str, result):
    """A fake's answer as the server's streamed answer (``BackendClient.open_stream``): JSON, or a (bytes, headers) pair for a download."""
    import json

    from module_api_fake import Upstream

    if isinstance(result, tuple) and len(result) == 2 and isinstance(result[0], (bytes, bytearray)):
        head = {str(k).lower(): v for k, v in dict(result[1]).items()}
        media = head.get("content-type") or ("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" if ".xlsx" in path else "application/json")
        return Upstream(bytes(result[0]), media=media, **({"content_disposition": head["content-disposition"]} if head.get("content-disposition") else {}))
    if isinstance(result, (bytes, bytearray)):
        return Upstream(bytes(result), media="application/octet-stream")
    return Upstream(b"" if result is None else json.dumps(result).encode(), status=204 if result is None else 200)


async def _stream(fns: dict, method_: str, path: str, ident, params, content, headers):
    import json

    accept = (headers or {}).get("Accept", "")
    raw = bool(accept) or path.split("?")[0].endswith((".xlsx", "/csv", "/jsonl", "/template", ".csv"))
    got = await _call(fns, method_, path, ident, json.loads(content) if content else None, raw, accept, None, **_params(params))
    return _upstream(path, got)


def stream(self, method_, path, ident, *, params=None, content=None, headers=None, read_timeout=None):
    """The module API proxy's call (``BackendClient.open_stream``) of a fake backend class (``open_stream = engine_fakes.stream``): each path of
    the module's API to the class's own ``var``, ``exposure``, ``frtb``, ``simm`` or ``pivot``, the answer made into the streamed one."""
    fns = {n: getattr(self, n) for n in ("var", "exposure", "frtb", "simm", "pivot") if hasattr(self, n)}
    return _stream(fns, method_, path, ident, params, content, headers)


def patch(monkeypatch, backend, **fns) -> None:
    """``backend.engine`` handing each module path to the fake of its engine (``var=``, ``exposure=``, ``frtb=``, ``simm=``, ``pivot=``)."""
    async def engine(method_, path, ident, /, body=None, raw=False, accept="", timeout=None, **params):
        return await _call(fns, method_, path, ident, body, raw, accept, timeout, **params)
    monkeypatch.setattr(backend, "engine", engine, raising=False)

    async def open_stream(method_, path, ident, *, params=None, content=None, headers=None, read_timeout=None):
        return await _stream(fns, method_, path, ident, params, content, headers)
    monkeypatch.setattr(backend, "open_stream", open_stream, raising=False)


async def method(self, method_, path, ident, /, body=None, raw=False, accept="", timeout=None, **params):
    """The engine call of a fake backend class: each module path to the class's own ``var``, ``exposure``, ``frtb``, ``simm`` or ``pivot``."""
    fns = {n: getattr(self, n) for n in ("var", "exposure", "frtb", "simm", "pivot") if hasattr(self, n)}
    return await _call(fns, method_, path, ident, body, raw, accept, timeout, **params)


# ---------------------------------------------------------------------------------------------------------------------------------------- i9a lane T
#: the recorded in-tree answer shapes of i7n (testing/drishti-modules-it/src/test/resources/shapes/i7n/<family>/<case>.json): what a fake of the engine
#: returns when a test wants "the answer the pages were written against"
SHAPES = None


def recorded_answer(family: str, case: str) -> dict:
    """A fake's answer built from the recorded shape of ``family``/``case`` (docs/plans/I9A_ANALYSIS.md, T13): every recorded key, a placeholder of its
    type (0, "", False, one element in each array, an empty object for a null); a test that needs a figure sets it on the result. The files are
    recorded once from the i8 packaged server and never edited by a code lane."""
    import json
    from pathlib import Path
    root = Path(__file__).resolve().parents[2] / "testing" / "drishti-modules-it" / "src" / "test" / "resources" / "shapes" / "i7n"
    rec = json.loads((root / family / f"{case}.json").read_text())
    return _build(rec["shape"])


def _build(shape):
    if isinstance(shape, dict):
        if "[]" in shape:
            inner = shape["[]"]
            return [] if inner == "empty" else [_build(inner)]
        return {k: _build(v) for k, v in shape.items()}
    kinds = str(shape).split("|")
    return 0 if "number" in kinds else False if "boolean" in kinds else "" if "string" in kinds else None
