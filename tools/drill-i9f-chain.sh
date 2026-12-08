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
# The Banking and Genomics command lines are TO CONFIRM with their lanes (plan section 6: they start only after the framework verdict).
# Rules: no heap setting anywhere. Banking's .dmod is bound to the EXACT kernel build: its leg runs build, pack, install from the frozen commit (drill.py parts) on the
# ONE framework install; after ANY framework rebuild the Banking leg starts again from the start (never reuse a pack made against an older kernel).
# A killed lake build leaves <hash>.building in a lake cache: removed here, by name, before each leg.
set -u
W=$(pwd -P); . "${DRILL_ENV_FILE:-$W/tools/drill-i9f.env}"
leg() { local n=$1; shift; echo "== leg $n start $(date '+%F %T') commit $(git -C "$W" rev-parse --short HEAD)"; "$@"; local rc=$?; echo "== leg $n end $(date '+%F %T') rc=$rc"; return $rc; }
clean_building() { local d f; for d in "$@"; do [ -d "$d" ] || continue; for f in "$d"/*.building; do [ -d "$f" ] && { echo "removing stale lake build $f"; rm -rf -- "$f"; }; done; done; return 0; }
[ -d "$W/vendor/drishti-elements/$I9F_ELEMENTS_VERSION" ] || { echo "Elements $I9F_ELEMENTS_VERSION is not vendored at $W/vendor/drishti-elements (D3 not in?)"; exit 3; }
[ "$(ls "$W/vendor/drishti-elements" | wc -l)" = 1 ] || { echo "more than one Elements version vendored: $(ls "$W/vendor/drishti-elements" | tr '\n' ' ')"; exit 3; }
clean_building "$DRISHTI_LAKE_CACHE"
leg framework tools/drill.sh --full --no-push --keep-going --mask-indexer || exit 1
clean_building "$DRISHTI_LAKE_CACHE" "$I9F_BANKING_LAKE_CACHE"
cd "$I9F_BANKING_HOME" || exit 2
# DRISHTI_FRAMEWORK = the Banking home copy of the one install. The parts build/pack/install bind the .dmod to that kernel build.
export DRISHTI_FRAMEWORK=$I9F_FW_HOME_BANKING DRISHTI_HOME=$I9F_FW_HOME_BANKING DRISHTI_LOCAL_MAVEN_REPO=$I9F_BANKING_M2
leg banking-java python3 tools/drill.py --framework "$I9F_FW_HOME_BANKING" --maven-repo "$I9F_BANKING_M2" --parts preflight,build,pack,install,start,goldens,it || exit 1   # TO CONFIRM: flags (no --heavy, no PYTEST_ADDOPTS)
# test_pack_designer_source is slow_test(400): about 124 s, inside the 45 m. Banking console tests need pyarrow >= 26.0.1 (8 tests): check before launch
leg banking-console timeout "$I9F_BANKING_CONSOLE_TIMEOUT" "$DRISHTI_PYTHON" -m pytest -q -p no:cacheprovider $I9F_BANKING_CONSOLE_ARGS -rfEs tests/console || exit 1
clean_building "$I9F_BANKING_LAKE_CACHE"
cd "$I9F_GENOMICS_HOME" || exit 2
# Genomics (its own copy of the one install): module build + unit tests + .dmod pack (C1-C14), the start test WITHOUT JAVA_TOOL_OPTIONS, then tests/it (its own Maven
# project, outside the root pom: H2SamplePanelEquivalenceTest + H2FixturePanelEquivalenceTest, own lake fixture; needs the built .dmod and the SDK in the home copy), then the rest.
export DRISHTI_FRAMEWORK=$I9F_FW_HOME_GENOMICS DRISHTI_HOME=$I9F_FW_HOME_GENOMICS DRISHTI_LOCAL_MAVEN_REPO=$I9F_GENOMICS_M2; unset JAVA_TOOL_OPTIONS
leg genomics-build timeout "$I9F_GENOMICS_TIMEOUT" python3 tools/fw.py mvn clean verify || exit 1
leg genomics-install python3 tools/app.py install --app-home "$I9F_GENOMICS_HOME/app" --envs "$I9F_GENOMICS_HOME/envs" --engines-build "$DRISHTI_ENGINES_HOME" || exit 1   # TO CONFIRM: the folders
leg genomics-start timeout 5m "$DRISHTI_PYTHON" -m pytest -q -p no:cacheprovider -rfEs tests/test_start.py || exit 1
REV=$(sed -n 's/.*-Drevision=\([^ ]*\).*/\1/p' .mvn/maven.config | head -1)
leg genomics-it timeout "$I9F_GENOMICS_TIMEOUT" mvn -f tests/it/pom.xml -s "$DRISHTI_FRAMEWORK/sdk/settings.xml" -Drevision="$REV" -Ddrishti.framework="$DRISHTI_FRAMEWORK" -Ddrishti.python="$DRISHTI_PYTHON" -Dmaven.repo.local="$I9F_GENOMICS_M2" clean verify || exit 1   # the QA_GUIDE line; no heap setting
leg genomics-python timeout 10m "$DRISHTI_PYTHON" -m pytest -q -p no:cacheprovider -rfEs tests/loaders tests/tools tests/console tests/framework || exit 1
