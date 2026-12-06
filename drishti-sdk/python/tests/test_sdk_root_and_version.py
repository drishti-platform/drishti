"""drishti_sdk (root) and drishti_sdk.version."""
from __future__ import annotations

import pytest

import drishti_sdk
from drishti_sdk import _lock, version


def test_require_accepts_its_own_level_and_revision():
    drishti_sdk.require(drishti_sdk.API)
    drishti_sdk.require(drishti_sdk.API, drishti_sdk.__version__)


def test_require_refuses_in_one_sentence_naming_both():
    with pytest.raises(drishti_sdk.SdkError) as e:
        drishti_sdk.require("2.0")
    assert "2.0" in str(e.value) and drishti_sdk.API in str(e.value) and "Fix:" in str(e.value)
    with pytest.raises(drishti_sdk.SdkError) as e2:
        drishti_sdk.require(drishti_sdk.API, "9.9.9")
    assert "9.9.9" in str(e2.value)


def test_sdk_error_keeps_its_parts():
    e = drishti_sdk.SdkError.of("what", "why.", "fix")
    assert (e.what, e.why, e.fix) == ("what", "why", "fix") and str(e) == "what: why. Fix: fix"


def test_product_reads_maven_config(tmp_path):
    (tmp_path / ".mvn").mkdir()
    (tmp_path / ".mvn" / "maven.config").write_text("-Drevision=2.9.11.i5\n")
    assert version.product(tmp_path) == "2.9.11.i5"



def test_tag_of():
    assert version.tag_of("2.9.11.i5") == "v2.9.11.i_5"
    assert version.tag_of("2.9.11.i7b") == "v2.9.11.i_7b"
    assert version.tag_of("2.9.11") == "v2.9.11"


@pytest.mark.parametrize("api,ok", [("1.0", True), ("1.99", True), ("1.4", True), ("2.0", False), ("0.9", False), (None, False), ("x", False)])
def test_api_problem(api, ok):
    assert (version.api_problem(api) is None) is ok
    if not ok:
        assert "the server" in version.api_problem(api)


def test_parse_api_and_range():
    assert version.parse_api("1.4") == (1, 4) and version.parse_api("1") is None
    assert version.api_supported() == "1.0 to 1.99"


def test_lock_is_exclusive_and_times_out(tmp_path):
    f = tmp_path / "x.lock"
    with _lock.locked(f):
        with pytest.raises(TimeoutError):
            with _lock.locked(f, seconds=0.2):
                pass
    with _lock.locked(f, seconds=0.2):
        pass
