<!--
  Project Drishti · Any data. Any domain. One grammar.
  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved.
  PROPRIETARY AND CONFIDENTIAL. See the LICENSE file in the root of this repository.
-->

# Upgrade from s16 to Drishti 2027.1

s16 is the release whose framework is `v2.9.11.i_16`; Drishti 2027.1.0 is build `2.9.11.i17` (tag `v2027.1.0`). The mechanics of switching
a production server (release folders side by side, the switch and the switch back) are in the
[operations guide, Upgrade and rollback](guides/OPERATIONS_GUIDE.md#11-upgrade-and-rollback); this page says what is particular to this upgrade.

## Before you start

- Read the [release notes](../RELEASE_NOTES.md) and the [known limitations](KNOWN_LIMITATIONS.md).
- **Replace everything together:** the server jar, the engines, the console, every module package, and each application (Banking, Rūpaka,
  Genomics). A module package built for s16 is not used with this server.
- **Your own secrets.** Under the production profile the server refuses a token or session secret that is published in Drishti's repositories
  (the development and test values). Set `DRISHTI_TOKEN_SECRET` and `DRISHTI_SESSION_SECRET` to values of your own, at least 32 bytes.
- **Access is applied in more places.** A person now sees, in Studio, in generated screens and in pivot sources, only what their modules
  entitle them to. Check that roles include every module their holders work with.
- **A cluster is stopped whole.** Do not run s16 and 2027.1 nodes in one cluster; a rolling upgrade is not supported for this step.

## Upgrade

1. Stop both processes: `python3 tools/drishti.py stop all` (or stop the services).
2. Back up, with everything stopped: your settings files, the files you wrote under `config/`, the data folder, and the database if you use
   PostgreSQL. **This copy is your way back.**
3. Unpack 2027.1 into a new folder. Leave the s16 folder and its Python as they are.
4. Carry over your own files: site jars in `lib/ext`, the overrides and module switches you wrote under `config/`, your settings files.
5. Check what the new release needs: `python3 tools/drishti.py --settings <your settings> upgrade check <new release folder>`. When the
   Python pins changed, install the libraries into a new Python, never into the one s16 runs on.
6. If the data folder was inside the s16 folder (`<drishti>/data`, the default), copy it into the new folder; otherwise keep your
   `drishti.data.dir`.
7. Start the server, then the console. Then check: `curl -s <server>/actuator/info` shows `2.9.11.i17`, Admin → Health shows `UP`, a view
   opens, and `python3 tools/drishti.py doctor --acceptance` prints `PASS`.

## Back out to s16

Use this when the checks fail or 2027.1 must not run.

1. Stop both processes of 2027.1.
2. Put back the copy of step 2: the data folder, your settings and `config/` files, and the database. Move the 2027.1 data aside first;
   do not delete it until s16 runs again.
3. Start s16 from its own folder with its own Python, server first.
4. Check: `actuator/info` shows `2.9.11.i16` and a view opens.

Anything saved after the backup (designs, proposals, user changes) is not in the restored copy, so check the upgrade and decide soon.
