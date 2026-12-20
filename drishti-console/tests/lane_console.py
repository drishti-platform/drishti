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

"""The lane's console (TEST_HARNESS.md, "Lane servers"): a console process of its own in front of the lane's server, started by
wb_live.lane_stack and stopped by tools/lane_servers.py. Not collected as tests.

    python lane_console.py <server URL> <port> <auth 0|1> <token secret>"""
from __future__ import annotations

import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path[:0] = [str(HERE.parent), str(HERE)]
sys.path.insert(0, str(HERE.parents[1] / "tools"))
import sdkwheel  # noqa: E402,F401 - the pinned Drishti API wheel on the path before any core import, as run_drishti_web.py does (this process is started with a PYTHONPATH of its own)


def console_settings(backend: str, auth: bool, token_secret: str):
    """The console's settings for a test stack: the default configuration in front of ``backend``, sign-in on when ``auth``."""
    from core.config import Settings, load_settings

    data = load_settings(HERE.parent / "config").as_dict()
    data.setdefault("backend", {})["url"] = backend
    if auth:
        data["auth"] = {**data.get("auth", {}), "enabled": True, "session_secret": "s" * 40, "token_secret": token_secret, "secure_cookie": False,
                        "recheck_seconds": 1}   # a role an administrator changes counts within a second (as the BI stacks did)
    return Settings(data)


def main(backend: str, port: int, auth: bool, token_secret: str) -> None:
    import uvicorn

    from core.app import create_app

    app = create_app(console_settings(backend, auth, token_secret))
    from page_capture import install_from_env
    install_from_env(app)   # the shadow-render harness's capture (DRISHTI_TEST_PAGE_CAPTURE_DIR); nothing when the variable is not set
    uvicorn.run(app, host="127.0.0.1", port=port, log_level="warning", timeout_graceful_shutdown=2)


if __name__ == "__main__":
    main(sys.argv[1], int(sys.argv[2]), sys.argv[3] == "1", sys.argv[4])
