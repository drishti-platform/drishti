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
"""`drishti.py module app-add EXPORT --module FOLDER` (docs/guides/GENUI_GUIDE.md, promotion): an approved GenUI application, exported by a
person who may approve (``POST /api/v1/genui/apps/{app}/versions/{version}/export``, saved as a JSON file), goes into a module folder:

* its files are written to ``<module>/apps/<app>/`` (the folder is replaced whole: a file of an older version does not stay behind);
* the name is added to ``apps:`` of ``<module>/module.yaml`` (the rest of the file is kept as it is, comments included).

With ``--kernel FOLDER`` instead (the core's applications folder, ``kernel/apps`` of the repository, the setting
``drishti.genui.kernel-apps.dir``) the files go to ``<FOLDER>/<app>/``, replaced whole in the same way; the core names its applications by
their folders, so there is no manifest to change.

Then the module is packed by the one module packager (``drishti.py module pack``) and released the usual way; the server serves the
application with the AI layer off and refuses it, with the reason, when its lock no longer matches the installed contracts. Nothing here
talks to a server and nothing checks the application again: the server does, at install.
"""
from __future__ import annotations

import json
import pathlib
import re
import shutil

NAME = re.compile(r"[a-z][a-z0-9-]{1,63}")
PATHS = re.compile(r"(?:[a-z][a-z0-9-]{1,63}\.app\.yaml|pages/[A-Za-z0-9][A-Za-z0-9_-]{0,63}\.sutra\.yaml"
                   r"|tests/[A-Za-z0-9][A-Za-z0-9_-]{0,63}\.scenario\.yaml|brief\.yaml|plan\.yaml|README\.md|app\.lock|review\.json|bundles/[0-9a-f]{64}\.js)")


class PromoteError(Exception):
    """An export that cannot go into the module, in one line of plain words."""


def read_export(path: pathlib.Path) -> tuple[str, str, dict[str, str]]:
    """The application's name, version and files of a saved export answer; PromoteError when it is not one."""
    try:
        doc = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, ValueError) as e:
        raise PromoteError(f"{path} does not read as the export answer (JSON): {e}") from e
    app, version, files = doc.get("app"), doc.get("version"), doc.get("files")
    if not isinstance(app, str) or not NAME.fullmatch(app):
        raise PromoteError(f"{path}: no application name (app)")
    if not isinstance(version, str) or not re.fullmatch(r"[0-9a-f]{64}", version):
        raise PromoteError(f"{path}: no version (the 64-character hash)")
    if not isinstance(files, dict) or not files:
        raise PromoteError(f"{path}: no files")
    for p, text in files.items():
        if not isinstance(p, str) or not PATHS.fullmatch(p) or not isinstance(text, str):
            raise PromoteError(f"{path}: '{p}' is not a file an application folder holds")
    for need in (f"{app}.app.yaml", "app.lock", "review.json"):
        if need not in files:
            raise PromoteError(f"{path}: {need} is missing (export the approved version again)")
    return app, version, files


def add_to_manifest(text: str, app: str) -> str:
    """``module.yaml`` with ``app`` in its top-level ``apps:`` list (flow or block form), the rest of the text unchanged."""
    lines = text.splitlines(keepends=True)
    for i, line in enumerate(lines):
        if not re.match(r"apps\s*:", line):
            continue
        rest = line.split(":", 1)[1].split("#", 1)[0].strip()
        if rest.startswith("["):
            names = [n.strip().strip("'\"") for n in rest.strip("[]").split(",") if n.strip()]
            if app in names:
                return text
            nl = "\n" if line.endswith("\n") else ""
            lines[i] = "apps: [" + ", ".join(names + [app]) + "]" + nl
            return "".join(lines)
        if rest:
            raise PromoteError(f"module.yaml: apps: is not a list ({rest})")
        j = i + 1
        items = []
        while j < len(lines) and (lines[j].startswith((" ", "\t")) or not lines[j].strip()):
            m = re.match(r"\s+-\s*([^#\s]+)", lines[j])
            if m:
                items.append(m.group(1).strip("'\""))
            j += 1
        if app in items:
            return text
        last = j
        while last > i + 1 and not lines[last - 1].strip():
            last -= 1
        lines.insert(last, f"  - {app}\n")
        return "".join(lines)
    sep = "" if not text or text.endswith("\n") else "\n"
    return text + sep + f"apps: [{app}]   # promoted GenUI applications, each the folder apps/<name>/\n"


def app_add(export: pathlib.Path, module: pathlib.Path) -> str:
    """Writes the export into the module folder and names it in module.yaml; answers what was done, in words."""
    manifest = module / "module.yaml"
    if not manifest.is_file():
        raise PromoteError(f"{module} is not a module folder (no module.yaml)")
    app, version, files = read_export(export)
    target = module / "apps" / app
    if target.exists():
        shutil.rmtree(target)
    for p, text in sorted(files.items()):
        f = target / p
        f.parent.mkdir(parents=True, exist_ok=True)
        f.write_text(text, encoding="utf-8", newline="\n")
    manifest.write_text(add_to_manifest(manifest.read_text(encoding="utf-8"), app), encoding="utf-8", newline="\n")
    return f"{app} {version[:12]}: {len(files)} files in {target}; apps: of {manifest} names it. Next: drishti.py module pack {module}"


def app_add_kernel(export: pathlib.Path, folder: pathlib.Path) -> str:
    """Writes the export into the core's applications folder as ``<folder>/<app>/``; answers what was done, in words."""
    if not folder.is_dir():
        raise PromoteError(f"{folder} is not a folder (the core's applications folder, kernel/apps)")
    app, version, files = read_export(export)
    target = folder / app
    if target.exists():
        shutil.rmtree(target)
    for p, text in sorted(files.items()):
        f = target / p
        f.parent.mkdir(parents=True, exist_ok=True)
        f.write_text(text, encoding="utf-8", newline="\n")
    return f"{app} {version[:12]}: {len(files)} files in {target}; the core serves it from its folder (GenUI on)"


def cmd_app_add(cli, a, extra) -> int:
    try:
        if bool(getattr(a, "kernel", None)) == bool(a.module):
            raise PromoteError("name one target: --module FOLDER (a module) or --kernel FOLDER (the core's applications folder)")
        print(app_add_kernel(pathlib.Path(a.export), pathlib.Path(a.kernel)) if getattr(a, "kernel", None)
              else app_add(pathlib.Path(a.export), pathlib.Path(a.module)))
        return 0
    except PromoteError as e:
        print(f"refused: {e}")
        return 1
