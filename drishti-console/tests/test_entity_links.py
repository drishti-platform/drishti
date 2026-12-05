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

"""Entity links (GenUI entity links, lane L-drishti): the console holds NO entity address pattern. Where a record opens is the server's published
link map (``GET /rdp/links``, core/links.py); a page turns {kind, id} into an address through it, and a kind the map does not name is text. The
guard fails on an entity-address literal in console JS and templates; the key test changes the site's template and the pages follow."""
import asyncio
import re
from pathlib import Path

from core import links

WEB = Path(__file__).resolve().parent.parent / "web"
SKIP = ("static/vendor", "static/img", "static/calc")


def _files():
    for root, exts in ((WEB / "static" / "js", (".js",)), (WEB / "static" / "render", (".js",)), (WEB / "static" / "elements", (".js",)), (WEB / "templates", (".html",))):
        for f in sorted(root.rglob("*")):
            rel = f.relative_to(WEB).as_posix()
            if f.suffix in exts and not rel.startswith(SKIP):
                yield rel, f.read_text(encoding="utf-8")


def test_no_entity_address_literal_in_console_javascript_or_templates():
    """The owner's rule: no hard-coded entity address. The only home of the pattern is the setting drishti.links.entity (the server's published map);
    the console's own page route comes from the server side (core/links.py ENTITY_PAGE) through the drishti-page meta."""
    bad = [f"{rel}:{n}: {line.strip()[:120]}" for rel, text in _files() for n, line in enumerate(text.splitlines(), 1) if "/v/" in line]
    assert not bad, "an entity-address literal ('/v/') is in:\n" + "\n".join(bad)


def test_the_map_turns_kind_and_id_into_an_address_and_a_missing_kind_into_none():
    links._current.set({"trade": "{base}/v/trade/{id}", "counterparty": "{base}/x/cp/{id}"})
    assert links.href("trade", "IRS 1/2") == "/v/trade/IRS%201%2F2"
    assert links.href("counterparty", "C?1#") == "/x/cp/C%3F1%23"
    assert links.href("trade", "X", "/sub") == "/sub/v/trade/X"
    assert links.href("book", "B1") is None and links.href("trade", "") is None and links.href("trade", None) is None
    assert links.page_path("trade", "A/B", "/sub") == "/sub/v/trade/A%2FB"
    links._current.set(None)
    assert links.href("trade", "X") is None and links.meta() == "{}"


def test_kinds_of_reads_only_a_link_map_document():
    doc = {"links": 1, "version": "v", "base": "http://10.0.0.1:17480", "kinds": {"trade": {"address": "{base}/v/trade/{id}"}, "bad": {}}}
    assert links.kinds_of(doc) == {"trade": "{base}/v/trade/{id}"}
    assert links.kinds_of({"kinds": {}}) == {} and links.kinds_of(None) == {} and links.kinds_of("x") == {}


def test_the_map_is_asked_once_per_person_and_revalidated_with_its_etag(client):
    from types import SimpleNamespace
    from core.auth import Identity

    calls = []

    class Backend:
        async def _send(self, method, path, ident, **kw):
            calls.append((path, dict(kw.get("headers") or {})))
            if kw["headers"].get("If-None-Match") == '"v1"':
                return 304, None, {"etag": '"v1"'}
            return 200, {"links": 1, "version": "v1", "base": "http://10.0.0.1:17480", "kinds": {"trade": {"address": "{base}/v/trade/{id}"}}}, {"etag": '"v1"'}

    app = SimpleNamespace(state=SimpleNamespace(backend=Backend()))
    req = SimpleNamespace(app=app, state=SimpleNamespace(identity=Identity("ann", "Ann", "d"), server=None))
    first = asyncio.run(links.refresh(req))
    assert first == {"trade": "{base}/v/trade/{id}"} and len(calls) == 1
    asyncio.run(links.refresh(req))
    assert len(calls) == 1, "kept for the map's own cache lifetime"
    app.state.links_maps[("", "ann")]["at"] -= links.TTL + 1
    again = asyncio.run(links.refresh(req))
    assert again == first and calls[-1][1] == {"If-None-Match": '"v1"'}, "revalidated: a 304 keeps the map"
    other = SimpleNamespace(app=app, state=SimpleNamespace(identity=Identity("bob", "Bob", "d"), server=None))
    asyncio.run(links.refresh(other))
    assert len(calls) == 3, "never shared between people"


def _entity_anchors(html):
    return re.findall(r'<a [^>]*class="lnk[^"]*"[^>]*href="([^"]+)"', html) + re.findall(r'<a [^>]*href="([^"]+)"[^>]*class="lnk[^"]*"', html)


def test_the_page_follows_the_published_template_with_no_code_change(client, backend):
    """The key test: the site changes drishti.links.entity and the same pages draw the new addresses."""
    def hrefs(template):
        backend.link_template = template
        client.app.state.links_maps = {}
        page = client.get("/v/trade/IRS-47102").text
        return page, _entity_anchors(page)

    try:
        page, was = hrefs("{base}/v/{kind}/{id}")
        assert '<meta name="drishti-links"' in page and any(h.startswith("/v/") for h in was)
        page2, now = hrefs("{base}/x/{kind}/{id}")
        assert "/x/" in page2 and any(h.startswith("/x/") for h in now)
        assert not any(h.startswith("/v/counterparty/") or h.startswith("/v/book/") for h in now), "no entity link keeps the old pattern"
    finally:
        backend.link_template = "{base}/v/{kind}/{id}"
        client.app.state.links_maps = {}


def test_a_person_arriving_from_another_application_signs_in_on_the_consoles_own_page_and_returns_with_no_token_in_the_address(backend):
    """The map says signIn: page: the other application only navigates; Drishti's own sign-in page takes the person and brings them back."""
    from test_sign_links import FORM, _secure, _sign_in  # noqa: F401 - the auth-enabled console of that file

    c = _secure(backend)
    r = c.get("/v/trade/IRS-47102?asOf=2026-09-29", follow_redirects=False)
    assert r.status_code == 303 and r.headers["location"].startswith("/login?next=/v/trade/IRS-47102")
    assert "token" not in r.headers["location"].lower() and "bearer" not in r.headers["location"].lower()
    back = c.post("/login", content="user=drishti-dev-admin&password=drishti-dev-admin123&next=/v/trade/IRS-47102", headers=FORM, follow_redirects=False)
    assert back.status_code == 303 and back.headers["location"] == "/v/trade/IRS-47102"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
