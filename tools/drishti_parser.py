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

"""drishti.py's command tree (``tools/drishti.py``): every group, command and option, and the shared option groups (the server
connection, ``--json``, the Java tool). Kept apart from drishti.py so the commands and the tree each stay well under the 2,000-line cap;
``build_parser(h)`` is given drishti.py's module and binds each command to its ``cmd_*`` function there. The groups that live in their
own modules (``datacli.py``, ``pivotfncli.py``, ...) register themselves through ``register(...)`` as before."""
from __future__ import annotations

import argparse
import pathlib
import re


def server_parent(with_json: bool = True) -> argparse.ArgumentParser:
    p = argparse.ArgumentParser(add_help=False)
    g = p.add_argument_group("server connection")
    g.add_argument("--server", help="the server's base URL (default: DRISHTI_SERVER, then the settings file's console.backend.url or server.port; "
                   "nothing named: the command refuses, there is no default server)")
    g.add_argument("--token-file", help="a file holding the API token (default: the DRISHTI_TOKEN environment variable); never printed")
    g.add_argument("--user", help="the user name to send when the server has sign-in off (default: DRISHTI_USER)")
    g.add_argument("--timeout", type=float, default=60, help="seconds to wait for the server (default 60)")
    if with_json:
        p.add_argument("--json", action="store_true", help="machine-readable output")
    return p


def json_parent() -> argparse.ArgumentParser:
    p = argparse.ArgumentParser(add_help=False)
    p.add_argument("--json", action="store_true", help="machine-readable output")
    return p


def jvm_parent() -> argparse.ArgumentParser:
    p = argparse.ArgumentParser(add_help=False)
    g = p.add_argument_group("the Java tool")
    g.add_argument("--jar", help="the drishti-server exec jar (default: the newest drishti-server-*-exec.jar in <home>/lib, made by drishti.py build jar)")
    g.add_argument("--java", help="the java binary (default: drishti.java.home of --settings, DRISHTI_JAVA_HOME, then JAVA_HOME, then java on the PATH; Java 25)")
    return p


SUTRA_EXAMPLES = ("examples:\n  drishti.py sutra lint modules/banking/packs/market-risk --strict\n  drishti.py sutra test modules/banking/packs/market-risk --junit build/market-risk.xml\n"
                  "  drishti.py sutra shape samples/ --out build\n  drishti.py sutra design samples/ --kind ticket\n"
                  "Unknown options are passed to the Java tool. Exit codes as the Java tool: 0 ok, 1 problems, 2 usage.")


def build_setup_parser(h) -> argparse.ArgumentParser:
    """Only the launch groups (``setup``, ``build``, ``start``, ``stop``, ``status``): built from the standard library alone, so
    ``drishti.py setup`` runs on a Python that has not got PyYAML yet (the full parser loads tools that import it)."""
    ap = argparse.ArgumentParser(prog="drishti.py", formatter_class=argparse.RawDescriptionHelpFormatter)
    groups = ap.add_subparsers(dest="group", metavar="GROUP", required=True)

    def add(sub, name, func, help_, parents=(), epilog=None):
        p = sub.add_parser(name, help=help_, description=help_, parents=list(parents), epilog=epilog, formatter_class=argparse.RawDescriptionHelpFormatter)
        p.set_defaults(func=func)
        return p

    h.load_module("launchcli", "launch/launchcli.py").register(groups, add)
    return ap


def _version_key(text: str) -> tuple:
    return tuple((0, int(x)) if x.isdigit() else (1, x) for x in re.split(r"[.\-+]", text))


def installed_modules(root: pathlib.Path) -> list[tuple[str, pathlib.Path]]:
    """(id, folder or .dmod) of every module in a modules folder, one per id, the highest version: ``<id>/`` (a source checkout or an unpacked
    package), ``<id>/<version>/``, or ``<id>-<version>.dmod`` (what ``module install`` places; the server unpacks it at boot)."""
    found: dict[str, tuple[tuple, pathlib.Path]] = {}
    for p in sorted(root.iterdir()) if root.is_dir() else []:
        if p.name.startswith("."):
            continue
        if p.is_dir() and (p / "module.yaml").is_file():
            found[p.name] = ((1, ()), p)                                   # a folder wins over a package of the same id
        elif p.is_dir():
            vs = sorted((v for v in p.iterdir() if (v / "module.yaml").is_file()), key=lambda v: _version_key(v.name))
            if vs:
                found[p.name] = ((1, ()), vs[-1])
        elif p.suffix == ".dmod" and (m := re.fullmatch(r"(.+?)-(\d[^/]*)\.dmod", p.name)):
            if m.group(1) not in found or (found[m.group(1)][0][0] == 0 and found[m.group(1)][0][1] < _version_key(m.group(2))):
                found[m.group(1)] = ((0, _version_key(m.group(2))), p)
    return [(i, f) for i, (_, f) in sorted(found.items())]


def module_cli_files(h) -> list[tuple[str, pathlib.Path, str | None]]:
    """(import name, folder or .dmod, path inside it) of every command file the installed modules declare: ``cli: [cli/xcli.py]`` in a module's
    module.yaml, a path inside the module. The modules folder is ``$DRISHTI_MODULES_HOME`` else ``<Drishti folder>/modules``. A module with no
    ``cli:`` adds nothing, and the framework names none."""
    import os
    import zipfile
    try:
        import yaml
    except ModuleNotFoundError:                                  # no PyYAML: the commands of the framework alone (setup says what is missing)
        return []
    out = []
    folders = [pathlib.Path(x.strip()) for x in (os.environ.get("DRISHTI_MODULES_HOME") or "").split(",") if x.strip()] or [h.ROOT / "modules"]
    for mid, where in [m for folder in folders for m in installed_modules(folder)]:
        try:
            if where.is_dir():
                declared = (yaml.safe_load((where / "module.yaml").read_text(encoding="utf-8")) or {}).get("cli") or []
                have = {r for r in map(str, declared) if (where / r).resolve().is_file() and where.resolve() in (where / r).resolve().parents}
            else:
                with zipfile.ZipFile(where) as z:
                    declared = (yaml.safe_load(z.read("module.yaml").decode("utf-8")) or {}).get("cli") or []
                    have = {r for r in map(str, declared) if r in z.namelist()}
        except (OSError, KeyError, zipfile.BadZipFile, yaml.YAMLError):
            continue
        for rel in map(str, declared):
            if rel in have and rel.endswith(".py"):
                out.append((f"modcli_{mid}_{pathlib.PurePosixPath(rel).stem}".replace("-", "_"), where, rel))
    return out


def load_module_cli(h, name: str, where: pathlib.Path, rel: str):
    """Imports a module's command file from its folder or straight out of its .dmod (no extraction, no files written)."""
    import sys
    import types
    import zipfile
    if where.is_dir():
        return h.load_module(name, str(where / rel))
    if name in sys.modules:
        return sys.modules[name]
    with zipfile.ZipFile(where) as z:
        source = z.read(rel).decode("utf-8")
    mod = types.ModuleType(name)
    mod.__file__ = f"{where}!/{rel}"
    sys.modules[name] = mod
    sys.path.insert(0, str(h.TOOLS))                          # the tools' own libraries (clitable ...), as for every command file
    try:
        exec(compile(source, mod.__file__, "exec"), mod.__dict__)
    finally:
        sys.path.remove(str(h.TOOLS))
    return mod


def build_parser(h) -> argparse.ArgumentParser:
    """The whole command line: every group, command and option (``drishti.py --help``); ``h`` is drishti.py's module (its commands,
    its Api, its errors and helpers)."""
    Api, ApiError, CliError, say_json, load_module, sutragen = h.Api, h.ApiError, h.CliError, h.say_json, h.load_module, h.sutragen
    busy_wait, problem_error, load_date, q, LOADERS = h.busy_wait, h.problem_error, h.load_date, h.q, h.LOADERS
    ap = argparse.ArgumentParser(prog="drishti.py", description=h.__doc__.split("\n\n")[0], epilog=h.__doc__.split("\n\n", 1)[1],
                                 formatter_class=argparse.RawDescriptionHelpFormatter)
    groups = ap.add_subparsers(dest="group", metavar="GROUP", required=True)
    srv, jvm, js = server_parent(), jvm_parent(), json_parent()
    PFJ, IJ, SG = load_module("pack_from_jsonl", "packgen/pack_from_jsonl.py"), load_module("ingest_jsonl", "ingest_jsonl.py"), sutragen()

    def group(name, help_):
        g = groups.add_parser(name, help=help_, description=help_, formatter_class=argparse.RawDescriptionHelpFormatter)
        return g.add_subparsers(dest="cmd", metavar="COMMAND", required=True)

    def add(sub, name, func, help_, parents=(), epilog=None):
        p = sub.add_parser(name, help=help_, description=help_, parents=list(parents), epilog=epilog, formatter_class=argparse.RawDescriptionHelpFormatter)
        p.set_defaults(func=func)
        return p

    # sutra ------------------------------------------------------------------------------------------------
    s = group("sutra", "The Sutra tool: shape, design, lint, test, preview (Java) and gen (one Sutra per group of JSON Lines)")
    for name, what, paths in (("shape", "infer the shape (JSON Schema) of JSON samples", "samples.json or a folder"),
                              ("design", "draft a Sutra from samples (--each: one per subfolder)", "samples.json, a folder, or with --each a folder of folders"),
                              ("lint", "parse and check every Sutra of a pack or file (--strict: help warnings DRS-2045..2047 fail)", "a pack folder or .sutra.yaml"),
                              ("test", "render each Sutra against its tests/ samples and check expect.yaml", "a pack folder or .sutra.yaml"),
                              ("preview", "render samples; --out writes HTML snapshots", "a pack folder or .sutra.yaml")):
        p = add(s, name, h.cmd_sutra, f"sutra {name}: {what}", [jvm], SUTRA_EXAMPLES)
        p.set_defaults(sutra_cmd=name)
        p.add_argument("paths", nargs="*", metavar="PATH", help=paths)
        p.add_argument("--out", help="write results (and for design, the Sutra) here")
        p.add_argument("--junit", help="write a JUnit XML report to this file")
        p.add_argument("--strict", action="store_true", help="lint: help warnings (DRS-2045 to 2047) fail the run")
        p.add_argument("--samples", help="JSON samples to use instead of the pack's tests/ folder or the Sutra's sibling .json")
        p.add_argument("--kind", help="design: the kind to name the Sutra for")
        p.add_argument("--each", action="store_true", help="design: one Sutra per subfolder of .json samples")
        if name == "design":
            load_module("schemapack", "schemapack.py").add_schema_arguments(p)
            p.add_argument("--key", help="with --schema: the id field, FIELD or kind=FIELD,kind2=FIELD2 (default: from the schema)")
            p.add_argument("--date", help="with --schema: the business-date field, FIELD or kind=FIELD,...")
            p.add_argument("--match", help="with --schema: fields that split a kind into one Sutra per value (a,b or kind=a,b;kind2=c)")
            p.add_argument("--count", type=int, default=5, help="with --schema: samples per Sutra (default 5)")
    g = add(s, "gen", h.cmd_sutra_gen, "sutra gen: one Sutra per group of JSON Lines documents, with samples (tools/sutragen.py)", [],
            "example:\n  drishti.py sutra gen data/testdata/trades/endur --kind trade --key TRADE_ID --match PRODUCT_TYPE --out data/build/sutras")
    g.add_argument("inputs", type=pathlib.Path, nargs="+", help="folders of *.jsonl and/or single .jsonl files")
    SG.add_arguments(g)
    g.add_argument("--out", type=pathlib.Path, required=True, help="writes <out>/<kind>/<kind>-<slug>.v1.sutra.yaml and <out>/tests/<sutra>/cases.jsonl (one case a line)")
    g.add_argument("--tests-dir", type=pathlib.Path, help="put the samples here instead of <out>/tests")
    g.add_argument("--no-lint", action="store_true", help="do not run `sutra lint` on the result")

    # production -------------------------------------------------------------------------------------------
    pg = group("production", "Production: the engine pins and kit certificates a pinned-trust site needs")
    pp = add(pg, "profile", h.cmd_production_profile, "production profile: write the version and SHA-384 pin of every installed engine (engine JARs and the Python engines of modules) "
             "into <site>/engines/<id>.yaml, copy each kit certificate beside its JAR (Python engines: into <site>/engines/), then check them the way the server does and name each engine that would be blocked, and why", [],
             "examples:\n  drishti.py production profile --site /etc/drishti --kit drishti-risk/java/target/kit --module dist/price-0.2.0.dmod\n"
             "  drishti.py production profile --site /etc/drishti --check\n"
             "Run it again at every upgrade: a new release carries new JARs and digests. The server prints one BLOCKED line for each blocked engine at start-up.\n"
             "exit: 0 every engine pinned and certified, 1 an engine would be blocked, 2 usage")
    pp.add_argument("--site", required=True, help="the site settings folder (the pins go to <site>/engines/<id>.yaml)")
    pp.add_argument("--home", help="the Drishti folder (default: this one); its lib/engines is the engine folder")
    pp.add_argument("--engines", action="append", help="an engine folder instead of <home>/lib/engines (repeatable)")
    pp.add_argument("--kit", action="append", default=[], help="a folder to search for <jar name>.certificate.json (the engine build's target/kit); repeatable")
    pp.add_argument("--module", action="append", default=[], help="a module .dmod or folder whose Python engines are pinned (repeatable)")
    pp.add_argument("--kit-major", help="also require this kit major in each JAR certificate (the tck field)")
    pp.add_argument("--check", action="store_true", help="write nothing: check the pins already there")
    pp.add_argument("--json", action="store_true", help="the verdict as JSON")

    # module -----------------------------------------------------------------------------------------------
    mg = group("module", "Modules: pack a folder into a reproducible .dmod, verify a package and run the conformance checks C1-C19, inspect one; run one module alone (the server jar's own packer and verifier)")
    mp = add(mg, "pack", h.cmd_module, "module pack: a module folder (module.yaml at its root) -> <out>/<id>-<version>.dmod, the same bytes on every run, plus its .sha256; "
             "the one packer, inside the server jar in <Drishti folder>/lib", [],
             "examples:\n  drishti.py module pack modules/trading\n  drishti.py module pack build/greet --jar build/libs/greet.jar --out dist\n"
             "exit: 0 done, 1 refused (the reason in one line), 2 usage")
    mp.set_defaults(module_cmd="pack")
    mp.add_argument("path", type=pathlib.Path, help="the module folder (module.yaml at its root)")
    mp.add_argument("--jar", action="append", default=[], type=pathlib.Path, dest="jars",
                    help="a jar of the module (repeatable): placed by the names module.yaml gives; the first unnamed one is the module's own")
    mp.add_argument("--out", type=pathlib.Path, help="the folder the .dmod is written to (default: <module>/target/dmod)")
    mp.add_argument("--kernel-build", help="the kernel build to stamp in a first-party module (default: the build of the server jar that packs)")
    mp.add_argument("--kernel-jar", type=pathlib.Path, help="the server jar whose build is stamped (instead of --kernel-build)")
    for name, what in (("verify", "the package rules and API ranges of a .dmod (or --manifest-only for a folder); --conformance adds the checks C1-C19; exit 1 when one fails"),
                       ("check", "module verify --conformance: the conformance checks C1-C19 on a .dmod"),
                       ("inspect", "what a .dmod or a module folder is and holds; the hash list's verdict"),
                       ("kit", "the engine kit on the module's Python engines (engines.python): every case, the laws, one certificate an engine"),
                       ("visual", "add a visual kind (an Elements extension) to a module folder")):
        mp = add(mg, name, h.cmd_module, f"module {name}: {what}", [],
                 "examples:\n  drishti.py module verify dist/greet-0.1.0.dmod --conformance --project .\n  drishti.py module inspect dist/greet-0.1.0.dmod\n"
                 "Runs the verifier inside the server jar in <Drishti folder>/lib (python tools/drishti.py build jar makes it).\n"
                 "exit: 0 done, 1 a check failed or the module was refused, 2 usage")
        mp.set_defaults(module_cmd=name)
        mp.add_argument("path", help="a module folder (module.yaml at its root) or a .dmod")
        mp.add_argument("--jar", help="the server's exec jar (default: the newest in <Drishti folder>/lib)")
        mp.add_argument("--java", help="the java binary (default: drishti.java.home of --settings, DRISHTI_JAVA_HOME, then JAVA_HOME, then java on the PATH; Java 25)")
        if name in ("verify", "check"):
            mp.add_argument("--project", help="the project folder, whose Java sources C10 reads for licence headers")
            mp.add_argument("--with", dest="with_modules", action="append", default=[], metavar="DMOD",
                            help="a module this one requires (repeatable): installed beside it for the runtime checks")
            mp.add_argument("--modules-path", dest="modules_path", action="append", default=[], metavar="FOLDER[,FOLDER]",
                            help="folders to look for the modules this one requires in (repeatable; the list form of drishti.modules.home): a required module found nowhere fails the checks, naming it")
            mp.add_argument("--first-party", help="the first-party list to verify against (default: the server jar's own)")
            mp.add_argument("--kernel-build", help="the kernel build to check against (default: the server jar's own)")
        if name == "verify":
            mp.add_argument("--conformance", action="store_true", help="also run the conformance checks C1-C19")
            mp.add_argument("--manifest-only", action="store_true", help="a folder: only its manifest, against --id and --version")
            mp.add_argument("--id", dest="module_id", help="with --manifest-only: the project's module id")
            mp.add_argument("--version", dest="module_version", help="with --manifest-only: the project's version")
            mp.add_argument("--json", action="store_true", help="the verdict as JSON")
        if name == "inspect":
            mp.add_argument("--first-party", help="the first-party list to verify against")
            mp.add_argument("--kernel-build", help="the kernel build to check against")
        if name == "kit":
            mp.add_argument("--cases", help="the folder of kit cases (default: tests/kit of the module folder; a .dmod holds none)")
            mp.add_argument("--id", dest="module_id", help="one engine (default: all)")
            mp.add_argument("--out", help="where the results and certificates go (default: target/kit of the module folder)")
        if name == "visual":
            mp.add_argument("--id", dest="module_id", required=True, help="the module's id")
            mp.add_argument("--name", required=True, help="the kind's name (lower-case, digits, -)")
            mp.add_argument("--title", help="the visual's title")
    load_module("modulecli", "modulecli.py").register(h, mg, add, srv, js)   # run

    # pack -------------------------------------------------------------------------------------------------
    k = group("pack", "Packs: generate from JSON Lines, check in CI, find missing help text, publish and install")
    pn = add(k, "new", h.cmd_pack_new, "pack new: JSON Lines (files or folders, .jsonl/.jsonl.gz/.ndjson) -> a content module: every record read, "
             "one Sutra per --match combination, a binding, a checked .dmod, --deploy",
             [load_module("module_from_jsonl", "packgen/module_from_jsonl.py").build_parser(add_help=False), server_parent(with_json=False)],
             "examples:\n  drishti.py pack new data/incoming --name otc-trades --kind trade --key TRADE_ID --match PRODUCT_TYPE,SOURCE_SYSTEM --date BUSINESS_DATE --dry-run\n"
             "  drishti.py pack new data/incoming --name otc-trades --kind trade --load --deploy\n"
             "Bulk, unattended: docs/guides/CLI_REFERENCE.md, pack new (a folder of files -> modules).")
    pm = add(k, "make", h.cmd_pack_make, "pack make: ONE folder to deploy from JSON Lines: pack, Delta data, bundle, server config, run scripts and README.txt (tools/packmake.py)", [],
             "example:\n  drishti.py pack make data/testdata/trades/endur/trade_endur.2026-07-08.jsonl.gz --kind trade --match PRODUCT_TYPE --name my-bank --out data/build/my-bank\n"
             "Chooses --key and --date itself when you do not (and says why), then runs pack check and pack verify.")
    load_module("packmake", "packmake.py").add_arguments(pm)
    pc = add(k, "check", h.cmd_pack_check, "pack check: sutra lint + sutra test (with help coverage) on packs, for CI", [jvm, js],
             "examples:\n  drishti.py pack check config/packs/my-bank --strict --junit build/reports\n  drishti.py pack check config/packs/a config/packs/b --json\n"
             "exit: 0 all passed, 1 any failure, 2 usage")
    pc.add_argument("packs", nargs="+", metavar="PACK", help="pack folder(s)")
    pc.add_argument("--strict", action="store_true", help="help warnings (DRS-2045 to 2047: a shown field without glossary text) fail the run")
    pc.add_argument("--junit", metavar="DIR", help="write DIR/<pack>-lint.xml and DIR/<pack>-test.xml")
    pc.add_argument("--tail", type=int, default=8, help="lines of each step's output to show (default 8; 0 none)")
    pa = add(k, "about-check", h.cmd_pack_about_check, "pack about-check: fields the Sutras show that config/about.yaml does not explain (DRS-2047), and TODO placeholders", [jvm, js],
             "Runs `sutra lint` and lists its help warnings per Sutra. Exit 1 when any field is unexplained (with --strict, TODO placeholders count too).")
    pa.add_argument("packs", nargs="+", metavar="PACK")
    pa.add_argument("--strict", action="store_true", help="placeholder 'TODO' texts in config/about.yaml count as gaps too")
    pp = add(k, "publish", h.cmd_pack_publish, "pack publish: sign a pack and add it to a registry folder (tools/packreg)", [js],
             "example:\n  drishti.py pack publish config/packs/my-bank --registry /srv/registry --key keys/me.pem --publisher me")
    pp.add_argument("pack")
    pp.add_argument("--registry", required=True)
    pp.add_argument("--key", required=True, help="the private key (make one with `pack keygen`)")
    pp.add_argument("--publisher", required=True)
    pg = add(k, "keygen", h.cmd_pack_keygen, "pack keygen: make a signing key (needs openssl)")
    pg.add_argument("--out", required=True)
    pb = add(k, "bundle", h.cmd_pack_bundle, "pack bundle: make a versioned, checksummed <name>-<version>.tar.gz (+ .sha256, MANIFEST) to copy to servers", [jvm],
             "Runs `pack check` first (--no-check to skip). The archive is reproducible: the same content gives the same bytes.\n"
             "example:\n  drishti.py pack bundle config/packs/my-bank --out dist\nGuide: docs/guides/OPERATIONS_GUIDE.md")
    pb.add_argument("pack")
    pb.add_argument("--out", metavar="DIR", help="where to write the bundle (default <Drishti folder>/dist)")
    pb.add_argument("--requires-server", metavar="VERSION", help="the minimum server version recorded in the manifest (default: this checkout's version)")
    pb.add_argument("--no-check", action="store_true", help="do not run lint/test before bundling")
    pb.add_argument("--json", action="store_true", help="print the result as JSON")
    vparent = argparse.ArgumentParser(add_help=False)
    vparent.add_argument("--no-sutra", action="store_true", help="skip `sutra lint` and `sutra test` (no Java needed: checksums, schema and server version only)")
    vparent.add_argument("--strict", action="store_true", help="lint: help warnings fail the run")
    vparent.add_argument("--server-version", metavar="V", help="the target server's version (default: this checkout's); a bundle that needs a newer one fails")
    vparent.add_argument("--json", action="store_true", help="print the report as JSON")
    pv = add(k, "verify", h.cmd_pack_verify, "pack verify: check a bundle or pack folder offline (checksums, schema, sutra lint/test, server version); or --registry for a registry's signatures",
             [jvm, vparent], "examples:\n  drishti.py pack verify dist/my-bank-1.2.0.tar.gz\n  drishti.py pack verify config/packs/my-bank --no-sutra\n"
             "  drishti.py pack verify --registry /srv/registry --publisher me --public-key keys/me.pub")
    pv.add_argument("source", nargs="?", metavar="BUNDLE|FOLDER")
    pv.add_argument("--registry")
    pv.add_argument("--publisher")
    pv.add_argument("--public-key")
    pd = add(k, "deploy", h.cmd_pack_deploy, "pack deploy: verify, then copy a bundle or folder into a packs folder atomically, keeping the previous version (no server API)",
             [jvm, vparent], "example:\n  drishti.py pack deploy dist/my-bank-1.2.0.tar.gz --to /opt/drishti/packs --backup /opt/drishti/backups\n"
             "It never calls a running server, but a server that watches its packs folder checks the copied pack and loads it by itself (BUILD_GUIDE.md, Live reload); Admin > Packs > Load does it at once, DRISHTI_PACKS keeps it for every start.")
    pd.add_argument("source", metavar="BUNDLE|FOLDER")
    pd.add_argument("--to", required=True, metavar="DIR", help="the server's packs folder (DRISHTI_PACKS_DIR) or drishti.packs.installed-dir")
    pd.add_argument("--backup", metavar="DIR", help="keep the replaced version here (default DIR/previous-versions under --to)")
    pd.add_argument("--dry-run", action="store_true", help="verify and show what would change; copy nothing")
    pr_ = add(k, "rollback", h.cmd_pack_rollback, "pack rollback: put back the newest (or --version) backup of a pack; the version it replaces is kept too",
              epilog="example:\n  drishti.py pack rollback my-bank --to /opt/drishti/packs --backup /opt/drishti/backups")
    pr_.add_argument("name")
    pr_.add_argument("--to", required=True, metavar="DIR")
    pr_.add_argument("--backup", metavar="DIR")
    pr_.add_argument("--version", help="restore this version rather than the newest backup")
    pr_.add_argument("--dry-run", action="store_true")
    pr_.add_argument("--json", action="store_true")
    pi = add(k, "install", h.cmd_pack_install, "pack install: install a registry pack on the running server (administrator), or --list the registry", [srv],
             "examples:\n  drishti.py pack install --list\n  drishti.py pack install my-bank 1.2.0")
    pi.add_argument("name", nargs="?")
    pi.add_argument("version", nargs="?")
    pi.add_argument("--list", action="store_true", help="show the registry's packs")

    # data -------------------------------------------------------------------------------------------------
    d = group("data", "Data: ingest your own JSON Lines into a lake or files store; load the demo data into any store")
    add(d, "ingest", h.cmd_data_ingest, "data ingest: write JSON Lines documents into a Delta lake or the File connector's layout (tools/ingest_jsonl.py)",
        [IJ.build_parser(add_help=False)], "examples:\n  drishti.py data ingest --from data/new --pack config/packs/my-bank --lake data/delta\n"
        "  drishti.py data ingest --from day1.jsonl --from day2.jsonl --pack config/packs/my-bank --store files --root data/files --dry-run")
    dl = add(d, "load", h.cmd_data_load, "data load: load the demo data (1,791 sample documents x 10 days, optionally a trade book) into a store "
             "(tools/storeload.py: the generators, then the store's loader from the server jar)", [jvm],
             epilog="examples:\n  drishti.py data load --store delta\n  drishti.py data load --store files --trades 10000 --days 3\n"
                    "  drishti.py data load --store postgres postgresql://localhost:5433/drishti/demo --trades 10000 --user u --password-env PG_PASSWORD\n"
                    "  drishti.py data load --store cassandra localhost:9042 datacenter1 --create --create-keyspace 1\n"
                    "Each store's own options (--keep-days, --ttl-days, --create, ...) are listed in tools/storeload.py and docs/guides/CLI_REFERENCE.md; "
                    "the loader's heap is DRISHTI_LOADER_HEAP (default 4g). Keep local runs small (10,000 trades); see modules/banking/guides/BANK_DATA_GUIDE.md section 9.")
    dl.add_argument("--store", required=True, choices=LOADERS)
    dl.add_argument("target", nargs="*", help="the store's root, URL or database (its default when omitted; mongodb takes a URI and a database, "
                                                "aerospike a root aerospike://host:port/namespace, cassandra contact points and a datacenter)")
    dl.add_argument("--trades", type=int, help="also generate a trade book of this many trades a day")
    dl.add_argument("--days", type=int, help="business days the book covers (default 3; redis 1)")
    dl.add_argument("--dry-run", action="store_true", help="print the steps instead of running them")
    srv_d = server_parent()
    la = add(d, "landed", h.cmd_data_landed, "data landed: tell the server a batch has landed (or failed) so it refreshes, verifies, checks alerts and tells people (POST /api/v1/packs/{pack}/loads)",
             [srv_d], "examples:\n  drishti.py data landed --pack my-bank --kind trade --date 2026-10-06 --rows 48213 --rejected 12 --batch eod-1007\n"
             "  drishti.py data landed --pack my-bank --kind trade --date today --status failed --note 'copy stopped: disk full'\n"
             "Needs an administrator, or a personal token with the loads:write scope. Exit 1 when a ready load is not verified (the data is not readable for that date).")
    la.add_argument("--pack", required=True, help="the pack that owns the kind")
    la.add_argument("--kind", required=True, help="the entity kind that landed")
    la.add_argument("--date", required=True, help="the business date, yyyy-MM-dd (or today, yesterday)")
    la.add_argument("--status", choices=["ready", "failed"], default="ready", help="ready (default) or failed")
    la.add_argument("--rows", type=int, help="rows loaded")
    la.add_argument("--rejected", type=int, help="rows rejected")
    la.add_argument("--batch", help="the batch id; the same pack, kind, date and batch announced twice is recorded once")
    la.add_argument("--source", help="where it came from (a job or system name)")
    la.add_argument("--note", help="a short note (for a failed load: why)")
    load_module("datacli", "datacli.py").register(d, add, srv_d, {"Api": Api, "ApiError": ApiError, "CliError": CliError, "say_json": say_json,
                                                                  "load_date": load_date, "q": q, "problem_error": problem_error,
                                                                  "busy_wait": busy_wait})   # data get: Export data (EXPORT)
    load_module("declaredcli", "declaredcli.py").register(d, add, srv_d, {"Api": Api, "CliError": CliError, "say_json": say_json, "q": q})   # data roots|inspect|declare|tables|refresh|drop (preview)
    ls = add(d, "loads", h.cmd_data_loads, "data loads: the pack's load history and, with --expectations, what is due and its state (GET /api/v1/packs/{pack}/loads)",
             [srv_d], "examples:\n  drishti.py data loads --pack my-bank\n  drishti.py data loads --pack my-bank --kind trade --status failed --json")
    ls.add_argument("--pack", required=True)
    ls.add_argument("--kind")
    ls.add_argument("--date", help="only this business date (yyyy-MM-dd, today, yesterday)")
    ls.add_argument("--status", choices=["ready", "failed"])
    ls.add_argument("--limit", type=int, default=30, help="most loads listed (default 30)")
    ls.add_argument("--expectations", action="store_true", help="also list what the pack expects and today's state (on-time, late, missing ...)")

    load_module("authoring", "authoring.py").register(h, k, d, add, jvm, js, PFJ)   # data profile, pack regenerate|diff|catalogue|i18n

    # server -----------------------------------------------------------------------------------------------
    sv = group("server", "A running server over REST: health and pack management (administrator)")
    add(sv, "health", h.cmd_server_health, "server health: GET /api/v1/admin/health (exit 1 unless the status is UP)", [srv])
    sc = add(sv, "caches", h.cmd_server_caches, "server caches [purge NAME|all [--date D] [--cluster]] [--dates NAME]: list every cache, its dates, or purge", [srv])
    sc.add_argument("action", nargs="?", choices=["list", "purge"], default="list")
    sc.add_argument("name", nargs="?", help="the cache to purge: var.hot-files, a connector's name, engine, ... or all")
    sc.add_argument("--date", help="purge only this business date (YYYY-MM-DD)")
    sc.add_argument("--cluster", action="store_true", help="purge on every live member too (default: this server only)")
    sc.add_argument("--dates", metavar="NAME", help="list the business dates a cache holds")
    # hot -------------------------------------------------------------------------------------------------
    ht = group("hot", "The hot memory (HotMemory) over REST: status, window, load, pin, unpin, delete, schedules, health (administrator)")
    for act, what in (("status", "what is hot: entries by module, target, date, variant"), ("load", "warm a date now, or at --at"),
                      ("pin", "pin a date resident"), ("unpin", "release a pin"), ("delete", "delete hot entries (needs a filter or --all)"),
                      ("schedules", "the scheduled loads"), ("health", "the hot memory's health"),
                      ("window", "a target's window, newest first: built, building, failed (why, retried when), waiting, on request")):
        hp = add(ht, act, h.cmd_hot, f"hot {act}: {what}", [srv])
        hp.set_defaults(hot_cmd=act)
        if act in ("status", "delete"):
            hp.add_argument("--module")
            hp.add_argument("--variant")
        if act in ("status", "load", "pin", "unpin", "delete", "window"):
            hp.add_argument("--target", required=act in ("load", "pin", "unpin", "window"), help="the module's target: var, exposure, a lake table ...")
            if act != "window":
                hp.add_argument("--date", required=act in ("load", "pin", "unpin"), help="business date (YYYY-MM-DD)")
        if act == "load":
            hp.add_argument("--variant")
            hp.add_argument("--at", help="schedule the load at this instant (ISO-8601, UTC)")
        if act in ("load", "pin"):
            hp.add_argument("--tier", choices=["resident", "mapped"], default="resident" if act == "pin" else "mapped")
        if act == "delete":
            hp.add_argument("--all", action="store_true", help="delete everything hot")
    sp = sv.add_parser("packs", help="server packs list|load|unload|on|off", description="Pack management; load, unload, on and off need an administrator.")
    ps = sp.add_subparsers(dest="packs_cmd", metavar="ACTION", required=True)
    for act, what in (("list", "all packs: loaded, on, added from Admin, kinds"), ("load", "load a pack that is on disk (it takes effect at once, with no restart)"),
                      ("unload", "unload a pack an administrator loaded"), ("on", "turn a loaded pack on for users"), ("off", "turn a loaded pack off for users")):
        p = ps.add_parser(act, help=what, description=what, parents=[srv])
        p.set_defaults(func=h.cmd_server_packs)
        if act != "list":
            p.add_argument("name", help="the pack's name")
    load_module("serverpacks", "serverpacks.py").register(h, ps, srv)
    scm = sv.add_parser("commands", help="server commands list|off|on|history: Admin -> Functions (commands on or off for everyone, with a reason)",
                        description="Commands on or off for everyone (docs/guides/ADMIN_GUIDE.md). An administrator; a personal API token is refused "
                                    "(token-never): use it where sign-in is off, as --user, or use Admin -> Functions.")
    cms = scm.add_subparsers(dest="commands_cmd", metavar="ACTION", required=True)
    for act, what in (("list", "every command by pack: on or off, and what it does"), ("off", "turn commands (or, with --pack, packs) off for everyone"),
                      ("on", "turn commands (or, with --pack, packs) on again"), ("history", "the changes, newest first: who, when, why, on which server")):
        c = cms.add_parser(act, help=what, description=what, parents=[srv])
        c.set_defaults(func=h.cmd_server_commands)
        if act in ("on", "off"):
            c.add_argument("names", nargs="+", help="the commands' mnemonics (FRTB EQV), or the packs' names with --pack")
            c.add_argument("--pack", action="store_true", help="the names are packs, not commands")
            c.add_argument("--reason", help="why (kept in the audit log)")
        elif act == "list":
            c.add_argument("--off", action="store_true", help="only the commands that are off")
        else:
            c.add_argument("--limit", type=int, default=50, help="most changes listed (default 50)")

    # connector --------------------------------------------------------------------------------------------
    load_module("serverconnectors", "serverconnectors.py").register(h, group("connector", "Connectors over REST (Admin -> Connectors): list, get, apply a YAML file, test, enable, delete (administrator; a token needs packs:admin)"), add, srv)

    # net --------------------------------------------------------------------------------------------------
    ns = group("net", "Drishti*net's config/net/ folder: list, check, add a peer, set a setting (local files); members of a running server")
    load_module("servernet", "servernet.py").register(h, ns, add, srv, js)

    # design -----------------------------------------------------------------------------------------------
    ds = group("design", "Screen Designer designs over REST: create, edit, check, propose, ship (anyone may design; a proposal is decided in approvals)")
    for name, what in (("list", "your designs"), ("create", "a new design, from samples and/or a Sutra file"), ("get", "show a design (or its Sutra with --yaml / -o)"),
                       ("save", "replace the design's Sutra with a .sutra.yaml file (a new revision)"), ("check", "run the Sutra against every sample (exit 1 on problems)"),
                       ("propose", "send the design for review (or save it, when governance is off; decide it in approvals)"),
                       ("proposals", "list proposals"), ("export", "download the design as a pack-fragment zip"),
                       ("import", "import a pack-fragment zip as designs"), ("bind", "bind to, sync with or save to a file in your development directory"),
                       ("autodesign", "draft a Sutra from the samples"), ("delete", "delete a design")):
        p = add(ds, name, h.cmd_design, f"design {name}: {what}", [srv])
        p.set_defaults(design_cmd=name)
        if name in ("get", "save", "check", "propose", "export", "autodesign", "delete"):
            p.add_argument("id", help="the design's id (from `design list`)")
        if name == "bind":
            p.add_argument("id", nargs="?", help="the design's id (omit to show whether binding is on)")
            m = p.add_mutually_exclusive_group()
            m.add_argument("--file", help="bind to this file in your development directory (an existing file's text becomes the Sutra)")
            m.add_argument("--sync", action="store_true", help="read the bound file (an IDE edit becomes a step of the design)")
            m.add_argument("--save", action="store_true", help="write the Sutra to the bound file")
            m.add_argument("--unbind", action="store_true")
        if name == "create":
            p.add_argument("--name")
            p.add_argument("--kind")
            p.add_argument("--notes")
            p.add_argument("--base", help="start from a live Sutra: name@version")
            p.add_argument("--from-sutra", metavar="FILE", help="a .sutra.yaml to start from (the kind is read from it)")
            p.add_argument("--samples", nargs="+", metavar="PATH", help="JSON sample files or folders")
            p.add_argument("--autodesign", action="store_true", help="draft a Sutra from the samples afterwards")
        if name == "get":
            p.add_argument("--yaml", action="store_true", help="print only the Sutra text")
            p.add_argument("-o", "--out", help="write the Sutra text to this file")
        if name == "save":
            p.add_argument("file", help="the .sutra.yaml to store")
        if name == "propose":
            p.add_argument("--note", help="what changed, for the reviewer")
        if name == "export":
            p.add_argument("-o", "--out", help="the zip to write (default <id>-fragment.zip)")
        if name == "import":
            p.add_argument("file", help="a pack-fragment zip")
        if name == "proposals":
            p.add_argument("--status", help="pending, approved, rejected or withdrawn")

    # settings ---------------------------------------------------------------------------------------------
    st = group("settings", "Settings files")
    rn = add(st, "rename", h.cmd_settings_rename, "settings rename FILE [--write]: print a settings file with the old BI names (drishti.bi.*, bi.*, DRISHTI_BI_*) of the analytics, item, model and console settings renamed; --write replaces the file (the old one is kept as FILE.before-rename). Exit 1 when a line needs a hand edit (a nested bi: block, the retired bi.enabled)",
             epilog="examples:\n  drishti.py settings rename <settings-file>\n  drishti.py settings rename <settings-file> --write\nGuide: docs/guides/CLI_REFERENCE.md")
    rn.add_argument("file", help="the settings file (ini, properties, env file)")
    rn.add_argument("--write", action="store_true", help="replace the file with the renamed text")
    # gate -------------------------------------------------------------------------------------------------
    gt = group("gate", "The drill's gate in a lane: the checks that block a merge")
    gs = add(gt, "static", h.cmd_gate_static, "gate static [--only static|checks|docs]: run the static part of what `tools/drill.sh --gate` runs, in this checkout, no drill environment: the generated-content checks (licence headers, CONFIGURATION.md, contracts, API docs, every packgen make.py --check), every test marked static, and the console's docs and help tests. Run it before a merge; exit 1 names what failed",
             epilog="examples:\n  drishti.py gate static\n  drishti.py gate static --only checks\nNeeds the built server jar (build jar) and the sibling checkouts beside this folder (drishti-rachana, drishti-api, drishti-ai, drishti-platform-engines, drishti-tools). Guide: docs/guides/CLI_REFERENCE.md")
    gs.add_argument("--only", choices=("static", "checks", "docs"), help="one job of the gate: static (generated content), checks (tests marked static), docs (docs and help tests)")
    gs.add_argument("--logs", help="the folder for each part's log (default $TMPDIR/drishti-gate-static)")
    gs.add_argument("--workers", type=int, default=6, help="parts at once (default 6)")
    # docs -------------------------------------------------------------------------------------------------
    dc = group("docs", "Documentation tooling")
    ss = add(dc, "shots", h.cmd_docs_shots, "docs shots: regenerate the guides' screenshots (Playwright, scratch ports; tools/docs/screenshots.py)")
    ss.add_argument("--base", help="the console URL (default the scratch console)")
    ss.add_argument("--guide", help="one guide only")
    ss.add_argument("--only", help="comma list of picture-name fragments")
    ss.add_argument("--list", action="store_true", help="list the pictures")
    gn = add(dc, "generate", h.cmd_docs_generate, "docs generate [--check]: run EVERY documentation generator in order (settings, contracts, CSV formats, feeds, glossaries, pack/module/connector READMEs, launchers, guide data, Help map, corpus); --check writes nothing and fails naming each stale reference with its fix",
             epilog="examples:\n  drishti.py docs generate            # after changing a pack, setting, contract, mapping or registry\n  drishti.py docs generate --check    # what CI and the drill run\n"
                    "Needs the built server jar (build jar). Guide: docs/guides/CLI_REFERENCE.md")
    gn.add_argument("--check", action="store_true", help="write nothing; exit 1 naming every stale reference")
    gn.add_argument("--only", action="append", help="only the generators whose name contains this text (repeatable)")
    # smoke, doctor, view, completion ----------------------------------------------------------------------
    sm = add(sv, "smoke", h.cmd_server_smoke, "server smoke: health, packs loaded and enabled, no Sutra problems, then open sample views of every kind on the latest and an earlier date (exit 1 on any failure)", [srv],
             "examples:\n  drishti.py server smoke --server http://localhost:18480 --pack market-risk --ids 2 --dates 2\n  drishti.py server smoke --json > smoke.json\n"
             "Needs an administrator token for the pack list (the Admin pages' API); --kind K (repeatable) checks named kinds without it.")
    sm.add_argument("--pack", action="append", metavar="NAME", help="check this pack (repeatable; default every enabled pack)")
    sm.add_argument("--kind", action="append", metavar="KIND", help="also check this kind (repeatable)")
    sm.add_argument("--ids", type=int, default=3, metavar="N", help="sample ids per kind (default 3)")
    sm.add_argument("--dates", type=int, default=2, metavar="N", help="business dates to open each on: the latest, then earlier ones (default 2)")
    dr = groups.add_parser("doctor", help="doctor: is this machine ready (Java, jar, Python, directories, ports, and with --server the token)",
                           description="Green/yellow/red lines with a fix for each; exit 1 on any red. Nothing is changed or stopped.",
                           parents=[srv], formatter_class=argparse.RawDescriptionHelpFormatter, epilog="examples:\n  drishti.py doctor\n  drishti.py doctor --server http://localhost:18480 --token-file <token file>")
    dr.add_argument("--java", help="the java binary to check (default: drishti.java.home of --settings, DRISHTI_JAVA_HOME, then JAVA_HOME, then java on the PATH; Java 25)")
    dr.add_argument("--acceptance", action="store_true", help="the end-to-end check: the server and console up, sign in to the console as the "
                    "development administrator, then every check the release and the loaded modules declare (*.acceptance.yaml; exit 0 only when all pass)")
    dr.add_argument("--console", metavar="URL", help="--acceptance: the console (default http://127.0.0.1:<console.server.port of the settings files, else 17480>)")
    dr.add_argument("--wait", type=int, default=0, metavar="SECONDS", help="--acceptance: wait up to this long for the console to answer")
    dr.add_argument("--expect", action="append", default=[], metavar="CHECK=VALUE", help="--acceptance: a figure to find instead of the declared one, "
                    "by the name the check prints (e.g. 'about version=1.2.3'); repeatable")
    dr.add_argument("--lookup-probe", metavar="ID", help="with --server: fetch this ONE id through the live lookup (QUOTE-MSFT, NEWS-Bitcoin or kind/id), "
                    "on request only: the name leaves the site; without it the doctor checks the lookup without fetching anything")
    dr.set_defaults(func=h.cmd_doctor, cmd=None)
    do = groups.add_parser("doors", help="doors: open every door of every installed module (landing, Home, View as, layout, lens, menus, cards, words, "
                           "playgrounds) as the administrator, an ordinary role and a person with no role; exit 1 on any red",
                           description="The A-Z check of KERNEL_AND_MODULES.md, \"Doors\": a button, menu entry, command word or playground that does nothing is red. "
                           "The other two people are short-lived check accounts it makes and removes (needs DRISHTI_TOKEN_SECRET).",
                           formatter_class=argparse.RawDescriptionHelpFormatter,
                           epilog="examples:\n  drishti.py doors\n  drishti.py doors --console http://127.0.0.1:17480 --server http://127.0.0.1:18480 --json doors.json")
    do.add_argument("--console", metavar="URL", help="the console (default http://127.0.0.1:<console.server.port of the settings files, else 17480>)")
    do.add_argument("--server", metavar="URL", help="the server (default DRISHTI_SERVER, else http://127.0.0.1:<server.port, else 18480>)")
    do.add_argument("--role", default="", help="the ordinary role of the second person (default DRISHTI_DOORS_ROLE, else the first of risk-manager, market-risk, analyst, viewer)")
    do.add_argument("--measure", action="append", default=[], metavar="MEASURE", help="also open PLAY <MEASURE> (repeatable)")
    do.add_argument("--json", metavar="FILE", help="write the whole doors table here")
    do.set_defaults(func=h.cmd_doors, cmd=None)
    # bi (Rupaka phase 1) ------------------------------------------------------------------------------------
    bi = group("bi", "Business intelligence (Rupaka) over REST: workspaces and the catalogue, as the token's user sees them (a write needs the bi:write scope)")
    srv_b = server_parent()
    p_formula = bi.add_parser("formula", help="convert a measure formula to Rachana, naming what cannot be converted", parents=[srv_b],
                          description="bi formula: convert a measure formula to Rachana (the measures cookbook is in RACHANA_REFERENCE); prints what could not be converted",
                          epilog='examples:\n  drishti.py bi formula "CALCULATE(SUM(trades[MTM]), ALL(desks))"', formatter_class=argparse.RawDescriptionHelpFormatter)
    p_formula.add_argument("text", help="the formula, or Name = formula")
    p_formula.set_defaults(func=h.cmd_bi_formula)
    for noun, func, what in (("workspace", h.cmd_bi_workspace, "list the workspaces you belong to, or show one with its members and items"),
                             ("catalogue", h.cmd_bi_catalogue, "search the catalogue, show an item, or publish one")):
        sp_b = bi.add_parser(noun, help=f"bi {noun} " + ("list|get" if noun == "workspace" else "list|get|publish"), description=what)
        ab = sp_b.add_subparsers(dest="action", metavar="ACTION", required=True)
        for act in (("list", "get") if noun == "workspace" else ("list", "get", "publish")):
            p = ab.add_parser(act, help=f"bi {noun} {act}", description=f"bi {noun} {act}: " + {"list": ("the workspaces you may open" if noun == "workspace" else "published items you may open, certified first, then by --sort"), "get": "one in detail", "publish": "publish the draft as the next version (a member of its workspace; with review required, propose it in the page)"}[act],
                              parents=[srv_b], epilog=f"examples:\n  drishti.py bi {noun} {act}" + (" rates-desk" if act != "list" else ""), formatter_class=argparse.RawDescriptionHelpFormatter)
            p.set_defaults(func=func)
            if act != "list":
                p.add_argument("id", nargs="?", help="the workspace id (or 'me') / the item id")
            if noun == "catalogue" and act == "list":
                for flag in ("q", "kind", "workspace", "owner", "endorsement", "tag", "sort"):
                    p.add_argument("--" + flag, help=f"filter by {flag}" if flag != "sort" else "use (default), date or title")
                p.add_argument("--fresh", type=int, help="published within this many days")
                p.add_argument("--limit", type=int, default=50, help="most items listed (default 50)")
            if noun == "catalogue" and act == "get":
                p.add_argument("--body", action="store_true", help="also print the YAML body")
            if noun == "catalogue" and act == "publish":
                p.add_argument("--note", help="why this version")
    runs = load_module("biruns", "biruns.py")                                                                         # bi runs (2.6.7, ARCHITECTURE.md §28)
    load_module("bilang", "bilang.py").register(bi, srv_b, {"Api": Api, "CliError": CliError, "say_json": say_json, "runs": runs})   # bi expr, bi sql
    load_module("bimodel", "bimodel.py").register(bi, srv_b, {"Api": Api, "CliError": CliError, "say_json": say_json, "runs": runs})  # bi model, bi mq
    runs.register(bi, srv_b, {"Api": Api, "CliError": CliError, "say_json": say_json})
    load_module("biitem", "biitem.py").register(bi, srv_b, {"Api": Api, "CliError": CliError, "say_json": say_json})    # bi item, bi dataset
    load_module("bitransform", "bitransform.py").register(bi, srv_b, {"Api": Api, "CliError": CliError, "say_json": say_json})   # bi transform
    load_module("bistatement", "bistatement.py").register(bi, srv_b, {"Api": Api, "CliError": CliError, "say_json": say_json})   # bi statement (2.6.0)

    load_module("historycmd", "historycmd.py").register(groups, srv, {"Api": Api, "CliError": CliError, "say_json": say_json})   # history KIND ID (2.6.5)
    load_module("convertcmd", "convertcmd.py").register(groups, {})          # convert FILE: CSV, JSON array, .json folder -> JSONL (2.9.4)
    load_module("computecli", "computecli.py").register(groups, srv, {"Api": Api, "CliError": CliError, "say_json": say_json})   # compute run|cancel|event (2.8.0)
    load_module("changecli", "changecli.py").register(groups, srv, {"Api": Api, "CliError": CliError, "say_json": say_json})     # change propose|submit|list..., edits status (2.8.0)
    load_module("approvalscli", "approvalscli.py").register(groups, srv, {"Api": Api, "CliError": CliError, "say_json": say_json})   # approvals list|show|approve|reject|withdraw|ask (2.9.11.e)
    load_module("qualitycli", "qualitycli.py").register(groups, srv, {"Api": Api, "CliError": CliError, "say_json": say_json, "load_date": load_date})   # quality ..., issues ...
    play_ctx = {"Api": Api, "CliError": CliError, "say_json": say_json, "root": h.ROOT}
    for name, where, rel in module_cli_files(h):             # the command groups each INSTALLED module declares in its module.yaml (`cli:`), named by no one here
        load_module_cli(h, name, where, rel).register(groups, srv, play_ctx)
    load_module("pivotcli", "pivotcli.py").register(groups, srv, play_ctx)
    adm = load_module("capacitycli", "capacitycli.py").register(groups, srv, {"Api": Api, "CliError": CliError, "say_json": say_json})   # admin capacity (2.9.11)
    cl = group("cluster", "A cluster's operations: the rolling upgrade")
    ro = add(cl, "roll", lambda a, extra: load_module("rolling", "rolling.py").run(a), "cluster roll: upgrade a cluster one node at a time, no downtime (VMs or ECS): "
             "BI and data members, coordinators, shard owners zone by zone, consoles last", [],
             "examples:\n  drishti.py cluster roll --inventory cluster.yaml --version 2.9.7 --dry-run\n  drishti.py cluster roll --inventory cluster.yaml --version 2.9.7 --from var-3\n"
             "Guide: docs/guides/CLUSTER_GUIDE.md section 10.1; inventory example deploy/rolling.example.yaml")
    load_module("rolling", "rolling.py").add_arguments(ro)
    load_module("enginescli", "enginescli.py").register(sv, adm, srv, {"Api": Api, "CliError": CliError, "ApiError": ApiError, "say_json": say_json})   # server engines, admin engines (2.9.11)
    load_module("dataloadcli", "dataloadcli.py").register(groups, srv, {"Api": Api, "CliError": CliError, "ApiError": ApiError, "say_json": say_json})   # dataload status|run|retry
    load_module("feedcli", "loaders/common/cli.py").register(groups)                                                          # feed list|run|status|schedule (2.9.11.g)
    load_module("calcruntime", "calcruntime.py").register(groups)                                                    # calc install (Pyodide for Calc)
    load_module("contracts", "contracts.py").register(groups)                                                       # contract list|show|check|docs|bootstrap
    load_module("tablescli", "tablescli.py").register(groups, {"CliError": CliError})   # tables list|check|preview|lineage|offer (2.9.11.e)
    vw = group("view", "A rendered entity view in the terminal, as the caller's token sees it (masks apply)")
    for name, what in (("get", "the strip and every panel as text tables (--json: the raw view)"), ("explain", "the About answer: what you are looking at, glossary, data source, why this layout and its match trace")):
        p = add(vw, name, h.cmd_view, f"view {name}: {what}", [srv], f"examples:\n  drishti.py view {name} trade/BBG-60000001\n  drishti.py view {name} trade/BBG-60000001 --date 2026-10-02")
        p.set_defaults(view_cmd=name)
        p.add_argument("ref", metavar="KIND/ID", help="for example trade/BBG-60000001")
        p.add_argument("--date", metavar="YYYY-MM-DD", help="the business date (default the latest)")
        if name == "explain":
            p.add_argument("--panel", help="explain one panel only")
        else:
            p.add_argument("--table", action="store_true", help="text tables (the default; --json gives the raw view)")
    load_module("launchcli", "launch/launchcli.py").register(groups, add)   # setup, build jar, start|stop server|console|all|cluster, status (i5)
    load_module("lakecli", "lake/cli.py").register(groups, add, srv, {"Api": Api, "CliError": CliError, "say_json": say_json})   # lake build|publish|scan|status|demo|maintain|memory
    td = group("testdata", "The committed test data (data/testdata): capture the news-and-markets pack's real market snapshot for offline demos")
    CM = load_module("capture_market", "testdata/capture_market.py")
    add(td, "capture-market", h.cmd_testdata_capture_market, "testdata capture-market: fetch the 20 companies' quotes (1y daily history) and the "
        "companies' and topics' headlines with the pack's Python sources (no server), politely, into "
        "data/testdata/news-and-markets (needs internet)", [CM.build_parser(add_help=False)],
        "examples:\n  drishti.py testdata capture-market\n  drishti.py testdata capture-market --dry-run\n"
        "  drishti.py testdata capture-market --only news\nThen: drishti.py lake demo. Guide: data/testdata/README.md")

    cp = groups.add_parser("completion", help="completion: print a shell completion script (bash, zsh, powershell)",
                           description="Generated from the command tree, so it is always current. bash: source <(drishti.py completion bash); zsh: source <(drishti.py completion zsh); "
                                       "PowerShell: drishti.py completion powershell | Out-String | Invoke-Expression. See docs/guides/CLI_REFERENCE.md.",
                           formatter_class=argparse.RawDescriptionHelpFormatter)
    cp.add_argument("shell", choices=load_module("completion", "completion.py").SHELLS)
    cp.set_defaults(func=h.cmd_completion, cmd=None)
    return ap
