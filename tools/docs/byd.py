#!/usr/bin/env python3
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

"""Bring your data: one guide per loadable kind, generated from its data contract, its pack and a small hand file.

    python3 tools/docs/byd.py                        write every guide of this repository
    python3 tools/docs/byd.py --check                write nothing; fail naming every guide that is missing, stale or left over
    python3 tools/docs/byd.py --repo DIR [--check]   the same over another repository (an application or a module repository)
    python3 tools/docs/byd.py --list                 every loadable kind, its guide and its hand file

Where a guide goes. A kind's guide sits beside its pack's contract page: the page ``<D>/contracts/packs/<pack>.md`` gives the guide
``<D>/bring-your-data/<kind>.md`` and the folder's index ``<D>/bring-your-data/README.md`` (``<D>`` is ``docs/`` of a repository, or
``modules/<module>/docs/`` of a module that keeps its own contract pages). A folder opts in by existing: a module whose ``bring-your-data/``
folder is not there yet is listed as pending (``--list``, and one line in ``--check``), never failed.

What a guide is made of. The contract (``<pack>/contracts/<kind>.contract.yaml``: key, grain, fields, the lake table), the pack (its
connectors, its README's front matter and its samples), the inbox rules a pack ships for the kind (``dataload:`` of a ``pack.yaml``, with
the field map ``mappings:`` names), the feeds whose datasets name the kind (``config/feeds/*.yaml``, ``modules/*/feeds/*.yaml``) and the
hand file ``<D>/bring-your-data/<kind>.yaml`` (what generation cannot know; optional; schema in HAND_KEYS below and in
docs/guides/DEVELOPER_GUIDE.md, "A Bring your data guide for a new kind"). Fields are never copied by hand: the guide links the contract.

Loadable: a contract of class other than computed or drishti-owned, status active, read through a lake connector (delta or iceberg) of its
pack, or routed by a pack's inbox rule.
"""
from __future__ import annotations

import argparse
import html
import json
import os
import re
import sys
from dataclasses import dataclass, field
from pathlib import Path

import yaml

ROOT = Path(__file__).resolve().parents[2]
FOLDER = "bring-your-data"
DATE = "2026-11-27"                       # the example business date of every guide (a date in an example is an example)
NOT_LOADED = {"computed", "drishti-owned"}
LAKE_PLUGINS = {"delta", "iceberg"}
HAND_KEYS = {"format", "kind", "pack", "for", "example", "screens", "daily", "errors"}
GENERATOR = "tools/docs/byd.py"
LINUX_PY = "python3.13 tools/drishti.py"
WINDOWS_PY = r"py -3.13 tools\drishti.py"

#: the framework guide sections a guide refers to: key -> (document under docs/, heading number, its words for a reader)
GUIDE_SECTIONS = {
    "inbox": ("guides/DATA_LAKE_GUIDE.md", "3.1", "the data inbox"),
    "build": ("guides/DATA_LAKE_GUIDE.md", "3.2", "lake build"),
    "upload": ("guides/DATA_LAKE_GUIDE.md", "3.5", "Upload a file and build its .ready"),
    "ready": ("guides/DATA_LAKE_GUIDE.md", "4.", "every key of the .ready file"),
    "routing": ("guides/DATA_LAKE_GUIDE.md", "5.1", "the routing rules"),
    "dates": ("guides/DATA_LAKE_GUIDE.md", "5.2", "the business date of a file"),
    "modes": ("guides/DATA_LAKE_GUIDE.md", "5.3", "replace and append"),
    "undo": ("guides/DATA_LAKE_GUIDE.md", "5.5", "undo a load"),
    "check": ("guides/DATA_LAKE_GUIDE.md", "8.", "checking a load"),
}


def _license() -> str:
    text = (ROOT / "config" / "license-header.txt").read_text(encoding="utf-8").strip()
    return "<!--\n" + "\n".join(("  " + ln).rstrip() for ln in text.splitlines()) + "\n-->\n"


def _yaml(path: Path):
    return yaml.safe_load(path.read_text(encoding="utf-8")) if path.is_file() else None


def github_slug(text: str) -> str:
    """A heading's anchor as GitHub (and the console's Help, core/guides.py) writes it."""
    v = html.unescape(re.sub(r"<[^>]+>", "", text)).strip().lower()
    v = re.sub(r"[`*_]", lambda m: "_" if m.group(0) == "_" else "", v)
    v = re.sub(r"[^\w\- ]", "", v)
    return v.replace(" ", "-")


def headings(path: Path) -> list[str]:
    """The headings of a Markdown file, outside fenced blocks."""
    out, fence = [], False
    for ln in path.read_text(encoding="utf-8").splitlines() if path.is_file() else []:
        if re.match(r"^\s*(```|~~~)", ln):
            fence = not fence
        elif not fence and (m := re.match(r"^#{1,6}\s+(.*?)\s*#*\s*$", ln)):
            out.append(m.group(1))
    return out


# ------------------------------------------------------------------------------------------------ what a repository holds

@dataclass
class Pack:
    name: str
    dir: Path
    module_dir: Path
    manifest: dict

    @property
    def connectors(self) -> dict:
        return {n: c for n, c in (self.manifest.get("connectors") or {}).items() if isinstance(c, dict)}


@dataclass
class Route:
    """One way a file of the kind reaches its table: a pack's inbox rule, or the kind's own name."""
    pack: Pack                 # the pack whose rule (and connector) it is
    name: str                  # how the guide names it: the mapping's system, else the pack's title
    match: str                 # the file name pattern, the date written <date>
    connector: str
    lake: str
    table: str                 # domain.table of the lake file
    key: str
    mapping: dict | None = None
    mapping_path: Path | None = None
    rule: bool = False         # a shipped inbox rule routes it (else the file's name does)

    def file(self, kind: str) -> str:
        return self.match.replace("<date>", DATE)


@dataclass
class Kind:
    name: str
    pack: Pack
    contract: dict
    contract_path: Path
    page: Path                 # the pack's contract page
    routes: list[Route] = field(default_factory=list)
    feeds: list[tuple[str, Path | None]] = field(default_factory=list)

    @property
    def docs(self) -> Path:
        return self.page.parent.parent.parent

    @property
    def out(self) -> Path:
        return self.docs / FOLDER / f"{self.name}.md"

    @property
    def hand_path(self) -> Path:
        return self.docs / FOLDER / f"{self.name}.yaml"


def packs(repo: Path) -> list[Pack]:
    """Every pack a repository ships: modules/<module>/packs/<pack>/pack.yaml (each module's own packs folder)."""
    out = []
    for mf in sorted(repo.glob("modules/*/packs/*/pack.yaml")):
        m = _yaml(mf) or {}
        out.append(Pack(str(m.get("pack") or mf.parent.name), mf.parent, mf.parent.parent.parent, m))
    if (repo / "module.yaml").is_file():       # a module repository: the module is the repository, its packs are packs/<pack>/
        for mf in sorted(repo.glob("packs/*/pack.yaml")):
            m = _yaml(mf) or {}
            out.append(Pack(str(m.get("pack") or mf.parent.name), mf.parent, repo, m))
    return out


def contract_page(repo: Path, pack: Pack) -> Path:
    """The pack's contract page: its module's own docs/contracts/packs/<pack>.md, else the repository's."""
    own = pack.module_dir / "docs" / "contracts" / "packs" / f"{pack.name}.md"
    return own if own.is_file() else repo / "docs" / "contracts" / "packs" / f"{pack.name}.md"


def lake_table(settings: dict, kind: str, hint: str | None) -> str | None:
    tables = [t.strip() for t in str(settings.get("lake-tables") or "").split(",") if t.strip()]
    if hint and hint in tables:
        return hint
    return next((t for t in tables if t.rsplit(".", 1)[-1] == kind), tables[0] if len(tables) == 1 else hint)


def lake_connector(pack: Pack, kind: str, hint: str | None) -> tuple[str, str, str] | None:
    """(connector, lake, domain.table) of the pack's first lake connector that serves the kind."""
    for name, c in pack.connectors.items():
        st = c.get("settings") or {}
        if c.get("plugin") in LAKE_PLUGINS and kind in (c.get("kinds") or []) and st.get("lake"):
            table = lake_table(st, kind, hint)
            if table:
                return name, str(st["lake"]), table
    return None


def rules(pack: Pack) -> list[dict]:
    """The inbox rules a pack ships (``dataload:`` of its pack.yaml names the file)."""
    name = pack.manifest.get("dataload")
    data = _yaml(pack.dir / str(name)) if isinstance(name, str) else None
    return [r for r in ((data or {}).get("dataload") or {}).get("rules") or [] if isinstance(r, dict)]


def _match(glob: str) -> str:
    """A rule's glob written as a file name: the * that stands for the date becomes <date>."""
    return glob.replace("*", "<date>", 1)


def routes(all_packs: list[Pack], owner: Pack, contract: dict) -> list[Route]:
    kind = contract["kind"]
    bh = contract.get("binding-hint")
    hint = bh.get("lake-table") if isinstance(bh, dict) else None      # a prose hint names no table
    key = (contract.get("key") or [""])[0] if len(contract.get("key") or []) == 1 else ""
    out = []
    for p in all_packs:
        for r in rules(p):
            if r.get("kind") != kind:
                continue
            conn = p.connectors.get(str(r.get("connector") or "")) or {}
            st = conn.get("settings") or {}
            mp = (p.manifest.get("mappings") or {}).get(kind)
            mpath = p.dir / mp if isinstance(mp, str) else None
            mapping = _yaml(mpath) if mpath else None
            name = str((mapping or {}).get("system") or p.manifest.get("title") or p.name)
            out.append(Route(p, name, _match(str(r.get("match") or "")), str(r.get("connector") or ""), str(r.get("lake") or st.get("lake") or ""),
                             str(r.get("table") or lake_table(st, kind, None) or hint or ""), str(r.get("key") or key), mapping, mpath, True))
    if out:
        return out
    found = lake_connector(owner, kind, hint)
    if found is None:
        return []
    conn, lake, table = found
    return [Route(owner, str(owner.manifest.get("title") or owner.name), f"{kind}.<date>.jsonl.gz", conn, lake, table, key)]


def feeds(repo: Path, kind: str, pack: str) -> list[tuple[str, Path | None]]:
    """The feeds whose datasets load the kind, each with its load page when the repository has one (docs/guides/loads/load-<feed>.md)."""
    out = []
    for f in sorted([*repo.glob("config/feeds/*.yaml"), *repo.glob("modules/*/feeds/*.yaml")]):
        data = _yaml(f) or {}
        if any(isinstance(d, dict) and d.get("kind") == kind and d.get("pack") == pack for d in (data.get("datasets") or {}).values()):
            page = repo / "docs" / "guides" / "loads" / f"load-{data.get('feed') or f.stem}.md"
            out.append((str(data.get("feed") or f.stem), page if page.is_file() else None))
    return out


def loadable(contract: dict) -> bool:
    return contract.get("class") not in NOT_LOADED and contract.get("status", "active") == "active"


def kinds(repo: Path) -> tuple[list[Kind], list[Kind]]:
    """(the kinds with a guide folder, the kinds whose folder does not exist yet), each loadable, in pack then kind order."""
    every = packs(repo)
    done, pending = [], []
    for p in every:
        for cf in sorted(p.dir.glob("contracts/*.contract.yaml")):
            c = _yaml(cf) or {}
            if not c.get("kind") or not loadable(c):
                continue
            rs = routes(every, p, c)
            if not rs:
                continue
            k = Kind(str(c["kind"]), p, c, cf, contract_page(repo, p), rs, feeds(repo, str(c["kind"]), p.name))
            (done if (k.docs / FOLDER).is_dir() else pending).append(k)
    names = [(k.docs, k.name) for k in done]
    dup = sorted({n for n in names if names.count(n) > 1})
    if dup:
        raise SystemExit("two packs give one guide folder a kind of the same name: " + ", ".join(f"{d}/{n}" for d, n in dup))
    return done, pending


# ------------------------------------------------------------------------------------------------ the hand file

def hand(k: Kind) -> dict:
    """The kind's hand file (empty when there is none), its keys checked."""
    data = _yaml(k.hand_path) or {}
    if not isinstance(data, dict):
        raise SystemExit(f"{k.hand_path}: not a mapping")
    bad = sorted(set(data) - HAND_KEYS)
    if bad:
        raise SystemExit(f"{k.hand_path}: unknown keys {bad} (the keys: {sorted(HAND_KEYS)})")
    if data.get("kind") not in (None, k.name):
        raise SystemExit(f"{k.hand_path}: kind {data.get('kind')!r}, the file is for {k.name!r}")
    for s in data.get("screens") or []:
        if not isinstance(s, dict) or set(s) - {"where", "see"} or not s.get("where"):
            raise SystemExit(f"{k.hand_path}: each screen is {{where, see}}, got {s!r}")
    for e in data.get("errors") or []:
        if not isinstance(e, dict) or set(e) - {"see", "means", "do"} or not e.get("see"):
            raise SystemExit(f"{k.hand_path}: each error is {{see, means, do}}, got {e!r}")
    return data


# ------------------------------------------------------------------------------------------------ rendering

class Ctx:
    """What one guide's links need: the repository, the framework, where the guide sits."""

    def __init__(self, repo: Path, out: Path):
        self.repo, self.out = repo, out
        self.framework = repo.resolve() == ROOT.resolve()

    def rel(self, path: Path) -> str:
        return os.path.relpath(path, self.out.parent).replace(os.sep, "/")

    def guide(self, key: str) -> str:
        """A framework guide's section: a link in the framework, its name and number elsewhere (the Help holds it)."""
        doc, number, words = GUIDE_SECTIONS[key]
        path = ROOT / "docs" / doc
        head = next((h for h in headings(path) if h.startswith(number + " ") or (number.endswith(".") and h.startswith(number))), None)
        title = "the Data lake and data load guide"
        if head is None:
            return f"{title} ({words})"
        if self.framework:
            return f"[{title}, section {number.rstrip('.')}]({self.rel(path)}#{github_slug(head)})"
        return f"{title} (Help), section {number.rstrip('.')}, {words}"


def _fold(value, keep: int = 2):
    """A sample record with every list cut to its first ``keep`` elements and a marker for the rest."""
    if isinstance(value, list):
        head = [_fold(v, keep) for v in value[:keep]]
        return head + ([f"… {len(value) - keep} more"] if len(value) > keep else [])
    if isinstance(value, dict):
        return {k: _fold(v, keep) for k, v in value.items()}
    return value


WIDE = 60                                 # a sample written longer than this many lines shows its first scalar fields only
CUT = 14                                  # ... this many of them, as one line per record


def sample(k: Kind) -> tuple[Path, int, str, str] | None:
    """(the pack's sample file, its record count, how it was shortened, the text) or None. Records are shown as they are sent: the
    fields Drishti computes and the ``_`` fields left out, each list cut to two elements; a wide record shows only its first scalar fields."""
    f = k.pack.dir / "samples" / f"{k.name}.jsonl"
    if not f.is_file():
        return None
    lines = [ln for ln in f.read_text(encoding="utf-8").splitlines() if ln.strip()]
    if not lines:
        return None
    derived = {x.get("name") for x in k.contract.get("fields") or [] if x.get("presence") == "derived"}
    recs = [{n: v for n, v in json.loads(ln).items() if not n.startswith("_") and n not in derived} for ln in lines[:2]]
    rec = _fold(recs[0])
    pretty = json.dumps(rec, ensure_ascii=False, indent=2)
    if pretty.count("\n") < WIDE:
        one = json.dumps(rec, ensure_ascii=False)
        return f, len(lines), "each list cut to two elements (a string `\"… N more\"` stands for the rest and is not data)", one if len(one) <= 400 else pretty
    cut = [{n: v for n, v in r.items() if not isinstance(v, (list, dict)) and v not in ("", None)} for r in recs]
    keys = list(cut[0])[:CUT]
    text = "\n".join(json.dumps({n: r[n] for n in keys if n in r}, ensure_ascii=False) for r in cut)
    return f, len(lines), f"cut to {len(keys)} of their {len(recs[0])} fields (the lists and the empty fields left out)", text


def readme(pack: Pack) -> tuple[dict, Path]:
    """The pack README's front matter and its path."""
    path = pack.dir / "README.md"
    text = path.read_text(encoding="utf-8") if path.is_file() else ""
    m = re.search(r"^---\n(.*?)\n---\n", text, re.S | re.M)
    return (yaml.safe_load(m.group(1)) or {}) if m else {}, path


def _send(f: dict) -> str:
    pr = f.get("presence")
    return {"required": "required", "optional": "optional", "derived": "leave out: Drishti computes it"}.get(pr, str(pr or "optional"))


def field_table(c: dict) -> list[str]:
    rows = ["| Field | Type | Send it | Links to |", "|---|---|---|---|"]
    for f in c.get("fields") or []:
        link = f"`{f['link']}`" if f.get("link") else ""
        rows.append(f"| `{f['name']}` | {f.get('type', '')} | {_send(f)} | {link} |")
    nested = c.get("nested") or {}
    if nested:
        rows.append("")
        rows.append("Nested parts (their fields are in the contract): " + ", ".join(f"`{n}` ({len(v or [])} fields)" for n, v in nested.items()) + ".")
    return rows


def _example_id(c: dict) -> str:
    key = (c.get("key") or [None])[0]
    return next((str(f.get("example")) for f in c.get("fields") or [] if f.get("name") == key and f.get("example") is not None), "")


def _win(path: str) -> str:
    return path.replace("/", "\\")


def _table_path(table: str) -> str:
    return table.replace(".", "/", 1)


def render(repo: Path, k: Kind, sibs: list[Kind] | None = None) -> str:
    c, h = k.contract, hand(k)
    ctx = Ctx(repo, k.out)
    title = str(c.get("title") or k.name)
    mn = str(c.get("mnemonic") or "")
    fm, rpath = readme(k.pack)
    module = str(fm.get("module") or k.pack.module_dir.name)
    r0 = k.routes[0]
    f0 = r0.file(k.name)
    pack_dir = k.pack.dir.relative_to(repo).as_posix()
    key = r0.key
    eid = _example_id(c)
    anchor = github_slug(f"{mn}: {title} (`{k.name}`)") if mn else github_slug(f"{title} (`{k.name}`)")
    contract_link = (f"[the {mn or k.name} contract]({ctx.rel(k.page)}#{anchor})" if k.page.is_file()
                     else f"[the {mn or k.name} contract]({ctx.rel(k.contract_path)})")   # a pack without commands has no contract page: the contract file itself
    has_example = f'id="example-{k.pack.name}-{k.name}"' in (k.page.read_text(encoding="utf-8") if k.page.is_file() else "")
    example_link = f"[its example]({ctx.rel(k.page)}#example-{k.pack.name}-{k.name})" if has_example else ""
    full = f" A complete record from the test data is {example_link} in the contract." if has_example else ""
    readme_heads = {github_slug(x) for x in headings(rpath)}
    readme_link = f"[the {k.pack.name} pack's README]({ctx.rel(rpath)}" + (f"#{github_slug('`' + k.name + '`')})" if github_slug(f"`{k.name}`") in readme_heads else ")")
    required = [f["name"] for f in c.get("fields") or [] if f.get("presence") == "required"]
    rel_contract = k.contract_path.relative_to(repo).as_posix()
    srcs = [rel_contract, rpath.relative_to(repo).as_posix()] + ([k.hand_path.relative_to(repo).as_posix()] if k.hand_path.is_file() else [])
    L: list[str] = [_license() + f"<!-- Generated by {GENERATOR} from {', '.join(srcs)}: edit those, not this file. -->", ""]
    L.append(f"# Bring your data: {title} (`{k.name}`)")
    L.append("")
    L += [crumbs(k), "", prev_next(k, sibs or [k]), ""]
    L.append(f"Your own {title.lower()} data, loaded into Drishti from a file: what it is, the shape of one line, a sample, the three ways to load it "
             f"(the server's data inbox first, then the Upload screen, then a script straight into the lake), how to check it, the daily routine "
             f"and the errors in words. Command `{mn}` · kind `{k.name}` · pack `{k.pack.name}` · module `{module}`." if mn else
             f"Your own {title.lower()} data, loaded into Drishti from a file. Kind `{k.name}` · pack `{k.pack.name}` · module `{module}`.")
    L.append("")

    # 1 ---------------------------------------------------------------------------------------------------------------
    L += ["## 1. What the data is", ""]
    L.append(str(h.get("for") or c.get("description") or "").strip())
    L.append("")
    facts = [("Grain", c.get("grain")), ("Key", " + ".join(f"`{x}`" for x in c.get("key") or [])),
             ("Id pattern", ", ".join(f"`{x}`" for x in c.get("id-pattern") or [])), ("Dated by", c.get("dated-by")),
             ("Cadence", (c.get("cadence") or {}).get("frequency")), ("Class", c.get("class")),
             ("Lake table", ", ".join(sorted({f"`{r.table}` in lake `{r.lake}`" for r in k.routes}))),
             ("Read by", ", ".join(sorted({f"connector `{r.connector}`" for r in k.routes}))),
             ("The pack", f"{fm.get('summary') or k.pack.manifest.get('description') or ''} ({readme_link})")]
    L += ["| | |", "|---|---|"] + [f"| {a} | {b} |" for a, b in facts if b]
    L.append("")

    # 2 ---------------------------------------------------------------------------------------------------------------
    L += ["## 2. The JSONL shape", ""]
    L.append(f"A file is **JSON Lines**: one JSON object per line, one line per record, `UPPER_SNAKE` field names, UTF-8, plain or gzip "
             f"(`.jsonl`, `.jsonl.gz`; `.zip` and `.tar.gz` are read too). The one home of every field (its meaning, unit, example and checks) is "
             f"{contract_link}; the table below is generated from it and only says what to send.")
    L.append("")
    L += field_table(c)
    L.append("")

    # 3 ---------------------------------------------------------------------------------------------------------------
    L += ["## 3. A sample", ""]
    s = sample(k)
    if s:
        f, n, how, text = s
        L.append(f"The first record{'s' if text.count(chr(10)) and not text.startswith('{' + chr(10)) else ''} of the pack's sample file `{f.relative_to(repo).as_posix()}` ({n} records), as you would send "
                 f"{'them' if text.count(chr(10)) and not text.startswith('{' + chr(10)) else 'it'}: the fields Drishti computes and the `_` fields left out, {how}.{full}")
        L += ["", "```json", text, "```", ""]
    else:
        L += [f"The pack ships no sample file of this kind; a complete record is {example_link} in the contract." if has_example else "The pack ships no sample file of this kind.", ""]
    if h.get("example"):
        L += ["**Worked example.**", "", str(h["example"]).strip(), ""]

    # 4 ---------------------------------------------------------------------------------------------------------------
    L += ["## 4. Load it", ""]
    L.append("Three ways, the same rules for the table, the business date and the mode; the server's way first (production). Every command "
             "runs from the Drishti folder and reads these variables, set once (Linux `export`, Windows `setx` and a new window):")
    L.append("")
    L += ["| Variable | Holds |", "|---|---|",
          "| `DRISHTI_HOME` | the Drishti folder (the one that holds `tools`) |",
          "| `DRISHTI_DATA_DIR` | the data folder; the inbox is its `dataload/inbox` |",
          "| `DRISHTI_SERVER` | the server's address, for the commands that talk to it |",
          "| `DRISHTI_TOKEN` | an API token with the `loads:write` scope (never on a command line) |", ""]
    L.append(f"**The file's name** carries the table and the business date ({ctx.guide('dates')}):")
    L.append("")
    multi = len(k.routes) > 1
    if multi:
        L += ["| Source | File name | Inbox rule of pack | Connector | Key | Table |", "|---|---|---|---|---|---|"]
        L += [f"| {r.name} | `{r.match}` | `{r.pack.name}` | `{r.connector}` | `{r.key}` | `{r.table}` |" for r in k.routes]
    else:
        how = f"the inbox rule of pack `{r0.pack.name}`" if r0.rule else "the file's own name (the pack that has a kind of that name)"
        L.append(f"`{r0.match}`, for example `{f0}`; it is routed by {how} to table `{r0.table}` of lake `{r0.lake}`.")
    L.append("")
    if any(r.mapping is not None for r in k.routes):
        L += mapping_section(repo, ctx, k)

    L += ["### 4a. The server's data inbox", ""]
    L.append(f"Drop the file, then its `.ready` marker, then ask for a cycle ({ctx.guide('inbox')}). The inbox is an engine: Admin → Engines → "
             f"**Data inbox**, or `{LINUX_PY} server engines on dataload --reason 'first load'`.")
    L.append("")
    L += ["Linux:", "", "```bash", 'cd "$DRISHTI_HOME"',
          f'cp /landing/{f0} "$DRISHTI_DATA_DIR/dataload/inbox/"',
          f'touch "$DRISHTI_DATA_DIR/dataload/inbox/{f0}.ready"',
          "sleep 30                       # a file is taken once unchanged for 30 s (stable-seconds)",
          f"{LINUX_PY} dataload run --wait", "```", "",
          "Windows:", "", "```bat", "cd /d %DRISHTI_HOME%",
          f"copy C:\\landing\\{f0} %DRISHTI_DATA_DIR%\\dataload\\inbox\\",
          f"type nul > %DRISHTI_DATA_DIR%\\dataload\\inbox\\{f0}.ready",
          "timeout /t 30",
          f"{WINDOWS_PY} dataload run --wait", "```", ""]
    L.append("The data file goes first and its marker last: the marker says the file is complete (an empty marker is enough; "
             f"{ctx.guide('ready')} lists what one may say: `business-date:`, `mode:`, `sha256:`, `rows:` ...). The server also takes a ready "
             "file at its own next cycle (every 10 minutes), so `dataload run` only makes it happen now.")
    L.append("")
    L += ["`dataload run --wait` prints each file's rows and rejects and exits:", "",
          "| Exit | Means |", "|---|---|",
          "| `0` | every file loaded, no row rejected |",
          "| `2` | loaded with rejected rows: the counts and each reason are printed (section 7); check them before using the date |",
          "| `1` | a file failed: it is in `failed/` with the reason in words; fix it, then `dataload retry <file>` |", ""]
    L.append("A loaded file moves to `outbox/<day>/<run>/` with its report (`<file>.loaded.json`), a refused one to `failed/<day>/<run>/` "
             "with `<file>.failed.json`. Rejected rows are refused whole by default (`reject-max-percent` 0): the file then fails and nothing is written.")
    L.append("")

    L += ["### 4b. The Upload screen", ""]
    tname = r0.table.rsplit(".", 1)[-1]
    L.append(f"**Admin → Data loads → Upload** builds the `.ready` from a form, checks the file against this kind's contract and pushes both to the "
             f"inbox ({ctx.guide('upload')}). Administrators, or a token with `loads:write`.")
    L.append("")
    L += ["1. **The file.** Drop it on the page (or pick one already in the inbox).",
          f"2. **Table.** `{tname}` (kind `{k.name}`), filled from the file's name when it can be; the pack, kind and connector it resolves to "
          "show beside it.",
          f"3. **Lake and mode.** Lake `{r0.lake}`; mode **replace** for a full day's file (the page starts on append).",
          "4. **Checks.** A sample of the rows is checked: "
          + (f"the required fields ({', '.join(f'`{x}`' for x in required)}), " if required else "")
          + (f"the key `{key}` on every row, " if key else "")
          + "the rows the table already holds for the date. A refusal blocks Push; replacing a date that has rows asks you to tick that you mean it.",
          "5. **Push.** The file goes to the inbox, its `.ready` last; the next cycle (or Load now) loads it as in 4a.", ""]
    L.append("The same from the command line (the same checks, the same endpoints):")
    L.append("")
    L += ["```bash", 'cd "$DRISHTI_HOME"',
          f"{LINUX_PY} dataload ready --file /landing/{f0} --table {tname} --mode replace --check",
          f"{LINUX_PY} dataload ready --file /landing/{f0} --table {tname} --mode replace --push", "```", "",
          "```bat", "cd /d %DRISHTI_HOME%",
          f"{WINDOWS_PY} dataload ready --file C:\\landing\\{f0} --table {tname} --mode replace --check",
          f"{WINDOWS_PY} dataload ready --file C:\\landing\\{f0} --table {tname} --mode replace --push", "```", ""]
    L.append("Exit `0` checked (and pushed), `1` a check refused it (the reason and its fix are printed). Add `--yes-replace` when the date already "
             "holds rows that this file is meant to replace.")
    L.append("")

    L += ["### 4c. A script straight into the lake", ""]
    L.append(f"No server needed: `lake build` writes the table itself, one commit per business date ({ctx.guide('build')}). It needs Java 21 and "
             "the server jar in `lib` (`drishti.py build jar`).")
    L.append("")
    args = f"--lake {r0.lake} --pack {pack_dir} --kind {k.name} --connector {r0.connector}" + (f" --key {key}" if key else "")
    wargs = f"--lake {r0.lake} --pack {_win(pack_dir)} --kind {k.name} --connector {r0.connector}" + (f" --key {key}" if key else "")
    L += ["```bash", 'cd "$DRISHTI_HOME"',
          f"{LINUX_PY} lake build --from /landing/{f0} --as-of {DATE} \\", f"    {args}", "```", "",
          "```bat", "cd /d %DRISHTI_HOME%",
          f"{WINDOWS_PY} lake build --from C:\\landing\\{f0} --as-of {DATE} ^", f"    {wargs}", "```", ""]
    L.append(f"The lake file (`{r0.lake}.yaml`, in the site's `config/lakes/` or in a module's `lakes/` folder) decides the table's place, layout and mode (replace as shipped: a re-run replaces "
             "the date, never doubles it; " + ctx.guide("modes") + "). `--plan` says what it would do and writes nothing; `--signal "
             "$DRISHTI_SERVER` tells a running server at once. Exit **0** loaded, **2** loaded with rejected rows (each reason printed), "
             "**1** failed (nothing committed), **3** another load holds the lake's lock (wait and repeat).")
    L.append("")
    if multi:
        L.append("For another source change the file and `--connector` (the table above); the key is the source's own (`--key`).")
        L.append("")
    for feed, page in k.feeds:
        where = f" ([its page]({ctx.rel(page)}))" if page else ""
        L.append(f"**A public feed also loads it:** `{LINUX_PY} feed run {feed}` pulls the public copy every day{where}. Your own file, as above, "
                 "is the way for data the feed does not hold.")
        L.append("")

    # 5 ---------------------------------------------------------------------------------------------------------------
    L += ["## 5. Check it on the screens", ""]
    L += ["```bash", f"{LINUX_PY} lake status --lake {r0.lake}", f"{LINUX_PY} dataload status", "```", "",
          "```bat", f"{WINDOWS_PY} lake status --lake {r0.lake}", f"{WINDOWS_PY} dataload status", "```", ""]
    L.append(f"`lake status` lists table `{_table_path(r0.table)}` with its rows, dates and latest date: the rows of the date are the file's "
             "lines less any rejects. `dataload status` shows the last cycles, what waits and what failed, with the reasons.")
    L.append("")
    L += ["| Where | What you see |", "|---|---|", "| Admin → Data loads → Inbox | the file under *Last cycles*, its rows and rejects; a failure with its reason and **Retry** |"]
    if mn and eid:
        L.append(f"| `{mn} {eid}` (the command line at the top of every page) | the record's page for the loaded date |")
    for sc in h.get("screens") or []:
        L.append(f"| {sc['where']} | {sc.get('see', '')} |")
    L.append("")

    # 6 ---------------------------------------------------------------------------------------------------------------
    L += ["## 6. The daily routine", ""]
    pat = r0.match.replace("<date>", "$d")
    L.append("Schedule the hand-over **after your extract lands**; the server's own cycle loads the file within its interval. Cron starts with an "
             "empty environment: name the variables in the crontab (`%` is written `\\%` there).")
    L.append("")
    L += ["```text", "DRISHTI_DATA_DIR=/srv/drishti-data",
          f"30 19 * * 1-5 d=$(date +\\%F) && cp /landing/{pat.replace('$d', '$d')} \"$DRISHTI_DATA_DIR/dataload/inbox/\" && touch \"$DRISHTI_DATA_DIR/dataload/inbox/{pat}.ready\"",
          "```", ""]
    wpat = r0.match.replace("<date>", "$d")
    L.append("Windows: save the hand-over as a script and register it with Task Scheduler (its *Last Run Result* is the script's exit code):")
    L.append("")
    L += ["```powershell", f"# %DRISHTI_HOME%\\jobs\\load-{k.name}.ps1", "$d = Get-Date -Format yyyy-MM-dd",
          f'Copy-Item "C:\\landing\\{wpat}" "$env:DRISHTI_DATA_DIR\\dataload\\inbox\\" -ErrorAction Stop',
          f'New-Item -ItemType File -Force "$env:DRISHTI_DATA_DIR\\dataload\\inbox\\{wpat}.ready" | Out-Null', "```", "",
          "```bat",
          f'schtasks /Create /F /TN "Drishti load {k.name}" /SC WEEKLY /D MON,TUE,WED,THU,FRI /ST 19:30 /TR "powershell -NoProfile -ExecutionPolicy Bypass -File %DRISHTI_HOME%\\jobs\\load-{k.name}.ps1"',
          "```", ""]
    L += ["- **Late file:** drop it when it comes, with its date in the name; other dates are untouched.",
          "- **Replace a day:** send the day's corrected, *full* file under the same name: in replace mode the date is replaced whole.",
          "- **Run it again** after a failure: the same hand-over; a file already loaded (same SHA-256) is not loaded twice.",
          f"- **Undo one load:** `{LINUX_PY} dataload undo <load-id>` shows what goes, `--yes` does it ({ctx.guide('undo')}).",
          f"- **Take a date out:** `{LINUX_PY} lake delete --lake {r0.lake} --table {_table_path(r0.table)} --date {DATE} --dry-run`, then without `--dry-run`."]
    if h.get("daily"):
        L += ["", str(h["daily"]).strip()]
    L.append("")

    # 7 ---------------------------------------------------------------------------------------------------------------
    L += ["## 7. Errors in words", ""]
    L += ["| You see | It means | Do this |", "|---|---|---|",
          "| a file waits, *no marker* | no `.ready` beside it | add `<file>.ready` after the file is complete |",
          "| a file waits, *not yet stable* | it changed less than 30 s ago | wait, then `dataload run` again |",
          "| `failed/`: *no rule matches this name* | the name names no table | " + (f"use `{r0.match}`" if r0.rule else f"name it `{k.name}.<date>.jsonl.gz`") + f" ({ctx.guide('routing')}) |",
          "| `failed/`: *... is neither a date ... nor an extension* | a word sits between the table and the date | " + f"use `{f0}` |",
          "| `failed/`: a kind of this name is in two packs | the name alone cannot route it | write `pack:` and `kind:` in the `.ready` |",
          "| `failed/`: *its .ready file says N rows, the file holds M* | the file was cut short, or `rows:` is wrong | resend it, then `dataload retry <file>` |",
          f"| *loaded into ..., but no connector reads it: the connector of {k.name} reads {r0.lake}* | the file named another lake, or the kind has several connectors | remove `lake:` from the `.ready` file and the rule (a kind with one connector loads into its lake by itself), or write `lake: {r0.lake}` |",
          f"| *lake {r0.lake} has no table for ...* | the lake file has no entry for the table | add it to `{r0.lake}.yaml` (the site's `config/lakes/` or the module's `lakes/` folder) |",
          "| rejected: *not JSON (...)* or *not a JSON object* | a line is not one JSON object | write one object per line |"]
    if key:
        L.append(f"| rejected: *no id (field '{key}' is missing or empty)* | a line has no key | fill `{key}` on every line |")
        L.append(f"| rejected: *the id field '{key}' is not a single value* | the key holds a list or an object | write one value |")
    L.append("| rejected: *no business date ...* | neither the name, the `.ready` nor the rows give a date | put the date in the name |")
    if required:
        L.append(f"| Upload refuses: required fields missing | a line lacks {', '.join(f'`{x}`' for x in required)} | fill them (the contract says what each holds) |")
    for e in h.get("errors") or []:
        L.append(f"| {e['see']} | {e.get('means', '')} | {e.get('do', '')} |")
    L.append("")
    L.append(f"More: {ctx.guide('check')}.")
    L += ["", prev_next(k, sibs or [k]), ""]
    return "\n".join(L)


def mapping_section(repo: Path, ctx: Ctx, k: Kind) -> list[str]:
    """Each source's field map: a row per contract field some source names otherwise, a column per source (``=`` the same name)."""
    out = ["**Each source's fields.** A source may send its own field names: its pack's field map turns them into the contract's when the rows "
           "are read, so the file is stored as the source wrote it.", ""]
    srcs = [r for r in k.routes if r.mapping is not None]
    fields: list[str] = []
    for r in srcs:
        for f in (r.mapping.get("map") or {}):
            if f not in fields:
                fields.append(f)
    out.append("| Contract field | " + " | ".join(f"{r.name} ([map]({ctx.rel(r.mapping_path)}))" if r.mapping_path else r.name for r in srcs) + " |")
    out.append("|---|" + "---|" * len(srcs))
    for f in fields:
        cells = []
        for r in srcs:
            v = (r.mapping.get("map") or {}).get(f)
            if v is None:
                cells.append("=")
            elif isinstance(v, str):
                cells.append(f"`{v}`")
            elif isinstance(v, dict):
                src = v.get("from") or (v.get("first-of") or [""])[0]
                cells.append(f"`{src}`*" if src else "*")
            else:
                cells.append("")
        out.append(f"| `{f}` | " + " | ".join(cells) + " |")
    out += ["", "`=` the source writes the contract's own field; a name is the source's own field (a dotted path into its document); `*` the value "
            "is translated too (codes, a scale or a date form: the map file says how).", ""]
    return out


def pack_page_name(pack: Pack) -> str:
    return f"pack-{pack.name}.md"


def pack_title(pack: Pack) -> str:
    return str(pack.manifest.get("title") or pack.name)


def pack_about(pack: Pack) -> str:
    """What the pack is for: its README's front matter summary, else its manifest's description."""
    fm, _ = readme(pack)
    return " ".join(str(fm.get("summary") or pack.manifest.get("description") or "").split())


def pack_module(pack: Pack) -> str:
    fm, _ = readme(pack)
    return str(fm.get("module") or pack.module_dir.name)


def one_line(c: dict) -> str:
    """The first sentence of a contract's description (at most 170 characters), written for a table cell."""
    t = " ".join(str(c.get("description") or c.get("title") or "").split())
    m = re.match(r"(.+?\.)(\s|$)", t)
    t = m.group(1) if m else t
    if len(t) > 170:
        t = t[:167].rsplit(" ", 1)[0] + "..."
    return t.replace("|", "\\|")


def crumbs(k: Kind) -> str:
    """Index > pack > kind: where this page sits (the pack page and the index are in the same folder)."""
    return f"[Index](README.md) \u203a [{pack_title(k.pack)}]({pack_page_name(k.pack)}) \u203a {k.contract.get('title') or k.name}"


def prev_next(k: Kind, sibs: list[Kind]) -> str:
    i = next((n for n, x in enumerate(sibs) if x.name == k.name), 0)
    link = lambda x: f"[{x.contract.get('title') or x.name}]({x.name}.md)"
    parts = [f"Previous: {link(sibs[i - 1])}" if i > 0 else "Previous: none (first kind of the pack)",
             f"Next: {link(sibs[i + 1])}" if i + 1 < len(sibs) else "Next: none (last kind of the pack)"]
    return " \u00b7 ".join(parts) + f" \u00b7 [All kinds of the pack]({pack_page_name(k.pack)})"


#: the Bring your data indexes of every repository (read as path text: a link never leaves its package)
OTHER_INDEXES = [("drishti", "docs/bring-your-data/README.md", "the framework"),
                 ("drishti-banking", "modules/banking/docs/bring-your-data/README.md", "Banking, module banking"),
                 ("drishti-banking", "modules/trading_systems/docs/bring-your-data/README.md", "Banking, module trading_systems"),
                 ("drishti-genomics", "docs/bring-your-data/README.md", "Genomics"),
                 ("drishti-modules", "docs/bring-your-data/README.md", "the sample modules")]


def by_pack(ks: list[Kind]) -> list[tuple[str, list[tuple[Pack, list[Kind]]]]]:
    """The kinds of one guide folder as module -> pack -> kinds, each in order."""
    mods: dict[str, dict[str, tuple[Pack, list[Kind]]]] = {}
    for k in ks:
        mods.setdefault(pack_module(k.pack), {}).setdefault(k.pack.name, (k.pack, []))[1].append(k)
    return [(m, [mods[m][p] for p in sorted(mods[m])]) for m in sorted(mods)]


def render_pack(repo: Path, docs: Path, pack: Pack, ks: list[Kind]) -> str:
    out = docs / FOLDER / pack_page_name(pack)
    srcs = sorted({k.contract_path.relative_to(repo).as_posix() for k in ks} | {readme(pack)[1].relative_to(repo).as_posix()})
    L = [_license() + f"<!-- Generated by {GENERATOR} from {', '.join(srcs)}: edit those, not this file. -->", ""]
    L += [f"# Bring your data: the {pack_title(pack)} pack (`{pack.name}`)", "", f"[Index](README.md) \u203a {pack_title(pack)}", ""]
    L += [pack_about(pack) or f"The `{pack.name}` pack.", "", f"Module `{pack_module(pack)}` \u00b7 pack `{pack.name}` \u00b7 {len(ks)} kind{'s' if len(ks) != 1 else ''} you can load from your own files.", ""]
    L += ["## The kinds", "", "| Kind | Command | What it is | Page |", "|---|---|---|---|"]
    for k in ks:
        mn = k.contract.get("mnemonic")
        L.append(f"| `{k.name}` | {('`' + str(mn) + '`') if mn else ''} | {one_line(k.contract)} | [{k.contract.get('title') or k.name}]({k.name}.md) |")
    f = ks[0].name
    L += ["", "## How a file gets in", "",
          f"Every kind of the pack loads the same three ways, the server's way first; each kind's page has the exact file name, commands (Linux and Windows) and checks.", "",
          f"1. **The server's data inbox.** Drop the file, then its `.ready` marker, and the next cycle loads it (for example [{f}: the server's data inbox]({f}.md#4a-the-servers-data-inbox)).",
          f"2. **The Upload screen.** Admin \u2192 Data loads \u2192 Upload builds the `.ready` and checks the file against the kind's contract ([{f}: the Upload screen]({f}.md#4b-the-upload-screen)).",
          f"3. **A script straight into the lake.** `lake build`, no server needed ([{f}: a script straight into the lake]({f}.md#4c-a-script-straight-into-the-lake)).", ""]
    return "\n".join(L)


def render_index(repo: Path, docs: Path, ks: list[Kind]) -> str:
    out = docs / FOLDER / "README.md"
    ctx = Ctx(repo, out)
    L = [_license() + f"<!-- Generated by {GENERATOR} from the data contracts, the packs and the hand files of this folder: edit those, not this file. -->", ""]
    L += ["# Bring your data: one page per kind", ""]
    L.append("One page for each kind you can load from your own files, found by module, then pack, then kind. Each pack has a landing page (what the pack "
             "is for, its kinds in a line each, the three ways to load). Every kind page has the same seven parts: what the data is, the JSONL shape "
             "(generated from the kind's data contract, which stays the one home of every field), a sample, the three ways to load it (the server's "
             "data inbox and its `.ready` marker first, the Upload screen, a script straight into the lake; Linux and Windows, exit codes, rejected-row "
             "reasons), how to check it on the screens, the daily routine and the errors in words.")
    L.append("")
    L.append(f"The pages are generated by `{GENERATOR}`; a page's hand-written part (what the data is for, a worked example, the screens to check) "
             f"is the file `<kind>.yaml` beside it. " + (f"How to add one: [the developer guide]({ctx.rel(ROOT / 'docs' / 'guides' / 'DEVELOPER_GUIDE.md')}"
             f"#{github_slug(_dev_heading())})." if ctx.framework else "How to add one: the framework's developer guide, \"A Bring your data guide for a new kind\"."))
    L.append("")
    tree = by_pack(ks)
    L += ["## Contents", ""]
    for m, ps in tree:
        L.append(f"- Module `{m}`: " + ", ".join(f"[{pack_title(p)}]({pack_page_name(p)}) ({len(pk)})" for p, pk in ps))
    L.append("")
    for m, ps in tree:
        L += [f"## Module `{m}`", ""]
        for p, pk in ps:
            L += [f"### [{pack_title(p)}]({pack_page_name(p)}) (pack `{p.name}`)", "", pack_about(p), ""]
            L += ["| Kind | Command | What it is | Page |", "|---|---|---|---|"]
            for k in pk:
                mn = k.contract.get("mnemonic")
                L.append(f"| `{k.name}` | {('`' + str(mn) + '`') if mn else ''} | {one_line(k.contract)} | [{k.contract.get('title') or k.name}]({k.name}.md) |")
            L.append("")
    here = (repo.name, docs.relative_to(repo).as_posix() + "/" + FOLDER + "/README.md")
    others = [o for o in OTHER_INDEXES if (o[0], o[1]) != here]
    if others:
        L += ["## The other indexes", "", "Written as paths, as a page never links out of its own package:", ""]
        L += [f"- {o[2]}: `{o[0]}/{o[1]}`" for o in others]
        L.append("")
    return "\n".join(L)


def _dev_heading() -> str:
    return next((h for h in headings(ROOT / "docs" / "guides" / "DEVELOPER_GUIDE.md") if "Bring your data guide for a new kind" in h),
                "A Bring your data guide for a new kind")


# ------------------------------------------------------------------------------------------------ the files

HELP_BEGIN = f"# >>> {FOLDER} (generated by {GENERATOR}; do not edit by hand)"
HELP_END = f"# <<< {FOLDER}"


def help_block(docs: Path, ks: list[Kind]) -> str:
    """A module's Help section of its guides, a group per pack (the module's docs/help.yaml lists every page it shows: a page it does not list is not in Help)."""
    q = lambda t: "'" + str(t).replace("'", "''") + "'"
    rows = [HELP_BEGIN, f"- id: {FOLDER}", "  title: Bring your data", "  pages:",
            "  - title: 'Bring your data: one page per kind'", f"    file: {FOLDER}/README.md"]
    for _, ps in by_pack(ks):
        for p, pk in ps:
            rows += [f"  - title: {q('Bring your data: the ' + pack_title(p) + ' pack')}", f"    file: {FOLDER}/{pack_page_name(p)}", f"    group: {q(pack_title(p))}"]
            for k in pk:
                rows += [f"  - title: {q('Bring your data: ' + str(k.contract.get('title') or k.name))}", f"    file: {FOLDER}/{k.name}.md", f"    group: {q(pack_title(p))}"]
    return "\n".join(rows + [HELP_END])


def console_block(ks: list[Kind]) -> str:
    """The console Help's entry of the framework's guides: the index, with the pack pages and their kinds as its subpages, in order."""
    j = lambda t: json.dumps(str(t), ensure_ascii=False)
    kids = []
    for _, ps in by_pack(ks):
        for p, pk in ps:
            kids.append(f"{{ slug: byd-{p.name}, doc: {FOLDER}/{pack_page_name(p)}, title: {j('Bring your data: the ' + pack_title(p) + ' pack')}, icon: upload, summary: {j(pack_about(p))} }}")
            kids += [f"{{ slug: byd-{p.name}-{k.name}, doc: {FOLDER}/{k.name}.md, title: {j(pack_title(p) + ': ' + str(k.contract.get('title') or k.name))}, icon: upload, summary: {j(one_line(k.contract))} }}" for k in pk]
    pad = " " * 10
    return "\n".join([pad + CONSOLE_BEGIN,
                      pad + f"- {{ slug: {FOLDER}, domain: core, doc: {FOLDER}/README.md, title: \"Bring your data: one page per kind\", icon: upload, summary: \"One generated page per kind you load from your own files, found by pack: what the data is, the JSONL shape from its contract, a sample, the data inbox and .ready, the Upload screen and lake build (Linux and Windows, exit codes, rejected-row reasons), checks, the daily routine and errors in words.\", children: [",
                      *[pad + "    " + x + "," for x in kids], pad + "  ] }", pad + CONSOLE_END])


CONSOLE_BEGIN = f"# >>> {FOLDER} (generated by {GENERATOR}; do not edit by hand)"
CONSOLE_END = f"# <<< {FOLDER}"


def with_console(text: str, block: str) -> str:
    """The console's Help file with its generated entry: the marked block replaced, else the hand line of the index page turned into it."""
    if CONSOLE_BEGIN in text:
        head, rest = text.split(CONSOLE_BEGIN, 1)
        return head.rstrip(" ") + block + rest.split(CONSOLE_END, 1)[1]
    lines = text.split("\n")
    i = next((n for n, ln in enumerate(lines) if f"doc: {FOLDER}/README.md" in ln and "slug:" in ln), None)
    if i is None:
        raise SystemExit(f"the console's Help has no entry with doc: {FOLDER}/README.md")
    return "\n".join(lines[:i] + block.split("\n") + lines[i + 1:])


def with_help(text: str, block: str) -> str:
    """The Help file with its generated section: the marked block replaced, else added as the last entry of ``sections:`` (before the next
    top-level key and the comment lines that introduce it)."""
    if HELP_BEGIN in text:
        head, rest = text.split(HELP_BEGIN, 1)
        return head + block + rest.split(HELP_END, 1)[1]
    lines = text.split("\n")
    start = next((i for i, ln in enumerate(lines) if re.match(r"^sections:\s*$", ln)), None)
    if start is None:
        raise SystemExit("a module Help file without sections: (docs/help.yaml): add the list, then run again")
    end = next((i for i in range(start + 1, len(lines)) if re.match(r"^[A-Za-z_]", lines[i])), len(lines))
    while end > start + 1 and (not lines[end - 1].strip() or lines[end - 1].startswith("#")):
        end -= 1
    return "\n".join(lines[:end] + block.split("\n") + lines[end:])


_LINK = re.compile(r"\[([^\]]+)\]\(([^)\s#]+)((?:#[^)\s]*)?)\)")


def package_root(repo: Path, out: Path) -> Path:
    """The package a generated file belongs to: its module folder (modules/<m>), else the repository."""
    rel = out.relative_to(repo).parts
    return repo / "modules" / rel[1] if len(rel) > 2 and rel[0] == "modules" else repo


def leaving(text: str, out: Path, root: Path) -> list[str]:
    """The relative link targets of a generated file that resolve outside its package."""
    return [m.group(2) for m in _LINK.finditer(text)
            if "://" not in m.group(2) and not m.group(2).startswith(("mailto:", "/"))
            and not (out.parent / m.group(2)).resolve().is_relative_to(root.resolve())]


def contain(text: str, repo: Path, out: Path) -> str:
    """A guide never links outside its module package: such a link stays as its text with the repository-relative path in code."""
    root = package_root(repo, out)
    gone = set(leaving(text, out, root))
    return _LINK.sub(lambda m: f"{m.group(1)} (`{os.path.relpath((out.parent / m.group(2)).resolve(), repo.resolve()).replace(os.sep, '/')}`)"
                     if m.group(2) in gone else m.group(0), text)


def wanted(repo: Path) -> tuple[dict[Path, str], list[Kind]]:
    """Every generated file and its text (the guides, each folder's index, a module's Help section), and the kinds still pending."""
    done, pending = kinds(repo)
    out: dict[Path, str] = {}
    by_docs: dict[Path, list[Kind]] = {}
    for k in done:
        by_docs.setdefault(k.docs, []).append(k)
    for docs, ks in by_docs.items():
        clash = sorted({k.name for k in ks if k.name.startswith("pack-") or k.name == "README"})
        if clash:
            raise SystemExit(f"a kind named like a landing page or the index: {clash}")
        for p in sorted({k.pack.name: k.pack for k in ks}.values(), key=lambda x: x.name):
            pk = [k for k in ks if k.pack is p or k.pack.name == p.name]
            out[docs / FOLDER / pack_page_name(p)] = render_pack(repo, docs, p, pk)
            for k in pk:
                out[k.out] = render(repo, k, pk)
        out[docs / FOLDER / "README.md"] = render_index(repo, docs, ks)
        hf = docs / "help.yaml"
        if hf.is_file():
            out[hf] = with_help(hf.read_text(encoding="utf-8"), help_block(docs, ks))
    ch = repo / "drishti-console" / "config" / "help.yaml"
    if (repo / "docs" / FOLDER).is_dir() and ch.is_file():
        out[ch] = with_console(ch.read_text(encoding="utf-8"), console_block(by_docs[repo / "docs"]))
    return {f: (t if f.suffix == ".yaml" else contain(t, repo, f)) for f, t in out.items()}, pending


def unreachable(repo: Path) -> list[str]:
    """The navigation guard, read from the files on disk: every pack page is linked from its folder's index, every kind page from its pack's page."""
    done, _ = kinds(repo)
    bad, seen = [], {}
    for k in done:
        seen.setdefault(k.docs, {}).setdefault(k.pack.name, (k.pack, []))[1].append(k)
    for docs, packs_ in seen.items():
        def targets(f: Path) -> set[str]:
            return {m.group(2) for m in _LINK.finditer(f.read_text(encoding="utf-8"))} if f.is_file() else set()
        index = targets(docs / FOLDER / "README.md")
        for name, (p, pk) in packs_.items():
            page = docs / FOLDER / pack_page_name(p)
            if pack_page_name(p) not in index:
                bad.append(f"{page.relative_to(repo)}: not linked from the index")
            linked = targets(page)
            bad += [f"{k.out.relative_to(repo)}: not linked from {page.relative_to(repo).name}" for k in pk if f"{k.name}.md" not in linked]
            for k in pk:
                t = targets(k.out)
                if "README.md" not in t or pack_page_name(p) not in t:
                    bad.append(f"{k.out.relative_to(repo)}: no breadcrumb to the index and the pack page")
    return bad


def folders(repo: Path) -> list[Path]:
    return sorted({*repo.glob(f"docs/{FOLDER}"), *repo.glob(f"modules/*/docs/{FOLDER}")})


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    ap.add_argument("--repo", type=Path, default=ROOT, help="the repository whose kinds get their guides (default: this framework)")
    ap.add_argument("--check", action="store_true", help="write nothing; fail when a guide is missing, stale or left over")
    ap.add_argument("--list", action="store_true", help="every loadable kind, its guide and hand file, and the pending ones")
    a = ap.parse_args(argv)
    repo = a.repo.resolve()
    want, pending = wanted(repo)
    if a.list:
        for p, _ in sorted(want.items()):
            print(p.relative_to(repo))
        for k in pending:
            print(f"pending (no {k.docs.relative_to(repo)}/{FOLDER}/ yet): {k.pack.name}/{k.name}")
        return 0
    extra = [f for d in folders(repo) for f in d.glob("*.md") if f not in want]
    console_help = repo / "drishti-console" / "config" / "help.yaml"
    if (repo / "docs" / FOLDER).is_dir() and console_help.is_file() and f"doc: {FOLDER}/README.md" not in console_help.read_text(encoding="utf-8"):
        print(f"the console's Help (drishti-console/config/help.yaml) lists no page with doc: {FOLDER}/README.md: add it under Data loads")
        return 1
    orphans = [f for d in folders(repo) for f in d.glob("*.yaml") if f.with_suffix(".md") not in want]
    if orphans:
        print("hand files for no loadable kind: " + ", ".join(str(f.relative_to(repo)) for f in orphans))
        return 1
    note = f"; {len(pending)} loadable kinds pending in folders not opted in ({', '.join(sorted({str(k.docs.relative_to(repo)) for k in pending}))})" if pending else ""
    if a.check:
        bad = [f"{f.relative_to(repo)}: {t}" for d in folders(repo) for f in sorted(d.glob("*.md"))
               for t in leaving(f.read_text(encoding="utf-8"), f, package_root(repo, f))]
        if bad:
            print("a guide links outside its module package:\n  " + "\n  ".join(bad))
            return 1
        nav = unreachable(repo)
        if nav:
            print("Bring your data navigation broken:\n  " + "\n  ".join(nav))
            return 1
        stale = [str(f.relative_to(repo)) for f, t in want.items() if not f.is_file() or f.read_text(encoding="utf-8") != t]
        stale += [str(f.relative_to(repo)) + " (no loadable kind)" for f in extra]
        if stale:
            print(f"Bring your data guides out of date; run python3 {GENERATOR}" + (f" --repo {repo}" if repo != ROOT.resolve() else "") + ":\n  " + "\n  ".join(stale))
            return 1
        print(f"{len(want)} Bring your data files current{note}")
        return 0
    for f, t in want.items():
        f.parent.mkdir(parents=True, exist_ok=True)
        if not f.is_file() or f.read_text(encoding="utf-8") != t:
            f.write_text(t, encoding="utf-8")
    for f in extra:
        f.unlink()
    print(f"wrote {len(want)} Bring your data files{note}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
