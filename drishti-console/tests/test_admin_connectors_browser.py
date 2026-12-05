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

"""Admin → Connectors in a real browser: a connector is created from a form generated from the plugin's settings (a literal credential is refused, an
environment reference accepted), tested, saved, edited through the YAML tab and back, switched off, and deleted; a connector packs use asks before it
is switched off; two editors cannot overwrite each other. Keyboard and phone width are covered. Runs Chromium through Playwright against a console with a
stand-in server that keeps the files in memory; skipped when Playwright or its Chromium is missing."""
import re
import socket
import threading
import time

import pytest

pytest.importorskip("playwright.sync_api", reason="needs Playwright (pip install playwright)")

import select_helpers as S  # noqa: E402
from conftest import CONSOLE, FakeBackend  # noqa: E402
from core.backend import BackendError  # noqa: E402
from test_live_tabs_browser import browser  # noqa: E402,F401 - the shared browser fixture


def _free_port() -> int:
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        return s.getsockname()[1]


def _spec(name, type="string", required=False, default=None, description="", secret=False, group="connection"):
    return {"name": name, "type": type, "required": required, "default": default, "description": description, "secret": secret, "group": group}


PLUGINS = [
    {"name": "file", "tls": False, "declared": True, "settings": [_spec("root", "path", True, None, "Folder of documents"), _spec("lookback-days", "int", False, None, "Days of history", group="tuning")]},
    {"name": "jdbc", "tls": True, "declared": True, "settings": [
        _spec("url", "string", True, None, "JDBC URL"), _spec("user", description="Database user"), _spec("password", secret=True, description="Database password"),
        _spec("pool-size", "int", False, "4", "Connections", group="tuning"),
        _spec("tls.enabled", "boolean", False, "false", "Use TLS", group="tls"), _spec("tls.ca-file", "path", False, None, "Trust: a PEM file of CA certificates", group="tls"),
        _spec("tls.truststore-password", secret=True, description="Truststore password", group="tls")]},
]


def _flat(text):
    """The few YAML shapes the stand-in understands: top-level scalars, kinds: [a, b], and a settings: mapping one level deep."""
    out = {"plugin": None, "enabled": True, "kinds": [], "description": "", "settings": {}}
    section = None
    for line in text.splitlines():
        if not line.strip() or line.lstrip().startswith("#"):
            continue
        if line.startswith("settings:"):
            section = "settings"
            continue
        m = re.match(r"^(\s*)([\w.\-]+):\s*(.*)$", line)
        if not m:
            raise ValueError("cannot read: " + line)
        indent, key, val = m.groups()
        if indent and section == "settings":
            out["settings"][key] = val.strip("'\"")
        else:
            section = None
            if key == "kinds":
                out["kinds"] = [x.strip() for x in val.strip("[]").split(",") if x.strip()]
            elif key == "enabled":
                out["enabled"] = val.strip().lower() != "false"
            else:
                out[key] = val
    if not out["plugin"]:
        raise ValueError("'plugin' is required")
    return out


def _text(d):
    lines = [f"plugin: {d['plugin']}"]
    if d.get("enabled") is False:
        lines.append("enabled: false")
    if d.get("description"):
        lines.append(f"description: {d['description']}")
    if d.get("kinds"):
        lines.append("kinds: [" + ", ".join(d["kinds"]) + "]")
    if d.get("settings"):
        lines.append("settings:")
        lines += [f"  {k}: {v}" for k, v in d["settings"].items()]
    return "\n".join(lines) + "\n"


class ConnectorBackend(FakeBackend):
    """A stand-in server for Admin → Connectors that keeps files in memory, versions them, and enforces If-Match and the confirmation."""

    def __init__(self):
        super().__init__()
        self.files = {"item-store": {"text": "plugin: file\nkinds: [item]\nsettings:\n  root: /data/items\n", "v": 1, "history": [], "template": "lakepack"}}
        self.used = {"item-store": [{"pack": "lakepack", "kinds": ["item"]}]}
        self.calls = []
        self.tests = []

    def row(self, name):
        f = self.files[name]
        d = _flat(f["text"])
        return {"name": name, "origin": "file", "plugin": d["plugin"], "kinds": d["kinds"], "description": d["description"], "enabled": d["enabled"],
                "state": "RUNNING" if d["enabled"] else "DISABLED", "health": "UP" if d["enabled"] else None, "updated": "2026-10-06T09:00:00Z", "etag": f"v{f['v']}",
                "problems": [], "usedBy": self.used.get(name, []), "template": f.get("template")}

    def detail(self, name):
        f = self.files[name]
        d = _flat(f["text"])
        return {**self.row(name), "settings": d["settings"], "text": f["text"], "file": f"/srv/config/connectors/{name}.yaml",
                "history": [{"id": h[0], "at": "2026-10-06T08:00:00Z", "bytes": len(h[1])} for h in reversed(f["history"])]}

    def draft_text(self, body):
        if "text" in body:
            _flat(body["text"])
            return body["text"]
        return _text(body)

    async def admin(self, method, path, ident, body=None, timeout=None, headers=None, **params):
        self.calls.append((method, path, body, headers, params))
        if path == "/connectors" and method == "GET":
            return {"connectors": [self.row(n) for n in sorted(self.files)], "directory": "/srv/config/connectors", "watch": "WATCHING", "misnamed": [],
                    "fileProblems": {}, "deprecated": [], "knownKinds": ["item", "thing"]}
        if path == "/connectors/plugins":
            return {"plugins": PLUGINS}
        m = re.match(r"^/connectors/([^/]+)(?:/(\w+)(?:/(.+))?)?$", path)
        if not m:
            return await super().admin(method, path, ident, body, **params)
        name, action, extra = m.groups()
        if action == "suggestion":
            raise BackendError(404, "DRS-5033", "no loaded pack suggests a connector")
        if action == "parse":
            try:
                d = _flat(body["text"])
            except ValueError as e:
                return {"problems": [{"level": "error", "field": "yaml", "message": str(e)}]}
            return {**d, "problems": []}
        if action == "render":
            return {"text": self.draft_text(body)}
        if action == "validate":
            text = self.draft_text(body)
            if re.search(r"pool-size: (?!\d+$)", text, re.M):
                return {"ok": False, "problems": [{"level": "error", "field": "settings.pool-size", "message": "a whole number"}]}
            return {"ok": True, "problems": []}
        if action == "test":
            text = self.draft_text(body) if body else self.files[name]["text"]
            d = _flat(text)
            self.tests.append(d)
            if "unreachable" in d["settings"].get("url", ""):
                return {"connector": name, "ok": False, "health": "DOWN", "ms": 3, "error": "PKIX path building failed", "kinds": [], "warnings": [],
                        "hint": "The server's certificate is not trusted. Put the certificate authority that signed it into the truststore."}
            return {"connector": name, "ok": True, "health": "UP", "ms": 4, "error": None, "hint": None, "warnings": [],
                    "kinds": [{"kind": k, "exact": True, "note": "", "dates": [{"date": "2026-10-05", "rows": 7}]} for k in d["kinds"]]}
        if action == "history" and extra:
            return {"name": name, "id": extra, "text": dict(self.files[name]["history"])[extra]}
        if method == "GET" and not action:
            if name not in self.files:
                raise BackendError(404, "DRS-5033", f"no connector named '{name}'")
            return self.detail(name)
        etag = (headers or {}).get("If-Match")
        if method == "PUT":
            text = self.draft_text(body)
            d = _flat(text)
            if re.search(r"pool-size: (?!\d+$)", text, re.M):
                raise BackendError(422, "DRS-5031", "the connector is not valid: settings.pool-size: a whole number")
            if re.search(r"password: (?!\$\{)", text):
                raise BackendError(422, "DRS-5031", "the connector is not valid: settings.password: a credential is never written into a connector file")
            f = self.files.get(name)
            if f and etag != f"v{f['v']}":
                raise BackendError(409, "DRS-5032", f"connector '{name}' changed since you read it (now v{f['v']}, you have {etag}); reload it and apply your edit again")
            if f:
                f["history"].append((f"2026100{f['v']}T000000000", f["text"]))
                f["text"], f["v"] = text, f["v"] + 1
            else:
                self.files[name] = {"text": text, "v": 1, "history": []}
            return self.detail(name) | {"changed": list(d["settings"]), "warnings": []}
        if action == "enabled":
            f = self.files[name]
            if not body["enabled"] and self.used.get(name) and params.get("confirm") != "true":
                raise BackendError(409, "DRS-5032", "disabling connector would stop serving pack lakepack (item); repeat with confirm=true to go ahead")
            d = _flat(f["text"])
            d["enabled"] = body["enabled"]
            f["history"].append((f"2026100{f['v']}T000000000", f["text"]))
            f["text"], f["v"] = _text(d), f["v"] + 1
            return self.detail(name)
        if method == "DELETE":
            if self.files[name].get("template"):
                raise BackendError(409, "DRS-5032", f"connector '{name}' is named by a pack's template")
            del self.files[name]
            return {"name": name, "deleted": True}
        return {}


@pytest.fixture(scope="module")
def conn_console():
    import uvicorn

    from core.app import create_app
    from core.config import load_settings

    app = create_app(load_settings(CONSOLE / "config"))
    app.state.backend = ConnectorBackend()
    port = _free_port()
    server = uvicorn.Server(uvicorn.Config(app, host="127.0.0.1", port=port, log_level="warning", timeout_graceful_shutdown=2))
    thread = threading.Thread(target=server.run, daemon=True)
    thread.start()
    deadline = time.monotonic() + 15
    while not server.started and time.monotonic() < deadline:
        time.sleep(0.05)
    assert server.started, "the console did not start"
    yield f"http://127.0.0.1:{port}", app.state.backend
    server.should_exit = True
    thread.join(10)


def test_edit_test_save_disable_and_uninstall_is_the_only_way_out(browser, conn_console):
    """Creating a connector is the connector designer's (test_connector_designer_browser.py: New connector and "n" open it); a
    connector the designer made is edited here: the form from its plugin's settings, the secrets rule, Test, Save, history, Disable and
    Uninstall."""
    url, backend = conn_console
    backend.files["orders-db"] = {"text": "plugin: jdbc\nkinds: [item]\nsettings:\n  url: jdbc:postgresql://db.example.com:5432/orders\n"
                                          "  user: drishti\n  password: ${ORDERS_DB_PASSWORD}\n", "v": 1, "history": []}
    page = browser.new_page()
    page.on("dialog", lambda d: d.accept())
    page.goto(url + "/admin/connectors")
    assert "item-store" in page.locator("[data-list]").inner_text()
    assert page.locator("[data-new]").get_attribute("href").endswith("/build/connector/designer")   # one way to create: the designer

    # --- the editor: the form is generated from the plugin's settings
    page.locator("tr[data-conn='orders-db']").get_by_role("button", name="Edit orders-db").click()
    dlg = page.locator("[data-edit-dialog]")
    dlg.locator("[data-f-description]").wait_for()
    assert dlg.locator("[data-f-name]").get_attribute("readonly") is not None                     # the name is the file name: it does not change
    assert dlg.locator("[data-f-plugin] .di-select-control").get_attribute("aria-disabled") == "true"
    for s in ("url", "user", "password", "pool-size", "tls.enabled", "tls.ca-file", "tls.truststore-password"):
        assert dlg.locator(f"[data-setting='{s}']").count() == 1, s
    assert dlg.locator("[data-group='tls'] legend").inner_text() == "TLS"                         # a TLS section because the plugin supports TLS
    assert dlg.locator("[data-setting='root']").count() == 0                                      # no file plugin's fields
    assert dlg.locator("[data-setting='url']").get_attribute("aria-required") == "true"
    assert "(required)" in dlg.locator(".di-form-field:has(> [data-setting='url']) > label").inner_text()
    assert dlg.locator("[data-setting='pool-size']").get_attribute("placeholder") == "4"          # defaults show as placeholders
    assert dlg.locator("[data-setting='user']").input_value() == "drishti"

    # a literal credential is refused with a clear message, and nothing is sent
    sent = len(backend.calls)
    dlg.locator("[data-setting='password']").fill("hunter2")
    dlg.locator("[data-save]").click()
    err = dlg.locator(".di-form-field:has(> [data-setting='password']) > .di-msg").inner_text()
    assert "never written into a connector file" in err and "${PASSWORD}" in err
    assert dlg.locator("[data-setting='password']").get_attribute("aria-invalid") == "true"
    assert not any(c[0] == "PUT" for c in backend.calls[sent:])
    assert dlg.locator("[data-setting='password']").get_attribute("type") == "password"            # a secret field is masked while it is typed
    assert "Not saved" in dlg.locator("[data-edit-msg]").inner_text()
    dlg.locator("[data-test]").click()                                                              # Test connection says why it did not try, instead of nothing
    assert "Not tried" in dlg.locator("[data-edit-msg]").inner_text()
    dlg.locator("[data-setting='password']").fill("${ORDERS_DB_PASSWORD}")

    # test: the Test tab shows what the throwaway instance found
    dlg.locator("[data-test]").click()
    dlg.locator("[data-test-out] table").wait_for()
    out = dlg.locator("[data-test-out]").inner_text()
    assert "Reachable" in out and "2026-10-05" in out and "item" in out
    assert backend.tests[-1]["settings"]["url"].startswith("jdbc:postgresql://db.example")
    dlg.locator("[data-tab='form']").click()
    dlg.locator("[data-setting='url']").fill("jdbc:postgresql://unreachable.example.com/orders")
    dlg.locator("[data-test]").click()
    dlg.locator("[data-test-out] .conn-hint-box").wait_for()
    assert "certificate is not trusted" in dlg.locator("[data-test-out]").inner_text()           # TLS errors in words
    dlg.locator("[data-tab='form']").click()
    dlg.locator("[data-setting='url']").fill("jdbc:postgresql://db.example.com:5432/orders")

    # --- the YAML tab and the form edit one draft
    dlg.locator("[data-tab='yaml']").click()
    yaml = dlg.locator("[data-yaml]")
    assert "url: jdbc:postgresql://db.example.com:5432/orders" in yaml.input_value()
    # typed into the code editor as a person types (CodeMirror's +input), then the form tab clicked: the editor's blur is the text area's
    # "change" (upgradeCodeArea), straight after its "input" events
    page.wait_for_function("() => !!(document.querySelector('[data-yaml]').drishtiCode || {}).cm")
    yaml.evaluate("e => { window.__changes = 0; e.addEventListener('change', () => { window.__changes++; }); }")
    yaml.evaluate("""e => { const cm = e.drishtiCode.cm, end = { line: cm.lastLine(), ch: cm.getLine(cm.lastLine()).length };
      cm.focus(); cm.setCursor(end); cm.replaceRange((cm.getLine(cm.lastLine()) ? '\\n' : '') + '  pool-size: 12', end, end, '+input'); }""")
    dlg.locator("[data-tab='form']").click()
    dlg.locator("[data-setting='pool-size']").wait_for()
    page.wait_for_function("() => document.querySelector('[data-setting=\"pool-size\"]').value === '12'")   # the YAML edit reached the form
    assert page.evaluate("window.__changes") == 1                                                  # one "change" on leaving, none for the page's own text
    dlg.locator("[data-f-description]").fill("Orders database")
    with page.expect_navigation():                                                                  # Save calls reloadSoon(): the next step runs on the reloaded page
        dlg.locator("[data-save]").click()
    page.wait_for_function("() => document.querySelector('tr[data-conn=\"orders-db\"] .text-muted-d') !== null && document.body.innerText.includes('Orders database')", timeout=15000)
    assert "pool-size: 12" in backend.files["orders-db"]["text"] and "description: Orders database" in backend.files["orders-db"]["text"]
    assert "${ORDERS_DB_PASSWORD}" in backend.files["orders-db"]["text"] and "hunter2" not in backend.files["orders-db"]["text"]
    assert backend.files["orders-db"]["v"] == 2
    assert "jdbc" in page.locator("tr[data-conn='orders-db']").inner_text()

    # history: the earlier text is kept; the diff shows the change
    page.locator("tr[data-conn='orders-db']").get_by_role("button", name="Edit orders-db").click()
    dlg = page.locator("[data-edit-dialog]")
    dlg.locator("[data-tab='history']").click()
    assert not dlg.locator("[data-save]").is_visible() and not dlg.locator("[data-test]").is_visible()   # nothing in the draft to test or save on this tab
    assert re.search(r"\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2} \S+", dlg.locator("[data-history] td").first.inner_text())     # when, in the page's zone, with the zone named
    dlg.get_by_role("button", name=re.compile("Show what changed")).first.click()
    dlg.locator("[data-diff]:not([hidden])").wait_for()
    diff = dlg.locator("[data-diff]").inner_text()
    assert "--- 2026" in diff and "+++ current text" in diff and "+ description: Orders database" in diff and "+   pool-size: 12" in diff
    dlg.locator("[data-close]").click()

    # --- disable and enable from the list (nothing uses it: no question)
    with page.expect_navigation():                                                                  # Disable calls reloadSoon()
        page.locator("tr[data-conn='orders-db']").get_by_role("button", name="Disable orders-db").click()
    page.wait_for_function("() => (r => r && r.innerText.includes('disabled'))(document.querySelector('tr[data-conn=\"orders-db\"]'))", timeout=15000)
    assert _flat(backend.files["orders-db"]["text"])["enabled"] is False

    # --- one way out for a file connector: Uninstall (archived, restorable), no separate Delete
    row = page.locator("tr[data-conn='orders-db']")
    assert row.get_by_role("button", name="Delete orders-db").count() == 0
    assert row.get_by_role("button", name="Uninstall orders-db").count() == 1
    page.close()


def test_a_connector_packs_use_asks_before_it_is_switched_off_and_is_never_deleted(browser, conn_console):
    url, backend = conn_console
    page = browser.new_page()
    page.goto(url + "/admin/connectors")
    row = page.locator("tr[data-conn='item-store']")
    assert row.get_by_role("button", name="Delete item-store").count() == 0                       # a pack's connector: reset or disable
    assert row.get_by_role("button", name=re.compile("Reset item-store to the default of pack lakepack")).count() == 1
    assert "lakepack" in row.inner_text()                                                          # who uses it, on the row
    row.get_by_role("button", name="Disable item-store").click()
    conf = page.locator("[data-confirm-dialog]")
    conf.wait_for()
    assert "pack lakepack (item)" in conf.inner_text()
    conf.locator("[data-confirm-no]").click()
    assert _flat(backend.files["item-store"]["text"])["enabled"] is True
    row.get_by_role("button", name="Disable item-store").click()
    with page.expect_navigation():                                                                  # Disable calls reloadSoon()
        conf.locator("[data-confirm-yes]").click()
    page.wait_for_function("() => (r => r && r.innerText.includes('disabled'))(document.querySelector('tr[data-conn=\"item-store\"]'))", timeout=15000)
    assert any(c[4].get("confirm") == "true" for c in backend.calls if c[1] == "/connectors/item-store/enabled")
    with page.expect_navigation():                                                                  # Enable calls reloadSoon()
        page.locator("tr[data-conn='item-store']").get_by_role("button", name="Enable item-store").click()
    page.wait_for_function("() => (r => r && r.innerText.includes('running'))(document.querySelector('tr[data-conn=\"item-store\"]'))", timeout=15000)
    page.close()


def test_a_stale_edit_is_a_conflict_and_offers_the_current_version(browser, conn_console):
    url, backend = conn_console
    page = browser.new_page()
    page.goto(url + "/admin/connectors")
    page.locator("tr[data-conn='item-store']").get_by_role("button", name="Edit item-store").click()
    dlg = page.locator("[data-edit-dialog]")
    dlg.locator("[data-f-description]").wait_for()
    dlg.locator("[data-f-description]").fill("my edit")
    backend.files["item-store"]["v"] += 1                                                          # somebody else saved in between
    dlg.locator("[data-save]").click()
    msg = dlg.locator("[data-edit-msg]")
    page.wait_for_function("() => document.querySelector('[data-edit-msg]').innerText.includes('changed since you read it')")
    assert msg.get_by_role("button", name="Load the current version").is_visible()
    page.close()


def test_the_editor_works_from_the_keyboard(browser, conn_console):
    url, backend = conn_console
    page = browser.new_page()
    page.goto(url + "/admin/connectors")
    page.keyboard.press("/")
    assert page.evaluate("() => document.activeElement.hasAttribute('data-filter')")
    page.locator("[data-filter]").fill("item")
    assert page.locator("tr[data-conn='item-store']").is_visible()
    page.locator("[data-filter]").fill("zzz")
    assert page.locator("tr[data-conn='item-store']").is_hidden() and page.locator("[data-filter-none]").is_visible()
    page.locator("[data-filter]").fill("")
    page.locator("h1").click()
    page.keyboard.press("n")                                                                       # n opens the connector designer (New connector)
    page.wait_for_url("**/build/connector/designer")
    page.goto(url + "/admin/connectors")
    edit = page.locator("tr[data-conn='item-store']").get_by_role("button", name="Edit item-store")
    edit.focus()
    page.keyboard.press("Enter")                                                                   # the editor from the keyboard
    dlg = page.locator("[data-edit-dialog]")
    dlg.locator("[data-f-description]").wait_for()
    assert dlg.get_attribute("aria-labelledby") == "connTitle"
    tab = dlg.locator("[data-tab='form']")
    tab.focus()
    page.keyboard.press("ArrowRight")                                                              # arrow keys move between the tabs
    page.wait_for_function("() => document.querySelector('[data-tab=\"yaml\"]').getAttribute('aria-selected') === 'true'")
    assert dlg.locator(".di-code-host").is_visible() and dlg.locator("[data-pane='form']").is_hidden()       # the YAML's code editor
    page.keyboard.press("ArrowLeft")
    page.wait_for_function("() => document.querySelector('[data-tab=\"form\"]').getAttribute('aria-selected') === 'true'")
    page.keyboard.press("Escape")
    page.wait_for_function("() => !document.querySelector('[data-edit-dialog]').open")
    page.wait_for_function("() => document.activeElement && document.activeElement.getAttribute('aria-label') === 'Edit item-store'", timeout=3000)   # back on what opened it
    page.close()


def test_the_page_fits_a_phone_and_the_dark_theme_with_big_targets(browser, conn_console):
    url, backend = conn_console
    ctx = browser.new_context(viewport={"width": 390, "height": 800}, color_scheme="dark", has_touch=True)
    page = ctx.new_page()
    page.goto(url + "/admin/connectors")
    assert page.evaluate("() => document.documentElement.scrollWidth <= window.innerWidth + 1")
    page.locator("tr[data-conn='item-store']").get_by_role("button", name="Edit item-store").click()
    dlg = page.locator("[data-edit-dialog]")
    dlg.locator("[data-f-description]").wait_for()
    box = dlg.bounding_box()
    assert box["x"] >= 0 and box["x"] + box["width"] <= 391
    assert page.evaluate("() => document.documentElement.scrollWidth <= window.innerWidth + 1")
    for sel in ("[data-save]", "[data-test]", "[data-tab='yaml']", "[data-close]", "[data-kind-add]", "[data-f-name]", "[data-f-plugin] .di-select-control"):
        b = dlg.locator(sel).first.bounding_box()
        assert b["height"] >= 44 - 1, (sel, b)                                                     # 44px touch targets
    colour = page.evaluate("() => getComputedStyle(document.querySelector('[data-edit-dialog]')).color")
    background = page.evaluate("() => getComputedStyle(document.querySelector('[data-edit-dialog]')).backgroundColor")
    assert colour != background
    ctx.close()


def test_a_refused_save_shows_its_error_beside_save_and_on_the_field(browser, conn_console):
    url, backend = conn_console
    backend.files["bad-db"] = {"text": "plugin: jdbc\nkinds: [item]\nsettings:\n  url: jdbc:postgresql://db.example.com/x\n", "v": 1, "history": []}
    before = backend.files["bad-db"]["text"]
    page = browser.new_page(viewport={"width": 1100, "height": 700})
    page.goto(url + "/admin/connectors")
    page.locator("tr[data-conn='bad-db']").get_by_role("button", name="Edit bad-db").click()
    dlg = page.locator("[data-edit-dialog]")
    dlg.locator("[data-f-description]").wait_for()
    dlg.locator("[data-setting='pool-size']").fill("abc")
    dlg.locator("[data-save]").click()
    dlg.locator("[data-edit-msg].t-bad").wait_for()
    page.wait_for_function("() => document.querySelector('[data-setting=\"pool-size\"]').getAttribute('aria-invalid') === 'true'")
    msg = dlg.locator("[data-edit-msg]")
    assert "Not saved" in msg.inner_text() and "whole number" in msg.inner_text()
    save = dlg.locator("[data-save]").bounding_box()
    box = msg.bounding_box()
    assert box["y"] + box["height"] <= save["y"] + save["height"] + 1 and box["y"] + box["height"] <= 700      # in the sticky bar, on screen, not below the long form
    assert "whole number" in dlg.locator(".di-form-field:has(> [data-setting='pool-size']) > .di-msg").inner_text()
    assert page.evaluate("() => document.activeElement.getAttribute('data-setting')") == "pool-size"           # focused and scrolled to
    assert dlg.locator("[data-save]").is_enabled() and dlg.locator("[data-save]").inner_text() == "Save"       # not stuck on Saving...
    assert backend.files["bad-db"]["text"] == before and backend.files["bad-db"]["v"] == 1
    del backend.files["bad-db"]
    page.close()


def test_the_connector_page_follows_the_server_status_and_the_list_offers_a_refresh(browser, conn_console):
    url, backend = conn_console
    page = browser.new_page()
    page.goto(url + "/admin/connectors/item-store")
    page.locator("[data-state]").wait_for()
    page.wait_for_timeout(300)
    f = backend.files["item-store"]
    d = _flat(f["text"])
    d["enabled"] = False                                                                                  # changed behind the page's back (another admin, the CLI, a file on disk)
    f["text"], f["v"] = _text(d), f["v"] + 1
    page.wait_for_function("() => document.querySelector('[data-state]').innerText.includes('disabled')", timeout=20000)   # polls every 5 s
    d["enabled"] = True
    f["text"], f["v"] = _text(d), f["v"] + 1
    page.goto(url + "/admin/connectors")
    page.wait_for_timeout(500)
    d["enabled"] = False
    f["text"], f["v"] = _text(d), f["v"] + 1
    page.locator("[data-changed]").wait_for(timeout=20000)
    assert "Changed on the server" in page.locator("[data-changed]").inner_text() and page.locator("[data-changed-refresh]").is_visible()
    d["enabled"] = True
    f["text"], f["v"] = _text(d), f["v"] + 1
    page.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
