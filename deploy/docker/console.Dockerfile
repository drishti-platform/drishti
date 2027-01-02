# Drishti console image (all front-end assets are vendored; no network needed at runtime).
#   docker build -f deploy/docker/console.Dockerfile -t drishti-console:$(python3 tools/version.py) .
#
# Calc's Python runtime (Pyodide) is not in git: the first stage installs it with tools/calcruntime.py (drishti.py calc install; a pinned
# release, its SHA-256 checked), so the image serves it and a running console needs no internet. A runtime already
# installed in the build context (drishti-console/web/static/vendor/pyodide/, same version) is used as it is, so an offline
# build works too.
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
# requirements.txt takes drishti-lake from --find-links ../lib/wheels (no public registry): the wheel the build made (lib/wheels, lib/lake-wheel.pin)
COPY lib/wheels/ /opt/drishti/lib/wheels/
# Drishti's own wheels first, offline and without dependencies (the files requirements.txt pins): pip then asks no package index for their names,
# which no index holds. Only the third-party libraries come from an index.
RUN set -e; for w in $(sed -n 's/^\(drishti-[a-z]*\)==\([^ ]*\).*/\1-\2/p' requirements.txt | sed 's/^drishti-/drishti_/'); do \
      pip install --no-cache-dir --no-index --no-deps "/opt/drishti/lib/wheels/$w-py3-none-any.whl"; done
RUN pip install --no-cache-dir -r requirements.txt
COPY drishti-console/ .
COPY --from=pyodide /src/drishti-console/web/static/vendor/pyodide/ web/static/vendor/pyodide/
# The help centre renders the repository's documents, so they ship with the console.
COPY docs/ /opt/drishti/docs/
# the Elements pin: the console reads exactly one version folder under <install>/vendor/drishti-elements (core/elements_pin.py)
COPY vendor/drishti-elements/ /opt/drishti/vendor/drishti-elements/
COPY config/lenses/ /opt/drishti/config/lenses/
COPY config/distributions/ /opt/drishti/config/distributions/
COPY config/profiles/profile-names.json /opt/drishti/config/profiles/profile-names.json
# Build -> New pack makes its bundle with the same module as `drishti.py pack bundle` (builder.tools_dir, ../tools from the console).
COPY tools/packbundle.py /opt/drishti/tools/packbundle.py
# the start script checks its libraries with these two and the pins of our two wheels (run_drishti_web.py)
COPY tools/sdkwheel.py /opt/drishti/tools/sdkwheel.py
COPY tools/wheelpin.py /opt/drishti/tools/wheelpin.py
COPY lib/api-wheel.pin /opt/drishti/lib/api-wheel.pin
COPY lib/lake-wheel.pin /opt/drishti/lib/lake-wheel.pin
COPY .mvn/maven.config /opt/drishti/.mvn/maven.config
COPY LICENSE CHANGELOG.md RELEASE_NOTES.md THIRD-PARTY-NOTICES.md HOW_IT_FITS.md /opt/drishti/
# the console writes under the data folder (<repo>/data: /opt/drishti/data), its temp folder first: the one folder it may write
RUN mkdir -p /opt/drishti/data/tmp && chown -R drishti /opt/drishti/data
USER drishti
EXPOSE 17480
ENV DRISHTI_CONSOLE_HOST=0.0.0.0
HEALTHCHECK --interval=15s --timeout=3s CMD python -c "import urllib.request;urllib.request.urlopen('http://localhost:17480/healthz')" || exit 1
ENTRYPOINT ["python", "run_drishti_web.py"]
