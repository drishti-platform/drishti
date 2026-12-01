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
#   tools/drill.sh --plan       print the lane plan (workers, priorities, each lane's wall budget) and stop: nothing runs, nothing is checked
#   tools/drill.sh --lanes a,b  the gate, then these lanes only (browser, other, tools-a, tools-b, java21 or java-core and java-it, java25, containers,
#                               anywhere, dropin); verify only
#                               A gate that passed at this exact commit with a clean tree (marker <data>/drill/gate-passed.json, server jar in lib/
#                               and modules built) is not run again by --lanes: one line says so. --regate runs it anyway.
#   tools/drill.sh --regate     with --lanes: run the gate even when it already passed at this commit
#   tools/drill.sh --staged     (not the default: every lane starts at once, the browser lane at normal priority, the rest niced)
#                               the browser lane alone, then the other lanes at once (a loaded machine breaks browser tests): a full drill's lanes,
#                               or those of --lanes; tracked files a stage changed are reset before the next, and a stage is refused while one
#                               stays changed; no push. A failed stage stops the later ones unless --keep-going.
#   A drill never writes a tracked file: when it ends it lists any tracked file it changed and fails.
#   DRILL_CONTAINERS=full|smoke the containers lane: full runs every Testcontainers test after the browser lane as well as the smoke test;
#                               smoke never; default: full only when the diff since origin/main needs it (container_smoke.py full-needed)
#   tools/drill.sh --resume     a full drill that skips what already passed at this very commit: every finished test of the lanes is a line of
#                               <data>/drill/journal.jsonl (tools/drillkit/drill_journal.py); with --resume a test that passed there with the
#                               same key (hash of its own files) is not run again; failed and missing tests run. The gate always runs.
#   tools/drill.sh --affected [--base REF] [--dry-run]   only the Maven modules and test files the diff against REF (default origin/develop) can reach
#                               (tools/drillkit/affected.py; for builders, never a release proof; working-tree edits included; no push)
#   DRILL_MVN_ARGS="..."        extra Maven arguments for every Maven run (e.g. -Ddrishti.test.forks=1 to run the test classes serially)
#   DRILL_BROWSER_WORKERS, DRILL_OTHER_WORKERS, DRILL_TOOLS_WORKERS   the pytest workers of the console lanes and of each tools lane (default by
#                               the machine: browser max(2, CPUs/3) at most 12, other max(2, CPUs/4), tools max(2, CPUs/6); 24 CPUs: 8, 6 and 4;
#                               tools/drillkit/drill_plan.py sized). The browser workers share the lane servers (TEST_HARNESS.md, "Lane servers")
#   Priorities (nice): browser 0; other, tools-a, tools-b, containers, anywhere, dropin 5; the Java lanes 10 (their test forks inherit it)
#   Budgets: each lane's wall budget (drill_plan.py budgets; DRILL_BUDGET_<LANE> overrides, e.g. DRILL_BUDGET_BROWSER=2400) is printed when the
#                               lanes start; at the end every lane over its budget is named ("lane X over budget"), reported, never failed
#   DRILL_JAVA_CORE_ARGS, DRILL_JAVA_IT_ARGS   the Java 21 verify as two concurrent Maven lanes, java-core and java-it, each in a copy of its own
#                               (Maven arguments after the goals; DRILL_JAVA_CORE_GOALS / DRILL_JAVA_IT_GOALS, default "clean verify"). When either
#                               is set, a full drill runs java-core and java-it instead of java21 (the timing tests run in java-core, at the end)
#   DRILL_GATE_THREADS          Maven threads of the gate's build (default 1C: one per CPU)
#   DRILL_BROWSER_RERUNS        browser-lane files re-run at a time (default 1); DRILL_LANE_LIMIT a console lane's time limit in seconds
#
# Full drill, in two stages (docs/guides/CLI_REFERENCE.md, "The release drill"):
# 1. The gate, a few minutes, every job at once; the first failure stops the drill with the list:
#    licence headers; the generated documents and data that must be current (settings catalogue, data contracts and their pages,
#    data samples, the packs' generated content, the Python API reference); the docs and help console tests; the repository rules
#    (no hidden names); the quick file checks (every test marked static: they read files and start no server, console or browser,
#    such as the Java launch guard, the asset names, the branding guard, the browser-test rules); and one Java 21 build of the working tree (-P api-docs: Javadoc with doclint; Spotless) that runs only the
#    rule tests: every drishti-it test (architecture, file size, caches, locks, branding, licence, connections, schemas), the path guards
#    (TestPathsGuardTest, LakePathsGuardTest, LaunchRootsTest; the static test_no_relative_paths and test_paths_guard run with the quick checks), the
#    token-scope guard and the Arrow answer sample the console reads. That build makes the server jar every later stage uses.
# 2. Everything else at once, each job with its own log under <data>/drill/:
#    - the console suite in two lanes: "browser" (files that drive a browser or start a live stack on the scratch ports; as many
#      workers as the memory available holds, normal priority, handed out by test: --dist loadgroup, a file that keeps a server or
#      state is one group on one worker, a small test marked spread is a unit of its own; docs/architecture/TEST_HARNESS.md) and
#      "other" (the rest; more workers, lower priority, by file), each file ordered longest first from the durations the last runs
#      recorded (<data>/drill/durations.json). The browser lane's memory is sampled (<data>/drill/monitor-browser.csv) and every
#      browser file over the per-file time budget is flagged (<data>/drill/budget-browser.txt; tools/drill-budgets.txt lists the
#      files allowed over it, each with its reason); every page a browser test opens is timed (<data>/drill/pageloads.jsonl), and
#      after the lanes p95 and median per page are printed, slowest first, and kept in <data>/drill/.../pageloads.txt (release prep copies them into BENCHMARK.md 18.2);
#    - the Python tool tests;
#    - the Java 21 verify (clean verify -P api-docs, every test but the container tests) in a copy of the committed tree, so it
#      cannot touch the jar the console runs; and the Java 25 lane, in a copy too: the whole tree compiled on Java 25 and the tests of
#      what the JDK version can change (tools/drill-java25.txt), started once 20 GB are free;
#    - the command sweep (tests/test_command_sweep_browser.py, tools/sweep/command_sweep.py) in the browser lane: every function of FUNC, bare, with its
#      example and with real ids of the saved test data, as the administrator on a sign-in stack of its own; any FAIL fails the drill (a role user is report-only); report: <data>/drill/sweep/sweep-*.md
#    - the API sweep (tests/test_api_sweep_browser.py, tools/sweep/api_sweep.py) beside it: every GET endpoint of the server and the console called
#      with real values of the saved test data, HTTP only; any FAIL fails the drill; report: <data>/drill/sweep/api-sweep-*.md
#    - the containers lane: both images built and booted on the host network beside the browser lane (tools/drillkit/container_smoke.py:
#      health, the VaR golden through the API, four console pages), and every Testcontainers test after the browser lane when the diff
#      since the last release touches the Dockerfiles, the JDK, native code or a module with container tests.
#    - the anywhere lane, a release blocker (tests/test_release_from_other_folder.py): the release unpacked into a scratch install folder and
#      started with its tools/drishti.py start server from another working folder over a small Java-loaded lake; VaR, explain, POS, TRD and FORMS answer
#      across two restarts, every resolved path absolute under the install or data folder, a missing required root stops the start at once.
#    Each lane that passes is recorded (<data>/drill/lanes-state.json) for the fix drill (--fix).
#    A console test that fails is run once more on its own (file by file, every file, under a time limit of twice the file's
#    recorded time); one that passes then is a flake, kept in <data>/drill/flakes.log; one listed in tools/drill-known.txt is
#    reported as accepted and does not fail the drill. Every test that ran before still runs.
set -euo pipefail
shopt -s nullglob
cd "$(dirname "$0")/.."
export JAVA_HOME="${JAVA_HOME:-/usr/lib/jvm/java-21-openjdk-amd64}"   # production runs Java 21; the console tests start the server on it
# No JVM of the drill unpacks native code (DuckDB 60 MB, RocksDB, CatBoost, jansi) into /tmp, whose per-user quota a killed fork
# would fill: ./mvnw starts Maven with -Djava.io.tmpdir=<repo>/data/tmp/maven (in a copy, the copy's own), the test forks get
# <module>/target/tmp (the parent pom's argLine), and the console and tool tests start java through tools/javacmd.py.

MODE=auto; PUSH=1; KEEP_GOING=0; GATE_ONLY=0; FIX=0; ONLY_LANES=""; RESUME=0; STAGED=0; REGATE=0; PLAN_ONLY=0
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
  if [[ "$1" == --lanes && $# -ge 2 ]]; then args+=("--lanes=$2"); shift 2; else args+=("$1"); shift; fi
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
    --lanes=*) ONLY_LANES=${a#--lanes=}; MODE=full; PUSH=0 ;;
    --staged) STAGED=1; MODE=full; PUSH=0 ;;
    --regate) REGATE=1 ;;
    --plan) PLAN_ONLY=1; PUSH=0; MODE=full ;;
    *) echo "drill: unknown option $a (use --docs, --full, --fix, --resume, --lanes=a,b, --staged, --regate, --plan, --no-push, --keep-going, --gate, --affected)" >&2; exit 2 ;;
  esac
done

# ---- the lane plan ----------------------------------------------------------------------------------------------------------
# Every lane of stage two starts at once (--staged: the browser lane first, alone); the gate's four parts run at once before them.
declare -A LANE_NICE=([browser]=0 [other]=5 [tools-a]=5 [tools-b]=5 [containers]=5 [anywhere]=5 [dropin]=5 [java21]=10 [java-core]=10 [java-it]=10 [java25]=10)
default_lanes() {   # the full drill's lanes: java21, or java-core and java-it when the split's arguments are set
  local l
  for l in browser other tools-a tools-b java21 java-core java-it java25 containers anywhere dropin; do
    case $l in java21) (( JAVA_SPLIT )) && continue ;; java-core|java-it) (( JAVA_SPLIT )) || continue ;; esac
    echo "$l"
  done
}
lane_workers() {   # the pytest workers of a lane (empty for a lane without them)
  case $1 in browser) echo "$browser_workers" ;; other) echo "$other_workers" ;; tools-a|tools-b) echo "$tools_workers" ;; esac
}
print_plan() {   # the lanes about to run (or those of --plan): priority, workers, wall budget; the gate's and the drill's total budget
  local l b w
  echo "drill: plan: gate (gate-java, gate-static, gate-docs, gate-checks at once) budget $(python3 tools/drillkit/drill_plan.py budgets --lanes gate | head -1 | cut -d" " -f2)s;" \
       "then $( (( STAGED )) && echo 'the browser lane alone, then the rest' || echo 'every lane at once'); total budget $(python3 tools/drillkit/drill_plan.py budgets --lanes total | head -1 | cut -d" " -f2)s"
  local gb when
  while read -r l b gb when; do
    if [[ $l == memory ]]; then
      echo "drill: plan: memory: ${b} GB for the lanes that start at once, of one budget of ${gb} GB (DRILL_MEMORY_GB)$( (( b > gb )) && echo ' -- OVER: lower DRILL_BROWSER_WORKERS or DRILL_GB_<LANE>' )"
      continue
    fi
    w=$(lane_workers "$l")
    printf 'drill: plan:   %-11s nice %-2s %-11s %3s GB  budget %5ss  %s\n' "$l" "${LANE_NICE[$l]:-5}" "${w:+$w workers}" "$gb" "$b" "$when"
  done < <(python3 tools/drillkit/drill_plan.py budgets --lanes "$(IFS=,; echo "$*")")
  case $JAVA_SPLIT in
    1) echo "drill: plan:   java-core: ${DRILL_JAVA_CORE_GOALS:-clean verify} ${DRILL_JAVA_CORE_ARGS:-}"; echo "drill: plan:   java-it: ${DRILL_JAVA_IT_GOALS:-clean verify} ${DRILL_JAVA_IT_ARGS:-}" ;;
    *) echo "drill: plan:   java21: one clean verify (set DRILL_JAVA_CORE_ARGS and DRILL_JAVA_IT_ARGS to run it as two concurrent lanes)" ;;
  esac
}

[[ $PUSH == 0 || "$(git rev-parse --abbrev-ref HEAD)" == "develop" ]] || { echo "drill: must be on develop" >&2; exit 1; }
(( PLAN_ONLY )) || [[ -z "$(git status --porcelain)" ]] || { echo "drill: commit your changes first" >&2; exit 1; }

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

# the i9a drill's exact arguments (risk home, recorded file, -Dspeed.exposure, absolute DRISHTI_PYTHON): tools/drill-i9a.env, or DRILL_ENV_FILE
DRILL_ENV_FILE="${DRILL_ENV_FILE:-$(pwd -P)/tools/drill-i9a.env}"
if [[ -f "$DRILL_ENV_FILE" ]]; then
  # shellcheck disable=SC1090
  . "$DRILL_ENV_FILE"; echo "drill: arguments from $DRILL_ENV_FILE (DRILL_MVN_ARGS=$DRILL_MVN_ARGS)"
fi
JAVA_SPLIT=0; [[ -n "${DRILL_JAVA_CORE_ARGS:-}${DRILL_JAVA_IT_ARGS:-}" ]] && JAVA_SPLIT=1   # (the env file may set them)
if (( PLAN_ONLY )); then
  cpus=$(nproc 2>/dev/null || echo 4)
  read -r sized_browser sized_other sized_tools < <(python3 tools/drillkit/drill_plan.py sized --threads "$cpus")
  browser_workers=${DRILL_BROWSER_WORKERS:-$sized_browser}; other_workers=${DRILL_OTHER_WORKERS:-$sized_other}; tools_workers=${DRILL_TOOLS_WORKERS:-$sized_tools}
  mapfile -t plan_lanes < <( if [[ -n $ONLY_LANES ]]; then tr ',' '\n' <<< "$ONLY_LANES"; else default_lanes; fi \
                             | if (( JAVA_SPLIT )); then sed 's/^java21$/java-core\njava-it/'; else sed '/^java-core$/s/.*/java21/; /^java-it$/d'; fi | sort -u )
  echo "drill: plan for $(git log --oneline -1) on $cpus CPUs, $(awk '/^MemTotal:/ { print int($2 / 1048576) }' /proc/meminfo) GB"
  print_plan "${plan_lanes[@]}"
  exit 0
fi

# the Python of the tests: DRISHTI_PYTHON (passed in from outside: any interpreter with drishti-console/requirements-test.txt), else
# python3 on the PATH; the drill makes no environment and names none
PY="${DRISHTI_PYTHON:-python3}"
export DRISHTI_PYTHON="$PY"      # the lanes (Java ITs, PackagedServer, the servers the tests start) use this one interpreter too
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
  echo "       install the pins into it: $PY -m pip install -r drishti-console/requirements-test.txt (or set DRISHTI_PYTHON to a Python that has them)" >&2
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
# Maven reads its repository from -Dmaven.repo.local, never ~/.m2
m2=$(grep -o -e '-Dmaven\.repo\.local=[^ ]*' <<< "${MAVEN_OPTS:-} ${DRILL_MVN_ARGS:-}" | head -1 | cut -d= -f2-)
[[ -n "$m2" ]] || pre_fail "no -Dmaven.repo.local in MAVEN_OPTS or DRILL_MVN_ARGS (set DRISHTI_LOCAL_MAVEN_REPO in tools/drill-i9a.env); Maven would use ~/.m2"
# a repository that holds this revision's own artefacts is read before the reactor's (and the SDK build test puts it ahead of the SDK's own)
rev=$(sed -n 's/^-Drevision=//p' .mvn/maven.config | head -1)
if [[ -n "$rev" ]]; then
  held=$( { compgen -G "$m2/com/ash/drishti/*/$rev" || true; } | head -3 | tr '\n' ' ')   # (ls -d would list "." under nullglob)
  [[ -z "$held" ]] || pre_fail "the Maven repository $m2 holds this revision ($rev): $held; delete those folders (the com/ash/drishti/*/$rev ones) and run again"
fi
if [[ "$MODE" != docs ]]; then
  lw=$("$PY" tools/lake/lakewheel.py 2>&1 || true)
  grep -q '(ok)' <<< "$lw" || pre_fail "the pinned Lake wheel is not in lib/wheels (python tools/lake/lakewheel.py did not print (ok)): $(tail -3 <<< "$lw" | tr '\n' ' ')"
fi
"$PY" -c "import fastapi, playwright, pytest, xdist" 2>/dev/null || pre_fail "$PY lacks fastapi, playwright, pytest or xdist (a browser lane would skip its files and pass): $PY -m pip install -r drishti-console/requirements-test.txt"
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
DURATIONS="$LOGS/durations.json"; KNOWN=tools/drill-known.txt; PLAN=tools/drillkit/drill_plan.py
T0=$SECONDS; STAGES=()
# The journal (tools/drillkit/drill_journal.py): one line per finished test of the stage-two lanes, so a killed drill resumes (--resume).
# Lines of other commits are dropped; the resume lists of the last run and its counts are this run's own.
JOURNAL_PY=tools/drillkit/drill_journal.py
export DRILL_COMMIT; DRILL_COMMIT=$(git rev-parse HEAD)
export DRILL_JOURNAL="$LOGS/journal.jsonl" DRILL_RESUMED="$LOGS/journal-resumed.jsonl"
rm -f "$LOGS"/resume-*.jsonl "$DRILL_RESUMED"
python3 "$JOURNAL_PY" prune
resume_list() {   # lane: the passed tests of the journal at this commit, for the lane's pytest (nothing when not resuming)
  (( RESUME )) || return 0
  local n; n=$(python3 "$JOURNAL_PY" snapshot --lane "$1" --out "$LOGS/resume-$1.jsonl")
  echo "drill: resume $1: $n tests passed earlier at this commit (skipped when their files are unchanged)"
}
resume_java() {   # lane, then the Maven arguments the lane uses: the -Dtest list less its finished classes (sets JAVA_RESUME_ARGS)
  JAVA_RESUME_ARGS=()
  (( RESUME )) || return 0
  local lane=$1 list=${2:-} f="$LOGS/resume-$1.txt" n
  if [[ -n $list ]]; then
    local left; left=$(python3 "$JOURNAL_PY" java-done --root "$REPO" --lane "$lane" --list "$list")
    n=$(( $(tr ',' '\n' <<< "$list" | grep -c .) - $(tr ',' '\n' <<< "$left" | grep -c .) ))
    JAVA_LIST_LEFT=$left
  else
    python3 "$JOURNAL_PY" java-done --root "$REPO" --lane "$lane" --out "$f" 2> "$LOGS/resume-$lane.n"; n=$(cat "$LOGS/resume-$lane.n"); rm -f "$LOGS/resume-$lane.n"
    (( n )) && JAVA_RESUME_ARGS=(-Dsurefire.excludesFile="$f")
  fi
  echo "drill: resume $lane: $n finished classes not run again"
  (( n )) && python3 "$JOURNAL_PY" resumed --lane "$lane" --count "$n" || true
}
over_budget() {   # every lane of stage two (and the drill so far) over its wall budget, named; a report, never a failure
  local n lane secs b
  for n in "${stage2[@]}"; do
    lane=${n#console-}; secs=$(cat "$LOGS/$n.secs" 2>/dev/null || echo 0); b=$(python3 "$PLAN" budgets --lanes "$lane" | head -1 | cut -d" " -f2)
    (( secs > b )) && echo "drill: lane $lane over budget: ${secs}s > ${b}s" >&2
  done
  b=$(python3 "$PLAN" budgets --lanes total | head -1 | cut -d" " -f2)
  (( SECONDS - T0 > b )) && echo "drill: the drill over budget: $(( SECONDS - T0 ))s > ${b}s" >&2
  return 0
}
stage_done() { STAGES+=("$(printf '%-44s %5ss' "$1" "$(( SECONDS - $2 ))")"); echo "drill: ${STAGES[-1]}"; }

# Workers. The browser lane is what load breaks (a page that misses a tick under a busy CPU), so it gets few workers and normal
# priority; the other lane's tests run in-process against a fake backend and take many. Memory decides too: a browser worker
# with its server and Chromium needs about 3 GB, another worker about 1 GB, and the Java runs and the tool tests about 20 GB.
cpus=$(nproc 2>/dev/null || echo 4)
mem_gb=$(awk '/^MemTotal:/ { print int($2 / 1048576) }' /proc/meminfo 2>/dev/null || echo 16)
clamp() { local v=$1; (( v < $2 )) && v=$2; (( v > $3 )) && v=$3; echo "$v"; }
read -r sized_browser sized_other sized_tools < <(python3 tools/drillkit/drill_plan.py sized --threads "$cpus")
other_workers=${DRILL_OTHER_WORKERS:-$sized_other}
tools_workers=${DRILL_TOOLS_WORKERS:-$sized_tools}
while (( other_workers + 20 > mem_gb && other_workers > 2 )); do other_workers=$(( other_workers - 1 )); done
# the browser lane: (memory available now less the Java verify's 20 GB and 4 GB to spare) divided by one browser worker's budget, at most
# the CPU threads less two and the scratch ports' 12 (TEST_HARNESS.md, "Worker sizing"). The other lane is not reserved: it ends in about
# five minutes, before the browser workers reach their peak; the memory floor (DRILL_MIN_FREE_GB) holds a test back while memory is short.
browser_workers=${DRILL_BROWSER_WORKERS:-$sized_browser}
export DRISHTI_LAKE_CACHE="${DRISHTI_LAKE_CACHE:-$(pwd -P)/$DATA/tmp/lake-cache}"   # the demo lakes, built once per hash (tools/drillkit/lake_cache.py)
# the Java resolver's answers the tools cache (tools/resolved.py): every tool, test and lane the drill starts keeps them in the drill's
# own folder, never in data/tmp/resolved, which the drill checks is left unchanged (data_unchanged)
export DRISHTI_RESOLVED_CACHE="${DRISHTI_RESOLVED_CACHE:-$DRILL_TMP/resolved}"
LANE_LIMIT=${DRILL_LANE_LIMIT:-10800}   # a console lane that runs three hours has hung: it fails the drill instead of blocking it
echo "drill: $cpus CPUs, ${mem_gb} GB: console lanes browser $browser_workers workers$([[ -n ${DRILL_BROWSER_WORKERS:-} ]] && echo ' (DRILL_BROWSER_WORKERS)'), other $other_workers workers$([[ -n ${DRILL_OTHER_WORKERS:-} ]] && echo ' (DRILL_OTHER_WORKERS)'), tools $tools_workers workers each$([[ -n ${DRILL_TOOLS_WORKERS:-} ]] && echo ' (DRILL_TOOLS_WORKERS)')"

# ---- jobs --------------------------------------------------------------------------------------------------------------------
# Each job runs in the background with its own log; watch_jobs waits for a set of them and, at the first failure (unless
# --keep-going), stops the others with everything they started (test servers, browsers, Maven forks) and fails the drill.
# The job runs in a subshell of its own with errexit on and its status read afterwards, never as `job || ...`: bash ignores
# errexit inside anything run on the left of || or &&, so there every command but the last could fail unseen.
declare -A PID RC
start_job() {
  local name=$1 began=$SECONDS; shift
  ( set +e; ( set -e; "$@" ); rc=$?; echo $(( SECONDS - began )) > "$LOGS/$name.secs"; exit $rc ) > "$LOGS/$name.log" 2>&1 &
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
GATE_CONSOLE=(drishti-console/tests/test_docs_*.py drishti-console/tests/test_help.py drishti-console/tests/test_help_links.py
              drishti-console/tests/test_help_configuration.py drishti-console/tests/test_help_developer.py
              drishti-console/tests/test_tools_guide.py)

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
  local checks=(
    "python3 tools/license_headers.py"
    "python3 tools/settings_catalogue.py --check"      # CONFIGURATION.md's every setting: each key has a meaning, every variable indexed, current
    "python3 tools/contracts.py check"                 # every command has a data contract that matches its pack and data
    "python3 tools/contracts.py docs --check"          # the contracts' pages are current (each kind's example: the samples' pages are gone)
    "python3 tools/api_docs.py check-python")          # every public Python function, class and method has a docstring and type hints
  # (tools/test_no_hidden_names.py runs in the tool tests only: its pack-make case needs the server jar, which the gate runs before)
  local gen
  for gen in $(grep -l -- "--check" modules/*/packs/*/tools/make_*.py tools/packgen/*/make*.py 2>/dev/null); do
    checks+=("python3 $gen --check")   # generated pack content is current
  done   # generated pack content is current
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
    timeout --kill-after=30 600 "$PY" -m pytest -q -p no:cacheprovider -m static "$f" > "$out" 2>&1 & pids+=($!); names+=("$f")
  done
  for i in "${!pids[@]}"; do
    wait "${pids[$i]}" && continue
    rc=1
    if [[ ${names[$i]} == console ]]; then echo "drill: FAILED: the console's quick checks ($LOGS/console-checks.txt)" >&2
    else out="$LOGS/checks-$(basename "${names[$i]}" .py).txt"; echo "drill: FAILED: ${names[$i]} (output in $out)" >&2; tail -n 30 "$out" >&2; fi
  done
  return $rc
}

# the console tests of the gate, and in the light drill the docs ones; a test that fails runs once more (tools/drillkit/drill_plan.py)
console_files() {   # name, workers, failed files re-run at a time, then the files: pytest-xdist workers, one file per worker at a time
  local name=$1 workers=$2 reruns=$3; shift 3
  local out="$LOGS/console-$name.txt" rc=0 dist=loadfile serial=() verbose=() parallel=()
  # the browser lane by test: a file's tests stay one group on one worker unless they are marked spread (TEST_HARNESS.md)
  # Lane servers (TEST_HARNESS.md, "Lane servers"): every worker of the lane shares ONE server and console per set-up (tools/lane_servers.py),
  # held by this shell until the lane's end; the tests marked serial (they change server-wide state) run after the parallel run, -n 0, on
  # the same server. -vv: a run killed half way still names every test it started.
  local LANE_MAX_GB="" LANE_MONITOR=""
  if [[ $name == browser ]]; then
    # the lane's ceiling: no test starts while the lane's processes (its monitor's last sample) hold more than this (default 16 GB: drill_plan.py LANE_GB)
    LANE_MAX_GB=${DRILL_BROWSER_MAX_GB:-16}; LANE_MONITOR="$LOGS/monitor-browser.csv"
    dist=loadgroup; verbose=(-vv); parallel=(-m "not serial and not static"); serial=(-m "serial and not static")
    local -x DRISHTI_LANE_DIR="$DRILL_TMP/lane-$name" DRISHTI_LANE_HOLDER_PID=$BASHPID
  fi
  if [[ $name == browser || $name == other ]]; then   # the lanes of the journal and the resume
    export DRILL_LANE="console-$name"; [[ -f "$LOGS/resume-console-$name.jsonl" ]] && export DRILL_RESUME_FILE="$LOGS/resume-console-$name.jsonl"
  fi
  console_run "$@" || rc=$?
  [[ -n ${DRISHTI_LANE_DIR:-} && $name == browser ]] && python3 tools/lane_servers.py stop "$DRISHTI_LANE_DIR"   # the lane's servers, after the re-runs
  return $rc
}
console_run() {   # console_files' run, its serial group and its re-runs (name, workers, reruns, dist, verbose, parallel, serial, out: the caller's)
  local rc=0
  # each file's peak memory against its ceiling (tools/drillkit/drill_memory.py): the other lane enforced; the browser lane recorded only,
  # its Chromium per worker not yet measured against the 2 GB default (memory-console-browser.jsonl is that measurement)
  local MEMORY_ENFORCE=1; [[ $name == browser ]] && MEMORY_ENFORCE=0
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
  (( rc == 5 && RESUME )) && rc=0   # exit 5: nothing left to run, everything passed before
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

# One Java 21 build of the working tree: compiles every module once (Error Prone, Javadoc with doclint, Spotless, the enforcer's
# bytecode rule), packages the jars the console and the tool tests start, and runs only the rule tests. Maven threads build the
# modules side by side; nothing is installed into ~/.m2.
gate_java() {
  set -e
  local rules; rules=$(cd testing/drishti-it/src/test/java && find . -name '*Test.java' -printf '%f\n' | sed 's/\.java$//' | sort | paste -sd, -)
  JAVA_HOME="$JAVA21_HOME" ./mvnw -q -o clean package spotless:check -P api-docs -T "${DRILL_GATE_THREADS:-1C}" \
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
  local gate; gate=" $(python3 "$PLAN" static --kind tools | tr '\n' ' ') "   # the quick file checks: the gate ran them
  for f in "${all[@]}"; do
    [[ $gate == *" $f "* ]] && continue
    case "$f" in
      tools/test_schemapack.py|tools/test_sample_docs.py|tools/test_generators_write_jsonl.py) [[ $1 == b ]] && echo "$f" ;;   # balancing the lanes
      tools/test_*.py) [[ $1 == a ]] && echo "$f" ;;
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
    python -m pytest -q -rfE -p no:cacheprovider -p drill_timings -p drill_memory -n "$tools_workers" --dist loadfile --no-loadscope-reorder "${ordered[@]}" \
    2>&1 | grep -v '^{"at"' || rc=${PIPESTATUS[0]}
  (( rc == 5 )) && [[ -n "${DRILL_RESUME_FILE:-}" ]] && rc=0   # nothing left to run: it passed before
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
  python3 tools/testdata/make_testdata.py --check || rc=1     # the committed test data (data/testdata) is what its generator writes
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
  # outside tools/: the compute worker SDK and its engines (pure Python), and the AWS connectors' tool scripts (botocore's Stubber and
  # an in-memory S3, no AWS account)
  local ex=0   # a resumed lane whose tests all passed before exits 5
  timeout --kill-after=30 600 uv run -q --with pytest python -m pytest -q -p no:cacheprovider -p drill_timings compute/drishti-compute/src/test/python || ex=$?
  (( ex == 5 )) && [[ -n "${DRILL_RESUME_FILE:-}" ]] && ex=0; (( ex == 0 )) || rc=1; ex=0
  timeout --kill-after=30 600 uv run -q --with pytest --with boto3 --with pyarrow --with deltalake python -m pytest -q -p no:cacheprovider -p drill_timings deploy/aws/s3-tables deploy/aws/delta-s3 || ex=$?
  (( ex == 5 )) && [[ -n "${DRILL_RESUME_FILE:-}" ]] && ex=0; (( ex == 0 )) || rc=1
  return $rc
}

# A console lane: its files longest first (the planner's list), then the failed tests once more.
console_lane() {   # name, workers, re-runs at a time
  # a lane never builds a lake: the gate's "lake" step built the ONE shared lake; missing here is a drill fault, said at once
  python3 tools/drillkit/lake_cache.py check >/dev/null || { echo "drill: console $1: the shared lake is missing at the lane's start (the gate's lake step builds it)" >&2; return 1; }
  local name=$1 mon="" rc=0 me=$BASHPID; mapfile -t files < "$LOGS/lane-$1.txt"
  if [[ -s "$LOGS/fix-$name.txt" ]]; then   # a fix drill: the files that failed and those the fix reaches, in the lane's order
    local keep=" $(tr '\n' ' ' < "$LOGS/fix-$name.txt") " f sub=()
    for f in "${files[@]}"; do [[ $keep == *" $f "* ]] && sub+=("$f"); done
    echo "drill: console $name: ${#sub[@]} of ${#files[@]} files (a fix drill)"; files=("${sub[@]}")
  fi
  (( ${#files[@]} )) || { echo "drill: console $name: no files"; return 0; }
  files=(-m "not static" "${files[@]}")        # the quick file checks ran in the gate
  if [[ $name == browser ]]; then   # the lane's processes and memory, sampled every 5 s (tools/drillkit/drill_monitor.py)
    # --under this lane's shell ($me, read before the &: inside it $BASHPID is the monitor's own process, which then counted only itself)
    python3 tools/drillkit/drill_monitor.py watch --out "$LOGS/monitor-browser.csv" --under "$me" & mon=$!
  fi
  console_files "$name" "$2" "$3" "${files[@]}" || rc=$?
  if (( rc != 0 )); then   # the files that failed, for a fix drill (tools/drillkit/drill_lanes.py); none named: the whole lane again
    grep -oE '^(FAILED|ERROR) [^ :]+\.py' "$LOGS/console-$name.txt" 2>/dev/null | awk '{print $2}' | sort -u > "$LOGS/failed-$name.txt" || true
  fi
  if [[ -n $mon ]]; then
    kill "$mon" 2>/dev/null || true; wait "$mon" 2>/dev/null || true
    echo "drill: browser lane memory: $(python3 tools/drillkit/drill_monitor.py summary "$LOGS/monitor-browser.csv")"
    python3 "$PLAN" budget --timings "$LOGS/timings-browser.json" --exceptions tools/drill-budgets.txt --out "$LOGS/budget-browser.txt" || true
  fi
  return $rc
}

# A Java verify in a copy of the committed tree: its own target/ directories, so it can neither clean nor replace the jar the
# console tests run from the working tree, and its own Drishti*net test ports. The copy lives outside the repository (beside it;
# DRISHTI_DRILL_COPY_DIR names another folder): inside it, tests that tell a moved table from its original place would see the
# copy's paths start with the original's. A failed test runs once more (surefire's rerunFailingTestsCount: the console lanes
# share the machine); one that passes the second time is listed as a flake here and in flakes.log, not hidden.
REPO=$(pwd -P)
COPY_BASE="${DRISHTI_DRILL_COPY_DIR:-$(cd .. && pwd -P)/$(basename "$REPO")-drill-copies}"
# the only folder outside the repository the drill writes; it removes only its own copies there (named <lane>.<its pid>.*) and the
# folder itself when empty, and refuses a DRISHTI_DRILL_COPY_DIR whose name does not hold "drill-copies"
[[ "$(basename "$COPY_BASE")" == *drill-copies* ]] || { echo "drill: DRISHTI_DRILL_COPY_DIR=$COPY_BASE is not a copies folder (its name must hold \"drill-copies\")" >&2; exit 2; }
copy_verify() {   # name, JDK, Drishti*net test ports, whether the copy's data/ and config/ are checked; then Maven arguments
  set -e
  local name=$1 jdk=$2 ports=$3 check=$4; shift 4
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
  local wpid=""
  python3 "$REPO/$JOURNAL_PY" java-watch --root "$copy" --lane "$name" & wpid=$!
  DRISHTI_NET_IT_PORTS="$ports" JAVA_HOME="$jdk" ./mvnw -q -o "${goals[@]}" --fail-at-end -Dsurefire.rerunFailingTestsCount=1 "$@" ${DRILL_MVN_ARGS:-} || rc=$?
  # the cases the route-shape tests excused (EXPECTED-RED: a skipped test) and the ones that pass now (NOW GREEN: a cause to remove): in the lane's
  # log, never only in a file the copy's removal deletes (testing/drishti-modules-it RouteShapes.report)
  local rep
  for rep in i9a-expected-red i9a-now-green; do
    [[ -s "testing/drishti-modules-it/target/$rep.txt" ]] && { echo "drill: $name: $rep: $(wc -l < "testing/drishti-modules-it/target/$rep.txt") cases"; sed 's/^/  /' "testing/drishti-modules-it/target/$rep.txt"; }
  done
  if [[ -n "${TIMING_AFTER:-}" ]]; then   # the tests that measure time (tag timing), alone on the machine: once the lanes named have finished
    after 14400 "${TIMING_AFTER[@]}" || true; echo "drill: $name timing tests start at $(date +%T)"
    JAVA_HOME="$jdk" ./mvnw -q -o test-compile surefire:test@timing-budget-tests -Dsurefire.rerunFailingTestsCount=1 ${DRILL_MVN_ARGS:-} || rc=1
  fi
  kill "$wpid" 2>/dev/null || true; wait "$wpid" 2>/dev/null || true
  python3 "$REPO/$JOURNAL_PY" java-scan --root "$copy" --lane "$name" >/dev/null || true
  local flaky
  flaky=$(grep -l -E '<flaky(Failure|Error)' $(find . -path '*/target/surefire-reports/TEST-*.xml' 2>/dev/null) /dev/null 2>/dev/null \
          | sed -E 's|.*/TEST-(.*)\.xml|\1|' | sort -u || true)
  if [[ -n "$flaky" ]]; then
    echo "drill: $name: FLAKY (failed once, passed again):"; printf '  %s\n' $flaky
    { echo "$(date -Iseconds) $name $(git -C "$REPO" log --oneline -1)"; printf '%s\n' $flaky; } >> "$LOGS/flakes.log"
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

# Java 21 in a copy, every test and the containers (Testcontainers), as production runs; its cluster tests on their own ports.
# Java 21 runs beside the browser lane with Docker hidden: containers starting and stopping change the machine's network, and Chromium
# then cancels its requests (ERR_NETWORK_CHANGED). The container tests (@Testcontainers, disabledWithoutDocker) skip here and run
# in the containers lane: its smoke test on the host network beside the browser lane, the Testcontainers tests (java21-docker) only when
# the diff needs them and only once the browser lane has finished (TEST_HARNESS.md rule 8).
java21_verify() {
  export DOCKER_HOST=unix:///nonexistent/drill-java21 TESTCONTAINERS_RYUK_DISABLED=true
  resume_java java21
  # the timing tests (tag timing: a budget on a loaded machine measures the load) are left out of the verify and run once every other
  # lane of this drill has finished, alone (the parent pom's timing-budget-tests; java25 leaves them out too)
  local lane wait=()
  for lane in browser other tools-a tools-b java25 anywhere containers dropin; do
    [[ -n ${RUN_LANE[$lane]:-} ]] && wait+=("$LOGS/$( [[ $lane == browser || $lane == other ]] && echo console- || true )$lane.secs")
  done
  local -a TIMING_AFTER=("${wait[@]}" /dev/null)
  copy_verify java21 "$JAVA21_HOME" 20783,20784,20785 check -P api-docs -Ddrishti.timing.skip=true "${JAVA_RESUME_ARGS[@]}"
}
# The Java 21 verify as two concurrent Maven lanes (DRILL_JAVA_CORE_ARGS, DRILL_JAVA_IT_ARGS: the Maven arguments of each, after its goals,
# DRILL_JAVA_<X>_GOALS, default "clean verify"), each in a copy of its own on test ports of its own, Docker hidden as in java21. java-core
# runs the timing tests at the end, once every other lane has finished (as java21 does); java-it does not.
java_split_verify() {   # lane (java-core or java-it)
  export DOCKER_HOST=unix:///nonexistent/drill-$1 TESTCONTAINERS_RYUK_DISABLED=true
  local lane=$1 args goals ports
  case $lane in
    java-core) args=${DRILL_JAVA_CORE_ARGS:-}; goals=${DRILL_JAVA_CORE_GOALS:-clean verify}; ports=20783,20784,20785 ;;
    java-it)   args=${DRILL_JAVA_IT_ARGS:-};   goals=${DRILL_JAVA_IT_GOALS:-clean verify};   ports=20883,20884,20885 ;;
  esac
  [[ -n $args ]] || { echo "drill: $lane: DRILL_${lane^^} arguments are not set (DRILL_JAVA_CORE_ARGS / DRILL_JAVA_IT_ARGS)" | tr - _ >&2; return 1; }
  resume_java "$lane"
  local -a TIMING_AFTER=()
  if [[ $lane == java-core ]]; then
    local l; for l in browser other tools-a tools-b java-it java25 anywhere containers; do
      [[ -n ${RUN_LANE[$l]:-} ]] && TIMING_AFTER+=("$LOGS/$( [[ $l == browser || $l == other ]] && echo console- || true )$l.secs")
    done
    TIMING_AFTER+=(/dev/null)
  fi
  # shellcheck disable=SC2086 # the arguments are words, as DRILL_MVN_ARGS
  COPY_GOALS="$goals" copy_verify "$lane" "$JAVA21_HOME" "$ports" check -Ddrishti.timing.skip=true $args "${JAVA_RESUME_ARGS[@]}"
}
docker_test_classes() {   # every test class that uses Testcontainers, as Maven's -Dtest list
  grep -rl --include='*Test.java' -e 'org.testcontainers' "$REPO" --exclude-dir=.claude --exclude-dir=target 2>/dev/null \
    | sed -E 's#.*/##; s#\.java$##' | sort -u | paste -sd, -
}
java21_docker() {   # every Testcontainers test: the copy is built at once, its tests start once the browser lane has finished
  local classes; classes=$(docker_test_classes)
  [[ -n "$classes" ]] || { echo "drill: java21-docker: no container tests found" >&2; return 1; }
  local wait=/dev/null; [[ -n ${RUN_LANE[browser]:-} ]] && wait="$LOGS/console-browser.secs"   # no browser lane in this drill: no wait
  JAVA_LIST_LEFT=$classes; resume_java java21-docker "$classes"; classes=$JAVA_LIST_LEFT
  [[ -n "$classes" ]] || { echo "drill: java21-docker: every class passed before"; return 0; }
  COPY_THEN_WAIT="$wait" copy_verify java21-docker "$JAVA21_HOME" 21783,21784,21785 none -Dtest="$classes" -Dsurefire.failIfNoSpecifiedTests=false
}
# The anywhere lane (TEST_HARNESS.md, "The release from another folder"): a release blocker. The gate's server jar and a git archive of HEAD
# unpacked as an install folder, started with tools/drishti.py start server from a different working folder over a small Java-loaded lake: VaR, explain,
# POS, TRD and FORMS answer, three starts in a row, every "resolved paths:" entry absolute and under the install or data folder, and a
# missing required root stops the start at once with its message. About 5 minutes (the lake: cached per hash of its sources).
ANYWHERE_TEST=drishti-console/tests/test_release_from_other_folder.py
release_anywhere() {
  local rc=0
  DRILL_LANE=anywhere DRILL_RESUME_FILE="$LOGS/resume-anywhere.jsonl" PYTHONPATH="$PWD/tools/drillkit${PYTHONPATH:+:$PYTHONPATH}" \
    timeout --kill-after=60 2400 "$PY" -m pytest -q -rfE -p no:cacheprovider -p drill_timings "$ANYWHERE_TEST" || rc=$?
  (( rc == 5 && RESUME )) && rc=0; return $rc   # three server starts of 100-140 s each beside the other lanes, the checks and a lake load
}

# The dropin lane (TEST_HARNESS.md, "The drop-in test"): plug-and-play proven every release against the server jar as built. The sample engine
# JAR (built from drishti-engine at the pin in tools/drillkit/dropin.json) is copied into an unpacked install's lib/engines with its engine file;
# lifecycle, health, stats, suspend and resume, a licence that does not grant its product (ENG-1014), an incompatible engine API (ENG-1002),
# removal (nothing left) and a pack and a connector dropped in the same way. Its result table ends the job log, data/drill/dropin.log. About 10 minutes (six server starts).
release_dropin() {
  timeout --kill-after=60 2400 "$PY" tools/drillkit/dropin.py run   # its stdout is the job log, data/drill/dropin.log: the steps as they pass, then the result table
}

# The containers lane (TEST_HARNESS.md, "The container smoke test"): the images as shipped, built and booted on the host's network beside
# the browser lane (no network change for Chromium): health, the VaR golden through the API, four console pages. Every Testcontainers test
# too (java21_docker) only when the diff since the last release needs it (the Dockerfiles, the JDK, native code, a module with container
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
  if (( full )); then java21_docker & local jd=$!; fi
  "$PY" tools/drillkit/container_smoke.py run || rc=1
  if (( full )); then wait "$jd" || rc=1; else echo "drill: containers: the smoke test only (no Dockerfile, JDK, native or container-test module change since ${DRILL_CONTAINERS_BASE:-origin/main})"; fi
  return $rc
}
# Java 21 is what production runs; Java 25 checks forward compatibility: the whole tree compiles on it (a removed API fails here) and the tests of
# the code the JDK version can change run on it (native maths and memory access, codecs, the store that relies on Unsafe or the Foreign API: the
# lists in tools/drill-java25.txt, "@class" a test class, "module" every test of a module). It starts once 20 GB are free (the memory budget), not after both heavy
# lanes, at lower priority with two test forks. Docker is hidden from it: the container tests ran on 21 and test the brokers, not the JVM.
java25_tests() {   # Maven's -Dtest list
  local line m out=()
  while read -r line; do
    line=${line%%#*}; line=${line//[[:space:]]/}; [[ -n "$line" ]] || continue
    if [[ $line == @* ]]; then out+=("${line#@}"); else
      [[ -d "$line/src/test/java" ]] || { echo "drill: tools/drill-java25.txt names no module $line" >&2; return 1; }
      while read -r m; do out+=("$(basename "$m" .java)"); done < <(find "$line/src/test/java" -name '*Test.java')
    fi
  done < tools/drill-java25.txt
  (( ${#out[@]} > 5 )) || { echo "drill: the Java 25 lane names only ${#out[@]} tests" >&2; return 1; }
  local IFS=,; echo "${out[*]}"
}
java25_verify() {
  # after the browser lane (the memory budget: drill_plan.py budgets), then at most 10 minutes for 20 GB free
  if [[ -n ${RUN_LANE[browser]:-} ]]; then after 5400 "$LOGS/console-browser.secs"; echo "drill: java25: the browser lane has finished"; fi
  python3 "$PLAN" wait-memory --gb 20 --limit "${DRILL_JAVA25_WAIT:-600}"
  echo "drill: java25 starts at $(date +%T)"
  local tests; tests=$(java25_tests)
  export DOCKER_HOST=unix:///nonexistent/drill-java25 TESTCONTAINERS_RYUK_DISABLED=true
  JAVA_LIST_LEFT=$tests; resume_java java25 "$tests"; tests=$JAVA_LIST_LEFT
  [[ -n "$tests" ]] || { echo "drill: java25: every class passed before"; return 0; }
  copy_verify java25 "$JAVA25_HOME" 19783,19784,19785 none -Ddrishti.test.forks=2 -Ddrishti.timing.skip=true -Dtest="$tests" -Dsurefire.failIfNoSpecifiedTests=false
}

# ---- clean-up and the working tree's checks ----------------------------------------------------------------------------------
# Every run cleans up after itself, passed or failed: the temporary folders the tests made in its temporary folder during this run
# (drishti-* and pytest's), never older ones, never the console's static cache; and the console files' durations are kept.
DRILL_MARK=$(mktemp "$DRILL_TMP/drill-mark.XXXXXX")
drill_cleanup() {
  stop_jobs 2>/dev/null || true
  [[ -n "${LIVE_TAIL_PID:-}" ]] && kill "$LIVE_TAIL_PID" 2>/dev/null || true   # the live-failure mirror, by its PID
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
JAVA21_HOME="${JAVA21_HOME:-/usr/lib/jvm/java-21-openjdk-amd64}"
JAVA25_HOME="${JAVA25_HOME:-/usr/lib/jvm/java-25-openjdk-amd64}"
if [[ "$MODE" != docs ]]; then
  [[ -x "$JAVA21_HOME/bin/java" ]] || { echo "drill: no JDK 21 at $JAVA21_HOME (set JAVA21_HOME)" >&2; exit 1; }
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
if [[ "$MODE" != docs ]]; then   # the gate's build placed Drishti Risk's engine JARs: two, and which ones answered is in this log
  mapfile -t engine_jars < <(ls "$REPO"/lib/engines/*.jar 2>/dev/null)
  (( ${#engine_jars[@]} == 2 )) || { echo "drill: pre-check failed: $REPO/lib/engines holds ${#engine_jars[@]} engine JARs, expected 2 (python tools/drishti.py build all)" >&2; exit 1; }
  echo "drill: engine JARs (sha256):"; sha256sum "${engine_jars[@]}" | sed 's/^/  /'
fi
if [[ "$MODE" != docs ]]; then   # the gate's "lake" step: the ONE shared lake built (or found) alone, with the drill's CPU budget, before any lane
  tl=$SECONDS
  DRISHTI_LAKE_BUILD_THREADS="${DRILL_LAKE_THREADS:-$cpus}" python3 tools/drillkit/lake_cache.py shared \
    || { echo "drill: FAILED at the gate's lake step: the shared lake could not be built" >&2; exit 1; }
  stage_done "gate: lake (${DRILL_LAKE_THREADS:-$cpus} threads)" $tl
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
  python3 "$PLAN" lanes --durations "$DURATIONS" --out "$LOGS/lanes" --browser-workers "$browser_workers" --other-workers "$other_workers" \
    --exclude "${GATE_CONSOLE[@]}" "$ANYWHERE_TEST"
  mv "$LOGS/lanes/browser.txt" "$LOGS/lane-browser.txt"; mv "$LOGS/lanes/other.txt" "$LOGS/lane-other.txt"; rmdir "$LOGS/lanes"
  # the lanes: every one (a full drill), those named (--lanes), or those a fix drill needs (--fix: tools/drillkit/drill_lanes.py)
  STATE="$LOGS/lanes-state.json"; HEAD_SHA=$(git rev-parse HEAD); rm -f "$LOGS"/fix-*.txt "$LOGS"/failed-*.txt
  declare -A RUN_LANE
  if (( FIX )); then
    while IFS=$'\t' read -r lane why files; do
      RUN_LANE[$lane]=1; echo "drill: fix drill: lane $lane: $why"
      [[ $files != all ]] && tr ',' '\n' <<< "$files" > "$LOGS/fix-$lane.txt"
    done < <(python3 tools/drillkit/drill_lanes.py fix --state "$STATE")
    (( ${#RUN_LANE[@]} )) || echo "drill: fix drill: every lane passed at an ancestor and nothing since reaches it: the gate alone"
  elif [[ -n $ONLY_LANES ]]; then
    for lane in ${ONLY_LANES//,/ }; do RUN_LANE[$lane]=1; done
  else
    for lane in $(default_lanes); do RUN_LANE[$lane]=1; done
  fi
  # java21 or its split, never both: with DRILL_JAVA_CORE_ARGS / DRILL_JAVA_IT_ARGS set the split runs where java21 would, else java21 where the split would
  if (( JAVA_SPLIT )) && [[ -n ${RUN_LANE[java21]:-} ]]; then unset "RUN_LANE[java21]"; RUN_LANE[java-core]=1; RUN_LANE[java-it]=1; fi
  if (( ! JAVA_SPLIT )) && [[ -n ${RUN_LANE[java-core]:-}${RUN_LANE[java-it]:-} ]]; then unset "RUN_LANE[java-core]" "RUN_LANE[java-it]"; RUN_LANE[java21]=1; fi
  stage2=()
  for lane in console-browser console-other tools-a tools-b anywhere; do resume_list "$lane"; done
  # the test servers' class-data archive, built once from the gate's jar (about 20 s; each server start then about a quarter faster);
  # without it the servers start from the jar as before (tools/drillkit/server_cds.py)
  if [[ -n ${RUN_LANE[browser]:-} ]]; then
    if python3 tools/drillkit/server_cds.py build --out "$DRILL_TMP/server-cds" --java "$JAVA21_HOME/bin/java" >/dev/null; then
      export DRISHTI_TEST_SERVER_CDS="$DRILL_TMP/server-cds"
    else echo "drill: warning: no class-data archive for the test servers: they start from the jar" >&2; fi
  fi
  : > "$LOGS/pageloads.jsonl"                  # each page's load time in the lanes' browser tests (tools/drillkit/pageloads.py)
  : > "$LOGS/snapshots.jsonl"; rm -rf "$LOGS/snapshot-diffs"   # the visual snapshots of the page walk (drishti-console/tests/snapshots.py)
  # a failed browser test is re-run by file, two files at a time (one at a time took 35 minutes for nine files in the 2026-11-11 drill)
  # the lanes start in groups: all at once, or (--staged) the browser lane alone and then the rest, with the tree reset between them
  start_lane() {
    case $1 in
      browser) start_job console-browser console_lane browser "$browser_workers" "${DRILL_BROWSER_RERUNS:-2}" ;;
      other) start_job console-other niced "${LANE_NICE[other]}" console_lane other "$other_workers" 2 ;;
      tools-a) start_job tools-a niced "${LANE_NICE[tools-a]}" tools_lane_a ;;
      tools-b) start_job tools-b niced "${LANE_NICE[tools-b]}" tools_lane_b ;;
      java21) start_job java21 niced "${LANE_NICE[java21]}" java21_verify ;;
      java-core|java-it) start_job "$1" niced "${LANE_NICE[$1]}" java_split_verify "$1" ;;
      containers) start_job containers niced "${LANE_NICE[containers]}" containers ;;
      anywhere) start_job anywhere niced "${LANE_NICE[anywhere]}" release_anywhere ;;
      dropin) start_job dropin niced "${LANE_NICE[dropin]}" release_dropin ;;
      java25)
        if [[ -x "$JAVA25_HOME/bin/java" ]]; then start_job java25 niced "${LANE_NICE[java25]}" java25_verify
        else
          echo "drill: no JDK 25 at $JAVA25_HOME (set JAVA25_HOME): the forward-compatibility run is skipped" >&2
          unset "RUN_LANE[java25]"; echo 0 > "$LOGS/java25.secs"   # java21's timing step waits for this file: a lane that never starts must not stall it
          return 1
        fi ;;
    esac
    stage2+=("$( [[ $1 == browser || $1 == other ]] && echo "console-$1" || echo "$1")")
  }
  selected=(); for lane in "${!RUN_LANE[@]}"; do selected+=("$lane"); done
  print_plan $(printf '%s\n' "${selected[@]}" | sort)
  rc=0; first_group=1
  while IFS= read -r group; do
    [[ -n $group ]] || continue
    (( rc == 0 || KEEP_GOING )) || { echo "drill: staged: not starting $group after a failed stage"; continue; }
    if (( STAGED && ! first_group )); then
      reset=$(tracked_changes)
      if [[ -n $reset ]]; then
        TRACKED_RESET+="$reset"$'\n'; echo "drill: staged: reset these tracked files the last stage changed:" >&2; printf '%s\n' "$reset" | sed 's/^/  /' >&2
        git checkout -q -- . || true
      fi
      left=$(tracked_changes)
      [[ -z $left ]] || { echo "drill: staged: stage '$group' refused, the tree is dirty:" >&2; printf '%s\n' "$left" | sed 's/^/  /' >&2; rc=1; continue; }
    fi
    first_group=0
    group_start=$SECONDS
    stage_jobs=()
    for lane in ${group//,/ }; do
      before=${#stage2[@]}; start_lane "$lane" || true
      (( ${#stage2[@]} > before )) && stage_jobs+=("${stage2[-1]}")
    done
    (( STAGED )) && echo "drill: staged: group $group started"
    (( ${#stage_jobs[@]} == 0 )) || watch_jobs "${stage_jobs[@]}" || rc=1
    (( STAGED )) && echo "drill: staged: group $group done in $(( SECONDS - group_start ))s"
  done < <(python3 tools/drillkit/drill_lanes.py stages $( (( STAGED )) && echo --staged ) "${selected[@]}")
  python3 "$JOURNAL_PY" summary
  if compgen -G "$LOGS/failures/*" >/dev/null; then
    echo "drill: failure folders (screenshots, console errors, server-log tails) in $LOGS/failures:"; ls -1 "$LOGS/failures" | sed 's/^/  /'
  fi
  [[ -s "$LOGS/live-failures.log" ]] && echo "drill: $(grep -c '^FAILED ' "$LOGS/live-failures.log") failure block(s) in $LOGS/live-failures.log"
  # a browser lane that skipped more than the mini-drill's count has run less than it should (a file skipped whole for a missing library
  # still counts here; the pre-check holds the libraries). Raise the number only with the mini-drill's own count in the commit message.
  BROWSER_SKIPPED_MAX=${DRILL_BROWSER_SKIPPED_MAX:-100}
  if [[ -n ${RUN_LANE[browser]:-} ]]; then
    browser_skipped=$(python3 "$JOURNAL_PY" skipped --lane console-browser)
    if (( browser_skipped > BROWSER_SKIPPED_MAX )); then
      echo "drill: FAILED: the browser lane skipped $browser_skipped tests, over $BROWSER_SKIPPED_MAX (grep SKIPPED in $LOGS/console-browser.txt)" >&2; rc=1
    fi
  fi
  # what passed, for the next fix drill: a lane that ran whole and passed, or a console lane that ran whole and failed in some files
  for n in "${stage2[@]}"; do
    lane=${n#console-}
    if [[ ${RC[$n]:-x} == 0 && ! -s "$LOGS/fix-$lane.txt" ]]; then python3 tools/drillkit/drill_lanes.py passed --state "$STATE" --commit "$HEAD_SHA" "$lane"
    elif [[ ${RC[$n]:-x} == 0 ]]; then :   # a fix drill's part of a lane passed: its files are proven, the lane's record stays as it was
    elif [[ ! -s "$LOGS/fix-$lane.txt" ]]; then python3 tools/drillkit/drill_lanes.py failed --state "$STATE" --commit "$HEAD_SHA" --lane "$lane" \
      $( [[ ${RC[$n]} != stopped ]] && cat "$LOGS/failed-$lane.txt" 2>/dev/null )
    fi
  done
  # p95 and median per page, slowest first (reported, never failed: the tests' budget is 10 s)
  # the table stays under the drill's logs (a drill never edits the tree); release prep copies it with --write docs/admin/BENCHMARK.md
  python3 tools/drillkit/pageloads.py "$LOGS/pageloads.jsonl" --top 25 | tee "$LOGS/pageloads.txt" || true
  # the visual snapshots: each changed page (its test failed the lane) and the goldens this commit refreshed (TEST_HARNESS.md)
  python3 drishti-console/tests/snapshots.py "$LOGS/snapshots.jsonl" || true
  refreshed=$(git diff --name-only HEAD~1 HEAD -- drishti-console/tests/snapshots/ 2>/dev/null | cut -d/ -f4 | sort -u | tr '\n' ' ')
  [[ -n $refreshed ]] && echo "drill: visual snapshots refreshed in this commit: $refreshed"
  over_budget
  config_unchanged || rc=1; data_unchanged || rc=1; tracked_unchanged || rc=1
  (( rc == 0 )) || { echo "drill: FAILED (logs in $LOGS/)" >&2; exit 1; }
  stage_done "lanes: ${stage2[*]:-none}" $t
  for n in "${stage2[@]}"; do printf '  %-16s %5ss\n' "$n" "$(cat "$LOGS/$n.secs" 2>/dev/null || echo '?')"; done
  if [[ -s "$LOGS/budget-browser.txt" ]]; then echo "drill: browser files over the per-file budget:"; sed 's/^/  /' "$LOGS/budget-browser.txt"; fi
fi

echo "drill: stages ($MODE mode; console lanes: browser $browser_workers, other $other_workers workers):"; printf '  %s\n' "${STAGES[@]}"; echo "  total $(( SECONDS - T0 ))s"
if [[ $PUSH == 0 ]]; then echo "drill: verified, not pushed: $(git log --oneline -1)"; exit 0; fi

git push -q origin develop
git checkout -q main
git merge -q --ff-only develop
git push -q origin main
git checkout -q develop
echo "drilled ($MODE): $(git log --oneline -1)"
