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

"""The published HTTP surface of API 1.0: drishti-api ``spec/http/surface-1.0.txt`` (found through DRISHTI_API_HOME, tools/api_home.py).

One line per route the server serves under ``/api/v1``: ``METHOD /api/v1/path  stability``. The routes come from the server's own OpenAPI
document, read in a booted test context by the guard ``kernel/drishti-server`` ``HttpSurfaceGuardTest`` (no network, no running server),
which writes them to ``kernel/drishti-server/target/http-surface/routes.txt`` before it compares them with the pin:

  ./mvnw -pl kernel/drishti-server -am verify -Dtest=HttpSurfaceGuardTest -Dsurefire.failIfNoSpecifiedTests=false
  python tools/api_surface.py --check      exit 1 when the pin is not what --write would write
  python tools/api_surface.py --write      rewrite the pin: every line kept as it is, each new route added with a stability

A new route's stability (an existing line's is never changed here; that is a review): ``console`` when API_REFERENCE.md lists it in its
section for the console; ``stable`` when it is ``/api/v1/version``, or an entity, view, search, BI query or export route
(:data:`STABLE_FAMILIES`) that sections 1 to 12 list and a Java test already calls, and not one of :data:`NOT_STABLE`; else ``preview``.
A route whose last segment is ``~`` (the id as the ``id`` parameter: ``entity_path``) is the same promise as its ``{id}`` route. A ``stable`` line the server no longer serves stops
the write (a break: 2.0 only); a ``preview`` or ``console`` line the server dropped is removed. Standard library only."""
from __future__ import annotations

import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import api_home  # noqa: E402
import console_boundary  # noqa: E402

ROOT = Path(__file__).resolve().parents[1]
ROUTES = ROOT / "kernel" / "drishti-server" / "target" / "http-surface" / "routes.txt"
REFERENCE = ROOT / "docs" / "guides" / "API_REFERENCE.md"
#: the Java test sources an integration test lives in
TEST_SOURCES = ("kernel", "capabilities", "testing", "compute")
STABILITIES = ("stable", "preview", "console")
#: the families a stable route may come from (the C4 rule: entity, view, search, BI query and export routes), as path prefixes
STABLE_FAMILIES = ("/api/v1/entities/", "/api/v1/history/", "/api/v1/impact/", "/api/v1/views/", "/api/v1/search", "/api/v1/bi/mq",
                   "/api/v1/bi/sql", "/api/v1/bi/expr", "/api/v1/export/")
HEAD = ("# The published HTTP surface of Drishti API 1.0: one line per route under /api/v1, `METHOD /api/v1/path  stability`.\n"
        "# stable: the 1.0 promise (removed or renamed only in 2.0); preview: may change in a minor release; console: serves the console only.\n"
        "# Written by the framework's python tools/api_surface.py --write from the server's OpenAPI document; checked by its HttpSurfaceGuardTest.\n")

#: routes of the stable families that i12/i13 work will still move (review ruling 3a-b, 2026-12-19): kept ``preview`` until they settle
NOT_STABLE = {
    ("POST", "/api/v1/views/{}/{}/ask"): "i13 is the explain release, and ask needs an optional outside model",
    ("GET", "/api/v1/views/{}/{}/explain"): "i13 is the explain release",
    ("GET", "/api/v1/search/compare"): "D2 compare",
    ("POST", "/api/v1/bi/mq/subscribe"): "live data is still moving in i12 (its DELETE twin is preview)",
    ("POST", "/api/v1/bi/mq/stream/{}"): "one stream per person: new, it settles with the live data work",
}

def pin_file() -> Path:
    return api_home.home() / "spec" / "http" / "surface-1.0.txt"


def key(method: str, path: str) -> str:
    """A route's identity: the method and the path with every variable as ``{}``."""
    return f"{method} {re.sub(r'{[^}]*}', '{}', path)}"


def read_pin(path: Path) -> dict[str, tuple[str, str, str]]:
    """``{key: (method, path, stability)}`` of the pin (empty when there is none)."""
    out = {}
    if path.is_file():
        for n, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
            if line.strip() and not line.startswith("#"):
                method, route, stability = line.split()
                if stability not in STABILITIES:
                    raise SystemExit(f"{path}:{n}: unknown stability {stability} ({', '.join(STABILITIES)})")
                out[key(method, route)] = (method, route, stability)
    return out


def served(routes: Path = ROUTES) -> list[tuple[str, str]]:
    if not routes.is_file():
        raise SystemExit(f"{routes} is missing: run the guard first (./mvnw -pl kernel/drishti-server -am verify -Dtest=HttpSurfaceGuardTest "
                         "-Dsurefire.failIfNoSpecifiedTests=false); it writes the routes the server's OpenAPI document lists")
    return [tuple(line.split(" ", 1)) for line in routes.read_text(encoding="utf-8").splitlines() if line.strip()]


def _sections(text: str) -> dict[int, str]:
    """The reference's numbered sections: ``{n: text}``."""
    parts = re.split(r"^## (\d+)\. ", text, flags=re.M)
    return {int(parts[i]): parts[i + 1] for i in range(1, len(parts) - 1, 2)}


def _api(path: str) -> str:
    p = path.split("?")[0].rstrip("`")
    return re.sub(r"{[^}]*}", "{}", p if p.startswith("/api/") else "/api/v1" + p)


def reference() -> tuple[set[str], set[str]]:
    """(the paths of sections 1 to 12: rows and routes named in words; the paths of the console's section), each as ``/api/v1/...`` with ``{}``."""
    secs = _sections(REFERENCE.read_text(encoding="utf-8"))
    public: set[str] = set()
    for n in range(1, 13):
        body = secs.get(n, "")
        public |= {_api(p) for p in console_boundary.reference_paths(body)}
        public |= {_api(m) for m in re.findall(r"`(?:GET|POST|PUT|DELETE|PATCH) ((?:/api/v1)?/[^` ]+)", body)}
    console = next((body for n, body in secs.items() if body.lstrip().startswith("Routes for the console")), "")
    return public, {_api(p) for p in console_boundary.reference_paths(console)}


def called_by_tests() -> list[str]:
    """Every ``/api/v1/...`` string a Java test names (the query left off), with ``{}`` for a variable it names."""
    out = []
    for top in TEST_SOURCES:
        for f in (ROOT / top).glob("*/src/test/**/*.java"):
            out += [re.sub(r"{[^}]*}", "{}", s.split("?")[0]) for s in re.findall(r'"(/api/v1/[^"\s]*)"', f.read_text(encoding="utf-8", errors="ignore"))]
    return out


def _called(path: str, literals: list[str]) -> bool:
    want = path.split("/")
    for lit in literals:
        have = lit.rstrip("/").split("/")
        if len(have) == len(want) and all(w == h or w == "{}" or h == "{}" for w, h in zip(want, have)):
            return True
    return False


def stability(method: str, path: str, public: set[str], console: set[str], literals: list[str]) -> str:
    p = re.sub(r"{[^}]*}", "{}", path)
    if p in console:
        return "console"
    if (method, p) in NOT_STABLE:
        return "preview"
    listed = p in public or (p.endswith("/~") and p[:-1] + "{}" in public)       # the ~ twin of an {id} route (entity_path)
    if p == "/api/v1/version" or (listed and p.startswith(STABLE_FAMILIES) and _called(p, literals)):
        return "stable"
    return "preview"


def render(pin: dict, routes: list[tuple[str, str]]) -> tuple[str, list[str]]:
    """The pin --write writes, and the problems that stop it (a stable line no longer served)."""
    public, console = reference()
    literals = called_by_tests()
    now = {key(m, p): (m, p) for m, p in routes}
    problems = [f"REMOVED {m} {p}: a stable route is no longer served (a break, 2.0 only): restore it, or list the break for the lead"
                for k, (m, p, s) in pin.items() if s == "stable" and k not in now]
    lines = {k: pin[k] for k in now if k in pin}
    for k, (m, p) in now.items():
        if k not in lines:
            lines[k] = (m, p, stability(m, p, public, console, literals))
    body = [f"{m} {p}  {s}" for m, p, s in sorted(lines.values(), key=lambda x: (x[1], x[0]))]
    return HEAD + "\n".join(body) + "\n", problems


def main(argv: list[str]) -> int:
    if argv not in (["--write"], ["--check"]):
        print(__doc__)
        return 2
    target = pin_file()
    text, problems = render(read_pin(target), served())
    for p in problems:
        print(p, file=sys.stderr)
    if problems:
        return 1
    if argv == ["--write"]:
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(text, encoding="utf-8")
        counts = {s: text.count(f"  {s}\n") for s in STABILITIES}
        print(f"{target}: " + ", ".join(f"{n} {s}" for s, n in counts.items()))
        return 0
    if not target.is_file() or target.read_text(encoding="utf-8") != text:
        print(f"{target} is not the served surface: run python tools/api_surface.py --write and review the new lines", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
