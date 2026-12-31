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
"""same_answers.py itself: the Python sources answer every id of the fixed list from the stand-in, a record compares equal with
itself, and one changed figure, one missing field and one answer not held are each found and named."""
import copy
import json

import same_answers as SA


def test_python_answers_the_fixed_list_and_a_record_equals_itself(fake, tmp_path, capsys):
    answers = SA.python_answers(fake.base, SA.IDS)
    by_id = {x["id"]: x for x in answers}
    assert [x["id"] for x in answers if x["data"] is None] == ["NEWS-", "OTHER-1", "QUOTE-NOPE", "QUOTE-bad symbol!", "PX-NOPE"]
    assert not [x for x in answers if x.get("error")]
    long = by_id["PX-LONG"]["data"]
    assert long["ANALYTICS"]["OBSERVATIONS"] == 298 and long["ANALYTICS"]["BENCHMARK"] == "SPY"            # two bars have no close
    assert None not in (long["ANALYTICS"]["BETA"], long["ANALYTICS"]["CORRELATION"], long["ANALYTICS"]["RETURN_6M"])
    assert by_id["QUOTE-LONG"]["data"]["ANALYTICS"]["BETA"] is None and by_id["QUOTE-LONG"]["data"]["NAME"] == "LONG Short"
    thin = by_id["QUOTE-THIN"]["data"]
    assert (thin["PRICE"], thin["PREVIOUS_CLOSE"], thin["MARKET_STATE"], thin["DAY_RANGE"], thin["AS_OF"]) == (10.125, 9.875, "UNKNOWN", "", "")
    many = by_id["NEWS-Many"]["data"]
    assert many["FETCHED"] == 40 and many["COUNT"] == 15 and [s["STEP"] for s in many["PIPELINE"]] == ["relevance", "duplicates", "limit"]
    assert many["ITEMS"][-1]["PUBLISHED"] <= many["ITEMS"][0]["PUBLISHED"] and by_id["NEWS-Many~all"]["data"]["PIPELINE"][0]["STEP"] == "duplicates"
    assert by_id["NEWS-Many_résumé"]["data"]["ENTITY"] == "Many résumé"
    assert by_id["NEWS-Federal_Reserve"]["data"]["ALIASES"] == ["Fed", "FOMC", "Powell"]

    record = tmp_path / "answers.json"
    record.write_text(json.dumps({"server": "x", "answers": answers}), encoding="utf-8")
    assert SA.main(["compare", str(record), "--web", fake.base]) == 0
    assert f"{len(SA.IDS)} of {len(SA.IDS)} ids the same" in capsys.readouterr().out

    other = copy.deepcopy(answers)
    for x in other:
        if x["id"] == "QUOTE-LONG":
            x["data"]["ANALYTICS"]["VOLATILITY"] += 1e-6
            del x["data"]["CURRENCY"]
            x["data"]["PROVENANCE"]["FETCHED"] = "another time"                    # the time of the call: left out
            x["data"]["VOLUME"] = int(x["data"]["VOLUME"])                         # the same number
        if x["id"] == "NEWS-Acme":
            x["data"] = None
    changed = tmp_path / "changed.json"
    changed.write_text(json.dumps({"server": "y", "answers": other}), encoding="utf-8")
    assert SA.main(["compare", str(record), "--with", str(changed)]) == 1
    out = capsys.readouterr().out
    assert "DIFFERENT quote QUOTE-LONG" in out and "ANALYTICS.VOLATILITY" in out and "only there ['CURRENCY']" in out
    assert "DIFFERENT news NEWS-Acme" in out and "held here: False, there: True" in out
    assert f"{len(SA.IDS) - 2} of {len(SA.IDS)} ids the same" in out and "FETCHED: " not in out


def test_the_stand_in_gives_the_same_bytes_every_time():
    import fakeweb
    assert fakeweb.long_body("LONG") == fakeweb.long_body("LONG") != fakeweb.long_body("SPY")
    assert fakeweb.many_feed("Many") == fakeweb.many_feed("Many")


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
