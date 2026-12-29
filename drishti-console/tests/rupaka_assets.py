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

"""Where the rupaka module's console part is, for the framework tests that still read a product file (W7).

The BI product's pages, scripts and stylesheets live in the rupaka repository (``console-plugin/rupaka``), not in this console's ``web/``. A test that reads
one by path asks :func:`asset` or :func:`template`, which look in the platform's ``web/`` first and then in the console part, found in this order: the
environment ``APP_TEST_RUPAKA_PLUGIN`` (the folder itself), ``APP_TEST_RUPAKA`` (the rupaka checkout; the ``APP_TEST_`` names are the ones the scrub of
``DRISHTI_*`` in :mod:`testenv` leaves alone), the console's own ``plugins/rupaka`` (an install), the checkout beside the framework checkout
(``../drishti-rupaka``). Found nowhere, the test is skipped with that reason: the framework builds and tests without the module. A test that opens the module's
pages through the console also needs the console part installed: ``APP_TEST_RUPAKA`` makes ``conftest.py`` name it as a plugin folder (:func:`plugin_dirs`).
Tests that are only about the product belong to the rupaka repository (``console-plugin/rupaka/tests``)."""
from __future__ import annotations

import fnmatch
import os
from pathlib import Path

import pytest

CONSOLE = Path(__file__).resolve().parent.parent
WEB = CONSOLE / "web"
STATIC = WEB / "static"


def plugin_root() -> Path | None:
    """The rupaka console part's folder (with its ``static/`` and ``templates/``), or None when it is nowhere to be found."""
    given = os.environ.get("APP_TEST_RUPAKA_PLUGIN")
    kit = os.environ.get("APP_TEST_RUPAKA")
    for c in (Path(given) if given else None, Path(kit) / "console-plugin" / "rupaka" if kit else None, CONSOLE / "plugins" / "rupaka",
              CONSOLE.parent.parent / "drishti-rupaka" / "console-plugin" / "rupaka"):
        if c is not None and (c / "plugin.yaml").is_file():
            return c
    return None


def _ignored(repo: Path, path: Path) -> bool:
    """True when the repository's .gitignore (its top file; the plain forms it uses: a name anywhere, a path from the top, a folder with /) leaves PATH out."""
    f = repo / ".gitignore"
    rel = path.relative_to(repo).parts
    for line in (f.read_text(encoding="utf-8").splitlines() if f.is_file() else []):
        pat = line.strip()
        if not pat or pat.startswith(("#", "!")):
            continue
        folder, pat = pat.endswith("/"), pat.strip("/")
        if "/" in pat:                                                        # from the top: the path itself or one of its folders
            n = pat.count("/") + 1
            if len(rel) >= n + (1 if folder else 0) and fnmatch.fnmatchcase("/".join(rel[:n]), pat):
                return True
        elif any(fnmatch.fnmatchcase(x, pat) for x in (rel[:-1] if folder else rel)):
            return True
    return False


def part_files(sub: str, pattern: str) -> list[Path]:
    """The rupaka console part's own files of one kind under ``sub`` (``static``, ``templates``), never what its repository ignores (the Studio bundle
    ``static/studio/`` that ``tools/studio_assets.py`` builds); [] where the part is not found. Reads files only: a quick file check starts nothing."""
    root = plugin_root()
    if root is None or not (root / sub).is_dir():
        return []
    repo = next((d for d in (root, *root.parents) if (d / ".gitignore").is_file() and (d / "console-plugin").is_dir()), None)
    return [p for p in sorted((root / sub).rglob(pattern)) if repo is None or not _ignored(repo, p)]


def kit_root() -> Path | None:
    """The rupaka checkout (``APP_TEST_RUPAKA``, else the one beside the framework checkout), or None."""
    kit = os.environ.get("APP_TEST_RUPAKA")
    for base in (Path(kit) if kit else None, CONSOLE.parent.parent / "drishti-rupaka"):
        if base is not None and (base / "modules").is_dir():
            return base
    return None


def kit_file(rel: str) -> Path:
    """A file of the rupaka checkout by its path under it (``modules/rupaka/java/...``): the checkout is ``APP_TEST_RUPAKA``, else the one beside the framework checkout;
    the test is skipped where there is none."""
    kit = os.environ.get("APP_TEST_RUPAKA")
    for base in (Path(kit) if kit else None, CONSOLE.parent.parent / "drishti-rupaka"):
        if base is not None and (base / rel).is_file():
            return base / rel
    pytest.skip(f"{rel}: the rupaka checkout is not found (set APP_TEST_RUPAKA to it)")


def plugin_dirs(into: Path) -> str | None:
    """A folder of plugins holding the rupaka console part (a link to it, made under ``into``) for the console's ``plugins.dirs``; None when it is not found."""
    root = plugin_root()
    if root is None:
        return None
    into.mkdir(parents=True, exist_ok=True)
    link = into / "rupaka"
    if not link.exists():
        link.symlink_to(root, target_is_directory=True)
    return str(into)


def installed() -> bool:
    """Whether the console of this test run loads the rupaka console part (its pages answer): the folder it is installed from is one of the consoles' ``plugins.dirs``
    (``conftest.py`` names it there when ``APP_TEST_RUPAKA`` is set). A checkout merely found beside the framework (:func:`plugin_root`) lets a test read the product's files, not
    open its pages."""
    for d in os.environ.get("DRISHTI_CONSOLE__PLUGINS__DIRS", "").split(os.pathsep):
        if d and (Path(d) / "rupaka" / "plugin.yaml").is_file():
            return True
    return False


requires_rupaka = pytest.mark.skipif(plugin_root() is None, reason="the rupaka console part is not found (set APP_TEST_RUPAKA to the rupaka checkout)")


def served() -> bool:
    """Whether the consoles these tests start serve the rupaka pages: its part is wired in as a plugin folder (``APP_TEST_RUPAKA`` in conftest.py) or installed under ``plugins/``."""
    # conftest.py wires the folder in for APP_TEST_RUPAKA, but it imports this module first (the mark below is made at import): the variable itself is the answer
    return plugin_root() is not None and (bool(os.environ.get("APP_TEST_RUPAKA")) or (CONSOLE / "plugins" / "rupaka" / "plugin.yaml").is_file())


#: a test that opens the module's pages (/bi/catalogue, /bi/r/..., /bi/designer, /admin/bi/runs ...) through a console: where the module's console part is not served it is
#: DESELECTED at collection (:func:`deselect_unserved`, called by the harness plugin), never run and skipped, so it is no skip in a drill's count; it runs in the rupaka leg
requires_rupaka_pages = pytest.mark.requires_rupaka_pages


def deselect_unserved(config, items) -> None:
    """Drops the tests marked :data:`requires_rupaka_pages` from ``items`` when the rupaka console part is not served (reported as deselected)."""
    if served():
        return
    gone = [i for i in items if i.get_closest_marker("requires_rupaka_pages") is not None]
    if gone:
        config.hook.pytest_deselected(items=gone)
        items[:] = [i for i in items if i.get_closest_marker("requires_rupaka_pages") is None]


def asset(name: str) -> Path:
    """A script or stylesheet by file name (``drishti_rupaka-report.js``): the platform's, else the module's."""
    root = plugin_root()
    for base in (STATIC, root / "static" if root else None):
        for sub in ("js", "css"):
            if base is not None and (base / sub / name).is_file():
                return base / sub / name
    if root is None:
        pytest.skip(f"{name}: the rupaka console part is not found (set APP_TEST_RUPAKA to the rupaka checkout)")
    raise FileNotFoundError(f"{name} is in neither the console's web/static nor the rupaka console part")


def template(rel: str) -> Path:
    """A page template by its path under the templates folder (``rupaka/design.html``): the platform's, else the module's."""
    root = plugin_root()
    for base in (WEB / "templates", root / "templates" if root else None):
        if base is not None and (base / rel).is_file():
            return base / rel
    if root is None:
        pytest.skip(f"{rel}: the rupaka console part is not found (set APP_TEST_RUPAKA to the rupaka checkout)")
    raise FileNotFoundError(f"{rel} is in neither the console's web/templates nor the rupaka console part")


class Overlay:
    """A folder of the console's ``web/`` seen together with the same folder of the rupaka console part: ``STATIC = overlay("static")``, then
    ``STATIC / "js" / "drishti_rupaka-report.js"`` is the platform's file when there is one, else the module's. Reads, existence and globs follow."""

    def __init__(self, sub: str, parts: tuple = ()):
        self._sub, self._parts = sub, parts

    def __truediv__(self, other) -> "Overlay":
        return Overlay(self._sub, self._parts + Path(str(other)).parts)

    def path(self) -> Path:
        rel = Path(*self._parts) if self._parts else Path()
        mine = WEB / self._sub / rel
        root = plugin_root()
        if not mine.exists() and root is not None and (root / self._sub / rel).exists():
            return root / self._sub / rel
        return mine

    def read_text(self, *a, **k) -> str:
        p = self.path()
        if not p.exists() and plugin_root() is None:
            pytest.skip(f"{p.name}: the rupaka console part is not found (set APP_TEST_RUPAKA to the rupaka checkout)")
        return p.read_text(*a, **k)

    def exists(self) -> bool:
        return self.path().exists()

    def is_file(self) -> bool:
        return self.path().is_file()

    def __str__(self) -> str:
        return str(self.path())

    def __fspath__(self) -> str:
        return str(self.path())


def overlay(sub: str) -> Overlay:
    """``overlay("static")`` or ``overlay("templates")``."""
    return Overlay(sub)
