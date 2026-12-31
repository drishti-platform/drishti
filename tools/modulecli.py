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
"""`drishti.py module list|add|remove|status|run` (docs/architecture/KERNEL_AND_MODULES.md; docs/guides/CLI_REFERENCE.md "module"). A module is a
file an operator puts in a module folder; add, remove and status ask the server (an administrator holding modules:install) to change or report
the module set, and the server says in words when it cannot do it while it runs (409 DRS-1033 on a cluster: adding or removing a module on
all nodes at once comes in a later release; 503 DRS-1032 when the server has no module set service at all). Nothing is uploaded: add names an available
package by id, or a .dmod on the machine the server runs on.

    add ID|FILE --reason "..." [--entitle admins|everyone|role,role] [--go-without NODE]
                             adds a package to the installation; on a production installation it becomes a proposal a second
                             administrator decides (approvals approve module <id>)
    remove ID --reason "..." removes a module (refused for the core and for one another module requires)
    status [ID]              each module as the cluster sees it: its state on every node, the problems, the four-eyes proposals waiting

    list [--modules-dir D]   the `.dmod` files of the modules folder: module, version, size, hash (a file operation, no server needed);
                             with --loaded the server's own list: what it booted, whether each module is loaded or on, and why not;
                             with --available the packages in the server's module folders that the module set does not name
    app-add EXPORT --module F  an approved GenUI application (its export) into a module folder: apps/<app>/ and module.yaml apps:
    run FILE                 the developer's loop: the kernel's thin jar with this module only, on a free port, data under --dir

The other `module` commands (pack, verify, check, inspect) are the server jar's own verifier, in drishti_parser.py.
"""
from __future__ import annotations

import hashlib
import os
import pathlib
import re
import shutil
import socket
import subprocess
import tempfile
import urllib.parse
import zipfile
import javacmd  # noqa: E402


def modules_dir(cli, a) -> pathlib.Path:
    """The modules folder: ``--modules-dir``, else ``$DRISHTI_MODULES_HOME``, else ``<Drishti folder>/modules``."""
    if getattr(a, "modules_dir", None):
        return pathlib.Path(a.modules_dir).resolve()
    if os.environ.get("DRISHTI_MODULES_HOME"):
        return pathlib.Path(os.environ["DRISHTI_MODULES_HOME"].split(",")[0].strip()).resolve()   # a list of folders: the first is the one built into
    return (cli.ROOT / "modules").resolve()


def say_table(heads: list[str], rows: list[list]) -> None:
    w = [max([len(h)] + [len(str(r[i])) for r in rows]) for i, h in enumerate(heads)]
    print("  " + "  ".join(h.ljust(w[i]) for i, h in enumerate(heads)).rstrip())
    for r in rows:
        print("  " + "  ".join(str(r[i]).ljust(w[i]) for i in range(len(heads))).rstrip())


def cmd_available(cli, a) -> int:
    res = cli.Api.from_args(a).json("GET", "/api/v1/admin/modules/available")
    if a.json:
        cli.say_json(res)
        return 0
    rows = res.get("available") or []
    print(f"{len(rows)} package(s) available, not in the module set  (folders: {', '.join(res.get('folders') or []) or 'none'})")
    if rows:
        say_table(["MODULE", "VERSION", "BYTES", "HASH", "REQUIRES", "FILE"],
                  [[r.get("id") or "?", r.get("version") or "?", f"{r.get('bytes', 0):,}", r.get("short") or "", ",".join(r.get("requires") or []) or "-",
                    r.get("fileName") or ""] for r in rows])
    for r in rows:
        if r.get("problem"):
            print(f"  cannot be added: {r.get('fileName')}: {r['problem']}")
    return 0


def cmd_list(cli, a, extra) -> int:
    if getattr(a, "available", False):
        return cmd_available(cli, a)
    if a.loaded:
        res = cli.Api.from_args(a).json("GET", "/api/v1/admin/modules")
        mods = res.get("modules") or []
        if a.json:
            cli.say_json(res)
            return 0
        rows = [[m["id"], "yes" if m.get("loaded") else "no", "on" if m.get("on") else "off", m.get("reason") or "", m.get("title") or ""] for m in mods]
        heads = ["MODULE", "LOADED", "SWITCH", "WHY NOT", "TITLE"]
    else:
        folder = modules_dir(cli, a)
        rows = []
        for f in sorted(folder.glob("*.dmod")) if folder.is_dir() else []:
            m = re.fullmatch(r"(.+)-(\d[^-]*(?:-.+)?)\.dmod", f.name)
            sha = hashlib.sha256(f.read_bytes()).hexdigest()[:16]
            rows.append([m.group(1) if m else f.stem, m.group(2) if m else "?", f"{f.stat().st_size:,}", sha, f.name])
        if a.json:
            cli.say_json({"folder": str(folder), "modules": [dict(zip(("id", "version", "bytes", "hash", "file"), r)) for r in rows]})
            return 0
        print(f"{len(rows)} module package(s) in {folder}")
        heads = ["MODULE", "VERSION", "BYTES", "HASH", "FILE"]
    w = [max([len(h)] + [len(str(r[i])) for r in rows]) for i, h in enumerate(heads)]
    print("  " + "  ".join(h.ljust(w[i]) for i, h in enumerate(heads)).rstrip())
    for r in rows:
        print("  " + "  ".join(str(r[i]).ljust(w[i]) for i in range(len(heads))).rstrip())
    return 0


def said(res: dict) -> str:
    """The one line an add or a remove prints: what the server did, or that a second administrator decides."""
    if res.get("mode") == "proposed":
        p = res.get("proposal") or {}
        return (f"{res.get('action')} {res.get('module')}: proposed ({p.get('id')}); a second administrator decides it: "
                f"python tools/drishti.py approvals approve module {p.get('id')}")
    return f"{res.get('action')} {res.get('module')}: {res.get('state')}" + (f"; {res['message']}" if res.get("message") else "")


def need_reason(cli, a, what: str) -> str:
    reason = (a.reason or "").strip()
    if not reason:
        raise cli.CliError(f"{what} needs a reason: --reason \"...\" (it is kept in the audit log)", 2)
    return reason


def cmd_add(cli, a, extra) -> int:
    reason = need_reason(cli, a, "module add")
    target = a.target
    body: dict = {"reason": reason}
    if target.endswith(".dmod") or os.sep in target or pathlib.Path(target).is_file():
        f = pathlib.Path(target).expanduser().resolve()
        if not f.is_file():
            raise cli.CliError(f"{target} is not a file on this machine (module list --available shows the packages the server offers by id)", 2)
        body["file"] = str(f)                                  # the server reads it from its own machine: nothing is uploaded
    else:
        body["module"] = target
    if a.entitle:
        body["entitle"] = a.entitle
    if a.go_without:
        body["goWithout"] = a.go_without
    res = cli.Api.from_args(a).json("POST", "/api/v1/admin/modules/add", body)
    if a.json:
        cli.say_json(res)
    else:
        print(said(res))
    return 0


def cmd_remove(cli, a, extra) -> int:
    res = cli.Api.from_args(a).json("POST", "/api/v1/admin/modules/remove", {"module": a.module, "reason": need_reason(cli, a, "module remove")})
    if a.json:
        cli.say_json(res)
    else:
        print(said(res))
    return 0


def cmd_status(cli, a, extra) -> int:
    path = "/api/v1/admin/modules/status" + (f"?module={urllib.parse.quote(a.module)}" if a.module else "")
    res = cli.Api.from_args(a).json("GET", path)
    if a.json:
        cli.say_json(res)
        return 0
    mods = res.get("modules") or []
    nodes = [n["id"] for n in res.get("nodes") or []]
    print(f"{len(mods)} module(s) on {len(nodes)} node(s)" + (f"  (runtime add and remove: {(res.get('install') or {}).get('runtime', {}).get('says', '')})"
                                                                if (res.get("install") or {}).get("runtime") else ""))
    rows = []
    for m in mods:
        cells = {c["node"]: c for c in m.get("cells") or []}
        rows.append([m["id"], m.get("version") or "-", "on" if m.get("on") else "off", *[(cells.get(n) or {}).get("state", "-") for n in nodes]])
    say_table(["MODULE", "VERSION", "SWITCH", *[n.upper() for n in nodes]], rows)
    for pr in res.get("problems") or []:
        print(f"  {pr.get('severity')}: {pr.get('node')}: {pr.get('text')}")
    for pend in res.get("pending") or []:
        print(f"  waiting for a second administrator: {pend['action']} {pend['module']} ({pend['id']}) proposed by {pend['proposedBy']}: {pend['reason']}")
    return 0


def free_port() -> int:
    with socket.socket() as s:
        s.bind(("", 0))
        return s.getsockname()[1]


def manifest_of(path: pathlib.Path) -> dict:
    """The id, version and part names of a .dmod (module.yaml read without a YAML library: the top-level keys it needs)."""
    with zipfile.ZipFile(path) as z:
        text = z.read("module.yaml").decode("utf-8")
    out: dict = {"parts": []}
    in_parts = False
    for line in text.splitlines():
        if not line.strip() or line.lstrip().startswith("#"):
            continue
        if not line.startswith(" "):
            in_parts = line.startswith("parts:")
            key, _, val = line.partition(":")
            if key in ("id", "version"):
                out[key] = val.strip().strip('"').strip("'")
            if key == "parts" and val.strip().startswith("{"):
                out["parts"] = [p.split(":")[0].strip(" {") for p in val.strip()[1:-1].split("},") if ":" in p]
                in_parts = False
        elif in_parts and line.startswith("  ") and not line.startswith("    ") and ":" in line:
            out["parts"].append(line.split(":")[0].strip())
    if not out.get("id") or not out.get("version"):
        raise ValueError("module.yaml has no id or version")
    return out


def prepare_run(path: pathlib.Path, run_dir: pathlib.Path) -> dict:
    """Lays out a one-module kernel under ``run_dir``: the package alone in its modules folder, placed on this node; the data folder empty."""
    m = manifest_of(path)
    mid, ver = m["id"], m["version"]
    mods = run_dir / "modules"
    if mods.exists():
        shutil.rmtree(mods)
    mods.mkdir(parents=True)
    shutil.copy(path, mods / f"{mid}-{ver}.dmod")
    parts = m["parts"] or ["api"]
    (run_dir / "placement.yaml").write_text("# module run: this module, every part on this node\nmodules:\n  " + mid + ":\n    parts:\n"
                                            + "".join(f"      {p}: {{ nodes: [local], allow-all: true }}\n" for p in parts), encoding="utf-8")
    (run_dir / "data").mkdir(exist_ok=True)
    return m


def find_kernel_jar(cli, explicit: str | None) -> str:
    jar = explicit or os.environ.get("DRISHTI_KERNEL_JAR")
    if not jar:
        found = sorted((cli.ROOT / "lib").glob("drishti-server-*-exec.jar"))
        jar = str(found[-1]) if found else ""
    if not jar or not os.path.isfile(jar):
        raise cli.CliError("no server jar in lib/: python tools/drishti.py build jar (or pass --jar)", 2)
    return jar


def cmd_run(cli, a, extra) -> int:
    path = pathlib.Path(a.file)
    if not path.is_file() or path.suffix != ".dmod":
        raise cli.CliError(f"{a.file} is not a .dmod (python tools/drishti.py module pack <folder> makes one)", 2)
    keep = a.dir is not None
    run_dir = pathlib.Path(a.dir) if keep else pathlib.Path(tempfile.mkdtemp(prefix="drishti-module-run-", dir=os.environ.get("TMPDIR")))
    try:
        m = prepare_run(path, run_dir)
        port = a.port or free_port()
        jar = find_kernel_jar(cli, a.jar)
        java = javacmd.find_java(getattr(a, "java", None))
        (run_dir / "tmp").mkdir(exist_ok=True)
        args = cli.java_cmd(java, ["-jar", jar, f"--server.port={port}", f"--drishti.modules.home={run_dir / 'modules'}", f"--drishti.data.dir={run_dir / 'data'}",
                f"--drishti.placement.file={run_dir / 'placement.yaml'}", *extra], tmp=run_dir / "tmp")
        print(f"module run: {m['id']} {m['version']} alone on the kernel at http://localhost:{port}  (data under {run_dir}; Ctrl-C stops"
              + (" and removes it)" if not keep else ")"))
        print(f"  its API: http://localhost:{port}/api/v1/{m['id']}/...")
        if a.dry_run:
            print("  " + " ".join(args))
            return 0
        try:
            return subprocess.run(args, cwd=run_dir).returncode
        except KeyboardInterrupt:
            return 0
    finally:
        if not keep:
            shutil.rmtree(run_dir, ignore_errors=True)


def register(cli, sub, add, srv, js) -> None:
    """``sub`` is the ``module`` group's subparsers; ``add`` drishti.py's parser factory; ``srv`` and ``js`` its server and JSON options."""
    def wrap(fn):
        return lambda a, extra: fn(cli, a, extra)

    p = add(sub, "list", wrap(cmd_list), "module list: the .dmod files of the modules folder; --loaded: what the server booted", [srv],
            "examples:\n  drishti.py module list\n  drishti.py module list --loaded --json")
    p.add_argument("--modules-dir", help="the modules folder (default: $DRISHTI_MODULES_HOME, else <Drishti folder>/modules)")
    p.add_argument("--loaded", action="store_true", help="ask the server (an administrator) what it booted and whether each module is loaded or on")
    p.add_argument("--available", action="store_true", help="ask the server (an administrator) for the packages in its module folders that the module set does not name")
    ex = "exit: 0 done, 1 the server said no (its words are printed), 2 usage"
    p = add(sub, "add", wrap(cmd_add), "module add: add an available package (an id) or a .dmod on the server's machine to the installation", [srv],
            "examples:\n  drishti.py module list --available\n  drishti.py module add acme --reason \"the desk opens in March\"\n"
            "  drishti.py module add /opt/drishti/staging/acme-1.2.0.dmod --reason \"new build\" --entitle risk,ops\n"
            "Needs an administrator holding modules:install. The default entitlement is admins only until roles are granted. On a production installation\n"
            "the add is a proposal in the Approvals inbox (kind module) that a second administrator approves.\n" + ex)
    p.add_argument("target", metavar="ID|FILE", help="the id of an available package (module list --available), or the path of a .dmod on the machine the server runs on")
    p.add_argument("--reason", help="why (required; kept in the audit log)")
    p.add_argument("--entitle", help="who may use it at once: admins (default), everyone, or roles separated by commas")
    p.add_argument("--go-without", action="append", metavar="NODE", help="a node the cluster rollout need not wait for (repeatable)")
    p = add(sub, "remove", wrap(cmd_remove), "module remove: remove a module from the installation", [srv],
            "examples:\n  drishti.py module remove acme --reason \"the desk closed\"\n"
            "Refused for the core and for a module another installed module requires. Data, bindings and saved work stay.\n" + ex)
    p.add_argument("module", metavar="ID", help="the module's id")
    p.add_argument("--reason", help="why (required; kept in the audit log)")
    p = add(sub, "status", wrap(cmd_status), "module status: each module's state on every node, the problems and the proposals waiting", [srv],
            "examples:\n  drishti.py module status\n  drishti.py module status acme --json\n" + ex)
    p.add_argument("module", metavar="ID", nargs="?", help="one module (default: all)")
    import genui_promote  # noqa: E402
    p = add(sub, "app-add", wrap(genui_promote.cmd_app_add), "module app-add: put an approved GenUI application (its export) into a module folder", [],
            "examples:\n  drishti.py module app-add limit-review.export.json --module modules/acme\n  drishti.py module pack modules/acme\n"
            "  drishti.py module app-add jobs.export.json --kernel kernel/apps\n"
            "The export is the answer of POST /api/v1/genui/apps/<app>/versions/<version>/export (a person who may approve), saved as a file.\n"
            "The folder apps/<app>/ is replaced whole and module.yaml apps: names the application; the server checks it at install.\n"
            "With --kernel the folder <FOLDER>/<app>/ of the core's applications is replaced whole (no manifest: the core names them by folder).\n"
            "exit: 0 done, 1 refused (the reason is printed), 2 usage")
    p.add_argument("export", help="the saved export answer (JSON)")
    p.add_argument("--module", help="the module folder (holds module.yaml)")
    p.add_argument("--kernel", metavar="FOLDER", help="the core's applications folder instead of a module (kernel/apps; drishti.genui.kernel-apps.dir)")
    p = add(sub, "run", wrap(cmd_run), "module run: the kernel with this module only, on a free port (the developer's loop)", [],
            "examples:\n  drishti.py module run dist/greeter-0.1.0.dmod\n  drishti.py module run dist/greeter-0.1.0.dmod --port 18600 --dir target/run\n"
            "Unknown options are passed to the kernel (e.g. --drishti.ui.dev=true).")
    p.add_argument("file", help="the .dmod")
    p.add_argument("--port", type=int, help="the port (default: a free one, never 18480)")
    p.add_argument("--dir", help="keep the run's data here (default: a temporary folder removed on exit)")
    p.add_argument("--jar", help="the server jar (default: DRISHTI_KERNEL_JAR, then the one in <home>/lib)")
    p.add_argument("--java", help="the java binary (default: drishti.java.home of --settings, DRISHTI_JAVA_HOME, then JAVA_HOME, then java on the PATH; Java 25)")
    p.add_argument("--dry-run", action="store_true", help="lay out the run folder and print the command, without starting")
