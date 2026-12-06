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

"""Builds a scratch settings folder and an application, then shows the layered list and the guarded writer. Standard library only.
Run: python settings_layers.py  (needs drishti-sdk/python on the path: run it from that folder with PYTHONPATH=.)"""
from __future__ import annotations

import tempfile
from pathlib import Path

from drishti_sdk import _where, settings          # _where: stand-in for the bootstrap; an application never imports it


def main() -> None:
    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp)
        envs, app = root / "envs", root / "app"
        envs.mkdir()
        (envs / "base.ini").write_text("drishti.home=/opt/drishti\n", encoding="utf-8")
        (app / "modules" / "demo").mkdir(parents=True)
        (app / "modules" / "demo" / "module.yaml").write_text("id: demo\n", encoding="utf-8")
        _where.register(root / "framework", app)          # what an application's bootstrap does
        print("written:", settings.write_app("demo", {"demo.limit": "5"}, envs).name)
        print("layered:", [f.name for f in settings.layered(envs)])
        print("keys   :", settings.read_all(settings.named(None, envs)))
        try:
            settings.write_app("demo", {"server.port": "1"}, envs)
        except settings.WriteRefused as e:
            print("refused:", e)


if __name__ == "__main__":
    main()
