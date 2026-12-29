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


"""A distribution's ``brand.product_short`` reaches the console and the order of its settings holds: command line, then environment
(``DRISHTI_CONSOLE__UI__PRODUCT_SHORT``), then the site's file (application.local.yaml), then the distribution's brand, then the default (blank:
the shell model derives the product's first word). The recordings under tests/answers are the server's own answers (ConsoleAnswersRecordTest)."""
import shutil
from pathlib import Path
from types import SimpleNamespace

import pytest

from conftest import CONSOLE, FakeBackend
from core import shell_model
from core.app import create_app
from core.config import load_settings

ENV = "DRISHTI_CONSOLE__UI__PRODUCT_SHORT"


def _short(argv, config=CONSOLE / "config"):
    app = create_app(load_settings(config, argv))
    app.state.backend = FakeBackend()
    return app, app.state.settings.get("ui.product_short")


@pytest.mark.parametrize("name,short", [("all", "Drishti"), ("kernel", "Drishti"), ("finance", "Finance"), ("public-sector", "Public sector"),
                                        ("kalpana-studio", "Kalpana")])
def test_each_distributions_brand_sets_the_short_name(monkeypatch, name, short):
    monkeypatch.delenv(ENV, raising=False)
    app, got = _short([f"--distribution={name}"])
    assert got == short
    brand = shell_model._brand(SimpleNamespace(app=app), {})
    assert brand["product_short"] == short and brand["product"]


def test_command_line_beats_environment_beats_file_beats_distribution(monkeypatch, tmp_path):
    cfg = tmp_path / "config"
    cfg.mkdir()
    shutil.copy(CONSOLE / "config" / "application.yaml", cfg / "application.yaml")
    monkeypatch.delenv(ENV, raising=False)
    monkeypatch.delenv("DRISHTI_SITE_DIR", raising=False)
    assert _short(["--distribution=finance"], cfg)[1] == "Finance"                      # the distribution's brand, over the blank default
    (cfg / "application.local.yaml").write_text("ui:\n  product_short: FromFile\n", encoding="utf-8")
    assert _short(["--distribution=finance"], cfg)[1] == "FromFile"                     # the site's file over the distribution
    monkeypatch.setenv(ENV, "FromEnv")
    assert _short(["--distribution=finance"], cfg)[1] == "FromEnv"                      # the environment over the file
    assert _short(["--distribution=finance", "--ui.product_short=FromCli"], cfg)[1] == "FromCli"   # the command line over the environment


def test_a_blank_short_name_falls_back_to_the_products_first_word():
    app = SimpleNamespace(state=SimpleNamespace(templates=SimpleNamespace(env=SimpleNamespace(globals={"PRODUCT": "Acme Risk Platform", "PRODUCT_SHORT": ""}))))
    assert shell_model._brand(SimpleNamespace(app=app), {})["product_short"] == "Acme"
    app.state.templates.env.globals["PRODUCT"] = "Solo"
    assert shell_model._brand(SimpleNamespace(app=app), {})["product_short"] == "Solo"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
