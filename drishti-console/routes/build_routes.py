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

"""Build workbench, step 4 (docs/guides/RACHANA_REFERENCE.md): My designs (``/build``), New (``/build/new``) and a Design's
page (``/build/d/{id}``). A Design is kept by the server, per user; this console holds nothing, so a restart loses nothing and two
consoles show the same Designs. The JSON routes below are thin: they check what the browser sent (limits, shapes), forward it to
``/api/v1/builder/designs`` with the signed-in user's identity, and render the server's preview to HTML. Counts only are logged."""
from __future__ import annotations

import json
import logging

from fastapi import APIRouter, Request
from fastapi.responses import JSONResponse, RedirectResponse, Response

from core import builder, controls, designs, partial, sutra_diff, sutra_pages
from core.backend import BackendError
from core.csrf import BodyError, json_body
from core.builder import Limits as _Limits
from routes.common import ident, render

router = APIRouter(prefix="/build", include_in_schema=False)
LOG = logging.getLogger("drishti.console.build")


def _refuse(status: int, detail: str, **more) -> JSONResponse:
    return JSONResponse({"code": "DRS-5005" if status == 413 else "DRS-5001", "detail": detail, **more}, status_code=status)


def _error(e: BackendError, **more) -> JSONResponse:
    return JSONResponse({"code": e.code, "detail": e.detail, **more}, status_code=e.status)


def _studio_kind(request: Request) -> str:
    return str(request.app.state.settings.get("builder.studio_kind", "sample") or "sample")


async def _body(request: Request) -> dict:
    body = await json_body(request, limit=_Limits.of(request.app).max_total_bytes * 2 + 65536)
    if not isinstance(body, dict):
        raise BodyError(400, "send a JSON object")
    return body


# ---- pages --------------------------------------------------------------------------------------------------------------

TILES_COOKIE = "drishti_build_tiles"


@router.get("")
async def home(request: Request, type: str = "", q: str = "", tiles: str = ""):  # noqa: A002 (the address's word)
    """The Build home (docs/architecture/THIN_CONSOLE_DESIGN.md section 8.1): a rail of every kind this person may build, grouped Data, Screens,
    Analysis and Work, each with its count; the middle lists the chosen kind with its lineage (what each uses, what uses it); ``q`` searches
    every kind at once. The four task tiles show on a first visit, until the person hides them (``tiles=0``; ``tiles=1`` shows them again,
    both kept in a cookie of this browser)."""
    return await build_home(request, type, q, tiles)


async def build_home(request: Request, type_id: str = "", q: str = "", tiles: str = "", error: BackendError | None = None) -> Response:
    """The Build home's page; ``error``: what a start that failed elsewhere (Studio's old addresses) says on it."""
    from core import build_registry, menus

    ctx = {"me": ident(request), "bi_me": getattr(request.state, "bi_me", None) or {},
           "pack_switcher": getattr(request.state, "pack_switcher", None) or [], "PRODUCT": ""}
    reg = build_registry.loaded()
    from core import modules
    mine = [t for t in reg.types() if not modules.tag_hidden(t.domain) and all(menus.holds(request, str(n), ctx) for n in t.requires)]
    rows = await build_registry.gather(request, mine)
    lineage = build_registry.used_by(rows)
    words = [w for w in q.lower().split() if w]
    chosen = reg.get(type_id) if any(t.id == type_id for t in mine) else None
    if chosen is None and not words:
        chosen = reg.get("drafts")
    if words:
        listed = [it for t in mine if t.group != "work" for it in rows.get(t.id) or [] if build_registry.matches(it, words)]
    else:
        listed = list(rows.get(chosen.id) or []) if chosen else []
    from routes.module_admin_routes import needs as _needs        # saved work that uses a module that is off or removed: kept, marked
    needs = await _needs(request, [{"id": it.ref, "text": " ".join([it.name, it.kind, it.href, *it.uses, repr(it.extra)])} for it in listed]
                         ) if request.app.state.module_parts.snapshot.gone else {}
    design_error = error or getattr(request.state, "build_design_error", None)
    show_tiles = tiles == "1" or (tiles != "0" and request.cookies.get(TILES_COOKIE) != "hide")
    groups = [{"id": g, "label": label, "types": [t for t in mine if t.group == g]} for g, label in build_registry.GROUPS]
    tasks = [{"id": tid, "label": label, "blurb": blurb, "count": sum(len(rows.get(t.id) or []) for t in mine if t.task == tid),
              "first": next((t.id for t in mine if t.task == tid), "")} for tid, label, blurb in build_registry.TASKS]
    data = getattr(request.state, "build_designs", None) or {}
    designs = sorted(data.get("designs") or [], key=lambda d: d.get("updated", 0), reverse=True)
    page = render(request, "build/home.html", status_code=design_error.status if design_error else 200, groups=groups, rows=rows,
                  lineage=lineage, chosen=chosen, listed=listed, q=q, tasks=[t for t in tasks if t["first"]], show_tiles=show_tiles,
                  news=[t for t in mine if t.new], designs=designs, limits=data.get("limits") or {}, design_error=design_error,
                  for_you=bool(ctx["bi_me"].get("enabled")) and not words and not type_id, screen="build", needs=needs)
    if tiles == "0":
        page.set_cookie(TILES_COOKIE, "hide", max_age=400 * 86400, samesite="lax", httponly=True)
    elif tiles == "1":
        page.delete_cookie(TILES_COOKIE)
    return page


@router.get("/new")
async def new_page(request: Request):
    """New: bring data (files, a folder, a schema, stored entities, an example, an existing Sutra), then start."""
    me = ident(request)
    examples = request.app.state.examples
    cards = []
    for name in examples.names():
        ex = examples.get(name)
        if ex:
            summary = next((ln.strip() for ln in ex.readme.splitlines()[1:] if ln.strip() and not ln.startswith("#")), "")
            cards.append({"name": ex.name, "title": ex.title, "kind": ex.kind, "summary": summary[:220]})
    try:
        sutras = await request.app.state.backend.sutras(me)
    except BackendError:
        sutras = []
    limits = _Limits.of(request.app).as_dict()
    if sutra_pages.enabled(request.app.state.settings, "build_new"):          # ui.sutra_pages: the page as a Sutra; Jinja below is the fallback
        record = sutra_pages.build_new_record(limits, cards, sutras, _studio_kind(request), request.app.state.templates.env.globals["designer_on"]())
        vm = await sutra_pages.view(request, "build_new", record, me)
        if vm is not None:
            return render(request, "sutra_page.html", view=vm, page="build_new", screen="build", head_css=["drishti_build.css"],
                          scripts=["drishti_build-files.js", "drishti_build-new-host.js"], example=request.query_params.get("example", ""))
    return render(request, "build/new.html", limits=limits, examples=cards, sutras=sutras,
                  studio_kind=_studio_kind(request), screen="build")


@router.get("/shape")
async def shape_moved(request: Request):
    """The shape extractor is the Data step of New now; the old address keeps working (query kept)."""
    q = request.url.query
    return RedirectResponse("/build/new" + (f"?{q}" if q else "") + "#files", status_code=302)


@router.get("/d/{id_}")
async def design_page(request: Request, id_: str, tab: str = "", sample: str = "", share: str = "", notice: str = ""):
    """The workbench: a Design's data, its canvas over the real preview, the YAML, the inspector, problems and tests.
    With ``?share=token`` it is the read-only view a share link opens (Sutra, operations, sample names)."""
    if share:
        from routes import ship_routes
        return await ship_routes.shared_page(request, id_, share)
    try:
        design = await request.app.state.backend.designs("GET", f"/{id_}", ident(request))
    except BackendError as e:
        return render(request, "build/design.html", status_code=e.status, design=None, error=e, screen="build",
                      limits=_Limits.of(request.app).as_dict())
    if design.get("base") and not design.get("samples"):
        # a Design of a pack's Sutra with nothing to draw on: the first record of the pack's samples its match holds for (Samples says so)
        try:
            design = await request.app.state.backend.designs("POST", f"/{id_}/samples", ident(request), {"pack": True})
        except BackendError as e:
            LOG.info("design %s: no pack sample for %s (%s)", id_, design.get("base"), e.code)
    settings = await request.app.state.backend.studio_settings(ident(request))
    review = bool(settings.get("review"))
    try:
        binding = await request.app.state.backend.designs("GET", "/binding", ident(request))
    except BackendError:
        binding = {}
    init = {"fileBinding": bool(binding.get("enabled")), "boundFile": design.get("boundFile") or "", "shared": bool(design.get("shared")),
            "bindDir": binding.get("dir") or "", "baseMoved": design.get("baseMoved") or None, "id": design["id"], "samples": design.get("samples") or [], "opsAt": design.get("opsAt", 0), "opsCount": len(design.get("ops") or []) if "opsCount" not in design else design["opsCount"],
            "status": design.get("status", "draft"),
            "tab": tab if tab in ("design", "yaml", "summary", "notes", "split") else "", "sample": sample, "canSave": bool(settings.get("save")), "review": review,
            "notice": notice[:300], "base": design.get("base") or "", "notes": design.get("notes") or "", "about": design.get("about") or "", "form": design.get("form") or ""}
    return render(request, "build/design.html", design=design, init=init, error=None, screen="build", limits=_Limits.of(request.app).as_dict(),
                  examples=request.app.state.examples.names())


# ---- designs -------------------------------------------------------------------------------------------------------------

@router.post("/designs")
async def create_design(request: Request):
    """Body ``{name, kind, sutra, base, notes, empty}``; ``empty`` starts from a minimal Sutra for the kind."""
    body = await _body(request)
    send = {k: body[k] for k in ("name", "kind", "sutra", "base", "notes") if isinstance(body.get(k), str)}
    send.setdefault("kind", _studio_kind(request))
    if body.get("empty") and not send.get("sutra"):
        send["sutra"] = designs.new_sutra(send["kind"])
    backend, me = request.app.state.backend, ident(request)
    try:
        made = await backend.designs("POST", "", me, send)
        if send.get("base"):                               # Studio's test entities of that Sutra become samples of the Design
            made["migrated"] = await designs.migrate_tests(backend, me, made["id"], send["base"])
        return JSONResponse(made, status_code=201)
    except BackendError as e:
        return _error(e)


@router.get("/designs/{id_}")
async def read_design(request: Request, id_: str):
    """The Design as the server keeps it (revision, Sutra, samples, log position): what the workbench reloads after a 409."""
    try:
        return await request.app.state.backend.designs("GET", f"/{id_}", ident(request))
    except BackendError as e:
        return _error(e)


@router.patch("/designs/{id_}")
async def update_design(request: Request, id_: str):
    body = await _body(request)
    send = {k: body[k] for k in ("name", "kind", "notes", "sutra") if isinstance(body.get(k), str)}
    try:
        return await request.app.state.backend.designs("PATCH", f"/{id_}", ident(request), send)
    except BackendError as e:
        return _error(e)


@router.delete("/designs")
async def delete_scratch(request: Request):
    """My designs, "Delete scratch designs": every unnamed design of the signed-in user (the server counts how many)."""
    try:
        return await request.app.state.backend.designs("DELETE", "", ident(request), scratch="true")
    except BackendError as e:
        return _error(e)


@router.delete("/designs/{id_}")
async def delete_design(request: Request, id_: str):
    try:
        await request.app.state.backend.designs("DELETE", f"/{id_}", ident(request))
    except BackendError as e:
        return _error(e)
    return Response(status_code=204)


@router.post("/designs/{id_}/duplicate")
async def duplicate_design(request: Request, id_: str):
    body = await _body(request) if int(request.headers.get("content-length") or 0) else {}
    try:
        return JSONResponse(await request.app.state.backend.designs("POST", f"/{id_}/duplicate", ident(request),
                                                                    {"name": body.get("name")} if isinstance(body.get("name"), str) else {}),
                            status_code=201)
    except BackendError as e:
        return _error(e)


@router.post("/examples/{name}/open")
async def open_example(request: Request, name: str):
    """Every example opens as a new Design that is a copy: its Sutra, its JSON as a sample, its README as notes. The files in
    docs/guides/examples are only read."""
    ex = request.app.state.examples.get(name)
    if ex is None:
        return JSONResponse({"code": "NOT_FOUND", "detail": "no such example"}, status_code=404)
    backend, me = request.app.state.backend, ident(request)
    try:
        design = await designs.copy_example(backend, ex, me, _studio_kind(request))
    except BackendError as e:
        return _error(e)
    return JSONResponse({"id": design["id"], "url": f"/build/d/{design['id']}"}, status_code=201)


# ---- samples ---------------------------------------------------------------------------------------------------------------

@router.post("/designs/{id_}/files")
async def add_files(request: Request, id_: str):
    """Body ``{files: [{name, text}]}`` (.json: one document; .jsonl: one per line). 413 DRS-5005 over a whole-request limit; a
    file that cannot be used is listed with its problems and the rest are kept."""
    limits = _Limits.of(request.app)
    body = await json_body(request, limit=limits.max_total_bytes * 2 + 65536)      # JSON escaping can double text; chunked bodies too
    try:
        samples, report = builder.read_files(body.get("files") if isinstance(body, dict) else None, limits)
    except builder.TooBig as e:
        return _refuse(413, str(e))
    except ValueError as e:
        raise BodyError(400, str(e))
    if not samples:
        return _refuse(422, "no usable sample: every file had a problem", files=report)
    try:
        design = await request.app.state.backend.designs("POST", f"/{id_}/samples", ident(request), {"samples": samples})
    except BackendError as e:
        return _error(e, files=report)
    LOG.info("design %s: %d file(s), %d sample(s), %d with problems", id_, len(report), len(samples), sum(1 for f in report if f["problems"]))
    return {**design, "files": report}


@router.post("/designs/{id_}/samples")
async def add_samples(request: Request, id_: str):
    """Store references (``{refs: {kind, ids | count}}``) or synthetic samples (``{schema, count}``): forwarded as sent."""
    body = await _body(request)
    send = {k: body[k] for k in ("refs", "schema", "count") if k in body}
    if not send:
        raise BodyError(400, "send 'refs' ({kind, ids|count}) or 'schema' (with 'count')")
    try:
        return await request.app.state.backend.designs("POST", f"/{id_}/samples", ident(request), send)
    except BackendError as e:
        return _error(e)


@router.delete("/designs/{id_}/samples")
async def remove_sample(request: Request, id_: str, name: str = ""):
    try:
        return await request.app.state.backend.designs("DELETE", f"/{id_}/samples", ident(request), name=name)
    except BackendError as e:
        return _error(e)


# ---- data, preview, auto-design ----------------------------------------------------------------------------------------------

@router.get("/designs/{id_}/shape")
async def shape(request: Request, id_: str):
    try:
        return await request.app.state.backend.designs("POST", f"/{id_}/shape", ident(request), {})
    except BackendError as e:
        return _error(e)


@router.get("/designs/{id_}/shape/download")
async def download(request: Request, id_: str, kind: str = "shape"):
    """``kind=shape``: shape.json (the schema with its x-drishti annotations); ``kind=schema``: plain JSON Schema."""
    if kind not in ("shape", "schema"):
        return _refuse(400, "kind must be 'shape' or 'schema'")
    try:
        result = await request.app.state.backend.designs("POST", f"/{id_}/shape", ident(request), {})
    except BackendError as e:
        return _error(e)
    schema = result.get("schema") or {}
    text = json.dumps(schema if kind == "shape" else builder.plain_schema(schema), indent=2, ensure_ascii=False)
    name = "shape.json" if kind == "shape" else "schema.json"
    return Response(text, media_type="application/json", headers={"Content-Disposition": f'attachment; filename="{name}"', "Cache-Control": "no-store"})


def _html(request: Request, vm) -> str:
    return request.app.state.templates.get_template("studio/_preview.html").render(vm=vm) if vm else ""


async def _salvage(request: Request, id_: str, yaml_text: str, error: str, sample: str = "", document=None, kind: str = "") -> dict:
    """The located problems of a refused Sutra and, when each sits inside a panel, the preview of the Sutra without those panels
    (``previewHtml``, ``dropped``): a wrong expression costs its panel, not the canvas (UX-02). Nothing is saved."""
    problems = partial.locate(yaml_text, partial.parse_problems(error))
    out: dict = {"checkProblems": problems}
    panels = {p["panel"] for p in problems if p.get("panel")}
    if not problems or len(panels) == 0 or any("panel" not in p for p in problems):
        return out
    me, backend = ident(request), request.app.state.backend
    try:
        if document is None:
            design = await backend.designs("GET", f"/{id_}", me)
            kind = kind or design.get("kind") or ""
            names = [s.get("name") for s in design.get("samples") or [] if s.get("type") != "ref"]
            name = sample if sample in names else (names[0] if names else "")
            if not name:
                return out
            document = await backend.designs("GET", f"/{id_}/samples/document", me, name=name)
        vm = await backend.preview(partial.without_panels(yaml_text, panels), kind or _studio_kind(request), "SAMPLE", me, document=document)
    except BackendError:
        return out
    out["previewHtml"] = _html(request, vm)
    out["dropped"] = [p for p in problems if p.get("panel")]
    return out


@router.get("/designs/{id_}/preview/panels")
async def preview_panels(request: Request, id_: str, sample: str = "", panels: str = ""):
    """Some panels of the Design's preview as ready HTML, built with the controls' values (``?panels=schedule&ctl.legs=1``): what the
    Controls tab's small preview asks for when a control changes, and the controls themselves (options and values as the server resolved
    them). The same answer as the page's ``/v/<kind>/<id>/panels``, for a Design's sample."""
    ctl = controls.of(request)
    params = {"sample": sample or None, **({"panels": ",".join(p for p in panels.split(",") if p) or "-"} if panels else {}), **ctl}
    try:
        vm = await request.app.state.backend.designs("GET", f"/{id_}/preview", ident(request), **params)
    except BackendError as e:
        return _error(e)
    env = request.app.state.templates.env
    module = env.get_template("_macros/panels.html").module
    parts = env.get_template("_macros/view.html").module
    return {"panels": [{"id": p["id"], "kind": p["kind"], "title": p.get("title") or "", "html": str(module.panel(p, True))} for p in vm.get("panels") or []],
            "strip": str(parts.strip(vm)).strip(), "controls": vm.get("controls") or [], "selects": vm.get("selects") or []}


@router.get("/designs/{id_}/preview")
async def preview(request: Request, id_: str, sample: str = ""):
    """The Design's Sutra against one of its samples, as Studio draws it. A stored entity the user may not open is a 403 'no access'."""
    ctl = controls.of(request)
    try:
        vm = await request.app.state.backend.designs("GET", f"/{id_}/preview", ident(request), sample=sample or None, **ctl)
    except BackendError as e:
        if e.code == "DRS-2002":
            try:
                design = await request.app.state.backend.designs("GET", f"/{id_}", ident(request))
            except BackendError:
                return _error(e)
            got = await _salvage(request, id_, design.get("sutra") or "", e.detail, sample)
            if got["checkProblems"]:
                return {"sample": sample, **got}
        return _error(e)
    return {"previewHtml": _html(request, vm), "sample": sample, "controls": vm.get("controls") or [], "selects": vm.get("selects") or []}


@router.post("/designs/{id_}/autodesign")
async def autodesign(request: Request, id_: str):
    """Drafts a Sutra from the Design's samples and keeps it as the Design's Sutra (a new revision)."""
    try:
        result = await request.app.state.backend.designs("POST", f"/{id_}/autodesign", ident(request), {})
    except BackendError as e:
        return _error(e)
    result["previewHtml"] = _html(request, result.pop("preview", None))
    LOG.info("design %s auto-designed: %d sample(s), %d panel(s) pruned", id_, result.get("samples", 0), len(result.get("pruned") or []))
    return result



# ---- the workbench: operations, undo, check, suggestions, a file ---------------------------------------------------------------

async def _drawn(request: Request, id_: str, result: dict, sample: str = "") -> dict:
    """An ops/undo/redo answer with its preview view model replaced by the HTML Studio draws (the server sends the model). A Sutra the
    server refused comes back as ``checkProblems`` (located) with the preview of its other panels, not as an error string."""
    result["previewHtml"] = _html(request, result.pop("preview", None))
    if result.get("previewError") and result.get("yaml"):
        got = await _salvage(request, id_, result["yaml"], result["previewError"], sample)
        if got["checkProblems"]:
            result.pop("previewError")
            result.update(got)
    return result


@router.post("/designs/{id_}/ops")
async def apply_ops(request: Request, id_: str):
    """Body ``{baseRev, ops, sample?}``: the server's ``/ops``. A stale ``baseRev`` is its ``409 DRS-5007`` (nothing changed)."""
    body = await _body(request)
    send = {k: body[k] for k in ("baseRev", "ops", "sample") if k in body}
    try:
        return await _drawn(request, id_, await request.app.state.backend.designs("POST", f"/{id_}/ops", ident(request), send), send.get("sample") or "")
    except BackendError as e:
        return _error(e)


async def _step(request: Request, id_: str, move: str):
    body = await _body(request)
    try:
        return await _drawn(request, id_, await request.app.state.backend.designs("POST", f"/{id_}/{move}", ident(request), {k: body[k] for k in ("baseRev",) if k in body}))
    except BackendError as e:
        return _error(e)


@router.post("/designs/{id_}/undo")
async def undo(request: Request, id_: str):
    """Body ``{baseRev?}``: takes the last step of the Design's log back."""
    return await _step(request, id_, "undo")


@router.post("/designs/{id_}/redo")
async def redo(request: Request, id_: str):
    """Body ``{baseRev?}``: brings back the step undo took."""
    return await _step(request, id_, "redo")


@router.post("/designs/{id_}/check")
async def check(request: Request, id_: str):
    """The panel by sample matrix of the Design (the server's one checker)."""
    try:
        return await request.app.state.backend.designs("POST", f"/{id_}/check", ident(request), {})
    except BackendError as e:
        if e.code == "DRS-2002":     # the Sutra does not compile: say where, as Problems (UX-02)
            try:
                design = await request.app.state.backend.designs("GET", f"/{id_}", ident(request))
            except BackendError:
                return _error(e)
            return _error(e, checkProblems=partial.locate(design.get("sutra") or "", partial.parse_problems(e.detail)))
        return _error(e)


@router.post("/designs/{id_}/suggest")
async def suggest(request: Request, id_: str):
    """Body ``{path, at?}``: the panel kinds that suit a field of the Design's shape, best first, each with options and a reason."""
    body = await _body(request)
    if not isinstance(body.get("path"), str) or not body["path"].startswith("$"):
        raise BodyError(400, "send 'path', the field to suggest panels for, for example \"$.profile\"")
    me, backend = ident(request), request.app.state.backend
    try:
        shape = await backend.designs("POST", f"/{id_}/shape", me, {})
        send = {"shape": {"schema": shape.get("schema"), "roles": shape.get("roles")}, "path": body["path"]}
        if isinstance(body.get("at"), str):
            send["at"] = body["at"]
        return await backend.builder_suggest(send, me)
    except BackendError as e:
        return _error(e)


@router.post("/designs/{id_}/preview-file")
async def preview_file(request: Request, id_: str):
    """Body ``{document}``: the Design's Sutra against any JSON document, drawn at once and kept nowhere ("try it on the spot")."""
    body = await _body(request)
    if "document" not in body:
        raise BodyError(400, "send 'document', the JSON to preview the design against")
    me, backend = ident(request), request.app.state.backend
    try:
        design = await backend.designs("GET", f"/{id_}", me)
        if not (design.get("sutra") or "").strip():
            return _refuse(400, "this design has no Sutra yet")
        vm = await backend.preview(design["sutra"], design.get("kind") or _studio_kind(request), "SAMPLE", me, document=body["document"])
    except BackendError as e:
        if e.code == "DRS-2002":
            got = await _salvage(request, id_, design.get("sutra") or "", e.detail, document=body["document"], kind=design.get("kind") or "")
            if got["checkProblems"]:
                return got
        return _error(e)
    return {"previewHtml": _html(request, vm)}


@router.get("/designs/{id_}/sample")
async def sample_document(request: Request, id_: str, name: str = ""):
    """One brought sample's JSON (the YAML editor completes fields from it); a stored entity keeps no document."""
    try:
        return await request.app.state.backend.designs("GET", f"/{id_}/samples/document", ident(request), name=name)
    except BackendError as e:
        return _error(e)


# ---- the About tab ---------------------------------------------------------------------------------------------------------

@router.get("/designs/{id_}/about")
async def about_read(request: Request, id_: str, sample: str = ""):
    """The Design's saved About text and its card (page text, panel text, glossary, lint) over a sample."""
    try:
        return await request.app.state.backend.designs("GET", f"/{id_}/about", ident(request), sample=sample or None)
    except BackendError as e:
        return _error(e)


@router.post("/designs/{id_}/about/preview")
async def about_preview(request: Request, id_: str):
    """Body ``{text, sample?}``: the card for the text in the editor; nothing is saved."""
    body = await _body(request)
    try:
        return await request.app.state.backend.designs("POST", f"/{id_}/about/preview", ident(request), {k: body[k] for k in ("text", "sample") if k in body})
    except BackendError as e:
        return _error(e)


@router.put("/designs/{id_}/about")
async def about_save(request: Request, id_: str):
    """Body ``{baseRev, text, sample?}``: keeps the text as a step of the Design's log (undo and revisions cover it). A stale revision is 409."""
    body = await _body(request)
    try:
        return await request.app.state.backend.designs("PUT", f"/{id_}/about", ident(request), {k: body[k] for k in ("baseRev", "text", "sample") if k in body})
    except BackendError as e:
        return _error(e)


# ---- the Form tab ------------------------------------------------------------------------------------------------------------

@router.get("/designs/{id_}/form")
async def form_read(request: Request, id_: str):
    """The Design's saved search form with the field palette of its samples, a starter and the form now in force for the kind."""
    try:
        return await request.app.state.backend.designs("GET", f"/{id_}/form", ident(request))
    except BackendError as e:
        return _error(e)


@router.post("/designs/{id_}/form/preview")
async def form_preview(request: Request, id_: str):
    """Body ``{text}``: the form the text makes, and what is wrong with it; nothing is saved."""
    body = await _body(request)
    try:
        return await request.app.state.backend.designs("POST", f"/{id_}/form/preview", ident(request), {k: body[k] for k in ("text",) if k in body})
    except BackendError as e:
        return _error(e)


@router.put("/designs/{id_}/form")
async def form_save(request: Request, id_: str):
    """Body ``{baseRev, text}``: keeps the text as a step of the Design's log (undo and revisions cover it). A stale revision is 409."""
    body = await _body(request)
    try:
        return await request.app.state.backend.designs("PUT", f"/{id_}/form", ident(request), {k: body[k] for k in ("baseRev", "text") if k in body})
    except BackendError as e:
        return _error(e)


# ---- versions, diff, saving -----------------------------------------------------------------------------------------------------

@router.get("/designs/{id_}/versions")
async def versions(request: Request, id_: str):
    """The texts the Design's log passes through (``{versions: [{n, at, ops, current}]}``) and what it edits (``base``, if any)."""
    backend, me = request.app.state.backend, ident(request)
    try:
        listing = await backend.designs("GET", f"/{id_}/versions", me)
        design = await backend.designs("GET", f"/{id_}", me)
    except BackendError as e:
        return _error(e)
    return {**listing, "base": design.get("base") or "", "rev": design.get("rev")}


@router.get("/designs/{id_}/versions/{n}")
async def version_text(request: Request, id_: str, n: int):
    """One version's Sutra text: what the workbench turns into a ``text`` operation to restore it."""
    try:
        return await request.app.state.backend.designs("GET", f"/{id_}/versions/{n}", ident(request))
    except BackendError as e:
        return _error(e)


async def _text_against(request: Request, design: dict, against: str) -> tuple[str, str]:
    """(label, text) of what a Design is compared with: ``base`` (the registry Sutra it came from) or ``N`` (a version of its log)."""
    backend, me = request.app.state.backend, ident(request)
    if against == "base":
        name, _, version = (design.get("base") or "").partition("@")
        if not name or not version.isdigit():
            raise BodyError(400, "this design was not made from a Sutra of the registry, so it has no base to compare with")
        return f"the live Sutra {name} v{version}", await backend.sutra_source(name, int(version), me)
    if against.isdigit():
        got = await backend.designs("GET", f"/{design['id']}/versions/{against}", me)
        return f"version {against}", got.get("yaml") or ""
    raise BodyError(400, "against is 'base' or the number of a version")


@router.get("/designs/{id_}/diff")
async def diff(request: Request, id_: str, against: str = "base"):
    """The Design's Sutra against its base or an earlier version, as the review page draws a diff (moves in words, then the lines)."""
    backend = request.app.state.backend
    try:
        design = await backend.designs("GET", f"/{id_}", ident(request))
        label, old = await _text_against(request, design, against)
    except BackendError as e:
        return _error(e)
    d = sutra_diff.review(old, design.get("sutra") or "")
    html = request.app.state.templates.get_template("build/_diff.html").render(diff=d)
    return {"html": html, "label": label, "same": not any(k != "ctx" for k, _ in d["full"]), "moves": len(d["moves"])}
