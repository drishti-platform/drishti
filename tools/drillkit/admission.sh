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

# The drill's admission loop (Fable's i9b drill design; docs/architecture/TEST_HARNESS.md, "Parts and admission").
#
# Sourced by tools/drill.sh, which defines the hooks:
#   run_part PART         the part's work (its tests); its exit code is the part's
#   before_part PART      before a part starts (S2 restarted as var-all before V, the servers stopped before T); non-zero refuses it
#   part_ended PART RC    after a part ends (records, reports)
# admit_parts DIR runs the loop over DIR/selected.txt: every 5 s it reaps ended parts, stops a part that wrote DIR/<part>.abort (3 set-up
# errors in a row, or a server JVM beyond 2 + 3) by its process group, asks tools/drillkit/drill_admit.py what to start or shed, and starts
# each part in a process group of its own (DIR/<part>.pid; DIR/running.tsv: part and group, for the monitor). HEAD, the jar's digest and
# the lake's hash are re-checked at each part's start (DIR/pins.json, written at the gate): a change refuses the part. A part shed is queued behind the others and
# started again when the monitor admits (ADMIT_SHED_MAX times, default 3; only then it ends "shed" and fails). A running part quiet for 20 minutes (tools/drillkit/drill_stall.py)
# is flagged STALLED in the admission line and the live-failures log; nothing is killed. Returns 1 when any part failed. ADMIT_KEEP_GOING=0 stops the running parts at the first failure.
#
# Run directly, it is the loop's dry run (no gate, no servers, no tests: each part sleeps its budget / --scale seconds):
#   bash tools/drillkit/admission.sh --dry [--parts a,b] [--scale N] [--dir DIR] [--ignore-load]
# the monitor runs for real (load, memory, the owner's stack), so the run shows the admission this machine allows now; --ignore-load
# turns its stop rules and the free-memory floor off (a dry run on a machine other work loads).

ADMIT_PY=${ADMIT_PY:-tools/drillkit/drill_admit.py}
ADMIT_PARTS_PY=${ADMIT_PARTS_PY:-tools/drillkit/drill_parts.py}
declare -A ADMIT_PID ADMIT_RC ADMIT_T0

admit_log() { echo "drill: admission $(date +%T): $*"; }

admit_groups() {   # DIR: running.tsv, the running parts and their process groups (the monitor's JVM rule reads it)
  local p out=""
  for p in "${!ADMIT_PID[@]}"; do [[ -n ${ADMIT_RC[$p]:-} ]] || out+="$p"$'\t'"${ADMIT_PID[$p]}"$'\n'; done
  printf '%s' "$out" > "$1/running.tsv.tmp" && mv -f "$1/running.tsv.tmp" "$1/running.tsv"
}

admit_stop_group() {   # pid of a part's process group leader: TERM to the group and to the groups of its descendants (GNU timeout makes its own), KILL what is left after 10 s
  local g=$1 i q gs="$1" todo="$1" next
  while [[ -n $todo ]]; do   # collect first: once the leader dies the children re-parent
    next=""
    for q in $todo; do next+=" $(pgrep -P "$q" 2>/dev/null | tr '\n' ' ')"; done
    todo=$next
    for q in $todo; do gs+=" $(ps -o pgid= -p "$q" 2>/dev/null | tr -d ' ')"; done
  done
  gs=$(printf '%s\n' $gs | sort -un | tr '\n' ' ')
  for q in $gs; do kill -TERM -- "-$q" 2>/dev/null || true; done
  for i in 1 2 3 4 5 6 7 8 9 10; do
    next=""; for q in $gs; do kill -0 -- "-$q" 2>/dev/null && next=1; done
    [[ -n $next ]] || break; sleep 1
  done
  for q in $gs; do kill -KILL -- "-$q" 2>/dev/null || true; done
  wait "$g" 2>/dev/null || true
}

admit_stalls() {   # dir: a running part quiet for 20 minutes (part log, console text and journal lines) is flagged, once, and named: reports only, stops nothing
  local d=$1 p res
  (( SECONDS - ${ADMIT_STALL_AT:--999} >= ${ADMIT_STALL_EVERY:-60} )) || return 0
  ADMIT_STALL_AT=$SECONDS
  for p in "${!ADMIT_PID[@]}"; do
    [[ -n ${ADMIT_RC[$p]:-} ]] && continue
    res=$(python3 "${ADMIT_STALL_PY:-tools/drillkit/drill_stall.py}" check --dir "${ADMIT_LOGS:-$d}" --state "$d/stalls.json" --part "$p" \
      --minutes "${DRILL_STALL_MINUTES:-20}" ${DRILL_LIVE_FAILURES:+--live "$DRILL_LIVE_FAILURES"} 2>/dev/null) || continue
    case $res in
      stalled*) admit_log "$p STALLED: no write to its part log, console text or journal lines for ${res##* } minutes (nothing stopped; see live-failures.log)" ;;
      resumed*) admit_log "$p writes again (no longer stalled)" ;;
    esac
  done
}

admit_end() {   # dir, part, rc: the part's end recorded and reported
  ADMIT_RC[$2]=$3; echo "$3" > "$1/$2.rc"
  admit_log "$2 ended: $3 ($(( SECONDS - ${ADMIT_T0[$2]:-$SECONDS} ))s)"
  declare -F part_ended >/dev/null && part_ended "$2" "$3"
  return 0
}

admit_start() {   # dir, part: pins checked, before_part, then the part in a process group of its own
  local d=$1 p=$2 why
  if [[ -f "$d/pins.json" ]] && ! why=$(python3 "$ADMIT_PARTS_PY" pins check --file "$d/pins.json" 2>&1); then
    admit_log "$p REFUSED: $why"; admit_end "$d" "$p" refused; return 0
  fi
  if declare -F before_part >/dev/null && ! before_part "$p"; then admit_log "$p REFUSED by its set-up"; admit_end "$d" "$p" refused; return 0; fi
  rm -f "$d/$p.abort"
  set -m
  ( set +m; trap - EXIT INT TERM; renice -n "$(python3 "$ADMIT_PARTS_PY" field "$p" nice)" -p $BASHPID >/dev/null; run_part "$p" ) \
    > "${ADMIT_LOGS:-$d}/part-$p.log" 2>&1 < /dev/null &
  ADMIT_PID[$p]=$!
  set +m
  ADMIT_T0[$p]=$SECONDS
  echo "${ADMIT_PID[$p]}" > "$d/$p.pid"
  admit_log "$p started (pid/group ${ADMIT_PID[$p]}; log ${ADMIT_LOGS:-$d}/part-$p.log)"
}

admit_shed() {   # dir, part: stopped by its group and queued again (behind the parts not shed); the ADMIT_SHED_MAX-th time it fails
  local d=$1 p=$2 n
  n=$(( $(cat "$d/$p.shed" 2>/dev/null || echo 0) + 1 )); echo "$n" > "$d/$p.shed"
  admit_log "$p SHED (machine over its stop rule; time $n)"
  admit_stop_group "${ADMIT_PID[$p]}"
  if (( n >= ${ADMIT_SHED_MAX:-3} )); then admit_log "$p given up: shed $n times"; admit_end "$d" "$p" shed
  else admit_log "$p queued again behind the others: it starts when the monitor admits"; unset "ADMIT_PID[$p]"; rm -f "$d/$p.pid"; fi
}

admit_parts() {   # dir: the loop (see the file's head); returns 1 when any part failed
  local d=$1 p rc act what last="" failed=0 stopping=0 decision
  : > "$d/running.tsv"; rm -f "$d/stalls.json"
  while :; do
    for p in "${!ADMIT_PID[@]}"; do
      [[ -n ${ADMIT_RC[$p]:-} ]] && continue
      if [[ -f "$d/$p.abort" ]]; then
        admit_log "$p ABORTED: $(head -1 "$d/$p.abort")"; admit_stop_group "${ADMIT_PID[$p]}"; admit_end "$d" "$p" aborted; failed=1; continue
      fi
      kill -0 "${ADMIT_PID[$p]}" 2>/dev/null && continue
      rc=0; wait "${ADMIT_PID[$p]}" || rc=$?
      admit_end "$d" "$p" "$rc"; (( rc == 0 )) || failed=1
    done
    for p in $(cat "$d/selected.txt"); do [[ ${ADMIT_RC[$p]:-0} =~ ^(0|)$ ]] || failed=1; done
    admit_groups "$d"
    admit_stalls "$d"
    if (( failed && ! ${ADMIT_KEEP_GOING:-1} && ! stopping )); then
      stopping=1; admit_log "a part failed: stopping the others (--keep-going runs them to the end)"
      for p in "${!ADMIT_PID[@]}"; do [[ -n ${ADMIT_RC[$p]:-} ]] || { admit_stop_group "${ADMIT_PID[$p]}"; admit_end "$d" "$p" stopped; }; done
      for p in $(cat "$d/selected.txt"); do [[ -n ${ADMIT_RC[$p]:-} ]] || admit_end "$d" "$p" stopped; done
    fi
    decision=$(python3 "$ADMIT_PY" next --dir "$d" ${ADMIT_IGNORE_MONITOR:+--ignore-monitor}) || { admit_log "drill_admit.py failed: the loop stops"; return 1; }
    while read -r act what; do
      case $act in
        done) admit_groups "$d"; return $failed ;;
        start) admit_start "$d" "$what" ;;
        shed) admit_shed "$d" "$what" ;;
        wait) [[ $what == "$last" ]] || admit_log "waiting: $what"; last=$what ;;
      esac
    done <<< "$decision"
    sleep "${ADMIT_EVERY:-5}"
  done
}

# ---- the dry run --------------------------------------------------------------------------------------------------------------
if [[ "${BASH_SOURCE[0]}" == "$0" ]]; then
  set -uo pipefail
  cd "$(dirname "$0")/../.."
  dry=0 parts="" scale=60 dir=""
  while (( $# )); do
    case $1 in
      --dry) dry=1; shift ;;
      --parts) parts=$2; shift 2 ;;
      --scale) scale=$2; shift 2 ;;
      --dir) dir=$2; shift 2 ;;
      --ignore-load) export ADMIT_IGNORE_MONITOR=1; shift ;;
      *) echo "admission.sh: --dry [--parts a,b] [--scale N] [--dir DIR] [--ignore-load]" >&2; exit 2 ;;
    esac
  done
  (( dry )) || { echo "admission.sh: run directly only with --dry (tools/drill.sh sources it)" >&2; exit 2; }
  # a dry run never touches the live drill's folder (data/drill: part logs, .rc, .pid): its own scratch folder, logs inside it
  own=0; [[ -n "$dir" ]] || { dir=$(mktemp -d "${TMPDIR:-/tmp}/drill-dry-XXXXXX") || exit 2; own=1; }
  case "$(cd "$dir" 2>/dev/null && pwd -P || echo "$dir")" in
    "$(pwd -P)/data/drill"|"$(pwd -P)/data/drill"/part-*) echo "admission.sh: --dir must not be the live drill's folder (data/drill)" >&2; exit 2 ;;
  esac
  rm -rf "$dir"; mkdir -p "$dir"; export ADMIT_LOGS="$dir"
  python3 tools/drillkit/drill_lanes.py parts ${parts//,/ } > "$dir/selected.txt" || exit 2
  python3 tools/drillkit/drill_monitor.py guard --dir "$dir" --out "$dir/monitor.csv" --drill-pid $$ --roots "$dir" & mon=$!
  trap 'kill "$mon" 2>/dev/null; (( own )) && rm -rf "$dir"' EXIT
  run_part() { local s; s=$(( $(python3 "$ADMIT_PARTS_PY" field "$1" budget) / scale )); echo "dry: $1 sleeps ${s}s"; sleep "$s"; }
  admit_log "dry run of $(paste -sd, "$dir/selected.txt") (each part its budget / $scale seconds)"
  t=$SECONDS; admit_parts "$dir"; rc=$?
  admit_log "dry run done in $(( SECONDS - t ))s (exit $rc)"
  exit $rc
fi
