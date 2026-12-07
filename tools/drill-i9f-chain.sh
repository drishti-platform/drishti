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
set -u
W=$(pwd -P); . "${DRILL_ENV_FILE:-$W/tools/drill-i9f.env}"
leg() { local n=$1; shift; echo "== leg $n start $(date '+%F %T') commit $(git -C "$W" rev-parse --short HEAD)"; "$@"; local rc=$?; echo "== leg $n end $(date '+%F %T') rc=$rc"; return $rc; }
leg framework tools/drill.sh --full --no-push --keep-going --mask-indexer || exit 1
cd "$I9F_BANKING_HOME" || exit 2
leg banking-java python3 tools/drill.py --parts preflight,build,pack,install,start,goldens,it || exit 1     # TO CONFIRM: flags (no --heavy, no PYTEST_ADDOPTS)
leg banking-console timeout "$I9F_BANKING_CONSOLE_TIMEOUT" "$DRISHTI_PYTHON" -m pytest -q -p no:cacheprovider $I9F_BANKING_CONSOLE_ARGS -rfEs tests/console || exit 1
cd "$I9F_GENOMICS_HOME" || exit 2
leg genomics timeout "$I9F_GENOMICS_TIMEOUT" "$DRISHTI_PYTHON" tools/app.py check || exit 1                  # TO CONFIRM: check, build, pack, install, test, then tests/test_start.py
