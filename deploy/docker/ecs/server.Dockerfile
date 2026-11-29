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

# Drishti server image for Amazon ECS with EFS (docs/architecture/AWS_DEPLOYMENT.md section 5). Build from the repository
# root after python tools/drishti.py build all (the jar and the module packages):
#   docker build -f deploy/docker/ecs/server.Dockerfile -t drishti-server-ecs:$(python3 tools/version.py) .
# Java 21 by default; Java 25: --build-arg BASE_IMAGE=eclipse-temurin:25-jre
ARG BASE_IMAGE=eclipse-temurin:21-jre
FROM ${BASE_IMAGE}
# curl: the health check and the task metadata endpoint (the task's ARN for task.lock)
RUN apt-get update && apt-get install -y --no-install-recommends curl && rm -rf /var/lib/apt/lists/* \
 && useradd --system --uid 10001 drishti
WORKDIR /opt/drishti
# the install layout (docs/DEPLOYMENT_AND_QA_GUIDE.md section 1.4): the one server jar in <home>/lib, where every tool finds it
COPY kernel/drishti-server/target/drishti-server-*-exec.jar lib/
# the market-risk and CCR engine JARs (Drishti Risk) and the role Homes ship outside the EFS paths, so a mount never hides them
COPY lib/engines/ lib/engines/
COPY config/homes/ shipped/homes/
COPY config/lenses/ /opt/drishti/config/lenses/
COPY config/ui-kit/ shipped/ui-kit/
# the modules and the distribution files ship in the image (config/ is the node's EFS mount): absolute roots below
COPY modules/*.dmod modules/first-party.yaml shipped/modules/
COPY config/distributions/ shipped/distributions/
COPY deploy/docker/ecs/server-entrypoint.sh bin/entrypoint.sh
COPY deploy/jvm/server-container.args lib/server.args
# the mount points, owned by the user the EFS access points enforce (uid/gid 10001)
RUN chmod 0555 bin/entrypoint.sh && mkdir -p data config sutras && chown drishti:drishti data config sutras
USER drishti
# the root file system is read-only: the site's jars (drishti.lib.path) live on the data volume (EFS), not in <home>/lib/ext
ENV DRISHTI_HOME=/opt/drishti \
    DRISHTI_DATA_DIR=/opt/drishti/data \
    DRISHTI_LIB_PATH=/opt/drishti/data/lib \
    DRISHTI_MODULES_HOME=/opt/drishti/shipped/modules \
    DRISHTI_DISTRIBUTIONS_DIR=/opt/drishti/shipped/distributions \
    DRISHTI_HOMES_DIR=/opt/drishti/shipped/homes \
    DRISHTI_UI_KIT_DIR=/opt/drishti/shipped/ui-kit \
    DRISHTI_CONNECTORS_DIR=/opt/drishti/config/connectors \
    DRISHTI_NET_DIR=/opt/drishti/config/net \
    DRISHTI_AI_DIR=/opt/drishti/config/ai \
    DRISHTI_MCP_DIR=/opt/drishti/config/mcp \
    DRISHTI_BI_DIR=/opt/drishti/config/bi \
    DRISHTI_SUTRAS=/opt/drishti/sutras \
    DRISHTI_PORT=18480 \
    TMPDIR=/opt/drishti/data/tmp/server \
    HOME=/opt/drishti/data/home/server \
    DRISHTI_REQUIRE_EFS=true \
    DRISHTI_HEAP=8g \
    MALLOC_ARENA_MAX=2
EXPOSE 18480
ENTRYPOINT ["/opt/drishti/bin/entrypoint.sh"]
