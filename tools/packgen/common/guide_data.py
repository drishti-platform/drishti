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

"""The two generated sections of every pack README (the product owner's request of 2026-10-26: data contract, data retrieval and details
for all packs), generated so they cannot drift:

  ## Data contracts    every kind of the pack from modules/<module>/packs/<pack>/contracts/*.contract.yaml: class, key, grain and links
                       to its two homes, never a copy: its contract (docs/contracts/packs/<pack>.md, every field) and its example
                       (docs/contracts/packs/<pack>.md#example-<domain>-<table>, a real record of the test data, every field explained)
  ## Data retrieval    per kind, where its data comes from: an external source (licence, internal-only flag, the refresh script with an
                       example), a generator of synthetic data, or a Drishti engine; how it reaches the lake, how to check it, offline

The pack README renderer (tools/packgen/common/readme.py) appends ``readme_sections(pack_dir)``, so every generator that writes a pack
README writes them. The packs' guides were merged into the feature guides in i7k (a pack's facts are its README and contract, its story
a section of the feature's guide); ``story(pack_dir)`` finds that section from tools/docs/moved.yaml.

The contracts' own pages (docs/contracts/packs/<pack>.md, tools/contracts.py docs) are generated from the same files and point here.
Where the data comes from is config: tools/packgen/common/data_retrieval.yaml. The External data page (docs/guides/WORLD_DATA_GUIDE.md)
documents every external source at length.
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

import yaml

ROOT = Path(__file__).resolve().parents[3]
if str(ROOT / "tools") not in sys.path:
    sys.path.insert(0, str(ROOT / "tools"))
import resolved as PP  # noqa: E402  (where a pack is: the Java resolver's answer, tools/resolved.py)

SPEC = Path(__file__).resolve().parent / "data_retrieval.yaml"
TESTDATA = ROOT / "data" / "testdata" / "testdata.yaml"
EXTERNAL_PAGE = "[External data](../../../../../docs/guides/WORLD_DATA_GUIDE.md)"
CONTRACTS_PAGE = "../../../../../docs/contracts/packs/{pack}.md"


def _refresh(e: dict) -> str:
    """What refreshes an external source: its data feed's command, else the generator it is typed into."""
    return f"drishti.py feed run {e['feed']}" if e.get("feed") else e["script"]


def _lake(feed: str) -> str:
    """The lake a data feed loads (config/feeds/<feed>.yaml)."""
    f = ROOT / "config" / "feeds" / f"{feed}.yaml"
    return str((_load(f.read_text(encoding="utf-8")) or {}).get("lake") or "?") if f.is_file() else "?"

def _cell(s) -> str:
    return str(s if s is not None else "").replace("|", "\\|").replace("\n", " ").strip()


def table(head: list[str], rows: list[list]) -> list[str]:
    return ["| " + " | ".join(head) + " |", "|" + "---|" * len(head)] + ["| " + " | ".join(_cell(c) for c in r) + " |" for r in rows] + [""]


def spec() -> dict:
    return _load(SPEC.read_text(encoding="utf-8"))


def contracts(pack_dir: Path) -> list[dict]:
    """The pack's contracts, in the order of its manifest's kinds (then any other)."""
    found = {}
    for f in sorted((pack_dir / "contracts").glob("*.contract.yaml")):
        c = _load(f.read_text(encoding="utf-8")) or {}
        if c.get("status") == "planned":          # an input designed before its data: on the contract pages, not in the pack's guide
            continue
        c["_file"] = f.name
        found[c.get("kind")] = c
    order = (_load((pack_dir / "pack.yaml").read_text(encoding="utf-8")) or {}).get("kinds") or [] if (pack_dir / "pack.yaml").is_file() else []
    return [found[k] for k in order if k in found] + [c for k, c in found.items() if k not in order]


def _load(text):
    """One YAML text, parsed with libyaml's loader when the install has it (the same data as ``yaml.safe_load``, several times faster)."""
    return yaml.load(text, Loader=getattr(yaml, "CSafeLoader", yaml.SafeLoader))


_TESTDATA: dict = {}


def _testdata() -> dict[str, list[dict]]:
    """data/testdata/testdata.yaml's datasets by kind (a kind may have several: the trading pack's trade has one a booking system).
    The file is parsed once while it is unchanged (read only: the datasets are shared)."""
    if not TESTDATA.is_file():
        return {}
    st = TESTDATA.stat()
    stamp = (st.st_mtime_ns, st.st_size)
    if _TESTDATA.get("stamp") != stamp:
        _TESTDATA.update(stamp=stamp, datasets=(_load(TESTDATA.read_text(encoding="utf-8")) or {}).get("datasets") or [])
    out: dict[str, list[dict]] = {}
    for d in _TESTDATA["datasets"]:
        if isinstance(d, dict) and d.get("kind"):
            out.setdefault(d["kind"], []).append(d)
    return out


def _anchor(c: dict) -> str:
    return re.sub(r"[^\w\- ]", "", f"{c['mnemonic']}: {c['title']} ({c['kind']})".lower()).replace(" ", "-")


PACK_PAGES = ROOT / "docs" / "contracts" / "packs"
SAMPLES_PAGE = "../../../../../docs/contracts/packs/{page}.md#{anchor}"


def sample_anchors() -> dict[str, tuple[str, str]]:
    """kind -> (its pack's contract page, the anchor of its example there): <a id="example-<domain>-<table>"></a>, written by
    tools/contracts.py docs for each test-data folder <domain>/<table> (testdata.yaml); a kind with no example is missing (a computed
    kind, a kind with no test data)."""
    out: dict[str, tuple[str, str]] = {}
    pages = {p.stem: p.read_text(encoding="utf-8") for p in sorted(PACK_PAGES.glob("*.md"))}
    for kind, ds in _testdata().items():
        for d in ds:
            parts = (d.get("folder") or "").split("/")
            anchor = f"example-{parts[0]}-{parts[1]}" if len(parts) == 2 else ""
            for page, text in pages.items():
                if anchor and f'<a id="{anchor}"></a>' in text:
                    out.setdefault(kind, (page, anchor))
    domains = sorted((d.name for d in (ROOT / "data" / "testdata").iterdir() if d.is_dir()), key=len, reverse=True)
    for page, text in pages.items():
        for a in re.findall(r'<a id="(example-[^"]+)"></a>', text):
            name = a[len("example-"):]
            domain = next((d for d in [*domains, page] if name.startswith(d + "-")), None)
            if domain:
                out.setdefault(name[len(domain) + 1:], (page, a))
    return out


def all_contracts() -> dict[str, dict]:
    """kind -> its contract, of every pack (with ``_pack``, the pack's folder name: its contract page)."""
    out: dict[str, dict] = {}
    for d in PP.pack_dirs().values():
        for f in sorted((d / "contracts").glob("*.contract.yaml")) if (d / "contracts").is_dir() else ():
            c = _load(f.read_text(encoding="utf-8")) or {}
            if c.get("kind"):
                c["_pack"], c["_file"] = d.name, f.name
                out[c["kind"]] = c
    return out


_FENCE = re.compile(r"^```.*?^```[ \t]*$", re.S | re.M)


def link_kinds(text: str) -> str:
    """A pack guide with its input kinds linked (tools/test_guide_contract_links.py): the first plain mention of each kind with a
    sample (`scenario-pv` in backticks; hyphenated kinds only), outside code blocks, headings and links, becomes
    [`kind`](its example) ([contract](its contract section)), unless the guide already links both."""
    cons, examples = all_contracts(), sample_anchors()
    for kind in sorted({k for k in re.findall(r"`([a-z][a-z0-9]*(?:-[a-z0-9]+)+)`", _FENCE.sub("", text)) if k in cons and k in examples}):
        page, anchor = examples[kind]
        sample = SAMPLES_PAGE.format(page=page, anchor=anchor)
        contract = f"{CONTRACTS_PAGE.format(pack=cons[kind]['_pack'])}#{_anchor(cons[kind])}"
        if f"]({sample})" in text and f"]({contract})" in text:
            continue
        fences = [(m.start(), m.end()) for m in _FENCE.finditer(text)]
        for m in re.finditer(f"`{re.escape(kind)}`", text):
            line = text[text.rfind("\n", 0, m.start()) + 1:m.start()]
            if any(a <= m.start() < b for a, b in fences) or line.startswith("#") or text[m.start() - 1:m.start()] == "[":
                continue
            text = text[:m.start()] + f"[`{kind}`]({sample}) ([contract]({contract}))" + text[m.end():]
            break
    return text


def contracts_section(pack: str, items: list[dict], where: str | None = None) -> list[str]:
    """One row per kind: what one record is, and links to its two homes, never a copy: its data contract (the fields) and its
    example (a real record of the test data, every field explained)."""
    if not items:
        return []
    page = CONTRACTS_PAGE.format(pack=pack)
    where = where or (PP.pack_dir(pack).relative_to(ROOT).as_posix() if PP.pack_dir(pack).is_relative_to(ROOT) else str(PP.pack_dir(pack)))
    examples = sample_anchors()
    out = ["## Data contracts", "",
           f"Every kind of the pack has a data contract: a YAML file beside the pack (`{where}/contracts/<kind>.contract.yaml`, "
           "checked against `tools/contracts.schema.json`) that says what one record is, its key, how it is stored and dated, and every "
           f"field with its type, presence, unit and meaning. The contracts are published on [docs/contracts/packs/{pack}.md]({page}) "
           "and each kind's example (a real record of the test data, every field explained) on "
           "[docs/contracts/packs](../../../../../docs/contracts/packs/README.md); this README links them and copies neither. Check "
           "them against the pack and its data with `python3 tools/contracts.py check` (or `drishti.py contract check`); show one with "
           "`python3 tools/contracts.py show <MNEMONIC>`.", ""]
    rows = []
    for c in items:
        ex = examples.get(c["kind"])
        rows.append([f"`{c['mnemonic']}`", f"`{c['kind']}`", c.get("class", ""), ", ".join(f"`{k}`" for k in c.get("key") or []) or "—",
                     c.get("grain", ""), f"[{c['mnemonic']}: {c['title']}]({page}#{_anchor(c)}) (`contracts/{c['_file']}`)",
                     f"[example]({SAMPLES_PAGE.format(page=ex[0], anchor=ex[1])})" if ex else "— (computed when asked)"
                     if c.get("class") in ("computed", "drishti-owned") else "— (no test data)"])
    out += table(["Command", "Kind", "Class", "Key", "Grain", "Contract", "Example"], rows)
    out += ["*Class*: **fundamental** data is delivered by a source system and stored; **input** is stored data an engine reads; "
            "**computed** is worked out by Drishti when asked and never stored by a source; **drishti-owned** is kept by Drishti itself.", ""]
    return out


def _ext(s: dict, ids: list[str]) -> list[str]:
    return [f"{s['external'][i]['title']} ({s['external'][i]['licence']}" + ("; **internal only**" if s["external"][i].get("internal") else "") + ")"
            for i in ids]


def _origin(s: dict, pack: str, c: dict) -> dict:
    p = (s["packs"].get(pack) or {})
    return (p.get("kinds") or {}).get(c["kind"]) or p.get("default") or {}


def _default_connector(c: dict) -> str | None:
    """The connector the product serves the kind by unless the site binds another (tools/contracts.py default_connector)."""
    if str(ROOT / "tools") not in sys.path:
        sys.path.insert(0, str(ROOT / "tools"))
    import importlib
    return importlib.import_module("contracts").default_connector(c)


def _default_plugin(c: dict) -> str | None:
    """The plugin of the kind's default connector."""
    _default_connector(c)
    import importlib
    return importlib.import_module("contracts").default_plugin(c)


def _on_as_shipped(pack: str, conn: str) -> bool:
    """Whether the pack's own connector ``conn`` ships enabled (``enabled: ${NAME:true}``, or no ``enabled`` at all)."""
    manifest = PP.pack_dir(pack) / "pack.yaml"
    c = ((_load(manifest.read_text(encoding="utf-8")) or {}).get("connectors") or {}).get(conn)
    return isinstance(c, dict) and str(c.get("enabled", True)).lower().rstrip("}").endswith("true")


def _table_path(c: dict) -> str:
    """The binding hint's lake table as a folder under the lake root (risk.scenario-pv → risk/scenario-pv)."""
    return ((c.get("binding-hint") or {}).get("lake-table") or c["kind"]).replace(".", "/", 1)


def _feed_lake(o: dict, c: dict, conn: str | None) -> str:
    """How a feed-filled kind reaches Drishti: its feed, its lake's table, its connector, and the committed snapshot of the same data
    (data/testdata/<pack>/<kind>/: the standard data pattern; the packs' samples/ hold a few reference documents only, never served)."""
    feed = _load((ROOT / "config" / "feeds" / f"{o['feed']}.yaml").read_text(encoding="utf-8"))
    domain = _table_path(c).split("/", 1)[0]
    snap = [x for x in _testdata().get(c["kind"], []) if x.get("snapshot") and x.get("folder")]
    shot = ""
    if snap:
        x = snap[0]
        lake = x.get("lake") or "demo"
        shot = (f"; the committed snapshot `data/testdata/{x['folder']}/` ({x['documents']:,} documents, retrieved {str(x['captured'])[:10]}) → "
                f"`lake demo` → the lake `{lake}`" + ("" if conn is None else f", same connector"))
    return (f"the daily feed `{o['feed']}` → `<data>/delta/{feed['lake']}/{domain}/{c['kind']}/` (lake `{feed['lake']}`) → connector "
            f"`{conn}`{shot}")


def retrieval_section(pack: str, items: list[dict]) -> list[str]:
    if not items:
        return []
    s, td = spec(), _testdata()
    out = ["## Data retrieval", "",
           "Where each kind's data comes from, how it reaches the lake and how to check it. Three origins: **external** data, fetched "
           "from a public source by its data feed (each source, its licence and worked examples on the "
           f"{EXTERNAL_PAGE} help page); **synthetic** test data (or hand-written reference data), written by a generator with "
           "fictitious names; **computed** by a "
           "Drishti engine when it is asked, never stored by a source.", ""]
    rows, used_ext, used_gen = [], [], []
    for c in items:
        st = c.get("binding-hint") or {}
        o = _origin(s, pack, c)
        conn = _default_connector(c)
        if c.get("class") in ("computed", "drishti-owned"):
            guide = s["engines"].get(conn, "")
            how = " ".join(str(c.get("source", "")).split())
            for lead in ("computed by Drishti: ", "Drishti "):
                how = how[len(lead):] if how.startswith(lead) else how
            origin = "computed by Drishti: " + how + (f"; see {guide}" if guide else "")
            lake = "nothing to load: computed from its inputs when asked" if st.get("computed") else \
                f"published by the server to `<data>/delta/{_table_path(c)}/`"
        elif o.get("external"):
            used_ext += [i for i in o["external"] if i not in used_ext]
            origin = "external: " + "; ".join(_ext(s, o["external"]))
            scripts = sorted({_refresh(s["external"][i]) for i in o["external"]})
            origin += " — refreshed by " + ", ".join(f"`{x}`" for x in scripts)
            lake = _feed_lake(o, c, conn) if o.get("feed") else None
        elif not o.get("generator"):                # a kind data_retrieval.yaml does not describe (a widened local pack): say so
            origin, lake = "not described in tools/packgen/common/data_retrieval.yaml", None
        else:
            gen = s["generators"][o["generator"]]
            used_gen += [g for g in (o["generator"], o.get("also")) if g and g not in used_gen]
            origin = f"{gen.get('label', 'synthetic')}: `{gen['run']}`" + (f" (and `{s['generators'][o['also']]['run']}` for samples/)" if o.get("also") else "")
            if o.get("official"):
                used_ext += [i for i in o["official"] if i not in used_ext]
                origin += "; official public data optional: " + "; ".join(_ext(s, o["official"])) + \
                          " (`drishti.py feed run market_data`, to the data folder; read live by the feed connectors, off as shipped)"
            lake = None
        if lake is None:
            d = (td.get(c["kind"]) or [None])[0]
            folders = [x["folder"] for x in td.get(c["kind"]) or [] if x.get("folder")]
            if folders:
                lake = ", ".join(f"`data/testdata/{f}/`" for f in folders) + " → `lake demo` → connector " + \
                       ", ".join(f"`{x.get('connector')}`" for x in td[c["kind"]] if x.get("folder"))
                if conn and conn not in {x.get("connector") for x in td[c["kind"]]}:
                    shipped = "once its feed has run (on as shipped)" if _on_as_shipped(pack, conn) else "when it is switched on (off as shipped)"
                    lake += f"; live through connector `{conn}` (plugin `{_default_plugin(c)}`) {shipped}"
            elif d and d.get("samples"):
                lake = f"`{d['samples']}/` → `lake demo` → connector `{d.get('connector')}`"
            elif st.get("test-data"):
                lake = ", ".join(f"`{x}/`" for x in st["test-data"]) + f" → connector `{conn}`"
            else:
                lake = f"read live by connector `{conn}` (plugin `{st.get('plugin')}`) when it is switched on; nothing is committed"
        rows.append([f"`{c['mnemonic']}`", f"`{c['kind']}`", origin, lake])
    out += table(["Command", "Kind", "Origin", "How it reaches Drishti"], rows)
    if used_ext:
        out += ["### External sources", ""]
        out += table(["Source", "Where", "Licence", "Internal only", "Refresh"], [[
            e["title"], e["url"], e["licence"], "**yes**" if e.get("internal") else "no",
            f"`python3 tools/drishti.py feed run {e['feed']}" + (f" -- {e['source']}" if e.get("source") else "") + "`" if e.get("feed") else f"`{e['script']}` {e['source']}"]
            for e in (s["external"][i] for i in used_ext)])
        internal = [s["external"][i]["title"] for i in used_ext if s["external"][i].get("internal")]
        if internal:
            out += ["**Internal only:** " + "; ".join(internal) + ". The terms restrict reuse or forbid redistribution: the data is for "
                    "internal demonstrations only, never written into a committed folder without `--internal-ok`, and must be raised with "
                    "the owner before any client or external use.", ""]
        feeds = sorted({s["external"][i]["feed"] for i in used_ext if s["external"][i].get("feed") in s["feeds"]})
        for fd in feeds:
            info = s["feeds"][fd]
            ex = [(f"feed status {fd}", "its last runs: last success, rows, failures (offline: the run ledger)"),
                  (f"feed run {fd} --dry-run", "what would be fetched and loaded; changes nothing"),
                  (f"feed run {fd}", f"pull today's data and load it into the lake `{_lake(fd)}` (what the daily schedule runs)")]
            ex += [(f"feed run {fd} {e[0]}", e[1]) for e in info.get("examples") or []]
            w = max(len(f"python3 tools/drishti.py {e[0]}") for e in ex) + 2
            out += ["Run these from the Drishti folder (the repository root, or the install folder of a release).", "", "```bash"] + [f"python3 tools/drishti.py {e[0]}".ljust(w) + f"# {e[1]}" for e in ex] + ["```", "",
                    f"The same with the Python you run Drishti with: `python3 tools/drishti.py feed run {fd}` on Linux and macOS, "
                    f"`py tools\\drishti.py feed run {fd}` on Windows (every argument is passed on); the daily schedule entries: `drishti.py feed schedule --cron` (or "
                    "`--systemd`, `--windows`) ([WORLD_DATA_GUIDE.md](../../../../../docs/guides/WORLD_DATA_GUIDE.md)).", ""]
    if used_gen:
        out += ["### Generators", ""]
        out += table(["Generator", "Writes", "Check"], [[f"`{s['generators'][g]['run']}`", s["generators"][g]["what"],
                                                         f"`{s['generators'][g]['check']}`" if s["generators"][g].get("check") else "—"] for g in used_gen])
    out += ["### Into the lake, checking, offline", "",
            "- **The lake.** `python3 tools/drishti.py lake demo` reads `data/testdata/testdata.yaml` and writes every dataset (test data, "
            "the committed public-data snapshots) into `<data>/delta/<domain>/<kind>/`, where the pack's Delta "
            "connector serves it; a computed kind needs nothing loaded. `lake build` loads your own large JSON exports the same way "
            "([Command line](../../../../../docs/guides/CLI_REFERENCE.md)).",
            "- **Checking.** `python3 tools/contracts.py check` compares every contract with the pack and its data; each generator's "
            "`--check` (above) fails when the committed files differ from what it would write; in the console, `<MNEMONIC> <GO>` lists "
            "a kind and the pack's code opens its overview with the count of each kind.",
            "- **Offline.** Everything committed works without a network: the test data and the public-data snapshots are in "
            "the repository and `lake demo` reads only them. A data feed runs offline from its download cache (`--offline`); a "
            "connector that reaches the internet (the public-data feeds) is off as shipped and never starts on a machine "
            "configured offline (`drishti.offline.plugins`).", ""]
    return out


def sections(pack_dir: Path) -> list[str]:
    """Both sections for the pack in ``pack_dir`` (nothing when it has no contracts, as the retired example packs)."""
    pack_dir = Path(pack_dir)
    items = contracts(pack_dir)
    pack = pack_dir.name
    where = pack_dir.resolve().relative_to(ROOT).as_posix() if pack_dir.resolve().is_relative_to(ROOT) else None
    return contracts_section(pack, items, where) + retrieval_section(pack, items)


# -- the pack README (tools/packgen/common/readme.py) carries both sections; the pack's story is a section of a feature guide ----------

MOVED = ROOT / "tools" / "docs" / "moved.yaml"


def readme_sections(pack_dir: Path) -> list[str]:
    """Both sections as the pack's README carries them: the links one folder up from the old guides/ folder."""
    return [x.replace("../../../../../", "../../../../") for x in sections(pack_dir)]


def _slug(heading: str) -> str:
    return re.sub(r"[^\w\- ]", "", heading.strip().lower()).replace(" ", "-")


def story(pack_dir: Path) -> tuple[str, str] | None:
    """Where the pack's story lives since its guide was merged (i7k): (the feature guide's path from the repository root, the anchor of
    its ``## `` section about the pack), from tools/docs/moved.yaml's row for ``<pack>/guides/<pack>.md``; None when the pack had no guide."""
    pack_dir = Path(pack_dir)
    if not pack_dir.resolve().is_relative_to(ROOT) or not MOVED.is_file():
        return None
    old = f"{pack_dir.resolve().relative_to(ROOT).as_posix()}/guides/{pack_dir.name}.md"
    rows = (_load(MOVED.read_text(encoding="utf-8")) or {}).get("moved") or []
    # the row is under the pack's folder when the guide was merged (its module's or the kernel's then), spelled as the reference tag spelled it
    # (hyphen) or as the id is now (underscore)
    tails = tuple(f"/{n}/guides/{n}.md" for n in dict.fromkeys((pack_dir.name, pack_dir.name.replace("_", "-"))))
    to = next((r.get("to") for r in rows if isinstance(r, dict) and r.get("to") and (r.get("from") == old or str(r.get("from")).endswith(tails))), None)
    if not to or not (ROOT / to).is_file():
        return None
    title = str((_load((pack_dir / "pack.yaml").read_text(encoding="utf-8")) or {}).get("title") or "").lower() \
        if (pack_dir / "pack.yaml").is_file() else ""
    names = [f"{pack_dir.name} pack", f"{pack_dir.name.replace('_', ' ').replace('-', ' ')} pack"] + ([f"{title} pack"] if title else [])
    for line in (ROOT / to).read_text(encoding="utf-8").splitlines():
        if line.startswith("## ") and any(n in line[3:].lower() for n in names):
            return to, _slug(line[3:])
    return to, ""
