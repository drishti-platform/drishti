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

"""Every setting of every kind, in one document: the generated half of docs/admin/CONFIGURATION.md (2.9.7, IMPLEMENTATION_PLAN C1-C2).

The explanation at the top of CONFIGURATION.md is written by hand. Everything between ``<!-- generated: settings begin -->`` and
``<!-- generated: settings end -->`` is written by this tool from the sources, in one row shape everywhere (key, type, default,
environment variable, applies to, meaning, restart or live, since):

* the server's ``application.yaml`` and the console's ``application.yaml``, each key's meaning its own YAML comment;
* the connector settings catalogue (``plugin-settings.yaml``) and the shared ``tls.*`` and ``proxy.*`` specs of drishti-api;
* the commented files under ``config/`` (the content store, BI runs, write-back, compute, Drishti*net, the UI kit, the editions,
  the AI provider and MCP server files);
* the files that are content rather than settings (``pack.yaml``, ``sitemap.yaml``, ``help.yaml``, ...), from their schemas in
  ``tools/settings_schemas.yaml``, checked against the keys the shipped files really use;
* the environment variable index: every ``${NAME:default}`` of every source and every variable the code reads.

    python3 tools/settings_catalogue.py            rewrite the generated part of CONFIGURATION.md
    python3 tools/settings_catalogue.py --check    fail when a key has no meaning, a default is missing, an environment variable
                                                   is not indexed, a schema misses a key a file uses, or the document is stale
    python3 tools/settings_catalogue.py --missing  list the keys with no meaning (to write their comments in the source)
"""
from __future__ import annotations

import argparse
import os
import glob
import re
import sys
from dataclasses import dataclass
from pathlib import Path

import yaml

ROOT = Path(__file__).resolve().parents[1]
#: the Drishti AI checkout (its config/ai and config/mcp examples are the provider and MCP rows); DRISHTI_AI_HOME, default the sibling folder
AI_HOME = Path(os.environ.get("DRISHTI_AI_HOME") or ROOT.parent / "drishti-ai")
if str(ROOT / "tools") not in sys.path:
    sys.path.insert(0, str(ROOT / "tools"))
from resolved import manifests  # noqa: E402  (where a pack is: the Java resolver's answer, tools/resolved.py)
sys.path.insert(0, str(Path(__file__).resolve().parent))
import settings_sources as S  # noqa: E402

DOC = ROOT / "docs" / "admin" / "CONFIGURATION.md"
SCHEMAS = ROOT / "tools" / "settings_schemas.yaml"
CATALOGUE = ROOT / "kernel/drishti-engine" / "src" / "main" / "resources" / "drishti" / "plugin-settings.yaml"
# the shared tls.* and proxy.* settings are declared in Drishti Tools (github.com/drishti-platform/drishti-tools): a checkout of it, named by
# DRISHTI_TOOLS_HOME, else the folder next to this repository
TOOLS = Path(os.environ.get("DRISHTI_TOOLS_HOME") or ROOT.parent / "drishti-tools")
TLS = TOOLS / "java" / "tools-net" / "src" / "main" / "java" / "com" / "ash" / "drishtiplatform" / "tools" / "net" / "TlsSettings.java"
PROXY = TOOLS / "java" / "tools-net" / "src" / "main" / "java" / "com" / "ash" / "drishtiplatform" / "tools" / "net" / "ProxySettings.java"
#: the opt-in variable Drishti hands the tools (DrishtiTools.ALLOW_INSECURE_TLS); the tools' text names it by a parameter
ALLOW_INSECURE_TLS = "DRISHTI_ALLOW_INSECURE_TLS"
BEGIN = "<!-- generated: settings begin (tools/settings_catalogue.py writes everything down to the end marker; edit the sources, not this) -->"
END = "<!-- generated: settings end -->"
COLUMNS = ("Key", "Type", "Default", "Env var", "Applies to", "Meaning", "Restart or live", "Since", "Tier")
TIERS = ("everyday", "admin", "expert")


@dataclass
class Row:
    area: str
    group: str          # the table it is in (a heading under the area)
    file: str           # the source file, relative to the repository
    key: str
    type: str
    default: str | None  # None: no default ("none"); "" : empty
    env: list[str]
    applies: str
    meaning: str
    change: str
    since: str
    secret: bool = False
    line: int = 0
    tier: str = ""


# ---- the areas -----------------------------------------------------------------------------------------------------------------

@dataclass
class Area:
    id: str
    title: str
    intro: str


AREAS = [
    Area("server", "The server: `application.yaml`",
         "`kernel/drishti-server/src/main/resources/application.yaml`, inside the jar. Override a key in `application.local.yaml`, with an "
         "environment variable (the one named, or Spring's relaxed name) or a `--key=value` argument ([Precedence](#precedence))."),
    Area("engines", "Compute engines: `config/engines/*.yaml`",
         "One file per compute engine (the pivot, the query engine, the in-memory lake, the data inbox, Python, Flight and the others a module installs), "
         "`config/engines/<engine>.yaml` (`DRISHTI_ENGINES_DIR`), imported by `application.yaml` after the jar's own copy of the same file: "
         "its switch (`drishti.engines.<engine>.enabled`) and every setting of that engine, under its own prefix (`drishti.pivot.*`), except the few a module owns (`drishti.module.<module>.*`: the manifest's `settings:`; an engine setting a module took over keeps its old name retired, and a site that sets one anywhere (this file included, the command line, a system property, `application.local.yaml`, or an environment variable Spring binds to the old name and no file names as a placeholder) stops the start, naming the new key). "
         "`application.local.yaml`, the environment and the command line still win over a file. Admin → Engines and "
         "`drishti.py server engines` write only the switch and `changed`; every other key is edited in the file "
         "([ADMIN_GUIDE.md](../guides/ADMIN_GUIDE.md#21-compute-engines-on-or-off), [ARCHITECTURE.md](../architecture/ARCHITECTURE.md#27-compute-engines)). "
         "The old switch names are listed last: a site that sets one stops the server at start, which names the new key."),
    Area("modules", "Modules: `config/modules/*.yaml`",
         "One file per shipped module, `config/modules/<module>.yaml` (`DRISHTI_MODULES_DIR`): the site's default switch, and for a module in a jar of "
         "its own its name, so a server without the jar knows it and leaves it off as not installed; the module's manifest ships in its jar and the access registry reads both ([KERNEL_AND_MODULES.md](../architecture/KERNEL_AND_MODULES.md), "
         "[OPERATIONS_GUIDE.md](../guides/OPERATIONS_GUIDE.md#65-engines-modules-and-editions)). Admin → Modules records a switch in the switch ledger for the whole cluster, which wins over the file "
         "(the server never writes it); `drishti.modules.<module>.enabled` (`DRISHTI_MODULES_<MODULE>_ENABLED`) given at launch wins over both, and the same setting in a "
         "configuration file sits below the ledger. A module is on when installed, licensed and enabled; a change takes effect at the next start."),
    Area("console", "The console: `application.yaml`",
         "`drishti-console/config/application.yaml`. Override a key in `config/application.local.yaml`, with the variable named, with "
         "`DRISHTI_CONSOLE__SECTION__KEY` or a `--section.key=value` argument."),
    Area("console-files", "The console's other files",
         "The console's content files under `drishti-console/config/`: menus, the help centre's catalogue, starter workspaces, the "
         "data map's presentation, the comparison page and the data-prep snippets. Their keys come from their schemas "
         "(`tools/settings_schemas.yaml`), checked against what the shipped files use."),
    Area("connectors", "Connectors: every plugin's settings",
         "A connector's settings go under `settings:` in its file, `config/connectors/<name>.yaml` "
         "([DATA_GUIDE.md section 9](../guides/DATA_GUIDE.md#9-connector-files-and-admin--connectors)); the same catalogue builds the form in Admin → Connectors. A changed "
         "file restarts that connector only. Every plugin takes the common settings; a plugin marked TLS or proxy also takes the shared "
         "`tls.*` or `proxy.*` settings."),
    Area("packs", "Packs: `pack.yaml`",
         "`modules/<module>/packs/<pack>/pack.yaml`, read by the server's pack loader (`PackLoader`) and the console. A changed pack is reloaded "
         "while the server runs ([Live reload](../guides/BUILD_GUIDE.md#296-live-reload-the-packs-folder-is-watched)). Guide: "
         "[BUILD_GUIDE.md](../guides/BUILD_GUIDE.md#4-packyaml-key-by-key)."),
    Area("editions", "Lenses: `config/lenses/`",
         "A lens file (`config/lenses/<module>/<lens>.yaml`): a workspace a person opens, read by the console (`core/edition.py`); it "
         "arranges Home and the menus and never hides anything. The feature presets a distribution may name (`features:` of "
         "`config/distributions/kernel.yaml`, read by the server's `EditionEnvironmentPostProcessor` and the console) and the default packs "
         "(the kernel's, `kernel.yaml` `kernel.packs`, and every module's: every shipped pack is on by default). What exists is the distribution's; the site's own configuration wins over any "
         "preset ([ADMIN_GUIDE.md](../guides/ADMIN_GUIDE.md#12-what-a-lens-is))."),
    Area("profiles", "Profiles: `config/profiles/*.ini`",
         "A profile is a committed settings file of the install (the settings file's format, [above](#the-settings-file--ddrishtisettingsfile)): "
         "what makes the demo (`demo.ini`), the first look on the built-in samples (`samples.ini`) or the QA pair (`qa.ini`). It is named "
         "after your own settings file, so it wins over it: an IDE launcher passes `-Ddrishti.settings.file=<dev.ini>,<home>/config/profiles/<name>.ini` "
         "(or `--profile <name>`), `drishti.py --profile <name>` does the same, and `start server --demo` is `--profile demo`. Nothing repeats a "
         "profile's values: the launchers, the terminal and the cluster read the same file. A value may name the install as `${drishti.home}`. "
         "`drishti.launch.heap` is read by the launchers and `start server` only (the JVM's `-Xmx`)."),
    Area("store", "The content store: `config/store/store.yaml`",
         "Where user content is kept so every node of a cluster reaches it ([DATA_ARCHITECTURE.md](../architecture/DATA_ARCHITECTURE.md#5-the-content-store-user-content-every-node-reaches)); "
         "`drishti.store.file` names the file."),
    Area("runs", "BI runs: `config/runs/runs.yaml`",
         "Every BI question as a bounded, visible job ([ARCHITECTURE.md §28](../architecture/ARCHITECTURE.md#287-bi-runs-every-bi-query-as-a-bounded-visible-job)); `drishti.analytics.runs.file` names the file. "
         "Ready-made variants: `config/runs.examples/`."),
    Area("edit", "Write-back: `config/edit/`",
         "Write-back's four files ([ADMIN_GUIDE.md](../guides/ADMIN_GUIDE.md): the administrator's part is section 28, the using part "
         "[the User guide's Approvals](../guides/USER_GUIDE.md#approvals)); `drishti.edit.file` names `edit.yaml`, the others sit beside it."),
    Area("compute", "Compute workers: `config/compute/compute.yaml`",
         "The supervisor, the Python pools and their environments ([OPERATIONS_GUIDE.md](../guides/OPERATIONS_GUIDE.md#15-compute-workers))."),
    Area("net", "Drishti*net: `config/net/`",
         "The cluster folder (`drishti.net.dir`), watched while the server runs ([CLUSTER_GUIDE.md](../guides/CLUSTER_GUIDE.md#1-several-servers-as-one-drishtinet)); the shipped examples are in "
         "`config/net.examples/`."),
    Area("alerts", "Platform alert rules: `config/alerts/platform-alerts.yaml`",
         "The rules each server evaluates against its own metrics ([OPERATIONS_GUIDE.md](../guides/OPERATIONS_GUIDE.md#135-platform-metrics-and-alert-rules)); "
         "`drishti.metrics.alerts.file` names the file, read again when it changes. A rule's name is the site's own."),
    Area("feeds", "Data feeds: `config/feeds/<feed>.yaml`",
         "One file per data feed: the source, its datasets and the lake they load, the schedule, the licence and the keys "
         "(environment variables only) ([WORLD_DATA_GUIDE.md section 19.7](../guides/WORLD_DATA_GUIDE.md#197-the-feed-file-every-key)); read by "
         "`drishti.py feed` at every run. The keys below are those of the annotated `gleif.yaml`; `keys:` names API keys as `${ENV}`."),
    Area("dataload", "The data inbox's routing rules: `config/dataload.yaml`",
         "Where a file dropped in the data inbox goes: a file-name pattern to a pack and kind (`drishti.dataload.rules-file`), read again "
         "at every cycle ([DATA_GUIDE.md](../guides/DATA_GUIDE.md#7-the-data-inbox-drop-files-and-they-load), "
         "[DATA_LAKE_GUIDE.md](../guides/DATA_LAKE_GUIDE.md)). The inbox's own settings are in `config/engines/dataload.yaml`."),
    Area("ui-kit", "The UI kit: `config/ui-kit/brand.yaml`",
         "The site's brand for pages built with the Drishti UI kit (`drishti.ui-kit.dir`)."),
    Area("ai", "AI providers and MCP servers: `config/ai/`, `config/mcp/`",
         "One YAML per provider in `config/ai/` and per MCP server in `config/mcp/`, for the server (`drishti.ai.dir`, `drishti.mcp.dir`) "
         "and the console (`ai.dir`, `mcp.dir`); the folders are looked at every few seconds, so a changed file needs no restart. Every key "
         "a shipped example (`*.yaml.example`) uses ([ADMIN_GUIDE.md › Model providers](../guides/ADMIN_GUIDE.md#271-model-providers), "
         "[ADMIN_GUIDE.md › The MCP client](../guides/ADMIN_GUIDE.md#272-the-mcp-client-other-servers-tools-behind-drishtis-policy))."),
]
AREA_IDS = {a.id for a in AREAS}

# Mappings whose keys are names a site chooses (scopes, roles, codes): one row for the mapping, never a row per name.
COLLAPSE = {
    "server": ("drishti.security.token-scopes", "drishti.security.roles", "drishti.embed.scopes", "logging.level"),
    "console": ("ui.error_advice",),
    "editions": ("commands.words", "home.titles", "home.sections", "features"),
}
# Server keys that hold secrets beyond the ones whose name says so (masked in the page's values in effect).
SECRET_WORDS = re.compile(r"secret|password|token|credential|(^|[.\-_])key($|[.\-_])|api-key|access-key|private", re.I)


def is_secret(key: str) -> bool:
    last = key.split(".")[-1]
    return bool(SECRET_WORDS.search(last)) and not re.search(r"(max|min|ttl|seconds|days|file|dir|path|enabled|length|claim|"
                                                            r"header|refresh|mode|limit|tokens|scopes|never|read|chars)", last, re.I)


def _tools_source(path: Path) -> Path:
    """A source file of Drishti Tools: the checkout is named by DRISHTI_TOOLS_HOME (default: the folder next to this repository)."""
    if not path.is_file():
        raise SystemExit(f"{path} is not there: the shared tls.* and proxy.* settings are declared in Drishti Tools "
                         "(github.com/drishti-platform/drishti-tools); check it out next to this repository or set DRISHTI_TOOLS_HOME")
    return path


def _rel(path: Path) -> str:
    try:
        return path.resolve().relative_to(ROOT).as_posix()
    except ValueError:
        return path.as_posix()


def _clean(text: str) -> str:
    return re.sub(r"\s+", " ", text or "").strip()


# ---- rows from commented YAML -----------------------------------------------------------------------------------------------------

def _collapsed(entries: list[S.Entry], prefixes: tuple[str, ...]) -> list[S.Entry]:
    out, seen = [], set()
    for e in entries:
        hit = next((p for p in prefixes if e.key == p or e.key.startswith(p + ".")), None)
        if hit is None:
            out.append(e)
        elif hit not in seen:
            seen.add(hit)
            head = next((x for x in entries if x.key == hit), e)
            out.append(S.Entry(tuple(hit.split(".")), "{…}" if head.section else head.raw, head.comment, head.line, False, "map",
                               head.parents))
    return out


def _group_of(area: str, key: str) -> str:
    parts = key.split(".")
    if area in ("server", "engines") and parts[0] == "drishti" and len(parts) > 2:
        if parts[1] in ("bi", "security", "ccr", "sources", "collab", "packs", "var", "explain", "engines") and len(parts) > 3:
            return ".".join(parts[:3])
        return ".".join(parts[:2])
    if area == "console" and parts[0] in ("bi", "ui") and len(parts) > 2:
        return ".".join(parts[:2])
    return parts[0] if len(parts) > 1 else ""


def _named(e: S.Entry, named: dict[str, str]) -> S.Entry:
    """``compute.pools.var.timeout`` -> ``compute.pools.<pool>.timeout`` when ``compute.pools`` holds names a site chooses."""
    for prefix, label in named.items():
        n = len(prefix.split("."))
        if e.key.startswith(prefix + ".") and len(e.path) > n:
            own = e.comment or (e.parents[0] if len(e.path) == n + 1 and e.parents else "")   # a name's value: the map's own comment
            return S.Entry(e.path[:n] + (label,) + e.path[n + 1:], e.raw, own, e.line, e.section, e.kind, e.parents)
    return e


def yaml_rows(area: str, files: list[Path], applies: str, change: str, group: str | None = None, collapse: tuple[str, ...] = (),
              named: dict[str, str] | None = None) -> list[Row]:
    """The rows of one or more commented YAML files read as one: a key several files use is one row, its meaning the first comment."""
    merged: dict[str, tuple[S.Entry, Path]] = {}
    order: list[str] = []
    for f in files:
        entries = [_named(e, named or {}) for e in _collapsed(S.read_commented_yaml(f), collapse)]
        for e in entries:
            if e.section:
                continue
            if e.key not in merged:
                merged[e.key] = (e, f)
                order.append(e.key)
            elif not merged[e.key][0].comment and e.comment:
                merged[e.key] = (e, f)
    rows = []
    for key in order:
        e, f = merged[key]
        env = S.env_names(e.raw)
        default = S.placeholder_default(e.raw)
        value = default if default is not None else ""
        meaning = _clean(e.comment)
        typ = S.infer_type(value if default is not None else e.raw, e.kind)
        rows.append(Row(area, group if group is not None else _group_of(area, key), _rel(f), key, typ, default, env, applies, meaning,
                        S.live_or_restart(" ".join([e.comment] + e.parents[:1]), change), S.since(e.comment, *e.parents),
                        is_secret(key), e.line))
    return rows


# ---- rows from the connector catalogue -------------------------------------------------------------------------------------------

def _spec_type(t: str) -> str:
    t = str(t or "string")
    return {"bool": "boolean", "int": "integer"}.get(t, t.replace("enum:", "one of ").replace("|", ", "))


def connector_rows() -> list[Row]:
    cat = S.read_plugin_catalogue(CATALOGUE)
    rel = _rel(CATALOGUE)
    rows = []

    def add(group, spec, applies, file=rel):
        default = spec.get("default")
        if default is None:
            default = "required" if spec.get("required") else None
        env = re.findall(r"\b(DRISHTI_[A-Z0-9_]+)\b", str(spec.get("desc", "")))
        rows.append(Row("connectors", group, file, spec["name"], _spec_type(spec.get("type")), None if default is None else str(default),
                        env[:1] if env and "not set: " + env[0] in str(spec.get("desc", "")) else [], applies, _clean(spec.get("desc", "")),
                        "live (the connector restarts)", S.since(str(spec.get("desc", ""))), bool(spec.get("secret")) or is_secret(spec["name"])))

    for s in cat.get("common") or []:
        add("Every plugin", s, "every connector")
    for s in S.read_java_specs(_tools_source(TLS)):
        s = dict(s, desc=s["desc"].replace("unless =true", f"unless {ALLOW_INSECURE_TLS}=true"))
        add("Shared: `tls.*`", s, "every plugin marked TLS", "drishti-tools: tools-net/TlsSettings.java")
    for s in S.read_java_specs(_tools_source(PROXY)):
        s = dict(s, desc=s["desc"].replace("(the site proxy)", "(drishti.http.proxy.*)"))
        add("Shared: `proxy.*`", s, "every plugin marked proxy", "drishti-tools: tools-net/ProxySettings.java")
    for name, spec in sorted((cat.get("plugins") or {}).items()):
        marks = [m for m in ("tls", "proxy") if spec.get(m)]
        title = f"`{name}`" + (f" ({', '.join(m.upper() if m == 'tls' else m for m in marks)})" if marks else "")
        for s in spec.get("settings") or []:
            add(title, s, f"`{name}` connectors")
    return rows


# ---- rows from schemas ----------------------------------------------------------------------------------------------------------

def schemas() -> dict:
    return yaml.safe_load(SCHEMAS.read_text(encoding="utf-8")) or {}


def schema_files(spec: dict) -> list[Path]:
    out = []
    for pat in spec.get("files") or [spec["file"]]:
        out += [Path(p) for p in sorted(glob.glob(str(ROOT / pat)))]
    return out


def schema_rows(sid: str, spec: dict) -> list[Row]:
    files = schema_files(spec)
    rel = spec.get("file") or ", ".join(spec.get("files"))
    rows = []
    for k in spec.get("keys") or []:
        d = k.get("default", spec.get("no-default", None))
        rows.append(Row(spec["area"], spec["title"], rel, str(k["key"]), str(k.get("type", "string")), None if d is None else str(d),
                        list(k.get("env") or []), k.get("applies", spec.get("applies", "")), _clean(k.get("meaning", "")),
                        k.get("change", spec.get("change", "restart")), str(k.get("since", "")), False))
    return rows, files


def _covers(pattern: str, key: str) -> bool:
    if pattern.endswith(".*"):
        base = pattern[:-2]
        return key == base or key.startswith(base + ".") or key.startswith(base + "[]")
    return pattern == key


def schema_gaps(spec: dict, files: list[Path]) -> list[str]:
    """Keys a shipped file uses that the schema does not describe."""
    used: set[str] = set()
    for f in files:
        data = yaml.safe_load(f.read_text(encoding="utf-8"))
        if isinstance(data, (dict, list)):
            used |= S.used_keys(data, "", tuple(spec.get("maps") or ()))
    keys = [str(k["key"]) for k in spec.get("keys") or []]
    return sorted(u for u in used if not any(_covers(p, u) for p in keys))


# ---- every row ----------------------------------------------------------------------------------------------------------------

def editions_files() -> list[Path]:
    import module_layout
    return module_layout.resource_files("lenses", "*.yaml") + module_layout.resource_files("lenses", "*/*.yaml")   # the site's folder and each module's


def feature_rows() -> list[Row]:
    """kernel.yaml's features: one row per feature, its meaning what it presets (and its comment, if any)."""
    f = ROOT / "config" / "distributions" / "kernel.yaml"
    comments = {e.key: e.comment for e in S.read_commented_yaml(f)}
    rows = []
    for name, spec in (yaml.safe_load(f.read_text(encoding="utf-8")).get("features") or {}).items():
        parts = []
        if spec.get("server"):
            parts.append("presets " + ", ".join(spec["server"]) + " on the server")
        if spec.get("console"):
            parts.append(("and " if parts else "presets ") + ", ".join(spec["console"]) + " in the console")
        note = comments.get(f"features.{name}", "")
        meaning = (f"The feature {name} a distribution file names under features: off presets false, on true (an engine: off only, "
                   "where it runs is its engine switch); " + " ".join(parts) + (f". {note}" if note else ""))
        rows.append(Row("editions", "Feature presets: `kernel.yaml` `features:`", _rel(f), name, "on or off", None, [],
                        "server and console", _clean(meaning), "restart", "", False))
    return rows


def profile_rows() -> list[Row]:
    """config/profiles/*.ini: one row per key of each profile, its meaning the comment lines just above it."""
    rows = []
    for f in sorted((ROOT / "config" / "profiles").glob("*.ini")):
        prefix, comment = "", []
        for n, raw in enumerate(f.read_text(encoding="utf-8").splitlines(), 1):
            line = raw.strip()
            if line.startswith("#"):
                comment.append(line.lstrip("#").strip())
                continue
            if not line:
                comment = []
                continue
            if line.startswith("[") and line.endswith("]"):
                section = line[1:-1].strip()
                prefix, comment = (section + "." if "." in section else ""), []
                continue
            key, _, value = line.partition("=")
            meaning = " ".join(c for c in comment if c) or f"Set by the {f.stem} profile"
            rows.append(Row("profiles", f"`{f.name}`", _rel(f), prefix + key.strip(), "string", value.strip(), [], "server and console",
                            _clean(meaning), "restart", "", False, n))
    return rows


# ---- the compute engines' files ---------------------------------------------------------------------------------------------

ENGINES_DIR = ROOT / "config" / "engines"
ENGINES_JAR = ROOT / "kernel/drishti-server" / "src" / "main" / "resources" / "engines"


def _flat_keys(doc, prefix: str = "") -> set[str]:
    if isinstance(doc, dict) and doc:
        out: set[str] = set()
        for k, v in doc.items():
            out |= _flat_keys(v, f"{prefix}.{k}" if prefix else str(k))
        return out
    return {prefix}


def engine_rows() -> tuple[list[Row], list[str]]:
    """The Engines area: one table per engine file (catalogue order), then the old switch names. Problems: a shipped engine file and its
    jar copy differ, a catalogue entry without a file or a file without an entry, a key in both application.yaml and an engine file."""
    import yaml
    rows: list[Row] = []
    problems: list[str] = []
    catalogue = []                                         # each module's engines (its jar's META-INF/drishti/engines.yaml) first, then the core's
    for module_jar in sorted([*ROOT.glob("*/drishti-*/src/main/resources/META-INF/drishti/engines.yaml"), *ROOT.glob("modules/*/java/*/src/main/resources/META-INF/drishti/engines.yaml")]):
        for e in yaml.safe_load(module_jar.read_text(encoding="utf-8")).get("engines") or []:
            catalogue.append({**e, "_jar": module_jar.parents[2] / "engines"})
    catalogue += yaml.safe_load((ENGINES_JAR / "catalogue.yaml").read_text(encoding="utf-8")).get("engines") or []
    files = {e["file"] for e in catalogue}
    import module_layout
    shipped = {f.name: f for f in module_layout.resource_files("engines", "*.yaml")}      # the site's folder and each module's engines folder
    on_disk = set(shipped)
    # a hosted engine (an engine JAR in <home>/lib/engines, docs/architecture/ENGINES_IN_DRISHTI.md) has its file and no catalogue entry: the
    # host reads every file of config/engines itself; its file says so in its first comment
    hosted = {n for n in on_disk - files if "<home>/lib/engines" in shipped[n].read_text(encoding="utf-8")}
    for name in sorted(on_disk - files - hosted):
        problems.append(f"{_rel(shipped[name])}: no engine of the catalogue (kernel/drishti-server/src/main/resources/engines/catalogue.yaml) names it")
    import module_layout
    copies = [ROOT / "lake/drishti-lake-host/src/main/resources/drishti/lakes",                     # the shipped lake files and their jar copies (Lakes):
              *sorted((ROOT / "modules").glob("*/java/*/src/main/resources/drishti/lakes"))]         # a module's Maven projects: modules/<id>/java/<project>/
    for lake in module_layout.resource_files("lakes", "*.yaml") + module_layout.resource_files("lakes", "*/*.yaml"):
        jar = next((c / lake.name for c in copies if (c / lake.name).is_file()), copies[0] / lake.name)
        if not jar.is_file() or lake.read_bytes() != jar.read_bytes():
            problems.append(f"{_rel(lake)} differs from its jar copy {_rel(jar)}")
    app_keys = _flat_keys(yaml.safe_load((ROOT / "kernel/drishti-server/src/main/resources/application.yaml").read_text(encoding="utf-8")))
    for e in catalogue:
        f = shipped.get(e["file"])
        jar = ENGINES_JAR / e["file"]                       # the kernel's own engines keep a copy in the server's jar; a module's file has none
        if f is None:
            problems.append(f"the engine {e['id']} has no file {e['file']} (config/engines or its module's engines folder)")
            continue
        if "_jar" not in e and (not jar.is_file() or f.read_bytes() != jar.read_bytes()):
            problems.append(f"{_rel(f)} differs from its jar copy kernel/drishti-server/src/main/resources/engines/{e['file']}")
        for k in sorted(_flat_keys(yaml.safe_load(f.read_text(encoding="utf-8"))) & app_keys):
            problems.append(f"{k} is in both application.yaml and {_rel(f)}: an engine's key lives in its file only")
        rows += yaml_rows("engines", [f], "server (each node its own)", "restart", None,   # grouped by key, as the server area (stable anchors)
                          collapse=COLLAPSE["server"])
    for name in sorted(hosted):                          # a hosted engine's file is in the area too: every key of every file of config/engines
        f = shipped[name]
        for k in sorted(_flat_keys(yaml.safe_load(f.read_text(encoding="utf-8"))) & app_keys):
            problems.append(f"{k} is in both application.yaml and {_rel(f)}: an engine's key lives in its file only")
        rows += yaml_rows("engines", [f], "server (each node its own)", "restart", None, collapse=COLLAPSE["server"])
    for e in catalogue:
        for alias in e.get("retired") or []:
            rows.append(Row("engines", "Old names (refused at start)", "kernel/drishti-server/src/main/resources/engines/catalogue.yaml", alias, "boolean",
                            None, [], "server", _clean(f"The old name of {e['switch']} ({e['title']}): refused at start (the server names the new key). "
                                                         f"The switch is in config/engines/{e['file']} or Admin → Engines."), "live", "2.9.11", False))
    return rows, problems


def all_rows() -> tuple[list[Row], list[str]]:
    """Every row, and every problem a schema has against the files it describes."""
    problems: list[str] = []
    rows: list[Row] = []
    rows += yaml_rows("server", [ROOT / "kernel/drishti-server/src/main/resources/application.yaml"], "server", "restart",
                      collapse=COLLAPSE["server"])
    r, p = engine_rows()
    rows += r
    problems += p
    rows += yaml_rows("console", [ROOT / "drishti-console/config/application.yaml"], "console", "restart", collapse=COLLAPSE["console"])
    rows += connector_rows()
    rows += yaml_rows("editions", editions_files(), "a lens (the console)", "restart", "A lens file: `config/lenses/<module>/<lens>.yaml`",
                      collapse=COLLAPSE["editions"])
    rows += feature_rows()
    rows += profile_rows()
    rows += yaml_rows("store", [ROOT / "config/store/store.yaml"], "every node (the same everywhere)", "restart", "")
    rows += yaml_rows("runs", [ROOT / "config/runs/runs.yaml"], "server", "restart", None)
    for name in ("edit", "lanes", "policy", "retention"):
        rows += yaml_rows("edit", [ROOT / f"config/edit/{name}.yaml"], "server", "restart", f"`{name}.yaml`")
    rows += yaml_rows("compute", [ROOT / "config/compute/compute.yaml"], "server", "restart", None, named={"compute.pools": "<pool>"})
    for name in ("node", "gossip", "routing", "access"):
        rows += yaml_rows("net", [ROOT / f"config/net.examples/{name}.yaml"], "each member", "live", f"`{name}.yaml`",
                          named={"roles": "<role>"} if name == "access" else None)
    rows += yaml_rows("net", sorted((ROOT / "config/net.examples/peers").glob("*.yaml")), "each member", "live", "`peers/<name>.yaml`")
    rows += yaml_rows("alerts", [ROOT / "config/alerts/platform-alerts.yaml"], "server", "live", None, named={"rules": "<rule>"})
    rows += yaml_rows("dataload", [ROOT / "config/dataload.yaml"], "server (the inbox's owner)", "live", None)
    rows += yaml_rows("feeds", [ROOT / "config/feeds/gleif.yaml"], "drishti.py feed (each run)", "live", "A feed file: `config/feeds/<feed>.yaml`",
                      named={"datasets": "<dataset>"})
    rows += yaml_rows("ui-kit", [ROOT / "config/ui-kit/brand.yaml"], "server", "restart", None, named={"themes": "<theme>"})
    rows += yaml_rows("ai", sorted((AI_HOME / "config/ai").glob("*.yaml.example")), "server and console", "live", "A provider file: `config/ai/<name>.yaml`",
                      named={"deployments": "<model>"})
    rows += yaml_rows("ai", sorted((AI_HOME / "config/mcp").glob("*.yaml.example")), "server and console", "live", "An MCP server file: `config/mcp/<name>.yaml`",
                      named={"headers": "<header>"})
    for sid, spec in (schemas().get("schemas") or {}).items():
        r, files = schema_rows(sid, spec)
        rows += r
        problems += [f"{spec.get('file') or sid}: `{k}` is used but not in tools/settings_schemas.yaml ({sid})" for k in schema_gaps(spec, files)]
    return rows, problems


# ---- the environment variable index ----------------------------------------------------------------------------------------------

_CODE_ENV = re.compile(r"""(?:getenv|environ\.get|environ\[|env\.get|getenv\(\s*|System\.getenv)\(?\s*["'](DRISHTI_[A-Z0-9_]+)["']""")
_PLACEHOLDER = re.compile(r"\$\{([A-Z][A-Z0-9_]*)(?::|\})")


def code_env() -> dict[str, str]:
    """``DRISHTI_*`` variables the main code reads by name (Java, Python, shell), with the first file that reads each."""
    out: dict[str, str] = {}
    roots = ["kernel/drishti-server", "capabilities", "kernel/drishti-engine", "kernel/drishti-common", "kernel/drishti-packs", "drishti-console", "net/drishti-net",
             "compute/drishti-compute", "compute/drishti-tables", "kernel/drishti-identity", "lake/drishti-lake-host", "plugins", "tools"]
    for r in roots:
        for p in sorted((ROOT / r).rglob("*")):
            if p.suffix not in (".java", ".py") or not p.is_file():
                continue
            parts = p.relative_to(ROOT).parts
            if any(x in ("test", "tests", "target", ".venv", "node_modules") for x in parts) or p.name.startswith("test_"):  # IGNORE pattern: a user's own virtual environment in the tree is never scanned
                continue
            for name in _CODE_ENV.findall(p.read_text(encoding="utf-8", errors="replace")):
                out.setdefault(name, _rel(p))
    return out


_FULL = re.compile(r"\$\{([A-Z][A-Z0-9_]*)(?::((?:[^{}]|\$\{[^{}]*\})*))?\}")


def placeholder_env(defaults: dict | None = None) -> dict[str, str]:
    """Every ``${NAME...}`` of the packs' manifests and the server's profile files, with the first file that has it; ``defaults``
    collects each one's default (None: the placeholder has none)."""
    out: dict[str, str] = {}
    files = manifests() + sorted((ROOT / "kernel/drishti-server/src/main/resources").glob("application-*.yaml"))
    for f in files:
        for line in f.read_text(encoding="utf-8").splitlines():
            if line.lstrip().startswith("#"):
                continue
            code = S.split_comment(line)[0]
            for name in _PLACEHOLDER.findall(code):
                out.setdefault(name, _rel(f))
            if defaults is not None:
                for m in _FULL.finditer(code):
                    if m.group(1) not in defaults:
                        defaults[m.group(1)] = None if m.group(2) is None else S.placeholder_default(m.group(2))
    return out


def env_index(rows: list[Row]) -> tuple[list[dict], list[str]]:
    by: dict[str, dict] = {}
    for r in rows:
        for name in r.env:
            e = by.setdefault(name, {"name": name, "sets": [], "default": r.default, "meaning": r.meaning, "by": set()})
            e["sets"].append(f"{r.key}" if r.area in ("server", "console") else f"{r.key} ({_area_short(r.area)})")
            e["by"].add(_area_short(r.area))
    for e in (schemas().get("env") or []):
        x = by.setdefault(e["name"], {"name": e["name"], "sets": [], "default": e.get("default"), "meaning": _clean(e.get("meaning", "")), "by": set()})
        if e.get("sets"):
            x["sets"].append("~" + e["sets"])                 # prose, not a key
        x["by"].add(e.get("by", "server"))
        if not x["meaning"]:
            x["meaning"] = _clean(e.get("meaning", ""))
        if x["default"] is None and "default" in e:
            x["default"] = e["default"]
    problems = []
    found: dict = {}
    placed = placeholder_env(found)
    for name, d in found.items():                      # a manifest's or profile's own default is the truth
        if name in by and not any(name in r.env for r in rows):
            by[name]["default"] = d
    for name, where in {**placed, **code_env()}.items():
        if name not in by:
            problems.append(f"{name} (read in {where}) is not in the environment variable index: add it to env: in tools/settings_schemas.yaml")
    for e in by.values():
        if not e["meaning"]:
            problems.append(f"{e['name']}: no meaning")
    return sorted(by.values(), key=lambda e: e["name"]), problems


def _area_short(area: str) -> str:
    return {"server": "server", "engines": "engine", "console": "console", "connectors": "connector", "packs": "pack", "editions": "edition", "store": "store",
            "runs": "runs", "edit": "write-back", "compute": "compute", "net": "net", "ui-kit": "ui kit", "ai": "AI"}.get(area, area)


# ---- rendering --------------------------------------------------------------------------------------------------------------------

def _text(s: str) -> str:
    """Prose for a table cell: code spans kept, everything else safe from Markdown and HTML."""
    out = []
    for i, part in enumerate(re.split(r"(`[^`]*`)", s or "")):
        if i % 2:
            out.append(part.replace("|", "\\|"))
        else:
            out.append(part.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("|", "\\|")
                       .replace("*", "\\*").replace("_", "\\_").replace("[", "\\["))
    return "".join(out)


def _code(s: str) -> str:
    s = s.replace("|", "\\|")
    tick = "``" if "`" in s else "`"
    pad = " " if s.startswith("`") or s.endswith("`") else ""
    return f"{tick}{pad}{s}{pad}{tick}"


def default_cell(r: Row) -> str:
    if r.default is None:
        return "none"
    if r.default == "":
        return "empty"
    if r.default in ("required",) and r.area == "connectors":
        return "required"
    return _code(r.default if len(r.default) <= 80 else r.default[:77] + "...")


def row_cells(r: Row) -> list[str]:
    return [_code(r.key), _text(r.type), default_cell(r), ", ".join(_code(e) for e in r.env) or "",
            _text(r.applies) if "`" not in r.applies else r.applies, _text(r.meaning) + (" (secret)" if r.secret and "secret" not in r.meaning.lower() else ""),
            r.change, r.since or "", r.tier]


def _table(rows: list[Row]) -> list[str]:
    out = ["| " + " | ".join(COLUMNS) + " |", "|" + "---|" * len(COLUMNS)]
    out += ["| " + " | ".join(row_cells(r)) + " |" for r in rows]
    return out


_HOT_ALIASES = ROOT / "capabilities/drishti-cap-lake-access/src/main/java/com/ash/drishtiplatform/framework/server/hot/HotKeyAliases.java"
_RELEASE_NAMES = ROOT / "kernel/drishti-common/src/main/java/com/ash/drishtiplatform/framework/common/ReleaseNames.java"


def hot_alias_lines() -> list[str]:
    """The old hot-memory keys as table rows, read from HotKeyAliases.java (the one list the server applies: ``markdownRows()`` writes the
    same cells): old key, environment variable, mapped or ignored, the new key, the release that removes it, the note."""
    src = _HOT_ALIASES.read_text(encoding="utf-8")
    removed_in = re.search(r'OLD_FORMS_REMOVED_IN = "([^"]+)"', _RELEASE_NAMES.read_text(encoding="utf-8")).group(1)   # the one release name
    assert re.search(r'REMOVED_IN = ReleaseNames\.OLD_FORMS_REMOVED_IN;', src), "HotKeyAliases.REMOVED_IN must come from ReleaseNames"
    consts = {"REMOVED_IN": removed_in}
    prefix = "drishti.hot."
    for name, val in re.findall(r'(\w+) = HotConfig\.PREFIX \+ "([^"]+)"', src):
        consts[name] = prefix + val
    def val(tok: str) -> str:
        tok = tok.strip()
        m = re.fullmatch(r'HotConfig\.PREFIX \+ "([^"]+)"', tok)
        if m:
            return prefix + m.group(1)
        return tok[1:-1] if tok.startswith('"') else consts[tok]
    out = []
    for m in re.finditer(r'new Alias\(("[^"]+"), (null|"[^"]+"), Kind\.(\w+), ([^,]+?(?: \+ "[^"]+")?), (\w+), ("[^"]*")\)', src):
        old, env, kind, new, rel, note = m.groups()
        out.append(f"| `{val(old)}` | " + ("" if env == "null" else f"`{val(env)}`") + f" | {'mapped' if kind == 'MAP' else 'ignored (logged)'} | `{val(new)}` | {val(rel)} | {val(note)} |")
    return out


_HOT_CONFIG = ROOT / "capabilities/drishti-cap-lake-access/src/main/java/com/ash/drishtiplatform/framework/server/hot/HotConfig.java"
_HANDOVER = ROOT / "plugins/drishti-plugin-lake/src/main/java/com/ash/drishtiplatform/framework/plugin/lake/LakeHandover.java"

#: the hot-memory keys (HotConfig.java reads them with defaults in code, so they are not rows of application.yaml, which would turn the
#: old-key aliases off): key (after ``drishti.hot.``), type, the default as the source writes it, the default shown, meaning, restart or live.
#: ``problems_hot`` fails when a key of HotConfig has no row here, a row has no key there, or a default differs.
# The full names, so that the documentation checks (test_docs_rot) find each key and its environment variable in the code: drishti.hot.enabled,
# drishti.hot.dir, drishti.hot.resident-dates, drishti.hot.window-dates, drishti.hot.resident.mode, drishti.hot.resident.max-mb,
# drishti.hot.resident.retouch, drishti.hot.disk.max-gb, drishti.hot.disk.min-free-pct, drishti.hot.cleanup.grace, drishti.hot.cleanup.interval,
# drishti.hot.warmup.at, drishti.hot.warmup.zone, drishti.hot.warmup.after-load, drishti.hot.warmup.threads, drishti.hot.freshness.interval,
# drishti.hot.strict-scopes, drishti.hot.warmup.retry-after, drishti.hot.warmup.cluster-settle; DRISHTI_HOT_ENABLED, DRISHTI_HOT_DIR, DRISHTI_HOT_RESIDENT_DATES,
# DRISHTI_HOT_WINDOW_DATES, DRISHTI_HOT_RESIDENT_MODE, DRISHTI_HOT_RESIDENT_MAX_MB, DRISHTI_HOT_RESIDENT_RETOUCH, DRISHTI_HOT_DISK_MAX_GB,
# DRISHTI_HOT_DISK_MIN_FREE_PCT, DRISHTI_HOT_CLEANUP_GRACE, DRISHTI_HOT_CLEANUP_INTERVAL, DRISHTI_HOT_WARMUP_AT, DRISHTI_HOT_WARMUP_ZONE,
# DRISHTI_HOT_WARMUP_AFTER_LOAD, DRISHTI_HOT_WARMUP_THREADS, DRISHTI_HOT_FRESHNESS_INTERVAL, DRISHTI_HOT_STRICT_SCOPES, DRISHTI_HOT_WARMUP_RETRY_AFTER,
# DRISHTI_HOT_WARMUP_CLUSTER_SETTLE.
HOT_KEYS = [
    ("enabled", "boolean", "true", "true", "off: every read is COLD (read through the lake) and no file is kept; a module's own book is built when it is opened and dropped when its last reader leaves; the hot admin pages say so.", "restart"),
    ("dir", "path", 'defaultDir.toString()', "`<data folder>/hot/<node>`", "the hot folder, resolved to an absolute path and logged at start. `<node>` is the node's name: `drishti.net.node-id`, else host name and port, so nodes that share a data folder have one each and find their own files again after a restart. One server owns the folder while it runs (a lock on `hot.lock` in it): a second one on the same folder is refused at start, with the folder, its owner and the setting to change. Where the host name changes at every start (containers), set `drishti.net.node-id`. It must not be, contain or lie inside a lake root, the data tmp folder or the id-map folder (the server refuses to start otherwise). Only files under it are ever deleted.", "restart"),
    ("resident-dates", "int", "5", "5", "K: the newest business dates a target's tables HOLD that are kept RESIDENT.", "restart"),
    ("window-dates", "int", "15", "15", "N: the newest held dates kept hot (RESIDENT plus MAPPED, so 10 mapped by default); must be at least `resident-dates`. Older dates are COLD.", "restart"),
    ("resident.mode", "enum", '"auto"', "auto", "`auto` (lock where the JVM and the OS allow it, else touch), `lock` (mlock; refused at start in words when the JVM or the OS limit forbids it), `touch` (pre-touch at promotion, re-touch on a timer) or `off` (RESIDENT behaves as MAPPED). Health names the mode in force.", "restart"),
    ("resident.max-mb", "int", "Math.max(256, ramMb / 4)", "a quarter of the machine's RAM, at least 256", "the most RESIDENT bytes on this node; above it the oldest unpinned resident date is demoted to MAPPED and health is DEGRADED with the numbers.", "restart"),
    ("resident.retouch", "duration", '"60s"', "60s", "`touch` mode: how often the keeper re-reads the resident pages and measures how many are still in RAM (under 90 per cent is DEGRADED).", "restart"),
    ("disk.max-gb", "number", '"50"', "50", "the most the hot folder may hold (GB); `0` means no byte cap (the free-space floor still applies). The least recently used files go first.", "restart"),
    ("disk.min-free-pct", "int", "10", "10", "the free-space floor of the hot folder's disk (per cent).", "restart"),
    ("cleanup.grace", "duration", '"1d"', "1d", "age after which a file of a date outside the window is deleted (unless pinned or leased).", "restart"),
    ("cleanup.interval", "duration", '"1h"', "1h", "how often the clean-up sweep runs (it also runs at start).", "restart"),
    ("warmup.at", "time", '"06:00"', "06:00", "the daily warm-up time (local time of `warmup.zone`, plus up to 60 s of random delay per node); empty turns the clock trigger off.", "restart"),
    ("warmup.zone", "zone", '""', "empty: the business calendar's zone", "the zone of `warmup.at`.", "restart"),
    ("warmup.after-load", "boolean", "true", "true", "check and warm the window of a table when its load is ready.", "restart"),
    ("warmup.threads", "int", "2", "2", "how many entries warm-up builds at once (minimum-priority threads); a warm-up build does not start while a build a person waits for runs (it yields to people's questions).", "restart"),
    ("warmup.retry-after", "duration", '"1h"', "1h", "a date whose build failed is not built ahead again before this; its failure is named once in the log and in health until it is built or leaves the window. A person's request and Load in Admin build it at once.", "restart"),
    ("warmup.cluster-settle", "duration", '"10s"', "10s", "on a Drishti*net member: the warm-up waits until the node has joined, the members it joined with (seeds, members saved before a restart) are back and its list of members has stayed the same this long (at most 12 times this, at least 2 minutes), so a target that builds each date on one member (VaR's window) knows which dates are its own; each later change of members, once settled, rolls every window again (the dates of a member that left are built by the member they fall to). `0` builds at once.", "restart"),
    ("freshness.interval", "duration", '"15m"', "15m", "how often every hot entry's day stamps are compared with the store's; `0` leaves only the load events. A changed entry is rebuilt and swapped; health is DEGRADED after two missed checks.", "restart"),
    ("strict-scopes", "boolean", "false", "false", "on: a hot book read with no reader scope is refused; off: it is counted (`drishti.hot.unscoped-reads`), warned once per call site, and health is DEGRADED. Tests and drill servers run with it on.", "restart"),
    ("target.<name>.enabled", "boolean", "", "true", "one target's own switch. `<name>` is the target as Admin → Caches → Hot memory lists it: `lake-<connector>-<kind>` for a table, `var` or `exposure` for a module's books. `false`: never kept hot (a table is read through the lake, a module's book goes with its last reader). `true` on a table: its window is warm from the first start, before anyone reads it. Wins over the module's and the node's settings.", "restart"),
    ("target.<name>.resident-dates", "int", "", "the module's, else `drishti.hot.resident-dates`", "K of this target.", "restart"),
    ("target.<name>.window-dates", "int", "", "the module's, else `drishti.hot.window-dates`", "N of this target; at least its `resident-dates`.", "restart"),
]
HOT_SOURCE_KEYS = [
    ("drishti.source.handover.flight", "string", "", "the Arrow Flight endpoint a worker is handed a ticket for (for example `grpc://host:port`); empty: no Flight hand-over."),
    ("drishti.source.handover.mapped", "boolean", "false", "true: a worker the host launched on the same machine may be given the mapped hot file of a date that is hot (and is not a time-travel read); otherwise a Flight ticket."),
    ("drishti.source.handover.ttl-seconds", "int", "60", "how long a hand-over ticket stays valid; it is bound to the caller and redeemed once."),
]


def problems_hot() -> list[str]:
    src = _HOT_CONFIG.read_text(encoding="utf-8")
    found = {k for k in re.findall(r'get, "([a-z.\-]+)"', src) if not k.endswith(".")}
    have = {k for k, *_ in HOT_KEYS if "<name>" not in k}
    out = [f"HotConfig.java reads `drishti.hot.{k}` but tools/settings_catalogue.py HOT_KEYS has no row for it" for k in sorted(found - have)]
    out += [f"HOT_KEYS has `drishti.hot.{k}` but HotConfig.java does not read it" for k in sorted(have - found)]
    for k, _t, lit, *_ in HOT_KEYS:
        if "<name>" not in k and lit and f'"{k}", {lit}' not in src:
            out.append(f"HOT_KEYS default of `drishti.hot.{k}` ({lit}) differs from HotConfig.java")
    handover = _HANDOVER.read_text(encoding="utf-8")
    out += [f"HOT_SOURCE_KEYS names `{k}` but LakeHandover.java does not" for k, *_ in HOT_SOURCE_KEYS if k not in handover]
    return out


def hot_lines() -> list[str]:
    env = lambda k: "`DRISHTI_HOT_" + re.sub(r"[^A-Za-z0-9]+", "_", k).upper().strip("_") + "`" if "<" not in k else ""
    head = ["| " + " | ".join(COLUMNS) + " |", "|" + "---|" * len(COLUMNS)]       # the one row shape of the page (COLUMNS)
    out = list(head)
    for k, t, _lit, shown, meaning, change in HOT_KEYS:
        d = shown if shown.startswith("`") else _code(shown) if " " not in shown else _text(shown)
        out.append(f"| `drishti.hot.{k}` | {t} | {d} | {env(k)} | server (each node its own) | {_text(meaning)} | {change} |  | admin |")
    out += ["", "The hand-over settings of the one lake source plugin (the data a Python or Flight worker is given, "
            "[INTEGRATION_GUIDE.md](../guides/INTEGRATION_GUIDE.md)):", ""] + head
    out += [f"| `{k}` | {t} | {_code(d) if d else "empty"} |  | server (a Java system property, -D) | {_text(m)} | restart |  | admin |" for k, t, d, m in HOT_SOURCE_KEYS]
    return out


def render(rows: list[Row], env: list[dict]) -> str:
    counts = {a.id: sum(1 for r in rows if r.area == a.id) for a in AREAS}
    out = [BEGIN, "", "## Every setting", "",
           f"Every key of every kind: {len(rows):,} settings in {len(AREAS)} areas, and {len(env)} environment variables. Each row has the "
           "same shape: the key, its type, its default (*none*: no default, the setting is off or unset until given; *empty*: an empty "
           "value), the environment variable that sets it, what it applies to, its meaning, whether a change needs a restart or is "
           "picked up live, and the release that added it (blank: before 2.6). Generated by `tools/settings_catalogue.py` from the "
           "files themselves, each meaning the file's own comment; `--check` fails the drill when a key has no meaning or the page is "
           "out of date. The console shows this page searchable at Help → Configuration (`/help/configuration`), with the values in "
           "effect for an administrator.", "",
           f"Every setting has a **tier** (the last column; Admin → Configuration shows them by tier): " + ", ".join(
               f"**{t}** {sum(1 for r in rows if r.tier == t):,}" for t in TIERS) + ". *Everyday* is what a business lead changes (the lenses, "
           "the VaR and exposure confidences, the scenario window, the feature switches); *admin* is what an operator sets; *expert* is "
           "performance and internals. The tiers are kept in `tools/settings_schemas.yaml` (`tiers`), one place.", "",
           "| Area | Settings |", "|---|---|"]
    out += [f"| [{a.title}](#{_slug(a.title)}) | {counts[a.id]:,} |" for a in AREAS]
    out += ["| [Environment variable index](#environment-variable-index) | " + f"{len(env)} |", "",
            "Sutras' own configuration keys (the server's `drishti.rachana.*`, `drishti.governance.*` and `drishti.ui-kit.*`, the console's "
            "`views.refresh_min_seconds`) are rows of the server and console tables below; the Sutra grammar itself is "
            "[RACHANA_REFERENCE.md](../guides/RACHANA_REFERENCE.md).", ""]
    for a in AREAS:
        mine = [r for r in rows if r.area == a.id]
        out += [f"### {a.title}", "", a.intro, ""]
        groups: dict[str, list[Row]] = {}
        for r in mine:
            groups.setdefault(r.group, []).append(r)
        for g, rs in groups.items():
            if g:
                out += [f"#### {g if ('`' in g or ' ' in g) else _code(g)}", ""]
            out += _table(rs) + [""]
    out += ["### Hot memory: `drishti.hot.*`", "",
            "The hot memory ([OPERATIONS_GUIDE.md section 7.7](../guides/OPERATIONS_GUIDE.md#77-hot-memory-resident-mapped-and-cold-dates)) "
            "keeps the newest business dates of the lake tables, and each module's own files (a risk module's measures), as one mapped file per date. "
            "The keys are read by `HotConfig` with their defaults in code, so they are rows of this table and not of `application.yaml`; "
            "set them in `application.local.yaml`, the environment (the key in upper case with `_`: `drishti.hot.window-dates` is "
            "`DRISHTI_HOT_WINDOW_DATES`) or on the command line. A key an old release used is in [Old hot memory keys](#old-hot-memory-keys).", ""]
    out += hot_lines() + [""]
    aliases = hot_alias_lines()
    out += ["### Old hot memory keys", "",
            "The per-module hot-file keys were replaced by the one `drishti.hot.*` set. While the window lasts a *mapped* old key still "
            "takes effect (the server logs a warning naming the new key); an *ignored* key has no effect, because the hot memory does the "
            "job itself. The retired keys stop being read in the release named.", "",
            "| Old key | Old environment variable | What happens | New key | Removed in | Note |", "|---|---|---|---|---|---|"] + aliases + [""]
    out += ["### Environment variable index", "",
            "Every environment variable a source names (`${NAME:default}`) or the code reads, and what it sets. Any server key can also be "
            "set by Spring's relaxed name (`DRISHTI_HISTORY_MAXDAYS` is `drishti.history.max-days`) and any console key by "
            "`DRISHTI_CONSOLE__SECTION__KEY` ([Two kinds of environment variable](#two-kinds-of-environment-variable)).", "",
            "| Variable | Sets | Default | Read by | Meaning |", "|---|---|---|---|---|"]
    for e in env:
        d = e["default"]
        dcell = "none" if d is None else ("empty" if d == "" else _code(str(d)))
        sets = ", ".join(_text(s[1:]) if s.startswith("~") else _code(s.split(" (")[0]) + (" (" + s.split(" (", 1)[1] if " (" in s else "")
                         for s in e["sets"][:4]) + (" …" if len(e["sets"]) > 4 else "")
        out.append(f"| {_code(e['name'])} | {sets} | {dcell} | {', '.join(sorted(e['by']))} | {_text(e['meaning'])} |")
    out += ["", END]
    return "\n".join(out) + "\n"


def _slug(title: str) -> str:
    s = title.strip().lower()
    s = re.sub(r"[^\w\- ]", "", s)
    return s.replace(" ", "-")


# ---- check, write ----------------------------------------------------------------------------------------------------------------

def problems(rows: list[Row], env_problems: list[str], schema_problems: list[str]) -> list[str]:
    out = list(schema_problems) + list(env_problems) + problems_hot()
    for r in rows:
        if not r.meaning:
            out.append(f"{r.file}:{r.line}: `{r.key}` has no meaning: write a comment for it in the source")
        if r.default is None and r.type == "boolean" and r.area == "connectors":
            out.append(f"{r.file}: `{r.key}` (boolean) has no default")
        if r.area == "packs" and r.default is None and r.type == "boolean":
            out.append(f"{r.file}: `{r.key}` (boolean) has no default")
    seen = {}
    for r in rows:
        k = (r.area, r.group, r.key)
        if k in seen:
            out.append(f"{r.file}: `{r.key}` appears twice in {r.area} / {r.group}")
        seen[k] = r
    return out


# ---- tiers ----------------------------------------------------------------------------------------------------------------------

def assign_tiers(rows: list[Row]) -> list[str]:
    """Each row's tier from settings_schemas.yaml ``tiers`` (the one home): everyday by area:key, expert by pattern in the areas
    expert-in names, else the area's own. Problems: an area with no tier, an everyday key or expert pattern that matches nothing."""
    import fnmatch
    spec = schemas().get("tiers") or {}
    everyday = {str(k) for k in spec.get("everyday") or []}
    expert = [str(p).lower() for p in spec.get("expert") or []]
    expert_in = {str(a) for a in spec.get("expert-in") or []}
    by_area = {str(k): str(v) for k, v in (spec.get("areas") or {}).items()}
    used_keys: set[str] = set()
    used_patterns: set[str] = set()
    out = []
    for r in rows:
        k = f"{r.area}:{r.key}"
        hit = next((p for p in expert if r.area in expert_in and fnmatch.fnmatchcase(r.key.lower(), p)), None)
        if r.area in expert_in:
            used_patterns |= {p for p in expert if fnmatch.fnmatchcase(r.key.lower(), p)}
        if k in everyday:
            r.tier = "everyday"
            used_keys.add(k)
        elif hit:
            r.tier = "expert"
        else:
            r.tier = by_area.get(r.area, "")
        if r.tier not in TIERS:
            out.append(f"{r.file}: `{r.key}` has no tier: give the area {r.area} one under tiers.areas in tools/settings_schemas.yaml")
    out += [f"tools/settings_schemas.yaml tiers.everyday: {k} is no setting" for k in sorted(everyday - used_keys)]
    out += [f"tools/settings_schemas.yaml tiers.expert: {p} matches no setting" for p in expert if p not in used_patterns]
    return out


def build() -> tuple[str, list[str]]:
    rows, schema_problems = all_rows()
    schema_problems = schema_problems + assign_tiers(rows)
    env, env_problems = env_index(rows)
    return render(rows, env), problems(rows, env_problems, schema_problems)


def splice(doc: str, block: str) -> str:
    if BEGIN in doc and END in doc:
        start = doc.index(BEGIN)
        end = doc.index(END) + len(END) + 1
        return doc[:start] + block + doc[end:]
    marker = "\n---\n\n*Copyright"
    at = doc.rfind(marker)
    return (doc[:at] + "\n" + block + doc[at:]) if at >= 0 else doc.rstrip("\n") + "\n\n" + block


def main(argv: list[str]) -> int:
    p = argparse.ArgumentParser(description="Write or check the generated settings of docs/admin/CONFIGURATION.md.")
    p.add_argument("--check", action="store_true", help="fail on a key without a meaning, an unindexed variable or a stale document")
    p.add_argument("--missing", action="store_true", help="list what --check would fail on, without writing")
    args = p.parse_args(argv)
    block, found = build()
    doc = DOC.read_text(encoding="utf-8")
    new = splice(doc, block)
    if args.missing:
        print("\n".join(found) or "nothing missing")
        return 1 if found else 0
    if args.check:
        if new != doc:
            found.append(f"{_rel(DOC)} is stale: run python3 tools/settings_catalogue.py")
        if found:
            print("\n".join(found), file=sys.stderr)
            return 1
        print(f"{_rel(DOC)} is current ({block.count(chr(10) + '| `')} rows)")
        return 0
    if found:
        print("\n".join(found), file=sys.stderr)
    DOC.write_text(new, encoding="utf-8")
    print(f"wrote {_rel(DOC)}" + (f" ({len(found)} problems)" if found else ""))
    return 1 if found else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
