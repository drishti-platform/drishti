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

"""`production profile`: the engine pins and kit certificates a production site needs (drishti.engine-lib.trust=pinned), written and checked.

For each engine JAR in the engine folder it reads the engine's id and version from the JAR and its SHA-384, copies the kit certificate beside the JAR
(from the --kit folders, when it is not there already) and writes <site>/engines/<id>.yaml with the pin. For each module package or folder that carries
Python engines it takes each engine's certificate (engines/<id>.certificate.json: the engine id, its version and the digest of the module's Python code)
and pins that version and digest. Then it checks every pin the way the server does and names each engine that would be blocked, and why.
"""
from __future__ import annotations

import hashlib
import json
import shutil
import zipfile
from pathlib import Path


def sha384_of(path: Path) -> str:
    h = hashlib.sha384()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def read_certificate(text: str) -> dict | None:
    try:
        m = json.loads(text)
    except ValueError:
        return None
    return m if isinstance(m, dict) else None


def jar_engines(jar: Path) -> list[dict]:
    """The engines a JAR registers: id, version, product (from META-INF/drishti-engine/*.engine.yaml)."""
    import yaml
    out = []
    with zipfile.ZipFile(jar) as z:
        for n in sorted(z.namelist()):
            if n.startswith("META-INF/drishti-engine/") and n.endswith(".engine.yaml"):
                raw = z.read(n)
                try:
                    d = yaml.safe_load(raw) or {}
                except yaml.YAMLError:                                  # only the engine's identity is read here; the engine host reads and judges the rest
                    d = _identity(raw.decode("utf-8", "replace"))
                if d.get("id") and d.get("version"):
                    out.append({"id": str(d["id"]), "version": str(d["version"]), "product": d.get("product")})
    return out


def _identity(text: str) -> dict:
    """The top-level id, version and product of an engine descriptor that is not strict YAML further down (a plain value holding ': ')."""
    import re
    out = {}
    for key in ("id", "version", "product"):
        m = re.search(rf"^{key}:\s*['\"]?([^'\"#\n]+?)['\"]?\s*(#.*)?$", text, flags=re.M)
        if m:
            out[key] = m.group(1).strip()
    return out


def find_certificate(jar: Path, kit: list[Path]) -> Path | None:
    own = jar.with_name(jar.name + ".certificate.json")
    if own.is_file():
        return own
    for k in kit:
        for c in sorted(k.rglob(jar.name + ".certificate.json")):
            return c
    return None


def python_certificates(module: Path) -> dict[str, str]:
    """engine id -> certificate text, from a .dmod or a module folder (engines/<id>.certificate.json)."""
    found: dict[str, str] = {}
    if module.is_dir():
        for c in sorted((module / "engines").glob("*.certificate.json")):
            found[c.name[:-len(".certificate.json")]] = c.read_text(encoding="utf-8")
    else:
        with zipfile.ZipFile(module) as z:
            for n in sorted(z.namelist()):
                if n.startswith("engines/") and n.count("/") == 1 and n.endswith(".certificate.json"):
                    found[n[len("engines/"):-len(".certificate.json")]] = z.read(n).decode("utf-8")
    return found


def write_pin(site: Path, engine_id: str, version: str, sha384: str) -> Path:
    import yaml
    f = site / "engines" / f"{engine_id}.yaml"
    doc = yaml.safe_load(f.read_text(encoding="utf-8")) if f.is_file() else None
    doc = doc if isinstance(doc, dict) else {}
    eng = doc.setdefault("drishti", {}).setdefault("engines", {}).setdefault(engine_id, {})
    eng.setdefault("engine", {}).update({"version": version, "sha384": sha384})
    f.parent.mkdir(parents=True, exist_ok=True)
    f.write_text(yaml.safe_dump(doc, sort_keys=False), encoding="utf-8")
    return f


def read_pins(site: Path) -> dict[str, dict]:
    import yaml
    pins: dict[str, dict] = {}
    for f in sorted((site / "engines").glob("*.yaml")) if (site / "engines").is_dir() else []:
        doc = yaml.safe_load(f.read_text(encoding="utf-8")) or {}
        for eid, body in ((doc.get("drishti") or {}).get("engines") or {}).items():
            e = (body or {}).get("engine") or {}
            if e.get("version") or e.get("sha384"):
                pins[str(eid)] = {"version": str(e.get("version") or ""), "sha384": str(e.get("sha384") or "")}
    return pins


def profile(site: Path, engine_dirs: list[Path], kit: list[Path], modules: list[Path], write: bool = True, kit_major: str | None = None) -> dict:
    """Writes (when write) and checks the pins; answers {engines: [{id, kind, version, state, reason}], blocked: n, written: [files]}."""
    rows: dict[str, dict] = {}
    written: list[str] = []
    problems: dict[str, str] = {}
    jars = [j for d in engine_dirs if d.is_dir() for j in sorted(d.glob("*.jar"))]
    for jar in jars:
        digest = sha384_of(jar)
        for e in jar_engines(jar):
            cert = find_certificate(jar, kit)
            if cert is not None and cert.parent != jar.parent and write:
                shutil.copyfile(cert, jar.with_name(jar.name + ".certificate.json"))
                written.append(str(jar.with_name(jar.name + ".certificate.json")))
            rows[e["id"]] = {"id": e["id"], "kind": "jar", "version": e["version"], "sha384": digest, "file": jar.name, "cert": jar.with_name(jar.name + ".certificate.json")}
            if write:
                written.append(str(write_pin(site, e["id"], e["version"], digest)))
    for mod in modules:
        for eid, text in python_certificates(mod).items():
            c = read_certificate(text) or {}
            if c.get("engine") != eid or not c.get("version") or not c.get("jar-sha384"):
                problems[eid] = f"{eid}: the certificate in {mod.name} does not name this engine id, its version and the digest of the module's Python code"
                continue
            rows[eid] = {"id": eid, "kind": "python", "version": str(c["version"]), "sha384": str(c["jar-sha384"]), "file": mod.name, "cert": None, "tck": c.get("tck")}
            if write:
                site_cert = site / "engines" / f"{eid}.certificate.json"
                site_cert.parent.mkdir(parents=True, exist_ok=True)
                site_cert.write_text(text, encoding="utf-8")
                written.append(str(site_cert))
                written.append(str(write_pin(site, eid, str(c["version"]), str(c["jar-sha384"]))))
    pins = read_pins(site)
    out = []
    for eid in sorted(set(rows) | set(pins) | set(problems)):
        r, p = rows.get(eid), pins.get(eid)
        why = problems.get(eid)
        if why is None and p is None:
            why = f"{eid}: trust is pinned and the engine file has no engine.version and engine.sha384 (ENG-1012)"
        elif why is None and r is None:
            why = f"{eid}: the site pins it but no engine JAR or module package of it was found (ENG-1011)"
        elif why is None:
            if p["version"] != r["version"]:
                why = f"{eid}: the engine file pins version {p['version']}; {r['file']} is {r['version']} (ENG-1011)"
            elif p["sha384"] != r["sha384"]:
                why = f"{eid}: the engine file pins a SHA-384 that {r['file']} does not have (ENG-1011)"
            elif r["kind"] == "jar":
                c = read_certificate(r["cert"].read_text(encoding="utf-8")) if r["cert"].is_file() else None
                if c is None or c.get("jar-sha384") != r["sha384"]:
                    why = f"{eid}: trust is pinned and no certificate beside {r['file']} names its hash (ENG-1012)"
                elif kit_major and str(c.get("tck", "")).split(".")[0] != kit_major:
                    why = f"{eid}: the certificate beside {r['file']} is not of kit {kit_major}.x (ENG-1012)"
        out.append({"id": eid, "kind": r["kind"] if r else "-", "version": (r or p or {}).get("version", ""), "state": "blocked" if why else "ok", "reason": why})
    return {"engines": out, "blocked": sum(1 for e in out if e["state"] == "blocked"), "written": sorted(set(written))}


def render(rep: dict) -> str:
    lines = [f"{e['id']:<24} {e['kind']:<7} {e['version']:<10} {e['state']}" + (f"  {e['reason']}" if e["reason"] else "") for e in rep["engines"]]
    lines += [f"wrote {w}" for w in rep["written"]]
    lines.append("every engine is pinned and certified" if not rep["blocked"] else f"{rep['blocked']} engine(s) would be BLOCKED at start-up")
    return "\n".join(lines)
