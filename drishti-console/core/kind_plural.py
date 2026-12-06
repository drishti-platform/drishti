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
"""The plural of a kind's name for a page's count line ("6 of 6 economies match"): one rule, one filter (``kind_plural``)."""
from __future__ import annotations

_VOWELS = "aeiou"


def kind_plural(kind) -> str:
    """The kind's name in the plural: ``economy`` -> ``economies``, ``index`` -> ``indexes``, ``trade`` -> ``trades``; the
    kind's dashes read as spaces and only the last word changes."""
    k = str(kind or "").replace("-", " ").strip()
    if not k:
        return k
    low = k.lower()
    if low.endswith("y") and len(low) > 1 and low[-2] not in _VOWELS:
        return k[:-1] + "ies"
    if low.endswith(("s", "x", "z", "ch", "sh")):
        return k + "es"
    return k + "s"


def kind_count_name(kind, count) -> str:
    """The kind's name for ``count`` records: singular for one, plural otherwise."""
    return str(kind or "").replace("-", " ") if count == 1 else kind_plural(kind)


def install(env) -> None:
    env.filters["kind_plural"] = kind_plural
    env.filters["kind_for"] = kind_count_name
