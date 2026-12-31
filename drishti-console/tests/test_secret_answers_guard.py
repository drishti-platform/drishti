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

"""An answer that carries a secret is never compressed: it is sent with ``SECRET_HEADERS`` (core/compress_dynamic.py, ``no-transform``).
This reads the routes and templates: a route that answers a token, ticket, client secret or signed address without those headers fails,
and so does one that is not in the list below."""
import ast
import re
from pathlib import Path

from core.compress_dynamic import SECRET_HEADERS, compressible
from starlette.datastructures import Headers

CONSOLE = Path(__file__).resolve().parents[1]

#: the routes (and the helpers that build their answers) that answer a secret
EMITTERS = {
    "api_routes.py": {"create_token"},                                  # a personal API token
    "embed_admin_routes.py": {"create", "rotate"},                      # an application's client secret
    "embed_signin_routes.py": {"_page", "callback", "refresh"},         # the sign-in window and the access token
    "events_routes.py": {"events_ticket"},                              # a Drishti Events ticket
    "ship_routes.py": {"share", "shared_page"},                         # a design's read-only link
}
SECRET_KEYS = {"token", "ticket", "secret", "access_token"}
SECRET_PAGES = {"embed/sign_in.html", "build/shared.html"}
#: a template writing a variable of one of these names into a page
EMITS = re.compile(r"\{\{[^}]*(?<![.\w])(token|ticket|secret|payload|signed_url)\b")


def _names(node) -> set:
    return {n.id for n in ast.walk(node) if isinstance(n, ast.Name)}


def _emits(function) -> bool:
    for n in ast.walk(function):
        if isinstance(n, ast.Dict) and SECRET_KEYS & {k.value for k in n.keys if isinstance(k, ast.Constant)}:
            return True
        if isinstance(n, ast.Constant) and n.value in SECRET_PAGES:
            return True
        if isinstance(n, ast.Call) and (getattr(n.func, "attr", "") == "create_token" or getattr(n.func, "id", "") == "_once"):
            return True
    return False


def _routes():
    """(file, {function: it emits}, the names that carry SECRET_HEADERS: the constant, and whatever in the module is made from it)."""
    for path in sorted((CONSOLE / "routes").glob("*.py")):
        tree = ast.parse(path.read_text(encoding="utf-8"))
        functions = {n.name: n for n in tree.body if isinstance(n, (ast.FunctionDef, ast.AsyncFunctionDef))}
        made = {t.id: n.value for n in tree.body if isinstance(n, ast.Assign) for t in n.targets if isinstance(t, ast.Name)} | functions
        carry = {"SECRET_HEADERS"}
        while more := {name for name, node in made.items() if name not in carry and _names(node) & carry}:
            carry |= more
        yield path.name, functions, carry


def test_every_route_that_answers_a_secret_sends_it_untransformed():
    found, bare = {}, []
    for file, functions, carry in _routes():
        for name, node in functions.items():
            if _emits(node):
                found.setdefault(file, set()).add(name)
                if not _names(node) & carry:
                    bare.append(f"{file}:{name}")
    assert not bare, f"answers a secret without SECRET_HEADERS (core/compress_dynamic.py): {bare}"
    assert found == EMITTERS, "the routes that answer a secret changed: check their headers, then this list"


def test_only_the_listed_templates_write_a_secret():
    roots = [CONSOLE / "web" / "templates", *CONSOLE.parent.glob("modules/*/**/templates")]
    found = {p.relative_to(root).as_posix() for root in roots for p in root.rglob("*.html") if EMITS.search(p.read_text(encoding="utf-8"))}
    assert found == SECRET_PAGES


def test_secret_headers_stop_compression():
    assert not compressible(200, Headers({"content-type": "text/html", **SECRET_HEADERS}))


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
