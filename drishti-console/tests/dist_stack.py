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

"""The scratch stack for the distribution tests and pictures: tests/rupaka_report_stack.py (security on, the lane fixture report "Test trades overview" over a small file lake) with the
sample table given row rules and a masked column, and the server pointed at a local fake SMTP (tests/fake_smtp.py), so each person sees different figures and no
mail leaves the machine. Ports come from the environment (DRISHTI_RUPAKA_REPORT_SERVER_PORT, DRISHTI_RUPAKA_REPORT_CONSOLE_PORT; the work in this repository uses 18950 and 17950)."""
from __future__ import annotations

import os
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

import pytest

import rupaka_report_stack
from rupaka_report_stack import CONSOLE_URL

REPORT = "file:report:" + rupaka_report_stack.lane_profile.FIXTURE_REPORT
SECURITY = """
rules:
  - { role: desk-head, where: "$.DESK in user.desks" }
  - { role: [risk, analyst, bi-writer, admin], where: "true" }
"""


class DistStack(rupaka_report_stack.OwnReportStack):
    """rita sees every desk and MTM, hana only DESK-FX, ann every desk but MTM is masked, wes writes (and may subscribe other people)."""

    def __init__(self, tmp, smtp_port: int):
        super().__init__(tmp)
        self.server_args = ["--spring.mail.host=127.0.0.1", f"--spring.mail.port={smtp_port}", f"--drishti.collab.console-url={CONSOLE_URL}",
                            "--drishti.collab.email.from=drishti@desk.test", "--drishti.distribution.subscriptions.tick=1h"]

    def prepare(self, work):
        ds = work / "config" / "tables" / "bi" / f"{rupaka_report_stack.lane_profile.FIXTURE_TABLE.split('.')[1]}.table.yaml"      # the rules live on the table the fixture model reads
        text = ds.read_text().replace('MTM:             { path: "$.MTM",', 'MTM:             { masked: true, path: "$.MTM",')
        assert "masked: true" in text, "the table's MTM column moved"
        ds.write_text(text + SECURITY)


#: the webhook's signing secret of the mail stack (test_wave_d_browser.py checks the signature with it)
HOOK_SECRET = "wave-d-hook-secret"
#: the mail files (test_dist_browser.py, test_wave_d_browser.py) share one own stack (the SMTP host, the webhook and text gateway fixed at
#: start): one xdist group, one worker, one start (wb_live.own_group_stack); each file starts with the fakes emptied
GROUP = "own-mail"


class Receiver:
    """A fake webhook receiver and text-message gateway on one port: keeps every request (the path, the headers, the body)."""

    def __init__(self):
        self.requests: list[dict] = []
        outer = self

        class Handler(BaseHTTPRequestHandler):
            def do_POST(self):
                body = self.rfile.read(int(self.headers.get("Content-Length") or 0))
                outer.requests.append({"path": self.path, "headers": {k.lower(): v for k, v in self.headers.items()}, "body": body.decode()})
                self.send_response(200)
                self.send_header("Content-Length", "0")
                self.end_headers()

            def log_message(self, *a):
                pass

        self.server = ThreadingHTTPServer(("127.0.0.1", int(os.environ.get("DRISHTI_FAKE_HOOKS_PORT") or 0)), Handler)      # a free port, or the fixed scratch one a run names
        self.port = self.server.server_address[1]
        threading.Thread(target=self.server.serve_forever, daemon=True).start()

    def on(self, path):
        return [r for r in self.requests if r["path"] == path]


def mail_stack(request, tmp_path_factory):
    """The mail group's stack (``yield from`` it in a module fixture of a file marked ``pytest.mark.xdist_group(GROUP)``): a DistStack
    pointed at a fake SMTP (``.smtp``) and a fake webhook and text gateway (``.receiver``), both emptied for each file."""
    import wb_live
    from fake_smtp import FakeSmtp

    def make():
        for port in (rupaka_report_stack.SERVER_PORT, rupaka_report_stack.CONSOLE_PORT):
            if rupaka_report_stack.listening(port):
                pytest.skip(f"port {port} is in use: stop whatever listens there")
        smtp, receiver = FakeSmtp().start(), Receiver()
        s = DistStack(tmp_path_factory.mktemp("mail"), smtp.port)
        s.server_args += ["--drishti.notify.webhook.allowed-hosts=127.0.0.1", "--drishti.notify.webhook.allow-http=true",
                          f"--drishti.notify.webhooks.ops.url=http://127.0.0.1:{receiver.port}/hook",
                          f"--drishti.notify.webhooks.ops.secret=${{WAVE_D_HOOK_SECRET:{HOOK_SECRET}}}",
                          f"--drishti.notify.sms.url=http://127.0.0.1:{receiver.port}/sms", "--drishti.notify.sms.sender=Drishti"]
        s.smtp, s.receiver = smtp, receiver
        try:
            try:
                s.start()
            except FileNotFoundError as e:
                pytest.skip(str(e))
            yield s
        finally:
            s.close()
            smtp.stop()
            receiver.server.shutdown()

    for s in wb_live.own_group_stack(request, GROUP, ("mail",), make):
        rupaka_report_stack.SERVER = f"http://127.0.0.1:{rupaka_report_stack.SERVER_PORT}"          # this stack's, whatever another file pointed them at
        rupaka_report_stack.CONSOLE_URL = f"http://127.0.0.1:{rupaka_report_stack.CONSOLE_PORT}"
        rupaka_report_stack.SHARED_LANE = False                        # and its cast: seeded once, no copy a worker
        s.smtp.messages.clear()
        s.receiver.requests.clear()
        yield s
