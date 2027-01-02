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

# Drishti console image for Amazon ECS with EFS, a separate container from the server (docs/architecture/AWS_DEPLOYMENT.md
# section 6). Build from the repository root:
#   docker build -f deploy/docker/ecs/console.Dockerfile -t drishti-console-ecs:$(python3 tools/version.py) .
# Calc's Python runtime (Pyodide) is fetched in the first stage (pinned, SHA-256 checked), so a running console needs no
# internet; the stage sees only tools/calcruntime.py, the javacmd.py it starts with and the vendored libraries, so a console change does not fetch it again.
FROM python:3.13-slim AS pyodide
WORKDIR /src
COPY tools/calcruntime.py tools/javacmd.py tools/
# calcruntime.py installs through the pinned Elements' installer
COPY vendor/drishti-elements/ vendor/drishti-elements/
COPY drishti-console/web/static/vendor/ drishti-console/web/static/vendor/
RUN python tools/calcruntime.py && rm -rf /root/.cache/drishti

FROM python:3.13-slim
RUN useradd --system --uid 10001 drishti
WORKDIR /opt/drishti/console
COPY drishti-console/requirements.txt .
# requirements.txt takes drishti-lake and drishti-client from --find-links ../lib/wheels (no public registry): the wheels the build made
COPY lib/wheels/ /opt/drishti/lib/wheels/
# Drishti's own wheels first, offline and without dependencies (the files requirements.txt pins): pip then asks no package index for their names,
# which no index holds. Only the third-party libraries come from an index.
RUN set -e; for w in $(sed -n 's/^\(drishti-[a-z]*\)==\([^ ]*\).*/\1-\2/p' requirements.txt | sed 's/^drishti-/drishti_/'); do \
      pip install --no-cache-dir --no-index --no-deps "/opt/drishti/lib/wheels/$w-py3-none-any.whl"; done
RUN pip install --no-cache-dir -r requirements.txt
COPY drishti-console/ .
COPY --from=pyodide /src/drishti-console/web/static/vendor/pyodide/ web/static/vendor/pyodide/
# the help centre renders the repository's documents
COPY docs/ /opt/drishti/docs/
# the Elements pin: the console reads exactly one version folder under <install>/vendor/drishti-elements (core/elements_pin.py)
COPY vendor/drishti-elements/ /opt/drishti/vendor/drishti-elements/
COPY config/lenses/ /opt/drishti/config/lenses/
COPY config/distributions/ /opt/drishti/config/distributions/
COPY config/profiles/profile-names.json /opt/drishti/config/profiles/profile-names.json
COPY tools/packbundle.py /opt/drishti/tools/packbundle.py
# the start script checks its libraries with these two and the pins of our two wheels (run_drishti_web.py)
COPY tools/sdkwheel.py /opt/drishti/tools/sdkwheel.py
COPY tools/wheelpin.py /opt/drishti/tools/wheelpin.py
COPY lib/api-wheel.pin /opt/drishti/lib/api-wheel.pin
COPY lib/lake-wheel.pin /opt/drishti/lib/lake-wheel.pin
COPY .mvn/maven.config /opt/drishti/.mvn/maven.config
COPY LICENSE CHANGELOG.md RELEASE_NOTES.md THIRD-PARTY-NOTICES.md HOW_IT_FITS.md /opt/drishti/
COPY deploy/docker/ecs/console-entrypoint.sh /opt/drishti/bin/entrypoint.sh
# compiled once here, so the read-only root never needs __pycache__ written at run time
RUN python -m compileall -q /opt/drishti/console && chmod 0555 /opt/drishti/bin/entrypoint.sh \
 && mkdir -p /opt/drishti/data /opt/drishti/config /opt/drishti/sutras \
 && chown drishti:drishti /opt/drishti/data /opt/drishti/config /opt/drishti/sutras
USER drishti
ENV DRISHTI_DATA_DIR=/opt/drishti/data \
    DRISHTI_AI_DIR=/opt/drishti/config/ai \
    DRISHTI_MCP_DIR=/opt/drishti/config/mcp \
    DRISHTI_CONSOLE_DATA_DIR=/opt/drishti/data/console \
    DRISHTI_CONSOLE_TMP_DIR=/opt/drishti/data/tmp/console \
    TMPDIR=/opt/drishti/data/tmp/console \
    HOME=/opt/drishti/data/home/console \
    PYTHONDONTWRITEBYTECODE=1 \
    DRISHTI_CONSOLE_HOST=0.0.0.0 \
    DRISHTI_CONSOLE_PORT=17480 \
    DRISHTI_REQUIRE_EFS=true
EXPOSE 17480
ENTRYPOINT ["/opt/drishti/bin/entrypoint.sh"]
