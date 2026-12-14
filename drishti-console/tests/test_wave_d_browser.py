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

"""Wave D in Chromium, over the real server and console (tests/dist_stack.py: security on, a masked dataset, a local fake SMTP) with two fake HTTP
servers, one for a webhook and one for a text-message gateway. Set the ports with DRISHTI_RUPAKA_REPORT_SERVER_PORT and DRISHTI_RUPAKA_REPORT_CONSOLE_PORT (18949 and 17949 here);
never run with pytest -n.

wes subscribes rita, hana and ann with a webhook and texts (no AI summary: AI is not in this release's console); Run now: the fake SMTP holds
each person's own mail, the webhook server holds ONE signed post that holds no figure, the text gateway holds a text for the people who gave a number and none holds a
figure. The Excel export has native charts for a person who sees every column, and none for a column that is masked.
With DRISHTI_SHOTS set the documentation pictures are written.

Skipped when Playwright, Chromium or the built server jar is missing, or a scratch port is in use."""
from __future__ import annotations

import testenv  # noqa: E402 - a missing artefact fails in a drill, skips elsewhere (tools/testenv.py)
import hashlib
import hmac
import json
import os
import re
import shutil
import subprocess
import time
import zipfile

os.environ.setdefault("DRISHTI_RUPAKA_REPORT_SERVER_PORT", "18949")
os.environ.setdefault("DRISHTI_RUPAKA_REPORT_CONSOLE_PORT", "17949")

import pytest  # noqa: E402

pytest.importorskip("playwright.sync_api", reason="needs Playwright (pip install playwright)")
from playwright.sync_api import expect, sync_playwright  # noqa: E402

import rupaka_report_stack  # noqa: E402
from rupaka_report_helpers import open_report, settled, sign_in  # noqa: E402
from rupaka_report_stack import CONSOLE_URL, ROOT, api  # noqa: E402
from dist_stack import GROUP, HOOK_SECRET, REPORT, mail_stack  # noqa: E402
from fake_smtp import FakeSmtp  # noqa: E402

SECRET = HOOK_SECRET

#: one own stack with test_dist_browser.py (dist_stack.GROUP: one worker, one start)
import rupaka_assets as RA  # noqa: E402

pytestmark = [pytest.mark.xdist_group(GROUP), RA.requires_rupaka_pages]  # the BI product's pages are the rupaka console part's: deselected where it is not served (tests/rupaka_assets.py)


@pytest.fixture(scope="module")
def stack(request, tmp_path_factory):
    yield from mail_stack(request, tmp_path_factory)


@pytest.fixture(scope="module")
def smtp(stack):
    return stack.smtp


@pytest.fixture(scope="module")
def receiver(stack):
    return stack.receiver


@pytest.fixture(scope="module")
def browser(stack):
    with sync_playwright() as p:
        try:
            b = p.chromium.launch()
        except Exception as e:  # noqa: BLE001
            testenv.missing(f"needs Playwright's Chromium: {str(e)[:100]}")
        yield b
        b.close()


def shot(page, folder, name, **kw):
    """The documentation picture, only when DRISHTI_SHOTS is set."""
    if os.environ.get("DRISHTI_SHOTS"):
        target = ROOT / "docs" / folder
        target.mkdir(parents=True, exist_ok=True)
        page.evaluate("window.scrollTo(0, 0)")
        page.screenshot(path=str(target / name), **kw)


def test_a_subscription_with_a_webhook_and_texts(stack, browser, smtp, receiver):
    status, _ = api("PUT", "/me/phone", "rita", ["risk"], {"phone": "+44 20 7946 0001"})
    assert status == 200
    page = sign_in(browser, "wes")
    page.goto(CONSOLE_URL + "/reports/subscribe?type=report&id=" + REPORT + "&page=overview&title=Morning+desk+pack")
    expect(page.locator("[data-narrative]")).to_have_count(0)                       # no AI summary: AI is not in this release's console
    expect(page.locator("[data-webhooks]")).to_contain_text("ops")
    expect(page.locator("[data-sms]")).to_be_visible()
    page.fill('input[name="recipients"]', "rita, hana, ann")
    page.locator('input[name="webhooks"][value="ops"]').check()
    page.locator('input[name="sms"]').check()
    page.fill('input[name="phone"]', "+44 20 7946 0000")
    shot(page, "guides/img/bi-dist", "subscribe-form-channels.png")
    page.click("[data-subscribe-form] button[type=submit]")
    page.wait_for_url("**/reports?msg=**")
    row = page.locator('tr[data-row-name="Morning desk pack"]')
    row.get_by_role("button", name="Run now").click()
    expect(page.locator(".adm-msg")).to_contain_text("Morning desk pack:")
    deadline = time.time() + 30
    while time.time() < deadline and not (all(smtp.to(f"{u}@desk.test") for u in ("rita", "hana", "ann")) and receiver.on("/hook") and receiver.on("/sms")):
        time.sleep(0.2)

    rita, hana, ann = [FakeSmtp.html(smtp.to(f"{u}@desk.test")[0]) for u in ("rita", "hana", "ann")]
    assert all("written by an AI model" not in m for m in (rita, hana, ann))
    assert "DESK-FX" in hana and "DESK-FI" not in hana                               # still her own render
    page.reload()
    page.locator('tr[data-row-name="Morning desk pack"] summary').click()
    runs = page.locator('tr[data-row-name="Morning desk pack"] .dist-runs')
    expect(runs).to_contain_text("webhook:ops · sent")

    hooks = receiver.on("/hook")
    assert len(hooks) == 1, "one post for the run, not one per recipient"
    post = hooks[0]
    assert post["headers"]["x-drishti-event"] == "subscription"
    expect_sig = "sha256=" + hmac.new(SECRET.encode(), (post["headers"]["x-drishti-timestamp"] + "." + post["body"]).encode(), hashlib.sha256).hexdigest()
    assert post["headers"]["x-drishti-signature"] == expect_sig
    body = json.loads(post["body"])
    assert body["title"] == "Morning desk pack" and body["link"].startswith(CONSOLE_URL + "/bi/r/") and not re.search(r"\d{4,}", json.dumps({k: v for k, v in body.items() if k not in ("at", "link")}))
    texts = [json.loads(r["body"]) for r in receiver.on("/sms")]
    assert texts and all("is ready" in t["message"] and not re.search(r"-?\d[\d,]{4,}", t["message"].split("http")[0]) for t in texts), "a text holds a title and a link, no figure"
    assert {t["to"] for t in texts} <= {"+442079460001", "+442079460000"}
    page.context.close()


def test_the_excel_export_has_native_charts_and_a_masked_column_is_never_plotted(stack, browser, tmp_path):
    def export(user, scope=""):
        page = sign_in(browser, user)
        open_report(page, REPORT)
        settled(page)
        if scope:
            page.select_option("[data-export-scope]", scope)
        with page.expect_download() as d:
            page.click('[data-export-fmt="xlsx"]')
        path = tmp_path / f"{user}{'-' + scope if scope else ''}.xlsx"
        d.value.save_as(path)
        page.context.close()
        return path

    rita, ann = export("rita"), export("ann")
    one = export("rita", "by-desk") if os.environ.get("DRISHTI_SHOTS") else rita
    with zipfile.ZipFile(rita) as z:
        charts = [n for n in z.namelist() if n.startswith("xl/charts/chart")]
        assert charts and any(n.startswith("xl/drawings/drawing") for n in z.namelist())
        parts = {n: z.read(n).decode() for n in charts}
        assert all("<c:chartSpace" in p and "<c:ser>" in p for p in parts.values())
        wb = z.read("xl/workbook.xml").decode()
        assert "MTM by desk" in wb
    with zipfile.ZipFile(ann) as z:
        ann_charts = [n for n in z.namelist() if n.startswith("xl/charts/chart")]
    assert len(ann_charts) < len(charts), "a visual whose only measure is masked for ann has a data sheet and no chart"
    if os.environ.get("DRISHTI_SHOTS") and shutil.which("soffice") and shutil.which("pdftoppm"):
        out = tmp_path / "lo"
        out.mkdir()
        shutil.copy(one, out / "one.xlsx")
        subprocess.run(["soffice", "--headless", f"-env:UserInstallation=file://{out / 'profile'}", "--convert-to", "pdf", "--outdir", str(out), str(out / "one.xlsx")],
                       check=True, capture_output=True, timeout=180)
        subprocess.run(["pdftoppm", "-r", "70", "-png", str(out / "one.pdf"), str(out / "page")], check=True, timeout=60)
        # the first page whose picture is mostly chart: the pages after the About sheet; keep the second page of the workbook
        keep = os.environ.get("DRISHTI_SHOTS_KEEP")
        if keep:
            shutil.copytree(out, keep, dirs_exist_ok=True, ignore=shutil.ignore_patterns("profile"))
        pages = sorted(out.glob("page-*.png"), key=lambda p: int(p.stem.split("-")[1]))[1:2]       # the sheet after About: the data and its chart beside it, fitted to one page's width
        if pages:
            target = (ROOT / "docs" / "guides" / "img" / "bi-dist") if os.environ.get("DRISHTI_SHOTS") else out / "doc-shot"   # the docs folder only when retaking pictures
            target.mkdir(parents=True, exist_ok=True)
            subprocess.run(["convert", *map(str, pages), "+append", "-trim", "-bordercolor", "white", "-border", "14", "-quality", "85", str(target / "export-excel-chart.jpg")],
                           check=True, timeout=60)


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
