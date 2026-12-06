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

"""The drill's pre-flight checks (tools/drill.sh): what a drill needs and an hours-late failure would otherwise show.

``check --stage pre`` runs before the gate (pyarrow in the drill's Python, every imported BOM in the drill's Maven repository, disk space and
stale ``*-m2`` copies, DRISHTI_LOCAL_MAVEN_REPO, the fixed cluster ports); ``--stage post`` after the gate's build (the exec jar the way
tools/javacmd.py server_jar() expects it, the module packages). Every failure is one line in words with the fix; the exit code is 1 when any
check failed. ``--all`` is both stages (a dry run prints every verdict).
"""
from __future__ import annotations

import argparse
import os
import re
import shutil
import subprocess
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "tools"))
sys.path.insert(0, str(Path(__file__).parent))

MIN_FREE_PERCENT = 10.0       # the packaged servers refuse writes with DRS-5218 below it
STALE_M2_GB = 20.0            # the *-m2 copies of other lanes beside the drill's own, together
CLUSTER_PORTS = (18783, 18784, 18785)
PORT_LOCK = "$DRILL_PORT_LOCK"
NS = {"m": "http://maven.apache.org/POM/4.0.0"}


def check_pyarrow(python: str) -> list[str]:
    """PythonOnWorkersIT skips green without pyarrow: the drill's Python must import it."""
    try:
        ok = subprocess.run([python, "-c", "import pyarrow"], capture_output=True, timeout=120).returncode == 0
    except (OSError, subprocess.SubprocessError):
        ok = False
    return [] if ok else [f"pyarrow cannot be imported by {python} (PythonOnWorkersIT would skip and pass): install the pins of drishti-console/requirements-test.txt "
                          f"into it ({python} -m pip install -r drishti-console/requirements-test.txt), or set DRISHTI_PYTHON to an interpreter that has it"]


def imported_boms(root: Path) -> list[tuple[str, str, str]]:
    """(group, artifact, version) of every ``<type>pom</type><scope>import</scope>`` dependency of the root pom, ${properties} resolved."""
    tree = ET.parse(root / "pom.xml").getroot()
    props = {e.tag.split("}")[1]: (e.text or "").strip() for e in tree.findall("m:properties/*", NS)}
    out = []
    for d in tree.iterfind(".//m:dependency", NS):
        if (d.findtext("m:type", "", NS), d.findtext("m:scope", "", NS)) == ("pom", "import"):
            ver = re.sub(r"\$\{([^}]+)\}", lambda m: props.get(m.group(1), m.group(0)), d.findtext("m:version", "", NS) or "")
            out.append((d.findtext("m:groupId", "", NS), d.findtext("m:artifactId", "", NS), ver))
    return out


def check_boms(root: Path, m2: str) -> list[str]:
    """Maven runs offline in the drill: every imported BOM's pom must already be in the drill's repository."""
    bad = []
    for g, a, v in imported_boms(root):
        pom = Path(m2) / g.replace(".", "/") / a / v / f"{a}-{v}.pom"
        if not pom.is_file():
            bad.append(f"the BOM {g}:{a}:{v} is not in the Maven repository {m2} ({pom.name} missing): the offline build cannot resolve it; "
                       f"seed it from a repository that has it (copy {Path(g.replace('.', '/')) / a / v} into {m2}) or build its product first")
    return bad


def check_disk(path: Path, m2: str, min_percent: float = MIN_FREE_PERCENT, stale_gb: float = STALE_M2_GB) -> list[str]:
    bad = []
    du = shutil.disk_usage(path)
    pct = 100.0 * du.free / du.total
    if pct < min_percent:
        bad.append(f"only {pct:.1f}% of the disk holding {path} is free (the packaged servers refuse writes with DRS-5218 below {min_percent:.0f}%): "
                   f"free {(min_percent / 100 * du.total - du.free) / 2**30:.0f} GB or more (merged lanes' worktrees, old drill copies, stale *-m2 folders)")
    if m2:
        own = Path(m2).resolve()
        stale = [p for p in own.parent.glob("*-m2") if p.resolve() != own and p.is_dir()]
        # count each file once by inode: lane repositories are hard-linked copies (cp -al) of the drill's own, so a file shared
        # with the drill's repository, or with another stale one, holds no extra disk
        seen = {(f.stat().st_dev, f.stat().st_ino) for f in own.rglob("*") if f.is_file()}
        sizes = {}
        for p in stale:
            total = 0
            for f in p.rglob("*"):
                if f.is_file():
                    st = f.stat()
                    if (st.st_dev, st.st_ino) not in seen:
                        seen.add((st.st_dev, st.st_ino))
                        total += st.st_size
            sizes[p] = total
        if sum(sizes.values()) / 2**30 > stale_gb:
            bad.append(f"stale Maven repositories beside {own.name} hold {sum(sizes.values()) / 2**30:.0f} GB (limit {stale_gb:.0f} GB): "
                       f"delete the ones of finished lanes ({', '.join(sorted(p.name for p in sizes))}) by hand")
    return bad


def check_local_repo_env(env: dict) -> list[str]:
    if env.get("DRISHTI_LOCAL_MAVEN_REPO"):
        return []
    return ["DRISHTI_LOCAL_MAVEN_REPO is not set: the drill's Maven repository is named there (source tools/drill-<release>.env, e.g. "
            "tools/drill-i9b.env), or Maven would use its default repository"]


def check_exec_jar(root: Path) -> list[str]:
    """The jar the way tools/javacmd.py server_jar() finds it: lib/drishti-server-<revision>-exec.jar, built by ``-pl :drishti-app -am``."""
    import javacmd
    try:
        javacmd.server_jar(home=root)
    except javacmd.JarError as e:
        return [f"{e} (the gate builds it with mvn -pl :drishti-app -am package; python tools/drishti.py build jar)"]
    return []


def check_modules(root: Path) -> list[str]:
    if list((root / "modules").glob("*.dmod")) and (root / "modules" / "first-party.yaml").is_file():
        return []
    return [f"the module packages are not built: no modules/*.dmod or modules/first-party.yaml in {root} (python tools/drishti.py build modules)"]


def listening_ports(ss_output: str) -> set[int]:
    return {int(m.group(1)) for line in ss_output.splitlines() if (m := re.search(r":(\d+)\s", line + " ")) and line.split()[:1] == ["LISTEN"]}


def check_ports(ss_output: str | None = None, ports=CLUSTER_PORTS) -> list[str]:
    """No other process may hold the fixed cluster ports of the tests (ss -ltn)."""
    if ss_output is None:
        try:
            ss_output = subprocess.run(["ss", "-ltn"], capture_output=True, text=True, timeout=30).stdout
        except (OSError, subprocess.SubprocessError):
            return ["ss -ltn cannot be run: install iproute2, so the drill can see who holds the cluster ports"]
    held = sorted(listening_ports(ss_output) & set(ports))
    if not held:
        return []
    return [f"port(s) {', '.join(map(str, held))} of the fixed test cluster are in use (ss -ltn -p shows the process): stop it by PID "
            f"(another drill, or a cluster of your own), then run again; drills take {PORT_LOCK} (flock) so two never meet"]


def run(stage: str, root: Path, env: dict, python: str) -> list[str]:
    m2 = env.get("DRISHTI_LOCAL_MAVEN_REPO", "")
    bad: list[str] = []
    if stage in ("pre", "all"):
        bad += check_local_repo_env(env) + check_pyarrow(python) + check_disk(root, m2) + check_ports()
        if m2:
            bad += check_boms(root, m2)
    if stage in ("post", "all"):
        bad += check_exec_jar(root) + check_modules(root)
    return bad


def main(argv=None) -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("cmd", choices=["check"])
    ap.add_argument("--stage", choices=["pre", "post", "all"], default="all")
    ap.add_argument("--root", default=str(ROOT))
    ap.add_argument("--python", default=os.environ.get("DRISHTI_PYTHON", sys.executable))
    a = ap.parse_args(argv)
    bad = run(a.stage, Path(a.root), dict(os.environ), a.python)
    for b in bad:
        print(f"drill: pre-check failed: {b}", file=sys.stderr)
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
