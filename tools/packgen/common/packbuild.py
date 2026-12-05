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

"""Builds a generated domain pack from its kinds and its documents: pack.yaml (kinds, mnemonics, identifier patterns,
link fields, data-domain connectors and routes, example commands), one Markdown Sutra per kind, the samples and
catalogue, the README, and optionally the Delta Lake. The banking packs have their own
generators; later packs (liquidity, climate, …) describe themselves with a PackSpec and call build().

Checks before writing: every id field matches its document, every link resolves (to this pack's documents or the
packs it requires), every path a Sutra's header reads is present.
"""
from __future__ import annotations

import os
import re
import sys
from dataclasses import dataclass, field
from pathlib import Path

import yaml

ROOT = Path(__file__).resolve().parents[3]
PACKS = Path(os.environ["DRISHTI_PACKS_OUT"]) if os.environ.get("DRISHTI_PACKS_OUT") else ROOT / "config" / "packs"   # tools/realdata --out / --no-imf write elsewhere
EXAMPLES = ROOT / "examples" / "packs"              # the retired example packs (PackSpec.retired): not shipped, loadable with DRISHTI_PACKS_EXTRA_DIRS
sys.path.insert(0, str(ROOT / "tools" / "packgen" / "banking"))
sys.path.insert(0, str(ROOT / "tools"))
sys.path.insert(0, str(Path(__file__).resolve().parent))
import sutradoc as SD  # noqa: E402  (the structured doc fields of a Sutra)
sys.path.insert(0, str(ROOT / "tools" / "testdata"))
import publicsnap as SNAP  # noqa: E402  (the standard data pattern: data/testdata/<pack>/<kind>/)
import packlake  # noqa: E402  (tools/packlake.py: the templates' tables as the pack's lake: entries, docs/guides/DATA_LAKE_GUIDE.md)


def _lake_form(m: dict) -> dict:
    return packlake.lake_form(m)


import make_sutras as MS  # noqa: E402  (the Rachana writer the banking packs use)
import packdata as PD  # noqa: E402  (where a pack's samples and test cases are written: the module's testdata/<pack>/, R6)
import packsamples as SAMPLES  # noqa: E402  (samples/<kind>.jsonl, one document a line)
import packform as PF  # noqa: E402  (the form: section: query by form, FORM <pack>)
from risk_model import Kind  # noqa: E402

DOC_HEADER = "\n".join((ROOT / "docs" / "guides" / "RACHANA_REFERENCE.md").read_text(encoding="utf-8").splitlines()[:15])
YAML_HEADER = "\n".join("#" + (" " + x if x.strip() else "") for x in DOC_HEADER.splitlines()[1:14])
PATH = re.compile(r"\$\.([A-Za-z_][A-Za-z0-9_]*)")


@dataclass
class PackSpec:
    name: str
    title: str
    description: str
    requires: list[str]
    domains: dict[str, list[Kind]]                  # data domain -> kinds it holds
    examples: list[tuple[str, str]]
    generator: str                                  # e.g. tools/packgen/liquidity/make.py
    effective_domains: set[str] = field(default_factory=set)
    roles: dict = field(default_factory=dict)
    columns: dict[str, list[str]] = field(default_factory=dict)
    sample: bool = False                            # a demonstration pack (pack.yaml sample: true): see drishti.packs.samples
    domain: str = ""                                # the domain it serves (pack.yaml domain:, docs/architecture/KERNEL_AND_MODULES.md); "" writes none (core)
    domain_note: str = ""                           # a comment written beside pack.yaml's domain: line (whose module's domain it is)
    code: str = ""                                  # typed alone, opens the pack's overview (pack.yaml code:)   # kind -> key fields shown in pick lists (pack.yaml columns:)
    impact: dict | None = None
    # kind -> the fields its Delta table keeps as real columns (the connector's layout): what a BI dataset over the kind reads without
    # opening every document (the world-economics and region-economics models)
    layouts: dict[str, list[str]] = field(default_factory=dict)
    external_ids: dict[str, set[str]] = field(default_factory=dict)   # kind -> ids that live in required packs
    compact_json: bool = False                      # write the sample documents without indentation (large generated packs)
    form_overrides: dict[str, dict[str, dict]] = field(default_factory=dict)   # kind -> field path -> {type:, label:} replacing the name-derived ones
    retired: bool = False                           # an example pack: written under examples/packs, not config/packs
    # kinds whose Sutra is written by hand since Sutra Next phase 1 (built from the Drishti UI kit, config/ui-kit/fragments): never written or removed here
    hand_written: set[str] = field(default_factory=set)
    # write the generated Sutras in the Sutra Next form: panels as Drishti UI kit fragment uses where one draws them exactly, and a
    # generated doc: docstring (tools/packgen/banking/kit_sutras.py; proved by the pack's PackSutraNextEquivalence test)
    fragments: bool = False
    # link fields that link from this pack's own kinds only (pack.yaml graph.fields.<F>.scope: pack): a generic name another pack's
    # documents also carry (world-economy's JURISDICTION, a JUR- id; gleif's is US-DE, core's DE) stays plain data there
    scoped_fields: set[str] = field(default_factory=set)
    # connector -> {"kinds": [...], "settings": {...}}: kinds computed when asked by a derived connector (plugin derived) instead of
    # stored: no Delta table, no samples and no documents; their ids are the group keys the members name (since 2.9.2,
    # docs/guides/bi/README.md)
    derived: dict[str, dict] = field(default_factory=dict)

    @property
    def computed_kinds(self) -> set[str]:
        return {k for c in self.derived.values() for k in c["kinds"]}

    @property
    def kinds(self) -> list[Kind]:
        return [k for ks in self.domains.values() for k in ks]


def pack_dir(spec: PackSpec) -> Path:
    """Where the pack is written: where the product keeps it (the packs folder of the module that owns it, found by the one pack
    resolver), else modules/<module>/packs/<name> (core when it names none), or examples/packs/<name> for a retired example pack. With
    DRISHTI_PACKS_OUT set, <out>/<domain>/<name>."""
    if spec.retired and not os.environ.get("DRISHTI_PACKS_OUT"):
        return EXAMPLES / spec.name
    if not os.environ.get("DRISHTI_PACKS_OUT"):
        if str(ROOT / "tools") not in sys.path:
            sys.path.insert(0, str(ROOT / "tools"))
        from resolved import pack_dirs
        home = pack_dirs(PACKS).get(spec.name)
        if home is not None:
            return home
    return PACKS / (spec.domain or "core") / spec.name


def _generated(spec: PackSpec, what: str) -> str:
    return f"Generated by {spec.generator}. Edit the generator, not this {what}."


def manifest(spec: PackSpec, known_fields: dict[str, tuple[str, str]]) -> dict:
    kinds = spec.kinds
    fields = {}
    for k in kinds:
        for f, (target, label) in k.links.items():
            if f not in known_fields:
                fields[f] = {"kind": target, "label": label, **({"scope": "pack"} if f in spec.scoped_fields else {})}
            elif known_fields[f][0] != target:   # the field already means another kind: its links would go astray
                raise SystemExit(f"{spec.name}: link field '{f}' of {k.kind} points at {target}, but the banking packs map it to "
                                 f"{known_fields[f][0]}; use another field name")
    m = {"pack": spec.name, **({"domain": spec.domain} if spec.domain else {}), **({"sample": True} if spec.sample else {}), "version": "1.0.0", **({"code": spec.code} if spec.code else {}), "title": spec.title, "description": spec.description, "extends": spec.requires,
         "kinds": [k.kind for k in kinds], "sutras": "sutras",
         "mnemonics": {k.mnemonic: {"kind": k.kind, "label": k.label} for k in kinds},
         "graph": {"id-patterns": [{"pattern": "^" + k.prefix, "kind": k.kind} for k in kinds], "fields": dict(sorted(fields.items()))},
         "connectors": {}, "routes": {},
         "console": {"examples": [list(e) for e in spec.examples], **({"help": "config/help.yaml"} if spec.retired else {})}}
    badges = {k.kind: k.badge for k in kinds if k.badge}
    if badges:
        m["graph"]["badges"] = badges
    if spec.impact:
        m["graph"]["impact"] = spec.impact
    for d, ks in spec.domains.items():
        ks = [k for k in ks if k.kind not in spec.computed_kinds]
        settings = {"root": packlake.DEMO_ROOT, "domain": d}
        if d in spec.effective_domains:
            settings.update({f"mode.{k.kind}": "effective" for k in ks})
        laid = {k.kind: {"columns": list(spec.layouts[k.kind])} for k in ks if spec.layouts.get(k.kind)}
        if laid:
            settings["layout"] = laid
        m["connectors"][f"{d}-store"] = {"plugin": "delta", "enabled": "${DRISHTI_LAKE_ENABLED:true}", "kinds": [k.kind for k in ks],
                                         "settings": settings}
        m["routes"].update({k.kind: f"{d}-store" for k in ks})
    for name, c in spec.derived.items():
        m["connectors"][name] = {"plugin": "derived", "enabled": "${DRISHTI_LAKE_ENABLED:true}", "kinds": list(c["kinds"]), "settings": c["settings"]}
        m["routes"].update({k: name for k in c["kinds"]})
    if spec.columns:
        m["columns"] = spec.columns
    form = {k.kind: PF.form_from_columns(spec.columns[k.kind], k.id_field) for k in kinds if spec.columns.get(k.kind) and k.kind not in spec.computed_kinds}
    for kind, over in spec.form_overrides.items():
        for f in form.get(kind, []):
            f.update(over.get(f["path"], {}))
    if form:                                             # FORM <pack>: the key fields are the form's fields; the id comes first
        m["form"] = form
    if spec.roles:
        m["roles"] = spec.roles
    return m


def sutra(spec: PackSpec, k: Kind, sample: str | None = None) -> str:
    """A kind's Sutra; in the Sutra Next form (kit fragment uses, a generated doc: opening `sample`) when the pack asks for it."""
    return MS.kind_doc(k, spec.fragments, sample).replace(MS.GENERATED, "# " + _generated(spec, "file"))


def written(spec: PackSpec, k: Kind, sample: str | None, path: Path) -> str:
    """A kind's Sutra as written to `path`: with the structured doc fields (tools/packgen/common/sutradoc.py) when it has a doc:."""
    return SD.enrich(sutra(spec, k, sample), path)


def check(spec: PackSpec, docs: dict) -> list[str]:
    problems = []
    for k in spec.kinds:
        need = set(PATH.findall(" ".join(s[1] for s in k.strip))) | {m for p in k.panels if p.rows for m in PATH.findall(p.rows)}
        for id_, d in docs.get(k.kind, {}).items():
            if d.get(k.id_field) != id_:
                problems.append(f"{k.kind}/{id_}: id field {k.id_field} is {d.get(k.id_field)!r}")
            missing = sorted(f for f in need if f not in d)
            if missing:
                problems.append(f"{k.kind}/{id_}: missing {missing}")
            for f, (target, _) in k.links.items():
                v = d.get(f)
                vals = [v] if isinstance(v, str) else [x for x in v if isinstance(x, str)] if isinstance(v, list) else []
                for x in vals:
                    if target in spec.computed_kinds:
                        continue                                 # a computed kind's page exists as soon as a member names its key
                    if x not in docs.get(target, {}) and x not in spec.external_ids.get(target, set()):
                        problems.append(f"{k.kind}/{id_}: {f} -> {target}/{x} does not exist")
    return problems


def _snapshot_of(spec: PackSpec) -> bool:
    return spec.name in SNAP.PACKS


def _testdata_of(spec: PackSpec) -> Path:
    """Where the pack's snapshot is: data/testdata for the committed pack, beside a widened build's pack folder otherwise."""
    base = pack_dir(spec)
    return SNAP.TESTDATA if not os.environ.get("DRISHTI_PACKS_OUT") else SNAP.default_testdata(base, ROOT / "none")


def files(spec: PackSpec, docs: dict, known_fields: dict) -> dict[Path, str]:
    base = pack_dir(spec)
    out: dict[Path, str] = {}
    declared = _lake_form(manifest(spec, known_fields))
    named = PD.manifest_lines(base, samples_too=not spec.retired, cases_too=PD.cases(base).is_dir())          # a pack in a module names where its samples are (R6)
    if named:                                                  # right after the description, as the committed packs have them
        declared = {k2: v2 for k, v in declared.items() for k2, v2 in ([(k, v), *named.items()] if k == "description" else [(k, v)])}
    out[base / "pack.yaml"] = (f"{YAML_HEADER}\n\n# {_generated(spec, 'file')}\n# {spec.title} pack for Drishti.\n"
                               + yaml.safe_dump(declared, sort_keys=False, allow_unicode=True, width=140))
    if spec.domain and spec.domain_note:
        out[base / "pack.yaml"] = out[base / "pack.yaml"].replace(f"\ndomain: {spec.domain}\n", f"\ndomain: {spec.domain}   # {spec.domain_note}\n", 1)
    snap = _snapshot_of(spec)            # a pack whose data is a committed snapshot (data/testdata/<pack>/): samples/ keep a few reference documents
    shown = SNAP.reference(spec.name, docs) if snap else docs
    catalog = []
    for k in spec.kinds:
        for id_, d in sorted(shown.get(k.kind, {}).items()):
            sub = next((d[f] for f in ("NAME", "LEGAL_ENTITY_NAME", "SCENARIO_NAME", "COUNTERPARTY_NAME", "SECURITY", "name", "legalEntityName", "scenarioName", "counterpartyName", "security") if isinstance(d.get(f), str)), "")
            catalog.append({"kind": k.kind, "id": id_, "title": id_, "subtitle": f"{k.label}" + (f" · {sub}" if sub else "")})
    # samples/: the catalogue and one JSON Lines file per kind (packsamples.py), the retired example packs too (JSONL is the data standard)
    for name, text in SAMPLES.files({k.kind: shown.get(k.kind, {}) for k in spec.kinds if k.kind not in spec.computed_kinds}, catalog, SAMPLES.part_mb(sys.argv),
                                    None if spec.compact_json else 1).items():
        out[PD.samples(base) / name] = text
    SD.PENDING_PACKS.add(base)                # a Sutra's sample-row reads the samples of this build, not what an earlier one left on disk
    SD.PENDING.update({f: t for f, t in out.items() if f.parent.name == "samples"})
    for k in spec.kinds:
        if k.kind not in spec.hand_written:
            f = base / "sutras" / MS.slug(k.group) / f"{k.kind}.v1.sutra.yaml"
            out[f] = written(spec, k, min(docs.get(k.kind) or [None], key=lambda x: x or ""), f)
    if spec.retired:                                           # an example pack: an empty Help entry (its pack.yaml and samples are the sample)
        out[base / "config" / "help.yaml"] = f"{YAML_HEADER}\n\n# {_generated(spec, 'file')}\n" + yaml.safe_dump({"guides": []}, sort_keys=False)
    # a shipped pack has no guide since i7k: its facts are its README (below) and contracts, its story a section of a feature guide
    gen_dir = Path(os.environ["DRISHTI_ABOUT_DIR"]) / spec.name if os.environ.get("DRISHTI_ABOUT_DIR") else (ROOT / spec.generator).parent                  # hand-written about text: see docs/guides/RACHANA_REFERENCE.md
    for src in sorted(gen_dir.glob("about.yaml")) + sorted(gen_dir.glob("about.*.yaml")):
        lang = src.name[len("about."):-len(".yaml")] if src.name != "about.yaml" else ""
        what = "what the pack's kinds mean" if not lang else f"the {lang} translation overlay of about.yaml"
        lines = src.read_text(encoding="utf-8").split("\n")
        while lines and (lines[0].startswith("#") or not lines[0].strip()):
            lines.pop(0)                                       # the source's own licence header: the generator writes one
        out[base / "config" / src.name] = f"{YAML_HEADER}\n\n# {_generated(spec, 'file')}\n# About this page: {what}.\n" + "\n".join(lines)
    if not spec.retired:                                       # the README standard (readme.py): from the files above and the intro
        import readme as README
        out[base / "README.md"] = README.render_pack(base, files=out)
    return out


def main(spec: PackSpec, docs: dict, known_fields: dict, lake_kinds_by_domain=None) -> None:
    problems = check(spec, docs)
    if problems:
        raise SystemExit(f"{spec.name} data is inconsistent:\n  " + "\n  ".join(problems[:30]))
    want = files(spec, docs, known_fields)
    base = pack_dir(spec)
    existing = {f for d in (PD.samples(base), base / "sutras") if d.exists() for f in d.rglob("*") if f.is_file()
                and f.name.removesuffix(".v1.sutra.yaml") not in spec.hand_written}
    if "--check" in sys.argv:
        stale = [str(f) for f, t in want.items() if not f.exists() or f.read_text(encoding="utf-8") != t]
        stale += SNAP.differences(_testdata_of(spec), spec.name, docs) if _snapshot_of(spec) else []
        extra = [str(f) for f in existing - set(want)]
        if stale or extra:
            raise SystemExit(f"{spec.name} pack out of date; run {spec.generator}. stale={stale[:3]} extra={extra[:3]}")
        print(f"{spec.name}: {len(want)} files up to date")
        return
    for f in existing - set(want):
        f.unlink()
    for d in sorted((x for x in PD.samples(base).glob("*") if x.is_dir()), reverse=True) if PD.samples(base).exists() else ():
        if not any(d.iterdir()):
            d.rmdir()                                       # a kind folder of the older one-file-a-document layout, now empty
    for f, t in want.items():
        f.parent.mkdir(parents=True, exist_ok=True)
        if not f.exists() or f.read_text(encoding="utf-8") != t:
            f.write_text(t, encoding="utf-8")
    if _snapshot_of(spec):
        SNAP.write(_testdata_of(spec), spec.name, {k: v for k, v in docs.items() if k in SNAP.PACKS[spec.name]["keys"]})
    print(f"{spec.name}: wrote {len(want)} files ({sum(len(v) for v in docs.values())} documents, {len(spec.kinds)} kinds)")
    if "--lake" in sys.argv:                            # generate the history as JSONL rows, then load them (two steps)
        from datetime import date

        from samplegen import load_rows
        from samplegen.dates import Calendar
        from samplegen.lake import rows_dir, write_rows

        root = Path(sys.argv[sys.argv.index("--lake") + 1])
        rows = Path(sys.argv[sys.argv.index("--rows") + 1]) if "--rows" in sys.argv else rows_dir(root)
        tables = [(d, k.kind, k.kind, docs.get(k.kind, {})) for d, ks in spec.domains.items() for k in sorted(ks, key=lambda k: k.kind)]
        history, restated, n = write_rows(rows, spec.name, tables, date(2026, 9, 30), 10, Calendar.of("USNY"))
        print(f"rows: {n} in {history} (restatements in {restated.name})")
        if "--no-load" not in sys.argv:
            load_rows.load([history], root, [restated])
