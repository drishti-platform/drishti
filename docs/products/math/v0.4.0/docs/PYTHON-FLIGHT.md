<!-- Copyright (c) 2026 Ashutosh Sinha. Proprietary: see LICENSE. -->
# Remote Python workers over Arrow Flight: design only

Status: design only. Nothing here is built: the Python runtime serves local workers only, and every file named below as new does not exist. It
extends [PYTHON-RUNTIME.md](PYTHON-RUNTIME.md) (the local runtime as built): read that page first. It builds on the Flight service the Drishti
server already offers for data out (the Flight configuration `config/engines/flight.yaml`: port 18815, TLS always on, optional mutual TLS,
per-read limits by role, audit) and on the Python client `drishti_flight.py` in drishti-api.

## 1. The question

A local worker shares the host's files: the host writes or maps Arrow files in a scratch folder and the worker reads them. That stops at
the machine boundary. Remote workers matter for three reasons that are real in a bank: a Python function wants a GPU or a large-memory
machine the server does not have; a function needs libraries the server's operating system image may not carry; and the platform team
wants Python's blast radius away from the server host. The data must reach the worker and the result must come back without the host
becoming a bottleneck and without a second data path that skips entitlements.

**Answer:** the worker side speaks the same Arrow Flight the platform already uses for data out, with the host's existing service as the
data source and a new, small control surface. No new data protocol; no JNI; no Python in the JVM.

## 2. Principles

1. **One way per job.** A call runs on a local worker or a remote worker through the **same** `Workers.start`/`Worker.call` seam; the
   function, its manifest and its result are identical. The transport is a property of the pool (`transport: local | flight`), never of the
   function or the caller. The local path stays the default and needs no Flight.
2. **Arrow on the wire, as at rest.** Inputs and results are Arrow record batches in the types of `PYTHON-RUNTIME.md` section 4. The same
   schema check applies on both sides.
3. **The host stays the authority.** Row rules, masks, entitlements and audit are applied by the host before data leaves it; a remote worker
   never gets a connection to a lake or a database, only the tables of one call.
4. **Failure looks the same.** A remote worker that dies, times out or is unreachable answers the same `ENG-7001` and pack-health words as a
   local exit.
5. **No auto-install, no hosting.** Drishti ships the worker package; the operator runs it on the remote machine in an interpreter they
   prepared. Drishti does not copy code or install packages there.

## 3. Shape

```
   host (Drishti server)                                remote worker machine
  +-------------------------+   control: Flight DoAction     +--------------------------+
  | Worker seam (transport  | -----------------------------> | drishti_engine_python    |
  |  = flight)              | <----- progress / status ----- |  worker as a Flight      |
  |                         |                                |  server (grpc+tls)       |
  | Data service (existing  | <---- DoGet inputs (pull) ---- |                          |
  |  Flight, 18815)         | <---- DoPut results (push) --- |  runs the function in a  |
  +-------------------------+                                |  local sandboxed child   |
                                                              +--------------------------+
```

The remote machine runs one **worker daemon**: the same `drishti_engine_python` package started in `serve` mode (a new entry beside
`worker.py`), a Flight server that owns a local pool of fork-mode children exactly as the local supervisor does, with the same sandbox
(`guard.py`) around each child. The daemon is the remote equivalent of the supervisor, not a new engine.

### 3.1 Control: Flight actions

| Action (DoAction) | Body | Answer |
|---|---|---|
| `drishti.hello` | host build, protocol version, pool name | worker build, protocol version, Python and package inventory (the section 5 check of the local design, run remotely), pool limits, free slots |
| `drishti.call` | request id, function `<pack>/<name>@<version>`, typed params, input descriptors (section 3.2), output descriptor, deadline, resident cap | an acceptance, or a refusal in words (function unknown, package missing, pool full) |
| `drishti.cancel` | request id | acknowledgement; the child is killed and its scratch removed |
| `drishti.status` | none | `Worker.Status` fields and the pool's `health()` |
| `drishti.progress` | request id (server-streamed) | `(fraction, words)` frames, the same as `Worker.Progress` |

The function code is on the remote machine already (the pack's Python folder is deployed there by the operator, version-pinned: `hello`
returns the pack versions and a hash of each function's manifest entry, and the host refuses a worker whose hash differs). The host never
sends code.

### 3.2 Data: pull the inputs, push the results

Two designs were weighed.

| Design | For | Against |
|---|---|---|
| **A. Host pushes the inputs** (DoPut to the worker, results in the answer) | the worker needs no route to the host | the host reads, filters and sends every byte itself (one CPU path, one TLS stream per call); results return through the same stream; the host holds the batches in memory while sending |
| **B. Worker pulls the inputs and pushes the results** (host gives only descriptors) | bulk bytes go straight from the data service to the worker through the Flight service that already exists, parallel by part as `drishti_flight.py` does; entitlements stay in the one data service; the host's control path stays small | the worker needs a route to the host's Flight port; a ticket must carry the call's authority |

**Recommendation: B**, with A as the fallback when the worker cannot reach the host (a one-way firewall): the same descriptors, but the host
streams the inputs as `DoPut` on the worker's server, and takes results by `DoGet` from the worker. Both are the same two verbs, so the
worker code serves both; the pool setting `data: pull | push` picks.

**Descriptors and tickets.** For each input table the host creates a **call ticket**: an opaque, signed, single-use token bound to the
request id, the calling person (or the application acting for them), the exact table plan (the Rachana request the data service already
understands, with the row rules and masks of that person applied by the data service, not by the worker), a row and byte cap, and an
expiry of the call's deadline plus a minute. The worker presents it as the Flight ticket in `DoGet` to the data service; the service
checks it, records the read in the audit as "for function F of pack P, request R, remote worker W", and streams the batches. The worker
never holds a bearer token of a person, and a ticket cannot be reused or used for another table. For results, `DoPut` to the host's data
service on a result descriptor `(request id, output name)` that the same ticket mechanism authorises for one write of at most the declared
size; the host stores the result as an Arrow file in the request's `out/` and maps it, as for a local call (`PYTHON-RUNTIME.md` section 8).

**Streaming.** `batches` functions work the same way: batches flow from the data service to the function as they arrive (bounded by Flight's
flow control, so the data service never runs ahead of the function by more than the window), and results flow back batch by batch; the
host can read finished batches before the end. A bound on unread batches gives back-pressure end to end.

**Zero-copy.** On the worker, each received batch is Arrow memory used by pyarrow without conversion; to a function the stream is a record
batch reader, as in the local design. There is no shared memory between machines; the cost is the network and one write of the result
on the host. Mapped inputs (the local runtime's leases) are a local-only optimisation and are not offered to a remote pool: the manifest's
`rows: unbounded` input still works remotely, as a stream.

## 4. Security

1. **Transport.** gRPC over TLS only, as the data service already requires. The worker daemon presents a certificate; the host verifies it
   against the configured CA and pins the worker's name. **Mutual TLS is required** between host and daemon (the data service's
   `client-ca` setting is the same mechanism): a daemon without a client certificate from the platform's CA is refused, and a host
   without the daemon's CA bundle does not connect.
2. **Authority.** The daemon holds no person credentials and no lake credentials. It receives call tickets only. A ticket is single-use,
   bound to the request, expires with the call, and is rejected by the data service if presented from another node or for another table.
3. **Who may run remotely.** Only **pack functions** (code that shipped in a signed pack, deployed by the operator to the daemon).
   People's approved code is not run on a remote worker: its trust model (always a filtered copy, always strict) assumes the host's
   sandbox, and the daemon's operator is outside it.
4. **Sandbox.** Each call runs in a fork-mode child of the daemon under the same `guard.py` rules (standard or strict), the scrubbed
   environment, and the resident-memory cap of the manifest. The daemon itself runs as a dedicated low-privilege user on the remote machine.
5. **Data at the edge.** Remote machines can hold a person's rows in memory, so the pool carries a **data-class gate**: a pool is
   `allow-data-classes: [...]` and a table's classification (from the data service) must be in the list; otherwise the call is refused in
   words before a ticket is made. Default: none, so no pool is remote until an administrator sets it. Scratch on the worker is a memory file
   system or a folder removed at the call's end; nothing persists; no result is cached.
6. **Audit.** One audit line per ticket use (data service) and per call (host), with request id, person, pack, function, version, worker
   name, rows and bytes in and out, outcome. Admin -> Data out lists the reads with their worker.
7. **Official numbers.** The rule of `PYTHON-RUNTIME.md` section 6.7 applies unchanged: official risk figures are Java-only.

## 5. Failure, health, limits

- **Worker unreachable or dead mid-call:** `ENG-7001` with a retry time; a `pure` function is retried once, on another worker of the pool if
  there is one; partial result writes are discarded (the host maps a result only after the daemon's final action reports the object
  complete and the byte count matches).
- **Host dies mid-call:** the daemon notices the closed control stream, kills the child and removes the scratch.
- **Timeouts** at three levels: the call deadline (host, from the manifest `timeout`), the daemon's own cap (the pool's maximum), and a
  stalled-stream timeout (no batch for N seconds) that fails the call with the stage named (pull, run, push).
- **Pools.** `transport: flight` pools list daemons (`hosts: [name:port, ...]`), balance by free slots from `drishti.status`, and respect
  the same `batchShare` fairness as a local pool. A daemon that fails its `hello` (protocol, inventory, hash) is DOWN with the reason; the
  pool is DEGRADED while any daemon is up.
- **Health** is the common shape of the local runtime, plus per-daemon rows: reachable, build, protocol version, packages missing (from the
  remote check, with the exact command for the remote operator), latency of `hello`, bytes in and out, calls and failures.
- **Limits:** a row and byte cap per call (from the manifest and the role's `limits` of `flight.yaml`), a bound on concurrent calls per
  daemon, a bound on unread batches, and Arrow memory of the data service counted against `drishti.engines.flight.memory.total-mb`, so a
  remote call cannot exceed what the service allows.

## 6. What it costs, and when it is worth it

A local call with mapped inputs pays nothing for data. A remote call pays the network: at 10 Gbit/s one second moves about 1.1 GB, so the
tutorial-size input (10,000 positions by 509 scenarios, 41 MB) costs a few tens of milliseconds, and the 200K by 509 case (0.8 GB)
close to a second each way, plus TLS and the filtering at the data service. A remote pool therefore pays for functions whose compute time
is far above their transfer time (models, simulations, GPU work); it does not pay for thin transforms, which stay local. The manifest
`pool:` line makes the choice per function. These are arithmetic from the link speed, not measurements: a build would be judged against a measured run.

## 7. What a build would change

Nothing below exists. The remote transport would come after the local runtime and touch these places, in this order:

| Repository | File | Change |
|---|---|---|
| drishti-api | `java/engine-api/.../engine/WorkerSpec.java` | `transport` (`local` or `flight`), `hosts`, `data` (`pull` or `push`), `allowDataClasses`; validation words as the existing checks |
| drishti-api | `java/engine-host/.../process/` new `FlightWorker.java` | the `Worker` over the control actions of section 3.1; `WorkerSet` picks local or flight by the spec |
| drishti-api | `java/engine-host/.../process/JavaWorker.java`, `WorkerSet.java` | unchanged behaviour; the common supervisor words shared with `FlightWorker` |
| drishti-api | `python/drishti_flight.py` | the parts-in-parallel reader is reused by the daemon (one copy) |
| drishti-platform-engines | `python/worker/src/drishti_engine_python/` new `serve.py` (daemon), `tickets.py` (client side of call tickets) | the Flight server of section 3; children as in `worker.py` |
| drishti-platform-engines | `python/engine/.../PythonPool.java`, `PoolSettings.java` | pool `transport` and the daemon list; the data-class gate |
| drishti | the Flight data service (`FlightBackends`, `DataOutController`) and a new `CallTickets` | issue, verify and burn single-use tickets; the remote worker named in the audit line; result `DoPut` accepted on a result descriptor |
| drishti | `config/engines/flight.yaml` | a `workers:` block: client CA for daemons, ticket lifetime, concurrent remote calls, data classes |

**Tests a build would carry:** a daemon on the loopback with a self-signed CA runs a pure function through pull and through push (the
results equal the local call byte for byte); a replayed ticket, a ticket for another table and an expired one are each refused; a daemon killed
mid-call gives `ENG-7001` and a retry; the data-class gate refuses before any ticket is made; a stalled stream fails naming its stage;
a version-hash mismatch keeps a daemon DOWN with the reason.

## 8. Decisions before a build

1. Whether a remote Python worker is wanted at all: the local runtime does not depend on it.
2. Pull with push as the fallback (recommended), or push only for simplicity.
3. Daemon deployment: the operator deploys the pack's Python folder and `drishti_engine_python` to the remote machine (recommended); Drishti
   shipping code to another machine over the control channel is not recommended.
4. Data classes: the gate needs a classification of tables that the entitlements capability can read; whether one exists today is to be
   checked in the framework when a build opens.
