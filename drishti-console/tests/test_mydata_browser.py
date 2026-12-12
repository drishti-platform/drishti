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
"""My data and the Add data drawer in a real browser (docs/guides/DATA_GUIDE.md "Declared tables"; i10b u1). A sample CSV under a scratch root is declared through the one drawer
(root and file, types adjusted, name, result in words), is listed on My data with a link to the pivot, refreshes with its drift in words and is deleted; by keyboard alone; at phone width the
drawer is a full-screen sheet; in Simple and Simple dark its text reads at WCAG AA. The server is a stand-in that reads the real CSV (the server's own declare-to-pivot proof is
DeclaredTablesControllerTest and DeclaredColumnarTest); Chromium through Playwright, skipped when it is missing."""
import csv
import socket
import threading
import time

import pytest

pytest.importorskip("playwright.sync_api", reason="needs Playwright (pip install playwright)")

from conftest import CONSOLE, FakeBackend  # noqa: E402
from core.backend import BackendError  # noqa: E402
from test_live_tabs_browser import browser  # noqa: E402,F401 - the shared browser fixture

ROWS = [("country", "region", "year", "gdp"), ("Norvale", "East", "2019", "12.5"), ("Brevia", "West", "2020", "n/a"), ("Orlis", "East", "2021", "7.25")]


def _free_port() -> int:
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        return s.getsockname()[1]


def _type(values) -> str:
    def is_(f, v):
        try:
            f(v)
            return True
        except ValueError:
            return False
    if all(is_(int, v) for v in values):
        return "integer"
    return "decimal" if all(is_(float, v) for v in values) else "string"


class Declared(FakeBackend):
    """The server's declared-table endpoints over one scratch root; the file is read for real."""

    def __init__(self, root):
        super().__init__()
        self.root, self.tables, self.sent, self.uploaded = root, {}, [], []

    def read(self, path):
        f = self.root / path
        if not f.is_file():
            raise BackendError(404, "DRS-1002", "no file 'x' under the root 'scratch'")
        with f.open(newline="") as h:
            return list(csv.reader(h))

    async def _send(self, method, path, ident=None, **kw):
        if not path.startswith(("/sources", "/tables/external", "/uploads")):
            return await super()._send(method, path, ident, **kw)
        if path == "/uploads" and method == "POST":                                    # the personal upload space: the file lands under the scratch root
            name = kw["params"]["file"]
            if name.startswith("big"):
                raise BackendError(413, "DRS-5005", f"'{name}' does not fit in your upload space: it holds 1999 MB of 2048 MB. Delete files you no longer use")
            data = b"".join([c async for c in kw["content"]])
            (self.root / name).write_bytes(data)
            self.uploaded.append((name, data))
            return {"name": name, "root": "personal", "path": name, "bytes": len(data)}
        body, bare = kw.get("json") or {}, path.split("?")[0]
        self.sent.append((method, bare, kw.get("params"), body))
        if bare == "/sources/roots":
            return {"roots": [{"name": "scratch", "description": "Scratch files"}, {"name": "personal", "description": "Your own upload space", "upload": True}]}
        if bare == "/sources/inspect":
            rows = self.read(body["path"])
            cols = [{"name": n, "type": _type([r[i] for r in rows[1:]])} for i, n in enumerate(rows[0])]
            return {"format": "CSV", "size": 120, "columns": cols, "preview": [dict(zip(rows[0], r)) for r in rows[1:]]}
        if bare == "/tables/external" and method == "GET":
            return {"tables": list(self.tables.values())}
        if bare == "/tables/external":
            if body["name"] in self.tables and not body.get("replace"):
                raise BackendError(409, "DRS-1010", f"personal:{body['name']} is already declared; replace it to change it")
            rows = self.read(body["path"])
            e = {"id": "personal:" + body["name"], "name": body["name"], "scope": body.get("scope", "personal"), "root": body["root"], "path": body["path"], "format": "CSV",
                 "columns": {n: body["types"].get(n, "string") for n in rows[0]}, "says": body.get("says", ""), "declaredAt": "2026-12-12T10:00:00Z", "refreshedAt": "2026-12-12T10:00:00Z",
                 "drifted": False, "drift": []}
            self.tables[body["name"]] = e
            return e
        name = bare.split("/")[3]
        if bare.endswith("/preview"):
            e = self.tables[name]
            return {"format": "CSV", "columns": [{"name": n, "type": t} for n, t in e["columns"].items()], "size": 120,
                    "preview": [dict(zip(e["columns"], r)) for r in self.read(e["path"])[1:]]}
        if bare.endswith("/refresh"):
            e = self.tables[name]
            now = self.read(e["path"])[0]
            new = [c for c in now if c not in e["columns"]]
            e["drift"] = [f"a new column '{c}' appeared in {e['path']}; it is offered, not added" for c in new]
            e["drifted"] = bool(new)
            if (kw.get("params") or {}).get("accept"):
                e["columns"].update({c: "string" for c in new})
                e["drift"], e["drifted"] = [], False
            return dict(e, fileChanged=bool(new), words=e["drift"])
        if method == "DELETE":
            del self.tables[name]
            return {"deleted": name}
        raise BackendError(404, "DRS-9003", bare)


@pytest.fixture()
def stack(tmp_path):
    import uvicorn

    from core.app import create_app
    from core.config import load_settings

    root = tmp_path / "scratch"
    root.mkdir()
    with (root / "world.csv").open("w", newline="") as h:
        csv.writer(h).writerows(ROWS)
    app = create_app(load_settings(CONSOLE / "config"))
    app.state.backend = Declared(root)
    port = _free_port()
    server = uvicorn.Server(uvicorn.Config(app, host="127.0.0.1", port=port, log_level="warning", timeout_graceful_shutdown=2))
    thread = threading.Thread(target=server.run, daemon=True)
    thread.start()
    deadline = time.monotonic() + 15
    while not server.started and time.monotonic() < deadline:
        time.sleep(0.05)
    assert server.started, "the console did not start"
    yield f"http://127.0.0.1:{port}", app.state.backend, root
    server.should_exit = True
    thread.join(10)


def declared(server) -> dict:
    """The body of the last declare the server was sent."""
    return next(b for m, p, _, b in reversed(server.sent) if m == "POST" and p == "/tables/external")


def declare(page, name="economies"):
    """The whole flow, by keyboard where it counts: root and file, types, name, create."""
    page.locator("[data-add-data]").focus()
    page.keyboard.press("Enter")
    page.wait_for_selector("[data-adddata]:not([hidden]) [data-ad-path]")
    page.locator("[data-ad-path]").fill("world.csv")
    page.keyboard.press("Enter")                                                   # Enter in the path field is Next
    page.wait_for_selector("[data-ad-columns]")
    assert page.locator("[data-ad-columns] tbody tr").count() == 4
    assert page.locator("[data-ad-type=gdp]").evaluate("e => e.value") == "string"          # "n/a" is not a number: the guess is text, and the person can see it
    page.locator("[data-ad-type=gdp]").select_option("decimal")
    assert "ad-changed" in page.locator("tr[data-col=gdp]").get_attribute("class")
    page.locator("[data-ad-next]").click()
    assert page.locator("[data-ad-name]").input_value() == "world"                       # the file's name, made a table name
    page.locator("[data-ad-name]").fill(name)
    page.locator("[data-ad-next]").click()
    page.wait_for_selector("[data-ad-result]")


def test_a_sample_csv_is_declared_listed_refreshed_and_deleted_through_the_one_drawer(browser, stack):
    base, server, root = stack
    page = browser.new_page(viewport={"width": 1280, "height": 900})
    errors = []
    page.on("pageerror", lambda e: errors.append(str(e)))
    page.goto(base + "/data/mine")
    page.wait_for_selector("[data-none]")
    assert "no table yet" in page.locator("[data-none]").inner_text()
    declare(page)
    said = page.locator("[data-ad-result]").inner_text()
    assert said.startswith("economies is ready. 4 columns read from world.csv (CSV) under the root scratch.") and "personal: visible to you only" in said
    assert page.locator("[data-ad-final] tbody tr").count() == 3
    sent = declared(server)
    assert sent["types"]["gdp"] == "decimal" and sent["scope"] == "personal"          # the adjusted type and the personal default went to the server
    assert page.locator("[data-ad-scope] button").count() == 2                                                     # this console's person is an administrator: personal and shared
    page.keyboard.press("Escape")                                                                                  # the drawer closes by keyboard
    page.wait_for_selector("[data-adddata]", state="hidden")
    page.evaluate("() => window.Drishti.addData.open({ admin: false })")
    assert page.locator("[data-ad-scope] button").count() == 1 and "published by an administrator" in page.locator("[data-panel=name]").inner_text()   # anyone else: personal only
    page.keyboard.press("Escape")
    page.wait_for_selector("[data-adddata]", state="hidden")
    row = page.locator("tr[data-table=economies]")
    row.wait_for()
    assert "personal" in row.inner_text() and "scratch : world.csv (CSV)" in row.inner_text() and row.locator("[data-drift]").inner_text() == "none"
    href = row.locator("a[data-act=pivot]").get_attribute("href")
    assert href == "/pivot?source=personal%3Aeconomies"
    page.goto(base + href)                                                                                         # the pivot opens over the personal table
    assert "personal:economies" in page.locator("body").inner_text()
    page.goto(base + "/data/mine")
    row = page.locator("tr[data-table=economies]")
    with (root / "world.csv").open("w", newline="") as h:                                                           # the file gains a column
        csv.writer(h).writerows([r + (("cost",) if i == 0 else ("1",)) for i, r in enumerate(ROWS)])
    row.locator("[data-act=refresh]").click()
    page.wait_for_selector("tr[data-table=economies] [data-drift] li")
    assert "a new column 'cost' appeared in world.csv" in page.locator("[data-drift]").inner_text()
    assert "a new column 'cost'" in page.locator("[data-msg]").inner_text()
    page.locator("[data-act=accept]").click()
    page.wait_for_function("() => document.querySelector('[data-drift]').textContent === 'none'")
    page.once("dialog", lambda d: d.accept())
    page.locator("[data-act=delete]").click()
    page.wait_for_selector("[data-none]")
    assert "economies is deleted. The file is untouched." in page.locator("[data-msg]").inner_text() and (root / "world.csv").exists()
    assert not errors, errors
    page.close()


def test_a_file_dropped_on_the_page_is_uploaded_declared_and_opens_in_the_pivot(browser, stack):
    base, server, root = stack
    page = browser.new_page(viewport={"width": 1280, "height": 900})
    errors = []
    page.on("pageerror", lambda e: errors.append(str(e)))
    page.goto(base + "/data/mine")
    page.wait_for_selector("[data-none]")
    csv_text = "desk,qty\nA,1\nB,2\nA,3\n"
    page.evaluate("""(text) => { const dt = new DataTransfer(); dt.items.add(new File([text], 'desk sales.csv', { type: 'text/csv' }));
      window.dispatchEvent(new DragEvent('drop', { dataTransfer: dt, bubbles: true, cancelable: true })); }""", csv_text)         # the drop: upload, then read
    page.wait_for_selector("[data-ad-columns]")                                                                    # straight to the types: the upload happened first
    assert server.uploaded == [("desk sales.csv", csv_text.encode())]                                              # the bytes the browser sent, whole
    assert page.locator("[data-ad-columns] tbody tr").count() == 2 and page.locator("[data-ad-type=qty]").evaluate("e => e.value") == "integer"
    page.locator("[data-ad-next]").click()
    assert page.locator("[data-ad-name]").input_value() == "desk_sales"
    page.locator("[data-ad-next]").click()
    page.wait_for_selector("[data-ad-result]")
    sent = declared(server)
    assert sent["root"] == "personal" and sent["path"] == "desk sales.csv" and sent["scope"] == "personal"
    assert "under the root personal" in page.locator("[data-ad-result]").inner_text() and page.locator("[data-ad-final] tbody tr").count() == 3
    page.keyboard.press("Escape")
    href = page.locator("tr[data-table=desk_sales] a[data-act=pivot]").get_attribute("href")
    assert href == "/pivot?source=personal%3Adesk_sales"
    page.goto(base + href)
    assert "personal:desk_sales" in page.locator("body").inner_text()
    assert not errors, errors
    page.close()


def test_the_chosen_file_is_uploaded_too_and_a_refusal_is_said_in_the_servers_words(browser, stack):
    base, server, _ = stack
    page = browser.new_page(viewport={"width": 1280, "height": 900})
    page.goto(base + "/data/mine")
    page.locator("[data-add-data]").click()
    page.wait_for_selector("[data-adddata]:not([hidden]) [data-ad-file]")
    page.set_input_files("[data-ad-file]", files=[{"name": "picked.csv", "mimeType": "text/csv", "buffer": b"a,b\n1,2\n"}])
    page.wait_for_selector("[data-ad-columns]")
    assert server.uploaded[-1][0] == "picked.csv"
    page.locator("[data-ad-back]").click()
    page.set_input_files("[data-ad-file]", files=[{"name": "big.csv", "mimeType": "text/csv", "buffer": b"a,b\n1,2\n"}])
    page.wait_for_function("() => document.querySelector('[data-ad-msg]').textContent.indexOf('does not fit in your upload space') >= 0")
    assert page.locator("[data-step='1']").is_visible() and page.locator("[data-ad-msg]").get_attribute("role") == "alert"      # said in the server's words, the drawer stays put
    assert [u[0] for u in server.uploaded] == ["picked.csv"]
    page.close()


def test_a_server_refusal_is_said_in_words_and_the_drawer_stays_on_its_step(browser, stack):
    base, server, _ = stack
    page = browser.new_page(viewport={"width": 1280, "height": 900})
    page.goto(base + "/data/mine")
    page.locator("[data-add-data]").click()
    page.locator("[data-ad-path]").fill("missing.csv")
    page.locator("[data-ad-next]").click()
    page.wait_for_function("() => document.querySelector('[data-ad-msg]').textContent.indexOf('no file') >= 0")
    assert page.locator("[data-ad-msg]").get_attribute("role") == "alert" and page.locator("[data-step='1']").is_visible()
    page.locator("[data-ad-path]").fill("world.csv")
    page.locator("[data-ad-next]").click()
    page.wait_for_selector("[data-ad-columns]")
    page.locator("[data-ad-next]").click()
    page.locator("[data-ad-name]").fill("a b")
    page.locator("[data-ad-next]").click()
    assert "Give the table a name" in page.locator("[data-ad-msg]").inner_text() and page.locator("[data-step='3']").is_visible()
    page.locator("[data-ad-name]").fill("economies")
    page.locator("[data-ad-next]").click()
    page.wait_for_selector("[data-ad-result]")
    page.locator("[data-ad-another]").click()                                                                      # Add another: the same drawer, from step 1
    page.locator("[data-ad-path]").fill("world.csv")
    page.locator("[data-ad-next]").click()
    page.wait_for_selector("[data-ad-columns]")
    page.locator("[data-ad-next]").click()
    page.locator("[data-ad-name]").fill("economies")
    page.locator("[data-ad-next]").click()
    page.wait_for_function("() => document.querySelector('[data-ad-msg]').textContent.indexOf('already declared') >= 0")
    page.locator("[data-ad-replace]").check()
    page.locator("[data-ad-next]").click()
    page.wait_for_selector("[data-ad-result]")
    assert declared(server)["replace"] is True
    page.close()


STUB = """() => {
  const h = (tag, a, ...kids) => { const e = document.createElement(tag); Object.keys(a || {}).forEach((k) => { if (k === 'text') { e.textContent = a[k]; } else if (k === 'class') { e.className = a[k]; } else { e.setAttribute(k, a[k]); } });
    kids.forEach((c) => e.appendChild(typeof c === 'string' ? document.createTextNode(c) : c)); return e; };
  document.querySelector('[data-mydata]').remove();                       // this page is My data; the stub is the designer's page (one Add data on it)
  const pane = document.createElement('aside');
  pane.className = 'bi-pane-fields';
  pane.innerHTML = '<button type="button" class="bi-adddata" data-add-data data-admin="">Add data</button><h3 data-mydata-h hidden>My data</h3><ul data-mydata hidden></ul>';
  document.body.appendChild(pane);
  const added = [], listeners = {};
  const D = { modules: [], q: (s) => document.querySelector(s), say: (t) => { D.said = t; }, extraEntries: () => added.map((r) => ({ ref: r })),
    addDataset: (ref) => { added.push(ref); return Promise.resolve(); }, on: (ev, fn) => { listeners[ev] = fn; }, added };
  window.drishtiBi = { h, clear: (e) => { while (e.firstChild) { e.removeChild(e.firstChild); } return e; }, design: D };
}"""


def test_the_designers_fields_pane_opens_the_same_drawer_and_the_new_table_is_in_the_pane_at_once(browser, stack):
    import rupaka_assets as RA
    if RA.plugin_root() is None:
        pytest.skip("needs the Rupaka console part (APP_TEST_RUPAKA)")
    base, server, _ = stack
    page = browser.new_context(viewport={"width": 1280, "height": 900}, bypass_csp=True).new_page()      # the script under test is added from its file, which the page's policy would refuse inline
    errors = []
    page.on("pageerror", lambda e: errors.append(str(e)))
    page.goto(base + "/data/mine")
    page.evaluate(STUB)                                                    # the designer's own object, as far as the hook reads it
    page.add_script_tag(path=str(RA.asset("drishti_bi-design-adddata.js")))
    page.evaluate("() => window.drishtiBi.design.modules.forEach((fn) => fn(window.drishtiBi.design))")
    page.locator(".bi-pane-fields [data-add-data]").click()                # a click opens the one drawer
    page.wait_for_selector("[data-adddata]:not([hidden]) [data-ad-path]")
    page.keyboard.press("Escape")
    page.wait_for_selector("[data-adddata]", state="hidden")
    page.evaluate("""() => { const dt = new DataTransfer(); dt.items.add(new File(['x'], 'world.csv'));
      document.querySelector('.bi-pane-fields').dispatchEvent(new DragEvent('drop', { dataTransfer: dt, bubbles: true, cancelable: true })); }""")   # a file dropped on the pane
    page.wait_for_selector("[data-adddata]:not([hidden]) [data-ad-dropnote]:not([hidden])")
    assert page.locator("[data-ad-path]").input_value() == "world.csv" and "You dropped world.csv" in page.locator("[data-ad-dropnote]").inner_text()
    page.locator("[data-ad-next]").click()
    page.wait_for_selector("[data-ad-columns]")
    page.locator("[data-ad-next]").click()
    page.locator("[data-ad-name]").fill("economies")
    page.locator("[data-ad-next]").click()
    page.wait_for_selector("[data-ad-result]")
    page.wait_for_function("() => window.drishtiBi.design.added.length === 1")
    assert page.evaluate("() => window.drishtiBi.design.added") == ["dataset:personal:economies"]                      # the Fields pane was asked to show it, at once
    item = page.locator(".bi-pane-fields [data-mydata] li", has_text="economies")
    item.wait_for()
    assert "personal" in item.inner_text() and item.locator("button").is_disabled() and "In the pane" in item.inner_text()
    assert not errors, errors
    page.close()


@pytest.mark.parametrize("theme", ["simple", "simple-dark"])
def test_the_drawer_is_a_full_screen_sheet_on_a_phone_and_reads_in_simple_and_simple_dark(browser, stack, theme):
    base, _, _ = stack
    page = browser.new_page(viewport={"width": 390, "height": 800})
    page.goto(base + "/data/mine")
    page.evaluate("t => document.documentElement.setAttribute('data-theme', t)", theme)
    page.locator("[data-add-data]").click()
    page.wait_for_selector("[data-adddata]:not([hidden]) [data-ad-path]")
    box = page.locator("[data-adddata]").bounding_box()
    assert box["x"] == 0 and box["width"] == 390 and box["height"] == 800                                           # the sheet fills the phone
    assert page.evaluate("() => document.documentElement.scrollWidth <= 390")                                       # nothing pushes the page sideways
    ratios = page.evaluate("""() => {
      const lum = (c) => { const m = c.match(/[\\d.]+/g).map(Number).slice(0, 3).map((v) => { v /= 255; return v <= .03928 ? v / 12.92 : Math.pow((v + .055) / 1.055, 2.4); }); return .2126 * m[0] + .7152 * m[1] + .0722 * m[2]; };
      const bg = getComputedStyle(document.querySelector('[data-adddata]')).backgroundColor;
      return ['.ad-title', '.ad-help', '.ad-field', '.ad-steps li.on'].map((s) => {
        const e = document.querySelector('[data-adddata] ' + s); if (!e) return [s, 99];
        const st = getComputedStyle(e), fg = st.color, b = s.endsWith('.on') ? st.backgroundColor : bg;
        const [a, c] = [lum(fg), lum(b)].sort((x, y) => y - x); return [s, (a + .05) / (c + .05)]; }); }""")
    for sel, ratio in ratios:
        assert ratio >= 4.5, (theme, sel, ratio)
    page.keyboard.press("Tab")
    page.keyboard.press("Escape")
    page.wait_for_selector("[data-adddata]", state="hidden")
    assert page.evaluate("() => document.activeElement && document.activeElement.hasAttribute('data-add-data')")      # focus goes back to what opened it
    page.close()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
