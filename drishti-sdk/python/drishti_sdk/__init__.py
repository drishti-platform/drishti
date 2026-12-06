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

"""The Drishti Python SDK: what an application written on Drishti may import, and nothing else.

One package, plain files, standard library only at this level (docs/guides/SDK_GUIDE.md). ``API`` is the SDK's surface level and
equals the kernel API level the framework is frozen at; ``require`` is how an application pins both."""
from __future__ import annotations

__all__ = ["API", "__version__", "SdkError", "require"]

#: the surface level; equal to kernel API 1.0
API: str = "1.0"
#: the framework revision this copy was built from (``drishti.py build sdk`` writes the real one into the installed copy)
__version__: str = "dev"


class SdkError(Exception):
    """The one base of every refusal an operator can fix: the text is ``<what>: <why>. Fix: <fix>``; the parts are kept as attributes."""

    def __init__(self, text: str, what: str = "", why: str = "", fix: str = ""):
        super().__init__(text)
        self.what, self.why, self.fix = what, why, fix

    @classmethod
    def of(cls, what: str, why: str, fix: str) -> "SdkError":
        """The error in the one shape, with its three parts."""
        why = why.rstrip(".")
        return cls(f"{what}: {why}. Fix: {fix}", what, why, fix)


def require(api: str, revision: str | None = None) -> None:
    """Refuses, in one sentence naming both, a framework whose API level or revision is not the one the application pins."""
    fix = "use the framework install this application is pinned to (DRISHTI_FRAMEWORK), or move the pin after testing"
    if str(api).strip() != API:
        raise SdkError.of("SDK pin", f"the application needs SDK API {api} but this framework's SDK is API {API}", fix)
    if revision is not None and str(revision).strip() != __version__:
        raise SdkError.of("SDK pin", f"the application needs framework revision {revision} but this install is {__version__}", fix)
