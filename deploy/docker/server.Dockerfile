# Drishti server image. Build from the repository root after python tools/drishti.py build all (the jar and the module packages):
#   docker build -f deploy/docker/server.Dockerfile -t drishti-server:$(python3 tools/version.py) .
# Production runs Java 21 (the default); Java 25 is also supported: --build-arg BASE_IMAGE=eclipse-temurin:25-jre
ARG BASE_IMAGE=eclipse-temurin:21-jre
FROM ${BASE_IMAGE}
RUN useradd --system --uid 10001 drishti
WORKDIR /opt/drishti
# the install layout (docs/DEPLOYMENT_AND_QA_GUIDE.md section 1.4): the one server jar in <home>/lib, where every tool finds it
COPY kernel/drishti-server/target/drishti-server-*-exec.jar lib/
COPY lib/engines/ lib/engines/
COPY config/homes/ config/homes/
COPY config/lenses/ /opt/drishti/config/lenses/
COPY config/ui-kit/ config/ui-kit/
COPY config/alerts/ config/alerts/
# the launch roots (docs/admin/CONFIGURATION.md, "Launch roots"): the modules (their packs, connectors, engines) and the configuration
# the server reads at start, at the absolute paths the ENV below names; the server never takes a root from its working folder
COPY modules/*.dmod modules/first-party.yaml modules/
COPY config/distributions/ config/distributions/
COPY config/engines/ config/engines/
COPY config/lakes/ config/lakes/
COPY config/modules/ config/modules/
COPY config/store/ config/store/
COPY deploy/jvm/server-container.args /opt/drishti/lib/server.args
# the server's temp base (<data dir>/tmp/server), made here so the JVM's temp folder exists from its first start
RUN mkdir -p /opt/drishti/data/tmp/server && chown -R drishti /opt/drishti/data
USER drishti
EXPOSE 18480
# -Djava.io.tmpdir: DuckDB, RocksDB and CatBoost unpack their native libraries into the JVM's startup temp folder (only the command
# line moves it); the server removes stale copies from its temp base at start, so a killed container leaves nothing in /tmp
# native memory (PERFORMANCE.md, Resident memory): two glibc malloc arenas, direct buffers capped, the JDK's per-thread temporary direct
# buffers cached up to 256 KB only, freed native memory given back, native memory tracked; a heap dump on OutOfMemoryError in data/dumps
# the image is immutable and its install folder root-owned: the site's jars (drishti.lib.path) live on the data volume, not in <home>/lib/ext
ENV DRISHTI_HOME=/opt/drishti \
    DRISHTI_DATA_DIR=/opt/drishti/data \
    DRISHTI_MODULES_HOME=/opt/drishti/modules \
    DRISHTI_LIB_PATH=/opt/drishti/data/lib \
    MALLOC_ARENA_MAX=2 \
    DRISHTI_VAR_KEEP_HOT_FILES=true \
    DRISHTI_EXPOSURE_KEEP_HOT_FILES=true
# the hot files are kept across restarts (PO-10, 2.9.7): the disk is bounded (drishti.var.tier.max-disk-gb, the free-space guard)
# the container's health is liveness (a restart decision); readiness (CD1: DOWN while a date opens or a shard builds, OUT_OF_SERVICE while
# drained) is for routing: load balancers and the rolling upgrade runner (CLUSTER_DEPLOYMENT.md section 9.1)
HEALTHCHECK --interval=15s --timeout=3s CMD wget -qO- http://localhost:18480/actuator/health/liveness || exit 1
# -XX:+UseCompactObjectHeaders exists from Java 25 (Java 21 refuses to start with it), so the entrypoint adds it only there; the rotated
# GC log (5 x 20 MB) goes to data/logs, made first (the data folder is a volume, and the JVM does not start when the log's folder is missing);
# The server drains itself on docker stop (CD2, drishti.node.drain.on-stop: forwarded work and shards handed over, at most DRISHTI_DRAIN_WAIT; give it time: docker stop -t 120), then Java stops. The JVM options are the generated deploy/jvm/server-container.args.
# The in-memory lake (docs/architecture/DATA_ARCHITECTURE.md section 3a): with memory stores, set DRISHTI_LAKE_MEMORY_MB to their max-mb added up: the
# command line then raises the direct-memory limit to 256 MB plus that (a later flag wins over server.args); Health turns red when short
ENTRYPOINT ["sh", "-c", "mkdir -p /opt/drishti/data/logs /opt/drishti/data/dumps/server /opt/drishti/data/tmp/server; v=$(java -XshowSettings:properties -version 2>&1 | sed -n 's/.*java.specification.version = //p'); if [ \"$v\" -ge 25 ]; then set -- -XX:+UseCompactObjectHeaders; else set -- -XX:+ZGenerational; fi; if [ \"${DRISHTI_LAKE_MEMORY_MB:-0}\" -gt 0 ] 2>/dev/null; then set -- \"$@\" -XX:MaxDirectMemorySize=$((256 + DRISHTI_LAKE_MEMORY_MB))m; fi; exec java @/opt/drishti/lib/server.args \"$@\" -jar /opt/drishti/lib/drishti-server-*-exec.jar"]
