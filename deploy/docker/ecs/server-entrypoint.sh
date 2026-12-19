#!/bin/sh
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

# The Drishti server on ECS (docs/guides/CLUSTER_GUIDE.md › Appendix B. Drishti on AWS: ECS, EFS and S3, section 5.2). Before Java starts:
#   1. every writable path must be a writable EFS (NFS) mount; the root file system is read-only
#   2. one task per node (task.lock)
#   3. the node's real IPv4 address (the task's network interface), never loopback or the wildcard
#   4. on this node's first start only, its Drishti*net files; never overwritten
set -eu
D=/opt/drishti
fail() { echo "drishti-server: $*" >&2; exit 78; }

for p in "$D/data" "$D/config" "$D/sutras"; do
  [ -d "$p" ] && [ -w "$p" ] || fail "$p is not mounted writable (each writable path is an EFS access point at the same path)"
  if [ "${DRISHTI_REQUIRE_EFS:-true}" = true ]; then
    t=$(stat -f -c %T "$p")
    case "$t" in nfs*) ;; *) fail "$p is on '$t', not EFS; DRISHTI_REQUIRE_EFS=false is only for a local check of the image" ;; esac
  fi
done
mkdir -p "$TMPDIR" "$HOME" "$D/data/logs" "$D/data/net"

me=$(curl -fsS --max-time 2 "${ECS_CONTAINER_METADATA_URI_V4:-http://invalid}/task" 2>/dev/null | sed -n 's/.*"TaskARN":"\([^"]*\)".*/\1/p')
me="${me:-$(hostname)}"
lock="$D/data/net/task.lock"
if [ -f "$lock" ] && [ "$(cat "$lock")" != "$me" ] && [ -n "$(find "$lock" -mmin -1)" ]; then
  fail "another task ($(cat "$lock")) is running on this node's folders"
fi
echo "$me" > "$lock"          # touched every gossip interval by the server once CLUSTER_GUIDE.md › Drishti on AWS: ECS, EFS and S3, step A1 lands; until then by start only

ip="${DRISHTI_NODE_IP:-$(hostname -I 2>/dev/null | awk '{print $1}')}"
case "$ip" in ''|127.*|0.0.0.0|::1|localhost) fail "no real IPv4 address for this task (found '$ip'); set DRISHTI_NODE_IP" ;; esac
export DRISHTI_NODE_IP="$ip"
port="${DRISHTI_PORT:-18480}"

net="${DRISHTI_NET_DIR:-$D/config/net}"
if [ -n "${DRISHTI_NODE_ID:-}" ] && [ ! -f "$net/node.yaml" ]; then
  mkdir -p "$net/peers"
  # ${DRISHTI_NODE_IP} and ${DRISHTI_NET_SECRET} stay references: the server resolves them at every start, so a task
  # that comes back with a new address advertises the new one, and the secret never lands on EFS
  cat > "$net/node.yaml" <<EOF
enabled: true
node-id: ${DRISHTI_NODE_ID}
advertise-url: http://\${DRISHTI_NODE_IP}:${port}
secret: \${DRISHTI_NET_SECRET}
EOF
  for seed in $(echo "${DRISHTI_NET_SEEDS:-}" | tr ',' ' '); do
    host=$(echo "$seed" | sed -E 's#^[a-z]+://##; s#[:/].*##')
    name=${host%%.*}
    [ "$name" = "$DRISHTI_NODE_ID" ] && continue          # a seed never lists itself
    [ -f "$net/peers/$name.yaml" ] || echo "url: $seed" > "$net/peers/$name.yaml"
  done
  echo "drishti-server: first start of node $DRISHTI_NODE_ID: wrote $net/node.yaml and its seeds" >&2
fi

# compact object headers (Java 25, JEP 519: about 10% less heap); ZGC is generational only on Java 25 (no flag): 2.9.7, CLUSTER_GUIDE.md 5.5 (PO-8)
set -- -XX:+UseCompactObjectHeaders
# -XX:-UsePerfData: no hsperfdata file in /tmp (the root is read-only); crash files and heap dumps go to EFS
# native memory (CLUSTER_GUIDE.md, Resident memory): two glibc malloc arenas, direct buffers capped, the JDK's per-thread temporary
# direct buffers cached up to 256 KB only, freed native memory given back, native memory tracked (jcmd <pid> VM.native_memory summary).
# Diagnostics of a long run (OPERATIONS_GUIDE.md): heap dump on OutOfMemoryError in data/dumps, a rotated GC log (5 x 20 MB) in data/logs;
# the JVM does not start when the GC log's folder is missing, so both are made first
export MALLOC_ARENA_MAX="${MALLOC_ARENA_MAX:-2}"
# the hot files kept across restarts on the node's disk (PO-10, 2.9.7): bounded by max-disk-gb and the free-space guard
export DRISHTI_VAR_KEEP_HOT_FILES="${DRISHTI_VAR_KEEP_HOT_FILES:-true}" DRISHTI_EXPOSURE_KEEP_HOT_FILES="${DRISHTI_EXPOSURE_KEEP_HOT_FILES:-true}"
mkdir -p "$D/data/logs" "$D/data/dumps/server"
# the stop (CD2, CLUSTER_GUIDE.md section 4.6): on ECS's SIGTERM the server drains itself first (drishti.node.drain.on-stop: forwarded
# work and VaR shards handed over, at most DRISHTI_DRAIN_WAIT, 90 s, inside the task's stopTimeout of 120 s), then shuts down gracefully
# The JVM options: lib/server.args (deploy/jvm/server-container.args, generated from the function drishti.py start server runs); the
# flags after it are this task's (a later flag wins)
# direct memory (docs/architecture/DATA_ARCHITECTURE.md section 3a; INTEGRATION_GUIDE.md section 2.10): the in-memory lake's stores and Arrow's buffers (the compute
# exchange, BI answers as Arrow, Arrow Flight when its engine is on) live there. The image has no Python, so the task definition sets the
# figures tools/lake/memory_caps.py prints (--stores-only, --arrow-only): DRISHTI_LAKE_MEMORY_MB and DRISHTI_ARROW_MB (default 512, the
# exchange's budget; with Flight on, memory_caps.py adds its memory.total-mb). The limit becomes 256 MB plus both (the later flag wins), and
# Arrow's own cap (-Ddrishti.arrow.max-bytes) its share; Health turns red when short
ARROW_MB="${DRISHTI_ARROW_MB:-512}"
DIRECT="-XX:MaxDirectMemorySize=256m"
if [ "$((${DRISHTI_LAKE_MEMORY_MB:-0} + ARROW_MB))" -gt 0 ] 2>/dev/null; then
  DIRECT="$DIRECT -XX:MaxDirectMemorySize=$((256 + ${DRISHTI_LAKE_MEMORY_MB:-0} + ARROW_MB))m -Ddrishti.arrow.max-bytes=$((ARROW_MB * 1048576))"
fi
# the one server jar of the install (<home>/lib), as every tool finds it
JAR=$(ls "$D"/lib/drishti-server-*-exec.jar 2>/dev/null | head -1)
[ -n "$JAR" ] || fail "no drishti-server-*-exec.jar in $D/lib (the image is built after the jar: see deploy/docker/ecs/server.Dockerfile)"
# shellcheck disable=SC2086
exec java @"$D/lib/server.args" "$@" -Xmx"${DRISHTI_HEAP:-8g}" -XX:-UsePerfData $DIRECT \
  -Djava.io.tmpdir="$TMPDIR" -Duser.home="$HOME" -XX:ErrorFile="$D/data/logs/hs_err_pid%p.log" \
  -jar "$JAR"
