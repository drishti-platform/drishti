<!--
  Project Drishti · Any data. Any domain. One grammar.

  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
  All rights reserved.

  PROPRIETARY AND CONFIDENTIAL.

  This file is the confidential and proprietary property of Ashutosh Sinha.
  Unauthorised copying, use, modification, distribution or disclosure of this
  file, via any medium, is strictly prohibited except with the express prior
  written permission of the copyright holder.

  See the LICENSE file in the root of this repository for the full terms.
-->
# Third-party notices

Drishti is proprietary. It bundles or builds with these third-party components under their own licences:

| Component | Licence |
|---|---|
| Maven Wrapper (`mvnw`, `mvnw.cmd`, `.mvn/wrapper`) | Apache-2.0 |
| Spring Boot, Spring Framework | Apache-2.0 |
| Jackson | Apache-2.0 |
| Jakarta Mail API and Eclipse Angus Mail (SMTP client, via `spring-boot-starter-mail`) | EPL-2.0 / GPL-2.0 with Classpath Exception / EDL-1.0 |
| GreenMail (tests only: an in-process SMTP server) | Apache-2.0 |
| Caffeine | Apache-2.0 |
| JCTools | Apache-2.0 |
| HdrHistogram | BSD-2-Clause / CC0 |
| Bootstrap, Bootstrap Icons (console, vendored) | MIT |
| Apache ECharts and ECharts GL (console, inside the vendored Drishti Elements) | Apache-2.0 / BSD-3-Clause |
| Natural Earth 110m country boundaries (console, inside the vendored Drishti Elements, for the map visual; simplified) | Public domain |
| Natural Earth 10m admin-1 states and provinces (console, inside the vendored Drishti Elements, per country for the maps' regions; simplified by its own tools/maps/build_regions.py) | Public domain |
| FastAPI, Starlette, Jinja2, Uvicorn, httpx, PyYAML (console) | MIT / BSD |
| CodeMirror 5 and its Python mode (console, inside the vendored Drishti Elements) | MIT |
| Apache Arrow JS (console, inside the vendored Drishti Elements) and `arrow-format` with flatbuffers-java (server, Arrow IPC messages) | Apache-2.0 |
| Pyodide (console, Calc; installed by `python tools/drishti.py calc install`, not in the repository) | MPL-2.0 |
| CPython, numpy, pandas, scipy, statsmodels, matplotlib and their dependencies (inside Pyodide) | PSF-2.0, BSD-3-Clause, BSD-3-Clause, BSD-3-Clause, BSD-3-Clause, PSF-based (matplotlib); see each package |
| Delta Kernel, Apache Parquet (parquet-java), snappy-java, AWS SDK for Java 2.x and Apache HttpClient 5 (the Delta connector and its native engine, `drishti-deltalake`) | Apache-2.0 |
| zstd-jni (Parquet pages compressed with ZSTD) | BSD-2-Clause |
| JavaCPP and its OpenBLAS preset (`org.bytedeco:javacpp`, `org.bytedeco:openblas`, the `linux-x86_64` and `windows-x86_64` builds; BLAS in `drishti-compute`) | Apache-2.0 (JavaCPP, used under it; also offered under GPL-2.0 with the Classpath Exception) |
| OpenBLAS 0.3.26 (inside the JavaCPP preset's jars) | BSD-3-Clause |
| libgfortran, libquadmath, libgcc_s (GCC runtime libraries inside the OpenBLAS preset's jars) | GPL-3.0 with the GCC Runtime Library Exception; libquadmath LGPL-2.1 |
| Apache Avro (decodes Schema Registry messages in the Kafka connector, `drishti-plugin-kafka`), with Apache Commons Compress | Apache-2.0 |
| PostgreSQL JDBC driver (pgjdbc; the Drishti database and the `jdbc` connector) | BSD-2-Clause |
| Apache Hadoop client (`hadoop-client-api`, `hadoop-client-runtime`; the Delta and Iceberg connectors' library engines) and Apache Iceberg Java (`drishti-plugin-lake`) | Apache-2.0 |
| RocksDB (`rocksdbjni`; the disk caches and the message connectors' state store, in `drishti-common`) | Apache-2.0 / GPL-2.0 (dual; used under Apache-2.0) |
| Apache Kafka client (`kafka-clients`, `drishti-plugin-kafka`) | Apache-2.0 |
| Apache ActiveMQ client (`activemq-client`, `drishti-plugin-activemq`) | Apache-2.0 |
| Jakarta Messaging API (`jakarta.jms-api`, with the ActiveMQ client) | EPL-2.0 / GPL-2.0 with Classpath Exception |
| RabbitMQ Java client (`amqp-client`, `drishti-plugin-rabbitmq`) | Apache-2.0 / MPL-2.0 / GPL-2.0 (triple; used under Apache-2.0) |
| MongoDB Java driver, sync (`mongodb-driver-sync`, `drishti-plugin-mongodb`) | Apache-2.0 |
| Lettuce (`lettuce-core`, `drishti-plugin-redis`) | MIT |
| DuckDB JDBC driver (`duckdb_jdbc`, with DuckDB's native library inside, `drishti-plugin-duckdb`) | MIT |
| Aerospike Java client (`aerospike-client-jdk21`, `lake-aerospike`) | Apache-2.0 |
| Apache Cassandra Java driver (`java-driver-core`, `drishti-plugin-cassandra`) | Apache-2.0 |

## Data bundled in the `world-economy` pack

This pack (which took over the former `economics` and `politics-society` packs) carries published public data (normalised by `tools/realdata`, refreshed with `python3 tools/realdata/realdata.py all`). Every document shows its source,
dataset, retrieval date and licence in its *Data source and licence* panel. Details and the refresh procedure: [docs/guides/WORLD_DATA_GUIDE.md](docs/guides/WORLD_DATA_GUIDE.md#the-world-economy-data-in-detail).

| Data | Licence and attribution |
|---|---|
| World Bank, World Development Indicators and Worldwide Governance Indicators (API source 2 and 3) | CC BY 4.0. "The World Bank: World Development Indicators / Worldwide Governance Indicators (CC BY 4.0)." |
| IMF, World Economic Outlook (DataMapper API), October 2026 edition | IMF Copyright and Terms of Use (https://www.imf.org/en/About/copyright-and-terms): reuse with attribution, changes stated; commercial reuse needs the IMF's permission. "Source: International Monetary Fund, World Economic Outlook database." |
| UNDP, Human Development Report 2025, Human Development Index time series | CC BY 3.0 IGO. "UNDP, Human Development Report 2025 data (CC BY 3.0 IGO)." |
| CIA, The World Factbook, through the factbook.json mirror (github.com/factbook/factbook.json) | Public domain (U.S. Government work); the mirror is CC0 1.0. "Central Intelligence Agency, The World Factbook (public domain)." |

## Sample and test data from public sources

The repository carries three captured data sets from third-party sources. They are sample and test data for demonstrations and automated tests, not a data product. They are snapshots: they are not updated by the running system. The terms of use of each source apply to its data, and anyone who uses a data set is responsible for meeting them.

| Data set | What it is | Where it sits | Source | Snapshot date |
|---|---|---|---|---|
| IMF World Economic Outlook | Forecasts for 192 economies (2015 to 2031) and the IMF-derived columns of the economy, fiscal-position and macro-indicator kinds | `data/testdata/world-economy/` (kinds `economic-forecast`, `economy`, `fiscal-position`, `macro-indicator`); a two-record sample of each kind in `modules/external_data/packs/world-economy/samples/` | International Monetary Fund, World Economic Outlook, October 2026 edition (DataMapper). Terms: https://www.imf.org/en/About/copyright-and-terms | 2026-11-27 |
| Yahoo Finance quotes | Quotes and one year of daily price bars for 20 US tickers | `data/testdata/news-and-markets/quote/` | Yahoo Finance | 2026-11-27 |
| Google News headlines | 71 headline sets (title, source, link) | `data/testdata/news-and-markets/news/` | Google News. The headlines belong to their publishers | 2026-11-27 |

The data is changed from the source: columns are renamed, units normalised and values rounded; the values are not corrected or complemented. Each document in the console shows its source in its *Data source and licence* panel. The data sets are listed with their capture time in `data/testdata/testdata.yaml`.

### Refreshing or removing

- IMF World Economic Outlook: `python3 tools/drishti.py feed run world-economy --snapshot --internal-ok` refreshes the snapshot (the feed is `config/feeds/world-economy.yaml`). `python3 tools/drishti.py feed run world-economy -- --no-imf` builds the pack without any IMF data. To remove it, delete the four IMF-bearing kind folders named above and the `economic-forecast` sample, and drop their entries from `data/testdata/testdata.yaml`.
- Yahoo Finance quotes and Google News headlines: `python3 tools/drishti.py feed run news-and-markets --snapshot` refreshes the snapshot (the feed is `config/feeds/news-and-markets.yaml`). To remove them, delete `data/testdata/news-and-markets/quote/` and `data/testdata/news-and-markets/news/` and their entries in `data/testdata/testdata.yaml`.

The server never fetches these sources: a person runs their feeds, which are switched off as shipped. Details per pack: [docs/guides/WORLD_DATA_GUIDE.md](docs/guides/WORLD_DATA_GUIDE.md).
