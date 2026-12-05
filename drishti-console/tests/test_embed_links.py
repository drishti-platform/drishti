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

"""The embed route of the link map (GET /embed/v2/links, lane F3): the content of the server's /rdp/links (Data Protocol 4.1) for the embed token's reader, with
ETag and 304. The server decides what a reader may open, so the answer is the reader's own: nothing of one reader's map reaches another, and no token is no map."""
import hashlib
import json

import pytest

from test_embed import HOST, make_client, token

MAPS = {
    "alice": {"trade": "{base}/v/trade/{id}", "counterparty": "{base}/v/counterparty/{id}"},
    "bob": {"trade": "{base}/v/trade/{id}"},
}


def doc_of(user: str) -> dict:
    kinds = {k: {"address": a, "title": k.title()} for k, a in MAPS[user].items()}
    version = hashlib.sha256(json.dumps(kinds, sort_keys=True).encode()).hexdigest()[:12]
    return {"links": 1, "version": version, "base": "http://10.0.0.1:17480", "signIn": {"how": "page"}, "kinds": kinds}


@pytest.fixture
def embed(backend, monkeypatch):
    seen = []
    original = backend._send

    async def send(method, path, ident=None, **kw):
        if method == "GET" and path == "/rdp/links":
            seen.append((ident.user, dict(kw.get("headers") or {})))
            if ident.user not in MAPS:
                from core.backend import BackendError
                raise BackendError(404, "DRS-4040", "no link map")
            doc = doc_of(ident.user)
            etag = '"' + doc["version"] + '"'
            if (kw.get("headers") or {}).get("If-None-Match") == etag:
                return 304, None, {"etag": etag}
            return 200, doc, {"etag": etag}
        return await original(method, path, ident, **kw)

    monkeypatch.setattr(backend, "_send", send)
    client = make_client(backend)
    client.seen = seen
    return client


def ask(embed, user="alice", **headers):
    return embed.get("/embed/v2/links", headers={"Authorization": f"Bearer {token(user=user)}", "Origin": HOST, **headers})


def test_it_needs_a_token_and_an_allowed_origin(embed):
    assert embed.get("/embed/v2/links", headers={"Origin": HOST}).json()["code"] == "DRS-8001"
    assert embed.get("/embed/v2/links", headers={"Authorization": "Bearer a.b.c", "Origin": HOST}).status_code == 401
    refused = ask(embed, **{"Origin": "http://evil.example"})
    assert "access-control-allow-origin" not in refused.headers
    assert embed.seen == [], "the server is never asked without a verified token"


def test_it_answers_the_readers_own_map_and_nothing_crosses_readers(embed):
    a, b = ask(embed, "alice"), ask(embed, "bob")
    assert a.status_code == b.status_code == 200 and a.headers["access-control-allow-origin"] == HOST
    assert sorted(a.json()["kinds"]) == ["counterparty", "trade"] and sorted(b.json()["kinds"]) == ["trade"], "a kind the reader may not open is absent, not forbidden"
    assert a.json()["links"] == 1 and a.json()["base"] == "http://10.0.0.1:17480"
    assert [u for u, _ in embed.seen] == ["alice", "bob"]
    assert a.headers["cache-control"] == "private, max-age=300" and "Authorization" in a.headers["vary"]
    assert a.headers["etag"] != b.headers["etag"]


def test_the_etag_gives_304_and_a_changed_one_gives_the_map(embed):
    first = ask(embed)
    tag = first.headers["etag"]
    again = ask(embed, **{"If-None-Match": tag})
    assert again.status_code == 304 and again.headers["etag"] == tag and again.content == b""
    assert again.headers["access-control-allow-origin"] == HOST
    assert embed.seen[-1][1].get("If-None-Match") == tag, "the server decides whether it is still current"
    assert ask(embed, **{"If-None-Match": '"old"'}).status_code == 200


def test_a_server_with_no_map_is_a_404_and_the_preflight_allows_the_conditional_header(embed):
    gone = ask(embed, "carol")
    assert gone.status_code == 404 and gone.json()["code"]
    pre = embed.options("/embed/v2/links", headers={"Origin": HOST, "Access-Control-Request-Method": "GET", "Access-Control-Request-Headers": "authorization,if-none-match"})
    assert pre.status_code == 204 and "if-none-match" in pre.headers["access-control-allow-headers"]
    assert "ETag" in ask(embed).headers["access-control-expose-headers"]


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
