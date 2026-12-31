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


"""The shadow-render comparison for the families other than the entity view (i9d lane D3): each committed capture of a shadowed family is drawn
the console's Jinja way (the page as the console drew it when the capture was made, scripts off, read in ``main#main``; for the shell family,
everything but the main area) and through the page's shadow Sutra and the client renderer, in one browser on the worker's made-up origin, and
compared part by part (page_compare.py). The gap sets are exact: each page's measured gaps must equal its listed gaps
(``shadow/gaps/<family>/<page>.json``); a new gap fails, and so does one that closed.

To measure and list the gaps (first run, after a shadow changes and after a painter release):

    DRISHTI_TEST_SHADOW_RECORD=1 pytest drishti-console/tests/test_page_shadow_families_browser.py

Marked ``spread``: one small independent test per page."""
import os
import re

import pytest

import page_compare as C
import page_capture as CAP
import page_shadow as S
import page_shadow_run as R
import shadow_real

pytest.importorskip("playwright.async_api", reason="needs Playwright (pip install playwright)")
pytestmark = [pytest.mark.browser, pytest.mark.spread]

PAGES = S.family_pages()
CAPTURES = CAP.captured()


# a section page's shadow is a Sutra the built Rachana bundle compiles; the shell's is not
PARAMS = [pytest.param(f, t, id=f"{f}:{t}", marks=[pytest.mark.needs_rachana_built] if shadow_real.PAGES.get(t, ("",))[0] == f else [])
          for f, t in PAGES]


@pytest.mark.parametrize("family,template", PARAMS)
def test_the_page_gaps_are_exactly_the_listed_ones(browsers, render_site, family, template):
    capture = CAPTURES[template]
    shadow_vm = S.SHADOWS[family](capture)
    gaps, problems = R.measure_capture(browsers, render_site, capture, shadow_vm, chrome_only=(family == "shell"))
    assert not problems, f"{family}:{template}: " + "; ".join(problems)
    page = re.sub(r"[^A-Za-z0-9_.-]", "_", template)
    if os.environ.get("DRISHTI_TEST_SHADOW_RECORD"):
        C.record(family, page, gaps)
        return
    listed = C.known(family, page)
    new, closed = sorted(set(gaps) - set(listed)), sorted(set(listed) - set(gaps))
    assert not new and not closed, (f"{family}:{template}: new gaps {new}; closed gaps (remove them from shadow/gaps/{family}/{page}.json) {closed}. "
                                    f"A gap the owner accepts goes to shadow/accepted.json with its date and reason")


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
