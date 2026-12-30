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
"""Headlines of any name from Google News (RSS, no key): the news kind of the news-and-markets pack, worked out when asked.

    from headlines import Headlines
    source = Headlines(settings)                 # the pack's connector settings (pack.yaml, connectors.news.settings)
    doc = source.document("NEWS-Apple_Inc")      # the document the pack's Sutras read, or None when the id names nothing
    source.health()                              # up or down, since when, why

Ids: NEWS-Apple_Inc (underscores stand for spaces). @de-DE after the name picks another edition, ~all switches the relevance
filter off for that read: NEWS-Apple_Inc@de-DE~all. Aliases of a name (aliases.Apple_Inc: Apple, AAPL) also count as naming it.

Between the raw feed and the document are five steps in a fixed order, each reporting what it kept (the document's PIPELINE):

    relevance    the title names the entity or one of its aliases, as whole words, ignoring case and accents
    sources      a publisher on deny-sources goes; with allow-sources only those stay
    order        newest first (headlines without a date last)
    duplicates   the same address, or the same folded headline from the same publisher, is kept once (the newest)
    limit        at most max-items

The feed is read safely: a body with a DOCTYPE or an entity declaration is refused, the size is limited before it is parsed,
and only http and https links are kept. Names leave the network to the configured address, so nothing runs until a person
runs the feed (`drishti.py feed run news-and-markets`) with the network allowed."""
from __future__ import annotations

import re
import threading
import unicodedata
import urllib.parse
import xml.etree.ElementTree as ET
from dataclasses import dataclass
from datetime import datetime, timezone
from email.utils import parsedate_to_datetime

import webread as W

SOURCE = "news"
_TAGS = re.compile(r"<[^>]*>")
_SPACE = re.compile(r"\s+")
_LOCALE = re.compile(r"^(.*?)@([a-zA-Z]{2,3})-([a-zA-Z]{2})$")
_UNSAFE = re.compile(rb"<!\s*(DOCTYPE|ENTITY)", re.IGNORECASE)
_SHOWN = "%Y-%m-%d %H:%M UTC"


@dataclass(frozen=True)
class Item:
    """One headline: the title without the trailing publisher, the publisher, the address, when (None without a usable date)
    and a short plain-text summary."""
    title: str
    source: str
    link: str
    published: datetime | None
    snippet: str


@dataclass(frozen=True)
class Settings:
    base_url: str
    language: str
    country: str
    max_items: int
    timeout: int
    cache_ttl: int
    cache_max: int
    max_bytes: int
    user_agent: str
    query_template: str
    relevance_in_title: bool
    allow_sources: frozenset
    deny_sources: frozenset
    aliases: dict
    retries: int
    id_prefix: str
    kind: str
    source_name: str

    @staticmethod
    def of(s: dict) -> "Settings":
        aliases = {alias_key(k[len("aliases."):]): _list(v) for k, v in s.items()
                   if str(k).startswith("aliases.") and v is not None and str(v).strip()}
        relevance = W.pick(s, "relevance", "title").lower()
        if relevance not in ("title", "off"):
            raise W.SettingsError(f"news: relevance must be title or off, not {relevance}")
        return Settings(
            W.http_address(s, SOURCE, "https://news.google.com/rss/search"), W.pick(s, "language", "en"), W.pick(s, "country", "US"),
            W.whole(s, SOURCE, "max-items", 10, 1, 100), W.whole(s, SOURCE, "timeout-seconds", 10, 1, 120),
            W.whole(s, SOURCE, "cache-ttl-seconds", 600, 0, 86400), W.whole(s, SOURCE, "cache-max-entities", 200, 1, 100000),
            W.whole(s, SOURCE, "max-bytes", 2_000_000, 1000, 50_000_000),
            W.pick(s, "user-agent", "Mozilla/5.0 (compatible; drishti-news-connector)"), W.pick(s, "query-template", "{name}"),
            relevance == "title", _lower_set(s.get("allow-sources")), _lower_set(s.get("deny-sources")), aliases,
            W.whole(s, SOURCE, "retries", 2, 0, 10), W.pick(s, "id-prefix", "NEWS-"), W.pick(s, "kind", "news"),
            W.pick(s, "source-name", "news"))


def alias_key(name: str) -> str:
    """The key aliases are held under: lower case, spaces as underscores."""
    return name.strip().lower().replace(" ", "_")


def _list(v) -> list[str]:
    return [p.strip() for p in str(v).split(",") if p.strip()]


def _lower_set(v) -> frozenset:
    return frozenset(x.lower() for x in _list(v)) if v is not None else frozenset()


# ---------------------------------------------------------------- the feed's body

def clean(s: str) -> str:
    """Plain text: tags removed (twice, because descriptions arrive as escaped HTML), entities decoded, white space folded."""
    t = _TAGS.sub(" ", s)
    for a, b in (("&nbsp;", " "), ("&lt;", "<"), ("&gt;", ">"), ("&quot;", '"'), ("&#39;", "'"), ("&amp;", "&")):
        t = t.replace(a, b)
    return _SPACE.sub(" ", _TAGS.sub(" ", t)).strip()


def _text(parent: ET.Element, tag: str) -> str:
    for child in parent:
        if child.tag == tag:
            return "".join(child.itertext())
    return ""


def _date(s: str) -> datetime | None:
    try:
        d = parsedate_to_datetime(s.strip()) if s.strip() else None
    except (TypeError, ValueError):
        return None
    if d is None:
        return None
    return (d if d.tzinfo else d.replace(tzinfo=timezone.utc)).astimezone(timezone.utc)


def _item(e: ET.Element) -> Item | None:
    title, link = clean(_text(e, "title")), _text(e, "link").strip()
    if not title or not link.startswith(("https://", "http://")):
        return None                                               # no headline or no safe address: not an item
    source = clean(_text(e, "source"))
    suffix = " - " + source
    if source and title.endswith(suffix):
        title = title[:-len(suffix)].strip()                      # the feed appends the publisher to the title
    snippet = clean(_text(e, "description"))
    if snippet.startswith(title):                                 # the description repeats the title, then the publisher
        snippet = snippet[len(title):].strip()
    if snippet in (source, "- " + source):
        snippet = ""
    return Item(title, source, link, _date(_text(e, "pubDate")), snippet[:300] + "…" if len(snippet) > 300 else snippet)


def parse_rss(body: bytes) -> list[Item]:
    """The items of an RSS 2.0 body. A DOCTYPE or an entity declaration is refused: a hostile feed can neither read a file
    nor call out nor grow without end."""
    if _UNSAFE.search(body):
        raise OSError("the response is not a readable RSS feed: a DOCTYPE is not allowed")
    try:
        root = ET.fromstring(body)
    except ET.ParseError as e:
        raise OSError(f"the response is not a readable RSS feed: {e}") from None
    return [i for i in (_item(e) for e in root.iter("item")) if i is not None]


# ---------------------------------------------------------------- the five steps

def fold(s: str) -> str:
    """Lower case, accents removed, anything but letters and digits folded to single spaces."""
    d = "".join(c for c in unicodedata.normalize("NFD", s) if not unicodedata.category(c).startswith("M")).lower()
    return _SPACE.sub(" ", "".join(c if unicodedata.category(c)[0] in "LN" else " " for c in d)).strip()


def mentions(title: str, name: str) -> bool:
    """Whether the title contains the name as whole words, ignoring case and accents."""
    n = fold(name)
    return bool(n) and f" {n} " in f" {fold(title)} "


def pipeline(settings: Settings, raw: list[Item], name: str, aliases: list[str], relevance: bool) -> tuple[list[Item], list[dict]]:
    """The headlines that remain and what each step did (step, kept, dropped)."""
    stages: list[dict] = []

    def step(label: str, items: list[Item], keep) -> list[Item]:
        out = [i for i in items if keep(i)]
        stages.append({"step": label, "dropped": len(items) - len(out), "kept": len(out)})
        return out

    items = list(raw)
    if relevance:
        names = list(aliases) + [name]
        items = step("relevance", items, lambda i: any(mentions(i.title, n) for n in names))
    if settings.allow_sources or settings.deny_sources:
        items = step("sources", items, lambda i: i.source.lower() not in settings.deny_sources
                     and (not settings.allow_sources or i.source.lower() in settings.allow_sources))
    items.sort(key=lambda i: (i.published is None, -(i.published.timestamp() if i.published else 0.0)))     # newest first, undated last
    seen: set = set()

    def once(i: Item) -> bool:
        link, title = "L|" + i.link, "T|" + i.source.lower() + "|" + fold(i.title)
        fresh = link not in seen and title not in seen
        seen.update((link, title))
        return fresh

    items = step("duplicates", items, once)
    before = len(items)
    items = items[:settings.max_items]
    stages.append({"step": "limit", "dropped": before - len(items), "kept": len(items)})
    return items, stages


# ---------------------------------------------------------------- the source

@dataclass(frozen=True)
class Query:
    name: str
    language: str
    country: str
    relevance: bool


class Headlines:
    """The headlines of a name, read from the web when asked and kept for cache-ttl-seconds; an older answer is served when
    the web fails. `opener` and `sleep` are for tests."""

    def __init__(self, settings: dict | None = None, opener=None, sleep=None, now=lambda: datetime.now(timezone.utc)):
        raw = {str(k): v for k, v in (settings or {}).items()}
        self.settings = Settings.of(raw)
        s = self.settings
        kw = {"sleep": sleep} if sleep else {}
        self.web = W.Web(SOURCE, raw, "application/rss+xml, application/xml, text/xml, */*", s.timeout, s.max_bytes, s.user_agent,
                         s.retries, ("300ms", "3s"), opener=opener, **kw)
        self.cache = W.Cache(s.cache_max, s.cache_ttl)
        self._health = W.Health(s.base_url, self.web.proxy)
        self._lock = threading.Lock()
        self.now = now
        self.cache_hits = self.web_calls = 0
        self.last_update: datetime | None = None

    def parse(self, id_: str) -> Query | None:
        """NEWS-<name>[@lang-CC][~all] as its parts; None when the id is not one of ours or names nothing."""
        s = self.settings
        if id_[:len(s.id_prefix)].lower() != s.id_prefix.lower():
            return None
        rest, relevance = id_[len(s.id_prefix):], s.relevance_in_title
        if rest.endswith("~all"):
            rest, relevance = rest[:-4], False
        lang, country = s.language, s.country
        m = _LOCALE.match(rest)
        if m:
            rest, lang, country = m.group(1), m.group(2).lower(), m.group(3).upper()
        name = rest.replace("_", " ").strip()
        if not name or len(name) > 120 or any(unicodedata.category(c) == "Cc" for c in name):
            return None
        return Query(name, lang, country, relevance)

    def address(self, q: Query) -> str:
        s = self.settings
        text = s.query_template.replace("{name}", q.name)
        return (s.base_url + ("&" if "?" in s.base_url else "?") + "q=" + W.url_encode(text) + "&hl=" + W.url_encode(q.language)
                + "&gl=" + W.url_encode(q.country) + "&ceid=" + W.url_encode(q.country + ":" + q.language))

    def _results(self, q: Query) -> tuple[list[Item], datetime]:
        """The unfiltered items of the query: from the cache while fresh, else from the web (one call at a time)."""
        key = f"{q.name.lower()}|{q.language}|{q.country}"
        with self._lock:
            held = self.cache.get(key)
            if held and held[1]:
                self.cache_hits += 1
                return held[0]
            self.web_calls += 1
            try:
                got = (parse_rss(self.web.get(self.address(q))), self.now())
            except OSError as e:
                self._health.down(str(e))
                if held:                                          # the web failed but an older answer is held: serve it
                    return held[0]
                raise
            self.cache.put(key, got)
            self.last_update = got[1]
            self._health.up()
            return got

    def document(self, id_: str) -> dict | None:
        q = self.parse(id_)
        if q is None:
            return None
        s = self.settings
        raw, at = self._results(q)
        aliases = s.aliases.get(alias_key(q.name), [])
        items, stages = pipeline(s, raw, q.name, aliases, q.relevance)
        by_source: dict[str, int] = {}
        rows = []
        for i in items:
            rows.append({"published": i.published.strftime(_SHOWN) if i.published else "", "source": i.source, "title": i.title,
                         "link": i.link, "snippet": i.snippet})
            by_source[i.source or "(unknown)"] = by_source.get(i.source or "(unknown)", 0) + 1
        doc = {
            "newsId": id_, "entity": q.name, "aliases": list(aliases), "edition": f"{q.language}-{q.country}",
            "relevanceFilter": "on" if q.relevance else "off", "count": len(items), "fetchedAt": at.strftime(_SHOWN), "items": rows,
            "bySource": [{"count": n, "source": name} for name, n in sorted(by_source.items(), key=lambda e: -e[1])],
            "pipeline": stages, "fetched": len(raw),
            "provenance": {"feed": f"Google News RSS ({urllib.parse.urlsplit(s.base_url).hostname})", "fetched": at.strftime(_SHOWN),
                           "cachedFor": f"{s.cache_ttl} s", "terms": "Headlines and links belong to their publishers; shown for information"},
        }
        return W.upper_snake_keys(doc)

    def health(self) -> dict:
        return self._health.to_dict()

    def stats(self) -> dict:
        return {"entities": len(self.cache), "webCalls": self.web_calls, "cacheHits": self.cache_hits}

    def purge(self) -> None:
        self.cache.clear()
