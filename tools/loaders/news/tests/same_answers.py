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
"""The same answers: what a server's connectors answer for a fixed list of ids, recorded, and compared with what the Python
sources (headlines.py, quotes.py) answer for the same ids from the same web. Both read one local stand-in for the two sites
(fakeweb.py), which gives the same bytes to every reader, so every field must be equal; nothing leaves the machine.

    1. the stand-in web, on a port of your choice (it prints the two addresses):
           python3 tools/loaders/news/tests/same_answers.py web --port 19611
    2. a server whose three live connectors are on and read the stand-in (its environment):
           DRISHTI_NEWS_ENABLED=true DRISHTI_YFINANCE_ENABLED=true DRISHTI_US_EQUITIES_PRICES_ENABLED=true
           DRISHTI_NEWS_URL=http://127.0.0.1:19611/rss/search DRISHTI_YFINANCE_URL=http://127.0.0.1:19611/v8/finance/chart
       then its answers, recorded:
           python3 tools/loaders/news/tests/same_answers.py record --server http://127.0.0.1:<port> --out answers.json
    3. the Python sources' answers against the record (exit 0 when every field is equal, 1 with each difference named):
           python3 tools/loaders/news/tests/same_answers.py compare answers.json --web http://127.0.0.1:19611

`record` works on any server and any id list (--ids kind=ID ...), so two records of one lake compare as well:
`compare before.json --with after.json` (the answers of the stores before and after a change).

Left out of the comparison, by name, because they are the time of the call and not the answer: FETCHED_AT, PROVENANCE.FETCHED.
A number is equal when it is the same number (51234567 and 51234567.0 are)."""
from __future__ import annotations

import argparse
import json
import os
import pathlib
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

HERE = pathlib.Path(__file__).resolve().parent
ROOT = HERE.parents[3]
for p in (HERE, HERE.parent, ROOT / "tools" / "testdata", ROOT / "tools"):
    if str(p) not in sys.path:
        sys.path.insert(0, str(p))

TIME_OF_CALL = ("FETCHED_AT", "PROVENANCE.FETCHED")
PACKS = {"news": ("news_and_events", "news-and-markets", "news"), "quote": ("news_and_events", "news-and-markets", "yfinance"),
         "price-history": ("external_data", "us-equities", "us-equities-prices")}
IDS = [
    ("news", "NEWS-Acme"), ("news", "NEWS-Acme~all"), ("news", "NEWS-Banco_Santander@es-ES"), ("news", "NEWS-Many"),
    ("news", "NEWS-Many~all"), ("news", "NEWS-Many_résumé"), ("news", "NEWS-Federal_Reserve"), ("news", "NEWS-"), ("news", "OTHER-1"),
    ("quote", "QUOTE-ACME"), ("quote", "QUOTE-acme"), ("quote", "QUOTE-LONG"), ("quote", "QUOTE-SPY"), ("quote", "QUOTE-THIN"),
    ("quote", "QUOTE-NOPE"), ("quote", "QUOTE-bad symbol!"),
    ("price-history", "PX-LONG"), ("price-history", "PX-SPY"), ("price-history", "PX-ACME"), ("price-history", "PX-NOPE"),
]


def ask(server: str, kind: str, id_: str, token: str | None) -> dict:
    """One id's raw document from the server: {status, data} (data None when the server holds nothing under the id)."""
    url = f"{server.rstrip('/')}/api/v1/entities/{urllib.parse.quote(kind)}/~/raw?id={urllib.parse.quote(id_, safe='')}"
    headers = {"Accept": "application/json", **({"Authorization": "Bearer " + token} if token else {})}
    try:
        with urllib.request.urlopen(urllib.request.Request(url, headers=headers), timeout=60) as r:     # noqa: S310 - the operator's server
            body = json.loads(r.read().decode("utf-8"))
        return {"status": 200, "data": body.get("data") if isinstance(body, dict) else None}
    except urllib.error.HTTPError as e:
        e.close()
        return {"status": e.code, "data": None}


def record(a) -> int:
    token = os.environ.get("DRISHTI_TOKEN")
    ids = [tuple(x.split("=", 1)) for x in a.ids] if a.ids else IDS
    out = {"server": a.server, "answers": [{"kind": k, "id": i, **ask(a.server, k, i, token)} for k, i in ids]}
    pathlib.Path(a.out).write_text(json.dumps(out, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
    held = sum(1 for x in out["answers"] if x["data"] is not None)
    print(f"recorded {len(ids)} ids ({held} held, {len(ids) - held} not) -> {a.out}")
    return 0


def python_answers(web: str, ids: list[tuple[str, str]]) -> list[dict]:
    """The Python sources' answers for the ids, each with the settings of its pack's connector template, reading `web`."""
    import yaml

    import capture_market as CM
    os.environ["DRISHTI_NEWS_URL"], os.environ["DRISHTI_YFINANCE_URL"] = web.rstrip("/") + "/rss/search", web.rstrip("/") + "/v8/finance/chart"
    sources: dict = {}
    out = []
    for kind, id_ in ids:
        if kind not in sources:
            module, pack, template = PACKS[kind]
            spec = yaml.safe_load((ROOT / "modules" / module / "packs" / pack / "pack.yaml").read_text(encoding="utf-8"))
            settings = {str(k): CM.resolve(v) for k, v in (spec["connectors"][template].get("settings") or {}).items()}
            sources[kind] = CM.live_source("news" if kind == "news" else "quote", settings)
        try:
            doc = sources[kind].document(id_)
            out.append({"kind": kind, "id": id_, "status": 200 if doc is not None else 404, "data": doc})
        except OSError as e:
            out.append({"kind": kind, "id": id_, "status": 502, "data": None, "error": str(e)})
    return out


def differences(mine, theirs, path: str = "") -> list[str]:
    """Every place two JSON values differ, by its path; the fields that are the time of the call are left out."""
    if path in TIME_OF_CALL:
        return []
    if isinstance(mine, dict) and isinstance(theirs, dict):
        out = [f"{path}: fields differ: only here {sorted(set(mine) - set(theirs))}, only there {sorted(set(theirs) - set(mine))}"] \
            if set(mine) != set(theirs) else []
        for k in mine:
            if k in theirs:
                out += differences(mine[k], theirs[k], f"{path}.{k}" if path else k)
        return out
    if isinstance(mine, list) and isinstance(theirs, list):
        if len(mine) != len(theirs):
            return [f"{path}: {len(mine)} entries here, {len(theirs)} there"]
        return [d for i, (x, y) in enumerate(zip(mine, theirs)) for d in differences(x, y, f"{path}[{i}]")]
    number = lambda v: isinstance(v, (int, float)) and not isinstance(v, bool)      # noqa: E731
    if number(mine) and number(theirs):
        return [] if mine == theirs else [f"{path}: {mine!r} here, {theirs!r} there"]
    return [] if type(mine) is type(theirs) and mine == theirs else [f"{path}: {mine!r} here, {theirs!r} there"]


def compare(a) -> int:
    recorded = json.loads(pathlib.Path(a.answers).read_text(encoding="utf-8"))["answers"]
    if a.other:
        mine, label = json.loads(pathlib.Path(a.other).read_text(encoding="utf-8"))["answers"], a.other
    else:
        if not a.web:
            raise SystemExit("compare: give --web (the stand-in the record's server read) or --with another record")
        mine, label = python_answers(a.web, [(x["kind"], x["id"]) for x in recorded]), "the Python sources"
    bad = 0
    for here, there in zip(mine, recorded):
        name = f"{there['kind']} {there['id']}"
        held = (here["data"] is not None, there["data"] is not None)
        diffs = [f"held here: {held[0]}, there: {held[1]}" + (f" ({here.get('error')})" if here.get("error") else "")] if held[0] != held[1] \
            else differences(here["data"], there["data"]) if held[0] else []
        bad += bool(diffs)
        print(f"{'DIFFERENT' if diffs else 'same     '} {name}" + ("" if held[1] else "  (not held)"))
        for d in diffs[:a.show]:
            print(f"    {d}")
        if len(diffs) > a.show:
            print(f"    ... and {len(diffs) - a.show} more")
    print(f"{len(recorded) - bad} of {len(recorded)} ids the same in {label} and {a.answers}; left out: {', '.join(TIME_OF_CALL)}")
    return 1 if bad else 0


def web(a) -> int:
    import fakeweb
    f = fakeweb.FakeWeb(a.port)
    print(f"DRISHTI_NEWS_URL={f.news_url}\nDRISHTI_YFINANCE_URL={f.quote_url}\n(Ctrl+C stops it)", flush=True)
    try:
        while True:
            time.sleep(3600)
    except KeyboardInterrupt:
        f.close()
    return 0


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(prog="same_answers.py", description=__doc__.split("\n\n")[0], epilog=__doc__.split("\n\n", 1)[1],
                                 formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="cmd", required=True)
    w = sub.add_parser("web", help="the local stand-in for the two sites")
    w.add_argument("--port", type=int, default=19611)
    w.set_defaults(run=web)
    r = sub.add_parser("record", help="a server's answers for the ids")
    r.add_argument("--server", required=True)
    r.add_argument("--out", required=True)
    r.add_argument("--ids", nargs="*", metavar="KIND=ID", help="other ids than the fixed list")
    r.set_defaults(run=record)
    c = sub.add_parser("compare", help="a record against the Python sources, or against another record")
    c.add_argument("answers")
    c.add_argument("--web", help="the stand-in's address (http://127.0.0.1:19611)")
    c.add_argument("--with", dest="other", help="another record instead of the Python sources")
    c.add_argument("--show", type=int, default=12, help="differences shown an id (default 12)")
    c.set_defaults(run=compare)
    a = ap.parse_args(argv)
    return a.run(a)


if __name__ == "__main__":
    sys.exit(main())
