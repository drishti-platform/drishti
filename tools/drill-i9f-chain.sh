#!/usr/bin/env bash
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

# The i9f drill chain: ONE unit (heavy.sh waits on the unit name i9f-drill), three legs one after the other, each stops the chain unless rc=0.
#   systemd-run --user --unit=i9f-drill --collect -p CPUAccounting=yes -p MemoryAccounting=yes -p RuntimeMaxSec=4h --working-directory=$W \
#     bash -lc "DRILL_ENV_FILE=$W/tools/drill-i9f.env $W/tools/drill-i9f-chain.sh > $B/logs/i9f/drill/drill.log 2>&1"
# The first and second application command lines are TO CONFIRM with their lanes (plan section 6: they start only after the framework verdict).
# Rules: no heap setting anywhere. The first application's .dmod is bound to the EXACT kernel build: its leg runs build, pack, install from the frozen commit (drill.py parts) on the
# ONE framework install; after ANY framework rebuild the first application leg starts again from the start (never reuse a pack made against an older kernel).
# A killed lake build leaves <hash>.building in a lake cache: removed here, by name, before each leg.
set -u
W=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd -P); cd "$W" || exit 2; . "${DRILL_ENV_FILE:-$W/tools/drill-i9f.env}"; DRILL_FW_M2=$DRISHTI_LOCAL_MAVEN_REPO   # the framework repository: the first application reads it as its read-only tail
leg() { local n=$1; shift; echo "== leg $n start $(date '+%F %T') commit $(git -C "$W" rev-parse --short HEAD)"; "$@"; local rc=$?; echo "== leg $n end $(date '+%F %T') rc=$rc"; return $rc; }
clean_building() { local d f; for d in "$@"; do [ -d "$d" ] || continue; for f in "$d"/*.building; do [ -d "$f" ] && { echo "removing stale lake build $f"; rm -rf -- "$f"; }; done; done; return 0; }
[ -d "$W/vendor/drishti-elements/$I9F_ELEMENTS_VERSION" ] || { echo "Elements $I9F_ELEMENTS_VERSION is not vendored at $W/vendor/drishti-elements (D3 not in?)"; exit 3; }
[ "$(ls "$W/vendor/drishti-elements" | wc -l)" = 1 ] || { echo "more than one Elements version vendored: $(ls "$W/vendor/drishti-elements" | tr '\n' ' ')"; exit 3; }
FAIL=0; START=${I9F_START_LEG:-framework}   # framework | app1 | app2: start the chain at that leg (legs 2 and 3 use the home copies)
case "$START" in framework|app1|app2) ;; *) echo "I9F_START_LEG must be framework, app1 or app2"; exit 3;; esac
rank() { case "$1" in framework) echo 1;; app1) echo 2;; app2) echo 3;; esac; }
from() { [ "$(rank "$1")" -ge "$(rank "$START")" ]; }
clean_building "$DRISHTI_LAKE_CACHE"
if from framework; then leg framework tools/drill.sh --full --no-push --keep-going --mask-indexer || { FAIL=1; echo "== leg framework FAILED (rc recorded, chain continues)"; }; fi
if from app1; then
clean_building "$DRISHTI_LAKE_CACHE" "$I9F_APP1_LAKE_CACHE"
cd "$I9F_APP1_HOME" || exit 2
# DRISHTI_FRAMEWORK = the first application home copy of the one install. The parts build/pack/install bind the .dmod to that kernel build.
# The home copy has no .git: the framework's lake hash is computed once in the framework worktree W (as drill.sh does). The first application's merged lake lives in ITS lake cache.
export DRISHTI_LAKE_HASH; DRISHTI_LAKE_HASH=$(cd "$W" && python3 tools/drillkit/lake_cache.py hash)
export DRISHTI_FRAMEWORK=$I9F_FW_HOME_APP1 DRISHTI_HOME=$I9F_FW_HOME_APP1 DRISHTI_LOCAL_MAVEN_REPO=$I9F_APP1_M2 DRISHTI_LAKE_CACHE=$I9F_APP1_LAKE_CACHE
export DRISHTI_APP_HOME=$I9F_APP1_STATE/app DRISHTI_ENVS=$I9F_APP1_STATE/envs APP_TEST_APP_HOME=$I9F_APP1_STATE/app; mkdir -p "$DRISHTI_APP_HOME" "$DRISHTI_ENVS" "$I9F_APP1_STATE/out"
leg app1-java python3 tools/drill.py --framework "$I9F_FW_HOME_APP1" --maven-repo "$I9F_APP1_M2" --tail "$DRILL_FW_M2" --out "$I9F_APP1_STATE/out" --parts preflight,build,pack,install,start,goldens,it || exit 1   # proven 12-08: build 9 min (no --heavy, no PYTEST_ADDOPTS)
# test_pack_designer_source is slow_test(400): about 124 s, inside the 45 m. The first application console tests need pyarrow >= 26.0.1 (8 tests): check before launch
leg app1-console timeout "$I9F_APP1_CONSOLE_TIMEOUT" "$DRISHTI_PYTHON" -m pytest -q -p no:cacheprovider $I9F_APP1_CONSOLE_ARGS -rfEs tests/console || { FAIL=1; echo "== leg app1-console FAILED (rc recorded, chain continues)"; }
fi
if from app2; then
clean_building "$I9F_APP1_LAKE_CACHE"
cd "$I9F_APP2_HOME" || exit 2
# The second application (its own copy of the one install): module build + unit tests + .dmod pack (C1-C14), the start test WITHOUT JAVA_TOOL_OPTIONS, then tests/it (its own Maven
# project, outside the root pom: H2SamplePanelEquivalenceTest + H2FixturePanelEquivalenceTest, own lake fixture; needs the built .dmod and the SDK in the home copy), then the rest.
export DRISHTI_FRAMEWORK=$I9F_FW_HOME_APP2 DRISHTI_HOME=$I9F_FW_HOME_APP2 DRISHTI_LOCAL_MAVEN_REPO=$I9F_APP2_M2; unset JAVA_TOOL_OPTIONS
mkdir -p "$I9F_APP2_STATE/app" "$I9F_APP2_STATE/envs"; export DRISHTI_ENGINES_BUILD="$I9F_APP2_ENGINE_BUILD" DRISHTI_APP_HOME=$I9F_APP2_STATE/app DRISHTI_ENVS=$I9F_APP2_STATE/envs   # tests/tools/test_app_start.py skips without DRISHTI_ENGINES_BUILD
leg app2-build timeout "$I9F_APP2_TIMEOUT" python3 tools/fw.py mvn -Dmaven.repo.local.tail="$DRILL_FW_M2" clean verify || exit 1   # the SDK repository has no engine kit (engine-api): read it from the framework repository as a tail
leg app2-install python3 tools/app.py install --app-home "$I9F_APP2_STATE/app" --envs "$I9F_APP2_STATE/envs" --engines-build "$I9F_APP2_ENGINE_BUILD" || exit 1   # the engine jar sits in the engines build folder, not its root
leg app2-start timeout 5m "$DRISHTI_PYTHON" -m pytest -q -p no:cacheprovider -rfEs tests/test_start.py || exit 1
REV=$(sed -n 's/.*-Drevision=\([^ ]*\).*/\1/p' .mvn/maven.config | head -1)
leg app2-it timeout "$I9F_APP2_TIMEOUT" mvn -f tests/it/pom.xml -s "$DRISHTI_FRAMEWORK/sdk/settings.xml" -Drevision="$REV" -Ddrishti.framework="$DRISHTI_FRAMEWORK" -Ddrishti.python="$DRISHTI_PYTHON" -Dmaven.repo.local="$I9F_APP2_M2" -Dmaven.repo.local.tail="$DRILL_FW_M2" clean verify || exit 1   # the QA_GUIDE line; no heap setting
leg app2-python timeout 10m "$DRISHTI_PYTHON" -m pytest -q -p no:cacheprovider -rfEs tests/loaders tests/tools tests/console tests/framework || exit 1
fi
echo "== chain end $(date '+%F %T') failed=$FAIL"; exit $FAIL
