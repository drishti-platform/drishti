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
<!-- help
kind: tutorial
track: data
minutes: 10
level: intermediate
-->
# Tutorial 17 · Data out: from a token to a pandas DataFrame

In this tutorial you turn Arrow Flight on, make a token that may read data, read a kind of the `world-economy` pack into pandas, and see your
reads on Admin → Data out. Each step shows the UI, the command line and the code. The reference is
[INTEGRATION_GUIDE.md](../guides/INTEGRATION_GUIDE.md): every request form, its schema, its errors and the scopes it needs.

## Time to complete

About 15 minutes.

## Before you start

- The server and console running on the demo lake ([tutorial 1, Part A](01-first-15-minutes.md#step-2--start-the-server-and-the-console-with-sign-in-on)) with the `world-economy` pack on (the default).
- Python 3.13 with `pyarrow` and `pandas`.
- The server's certificate and its CA as PEM files (a test PKI is fine on your own machine).

## What you will learn

- how Arrow Flight is turned on (the engine file, Admin → Engines) and where Admin → Data out shows it;
- how a token with the `data:read` scope is made, and that Flight reads as the person the token belongs to;
- how a kind arrives in pandas, filtered on the server;
- what administrators see of every read.

## Step 1 · Turn Flight on

**In the UI.** Admin → Engines → Arrow Flight → On, with a reason; restart the server.

**From the command line.** `drishti.py admin engines on flight --reason "notebooks"` is the same change, and `admin engines show flight` reads the row back. The engines endpoint is
for an administrator signed in, never for a personal token (see below), so run the change on the page, or edit the file and restart:

**The YAML.** `config/engines/flight.yaml`, the keys under `drishti.engines.flight` ([CONFIGURATION.md](../admin/CONFIGURATION.md), the `drishti.engines.flight.*` rows):

```yaml
drishti:
  engines:
    flight:
      enabled: true                  # off as shipped (DRISHTI_FLIGHT_ENABLED); a restart opens the port
      port: 18815                    # DRISHTI_FLIGHT_PORT
      tls:                           # TLS is always on
        certificate: ${drishti.config.dir}/tls/server.pem
        private-key: ${drishti.config.dir}/tls/server.key
```

Check: Admin → Data out shows the port (18815 as shipped) and TLS.

![Admin, Engines: Arrow Flight on](img/t35/01-flight-on.jpg)

The row first says *restart needed* (the port opens at start). Turning an engine on is an administrator's change made signed in
(Admin → Engines); an API token is refused: `403 DRS-5002: API tokens may not call this endpoint`.

**You should see** Admin → Data out say *Running* with the port and TLS, and the server's log one line naming the Flight port.

## Step 2 · Make a token with data:read

**In the UI.** My account → API tokens → name "notebook", 30 days, scope **data:read** → Create; copy the `drk_…` token.

![My account, API tokens: the token notebook with its scope data:read, without its secret](img/t35/02-token.jpg)

**From the command line.** A token cannot make tokens: the first one is always made signed in, on My account. The same call with a token is refused (`POST /api/v1/me/tokens` is the route the page uses):

```bash
curl -s -X POST -H "Authorization: Bearer $DRISHTI_TOKEN" -H "Content-Type: application/json" \
  -d '{"name": "notebook", "days": 30, "scopes": ["data:read"]}' https://localhost:18480/api/v1/me/tokens
```

```text
{"title":"forbidden","status":403,"code":"DRS-5002","detail":"API tokens may not call this endpoint"}
```

**You should see** the secret shown once under **Create token**; after a reload, My account → API tokens lists the token with *Can: data:read*
and its expiry, without its secret. Keep the secret in a file (`DRISHTI_TOKEN_FILE`) or `DRISHTI_TOKEN`.

**The YAML.** None: a token is made through the page or the API and is kept by the server, never in a file.

## Step 3 · Who am I

**In the UI.** None: this step is a client of Flight, run in a notebook or a Python session. **The YAML:** none; it only reads.

**From the command line.** The one-file client (the `drishti-api` repository beside this one) is also a program:

```bash
python3 drishti-api/python/drishti_flight.py --url grpc+tls://<this machine's address>:18815 --token "$DRISHTI_TOKEN" --ca ca.pem whoami
```

(`--help` of that file lists its sub-commands; the sub-command names are in [INTEGRATION_GUIDE.md section 2.14.7.1](../guides/INTEGRATION_GUIDE.md#21471-python).) The same in Python:

```python
from drishti_flight import Flight
f = Flight("grpc+tls://<your real IP>:18815", token="drk_…", ca="ca.pem")
f.whoami()
f.catalogue()[:5]
```

The one-file client is `drishti-api/python/drishti_flight.py`.

**You should see** `whoami()` name you, your roles and the token's scopes with the limits of a read, and the catalogue's first entries: the
kinds, models and measures you may read.

## Step 4 · A kind in pandas

**In the UI.** The Data view's filter lines are the same lines as `where` below. **The YAML:** none; it only reads.

**From the command line.**

```bash
python3 drishti-api/python/drishti_flight.py --url grpc+tls://<this machine's address>:18815 --token "$DRISHTI_TOKEN" --ca ca.pem \
    kind economy --paths NAME,GDP_USD_BN --where "REGION_NAME = Latin America & Caribbean" > economies.csv
```

You should see a CSV with a header line and one row per economy of that region. The same in pandas:

```python
tbl = f.kind("economy", paths=["ECONOMY_ID", "NAME", "REGION_NAME", "GDP_USD_BN", "GROWTH", "INFLATION"])   # an Arrow table
df = tbl.to_pandas()
df.sort_values("GDP_USD_BN", ascending=False).head(10)
```

`where` lines are the Data view's filter lines, applied on the server so that only the rows asked for are read:

```python
f.kind("economy", paths=["NAME", "GROWTH"], where=["REGION_NAME = Latin America & Caribbean"]).to_pandas()
```

**You should see** one row per economy, the columns you named and the ten largest economies sorted by GDP; with the `where` line only the
economies of that region. The read is yours: your entitlements, row rules and masks apply, and a masked column is left out of the answer.

## Step 5 · Admin → Data out

**From the command line.** None for this page; the audit keeps every read for good ([INTEGRATION_GUIDE.md](../guides/INTEGRATION_GUIDE.md)). **The YAML:** `drishti.engines.flight.readers-hours` (24) sets how long finished reads are listed.

**In the UI.** Open Admin → Data out: your live reads with their rows and bytes and, below, the last day's readers (Flight keeps them for
`readers-hours`; the audit keeps them for good). A live stream can be stopped there with **Stop**; the reader ends with `DRS-5610`.

![Admin, Data out: the service, its nodes, live reads and the readers](img/t35/03-data-out.jpg)

**You should see** your reads among the last day's readers.

## What you learned

Flight reads Drishti's data as the person a token belongs to, in Arrow, from the node that holds it; every read is limited, audited and
visible to administrators.

## If something goes wrong

The ten most likely errors, each with its cause and fix (`DRS-5601` no token, `DRS-5602` missing scope, `DRS-5604` rows limit, `DRS-5608` no node answered, a TLS error), are in [INTEGRATION_GUIDE.md section 2.11](../guides/INTEGRATION_GUIDE.md#211-troubleshooting-the-ten-most-likely-errors).

## Next steps

- [INTEGRATION_GUIDE.md](../guides/INTEGRATION_GUIDE.md): turning Flight on, tokens and scopes, what can be read, the cluster, limits and troubleshooting; the client pages for [Python](../guides/INTEGRATION_GUIDE.md#21471-python), [Java](../guides/INTEGRATION_GUIDE.md#21472-java), [JDBC](../guides/INTEGRATION_GUIDE.md#21473-jdbc-dbeaver-datagrip-any-jdbc-program) and ODBC.
- [Tutorial 20](20-embed-drishti.md) and the API 1.0 Python SDK (`drishti-api`, the HTTP surface and its one-file clients) for the other ways out of Drishti.
- The [client examples](../../examples/clients/README.md): notebooks and programs to start your own from.
