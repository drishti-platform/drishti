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

"""Unit tests of the documentation consolidation tools (i7k): corpus manifest, moved.yaml, moved.py, dup_check.py, merge_audit.py."""
from __future__ import annotations

import re
import sys
from pathlib import Path

import pytest
import yaml

pytestmark = [pytest.mark.static, pytest.mark.needs_jar]

ROOT = Path(__file__).resolve().parents[1]
sys.path[:0] = [str(ROOT / "tools" / "docs")]
import corpus  # noqa: E402
import dup_check  # noqa: E402
import merge_audit  # noqa: E402
import moved  # noqa: E402


def test_every_rule_row_matches_and_totals_are_the_plans():
    rows, unmatched = corpus.build()
    assert unmatched == []
    n = corpus.counts(rows)
    assert len(rows) == 901                       # 897 before the overview, install, upgrade and known-limitations documents; 890 before the seven product document pages of Elements 5.3.0 and Rachana 1.13.0; 889 before the lookup connector's type README; 887 before the README files of the access review example application and of kernel/apps; 879 before the product documents gained eight pages: Elements 5.1.0's drishti-sandbox API and feature pages and its Sutra options topic, the math Quadrature reference, and Rachana 1.12.0's Kalpana first-hour guide and level 1.10, 1.11 and 1.12 specifications; 880 before the fragment library of a domain application left the Rachana intake; 879 before tutorial 34 (generate, review and ship an application); 880 before the two on-demand connector type READMEs left with their connectors and the price-history Bring your data guide arrived; 579 before Help took in the product documents (docs/products/<product>/, 301 generated pages, tools/docs/product_docs.py); 574 before the API pages of drishti-kits, inputs-more, math, math-finance and locale-hi were bundled; 572 before the Elements 5.0.0 release tree's own pages (SECURITY.md, docs/POLICY.md); 573 before the phone top bar tutorial was folded into the User guide; 569 before the Elements 5.0.0 product documents POLICY.md and WEB_COMPONENTS.md; 568 before docs/strategy/CAPABILITY_STATEMENT.md (the competitive analysis renamed and rewritten without product names); 567 before the delta and iceberg type READMEs (i12 memory-gate: the lake plugin's format names; the connector rows were 23); 566 before the hot memory mock-ups' README (docs/lenses/mockups/hot-memory, i12 H10); 557 before the hot-memory lens mock-up page (i12 H14) and the storage landing page and its seven store guides (i12 S-d); 550 before the four i11 tutorials 29–32 and the three Elements 4.1.0 API pages; 549 before S5 gave the postgres and aerospike connectors their type READMEs (docs/connectors/types; the aerospike plugin's own README went with its module); 550 before A1 S5 took config/bi/README.md out of the framework (the economics reports went to external_data, the themes to Rupaka); 545 before the four pictures of the Rachana Studio page (assets of the product documents); 544 before the Elements 4 product documents (one library page more); 543 before the one more generated page of the live path merge (i10b); 529 before the 14 Bring your data landing pages (i10b navigation, tools/docs/byd.py); 527 before the Elements 3.9.0 drishti-linked-brush and drishti-linked-chips API pages; 526 before the Elements 3.9.0 drishti-linked API page; 458 before the 68 Bring your data guides (i10b, tools/docs/byd.py); 457 before the Windows walkthrough (i10a); 460 before the AI guide, the AI examples and one more document left with Drishti AI (i10 W1); 396 before Elements 3.8.0's 63 per-library API pages (docs/products/elements/v4.2.0/docs/api) and its one new tree document; 395 before the UI kit fragments reference (i9f CB10); 394 before the I9F carried-items plan (deleted at the tag, like the other plan documents); 404 before the consolidation of the removed banking documents left it (10 rows of deleted documents dropped); 455 before the banking application left with its 49 documents (i9e: its guides, lens mock-ups, load pages, contracts, plans and tutorials); main's 410, i8's eight documents, the six tools/loaders READMEs and their six generated Help pages (docs/loaders), the 24 load guides (docs/guides/loads) and three more generated pages (the table catalogue), the production standard, and two kept documents of i9c, and four i9d plan documents (deleted at the tag), the views guide and three more product documents (Rachana's two guides and its level 1.4 specification)
    assert (n["merge"], n["delete"], n["generate"], n.get("move", 0), n["rename"], n["connector"]) == (96, 81, 561, 0, 2, 24)   # 554 before the seven product document pages of Elements 5.3.0 and Rachana 1.13.0; 546 before the eight product document pages of Elements 5.1.0, math and Rachana 1.12.0; 547 before the fragment library of a domain application left the Rachana intake; 546 and 25 before the two on-demand connector type READMEs left (the price-history guide is generated); the three strategy documents removed from the public repository are deletions; 63 deletions before the engine integration design and the R2 cut plan (both built) left the kept plans; 62 deletions before docs/plans/H2_INVENTORY.md (a built plan) left the kept plans (i12)
    assert len({r[0] for r in rows}) == len(rows)


def test_classify_first_match_wins():
    assert corpus.classify("docs/guides/PVF_LOADING.md")[0] == "rename"
    assert corpus.classify("modules/banking/guides/VAR_GUIDE.md")[0] == "keep"
    assert corpus.classify("docs/guides/FUNCTIONS.md")[0] == "generate"
    assert corpus.classify("docs/architecture/FIGMA_INTEGRATION.md")[0] == "delete"
    assert corpus.classify("README.md")[0] == "keep"
    assert corpus.classify("nowhere/unknown.md") is None


def test_manifest_lists_every_tracked_markdown_file():
    manifest = {r["path"]: r["class"] for r in yaml.safe_load((ROOT / "config" / "docs-corpus.yaml").read_text(encoding="utf-8"))["files"]}
    tracked = set(corpus.tracked())
    assert not tracked - set(manifest), "tracked Markdown files missing from config/docs-corpus.yaml (python3 tools/docs/corpus.py --write)"
    gone = set(manifest) - tracked
    assert all(manifest[p] in ("merge", "delete", "move", "rename") for p in gone), "an entry that is no longer tracked must be a moved/removed one"


def test_manifest_and_moved_yaml_are_what_the_rules_give():
    assert corpus.main(["--check"]) == 0


def test_moved_yaml_covers_every_file_that_goes():
    rows, _ = corpus.build()
    goes = {r[0] for r in rows if r[1] in ("merge", "delete", "move", "rename")}
    assert goes <= set(moved.table())
    assert moved.table()["docs/architecture/DOCS_PLAN.md"] == ""
    assert moved.table()["docs/guides/PVF_LOADING.md"] == "modules/banking/guides/BANK_DATA_GUIDE.md"


ROWS = [{"from": "docs/architecture/ACCESS_MODEL.md", "to": "docs/architecture/KERNEL_AND_MODULES.md", "how": "merge"},
        {"from": "docs/plans/LAUNCHER_REVIEW.md", "to": "", "how": "delete"}]


def test_sweep_rewrites_full_paths_and_unique_names_and_lists_deleted():
    files = {"A.java": "// see docs/architecture/ACCESS_MODEL.md section 3\n", "B.py": "# ACCESS_MODEL.md\n",
             "C.py": "# docs/plans/LAUNCHER_REVIEW.md\n", "D.py": "x = 1\n"}
    changed, left = moved.sweep(files, ROWS)
    assert changed == {"A.java": "// see docs/architecture/KERNEL_AND_MODULES.md section 3\n", "B.py": "# KERNEL_AND_MODULES.md\n"}
    assert left == ["C.py: names the deleted docs/plans/LAUNCHER_REVIEW.md"]
    assert moved.hint("docs/plans/LAUNCHER_REVIEW.md", ROWS).endswith("was deleted")


def test_verify_accepts_comments_tests_document_references_and_the_plans_decisions_only():
    diff = "+++ b/src/Main.java\n-// docs/A.md\n+// docs/B.md\n+++ b/tools/test_x.py\n-x = 'docs/A.md'\n+x = 'docs/B.md'\n"
    assert moved.verify_diff(diff) == []
    ref = "+++ b/src/Main.java\n-String s = \"docs/A.md\";\n+String s = \"docs/guides/B_GUIDE.md#3-x\";\n"
    assert moved.verify_diff(ref) == [] and len(moved.classify(ref, [])["reference"]) == 2     # only the document it names changed
    code = "+++ b/src/Main.java\n-int n = 1;\n+int n = 2;\n"
    assert len(moved.verify_diff(code)) == 2
    rules = [{"decision": "D5", "paths": ["src/*.java"]}]
    assert moved.classify(code, rules) == {"D5": ["src/Main.java: -int n = 1;", "src/Main.java: +int n = 2;"]}
    assert all(r["decision"] and r["paths"] for r in moved.intended())     # the plan's list: every entry names its decision and its files


def test_dup_check_finds_a_repeated_run_an_owned_command_a_settings_row_and_repeated_text():
    run = "```\npython3 tools/drishti.py setup\npython3 tools/drishti.py lake demo\npython3 tools/drishti.py start all\n```\n"
    para = " ".join(f"word{i}" for i in range(60))
    texts = {"docs/A.md": run + "\n" + para + "\n", "docs/B.md": run.replace("python3 tools", "py -3.13 tools") + "\n" + para + "\n| `DRISHTI_X` | y |\n",
             "docs/tutorials/01-x.md": run}
    owners = {"owners": [{"pattern": r"drishti\.py\s+setup", "home": "docs/DEPLOYMENT_AND_QA_GUIDE.md"}]}
    f = dup_check.analyse(texts, owners)
    assert len(f["runs"]) == 1 and "docs/A.md and docs/B.md" in f["runs"][0]
    assert len(f["owned"]) == 2          # the tutorial is exempt
    assert len(f["settings"]) == 1
    assert f["text"] and "docs/A.md and docs/B.md" in f["text"][0]
    owners["allow_runs"] = [["docs/A.md", "docs/B.md", "both are a quick path"]]
    assert dup_check.analyse(texts, owners)["runs"] == []


def test_dup_check_report_mode_exits_zero():
    assert dup_check.main(["--top", "0"]) == 0


def test_merge_audit_finds_a_lost_heading_and_a_lost_block_and_honours_the_log():
    src = {"old.md": "# Old\n## Keep me\ntext\n```\nmvn -q package\n```\n## Lost\n```\nrm -rf x\n```\n"}
    homes = {"old.md": "new.md"}
    docs = {"new.md": "# New\n## Keep me\n```\nmvn   -q package\n```\n"}
    bad = merge_audit.audit(src, homes, docs)
    assert any("heading 'Lost'" in b for b in bad) and any("rm -rf x" in b for b in bad) and not any("Keep me" in b for b in bad)
    log = merge_audit.parse_log("old.md | Lost | dropped as a duplicate of new.md\nold.md | rm -rf x | duplicate of new.md\nold.md | Old | title\n")
    assert merge_audit.audit(src, homes, docs, log) == []


def test_merge_audit_over_the_tree_finds_nothing_missing_with_both_merge_logs(capsys):
    d = ROOT / "tools" / "docs"
    assert merge_audit.main(["--show", "0", "--log", str(d / "merge_log_A.txt"), "--log", str(d / "merge_log_B.txt"), "--log", str(d / "merge_log_N_A.txt"), "--log", str(d / "merge_log_N_B.txt"), "--log", str(d / "merge_log_N_T.txt"), "--log", str(d / "merge_log_N_L.txt"), "--log", str(d / "merge_log_N_F.txt"), "--log", str(d / "merge_log_N_I9E.txt"), "--log", str(d / "merge_log_N_S14.txt")]) == 0
    assert "81 merged sources audited, 0 items not found" in capsys.readouterr().out   # 87 before the three strategy documents became deletions and three merge homes left; 127 before i9e: 38 merged into documents that left with the banking application


# i7m, plan section 5: a document's appended parts take the next numbers, so no two headings of one level carry the same leading number
# (a link to "section 3" and an anchor "#3-..." would otherwise name two places). The documents below are repaired by the guide merges of
# i7n; the second test keeps this list honest (a repaired document must leave it).
NUMBERING_PENDING_I7N: set[str] = set()
_NUMBERED = re.compile(r"(#{2,6}) (\d+(?:\.\d+)*)\.? ")


def _duplicate_numbers(path: str) -> list[str]:
    seen: dict[tuple[int, str], int] = {}
    out, fence = [], False
    for i, line in enumerate((ROOT / path).read_text(encoding="utf-8").splitlines(), 1):
        if line.lstrip().startswith("```"):
            fence = not fence
        elif not fence and (m := _NUMBERED.match(line)):
            key = (len(m.group(1)), m.group(2))
            if key in seen:
                out.append(f"{path}:{i}: two level-{key[0]} headings numbered {key[1]} (the other at line {seen[key]})")
            seen.setdefault(key, i)
    return out


def _numbered_documents() -> list[str]:
    return [p for p in corpus.tracked() if p.startswith("docs/") and not p.startswith(("docs/products/", "docs/contracts/packs/"))]


def test_no_document_numbers_two_headings_alike():
    bad = [x for p in _numbered_documents() if p not in NUMBERING_PENDING_I7N for x in _duplicate_numbers(p)]
    assert not bad, "\n".join(bad)


def test_the_numbering_pending_list_is_honest():
    fixed = [p for p in sorted(NUMBERING_PENDING_I7N) if not _duplicate_numbers(p)]
    assert not fixed, f"repaired: take these out of NUMBERING_PENDING_I7N: {fixed}"


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]


def test_merge_audit_takes_a_heading_named_by_its_digest():
    """A log line may name a heading by the digest of its words, so a public log never repeats words it may not carry."""
    key = merge_audit.head_key("7.4 Some Heading")
    log = merge_audit.parse_log(f"old.md | {merge_audit.digest(key)} | the new home\n")
    assert merge_audit.audit({"old.md": "# Some Heading\n"}, {"old.md": "new.md"}, {"new.md": "# Other\n"}, log) == []
    assert merge_audit.audit({"old.md": "# Some Heading\n"}, {"old.md": "new.md"}, {"new.md": "# Other\n"}, set()) != []
