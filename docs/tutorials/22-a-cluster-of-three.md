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
track: operate
minutes: 35
level: advanced
-->
# Tutorial 22 · A cluster of three (Drishti\*net)

One Drishti server answers everything it holds. **Drishti*net** joins several servers into one: each keeps its own packs, connectors and data,
they find each other by gossip, and any of them answers any request, forwarding it to the node that holds the data and applying the caller's
masks on both. The console is given one server and learns the others; when that server stops, the console moves to another and the user does
not sign in again. This tutorial builds three nodes on one machine, opens a record that only one of them holds through another, asks
**Explain** where a request goes, drains a node, stops one and watches the console carry on. The reference and the design are [CLUSTER_GUIDE.md](../guides/CLUSTER_GUIDE.md#1-several-servers-as-one-drishtinet).

## Time to complete

About 40 minutes.

## Before you start

- [Tutorial 1, Part A](01-first-15-minutes.md#step-2--start-the-server-and-the-console-with-sign-in-on) done: the built server jar and modules (`./mvnw -B clean package -DskipTests`, or `python3 tools/drishti.py build all`), the console's Python, the demo lakes.
- Three free ports for the servers (here 18783, 18784, 18785) and one for the console (17784). On three machines, use each machine's address.
- A cluster key: one secret of at least 32 bytes, the same on every node, given to each server as `DRISHTI_NET_SECRET`. Generate it, never
  invent it: `openssl rand -hex 32`.
- Without a `config/net/` folder (or with `enabled: false`) a server runs alone: nothing in this tutorial changes a single
  server.

The outputs of the command line below are real captures; paths are shortened to `<your folder>`, and `<version>` stands for the version of your install.

**The ready-made local cluster: `deploy/stack/`.** This tutorial builds a cluster by hand so that you see each file. To have one running
without the steps, use `deploy/stack/` at the repository's root: `python tools/drishti.py start cluster` starts the servers described in
`deploy/stack/stack.yaml` and a console on 17480 given the first alone; `drishti.py status --cluster deploy/stack/stack.yaml` shows the
members and `drishti.py stop cluster` stops them by process id. The secrets are made on the first start and stay out of git.
See [the ready-made local cluster](../guides/CLUSTER_GUIDE.md#deploystack-a-ready-made-local-drishtinet-cluster).

## What you will learn

- the five files of `config/net/` and how the CLI, the UI and the server refuse a wrong one;
- how three nodes find each other from one seed, and what Admin → Cluster → Members shows;
- how a request for data held elsewhere is answered (forwarded, or the data fetched), and how **Explain** shows it;
- the cluster key, nodes per role and peer-only packs;
- a console with several servers: discovery, failover and recovery; draining a node for maintenance;
- what follows a user from node to node (saved searches, layouts, pivots) and what does not (alerts);
- what to watch on a cluster (liveness, readiness, Admin → Health) and how to upgrade it one node at a time.

## Step 1 · Each node's folder and its key

Each server has its own `config/net/` folder (`DRISHTI_NET_DIR`, default `./config/net`; examples in `config/net.examples/`). `node.yaml` says
the node is on, the address the others call it at, its tags and the key, which is only ever a reference to the environment variable.

**From the command line.** `drishti.py net set` writes one setting and checks the file as the server would. It refuses `enabled: true`
until the key is there:

Run these from the Drishti folder (the repository root, or the install folder of a release).

```text
$ drishti.py net set node.enabled true
drishti: node.yaml was not written: enabled: true needs the cluster key: secret: ${DRISHTI_NET_SECRET} with the variable set (at least 32 bytes)
  error   node.yaml  secret: enabled: true needs the cluster key: secret: ${DRISHTI_NET_SECRET} with the variable set (at least 32 bytes)
```

Give the key, the node id and the address (this machine's real one), then switch it on (on node b; the same on a and c with their ports):

```text
$ export DRISHTI_NET_SECRET=...                       # the generated key, the same on every node
$ drishti.py net set node.node-id drishti-b
wrote <your folder>/b/net/node.yaml
$ drishti.py net set node.secret '${DRISHTI_NET_SECRET}'
wrote <your folder>/b/net/node.yaml
$ drishti.py net set node.advertise-url http://$IP:18784
wrote <your folder>/b/net/node.yaml
$ drishti.py net set node.enabled true
wrote <your folder>/b/net/node.yaml
```

**The YAML** it wrote:

```yaml
# config/net/node.yaml (Drishti*net, docs/guides/OPERATIONS_GUIDE.md)
node-id: drishti-b
secret: ${DRISHTI_NET_SECRET}
advertise-url: http://<this machine's IP>:18784
enabled: true
```

Give node a tags (nodes per role, Step 6, use them): `drishti.py net set node.tags region:emea,tier:core`. Every write keeps the previous text
under `<data dir>/net/history/` (`node.20261019T125447821.yaml`, ...), as the server's own writes do.

**In the UI** (once a server runs): **Admin → Cluster → Files**, open `node.yaml`, edit, **Check** (the problems with their line), **Save**. A save
carries the version you read; if someone saved in between, it is refused and the page says so.

![Admin → Cluster → Files on node a: node.yaml and gossip.yaml in force, routing.yaml and access.yaml not there (their defaults apply), gossip.yaml open in the editor with Check, Save, Delete and its history](img/t19/03-files-gossip.jpg)

**You should see:** a key in clear (`secret: abc...`) is refused by the CLI, the UI and the server alike; the key never appears in a file,
a page, an answer or a log. So is a loopback address:

```text
$ drishti.py net set node.advertise-url http://127.0.0.1:18784
drishti: node.yaml was not written: 'http://127.0.0.1:18784' is a loopback or wildcard address (loopback): the address this node advertises must be an address other machines can call (this machine's address is 192.168.1.20: use http://192.168.1.20:18784); or leave advertise-url out and the node advertises that address with its port
```

## Step 2 · One seed

Only node a needs to be named anywhere. On b and c, one peer file:

```text
$ drishti.py net add-peer drishti-a $IP:18783
wrote <your folder>/b/net/peers/drishti-a.yaml
$ drishti.py net list
config/net at <your folder>/b/net: Drishti*net is ON
  node drishti-b  at http://192.168.1.20:18784  tags -  key set
  seed drishti-a  http://192.168.1.20:18783
  node.yaml             in force
  gossip.yaml           absent (defaults)
  routing.yaml          absent (defaults)
  access.yaml           absent (defaults)
  peers/drishti-a.yaml  in force
```

```yaml
# config/net/peers/drishti-a.yaml (Drishti*net, docs/guides/OPERATIONS_GUIDE.md)
url: http://<this machine's IP>:18783
```

`drishti.py net check` checks every file as the server does (exit 0 when all would be taken, 1 otherwise). Without the variable set:

```text
$ drishti.py net check
2 file(s) checked in <your folder>/b/net: 1 error(s); those files would be refused
  error   node.yaml:3  secret: enabled: true needs the cluster key: secret: ${DRISHTI_NET_SECRET} with the variable set (at least 32 bytes)
```

And a wrong value names its line:

```text
$ drishti.py net set gossip.interval lots
drishti: gossip.yaml was not written: 'lots' is not a duration (150ms, 5s, 10m, 24h)
  error   gossip.yaml:2  interval: 'lots' is not a duration (150ms, 5s, 10m, 24h)
```

**In the UI:** **Admin → Cluster → Members**, **Add a seed**, type `<this machine's IP>:18783` (here `192.168.1.20:18783`), **Add seed**: it is saved as a peer file and tried at once.

**You should see:** `drishti.py net list` on b naming its seed `drishti-a` and `peers/drishti-a.yaml in force`; with the key unset, `net check`
exits 1 and names `node.yaml:3`.

## Step 3 · Start the three and watch them meet

Start each server with `drishti.py start server --node`, its own data folder and its own `config/net/` folder, and the key in an env-file
(`cluster.env`, a line `DRISHTI_NET_SECRET=<the key>`; the command never prints it):

```bash
python tools/drishti.py start server --node drishti-a --port 18783 --node-dir <your folder>/a/net --node-data <your folder>/a/data --env-file cluster.env --background
python tools/drishti.py start server --node drishti-b --port 18784 --node-dir <your folder>/b/net --node-data <your folder>/b/data --env-file cluster.env --background
python tools/drishti.py start server --node drishti-c --port 18785 --node-dir <your folder>/c/net --node-data <your folder>/c/data --env-file cluster.env --background
python tools/drishti.py status                  # the three running and UP, each with the address it advertises
```

On Windows the same with `py -3.13 tools\drishti.py`. Each node advertises this machine's real address (`--advertise` names another); every
option, and the layout on three machines: [DEPLOYMENT_AND_QA_GUIDE.md › section 11.6](../DEPLOYMENT_AND_QA_GUIDE.md#116-start-order-and-joining).

Each logs its join and each member it learns. Node b's log, as captured:

```text
INFO ... NetService : net: node drishti-b joined Drishti*net at http://192.168.1.20:18784 (incarnation 1, seeds [http://192.168.1.20:18783], 0 saved members)
INFO ... NetService : net: member drishti-a joined
INFO ... NetService : net: member drishti-c joined
```
 A server already running picks a change of its folder up within `drishti.net.poll` (5 s): saving `enabled: true` joins it, saving
`false` makes it leave cleanly.

**In the UI:** **Admin → Cluster → Members** on any node lists the three, each `alive`, with its version, tags, packs, the latency this node
measured and when it last heard of it; the page refreshes by itself. Beside the table the **hash ring** draws one arc per member, green while
it is alive (amber suspect, red dead, grey left), sized by the kinds whose data it holds; this node is outlined, the console's server has a
dashed band, and the centre counts the members alive. Hover an arc for the kinds it holds; click it to select its row.

![Admin → Cluster → Members on the tutorial's cluster (drishti-a, drishti-b and drishti-c): the table with each node's state, address, version, tags and packs, and beside it the hash ring, three green arcs sized by the kinds each holds, drishti-a outlined as this node and banded as the console's server, 3 / 3 alive](img/t19/01-members.jpg)

**From the command line** (an administrator's token in `DRISHTI_TOKEN`, or sign-in off):

```text
$ drishti.py net members --server http://$IP:18784
3 member(s); this node drishti-b
  node                   state  address                 version  tags                   latency  incarnation
  drishti-b (this node)  alive  http://192.168.1.20:18784  <version>  region:emea            -        1
  drishti-a              alive  http://192.168.1.20:18783  <version>  region:emea,tier:core  6.4 ms   1
  drishti-c              alive  http://192.168.1.20:18785  <version>  region:apac            8.8 ms   1
```

**You should see:** the three `alive` on every node within a few gossip rounds (rounds of 1 s). In the in-process test of three servers
(`NetMembershipTest`), they listed each other about 50 ms after the third started; on three real servers the console listed all three 1.5 s
after it started ([CLUSTER_GUIDE.md, operations and disaster recovery](../guides/CLUSTER_GUIDE.md#11-operations-and-disaster-recovery)). A node killed is `suspect` after `suspect-after`
and `dead` after `dead-after` more (gossip.yaml; with the 3 s and 10 s used here every node saw it in about 3 s), and its data is then asked of
the other holders.

**The capability map** (**Admin → Cluster → Capability map**) shows, for each kind, the nodes that render it with their pack's version, and the
nodes that hold its data with the connector and the table it reads. **From the command line** there is no command for it (the page reads `GET /api/v1/net/capabilities`; see [CLUSTER_GUIDE.md](../guides/CLUSTER_GUIDE.md#1-several-servers-as-one-drishtinet)); **the YAML** is none, it is derived from each node's packs and connectors.


## Step 4 · A record only one node holds

Give each node different data (each its own connector or folder), for example a lake with the `economy` kind on c only. Open, through
node a, an entity that only c holds. Node a does not hold it, so it asks the node that does for the document (signed, on behalf of you, with
a token that lives 30 s), masks it as your role on a, and renders it; c has masked it as your role already. If the pack of the kind is not
on a at all, a forwards the whole request to a node that renders it and passes the answer back unchanged. Either way the page is the one c
would give, and the UI never says which server answered (an administrator sees a line naming the node that built it and the node the data came from).

**In the UI:** **Admin → Cluster → Routing**, **Explain a request**: a kind, an id and a role. It names the route the server takes
(answered here, with the data fetched from another node; or forwarded, to which nodes in which order; which nodes the role may not reach;
which are down) and the reason. Below it: forwarded calls per peer and minute, the slowest peers and the latest calls.

**From the command line:**

```bash
curl -s -H "Authorization: Bearer $DRISHTI_TOKEN" "http://$IP:18783/api/v1/net/explain?kind=economy&id=<an id c holds>&role=viewer"
```

The answer is a document with the `route` (`local` or forwarded), the `reason`, `forwardTo`, `localPack`, `dataPeers` (the nodes the data is
read from), `scatter` (the nodes a search asks), `unreachable` and `down`.

A search is asked of every node that holds other data of the kind (never a replica of a node already asked) and merged into one answer; if a
node is late or down, the answer is marked partial and names it.

**You should see:** the entity's page through a exactly as c shows it, and Explain naming the node that holds it among the nodes the data is
read from.

## Step 5 · The console with several servers

**The YAML.** The console's settings file (or `DRISHTI_SERVERS`; the `backend.*` rows of [CONFIGURATION.md](../admin/CONFIGURATION.md)):

```yaml
backend:
  urls: http://<this machine's IP>:18783              # one is enough: the others are learnt
  discover: true                           # pull the member list from the server in use every discover_every
  discover_every: 60s
  check_every: 5s
  fail_after: 2                            # failures in a row before a server is set aside
  data_dir: <your folder>/console              # keeps net/servers.json, so a restart knows the cluster even if the named server is down
```

**From the command line:** `python3 tools/drishti.py status --cluster deploy/stack/stack.yaml` lists the console's servers for the ready-made stack; `net members` (Step 3) lists the cluster as one server sees it.

**In the UI:** **Admin → Cluster → Members**, the box **This console's servers**: every server it knows, configured or discovered, and whether it
is healthy. **Admin → Health** shows the same list and the failovers.

![This console's servers: 18783 configured and in use, 18784 and 18785 discovered, all healthy](img/t19/02-console-servers.jpg)

**You should see:** the server you configured marked *configured* and *in use*, the other two *discovered* within `discover_every`, all
*healthy*; `<console data dir>/net/servers.json` lists the three.

## Step 6 · Who may reach which node

`access.yaml` lists, per role, the nodes (by id or tag) its users' requests may reach; a role not listed reaches every node:

```yaml
roles:
  viewer:
    nodes: [region:emea]
```

**From the command line:** `drishti.py net set access.roles.viewer.nodes region:emea` writes the same file. **In the UI:** **Admin → Cluster → Access** edits it and shows the members each role reaches now.

![Admin → Cluster → Access: the roles and the nodes each may reach, this node's tags and peer-only packs](img/t19/07-access.jpg) A forwarded request whose roles may not reach a
node is refused there (`403 DRS-5054`), whatever the forwarding node thought. A pack listed in `peer-only-packs` in node.yaml is served to the
other nodes but hidden from the node's own users. **Admin → Cluster → Security** shows the key's state (never the key), the previous key during a
rotation and refused calls; the key rotates in three steps with no downtime ([CLUSTER_GUIDE.md, the key, mutual TLS and nodes per role](../guides/CLUSTER_GUIDE.md#16-security-the-key-mutual-tls-nodes-per-role)).

![Admin → Cluster → Security: the cluster key set (never shown), no previous key, mutual TLS off, and no refused calls](img/t19/08-security.jpg)

**You should see:** a role limited to `region:emea` reaching drishti-a and drishti-b only; the Security tab saying the key is set and listing
no refused calls.

## Step 7 · Drain a node, then stop one

**In the UI** and **from the command line**, below. **Drain** (Admin → Cluster → Members, **Drain**, or `POST /api/v1/net/drain`): the node stops taking forwarded traffic and searches and the other
nodes see it within a gossip round; requests for data it shares with another node go to that node. **Undrain** brings it back. Drain before
maintenance; then stop it, and it leaves the cluster cleanly.

**Drain for a stop** is the drain to use before stopping or upgrading a node: on the same card, it hands over forwarded work **and**
the node's shards, turns its readiness `OUT_OF_SERVICE`, and says **Safe to stop** once everything has gone to the other nodes. The card
also shows the node's **Readiness** and, while it is not ready, what it waits for (joining, its newest dates opening, its shards being built).

```bash
# the same from a terminal (an administrator's API token with the node:drain scope; with sign-in off none is needed)
DRISHTI_SERVER=http://$IP:18783 DRISHTI_DRAIN_TOKEN=drk_... python tools/drishti.py node drain    # waits for safe to stop
DRISHTI_SERVER=http://$IP:18783 python tools/drishti.py node undrain                              # or restart it: it takes work again
curl -s http://$IP:18783/actuator/health/readiness                                                # {"status":"OUT_OF_SERVICE"} while drained
```

```yaml
# application.yaml (or the environment): what readiness waits for, and how long the forwarding needs to settle after a drain
drishti:
  node:
    readiness: { joining: true, engines: true, shards: true }
    drain: { settle-seconds: 5 }
```

The servers' Docker and ECS images and the systemd unit run this drain by themselves on a stop; a whole cluster is upgraded one node at a
time with `python tools/drishti.py cluster roll --inventory my-cluster.yaml --version <release>` ([OPERATIONS_GUIDE.md, upgrades](../guides/OPERATIONS_GUIDE.md#18-upgrades-and-rollback)).

Now stop node a, the one the console was given (`python3 tools/drishti.py stop server --node drishti-a --data-dir <your folder>/a/data` stops it by its pid file). **The YAML:** none; the console's `backend.*` settings of Step 5 decide how it moves. Within `fail_after` failed requests or health checks the console sets a aside and moves your
session to another server: a read that failed is retried once there, a write is never repeated (it fails with an error naming the server, and you check and make it again). The
open page carries on, its live view ticking on through the new server with no reload, and you stay signed in (your sign-in session is copied
to every node). When a comes back it is used again for new sessions after a minute.

The logs, as captured: node a leaves, b and c see it go, the console moves.

```text
a:       net: node drishti-a left Drishti*net (the server is stopping)
b:       net: member drishti-a is gone
console: console moved from http://192.168.1.20:18783 to http://192.168.1.20:18785: ConnectError
```

```text
$ drishti.py net members --server http://$IP:18784
3 member(s); this node drishti-b
  node                   state  address                 version  tags                   latency  incarnation
  drishti-b (this node)  alive  http://192.168.1.20:18784  <version>  region:emea            -        1
  drishti-a              left   http://192.168.1.20:18783  <version>  region:emea,tier:core  6.1 ms   1
  drishti-c              alive  http://192.168.1.20:18785  <version>  region:apac            6.7 ms   1
```

![Admin → Cluster → Members on c after a stopped: drishti-a left, b and c alive; this console's servers: 18783 set aside, 18785 in use](img/t19/09-after-a-stopped.jpg)

At a phone's width (390 px) the page keeps its tabs and its summary: the cluster on, this node, three alive, the server the console is on.

![Admin → Cluster at 390 px: the summary chips (cluster on, this node drishti-c, 3 alive, key set, console on 18785) and the six tabs](img/t19/10-members-phone.jpg)

**You should see:** the next page within a second (0.8 s in the browser suite, 0.27 s in the soak with a killed server), no sign-in page, an
open live view still ticking; **Admin → Health** counts the failover, and the server is told of it (audited).

## Step 8 · What follows you

**In the UI** the saved search, layout and pivot are simply there on the other node. **From the command line:** the calls below. **The YAML:** `user-state` in `routing.yaml` (default on).

Save a search on a, make a layout or a pivot: they are on b and c within a second (`POST /api/v1/net/state`, the newest write wins), so after
the failover of Step 7 they are where you are. A node that was down is given what it lacks when it comes back. Alerts, monitors and scheduled
reports stay on the node they were made on: they act, and would act once per node. With one shared identity database, set `user-state: off` in
routing.yaml.

Your account follows you too. Create a user on a (**Admin → Users → New user**, or the REST call below; the CLI has no user command): within a second b and c know them, with their
roles, the roles you defined on **Admin → Roles**, and their API tokens; so they can sign in through any node and stay signed in when the console
falls over, as in Step 7, even if a is gone for good. Disable or delete them on b while a is stopped: when a comes back it learns that too, and a
does not bring them back.

```text
$ curl -s -X POST http://$IP:18783/api/v1/admin/users -H "Authorization: Bearer $DRISHTI_TOKEN" -H 'Content-Type: application/json' \
    -d '{"username":"rita","roles":["viewer"],"password":"a-long-pass-1"}'                        # on a
$ curl -s http://$IP:18785/api/v1/admin/users/rita -H "Authorization: Bearer $DRISHTI_TOKEN"   # on c, a second later: rita
```

**You should see:** Admin → Cluster → Members on b counting the changes applied from a (*Users' saved searches, layouts, pivots and workspaces are
copied ...: N changes sent, M applied here*), your saved search in the list on b after the failover, and on b's **Admin → Audit log** the user
`rita` as `user-created` by `net:drishti-a`.

## Step 9 · What to watch, and an upgrade node by node

Every node answers the same three questions a load balancer asks, with no token. Ask node b:

```text
$ curl -s http://$IP:18784/actuator/health/liveness       # restart the process if this fails
{"status":"UP"}
$ curl -s http://$IP:18784/actuator/health/readiness      # send traffic only when this is UP (DOWN while a node joins or its newest dates open)
{"status":"UP"}
$ curl -s http://$IP:17784/readyz                         # the console can reach a server
{"status":"UP","server":"reachable"}
```

You should see `UP` three times; on the node you drained in step 7 the readiness answer is `OUT_OF_SERVICE` until you undrain it. For people, **Admin → Health** shows the status of the node the console is on (`OK`, `DEGRADED` when a source is down or a pack has a problem), the version and the heap, and what is being retried; **Admin → Cluster → Members** shows every node. Monitoring with Prometheus and the suggested alerts are in [OPERATIONS_GUIDE.md](../guides/OPERATIONS_GUIDE.md#13-monitoring-and-health), the single-server checklist in DEPLOYMENT_AND_QA_GUIDE.md.

A cluster is upgraded one node at a time, so it never stops answering: **drain** the node (step 7, wait for *Safe to stop*), stop it, replace its jar and `config/packs/` (keep its `config/net/` and its `application.local.yaml`), start it, wait for its readiness to be `UP` and for it to be `alive` in Members, then do the next. Upgrade the console together with the servers (a new console cannot sign anyone in to an older server). `python tools/drishti.py cluster roll --inventory my-cluster.yaml --version <release>` does the loop for you (the inventory is a copy of `deploy/rolling.example.yaml`; `--dry-run` prints every step) ([CLUSTER_GUIDE.md, rolling upgrades](../guides/CLUSTER_GUIDE.md#82-rolling-upgrades)); rolling back is the same loop with the old jar.

You should see Members with all three nodes `alive` at the new version after the last one, and the console's page never reloading to the sign-in.

## Next steps

- [CLUSTER_GUIDE.md](../guides/CLUSTER_GUIDE.md#1-several-servers-as-one-drishtinet): every file and setting, the capability map, sizing, the meters (`drishti.net.members`, `.forwarded`,
  `.gossip.rounds`, `.peer.latency`).
- [CLUSTER_GUIDE.md section 11.3](../guides/CLUSTER_GUIDE.md#113-backups-and-disaster-recovery): backups of `config/` and `data/net/`; [section 8.2](../guides/CLUSTER_GUIDE.md#82-rolling-upgrades): rolling upgrades.

## If something goes wrong

| You see | Why, and what to do |
|---|---|
| `node.yaml was not written: enabled: true needs the cluster key` | `DRISHTI_NET_SECRET` is not set (or shorter than 32 bytes) in the environment of the server or the CLI. |
| A node never appears in Members | Its seed's address is wrong or not reachable from it, or its key differs: the other nodes refuse its calls (Admin → Cluster → Security, refused calls). |
| `502 DRS-5052` naming a node | The node that holds the data is down or did not answer; the message names it. |
| `403 DRS-5054` | Your role may not reach the node that holds the data (access.yaml). |
| A search says partial | A node was late (`scatter-budget`, routing.yaml) or down; the answer names it. |
| The console does not move off a stopped server | `backend.urls` is empty and discovery off, or the console never reached the cluster to learn it (`<console data dir>/net/servers.json`). |

More in [OPERATIONS_GUIDE.md](../guides/OPERATIONS_GUIDE.md#21-troubleshooting) (Drishti*net).
