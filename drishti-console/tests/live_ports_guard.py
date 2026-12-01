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

"""Safety: a test process never connects to the owner's live stack. The guard itself lives in tools/liveports.py (shared with the tools' tests:
loopback, host name and LAN address); this module keeps the name the console tests import."""
from liveports import LIVE_PORTS, LivePortRefused, install, local_names  # noqa: F401
