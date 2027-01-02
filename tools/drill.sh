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

# "Drill it": verify everything, push develop, merge develop into main, push main.
# Nothing is pushed or merged unless the verification passes.
#
#   tools/drill.sh              full drill (or the light one when the commits since origin/develop touch only docs)
#   tools/drill.sh --docs       light drill: the gate's static and docs checks, the other docs console tests, the Python tool tests.
#                               Refused when the commits since origin/develop touch anything but docs/**, *.md, help.yaml, tools/docs/**
#   tools/drill.sh --full       the full drill even when only docs changed
#   tools/drill.sh --no-push    verify only: no push, no merge (the timing of each stage is printed either way)
#   tools/drill.sh --keep-going run every job to its end even after one has failed (the default stops the rest at the first failure)
#   tools/drill.sh --gate       the gate only (stage 1), then stop: no lanes, no push; on any branch (a quick check before a drill)
#   tools/drill.sh --fix        a fix drill: the gate, then only the lanes that have not passed at an ancestor of HEAD or that the commits
#                               since their last pass can reach (tools/drillkit/drill_lanes.py); a console lane that failed in some files
#                               runs those and the files the fix reaches. Never skips a lane the commits touch. The release drill is --full.
#   tools/drill.sh --plan       print the parts (tools/drillkit/drill_parts.py table) and their budget by window (drill_plan.py windows) and
#                               stop; exit 1 when a window is over 20 threads, 40 GB or its server JVM limit (5 beside browser parts, 6 otherwise) (the drill refuses to start then too)
#   tools/drill.sh --lanes a,b  the gate, then these parts only: a part by its name (E-console, N-java-1, ...; N-java = both shards) or every part of a lane (browser,
#                               other, tools-a, tools-b, java-core, java-it, java = both, containers, anywhere, dropin); verify only.
#                               --parts a,b is the same.
#                               A gate that passed at this exact commit with a clean tree (marker <data>/drill/gate-passed.json, server jar in lib/
#                               and modules built) is not run again by --lanes: one line says so. --regate runs it anyway.
#   tools/drill.sh --regate     with --lanes: run the gate even when it already passed at this commit
#   tools/drill.sh --dry-run    the admission loop alone: no gate, no servers, no tests, each selected part sleeps its budget / 60 s
#                               (tools/drillkit/admission.sh --dry; DRILL_DRY_SCALE, --lanes picks the parts); first prints the pre-check verdicts
#   A drill never writes a tracked file: when it ends it lists any tracked file it changed and fails.
#   DRILL_CONTAINERS=full|smoke the containers lane: full runs every Testcontainers test after the browser lane as well as the smoke test;
#                               smoke never; default: full only when the diff since origin/main needs it (container_smoke.py full-needed)
#   tools/drill.sh --resume     a full drill that skips what already passed (at a newer commit: only what its changed main sources do not reach, see
#                               TEST_HARNESS.md 3.10a): every finished test of the lanes is a line of
#                               <data>/drill/journal.jsonl (DRILL_JOURNAL names another file; tools/drillkit/drill_journal.py); with --resume a test that passed there with the
#                               same key (hash of its own files) is not run again; failed and missing tests run. The gate always runs.
#   tools/drill.sh --affected [--base REF] [--dry-run]   only the Maven modules and test files the diff against REF (default origin/develop) can reach
#                               (tools/drillkit/affected.py; for builders, never a release proof; working-tree edits included; no push)
#   DRILL_MVN_ARGS="..."        extra Maven arguments for every Maven run (e.g. -Ddrishti.test.forks=1 to run the test classes serially)
#   DRILL_BROWSER_WORKERS, DRILL_OTHER_WORKERS, DRILL_TOOLS_WORKERS   the pytest workers of the console lanes and of each tools lane (DRILL_BROWSER_WORKERS also caps every browser part's workers; default by
#                               the machine: browser max(2, CPUs/3) at most 12, other max(2, CPUs/4), tools max(2, CPUs/6); 24 CPUs: 8, 6 and 4;
#                               tools/drillkit/drill_plan.py sized). The browser workers share the lane servers (TEST_HARNESS.md, "Lane servers")
#   Priorities (nice): browser 0; other, tools-a, tools-b, containers, anywhere, dropin 5; the Java lanes 10 (their test forks inherit it)
#   Budgets: each lane's wall budget (drill_plan.py budgets; DRILL_BUDGET_<LANE> overrides, e.g. DRILL_BUDGET_BROWSER=2400) is printed when the
#                               lanes start; at the end every lane over its budget is named ("lane X over budget"), reported, never failed
#   DRILL_JAVA_CORE_ARGS, DRILL_JAVA_IT_ARGS   the Java verify as two concurrent Maven lanes, java-core and java-it, each in a copy of its own
#                               (Maven arguments after the goals; DRILL_JAVA_CORE_GOALS / DRILL_JAVA_IT_GOALS, default "clean verify"). When either
#                               is set, a full drill runs java-core and java-it instead of java (the timing tests run in java-core, at the end)
#   DRILL_GATE_THREADS          Maven threads of the gate's build (default 1C: one per CPU)
#   DRILL_KNOWN_CHECKS          a file of tools quick-check tests the release accepts as known reds, with the figures it accepted (tools/drillkit/known_checks.py)
#   DRILL_BROWSER_RERUNS        browser-lane files re-run at a time (default 1); DRILL_LANE_LIMIT a console lane's time limit in seconds
#
# Full drill (docs/architecture/TEST_HARNESS.md, "Parts and admission"; the i9b drill design):
# 1. The gate, a few minutes, every job at once; the first failure stops the drill with the list: licence headers; the generated documents
#    and data that must be current; the docs and help console tests; the quick file checks (every test marked static); and one Java 25 build
#    of the working tree (-P api-docs, Spotless) that runs only the rule tests and makes the server jar and the modules every later step uses.
#    Then, still the gate, each a refusal: the ONE shared lake verified (never built in a drill: DRILL_BUILD_LAKE=1 builds it), HEAD, the jar's
#    digest and the lake's hash pinned, the parts' budget by window checked (20 threads, 40 GB, at most 5 server JVMs beside browser parts, the owner's stack counted), S1 (auth) and S2
#    (in-tree) warmed through tools/lane_servers.py and held by this shell (healthy in 180 s), and every part's tests collected.
# 2. The parts (tools/drillkit/drill_parts.py: N no server, E-pristine, E on S1, P on S1+S2, V on S2 as var-all, O own slots, L lake writers,
#    X serial changers on S1, T timing alone; one part per test kind), admitted by tools/drillkit/admission.sh: a part starts once the parts
#    it follows have ended and its threads and GB fit beside the servers and the owner's stack; fillers never take room an E/P/O part needs;
#    the monitor (drill_monitor.py guard) closes admission over load 26 for 3 minutes or under 12 GB free and stops the lowest part over 32 for
#    5 minutes or under 8 GB; a server JVM beyond 2 + 3 fails the part that started it; 3 set-up errors in a row abort a part; HEAD, the jar
#    and the lake are re-checked at each part's start. Each part has its own log (<data>/drill/part-<part>.log), journal lines and pass record
#    (lanes-state.json, keyed by part, for --fix and --resume). The browser parts record every page's load time (pageloads.jsonl) and the
#    visual snapshots; the command and API sweeps run in E; the container smoke test, the release from another folder (a release blocker)
#    and the drop-in test are parts of their own. A console test that fails is run once more on its own (file by file); one that passes then
#    is a flake (flakes.log); one listed in tools/drill-known.txt is accepted. The Java parts run from the gate's build, in a copy each.
set -euo pipefail
shopt -s nullglob
cd "$(dirname "$0")/.."
# the ONE JDK of the drill (Java 25 only; the index repository's drill.env pins DRILL_JAVA_HOME): every Maven run, the console tests' server
DRILL_JAVA_HOME="${DRILL_JAVA_HOME:-/usr/lib/jvm/java-25-openjdk-amd64}"
export JAVA_HOME="$DRILL_JAVA_HOME"
# No JVM of the drill unpacks native code (DuckDB 60 MB, RocksDB, CatBoost, jansi) into /tmp, whose per-user quota a killed fork
# would fill: ./mvnw starts Maven with -Djava.io.tmpdir=<repo>/data/tmp/maven (in a copy, the copy's own), the test forks get
# <module>/target/tmp (the parent pom's argLine), and the console and tool tests start java through tools/javacmd.py.

MODE=auto; PUSH=1; KEEP_GOING=0; GATE_ONLY=0; FIX=0; ONLY_LANES=""; RESUME=0; REGATE=0; PLAN_ONLY=0; DRY=0; MASK_INDEXER=${DRILL_MASK_INDEXER:-0}
if [[ "${1:-}" == --affected ]]; then
  shift; base=(); dry=()
  while (( $# )); do
    case "$1" in
      --base) base=(--base "$2"); shift 2 ;;
      --base=*) base=(--base "${1#--base=}"); shift ;;
      --dry-run) dry=(--dry-run); shift ;;
      *) echo "drill: --affected takes --base REF and --dry-run" >&2; exit 2 ;;
    esac
  done
  exec python3 tools/drillkit/affected.py run "${base[@]}" "${dry[@]}"
fi
args=()
while (( $# )); do
  if [[ ( "$1" == --lanes || "$1" == --parts ) && $# -ge 2 ]]; then args+=("--lanes=$2"); shift 2; else args+=("$1"); shift; fi
done
for a in "${args[@]}"; do
  case "$a" in
    --gate) GATE_ONLY=1; PUSH=0 ;;
    --docs) MODE=docs ;;
    --full) MODE=full ;;
    --no-push) PUSH=0 ;;
    --keep-going) KEEP_GOING=1 ;;
    --resume) RESUME=1 ;;
    --fix) FIX=1; MODE=full ;;
    --lanes=*|--parts=*) ONLY_LANES=${a#--*=}; MODE=full; PUSH=0 ;;
    --dry-run) DRY=1; PUSH=0; MODE=full ;;
    --mask-indexer) MASK_INDEXER=1 ;;
    --regate) REGATE=1 ;;
    --plan) PLAN_ONLY=1; PUSH=0; MODE=full ;;
    *) echo "drill: unknown option $a (use --docs, --full, --fix, --resume, --lanes=a,b, --parts=a,b, --regate, --plan, --dry-run, --no-push, --keep-going, --mask-indexer, --gate, --affected)" >&2; exit 2 ;;
  esac
done

# ---- the parts' plan ---------------------------------------------------------------------------------------------------------
PARTS_PY=tools/drillkit/drill_parts.py
selected_parts() {   # the parts this drill admits (those of --lanes, else all) that have members, one a line
  local names; names=$(python3 tools/drillkit/drill_lanes.py parts ${ONLY_LANES//,/ }) || return 2
  python3 "$PARTS_PY" nonempty $names
}

[[ $PUSH == 0 || "$(git rev-parse --abbrev-ref HEAD)" == "develop" ]] || { echo "drill: must be on develop" >&2; exit 1; }
(( PLAN_ONLY || DRY )) || [[ -z "$(git status --porcelain)" ]] || { echo "drill: commit your changes first" >&2; exit 1; }

# the light drill is for commits that touch only documentation
DOCS_ONLY_RE='^(docs/|tools/docs/|.*\.md$|(.*/)?help\.yaml$)'
git fetch -q origin develop 2>/dev/null || echo "drill: could not fetch origin/develop; using the last known one" >&2
changed=$(git diff --name-only origin/develop..HEAD 2>/dev/null || true)
non_docs=$(printf '%s\n' "$changed" | grep -v '^$' | grep -Ev "$DOCS_ONLY_RE" || true)
if [[ "$MODE" == auto ]]; then
  if [[ -n "$changed" && -z "$non_docs" ]]; then MODE=docs; else MODE=full; fi
elif [[ "$MODE" == docs && -n "$non_docs" ]]; then
  echo "drill: --docs refused: these changes since origin/develop are not documentation:" >&2; printf '%s\n' "$non_docs" | head -20 >&2
  exit 1
fi
echo "drill: mode = $MODE$([[ $GATE_ONLY == 1 ]] && echo ' (gate only)')$([[ $PUSH == 0 ]] && echo ' (no push)')$([[ $KEEP_GOING == 1 ]] && echo ' (keep going)')"

# the i9b drill's exact arguments (risk home, recorded file, -Dspeed.exposure, absolute DRISHTI_PYTHON): tools/drill-i9b.env, or DRILL_ENV_FILE
DRILL_ENV_FILE="${DRILL_ENV_FILE:-$(pwd -P)/tools/drill-i9b.env}"
if [[ -f "$DRILL_ENV_FILE" ]]; then
  # shellcheck disable=SC1090
  . "$DRILL_ENV_FILE"; echo "drill: arguments from $DRILL_ENV_FILE (DRILL_MVN_ARGS=$DRILL_MVN_ARGS)"
fi
if (( PLAN_ONLY )); then
  echo "drill: plan for $(git log --oneline -1) on $(nproc 2>/dev/null || echo 4) CPUs, $(awk '/^MemTotal:/ { print int($2 / 1048576) }' /proc/meminfo) GB"
  python3 "$PARTS_PY" table
  plan_parts=$(selected_parts | paste -sd, -) || exit 2
  echo "drill: plan: parts ${plan_parts:-none}"
  python3 tools/drillkit/drill_plan.py windows --parts "$plan_parts"; exit $?
fi
if (( DRY )); then
  # the pre-check verdicts, read only (a real drill stops on the first failure; a dry run prints them all and goes on): no server, no lake, no slot
  _v() { echo "drill: dry pre-check: $1: $2"; }
  _rev=$(sed -n 's/^-Drevision=//p' .mvn/maven.config 2>/dev/null | head -1)
  _m2=$(grep -o -e '-Dmaven\.repo\.local=[^ ]*' <<< "${MAVEN_OPTS:-} ${DRILL_MVN_ARGS:-}" | head -1 | cut -d= -f2-)
  _v "maven.config revision" "${_rev:-none}"
  if [[ -z "$_m2" ]]; then _v "maven repository" "FAIL no -Dmaven.repo.local (Maven would use its default repository)"
  elif [[ -n "$_rev" ]] && compgen -G "$_m2/com/ash/drishtiplatform/framework/*/$_rev" >/dev/null; then _v "maven repository" "FAIL $_m2 holds revision $_rev (delete com/ash/drishtiplatform/framework/*/$_rev)"
  else _v "maven repository" "ok $_m2 (holds no $_rev)"; fi
  [[ -d "${DRISHTI_LAKE_CACHE:-}" ]] && _v "lake cache" "ok $DRISHTI_LAKE_CACHE" || _v "lake cache" "MISSING ${DRISHTI_LAKE_CACHE:-DRISHTI_LAKE_CACHE not set}"
  _w="${PYTHONPATH%%:*}"
  [[ "$_w" == *.whl && -f "$_w" ]] && _v "wheel on PYTHONPATH" "ok $_w" || _v "wheel on PYTHONPATH" "MISSING first entry '${_w:-empty}' (place the pinned wheel in lib/wheels)"
  [[ -d "${DRISHTI_RISK_HOME:-}" ]] && _v "risk home" "ok $DRISHTI_RISK_HOME" || _v "risk home" "MISSING ${DRISHTI_RISK_HOME:-DRISHTI_RISK_HOME not set}"
  "${DRISHTI_PYTHON:-python3}" tools/drillkit/drill_readiness.py check --stage all || true   # every readiness verdict, none stops a dry run
  "${DRISHTI_PYTHON:-python3}" tools/drillkit/drill_preflight.py run --dry --drill-pid $$ || true   # the pre-flight's verdict, removing nothing
  # the admission loop alone, its parts sleeping budget / scale seconds: seconds, not the minutes of a real part
  ADMIT_EVERY="${ADMIT_EVERY:-1}" exec bash tools/drillkit/admission.sh --dry --scale "${DRILL_DRY_SCALE:-1200}" --parts "$(selected_parts | paste -sd, -)"
fi

# the Python of the tests: DRISHTI_PYTHON (passed in from outside: any interpreter with drishti-console/requirements-test.txt), else
# python3 on the PATH; the drill makes no environment and names none
PY="${DRISHTI_PYTHON:-python3}"
export DRISHTI_PYTHON="$PY"      # the lanes (Java ITs, PackagedServer, the servers the tests start) use this one interpreter too
# every server the drill starts refuses a hot book read with no reader scope (drishti.hot.strict-scopes, i12 H8-4; the test JVMs set it in the pom)
export DRISHTI_HOT_STRICT_SCOPES=true
if ! command -v "$PY" >/dev/null; then
  echo "drill: no Python at $PY: set DRISHTI_PYTHON to a Python with drishti-console/requirements-test.txt installed" >&2
  exit 1
fi
# the test servers run the compute pool `python` in this interpreter: a library at another version than the lock refuses every Python run
# (DRS-9074) and fails a dozen browser tests hours later; stop now with the remedy (requirements-test.txt installs the pins)
pins_of() {   # the pins the interpreter differs on (run with the caller's PYTHONPATH, or with `env -u PYTHONPATH` as the test servers see it)
  "$@" - config/compute/locks/python.in <<'PYEOF'
import sys
from importlib import metadata
off = []
for raw in open(sys.argv[1], encoding="utf-8"):
    name, sep, want = raw.split("#", 1)[0].strip().partition("==")
    if sep:
        try:
            have = metadata.version(name.strip())
        except metadata.PackageNotFoundError:
            have = "missing"
        if have != want.strip():
            off.append(f"{name.strip()} {have} (pinned {want.strip()})")
print("; ".join(off))
PYEOF
}
pins_off=$(pins_of "$PY"); pins_off_clean=$(pins_of env -u PYTHONPATH "$PY")
if [[ -n "$pins_off" ]]; then
  echo "drill: the Python $PY (DRISHTI_PYTHON) differs from config/compute/locks/python.in: $pins_off" >&2
  echo "       install the pins into it: $PY -m pip install --no-index --no-deps lib/wheels/drishti_*.whl, then $PY -m pip install -r drishti-console/requirements-test.txt (or set DRISHTI_PYTHON to a Python that has them)" >&2
  exit 1
fi
if [[ "$pins_off" != "$pins_off_clean" ]]; then
  echo "drill: the pins differ with and without PYTHONPATH: the test servers get no PYTHONPATH. With it: '${pins_off:-all match}'; without it: '${pins_off_clean:-all match}'" >&2
  echo "       put the pinned libraries into the interpreter $PY itself (or unset PYTHONPATH)" >&2
  exit 1
fi
unset DRISHTI_DATA_DIR            # the caller's data folder (the owner's stack) is never the drill's: logs, tmp and the stale-state step live in <repo>/data
DATA="data"; mkdir -p "$DATA/drill"; LOGS=$(cd "$DATA/drill" && pwd -P)
# the previous run's failure logs are kept in runs/<when>/ (the last 20 runs), so a flake's traceback is not lost to the next run
if compgen -G "$LOGS/console-*.txt" >/dev/null || compgen -G "$LOGS/rerun-*.log" >/dev/null || compgen -G "$LOGS/*.log" >/dev/null; then
  # D9: named by the previous run's start (last-start.txt, written below), never by durations.json's mtime, which a run that died before
  # rewriting it leaves unchanged (that run's logs would then overwrite the folder of the one before)
  prev="$LOGS/runs/$(cat "$LOGS/last-start.txt" 2>/dev/null || date -r "$LOGS/durations.json" +%Y%m%d-%H%M%S 2>/dev/null || date +%Y%m%d-%H%M%S)"
  [[ -e "$prev" ]] && prev="$prev-$(date +%H%M%S)"; mkdir -p "$prev"
  cp -p "$LOGS"/*.log "$LOGS"/console-*.txt "$LOGS"/*.secs "$LOGS"/budget-*.txt "$LOGS"/snapshots.jsonl "$prev"/ 2>/dev/null || true
  [[ -d "$LOGS/snapshot-diffs" ]] && cp -rp "$LOGS/snapshot-diffs" "$prev"/ 2>/dev/null || true   # a failed snapshot's images outlive the next run
  rm -f "$prev/flakes.log"
  ls -1d "$LOGS"/runs/*/ 2>/dev/null | sort | head -n -20 | xargs -r rm -rf
  [[ -f "$LOGS/live-failures.log" ]] && cp -p "$LOGS/live-failures.log" "$prev"/ 2>/dev/null || true
  [[ -d "$LOGS/failures" ]] && cp -rp "$LOGS/failures" "$prev"/ 2>/dev/null || true
fi
# Live failures (owner rule 2026-11-30): every test (browser, Python, Java IT) appends a failure's details to this file the moment it fails
# (drishti-console/tests/live_traces.py, testkit LiveFailures); a browser failure's screenshots, console errors, server-log tail and trace
# go to $LOGS/failures/<test>/. The drill mirrors each new line into its own log while the lanes run (a tail started and killed here by PID).
rm -rf "$LOGS/failures"; : > "$LOGS/live-failures.log"
export DRILL_LIVE_FAILURES="$LOGS/live-failures.log" DRILL_FAILURES_DIR="$LOGS/failures"
tail -n 0 -F "$DRILL_LIVE_FAILURES" 2>/dev/null > >(sed -u 's/^/live-failure: /') &
LIVE_TAIL_PID=$!
# a refusal in the pre-checks below exits before drill_cleanup's trap exists: the mirror is stopped by its PID here too (B03: a batch runner retried a refused
# drill 20 times and left 61 tails behind); drill_cleanup replaces this trap and stops it as well
trap '[[ -n "${LIVE_TAIL_PID:-}" ]] && kill "$LIVE_TAIL_PID" 2>/dev/null; true' EXIT
date +%Y%m%d-%H%M%S > "$LOGS/last-start.txt"
rm -f "$LOGS"/*.secs "$LOGS"/timings-*.json "$LOGS"/rerun-*.log "$LOGS"/console-*.txt "$LOGS"/monitor-*.csv "$LOGS"/budget-*.txt   # this run's own; durations.json and flakes.log stay
# Every temporary file of the drill goes to a folder on disk under the data folder (git-ignored with the rest of data/), never the
# system /tmp: on a machine whose /tmp is a RAM disk, parallel suites would fill it and take memory from the test servers.
# DRISHTI_DRILL_TMP names another folder; it is emptied when the drill ends.
DRILL_TMP="${DRISHTI_DRILL_TMP:-$DATA/tmp/drill}"; mkdir -p "$DRILL_TMP"; DRILL_TMP=$(cd "$DRILL_TMP" && pwd -P)
# The drill deletes only its own temporary folders: a DRISHTI_DRILL_TMP that is not a drill folder (its name holds "drill") is refused,
# so a mistyped one can never empty a home or a repository
[[ "$(basename "$DRILL_TMP")" == *drill* ]] || { echo "drill: DRISHTI_DRILL_TMP=$DRILL_TMP is not a drill folder (its name must hold \"drill\")" >&2; exit 2; }
export TMPDIR="$DRILL_TMP"

# ---- pre-checks: stop before the lanes with the reason, never skip silently ------------------------------------------------------
# the caller's DRISHTI_* settings are not the drill's: remove every one tools/testenv.py does not keep (the harness variables), and name them
removed=$(python3 - <<'PYEOF'
import os, sys
sys.path.insert(0, "tools")
import testenv
print(" ".join(sorted(k for k in os.environ if k.startswith("DRISHTI_") and not testenv.is_harness(k)
                       and k not in ("DRISHTI_RISK_HOME", "DRISHTI_TOOLS_HOME"))))
PYEOF
)
for v in $removed; do unset "$v"; done
[[ -z "$removed" ]] || echo "drill: removed from the environment (the caller's product settings): $removed"
pre_fail() { echo "drill: pre-check failed: $*" >&2; exit 1; }
# the golden applications of the modules in their own repositories (GenUiGoldenAppTest): both folders named, from the clones beside this one
# unless set already; the test fails when either is missing (never skipped in a gate or a drill)
export DRISHTI_GOLDEN_REQUIRED=1
export DRISHTI_BANKING_MODULE="${DRISHTI_BANKING_MODULE:-$(cd .. && pwd -P)/drishti-banking/modules/banking}"
export DRISHTI_LARGE_EXPOSURES_MODULE="${DRISHTI_LARGE_EXPOSURES_MODULE:-$(cd .. && pwd -P)/drishti-modules/modules/large_exposures_py}"
for v in DRISHTI_BANKING_MODULE DRISHTI_LARGE_EXPOSURES_MODULE; do
  [[ -d "${!v}/examples/apps" ]] || pre_fail "$v: no golden applications at ${!v}/examples/apps (clone the module's repository beside this one, or name its folder)"
done
# disk guard (owner 2026-12-15, the last drill filled the disk): no drill STARTS under DRILL_START_MIN_FREE_GB (default 100) free and a running one stops itself (TERM to this
# script, which stops its own parts) under DRILL_STOP_FREE_GB (default 40); the free space is logged at start and end. DRILL_DISK_PATH names the disk (default: the scratch folder).
disk_free_gb() { df -BG --output=avail "${DRILL_DISK_PATH:-${DRILL_BENCH_ROOT:-$PWD}}" 2>/dev/null | tail -1 | tr -dc '0-9'; }
if (( ! PLAN_ONLY && ! DRY )); then
  _free=$(disk_free_gb); _free=${_free:-0}
  (( _free >= ${DRILL_START_MIN_FREE_GB:-100} )) || pre_fail "only ${_free} GB free, under ${DRILL_START_MIN_FREE_GB:-100} GB (the drill refuses to start: clean the scratch folder, drill/clean.py)"
  echo "drill: disk: ${_free} GB free at start"
fi
# Maven reads its repository from -Dmaven.repo.local, never Maven's default repository
m2=$(grep -o -e '-Dmaven\.repo\.local=[^ ]*' <<< "${MAVEN_OPTS:-} ${DRILL_MVN_ARGS:-}" | head -1 | cut -d= -f2-)
[[ -n "$m2" ]] || pre_fail "no -Dmaven.repo.local in MAVEN_OPTS or DRILL_MVN_ARGS (set DRISHTI_LOCAL_MAVEN_REPO in tools/drill-i9b.env); Maven would use its default repository"
# a repository that holds this revision's own artefacts is read before the reactor's (and the SDK build test puts it ahead of the SDK's own)
rev=$(sed -n 's/^-Drevision=//p' .mvn/maven.config | head -1)
if [[ -n "$rev" ]]; then
  held=$( { compgen -G "$m2/com/ash/drishtiplatform/framework/*/$rev" || true; } | head -3 | tr '\n' ' ')   # (ls -d would list "." under nullglob)
  [[ -z "$held" ]] || pre_fail "the Maven repository $m2 holds this revision ($rev): $held; delete those folders (the com/ash/drishtiplatform/framework/*/$rev ones) and run again"
fi
if [[ "$MODE" != docs ]]; then
  lw=$("$PY" tools/lake/lakewheel.py 2>&1 || true)
  grep -q '(ok)' <<< "$lw" || pre_fail "the pinned Lake wheel is not in lib/wheels (python tools/lake/lakewheel.py did not print (ok)): $(tail -3 <<< "$lw" | tr '\n' ' ')"
fi
"$PY" -c "import fastapi, playwright, pytest, xdist" 2>/dev/null || pre_fail "$PY lacks fastapi, playwright, pytest or xdist (a browser lane would skip its files and pass): $PY -m pip install --no-index --no-deps lib/wheels/drishti_*.whl, then $PY -m pip install -r drishti-console/requirements-test.txt"
compgen -G "${PLAYWRIGHT_BROWSERS_PATH:-$HOME/.cache/ms-playwright}/chromium*" >/dev/null || pre_fail "no Chromium under PLAYWRIGHT_BROWSERS_PATH (${PLAYWRIGHT_BROWSERS_PATH:-$HOME/.cache/ms-playwright}): playwright install chromium"
if [[ "$MODE" != docs && "${DRILL_MVN_ARGS:-}" == *drishti.risk.home* ]]; then
  rec=$(grep -o -e '-Ddrishti\.risk\.recorded=[^ ]*' <<< "$DRILL_MVN_ARGS" | head -1 | cut -d= -f2-)
  [[ -f "$rec" ]] || pre_fail "the CCR recorder file of the side by side is missing: '${rec:-not named in DRILL_MVN_ARGS}' (-Ddrishti.risk.recorded)"
fi
# a java left by an earlier run, an IDE or a test server keeps memory and the fixed scratch ports: listed, never killed
orphans=""
for d in /proc/[0-9]*; do
  [[ "$(cat "$d/comm" 2>/dev/null)" == java ]] || continue
  cwd=$(readlink "$d/cwd" 2>/dev/null || true)
  for under in "$(pwd -P)" "${DRISHTI_DRILL_COPY_DIR:-$(cd .. && pwd -P)/$(basename "$(pwd -P)")-drill-copies}" "$DRILL_TMP"; do
    [[ "$cwd" == "$under" || "$cwd" == "$under"/* ]] && { orphans+="  pid ${d#/proc/} in $cwd"$'\n'; break; }
  done
done
[[ -z "$orphans" ]] || { echo "drill: pre-check failed: java processes are running from the checkout, the copies or the drill's temp folder (stop them yourself, by PID):" >&2; printf '%s' "$orphans" >&2; exit 1; }
if [[ "$MODE" != docs ]] && (( ! PLAN_ONLY )); then
  # the pre-flight (tools/drillkit/drill_preflight.py): refuses while a foreign JVM, a heavy.sh job or the desktop indexer is on the machine
  # (--mask-indexer / DRILL_MASK_INDEXER=1 masks the indexer for the run; the exit unmasks what this run masked), then cleans data/tmp/<part>-*,
  # this tree's drishti-test-tmp-* and renamed vendored leftovers. A dry run prints, removes nothing.
  export DRILL_INDEXER_MARK="$LOGS/indexer-masked"
  "$PY" tools/drillkit/drill_preflight.py run --drill-pid $$ $( (( MASK_INDEXER )) && echo --mask-indexer ) $( (( DRY )) && echo --dry ) || exit 1
fi
if [[ "$MODE" != docs ]]; then
  # one drill at a time on the fixed cluster ports 18783-18785 (the lock lives as long as this drill), then nobody else may hold them
  : "${DRILL_PORT_LOCK:?DRILL_PORT_LOCK is not set: name the lock file the drills share (an absolute path outside every checkout)}"
  mkdir -p "$(dirname "$DRILL_PORT_LOCK")"; exec 9>"$DRILL_PORT_LOCK"
  flock -w "${DRILL_PORT_LOCK_WAIT:-0}" 9 || pre_fail "another drill holds $DRILL_PORT_LOCK (the fixed cluster ports 18783-18785): wait for it, or set DRILL_PORT_LOCK_WAIT=<seconds> to queue"
  "$PY" tools/drillkit/drill_readiness.py check --stage pre || exit 1   # pyarrow, BOMs offline, disk, DRISHTI_LOCAL_MAVEN_REPO, ports: each failure says its fix
fi
DURATIONS="$LOGS/durations.json"; KNOWN=tools/drill-known.txt; PLAN=tools/drillkit/drill_plan.py
T0=$SECONDS; STAGES=()
# The journal (tools/drillkit/drill_journal.py): one line per finished test of the stage-two lanes, so a killed drill resumes (--resume).
# Lines of other commits are dropped; the resume lists of the last run and its counts are this run's own.
JOURNAL_PY=tools/drillkit/drill_journal.py
export DRILL_COMMIT; DRILL_COMMIT=$(git rev-parse HEAD)
# DRILL_JOURNAL set by the caller keeps the journal outside the data folder (the release proof's framework leg: one journal per release and inputs)
export DRILL_JOURNAL="${DRILL_JOURNAL:-$LOGS/journal.jsonl}" DRILL_RESUMED="$LOGS/journal-resumed.jsonl"
rm -f "$LOGS"/resume-*.jsonl "$DRILL_RESUMED"
(( RESUME )) && python3 "$JOURNAL_PY" rebase   # a resume at a new commit: every test of what the changed main sources reach runs again
python3 "$JOURNAL_PY" prune
python3 "$JOURNAL_PY" status $( (( RESUME )) && echo --resume )   # says plainly whether this is a resume or effectively a full run
resume_java() {   # lane, then the Maven arguments the lane uses: the -Dtest list less its finished classes (sets JAVA_RESUME_ARGS)
  JAVA_RESUME_ARGS=()
  (( RESUME )) || return 0
  local lane=$1 list=${2:-} f="$LOGS/resume-$1.txt" n
  if [[ -n $list ]]; then
    local left; left=$(python3 "$JOURNAL_PY" java-done --root "$REPO" --lane "$lane" --list "$list")
    # grep -c prints 0 but exits 1 on an empty list: under run_part's set -e that ended a part whose classes had all passed with rc 1
    n=$(( $(tr ',' '\n' <<< "$list" | grep -c . || true) - $(tr ',' '\n' <<< "$left" | grep -c . || true) ))
    JAVA_LIST_LEFT=$left
  else
    python3 "$JOURNAL_PY" java-done --root "$REPO" --lane "$lane" --out "$f" 2> "$LOGS/resume-$lane.n"; n=$(cat "$LOGS/resume-$lane.n"); rm -f "$LOGS/resume-$lane.n"
    (( n )) && JAVA_RESUME_ARGS=(-Dsurefire.excludesFile="$f")
  fi
  echo "drill: resume $lane: $n finished classes not run again"
  (( n )) && python3 "$JOURNAL_PY" resumed --lane "$lane" --count "$n" || true
}
over_budget() {   # every part over its wall budget (drill_parts.py), and the drill so far, named; a report, never a failure
  local p secs b
  for p in $(cat "$PARTS_DIR/selected.txt" 2>/dev/null); do
    secs=$(cat "$LOGS/part-$p.secs" 2>/dev/null || echo 0); b=$(python3 "$PARTS_PY" field "$p" budget)
    (( secs > b )) && echo "drill: part $p over budget: ${secs}s > ${b}s" >&2
  done
  b=$(python3 "$PLAN" budgets --lanes total | head -1 | cut -d" " -f2)
  (( SECONDS - T0 > b )) && echo "drill: the drill over budget: $(( SECONDS - T0 ))s > ${b}s" >&2
  return 0
}
stage_done() { STAGES+=("$(printf '%-44s %5ss' "$1" "$(( SECONDS - $2 ))")"); echo "drill: ${STAGES[-1]}"; }

# Workers of the light drill's console and tools runs (the parts carry their own: tools/drillkit/drill_parts.py, DRILL_PART_<NAME>_WORKERS)
cpus=$(nproc 2>/dev/null || echo 4)
mem_gb=$(awk '/^MemTotal:/ { print int($2 / 1048576) }' /proc/meminfo 2>/dev/null || echo 16)
read -r _sized_browser sized_other sized_tools < <(python3 tools/drillkit/drill_plan.py sized --threads "$cpus")
other_workers=${DRILL_OTHER_WORKERS:-$sized_other}
tools_workers=${DRILL_TOOLS_WORKERS:-$sized_tools}
while (( other_workers + 20 > mem_gb && other_workers > 2 )); do other_workers=$(( other_workers - 1 )); done
export DRISHTI_LAKE_CACHE="${DRISHTI_LAKE_CACHE:-$(pwd -P)/$DATA/tmp/lake-cache}"   # the demo lakes, built once per hash (tools/drillkit/lake_cache.py)
# the Java resolver's answers the tools cache (tools/resolved.py): every tool, test and lane the drill starts keeps them in the drill's
# own folder, never in data/tmp/resolved, which the drill checks is left unchanged (data_unchanged)
export DRISHTI_RESOLVED_CACHE="${DRISHTI_RESOLVED_CACHE:-$DRILL_TMP/resolved}"
LANE_LIMIT=${DRILL_LANE_LIMIT:-10800}   # a console lane that runs three hours has hung: it fails the drill instead of blocking it
echo "drill: $cpus CPUs, ${mem_gb} GB"
# ---- jobs --------------------------------------------------------------------------------------------------------------------
# Each job runs in the background with its own log; watch_jobs waits for a set of them and, at the first failure (unless
# --keep-going), stops the others with everything they started (test servers, browsers, Maven forks) and fails the drill.
# The job runs in a subshell of its own with errexit on and its status read afterwards, never as `job || ...`: bash ignores
# errexit inside anything run on the left of || or &&, so there every command but the last could fail unseen.
declare -A PID RC
start_job() {
  local name=$1 began=$SECONDS; shift
  ( set +e; ( set -e; "$@" ); rc=$?; echo $(( SECONDS - began )) > "$LOGS/$name.secs"; exit $rc ) > "$LOGS/$name.log" 2>&1 < /dev/null &
  PID[$name]=$!
}
niced() { renice -n "$1" -p $BASHPID >/dev/null; shift; "$@"; }   # a job at lower priority, with all it starts
kill_tree() {   # signal, pid: the process and every descendant, the children first
  local c
  for c in $(pgrep -P "$2" 2>/dev/null || true); do kill_tree "$1" "$c"; done
  kill "-$1" "$2" 2>/dev/null || true
}
stop_jobs() {
  local n live=0
  for n in "${!PID[@]}"; do [[ -n "${RC[$n]:-}" ]] || live=1; done
  (( live )) || return 0
  for n in "${!PID[@]}"; do [[ -n "${RC[$n]:-}" ]] || { echo "drill: stopping $n" >&2; kill_tree TERM "${PID[$n]}"; }; done
  sleep 5
  for n in "${!PID[@]}"; do [[ -n "${RC[$n]:-}" ]] || kill_tree KILL "${PID[$n]}"; done
  for n in "${!PID[@]}"; do [[ -n "${RC[$n]:-}" ]] || { wait "${PID[$n]}" 2>/dev/null || true; RC[$n]=stopped; }; done
}
job_report() {
  local name=$1 rc=$2
  echo "drill: $name took $(cat "$LOGS/$name.secs" 2>/dev/null || echo '?')s ($([[ $rc == 0 ]] && echo passed || echo FAILED))"
  if [[ $rc != 0 ]]; then echo "drill: $name FAILED (exit $rc); last lines of $LOGS/$name.log:" >&2; tail -n 60 "$LOGS/$name.log" >&2; fi
}
watch_jobs() {   # the jobs to wait for; returns 1 when any failed
  local failed=0 running n rc
  while :; do
    running=0
    for n in "$@"; do
      [[ -n "${RC[$n]:-}" ]] && continue
      if kill -0 "${PID[$n]}" 2>/dev/null; then running=1; continue; fi
      rc=0; wait "${PID[$n]}" || rc=$?; RC[$n]=$rc
      job_report "$n" "$rc"
      if (( rc != 0 )); then
        failed=1
        if (( ! KEEP_GOING )); then echo "drill: $n failed: stopping the other jobs (--keep-going runs them to the end)" >&2; stop_jobs; return 1; fi
      fi
    done
    (( running )) || break
    sleep 5
  done
  return $failed
}
after() {   # seconds at most, then files: returns once every file before the "," exists, or any file after it
  local limit=$1 began=$SECONDS f ok mode=all; shift
  local all=() any=()
  for f in "$@"; do if [[ "$f" == , ]]; then mode=any; elif [[ $mode == all ]]; then all+=("$f"); else any+=("$f"); fi; done
  while (( SECONDS - began < limit )); do
    ok=1; for f in "${all[@]}"; do [[ -e "$f" ]] || ok=0; done
    (( ok )) && return 0
    for f in "${any[@]}"; do [[ -e "$f" ]] && return 0; done
    sleep 10
  done
}

# ---- the gate ----------------------------------------------------------------------------------------------------------------
# The docs and help console tests the gate runs (no browser, no server); the lanes leave them out.
mapfile -t GATE_CONSOLE < <(python3 tools/drillkit/drill_parts.py gate-console)   # drill_parts.GATE_CONSOLE: the part G

wait_gate_jar() {   # returns once the gate's build has put its jar in lib/; fails when that build ended without one
  until [[ -e "$LOGS/gate-jar.ready" ]]; do
    [[ -e "$LOGS/gate-java.secs" ]] && { echo "drill: the gate's build ended without a server jar: the checks cannot run" >&2; return 1; }
    sleep 2
  done
}
all_of() {   # runs each argument (a command line) at once and waits for all; fails naming each that failed; each one's seconds printed
  local cmd pids=() cmds=() i bad=0
  for cmd in "$@"; do bash -c 't=$SECONDS; '"$cmd"'; r=$?; echo "drill: gate part ($(( SECONDS - t ))s): ${0}"; exit $r' "$cmd" & pids+=($!); cmds+=("$cmd"); done
  for i in "${!pids[@]}"; do wait "${pids[$i]}" || { echo "drill: FAILED: ${cmds[$i]}" >&2; bad=1; }; done
  return $bad
}
gate_static() {   # most of these run the server jar (resolve --json): they wait for the one the gate builds
  [[ "$MODE" == docs ]] || wait_gate_jar || return 1
  # the command lines come from tools/drillkit/gate_static.py, the same list `drishti.py gate static` runs in a lane
  local checks=(); mapfile -t checks < <(python3 tools/drillkit/gate_static.py commands) && (( ${#checks[@]} )) || { echo "drill: gate_static.py listed no checks" >&2; return 1; }
  all_of "${checks[@]}"
}

# The quick file checks (TEST_HARNESS.md, "Quick file checks"): every test marked static reads files and starts no server, console or
# browser, so it runs here and fails in the gate's first minutes, not hours later in a lane (the console lanes run -m "not static",
# the tools' lanes leave the static tools files out). The console's in one pytest session, each tools file in a process of its own.
gate_checks() {
  local console=() tools=() f out rc=0
  mapfile -t console < <(python3 "$PLAN" static --kind console)
  mapfile -t tools < <(python3 "$PLAN" static --kind tools)
  (( ${#console[@]} > 10 && ${#tools[@]} > 3 )) || { echo "drill: only ${#console[@]} console and ${#tools[@]} tools files of quick checks found" >&2; return 1; }
  # some checks run the server jar (resolve --json): they wait for THIS checkout's jar, never use a stale one left in lib/ by an earlier release
  [[ "$MODE" == docs ]] || wait_gate_jar || return 1
  # the console's checks and every tools file at once (each tools file still a process of its own: a tool's module must not shadow another's)
  local pids=() names=() i
  console_files checks 4 2 -m static "${console[@]}" & pids+=($!); names+=(console)
  for f in "${tools[@]}"; do
    out="$LOGS/checks-$(basename "$f" .py).txt"
    timeout --kill-after=30 600 "$PY" -m pytest -q -rfEs -p no:cacheprovider -m static "$f" > "$out" 2>&1 & pids+=($!); names+=("$f")
  done
  for i in "${!pids[@]}"; do
    wait "${pids[$i]}" && continue
    # a tools file whose every failed test is in the release's known-checks file (DRILL_KNOWN_CHECKS, with the figures it accepted) is accepted,
    # each test named KNOWN (tools/drillkit/known_checks.py); the console's checks never are
    if [[ ${names[$i]} != console && -n "${DRILL_KNOWN_CHECKS:-}" ]] \
       && python3 tools/drillkit/known_checks.py "$LOGS/checks-$(basename "${names[$i]}" .py).txt" "${names[$i]}" "$DRILL_KNOWN_CHECKS"; then
      echo "drill: KNOWN RED ACCEPTED, NOT GREEN: ${names[$i]} (the release's known-checks file $DRILL_KNOWN_CHECKS)" >&2; continue
    fi
    rc=1
    if [[ ${names[$i]} == console ]]; then echo "drill: FAILED: the console's quick checks ($LOGS/console-checks.txt)" >&2
    else out="$LOGS/checks-$(basename "${names[$i]}" .py).txt"; echo "drill: FAILED: ${names[$i]} (output in $out)" >&2; tail -n 30 "$out" >&2; fi
  done
  return $rc
}

# the console tests of the gate, and in the light drill the docs ones; a test that fails runs once more (tools/drillkit/drill_plan.py)
console_files() {   # name, workers, failed files re-run at a time, then the files: the gate's and the light drill's console runs (by file)
  local name=$1 workers=$2 reruns=$3; shift 3
  local out="$LOGS/console-$name.txt" rc=0 dist=loadfile serial=() verbose=() parallel=() LANE_MAX_GB="" LANE_MONITOR=""
  console_run "$@" || rc=$?
  return $rc
}
console_run() {   # console_files' run, its serial group and its re-runs (name, workers, reruns, dist, verbose, parallel, serial, out: the caller's)
  local rc=0
  # each file's peak memory against its ceiling (tools/drillkit/drill_memory.py): the other lane enforced; the browser lane recorded only,
  # its Chromium per worker not yet measured against the 2 GB default (memory-console-browser.jsonl is that measurement)
  local MEMORY_ENFORCE=1; [[ $name == browser || ${PART_BROWSER:-0} == 1 ]] && MEMORY_ENFORCE=0
  DRISHTI_SNAPSHOT_REPORT="$LOGS/snapshots.jsonl" DRISHTI_SNAPSHOT_DIFFS="$LOGS/snapshot-diffs" DRISHTI_PAGELOAD_LOG="$LOGS/pageloads.jsonl" DRISHTI_SWEEP_OUT="$LOGS/sweep" DRILL_MIN_FREE_GB="${DRILL_MIN_FREE_GB:-6}" DRILL_LANE_MAX_GB="$LANE_MAX_GB" DRILL_LANE_MONITOR="$LANE_MONITOR" DRILL_TIMINGS_OUT="$LOGS/timings-$name.json" DRILL_MEMORY_OUT="$LOGS/memory-console-$name.jsonl" DRILL_MEMORY_ENFORCE="$MEMORY_ENFORCE" PYTHONPATH="$PWD/tools/drillkit${PYTHONPATH:+:$PYTHONPATH}" \
    timeout --kill-after=60 "$LANE_LIMIT" "$PY" -m pytest -q "${verbose[@]}" -rfEs -p drill_timings -p drill_memory -n "$workers" --dist "$dist" --no-loadscope-reorder "$@" \
      "${parallel[@]}" > "$out" 2>&1 || rc=$?
  if (( ${#serial[@]} )) && (( rc == 0 || rc == 1 )); then   # the serial group: one test at a time, on the lane's server (5: none in these files)
    local src=0
    DRISHTI_SNAPSHOT_REPORT="$LOGS/snapshots.jsonl" DRISHTI_SNAPSHOT_DIFFS="$LOGS/snapshot-diffs" DRISHTI_PAGELOAD_LOG="$LOGS/pageloads.jsonl" DRISHTI_SWEEP_OUT="$LOGS/sweep" DRILL_MIN_FREE_GB="${DRILL_MIN_FREE_GB:-6}" DRILL_TIMINGS_OUT="$LOGS/timings-$name-serial.json" DRILL_MEMORY_OUT="$LOGS/memory-console-$name.jsonl" DRILL_MEMORY_ENFORCE="$MEMORY_ENFORCE" PYTHONPATH="$PWD/tools/drillkit${PYTHONPATH:+:$PYTHONPATH}" \
      timeout --kill-after=60 "$LANE_LIMIT" "$PY" -m pytest -q "${verbose[@]}" -rfEs -p drill_timings -p drill_memory -n 0 "$@" "${serial[@]}" >> "$out" 2>&1 || src=$?
    (( src == 5 )) && src=0
    (( src > rc )) && rc=$src
  fi
  tail -n 5 "$out"
  (( rc == 5 && RESUME )) && { echo "drill: console $name: nothing left to run at this commit"; rc=0; }   # exit 5: everything passed before
  (( rc == 0 )) && return 0
  if (( rc != 1 )); then echo "drill: console $name stopped with exit $rc (124: the time limit; 2: interrupted; 3: internal error; 4: usage)" >&2; return 1; fi
  # the re-run's snapshot differences are kept beside the first run's (rerun/), never in a temporary folder the clean-up empties
  DRISHTI_SNAPSHOT_REPORT="$LOGS/snapshots.jsonl" DRISHTI_SNAPSHOT_DIFFS="$LOGS/snapshot-diffs/rerun" DRISHTI_PAGELOAD_LOG="$LOGS/pageloads.jsonl" \
  python3 "$PLAN" rerun --label "console $name" --report "$out" --durations "$DURATIONS" --known "$KNOWN" --logs "$LOGS" \
    --python "$PY" --parallel "$reruns"
}

gate_docs() {   # the gate's console tests: they run the server jar (resolve --json), so they wait for the one the gate builds
  [[ "$MODE" == docs ]] || wait_gate_jar || return 1
  console_files gate 4 2 "${GATE_CONSOLE[@]}"
}

# One Java 25 build of the working tree: compiles every module once (Error Prone, Javadoc with doclint, Spotless, the enforcer's
# bytecode rule), packages the jars the console and the tool tests start, and runs only the rule tests. Maven threads build the
# modules side by side; nothing is installed into Maven's default repository.
gate_java() {
  set -e
  local rules; rules=$(cd testing/drishti-it/src/test/java && find . -name '*Test.java' -printf '%f\n' | sed 's/\.java$//' | sort | paste -sd, -)
  JAVA_HOME="$DRILL_JAVA_HOME" ./mvnw -q -o clean package spotless:check -P api-docs -T "${DRILL_GATE_THREADS:-1C}" \
    -Dtest="$rules,TokenScopeGuardTest,ArrowAnswersTest,TestPathsGuardTest,LakePathsGuardTest,LaunchRootsTest" -Dsurefire.failIfNoSpecifiedTests=false ${DRILL_MVN_ARGS:-}
  compgen -G 'kernel/drishti-server/target/drishti-server-*-exec.jar' >/dev/null || { echo "drill: the gate's build made no server jar" >&2; return 1; }
  # the build itself installed the exec jar into lib/ (it replaces any other server jar there; lib/ext is the site's) and every module's
  # package with first-party.yaml into modules/, stamped for that very jar (packaging/drishti-app and packaging/dist, no Python)
  compgen -G 'lib/drishti-server-*-exec.jar' >/dev/null || { echo "drill: the gate's build installed no server jar into lib/" >&2; return 1; }
  [[ -f modules/first-party.yaml ]] && compgen -G 'modules/*.dmod' >/dev/null || { echo "drill: the gate's build left the modules unbuilt: no packages in modules/" >&2; return 1; }
  : > "$LOGS/gate-jar.ready"   # the gate's checks that run the jar wait for this
  # a filter that matched nothing would pass in silence: every rule test must have its report
  local c missing=()
  for c in ${rules//,/ } TokenScopeGuardTest ArrowAnswersTest; do
    compgen -G "*/*/target/surefire-reports/TEST-*.$c.xml" >/dev/null || missing+=("$c")   # the modules sit in subject folders
  done
  (( ${#missing[@]} == 0 )) || { echo "drill: the gate's build ran no tests of: ${missing[*]}" >&2; return 1; }
}

# ---- stage two ---------------------------------------------------------------------------------------------------------------
# The tools' tests: EVERY test file under tools/ (tools/**/test_*.py, and the tests/ folders as folders), found, not listed: a test
# file nobody named never ran. Each lane is ONE pytest session under pytest-xdist (--dist loadfile: a file's tests stay together on one
# worker, the files longest first from the recorded durations), all in one uv environment (deltalake, pyarrow, PyYAML, pytest, pytest-xdist,
# moto for the S3 simulators, polars and numpy for tools/loaders/mrloader); a failed test fails its lane at the end, so one drill shows
# every failure. Every test writes to its own tmp_path, so files run side by side (a test that wrote to a shared folder was fixed, never
# serialised). Two lanes run side by side, each about ten minutes: tools-a the tools' own command tests and the test data check, tools-b the
# tools' folders (lake, generators, public data, benchmarks) with three long command tests (schema to pack, the sample pages, the generators).
# The gate built the exec jar: the tests that start the Java loader run.
tool_test_files() {   # lane (a or b): its test files and folders
  local f all=()
  # .venv here is an IGNORE pattern only: a user's own virtual environment inside the tree is never scanned
  mapfile -t all < <(find tools \( -name .venv -o -name cache -o -name node_modules \) -prune -o -name 'test_*.py' -print | grep -v '/tests/' | sort)
  mapfile -t -O "${#all[@]}" all < <(compgen -G 'modules/*/tools/test_*.py' | sort)   # a module's own command-line tools (modules/banking/tools): lane a
  local gate; gate=" $(python3 "$PLAN" static --kind tools | tr '\n' ' ') "   # the quick file checks: the gate ran them
  for f in "${all[@]}"; do
    [[ $gate == *" $f "* ]] && continue
    case "$f" in
      tools/test_schemapack.py|tools/test_sample_docs.py|tools/test_generators_write_jsonl.py) [[ $1 == b ]] && echo "$f" ;;   # balancing the lanes
      tools/test_*.py|modules/*/tools/test_*.py) [[ $1 == a ]] && echo "$f" ;;   # N-tools is tools-a (drill_parts)
      *) [[ $1 == b ]] && echo "$f" ;;
    esac
  done
  # .venv below: an IGNORE pattern only (a user's own virtual environment is never scanned)
  if [[ $1 == b ]]; then find tools \( -name .venv -o -name cache \) -prune -o -type d -name tests -print | sort; fi
}
run_tool_tests() {   # files and folders: one pytest-xdist session, the files longest first; returns 1 when any failed
  command -v uv >/dev/null || { echo "drill: the tools' tests need uv (it provides deltalake, pyarrow, PyYAML, pytest and moto)" >&2; return 1; }
  export DRILL_LANE="$TOOLS_LANE"; [[ -f "$LOGS/resume-$TOOLS_LANE.jsonl" ]] && export DRILL_RESUME_FILE="$LOGS/resume-$TOOLS_LANE.jsonl"
  export PYTHONPATH="$PWD/tools/drillkit${PYTHONPATH:+:$PYTHONPATH}"
  local ordered=() rc=0
  mapfile -t ordered < <(python3 "$PLAN" order --durations "$DURATIONS" "$@")
  # each test file's peak resident memory (process + children) against its ceiling, 2 GB unless tools/drillkit/memory-ceilings.txt
  # names a smaller or a reasoned one (tools/drillkit/drill_memory.py; owner 2026-12-01)
  # the lane's bound: 1800 s (about 600 s measured at four workers beside the other lanes; one file alone took 592 s run one by one)
  DRILL_TIMINGS_OUT="$LOGS/timings-$TOOLS_LANE.json" DRILL_MEMORY_OUT="$LOGS/memory-$TOOLS_LANE.jsonl" timeout --kill-after=60 "${DRILL_TOOLS_LIMIT:-1800}" \
    uv run -q --with deltalake --with pyarrow --with pyyaml --with pytest --with pytest-xdist --with polars==2.1.0 --with numpy --with "moto[server]==5.2.3" \
    python -m pytest -q -rfEs -p no:cacheprovider -p drill_timings -p drill_memory -n "$tools_workers" --dist loadfile --no-loadscope-reorder "${ordered[@]}" \
    2>&1 | grep -v '^{"at"' || rc=${PIPESTATUS[0]}
  (( rc == 5 )) && [[ -n "${DRILL_RESUME_FILE:-}" ]] && { echo "drill: $TOOLS_LANE: nothing left to run at this commit"; rc=0; }   # it passed before
  (( rc == 124 || rc == 137 )) && echo "drill: the tools' tests hit the lane's ${DRILL_TOOLS_LIMIT:-1800} s bound (exit $rc): the tests not named passed above did not finish" >&2
  # the seconds per file, longest first (the old per-file lines): the next drill orders the files by them (durations.json)
  python3 -c 'import json,sys; d=json.load(open(sys.argv[1]))["files"]; [print(f"drill: tools {f}: {v:.0f}s") for f, v in sorted(d.items(), key=lambda x: -x[1])[:15]]' \
    "$LOGS/timings-$TOOLS_LANE.json" 2>/dev/null || true
  (( rc == 0 ))
}
tools_lane_a() {
  set -e; TOOLS_LANE=tools-a
  local files=()
  mapfile -t files < <(tool_test_files a)
  (( ${#files[@]} > 40 )) || { echo "drill: only ${#files[@]} tools test files found for lane a" >&2; return 1; }
  local rc=0
  run_tool_tests "${files[@]}" || rc=1
  # the API references (Help -> Developer): the gate checked the Python side; in the full drill every public Java type and member of
  # the Javadoc the gate's build made (-P api-docs, doclint on) has a comment
  if [[ "$MODE" != docs ]]; then python3 tools/api_docs.py check-java || rc=1; fi
  return $rc
}
tools_lane_b() {
  set -e; TOOLS_LANE=tools-b
  local files=()
  mapfile -t files < <(tool_test_files b)
  (( ${#files[@]} > 30 )) || { echo "drill: only ${#files[@]} tools test files found for lane b" >&2; return 1; }
  local rc=0
  run_tool_tests "${files[@]}" || rc=1
  # outside tools/: the AWS connectors' tool scripts (botocore's Stubber and an in-memory S3, no AWS account)
  run_tool_extra deploy/aws/s3-tables deploy/aws/delta-s3 || rc=1
  return $rc
}
run_tool_extra() {   # folders outside tools/ with an environment of their own (drill_parts.TOOLS_EXTRA): the AWS tool scripts
  local ex=0   # a resumed run whose tests all passed before exits 5
  timeout --kill-after=30 600 uv run -q --with pytest --with boto3 --with pyarrow --with deltalake python -m pytest -q -rs -p no:cacheprovider -p drill_timings "$@" || ex=$?
  (( ex == 5 )) && [[ -n "${DRILL_RESUME_FILE:-}" ]] && { echo "drill: ${DRILL_LANE:-tools}: nothing left to run at this commit"; ex=0; }
  (( ex == 0 ))
}

# A Java verify in a copy of the committed tree: its own target/ directories, so it can neither clean nor replace the jar the
# console tests run from the working tree, and its own Drishti*net test ports (each JVM asks the OS for three). The copy lives outside the repository (beside it;
# DRISHTI_DRILL_COPY_DIR names another folder): inside it, tests that tell a moved table from its original place would see the
# copy's paths start with the original's. A failed test runs once more (surefire's rerunFailingTestsCount: the console lanes
# share the machine); one that passes the second time is listed as a flake here and in flakes.log, not hidden.
REPO=$(pwd -P)
COPY_BASE="${DRISHTI_DRILL_COPY_DIR:-$(cd .. && pwd -P)/$(basename "$REPO")-drill-copies}"
# the only folder outside the repository the drill writes; it removes only its own copies there (named <lane>.<its pid>.*) and the
# folder itself when empty, and refuses a DRISHTI_DRILL_COPY_DIR whose name does not hold "drill-copies"
[[ "$(basename "$COPY_BASE")" == *drill-copies* ]] || { echo "drill: DRISHTI_DRILL_COPY_DIR=$COPY_BASE is not a copies folder (its name must hold \"drill-copies\")" >&2; exit 2; }
copy_verify() {   # name, JDK, whether the copy's data/ and config/ are checked; then Maven arguments
  set -e
  local name=$1 jdk=$2 check=$3; shift 3
  mkdir -p "$COPY_BASE"
  local copy; copy=$(mktemp -d "$COPY_BASE/$name.$$.XXXXXX")
  trap "rm -rf '$copy'; rmdir '$COPY_BASE' 2>/dev/null || true" EXIT
  trap "exit 143" TERM
  git archive HEAD | tar -x -C "$copy"
  # the tools read where everything is from the kernel jar (tools/resolved.py) and the copy's tests run them (the Python lake path of
  # PythonPathEqualityTest): the copy's lib/, the one place they look, gets the jar the gate built from this same commit
  wait_gate_jar || return 1
  mkdir -p "$copy/lib" && cp "$REPO"/lib/drishti-server-*-exec.jar "$copy/lib/"
  # the pinned Drishti Lake wheel beside it (git ignores lib/wheels): the Python lake tools and DeltaAfterMaintenanceTest need it there
  [[ -d "$REPO/lib/wheels" ]] && { mkdir -p "$copy/lib/wheels" && cp "$REPO"/lib/wheels/* "$copy/lib/wheels/" || return 1; }
  # Drishti Risk's engine JARs (git ignores lib/engines): the engine tests (*SideBySideTest, *RouteShapeTest, RefusalsClosedTest, ...) find them in the
  # copy's lib/engines. Without them each of those 18 classes would skip and the lane would be green having run none: DRILL_REQUIRE_ENGINES makes
  # them fail with the reason (testing/drishti-modules-it SideBySide.requireRiskJars).
  if compgen -G "$REPO/lib/engines/*.jar" >/dev/null; then
    mkdir -p "$copy/lib/engines" && cp "$REPO"/lib/engines/*.jar "$copy/lib/engines/" || return 1
  else
    echo "drill: $name: no engine JARs in $REPO/lib/engines: every engine test of testing/drishti-modules-it will FAIL (build them, python tools/drishti.py build all)" >&2
  fi
  export DRILL_REQUIRE_ENGINES=1
  # the modules beside the jar (the gate built them): the copy's tests that start a server over packages find them where the install does
  cp "$REPO"/modules/*.dmod "$REPO"/modules/first-party.yaml "$copy/modules/" || return 1
  if (( ${COPY_FROM_GATE:-0} )); then   # the gate's build (the parts: compiled once, at the gate): every reactor module's target/ but its run folders
    local m
    while read -r m; do
      [[ -d "$REPO/$m/target" ]] || continue
      # no lock files: a test's lock is run state, not build output (and one made while this copy reads changes the folder under tar)
      mkdir -p "$copy/$m/target" && tar -C "$REPO/$m/target" --exclude=./tmp --exclude=./surefire-reports --exclude=./test-data --exclude='*.lock' -cf - . | tar -C "$copy/$m/target" -xf - || return 1
    done < <(python3 "$REPO/$PARTS_PY" modules)
  fi
  cd "$copy"
  # the copy is not a repository: git must not find one above it (a worktree's copy sits under the main checkout's ignored .claude/,
  # where git would call every copied file ignored and the repository-wide scans would see none)
  export GIT_CEILING_DIRECTORIES="$COPY_BASE"
  # what the tests may not leave in data/ and config/ (as in the working tree, below): every file there before, by its content
  tree_files() { { find config data \( -path data/tmp/maven -o -path data/drill -o -path data/testdata -o -path data/stack \) -prune \
                     -o -type f -exec md5sum {} + 2>/dev/null || true; } | awk '{ h = $1; sub(/^[^ ]+  /, ""); print $0 "\t" h }' | sort; }
  local before; before=$(tree_files)
  local rc=0
  local goals=(${COPY_GOALS:-clean verify})
  if [[ -n "${COPY_THEN_WAIT:-}" ]]; then   # built now, tested once that file exists (the lane it must not run beside has finished)
    JAVA_HOME="$jdk" ./mvnw -q -o clean package -DskipTests ${DRILL_MVN_ARGS:-} || return $?
    after 7200 "$COPY_THEN_WAIT"; echo "drill: $name tests start at $(date +%T)"
    # only the tests, on the build above (no second package of every module after the wait), the modules side by side: this part is the
    # drill's tail once the browser lane has finished
    goals=(-T "${DRILL_DOCKER_THREADS:-6}" test-compile surefire:test@default-test)
  fi
  # each finished test class reaches the journal as Surefire writes its report (a watcher; the last scan after Maven ends)
  local wpid="" mlog="$LOGS/maven-$name.log"; : > "$mlog"   # Maven's output: a fork timeout is said only there once test failures are ignored
  python3 "$REPO/$JOURNAL_PY" java-watch --root "$copy" --lane "$name" & wpid=$!
  if (( ${COPY_FROM_GATE:-0} )); then   # each run of the part (MVN_RUNS, quoted words): only its tests, on the gate's classes (no recompile, and the kernel's build-info.properties is the gate's, not stamped again: the modules the gate packed are stamped for it, a new stamp would have the in-process server refuse them)
    local run
    for run in "${MVN_RUNS[@]}"; do
      eval "local -a words=($run)"
      JAVA_HOME="$jdk" ./mvnw -q -o test-compile "surefire:test@${COPY_EXEC:-default-test}" -Dmaven.compiler.useIncrementalCompilation=false \
        -Dspring-boot.build-info.skip=true --fail-at-end -Dmaven.test.failure.ignore=true -Dsurefire.rerunFailingTestsCount=1 "${words[@]}" "$@" ${DRILL_MVN_ARGS:-} >> "$mlog" 2>&1 || rc=$?
    done
  else
    JAVA_HOME="$jdk" ./mvnw -q -o "${goals[@]}" --fail-at-end -Dmaven.test.failure.ignore=true -Dsurefire.rerunFailingTestsCount=1 "$@" ${DRILL_MVN_ARGS:-} >> "$mlog" 2>&1 || rc=$?
  fi
  cat "$mlog"
  # the cases the route-shape tests excused (EXPECTED-RED: a skipped test) and the ones that pass now (NOW GREEN: a cause to remove): in the lane's
  # log, never only in a file the copy's removal deletes (testing/drishti-modules-it RouteShapes.report)
  local rep
  for rep in i9a-expected-red i9a-now-green; do
    [[ -s "testing/drishti-modules-it/target/$rep.txt" ]] && { echo "drill: $name: $rep: $(wc -l < "testing/drishti-modules-it/target/$rep.txt") cases"; sed 's/^/  /' "testing/drishti-modules-it/target/$rep.txt"; }
  done
  kill "$wpid" 2>/dev/null || true; wait "$wpid" 2>/dev/null || true
  python3 "$REPO/$JOURNAL_PY" java-scan --root "$copy" --lane "$name" >/dev/null || true
  # the verdict is the reports': the tests run with maven.test.failure.ignore (a red module never skips its dependants' tests), so Maven's exit
  # code stays 0 over red tests and only says the build itself broke
  local red
  if ! red=$(python3 "$REPO/$JOURNAL_PY" java-red --root "$copy" --maven-log "$mlog"); then
    echo "drill: $name: FAILED (the Surefire reports):"; sed 's/^/  /' <<< "$red"; (( rc )) || rc=1
  fi
  local flaky
  flaky=$(grep -l -E '<flaky(Failure|Error)' $(find . -path '*/target/surefire-reports/TEST-*.xml' 2>/dev/null) /dev/null 2>/dev/null \
          | sed -E 's|.*/TEST-(.*)\.xml|\1|' | sort -u || true)
  if [[ -n "$flaky" ]]; then
    echo "drill: $name: FLAKY (failed once, passed again):"; printf '  %s\n' $flaky
    { echo "$(date -Iseconds) $name $(git -C "$REPO" log --oneline -1)"; printf '%s\n' $flaky; } >> "$LOGS/flakes.log"
    # the first attempt's text (the report's <flakyFailure> with its stack) is kept: the copy and its reports are removed at the end
    mkdir -p "$LOGS/failures"
    for t in $flaky; do
      cp "$(find . -path "*/target/surefire-reports/TEST-$t.xml" | head -1)" "$LOGS/failures/$t-first-attempt.xml" 2>/dev/null || true
    done
  fi
  (( rc == 0 )) || return $rc
  if [[ "$check" == check ]]; then
    local added; added=$(comm -13 <(printf '%s\n' "$before") <(tree_files) | cut -f1 | grep -v '^$' || true)
    if [[ -n "$added" ]]; then
      echo "drill: FAILED: the $name tests wrote these files under data/ or config/ (a test writes to its own scratch folder):" >&2
      printf '  %s\n' $added >&2; return 1
    fi
  fi
}

# The Java parts (N-java-1 and N-java-2, E-java, P-java, O-java, T-java): each in a copy of the committed tree made from the gate's build, its Maven runs
# (drill_parts.py java-runs: the modules and the classes of the part, the gate's rule classes and the Testcontainers classes excluded) on
# test ports of its own, Docker hidden (the container tests are the containers part's), the timing tests only in T-java. A class that passed
# at this commit is not run again with --resume.
java_part() {
  local part=$1 forks exec=default-test skip=true runs=() line pl tests excl i=0 exf
  forks=$(python3 "$PARTS_PY" field "$part" workers)
  [[ $part == T-java ]] && { exec=timing-budget-tests; skip=false; }
  export DOCKER_HOST=unix:///nonexistent/drill-$part TESTCONTAINERS_RYUK_DISABLED=true
  mapfile -t runs < <(python3 "$PARTS_PY" java-runs "$part")
  local -a MVN_RUNS=() args
  for line in "${runs[@]}"; do
    IFS=$'\t' read -r pl tests excl <<< "$line"
    # the heap stays the drill's measured 2g in every part, also in a one-fork part (the pom's single-fork-heap profile gives 4g to a hand run of one fork)
    args=(-pl "$pl" -Ddrishti.timing.skip=$skip -Dsurefire.failIfNoSpecifiedTests=false -Ddrishti.test.heap="${DRILL_TEST_HEAP:-2g}")
    if [[ $pl == testing/drishti-modules-it ]]; then args+=(-am -Ddrishti.only-modules-it -Ddrishti.modules-it.forks="$forks")
    else args+=(-Ddrishti.test.forks="$forks"); fi
    exf="$LOGS/excludes-$part-$i.txt"; i=$(( i + 1 )); : > "$exf"
    [[ $excl == - ]] || tr ',' '\n' <<< "$excl" | sed 's|^|**/|; s|$|.java|' >> "$exf"
    if [[ $tests != - ]]; then
      JAVA_LIST_LEFT=$tests; resume_java "$part" "$tests"; tests=$JAVA_LIST_LEFT
      [[ -n $tests ]] || { echo "drill: $part: every class of $pl passed before"; continue; }
      args+=(-Dtest="$tests")
    else
      resume_java "$part"; (( ${#JAVA_RESUME_ARGS[@]} )) && cat "$LOGS/resume-$part.txt" >> "$exf"
    fi
    [[ -s $exf ]] && args+=(-Dsurefire.excludesFile="$exf")
    MVN_RUNS+=("$(printf '%q ' "${args[@]}")")
  done
  (( ${#MVN_RUNS[@]} )) || { echo "drill: $part: nothing left to run at this commit"; return 0; }
  COPY_FROM_GATE=1 COPY_EXEC=$exec copy_verify "$part" "$DRILL_JAVA_HOME" check
}
docker_test_classes() {   # every test class that uses Testcontainers, as Maven's -Dtest list
  grep -rl --include='*Test.java' -e 'org.testcontainers' "$REPO" --exclude-dir=.claude --exclude-dir=target 2>/dev/null \
    | sed -E 's#.*/##; s#\.java$##' | sort -u | paste -sd, -
}
java_docker() {   # every Testcontainers test: the copy is built at once, its tests start once the browser lane has finished
  local classes; classes=$(docker_test_classes)
  [[ -n "$classes" ]] || { echo "drill: java-docker: no container tests found" >&2; return 1; }
  local wait=/dev/null   # the containers part is admitted as a filler: nothing to wait for
  JAVA_LIST_LEFT=$classes; resume_java java-docker "$classes"; classes=$JAVA_LIST_LEFT
  [[ -n "$classes" ]] || { echo "drill: java-docker: nothing left to run at this commit (every class passed before)"; return 0; }
  COPY_THEN_WAIT="$wait" copy_verify java-docker "$DRILL_JAVA_HOME" none -Dtest="$classes" -Dsurefire.failIfNoSpecifiedTests=false
}
# The anywhere lane (TEST_HARNESS.md, "The release from another folder"): a release blocker. The gate's server jar and a git archive of HEAD
# unpacked as an install folder, started with tools/drishti.py start server from a different working folder over a small Java-loaded lake: VaR, explain,
# POS, TRD and FORMS answer, three starts in a row, every "resolved paths:" entry absolute and under the install or data folder, and a
# missing required root stops the start at once with its message. About 5 minutes (the lake: cached per hash of its sources).
ANYWHERE_TEST=drishti-console/tests/test_release_from_other_folder.py
release_anywhere() {
  local rc=0
  DRILL_LANE=O-anywhere DRILL_RESUME_FILE="$LOGS/resume-O-anywhere.jsonl" PYTHONPATH="$PWD/tools/drillkit${PYTHONPATH:+:$PYTHONPATH}" \
    timeout --kill-after=60 2400 "$PY" -m pytest -q -rfEs -p no:cacheprovider -p drill_timings "$ANYWHERE_TEST" || rc=$?
  (( rc == 5 )) && { (( RESUME )) || [[ -s "$LOGS/resume-O-anywhere.jsonl" ]]; } && { echo "drill: O-anywhere: nothing left to run at this commit"; rc=0; }   # exit 5 = every test passed earlier (a resume, or a part shed and started again: part_resume wrote the journal snapshot)
  return $rc   # three server starts of 100-140 s each beside the other lanes, the checks and a lake load
}

# The dropin lane (TEST_HARNESS.md, "The drop-in test"): plug-and-play proven every release against the server jar as built. The sample engine
# JAR (built from drishti-engine at the pin in tools/drillkit/dropin.json) is copied into an unpacked install's lib/engines with its engine file;
# lifecycle, health, stats, suspend and resume, a licence that does not grant its product (ENG-1014), an incompatible engine API (ENG-1002),
# removal (nothing left) and a pack and a connector dropped in the same way. Its result table ends the job log, data/drill/dropin.log. About 10 minutes (six server starts).
release_dropin() {
  DRISHTI_DRILL_TMP="$DRILL_TMP" timeout --kill-after=60 2400 "$PY" tools/drillkit/dropin.py run   # its scratch install in the drill's own temporary folder; its stdout is the job log, data/drill/dropin.log: the steps as they pass, then the result table
}

# The containers lane (TEST_HARNESS.md, "The container smoke test"): the images as shipped, built and booted on the host's network beside
# the browser lane (no network change for Chromium): health, the VaR golden through the API, four console pages. Every Testcontainers test
# too (java_docker) only when the diff since the last release needs it (the Dockerfiles, the JDK, native code, a module with container
# tests: tools/drillkit/container_smoke.py full-needed) or DRILL_CONTAINERS=full.
containers() {
  set -e
  command -v docker >/dev/null && docker info >/dev/null 2>&1 || { echo "drill: containers: Docker is not running" >&2; return 1; }
  local full=0 rc=0
  case "${DRILL_CONTAINERS:-auto}" in
    full) full=1 ;;
    smoke) ;;
    *) python3 tools/drillkit/container_smoke.py full-needed --base "${DRILL_CONTAINERS_BASE:-origin/main}" && full=1 || true ;;
  esac
  if (( full )); then java_docker & local jd=$!; fi
  "$PY" tools/drillkit/container_smoke.py run || rc=1
  if (( full )); then wait "$jd" || rc=1; else echo "drill: containers: the smoke test only (no Dockerfile, JDK, native or container-test module change since ${DRILL_CONTAINERS_BASE:-origin/main})"; fi
  return $rc
}
# ---- the parts (tools/drillkit/drill_parts.py; TEST_HARNESS.md, "Parts and admission") -----------------------------------------
# admission.sh's loop calls run_part, before_part and part_ended. Every part writes its own journal lines (DRILL_LANE = the part), its log
# (part-<part>.log), its timings and its failed files; a part shed by the monitor resumes from the journal when it is admitted again.
. tools/drillkit/admission.sh
PARTS_DIR="$LOGS/parts"
part_resume() {   # part: the journal's passed tests of this part at this commit, when resuming or when the part was shed before
  if (( RESUME )) || [[ -f "$PARTS_DIR/$1.shed" ]]; then
    local n; n=$(python3 "$JOURNAL_PY" snapshot --lane "$1" --out "$LOGS/resume-$1.jsonl"); echo "drill: resume $1: $n tests passed earlier at this commit"
  fi
}
console_part() {   # part: its files longest first, at its workers and marks, on the drill's servers; failed tests once more
  local part=$1 name=$1 workers reruns=${DRILL_BROWSER_RERUNS:-2} dist=loadgroup verbose=(-vv) serial=() parallel=() files=() rc=0
  local out="$LOGS/console-$1.txt" LANE_MAX_GB="" LANE_MONITOR="" PART_BROWSER=1
  python3 tools/drillkit/lake_cache.py check >/dev/null || { echo "drill: $part: the shared lake is missing at the part's start" >&2; return 1; }
  mapfile -t files < <(python3 "$PLAN" order --durations "$DURATIONS" --default 120 $(python3 "$PARTS_PY" members "$part"))
  if [[ -s "$LOGS/fix-$part.txt" ]]; then   # a fix drill: the files that failed and those the fix reaches, in the part's order
    local keep=" $(tr '\n' ' ' < "$LOGS/fix-$part.txt") " f sub=()
    for f in "${files[@]}"; do [[ $keep == *" $f "* ]] && sub+=("$f"); done
    echo "drill: $part: ${#sub[@]} of ${#files[@]} files (a fix drill)"; files=("${sub[@]}")
  fi
  (( ${#files[@]} )) || { echo "drill: $part: no files"; return 0; }
  workers=$(python3 "$PARTS_PY" field "$part" workers)
  [[ $part == X-console ]] && workers=0                                         # one at a time on S1
  [[ $(python3 "$PARTS_PY" field "$part" lane) == other ]] && { dist=loadfile; verbose=(); PART_BROWSER=0; reruns=2; }
  parallel=(-m "$(python3 "$PARTS_PY" marks "$part")")
  part_resume "$part"
  export DRILL_LANE="$part" DRILL_ABORT_FILE="$PARTS_DIR/$part.abort" DRILL_SETUP_ERRORS_MAX="${DRILL_SETUP_ERRORS_MAX:-3}"
  [[ -f "$LOGS/resume-$part.jsonl" ]] && export DRILL_RESUME_FILE="$LOGS/resume-$part.jsonl"
  console_run "${files[@]}" || rc=$?
  if (( rc != 0 )); then grep -oE '^(FAILED|ERROR) [^ :]+\.py' "$out" 2>/dev/null | awk '{print $2}' | sort -u > "$LOGS/failed-$part.txt" || true; fi
  if (( PART_BROWSER )); then
    python3 "$PLAN" budget --timings "$LOGS/timings-$part.json" --exceptions tools/drill-budgets.txt --out "$LOGS/budget-$part.txt" || true
  fi
  return $rc
}
tools_part() {   # part: its tools files and folders in one pytest-xdist session; the folders outside tools/ in theirs; N-tools also the checks
  local part=$1 units=() files=() extras=() u rc=0
  mapfile -t units < <(python3 "$PARTS_PY" members "$part")
  for u in "${units[@]}"; do if [[ $u == tools/* ]]; then files+=("$u"); else extras+=("$u"); fi; done
  TOOLS_LANE=$part; tools_workers=$(python3 "$PARTS_PY" field "$part" workers)
  part_resume "$part"
  export DRILL_ABORT_FILE="$PARTS_DIR/$part.abort" DRILL_SETUP_ERRORS_MAX="${DRILL_SETUP_ERRORS_MAX:-3}"
  if (( ${#files[@]} )); then run_tool_tests "${files[@]}" || rc=1; fi
  if (( ${#extras[@]} )); then run_tool_extra "${extras[@]}" || rc=1; fi
  if [[ $part == N-tools ]]; then
    python3 tools/api_docs.py check-java || rc=1                # every public Java type and member of the gate's Javadoc has a comment
  fi
  return $rc
}
run_part() {   # part: its work by its kind (admission.sh calls it in the part's own process group)
  set -e
  case $1 in
    O-anywhere) part_resume O-anywhere; release_anywhere ;;
    O-dropin) release_dropin ;;
    C-containers) containers ;;
    *) case $(python3 "$PARTS_PY" field "$1" kind) in
         console) console_part "$1" ;;
         tools) tools_part "$1" ;;
         java) java_part "$1" ;;
         *) echo "drill: part $1 has no runner" >&2; return 2 ;;
       esac ;;
  esac
}
warm_server() {   # profile: the drill's server of the profile, started (or found) and held by this shell; 180 s to answer, or it refuses
  local out="$PARTS_DIR/warm-$1.json"
  DRILL_WARM_PROFILE=$1 DRILL_WARM_OUT=$out PYTHONPATH="$PWD/tools/drillkit${PYTHONPATH:+:$PYTHONPATH}" \
    timeout --kill-after=10 "${DRILL_WARM_SECONDS:-180}" "$PY" -m pytest -q -p no:cacheprovider --confcutdir tools/drillkit tools/drillkit/drill_warm.py \
    > "$LOGS/warm-$1.log" 2>&1 && [[ -s $out ]]
}
before_part() {   # part: V after S2 in-tree is stopped and S2 var-all is warm; T after every server is stopped
  case $1 in
    V-console)
      if [[ -f "$PARTS_DIR/warm-in-tree.json" ]]; then
        python3 tools/lane_servers.py stop-one "$(python3 -c 'import json,sys; print(json.load(open(sys.argv[1]))["dir"])' "$PARTS_DIR/warm-in-tree.json")"
      fi
      warm_server var-all || { echo "drill: S2 as var-all did not answer in ${DRILL_WARM_SECONDS:-180} s ($LOGS/warm-var-all.log)" >&2; return 1; } ;;
    T-java) python3 tools/lane_servers.py stop "$DRISHTI_SERVERS_DIR" ;;
  esac
  return 0
}
part_ended() {   # part, rc: its seconds and record (lanes-state.json, keyed by part, for --fix)
  local p=$1 rc=$2
  echo $(( SECONDS - ${ADMIT_T0[$p]:-$SECONDS} )) > "$LOGS/part-$p.secs"
  if [[ $rc == 0 && ! -s "$LOGS/fix-$p.txt" ]]; then python3 tools/drillkit/drill_lanes.py passed --state "$STATE" --commit "$HEAD_SHA" "$p"
  elif [[ $rc == 0 ]]; then :   # a fix drill's part of a part passed: its files are proven, the part's record stays as it was
  elif [[ ! -s "$LOGS/fix-$p.txt" && $rc != stopped && $rc != refused ]]; then
    python3 tools/drillkit/drill_lanes.py failed --state "$STATE" --commit "$HEAD_SHA" --lane "$p" $(cat "$LOGS/failed-$p.txt" 2>/dev/null)
  fi
  if [[ $rc != 0 ]]; then echo "drill: part $p FAILED ($rc); last lines of $LOGS/part-$p.log:" >&2; tail -n 40 "$LOGS/part-$p.log" >&2; fi
  return 0
}
collect_part() {   # part: its tests collected (pytest --collect-only at its marks); prints the count, fails on an error or none
  local p=$1 files=() out="$LOGS/collect-$1.txt" rc=0
  mapfile -t files < <(python3 "$PARTS_PY" members "$p" | grep '^tools/\|^drishti-console/')
  (( ${#files[@]} )) || { echo 0; return 0; }
  case $(python3 "$PARTS_PY" field "$p" kind) in
    console) "$PY" -m pytest -q --collect-only -p no:cacheprovider -m "$(python3 "$PARTS_PY" marks "$p")" "${files[@]}" > "$out" 2>&1 || rc=$? ;;
    tools) uv run -q --with deltalake --with pyarrow --with pyyaml --with pytest --with pytest-xdist --with polars==2.1.0 --with numpy --with "moto[server]==5.2.3" \
             python -m pytest -q --collect-only -p no:cacheprovider "${files[@]}" > "$out" 2>&1 || rc=$? ;;
  esac
  grep -oE '^[0-9]+ tests? collected|^[0-9]+/[0-9]+ tests collected' "$out" | tail -1 || true
  (( rc == 0 ))
}

# ---- clean-up and the working tree's checks ----------------------------------------------------------------------------------
# Every run cleans up after itself, passed or failed: the temporary folders the tests made in its temporary folder during this run
# (drishti-* and pytest's), never older ones, never the console's static cache; and the console files' durations are kept.
DRILL_MARK=$(mktemp "$DRILL_TMP/drill-mark.XXXXXX")
drill_cleanup() {
  stop_jobs 2>/dev/null || true
  local p   # the parts run in process groups of their own (an interrupt reaches only the drill's): each stopped, then the monitor and the servers
  for p in "${!ADMIT_PID[@]}"; do [[ -n ${ADMIT_RC[$p]:-} ]] || { echo "drill: stopping part $p" >&2; admit_stop_group "${ADMIT_PID[$p]}"; }; done
  [[ -n "${MONITOR_PID:-}" ]] && kill "$MONITOR_PID" 2>/dev/null || true
  [[ -n "${DRILL_INDEXER_MARK:-}" ]] && "${PY:-python3}" tools/drillkit/drill_preflight.py unmask 2>/dev/null || true   # the indexer this run masked
  [[ -n "${DRILL_SERVERS:-}" ]] && python3 tools/lane_servers.py stop "$DRILL_SERVERS" >/dev/null 2>&1 || true   # only the drill's own registry
  [[ -n "${LIVE_TAIL_PID:-}" ]] && kill "$LIVE_TAIL_PID" 2>/dev/null || true   # the live-failure mirror, by its PID
  [[ -n "${DISK_GUARD_PID:-}" ]] && { pkill -P "$DISK_GUARD_PID" 2>/dev/null; kill "$DISK_GUARD_PID" 2>/dev/null; } || true   # the disk watchdog (its sleep child first)
  echo "drill: disk: $(disk_free_gb) GB free at end"
  python3 tools/drillkit/lake_cache.py prune >/dev/null 2>&1 || true
  find "$DATA/tmp" -maxdepth 1 -type d -name 'stale-*' -mtime +7 -exec rm -rf {} + 2>/dev/null || true   # D3: the moved-aside server states of earlier drills, after a week
  python3 "$PLAN" merge --durations "$DURATIONS" "$LOGS"/timings-*.json 2>/dev/null || true
  local tmp="$DRILL_TMP"   # never the system /tmp: only the drill's own folder
  # || true: a folder already gone (or none made) is not a failure; under set -e it would turn a green drill's exit into 1
  find "$tmp" -maxdepth 1 -name 'drishti-*' ! -name 'drishti-console-static' -newer "$DRILL_MARK" -exec rm -rf {} + 2>/dev/null || true
  chmod -R u+w "$tmp/pytest-of-$(id -un)" 2>/dev/null || true
  find "$tmp/pytest-of-$(id -un)" -mindepth 1 -maxdepth 1 -newer "$DRILL_MARK" -exec rm -rf {} + 2>/dev/null || true
  rm -f "$DRILL_MARK"
  # the tests' compute SDK copies are read-only: give the owner write rights first, or rm -rf leaves them behind
  chmod -R u+w "$DRILL_TMP" "$tmp/pytest-of-$(id -un)" 2>/dev/null || true
  find "$DRILL_TMP" -mindepth 1 -maxdepth 1 -exec rm -rf {} + 2>/dev/null || true
  rm -rf "$COPY_BASE"/*."$$".* 2>/dev/null; rmdir "$COPY_BASE" 2>/dev/null || true   # a copy whose job was stopped
}
trap drill_cleanup EXIT
trap 'echo "drill: interrupted" >&2; exit 130' INT TERM
if (( ! PLAN_ONLY && ! DRY )); then   # the disk watchdog: this script's own child, stopped with it
  ( while sleep "${DRILL_DISK_POLL:-30}"; do _f=$(disk_free_gb); _f=${_f:-0}
      if (( _f < ${DRILL_STOP_FREE_GB:-40} )); then echo "drill: DISK GUARD: ${_f} GB free is under ${DRILL_STOP_FREE_GB:-40} GB: stopping the drill" >&2; kill -TERM $$; break; fi
    done ) & DISK_GUARD_PID=$!
fi

# The tests keep the repository's config/ as they found it: each writes connector files, packs and settings to its own scratch
# folder. What is under config/ (untracked or git-ignored) before the tests is listed; a file that appears there during the run
# fails the drill with its name.
config_files() { git status --porcelain --ignored --untracked-files=all -- config/ | sort; }
CONFIG_BEFORE=$(config_files)
# A drill never writes a tracked file (its page-load table goes to its logs): at its end every tracked file it changed is listed and fails it.
# A staged drill resets the files between stages and keeps their names in TRACKED_RESET.
TRACKED_RESET=""
tracked_changes() { git status --porcelain --untracked-files=no | sed -E 's/^.{3}//'; }
tracked_unchanged() {
  local changed; changed=$( { printf '%s' "$TRACKED_RESET"; tracked_changes; } | grep -v '^$' | sort -u || true)
  [[ -z "$changed" ]] && return 0
  echo "drill: FAILED: the drill changed these tracked files (a drill writes only under its logs and the data folder):" >&2
  printf '%s\n' "$changed" | sed 's/^/  /' >&2
  return 1
}
config_unchanged() {
  local added; added=$(comm -13 <(printf '%s\n' "$CONFIG_BEFORE") <(config_files) | sed -E 's/^(\?\?|!!) //')
  [[ -z "$added" ]] && return 0
  echo "drill: FAILED: the tests left these files under config/ (a test writes to its own scratch folder):" >&2
  printf '%s\n' "$added" | sed 's/^/  /' >&2
  return 1
}

# The same for the data folder: no test writes to it (the sutra command line, too, writes to a scratch folder of its own). Every
# file under it (name, time, size) is listed before the tests; one added or changed during the run fails the drill with its name.
# Not compared: the drill's own logs (drill/), Maven's temp folder (tmp/maven), the drill's temporary folder (tmp/drill), the cached demo lakes (tmp/lake-cache), the committed test data (testdata/) and the
# local cluster's other nodes (stack/). A server running with this folder as its working folder (your own stack) writes here
# while the tests run, so then the changes are listed as a warning, not failed: the drill cannot tell its files from the tests'.
data_files() {
  [[ -d "$DATA" ]] || return 0
  find "$DATA" \( -path "$DATA/drill" -o -path "$DATA/tmp/maven" -o -path "$DATA/tmp/drill" -o -path "$DATA/tmp/lake-cache" -o -path "$DRILL_TMP" -o -path "$DATA/testdata" -o -path "$DATA/stack" \) -prune \
    -o -type f -printf '%P\t%T@\t%s\n' 2>/dev/null | sort
}
servers_here() {   # java processes whose working folder is this repository (a server started from the IDE or by deploy/stack)
  local here p; here=$(pwd -P)
  for p in /proc/[0-9]*; do
    [[ "$(readlink "$p/cwd" 2>/dev/null)" == "$here" && "$(cat "$p/comm" 2>/dev/null)" == java ]] && echo "${p#/proc/}"
  done
  return 0
}
SERVERS_HERE=$(servers_here | tr '\n' ' ')
# a server's state left in the data folder by an earlier run (a test or tool that wrote here, a stopped server) changes what the
# tests see (installed modules, identities, cluster membership): with no server running from this folder, it is moved aside to
# data/tmp/stale-<stamp>/ (nothing deleted) and listed, so every drill starts from the same data folder
STALE_STATE=(modules identity net compute fstore cache)
stale_state_aside() {
  [[ -d "$DATA" && -z "${SERVERS_HERE// /}" ]] || return 0
  local d found=() to
  for d in "${STALE_STATE[@]}"; do [[ -e "$DATA/$d" ]] && found+=("$d"); done
  (( ${#found[@]} )) || return 0
  to="$DATA/tmp/stale-$(date +%Y%m%d-%H%M%S)"
  echo "drill: a server's state was left in $DATA/; moved aside to $to/ (look, then delete it):" >&2
  for d in "${found[@]}"; do
    mkdir -p "$to/$(dirname "$d")" && mv "$DATA/$d" "$to/$d" && echo "  $DATA/$d" >&2
  done
}
stale_state_aside
DATA_BEFORE=$(data_files)
data_unchanged() {
  local changed; changed=$(comm -13 <(printf '%s\n' "$DATA_BEFORE") <(data_files) | cut -f1 | grep -v '^$' || true)
  [[ -z "$changed" ]] && return 0
  if [[ -n "${SERVERS_HERE// /}" ]]; then
    echo "drill: warning: files under $DATA/ changed during the tests, while a server ran from this folder (pid $SERVERS_HERE);" \
         "these are its files or a test's:" >&2
    printf '%s\n' "$changed" | head -n 30 | sed "s|^|  $DATA/|" >&2
    return 0
  fi
  echo "drill: FAILED: the tests wrote these files under $DATA/ (a test writes to its own scratch folder):" >&2
  printf '%s\n' "$changed" | sed "s|^|  $DATA/|" >&2
  return 1
}

# ---- the run -----------------------------------------------------------------------------------------------------------------
if [[ "$MODE" != docs ]]; then
  [[ -x "$DRILL_JAVA_HOME/bin/java" ]] || { echo "drill: no JDK 25 at $DRILL_JAVA_HOME (set DRILL_JAVA_HOME)" >&2; exit 1; }
fi

t=$SECONDS
GATE_MARKER="$LOGS/gate-passed.json"; GATE_PY=tools/drillkit/gate_marker.py
rm -f "$LOGS/gate-jar.ready" "$LOGS/gate-java.secs"
# a gate that passed at this exact commit with a clean tree is not run again by --lanes (--regate forces it)
# the gate marker does not look at lib/engines: an engine JAR newer than it forces the gate
if [[ -f "$GATE_MARKER" && -n "$(find "$REPO/lib/engines" -name '*.jar' -newer "$GATE_MARKER" 2>/dev/null | head -1)" ]]; then REGATE=1; echo "drill: an engine JAR is newer than the gate marker: --regate"; fi
if [[ -n $ONLY_LANES && $MODE != docs && $REGATE == 0 && $GATE_ONLY == 0 ]] && gate_why=$(python3 "$GATE_PY" check --file "$GATE_MARKER" --commit "$DRILL_COMMIT"); then
  echo "drill: gate skipped: $gate_why (--regate runs it again)"
  : > "$LOGS/gate-jar.ready"
  STAGES+=("gate: skipped (passed at this commit)")
else
  rm -f "$LOGS/gate-passed.json"
  start_job gate-static gate_static
  start_job gate-docs gate_docs
  start_job gate-checks gate_checks
  gate_jobs=(gate-static gate-docs gate-checks)
  if [[ "$MODE" != docs ]]; then start_job gate-java gate_java; gate_jobs+=(gate-java); fi
  if ! watch_jobs "${gate_jobs[@]}"; then
    stop_jobs
    echo "drill: FAILED at the gate after $(( SECONDS - t ))s (logs in $LOGS/: ${gate_jobs[*]/%/.log})" >&2; exit 1
  fi
  [[ "$MODE" == docs ]] || python3 "$GATE_PY" write --file "$GATE_MARKER" --commit "$DRILL_COMMIT"
  stage_done "gate ($(IFS=,; echo "${gate_jobs[*]}"))" $t
  gb=$(python3 "$PLAN" budgets --lanes gate | head -1 | cut -d" " -f2)
  (( SECONDS - t > gb )) && echo "drill: lane gate over budget: $(( SECONDS - t ))s > ${gb}s (the parts: $(for j in "${gate_jobs[@]}"; do printf '%s %ss ' "$j" "$(cat "$LOGS/$j.secs" 2>/dev/null)"; done))" >&2 || true
fi
if [[ "$MODE" != docs ]]; then   # the gate's build placed the exec jar server_jar() expects and the module packages
  "$PY" tools/drillkit/drill_readiness.py check --stage post || exit 1
fi
if [[ "$MODE" != docs ]]; then   # the gate's build placed the framework's platform engine JARs (packaging/dist: capacity, indicators, the Python worker; DRISHTI_ENGINES_HOME); an application's engines (e.g. Risk) are the application's, never the framework drill's
  mapfile -t engine_jars < <(ls "$REPO"/lib/engines/*.jar 2>/dev/null)
  for want in engine-capacity engine-indicators engines-python; do
    ls "$REPO"/lib/engines/"$want"-*.jar >/dev/null 2>&1 || { echo "drill: pre-check failed: $REPO/lib/engines has no $want JAR (python tools/drishti.py build all)" >&2; exit 1; }
  done
  (( ${#engine_jars[@]} == 3 )) || { echo "drill: pre-check failed: $REPO/lib/engines holds ${#engine_jars[@]} engine JARs, expected the 3 platform engines only (an application's engines are never in the framework drill)" >&2; exit 1; }
  echo "drill: engine JARs (sha256):"; sha256sum "${engine_jars[@]}" | sed 's/^/  /'
fi
if [[ "$MODE" != docs ]]; then   # the gate's "lake" step: the ONE shared lake verified (built only with DRILL_BUILD_LAKE=1, alone, at the drill's CPU budget)
  tl=$SECONDS
  if [[ ${DRILL_BUILD_LAKE:-0} == 1 ]]; then
    DRISHTI_LAKE_BUILD_THREADS="${DRILL_LAKE_THREADS:-$cpus}" python3 tools/drillkit/lake_cache.py shared \
      || { echo "drill: FAILED at the gate's lake step: the shared lake could not be built (its BUILD.log, or BUILD-failed.log beside the lake: under $DRISHTI_LAKE_CACHE/$(python3 tools/drillkit/lake_cache.py hash))" >&2; exit 1; }
    echo "drill: the shared lake's build log: $(dirname "$(python3 tools/drillkit/lake_cache.py check)")/BUILD.log"
  else
    python3 tools/drillkit/lake_cache.py check >/dev/null || { echo "drill: REFUSED at the gate: the shared lake of hash $(python3 tools/drillkit/lake_cache.py hash) is not built;" \
      "build it first (python3 tools/drillkit/lake_cache.py shared), or DRILL_BUILD_LAKE=1 tools/drill.sh" >&2; exit 1; }
  fi
  stage_done "gate: lake $( [[ ${DRILL_BUILD_LAKE:-0} == 1 ]] && echo "built (${DRILL_LAKE_THREADS:-$cpus} threads)" || echo verified)" $tl
  export DRISHTI_LAKE_HASH; DRISHTI_LAKE_HASH=$(python3 tools/drillkit/lake_cache.py hash)   # the copies have no .git: they use this hash (lake_cache.source_hash)
  export DRISHTI_LAKE_NO_BUILD=1     # from here a demo lake that is not built fails its caller (tools/drillkit/lake_cache.py), no lane builds one
fi
if (( GATE_ONLY )); then
  echo "drill: stages (gate only):"; printf '  %s\n' "${STAGES[@]}"; echo "  total $(( SECONDS - T0 ))s"
  echo "drill: the gate passed: $(git log --oneline -1)"; exit 0
fi

t=$SECONDS
if [[ "$MODE" == docs ]]; then
  # the docs console tests the gate did not run (the help page's browser test, the guides' images, the examples)
  docs_rest=(drishti-console/tests/test_help*_browser.py drishti-console/tests/test_guide_images.py drishti-console/tests/test_examples.py)
  start_job tools-a tools_lane_a
  start_job tools-b tools_lane_b
  start_job console-docs console_files docs "$other_workers" 1 "${docs_rest[@]}"
  rc=0; watch_jobs console-docs tools-a tools-b || rc=1
  config_unchanged || rc=1; data_unchanged || rc=1; tracked_unchanged || rc=1
  (( rc == 0 )) || { echo "drill: FAILED (docs mode; logs in $LOGS/)" >&2; exit 1; }
  stage_done "docs console tests | tool tests" $t
else
  # the parts: every one (a full drill), those of --lanes, or those a fix drill needs (tools/drillkit/drill_lanes.py fix --parts)
  STATE="$LOGS/lanes-state.json"; HEAD_SHA=$(git rev-parse HEAD); rm -f "$LOGS"/fix-*.txt "$LOGS"/failed-*.txt "$LOGS"/part-*.log "$LOGS"/part-*.secs
  rm -rf "$LOGS/parts"; mkdir -p "$PARTS_DIR"   # (PARTS_DIR is $LOGS/parts)
  chosen=()
  if (( FIX )); then
    while IFS=$'\t' read -r p why files; do
      chosen+=("$p"); echo "drill: fix drill: part $p: $why"
      [[ $files != all ]] && tr ',' '\n' <<< "$files" > "$LOGS/fix-$p.txt"
    done < <(python3 tools/drillkit/drill_lanes.py fix --parts --state "$STATE")
    (( ${#chosen[@]} )) || echo "drill: fix drill: every part passed at an ancestor and nothing since reaches it: the gate alone"
    (( ${#chosen[@]} )) && mapfile -t chosen < <(python3 "$PARTS_PY" nonempty "${chosen[@]}")
  else
    mapfile -t chosen < <(selected_parts)
  fi
  printf '%s\n' "${chosen[@]}" | grep -v '^$' > "$PARTS_DIR/selected.txt" || true
  parts_csv=$(paste -sd, "$PARTS_DIR/selected.txt")
  echo "drill: parts: ${parts_csv:-none}"
  # the budget by window (20 threads, 40 GB, 5 server JVMs, with S1, S2, the own slots and the owner's stack measured): over it, the drill does not start
  if [[ -n $parts_csv ]]; then
    python3 "$PLAN" windows --parts "$parts_csv" || { echo "drill: REFUSED: the parts' plan is over the machine's budget (above)" >&2; exit 1; }
  fi
  # what every part runs against, re-checked at each part's start
  python3 "$PARTS_PY" pins write --file "$PARTS_DIR/pins.json"
  # the drill's ONE registry of servers, held by this shell (tools/lane_servers.py): S1 and S2 warmed now, each test attaches
  DRILL_SERVERS="$DRILL_TMP/servers"; export DRISHTI_SERVERS_DIR="$DRILL_SERVERS" DRISHTI_LANE_HOLDER_PID=$$ DRISHTI_LANE_HOLDER_KIND=drill
  mkdir -p "$DRISHTI_SERVERS_DIR"
  needs() { local p; for p in $(cat "$PARTS_DIR/selected.txt"); do [[ " $(python3 "$PARTS_PY" field "$p" servers) " == *" $1 "* && $(python3 "$PARTS_PY" field "$p" kind) == console ]] && return 0; done; return 1; }
  if needs S1 || needs S2; then   # the test servers' class-data archive, built once from the gate's jar (each server start about a quarter faster)
    if python3 tools/drillkit/server_cds.py build --out "$DRILL_TMP/server-cds" --java "$DRILL_JAVA_HOME/bin/java" >/dev/null; then
      export DRISHTI_TEST_SERVER_CDS="$DRILL_TMP/server-cds"
    else echo "drill: warning: no class-data archive for the test servers: they start from the jar" >&2; fi
  fi
  tw=$SECONDS; warm=()
  needs S1 && { warm_server auth & warm+=("auth:$!"); }
  needs S2 && grep -qx P-console "$PARTS_DIR/selected.txt" && { warm_server in-tree & warm+=("in-tree:$!"); }
  # every console and tools part collects (its marks, its files): one that errors or collects nothing refuses the drill
  declare -A collect_pid
  for p in $(cat "$PARTS_DIR/selected.txt"); do
    case $(python3 "$PARTS_PY" field "$p" kind) in console|tools) collect_part "$p" > "$PARTS_DIR/collect-$p.n" 2>&1 & collect_pid[$p]=$! ;; esac
  done
  refused=0
  for w in "${warm[@]}"; do
    wait "${w#*:}" || { echo "drill: REFUSED at the gate: the ${w%%:*} server did not answer in ${DRILL_WARM_SECONDS:-180} s ($LOGS/warm-${w%%:*}.log)" >&2; refused=1; }
  done
  for p in "${!collect_pid[@]}"; do
    if wait "${collect_pid[$p]}"; then echo "drill: collect $p: $(tail -1 "$PARTS_DIR/collect-$p.n")"
    else echo "drill: REFUSED at the gate: part $p does not collect ($LOGS/collect-$p.txt)" >&2; refused=1; fi
  done
  (( refused == 0 )) || { python3 tools/lane_servers.py stop "$DRISHTI_SERVERS_DIR" >/dev/null; exit 1; }
  stage_done "gate: servers ${warm[*]%%:*} warm, parts collected" $tw
  : > "$LOGS/pageloads.jsonl"                  # each page's load time in the parts' browser tests (tools/drillkit/pageloads.py)
  : > "$LOGS/snapshots.jsonl"; rm -rf "$LOGS/snapshot-diffs"   # the visual snapshots of the page walk (drishti-console/tests/snapshots.py)
  # the admission loop (tools/drillkit/admission.sh) with the monitor beside it (load, per-class CPU, the stop rules, the JVM count)
  python3 tools/drillkit/drill_monitor.py guard --dir "$PARTS_DIR" --out "$LOGS/monitor-drill.csv" --drill-pid $$ \
    --roots "$REPO,$COPY_BASE,$DRILL_TMP" --jvm-limit "${DRILL_JVM_LIMIT:-5}" & MONITOR_PID=$!
  # errexit off around the loop and back on in each part (run_part's set -e): a function called left of || would run its parts with it ignored
  set +e; ADMIT_LOGS="$LOGS" ADMIT_KEEP_GOING=$KEEP_GOING admit_parts "$PARTS_DIR"; rc=$?; set -e
  (( rc == 0 )) || rc=1
  kill "$MONITOR_PID" 2>/dev/null || true; wait "$MONITOR_PID" 2>/dev/null || true
  # i12 H8-4: every server's drishti.hot.unscoped-reads must be 0 at the end (lane_servers.py asks it before stopping each server)
  python3 tools/lane_servers.py stop "$DRISHTI_SERVERS_DIR" >/dev/null || { echo "drill: FAILED: a server read hot books with no reader scope (drishti.hot.unscoped-reads above 0)" >&2; rc=1; }
  echo "drill: the machine during the parts: $(python3 tools/drillkit/drill_monitor.py summary "$LOGS/monitor-drill.csv")"
  python3 "$JOURNAL_PY" summary
  if compgen -G "$LOGS/failures/*" >/dev/null; then
    echo "drill: failure folders (screenshots, console errors, server-log tails) in $LOGS/failures:"; ls -1 "$LOGS/failures" | sed 's/^/  /'
  fi
  [[ -s "$LOGS/live-failures.log" ]] && echo "drill: $(grep -c '^FAILED ' "$LOGS/live-failures.log") failure block(s) in $LOGS/live-failures.log"
  # the browser parts skipping more than the mini-drill's count have run less than they should (raise it only with that count in the commit)
  BROWSER_SKIPPED_MAX=${DRILL_BROWSER_SKIPPED_MAX:-100}; browser_skipped=0
  for p in $(cat "$PARTS_DIR/selected.txt"); do
    [[ $(python3 "$PARTS_PY" field "$p" lane) == browser ]] && browser_skipped=$(( browser_skipped + $(python3 "$JOURNAL_PY" skipped --lane "$p") ))
  done
  if (( browser_skipped > BROWSER_SKIPPED_MAX )); then
    echo "drill: FAILED: the browser parts skipped $browser_skipped tests, over $BROWSER_SKIPPED_MAX (grep SKIPPED in $LOGS/console-*.txt)" >&2; rc=1
  fi
  # p95 and median per page, slowest first (reported, never failed: the tests' budget is 10 s); release prep copies it into BENCHMARK.md
  python3 tools/drillkit/pageloads.py "$LOGS/pageloads.jsonl" --top 25 | tee "$LOGS/pageloads.txt" || true
  # the visual snapshots: each changed page (its test failed the part) and the goldens this commit refreshed (TEST_HARNESS.md)
  python3 drishti-console/tests/snapshots.py "$LOGS/snapshots.jsonl" || true
  refreshed=$(git diff --name-only HEAD~1 HEAD -- drishti-console/tests/snapshots/ 2>/dev/null | cut -d/ -f4 | sort -u | tr '\n' ' ')
  [[ -n $refreshed ]] && echo "drill: visual snapshots refreshed in this commit: $refreshed"
  over_budget
  # a --parts run's verdict is its own parts' (and the gate's): every other part still red in the journal is named, never counted
  if [[ -n $ONLY_LANES ]]; then
    others=$(python3 "$JOURNAL_PY" red --exclude "$parts_csv")
    if [[ -n $others ]]; then echo "drill: parts not run here that are still red: $others (this run's verdict does not include them)"
    else echo "drill: no part outside this run is red in the journal"; fi
  fi
  config_unchanged || rc=1; data_unchanged || rc=1; tracked_unchanged || rc=1
  (( rc == 0 )) || { echo "drill: FAILED (logs in $LOGS/)" >&2; exit 1; }
  stage_done "parts: ${parts_csv:-none}" $t
  for p in $(cat "$PARTS_DIR/selected.txt"); do printf '  %-14s %5ss  %s\n' "$p" "$(cat "$LOGS/part-$p.secs" 2>/dev/null || echo '?')" "$(cat "$PARTS_DIR/$p.rc" 2>/dev/null)"; done
  for f in "$LOGS"/budget-*.txt; do [[ -s $f ]] && { echo "drill: files over the per-file budget ($(basename "$f" .txt)):"; sed 's/^/  /' "$f"; }; done
fi

echo "drill: stages ($MODE mode):"; printf '  %s\n' "${STAGES[@]}"; echo "  total $(( SECONDS - T0 ))s"
if [[ $PUSH == 0 ]]; then echo "drill: verified, not pushed: $(git log --oneline -1)"; exit 0; fi

git push -q origin develop
git checkout -q main
git merge -q --ff-only develop
git push -q origin main
git checkout -q develop
echo "drilled ($MODE): $(git log --oneline -1)"
