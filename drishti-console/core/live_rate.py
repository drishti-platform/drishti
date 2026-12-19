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

"""The console's one live redraw interval (``rupaka.live.min_interval_ms``, bounded 100 to 5000, default 250), read in one place: the pages
(pace, the live Sutra page, live grids, the re-ask rounds) and the channel's server-side conflation of a live table (``everyMs``) use this
one value, so the three rate layers of docs/architecture/ARCHITECTURE.md ("Live data: three rate layers") never disagree."""

KEY = "rupaka.live.min_interval_ms"
LOW, HIGH, DEFAULT = 100, 5000, 250


def bounded(value) -> int:
    """The interval held between its bounds; anything that is not a number is the default."""
    try:
        return max(LOW, min(HIGH, int(float(value))))
    except (TypeError, ValueError):
        return DEFAULT


def min_interval_ms(settings) -> int:
    """The interval from the console's settings (None: the default)."""
    return bounded(settings.get(KEY, DEFAULT)) if settings is not None else DEFAULT
