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

"""The worker caps the threads of native libraries from python.pool.threads and can see the node Python's own site-packages."""
import sys
from pathlib import Path

import pytest

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "main" / "python"))


def load(tmp_path):
    """The worker module needs the supervisor's worker library (channel, guard) on the path; without it the test is skipped, as test_sdk's are."""
    from supervised_worker import host_lib
    lib = host_lib(tmp_path)
    if lib and lib not in sys.path:
        sys.path.append(lib)
    try:
        import drishti_compute.worker as worker
    except ImportError:
        pytest.skip("the supervisor's worker library: set DRISHTI_WORKER_LIB or DRISHTI_ENGINE_HOST_JAR")
    return worker


def test_cap_threads_sets_every_native_library_variable(tmp_path):
    worker = load(tmp_path)
    env = {}
    worker.cap_threads(3, env)
    assert env == {name: "3" for name in ("OMP_NUM_THREADS", "OPENBLAS_NUM_THREADS", "MKL_NUM_THREADS", "NUMEXPR_NUM_THREADS", "POLARS_MAX_THREADS")}
    worker.cap_threads(0, env)                                  # never below one
    assert set(env.values()) == {"1"}


def test_host_site_folders_are_real_folders(tmp_path):
    worker = load(tmp_path)
    assert all(Path(f).is_dir() for f in worker.host_site_folders())


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
