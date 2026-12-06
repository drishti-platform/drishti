"""The pinned surface: every built public module matches surface-1.0.txt (names and parameter names); a module not built yet is counted,
never skipped silently. A name added or removed without regenerating the surface file fails."""
from __future__ import annotations

import importlib
import inspect
import re
from pathlib import Path

import drishti_sdk

SURFACE = Path(drishti_sdk.__file__).with_name("surface-1.0.txt")


def _lines() -> dict[str, dict[str, str]]:
    mods: dict[str, dict[str, str]] = {}
    for line in SURFACE.read_text(encoding="utf-8").splitlines():
        if not line or line.startswith("#"):
            continue
        mod, kind, rest = line.split(" ", 2)
        name = re.split(r"[(:\s{]", rest, maxsplit=1)[0]
        mods.setdefault(mod, {})[name] = f"{kind} {rest}"
    return mods


#: names of a built module that are pinned but not built yet (the resolver half of paths); this set only shrinks
PARTIAL = {"drishti_sdk.paths": {"Connector", "Connectors", "Layout", "Module", "Pack", "Packs", "Resolution", "Resource", "Resources",
                                 "Template", "manifests", "module_list", "pack_dir", "pack_dirs", "resolve_all", "resolve_current",
                                 "resolve_site", "resource_file", "resource_files", "resource_folders"}}


def _params(line: str) -> list[str]:
    """The parameter texts of a ``func`` line, split at the commas outside brackets and quotes."""
    start = line.index("(") + 1
    depth, cur, out, quote = 0, "", [], ""
    for ch in line[start:]:
        if quote:
            quote = "" if ch == quote else quote
        elif ch in "\"'":
            quote = ch
        elif ch in "([{":
            depth += 1
        elif ch in ")]}":
            if depth == 0:
                break
            depth -= 1
        elif ch == "," and depth == 0:
            out.append(cur)
            cur = ""
            continue
        cur += ch
    return out + [cur]


def _built(mod: str):
    try:
        return importlib.import_module(mod)
    except ModuleNotFoundError as e:
        if e.name and (e.name == mod or mod.startswith(e.name + ".")):
            return None
        raise


def test_surface_file_is_the_draft_of_482_names():
    mods = _lines()
    assert sum(len(v) for v in mods.values()) == 482
    assert sum(1 for line in SURFACE.read_text(encoding="utf-8").splitlines() if line.endswith("[stable]")) == 262


def test_built_modules_match_the_surface():
    problems = []
    built = 0
    for mod, names in sorted(_lines().items()):
        m = _built(mod)
        if m is None:
            continue
        built += 1
        have = set(getattr(m, "__all__", ())) | PARTIAL.get(mod, set())
        if have != set(names):
            problems.append(f"{mod}: only in code {sorted(have - set(names))}, only in surface {sorted(set(names) - have)}")
            continue
        for name, line in names.items():
            if name in PARTIAL.get(mod, ()):
                continue
            if line.startswith("func "):
                want = [p.split(":")[0].split("=")[0].strip().lstrip("*") for p in _params(line) if p.strip()]
                got = list(inspect.signature(getattr(m, name)).parameters)
                if want and got != want:
                    problems.append(f"{mod}.{name}: parameters {got}, surface {want}")
    assert built >= 4
    assert not problems, "\n".join(problems)


def test_surface_modules_not_built_yet_are_counted():
    unbuilt = [m for m in _lines() if _built(m) is None]
    built = [m for m in _lines() if m not in unbuilt]
    assert "drishti_sdk.settings" in built and "drishti_sdk.conformance" in built
    print(f"{len(built)} of {len(_lines())} public modules built; unbuilt: {len(unbuilt)}")
