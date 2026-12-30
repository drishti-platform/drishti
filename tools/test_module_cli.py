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

"""Module command lines: a module declares its command-line groups in module.yaml (`cli: [cli/xcli.py]`), the .dmod packs those files, and
drishti.py loads them from every INSTALLED module (an unpacked package or a source folder) through tools/drishti_parser.py `module_cli_files`;
the framework's parser names no module."""
from __future__ import annotations

import re
import sys
import tempfile
from pathlib import Path

import pytest
import yaml

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))
import drishti as D  # noqa: E402
import drishti_parser as P  # noqa: E402
import module_layout  # noqa: E402

FAKE = ('def register(groups, srv, ctx):\n'
        '    g = groups.add_parser("zzgroup", help="a module group")\n'
        '    g.set_defaults(func=lambda a, extra: 0)\n'
        '    ctx["seen"] = ctx.get("root")\n')


def module(modules: Path, mid: str, declare: list | None, version: str | None = None, files: dict | None = None) -> Path:
    d = modules / mid / version if version else modules / mid
    d.mkdir(parents=True)
    m = {"format": 1, "id": mid, "version": version or "1.0.0"}
    if declare is not None:
        m["cli"] = declare
    (d / "module.yaml").write_text(yaml.safe_dump(m), encoding="utf-8")
    for rel, text in (files or {}).items():
        (d / rel).parent.mkdir(parents=True, exist_ok=True)
        (d / rel).write_text(text, encoding="utf-8")
    return d


def test_the_cli_folder_is_part_of_the_one_module_layout_and_is_code():
    content, build = module_layout.lists()
    assert "cli" in content and "cli" not in build and "tools" in build
    overrides = (ROOT / "kernel/drishti-common/src/main/java/com/ash/drishtiplatform/framework/common/resolution/ModuleOverrides.java").read_text(encoding="utf-8")
    assert re.search(r'CODE = Set\.of\([^)]*"cli"', overrides)


def test_the_parser_names_no_module():
    text = (ROOT / "tools" / "drishti_parser.py").read_text(encoding="utf-8")
    code = "\n".join(line.split("#")[0] for line in text.splitlines())
    assert not re.search(r'["\']modules["\']\s*/\s*["\'][\w-]+["\']', code), "the parser names a module folder"
    assert not re.search(r'for \w+ in \(("[a-z]+cli",? ?)+\)', code), "the parser lists command files by name: a module declares them (cli: in module.yaml)"
    assert not re.search(r'load_module\([^)]*modules/', code), "the parser loads a file from a module's source folder"


@pytest.mark.parametrize("version", [None, "1.0.0"])
def test_an_installed_module_declaring_cli_files_adds_its_groups(tmp_path, monkeypatch, version):
    module(tmp_path, "zz-app", ["cli/zzcli.py"], version, {"cli/zzcli.py": FAKE})
    module(tmp_path, "plain", None)                                      # no cli: adds nothing
    monkeypatch.setenv("DRISHTI_MODULES_HOME", str(tmp_path))
    found = P.module_cli_files(D)
    assert [rel for _, _, rel in found] == ["cli/zzcli.py"]
    ap = D.build_parser()
    assert ap.parse_args(["zzgroup"]).group == "zzgroup"


def test_a_file_outside_the_module_or_not_python_or_missing_is_not_loaded(tmp_path, monkeypatch):
    (tmp_path / "evil.py").write_text(FAKE, encoding="utf-8")
    module(tmp_path, "bad", ["../evil.py", "cli/none.py", "cli/readme.md"], None, {"cli/readme.md": "x"})
    monkeypatch.setenv("DRISHTI_MODULES_HOME", str(tmp_path))
    assert P.module_cli_files(D) == []


def test_no_modules_folder_is_no_groups(tmp_path, monkeypatch):
    monkeypatch.setenv("DRISHTI_MODULES_HOME", str(tmp_path / "absent"))
    assert P.module_cli_files(D) == []


def test_a_dmod_in_the_modules_folder_is_read_without_unpacking_and_the_highest_version_wins(tmp_path, monkeypatch):
    import zipfile
    for version, text in (("1.0.0", FAKE.replace("zzgroup", "zzold")), ("1.10.0", FAKE)):
        with zipfile.ZipFile(tmp_path / f"zz-app-{version}.dmod", "w") as z:
            z.writestr("module.yaml", yaml.safe_dump({"format": 1, "id": "zz-app", "version": version, "cli": ["cli/zzcli.py", "cli/missing.py"]}))
            z.writestr("cli/zzcli.py", text)
    monkeypatch.setenv("DRISHTI_MODULES_HOME", str(tmp_path))
    found = P.module_cli_files(D)
    assert [(w.name, rel) for _, w, rel in found] == [("zz-app-1.10.0.dmod", "cli/zzcli.py")]
    assert D.build_parser().parse_args(["zzgroup"]).group == "zzgroup"
    assert sorted(p.name for p in tmp_path.iterdir()) == ["zz-app-1.0.0.dmod", "zz-app-1.10.0.dmod"], "nothing is written beside the packages"



def _outside(tmp_path, monkeypatch, capsys, *foreign: str) -> tuple[int, str, str]:
    """``drishti.py zzgroup`` with ``DRISHTI_MODULES_HOME`` naming a folder outside this checkout and outside the temp folder (plus the
    ``foreign`` folder variables naming such folders too), and no settings file of the caller's."""
    mods, scratch, home = tmp_path / "mods", tmp_path / "scratch", tmp_path / "home"
    for d in (mods, scratch, home):
        d.mkdir()
    module(mods, "alone-app", ["cli/zzcli.py"], files={"cli/zzcli.py": FAKE.replace("lambda a, extra: 0", "lambda a, extra: print('zz ran')")})
    for name in ("DRISHTI_HOME", "DRISHTI_DATA_DIR", "DRISHTI_TMP_DIR", "DRISHTI_LIB_PATH"):
        monkeypatch.delenv(name, raising=False)
    for name in ("HOME", "USERPROFILE"):
        monkeypatch.setenv(name, str(home))
    monkeypatch.setattr(tempfile, "tempdir", str(scratch))
    monkeypatch.setenv("DRISHTI_MODULES_HOME", str(mods))
    for name in foreign:
        monkeypatch.setenv(name, str(tmp_path / "old-copy"))
    try:
        code = D.main(["zzgroup"])
    except SystemExit as e:
        code = e.code
    out, err = capsys.readouterr()
    return code, out, err


def test_drishti_modules_home_alone_gives_the_module_s_command_group(tmp_path, monkeypatch, capsys):
    code, out, err = _outside(tmp_path, monkeypatch, capsys)
    assert code == 0 and "zz ran" in out, err
    assert "[NOTE] modules from DRISHTI_MODULES_HOME=" in err


def test_beside_another_foreign_folder_variable_it_is_an_old_setx_and_ignored(tmp_path, monkeypatch, capsys):
    code, _, err = _outside(tmp_path, monkeypatch, capsys, "DRISHTI_DATA_DIR")
    assert code == 2 and "invalid choice" in err and "[WARN] DRISHTI_MODULES_HOME=" in err

# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
