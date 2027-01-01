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
"""`drishti.py module app-add`: an approved GenUI application's export goes into a module folder (apps/<app>/ replaced whole, module.yaml
apps: names it, comments kept); an export that is not one, or names a path outside the folder, is refused and nothing is written."""
import json
import pathlib
import sys
import tempfile
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import genui_promote  # noqa: E402

V = "a" * 64


def export(app="limit-review", **extra):
    files = {f"{app}.app.yaml": f"rachana: 1.10\napp: {app}\n", f"pages/{app}-list.sutra.yaml": "rachana: 1.10\n",
             "app.lock": "{}\n", "review.json": "{}\n"}
    files.update(extra)
    return {"app": app, "version": V, "files": files}


class AppAdd(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.root = pathlib.Path(self.tmp.name)
        self.module = self.root / "acme"
        self.module.mkdir()
        (self.module / "module.yaml").write_text("# the acme module\nid: acme\nversion: 1.0.0\n", encoding="utf-8")

    def tearDown(self):
        self.tmp.cleanup()

    def write(self, doc) -> pathlib.Path:
        p = self.root / "export.json"
        p.write_text(json.dumps(doc), encoding="utf-8")
        return p

    def test_the_folder_is_written_and_the_manifest_names_it(self):
        out = genui_promote.app_add(self.write(export()), self.module)
        self.assertIn("module pack", out)
        self.assertTrue((self.module / "apps/limit-review/pages/limit-review-list.sutra.yaml").is_file())
        text = (self.module / "module.yaml").read_text(encoding="utf-8")
        self.assertTrue(text.startswith("# the acme module\n"), "comments kept")
        self.assertIn("apps: [limit-review]", text)
        (self.module / "apps/limit-review/pages/old.sutra.yaml").write_text("old", encoding="utf-8")
        genui_promote.app_add(self.write(export()), self.module)
        self.assertFalse((self.module / "apps/limit-review/pages/old.sutra.yaml").exists(), "the folder is replaced whole")
        self.assertEqual(text, (self.module / "module.yaml").read_text(encoding="utf-8"), "named once")

    def test_the_carried_documents_of_an_export_go_in_too(self):
        genui_promote.app_add(self.write(export(**{"brief.yaml": "brief: 3\n", "plan.yaml": "app-plan: 1\n", "README.md": "# x\n"})), self.module)
        for name in ("brief.yaml", "plan.yaml", "README.md"):
            self.assertTrue((self.module / "apps/limit-review" / name).is_file(), name)

    def test_both_list_forms_take_the_name(self):
        self.assertEqual(genui_promote.add_to_manifest("id: m\napps: [a-a]  # two\n", "b-b"), "id: m\napps: [a-a, b-b]\n")
        self.assertEqual(genui_promote.add_to_manifest("id: m\napps:\n  - a-a\n\nother: 1\n", "b-b"), "id: m\napps:\n  - a-a\n  - b-b\n\nother: 1\n")
        self.assertEqual(genui_promote.add_to_manifest("id: m\napps:\n  - a-a\n", "a-a"), "id: m\napps:\n  - a-a\n")
        with self.assertRaises(genui_promote.PromoteError):
            genui_promote.add_to_manifest("apps: a-a\n", "b-b")

    def test_what_is_not_an_export_is_refused_and_nothing_written(self):
        for doc, words in ((export(**{"../evil.sutra.yaml": "x"}), "is not a file"), (export(**{"pages/x.py": "x"}), "is not a file"),
                           ({"app": "ok-app", "version": V, "files": {}}, "no files"), ({"app": "Bad", "version": V, "files": {"a": "b"}}, "no application"),
                           ({"app": "ok-app", "version": "short", "files": {"a": "b"}}, "no version")):
            with self.assertRaises(genui_promote.PromoteError) as e:
                genui_promote.app_add(self.write(doc), self.module)
            self.assertIn(words, str(e.exception))
        d = export()
        del d["files"]["review.json"]
        with self.assertRaises(genui_promote.PromoteError):
            genui_promote.app_add(self.write(d), self.module)
        self.assertFalse((self.module / "apps").exists())
        with self.assertRaises(genui_promote.PromoteError):
            genui_promote.app_add(self.write(export()), self.root / "nowhere")

    def test_the_kernel_target_replaces_the_cores_folder_whole_and_leaves_the_build_documents_beside_it(self):
        kernel = self.root / "kernel-apps"
        (kernel / "limit-review" / "pages").mkdir(parents=True)
        (kernel / "limit-review" / "pages" / "old.sutra.yaml").write_text("old", encoding="utf-8")
        (kernel / "limit-review.brief.yaml").write_text("brief: 3\n", encoding="utf-8")
        out = genui_promote.app_add_kernel(self.write(export()), kernel)
        self.assertIn("the core serves it", out)
        self.assertTrue((kernel / "limit-review" / "app.lock").is_file())
        self.assertFalse((kernel / "limit-review" / "pages" / "old.sutra.yaml").exists(), "the folder is replaced whole")
        self.assertTrue((kernel / "limit-review.brief.yaml").is_file(), "the build documents beside the folder stay")
        with self.assertRaises(genui_promote.PromoteError):
            genui_promote.app_add_kernel(self.write(export()), self.root / "nowhere")

    def test_one_target_is_named(self):
        import types
        for a in (types.SimpleNamespace(export="x", module=None, kernel=None), types.SimpleNamespace(export="x", module="m", kernel="k")):
            self.assertEqual(genui_promote.cmd_app_add(None, a, []), 1)


if __name__ == "__main__":
    unittest.main()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
