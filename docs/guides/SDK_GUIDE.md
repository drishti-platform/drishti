<!--
  Project Drishti · Any data. Any domain. One grammar.

  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
  All rights reserved.

  PROPRIETARY AND CONFIDENTIAL.

  This file is the confidential and proprietary property of Ashutosh Sinha.
  Unauthorised copying, use, modification, distribution or disclosure of this
  file, via any medium, is strictly prohibited except with the express prior
  written permission of the copyright holder.

# Drishti Python SDK guide

`drishti_sdk` is the one package an application written on Drishti imports. It lives in `drishti-sdk/python/drishti_sdk` of the
framework and is shipped as plain files in `<home>/sdk/python`: no wheel, no registry, standard library only unless a module says
otherwise. API 1.0 is the Java kernel API, this SDK and the published HTTP surface, frozen together. The SDK is being built in
work packages; this guide describes what exists now and grows with each one.

## What exists

| Module | What it gives | Stable |
|---|---|---|
| `drishti_sdk` | `API`, `__version__`, `require(api, revision)`, `SdkError` | yes |
| `drishti_sdk.version` | the product version, the release tag, the API handshake rule | yes |
| `drishti_sdk.settings` | the settings files, the layered folder of one install, the one guarded writer | yes |
| `drishti_sdk.conformance` | rules P1 to P8: does an application use only the SDK | yes |
| `drishti_sdk.paths` | the framework, the application, launch roots, jar, data folder, Maven arguments (the resolver half is not built yet) | yes |
| `drishti_sdk.run` | `java` (find and start a JVM), `procs` (pid files, stop by exact pid), `host` (this machine's real address), `server` (boot an install with modules), `harness` (start-check), `packer` (`module pack`) | yes |
| `drishti_sdk.docs.guards` | links, anchors, headers, rot, machine-paths, pdf: `python -m drishti_sdk.docs.guards <root>` | yes |
| `drishti_sdk.cli` | the contract behind `cli:` in `module.yaml`: `register`, `Context`, `Api`, table and URL helpers | yes |

The pinned surface is `drishti_sdk/surface-1.0.txt`. `tests/test_sdk_surface.py` checks every built module against it.

## The bootstrap

An application copies `<home>/sdk/python/drishti_sdk_path.py` to its `tools/` (conformance rule P6 checks it byte for byte against
`drishti_sdk_path.sha256`). It is the one place an application reads `DRISHTI_FRAMEWORK` (or `DRISHTI_HOME`) and changes `sys.path`:

```python
import drishti_sdk_path
drishti_sdk_path.use()          # or use(folder) from a --framework option; refuses in one sentence with the fix
from drishti_sdk import paths
```

`python tools/launch/sdkbuild.py --home <checkout>` (the `build sdk` verb) copies the SDK into `<home>/sdk/python` and writes the revision.

## Pin the framework

```python
import drishti_sdk
drishti_sdk.require("1.0")                     # refuses, in one sentence, a framework of another API level
```

## Your application's settings file

An install has one settings folder, named by the environment variable `DRISHTI_ENVS` (an absolute path; there is no default).
Its files, in the order they are read, a later file winning:

| File | Written by | Holds |
|---|---|---|
| `base.ini` (required) | `setup`, once | the install and the machine: roots, Java, Python, the server, the console keys |
| `console.ini` (optional) | the framework | `console.` keys only |
| `<app>.ini`, any number, in name order | the application, through `settings.write_app` | that application's own keys |
| `secrets.ini` (optional, last) | a person only | passwords, tokens and keys |

An application ships `settings/<app>.ini.example` and its guide says "copy it into your settings folder if you need to change
these". An installer that must record something calls `write_app` with exactly those keys:

```python
from drishti_sdk import settings

argv, given = settings.pop_option(sys.argv[1:])
named = settings.named(given)                  # --settings as given, else the layered files of DRISHTI_ENVS
keys = settings.read_all(named)

settings.write_app("banking", {"banking.risk.home": "/opt/risk"})
```

`write_app` writes only `<DRISHTI_ENVS>/<app>.ini` for an `<app>` that is a module id of your application, atomically, and
refuses anything else with `WriteRefused`: another application's file, `base.ini`, a launch root, a `server.` or `console.` key,
a key that names a secret (put it in `secrets.ini`), another module's `drishti.module.<id>.` key. `settings.problems()` is the
check `drishti.py settings check` prints: no `base.ini`, a stray file, a forbidden key, a key two application files both set.

## Check your application

```
python -m drishti_sdk.conformance <application root>           # exit 0 clean, 1 findings, 2 usage
python -m drishti_sdk.conformance <application root> --count   # the breaches per rule, no allowance applied
```

| Rule | Fails on |
|---|---|
| P1 | an import that is not the standard library, your own code, a library in your `requirements.txt`, or a public SDK module |
| P2 | an `drishti_sdk._x` import, a name the surface does not list, an attribute `module._name` of an SDK module |
| P3 | a framework file reached by a path; loading a file outside your application as code |
| P4 | `sys.path` or `PYTHONPATH` changed (your own folders, built from `__file__`, are allowed) |
| P5 | `DRISHTI_FRAMEWORK`, `DRISHTI_HOME` or `DRISHTI_ENVS` read from the environment |
| P6 | the bootstrap `tools/drishti_sdk_path.py` missing, changed or copied |
| P7 | a `cli:` command file without `register(groups, srv, ctx)`, or one that subscripts `ctx` or imports more than the SDK's bare modules |
| P8 | a write to a settings file other than through `write_app`; a settings example with a reserved name or a forbidden key |

`sdk-allowance.txt` at your root lists what is still allowed: `file | rule | count | reason`. It only shrinks: a line whose count
is higher than what is found fails. P6, P7 and P8 take no allowance.

## Start a server for a test

```python
from drishti_sdk.run.server import server
with server(modules=[dmod], seconds=120) as s:           # free port, scratch data folder, demo and network off; stopped by exact pid
    print(s.url)
```

`python -m drishti_sdk.run.harness start-check --home <install> --module m.dmod --expect-module m --only-modules` boots, reads the public
answers and prints each failed check (exit 0 passed, 1 failed, 2 did not start). Leak words are read from `<home>/sdk/resources/leak-words.json`.

## Documentation guards

`python -m drishti_sdk.docs.guards <repository root>` runs six rules over the tracked files; `--rule links --rule headers` runs some.
`docs-allowance.txt` at the root (`file | rule | count | reason`) lists what is still allowed and only shrinks.

## Examples

`drishti-sdk/python/examples/` holds runnable files: `settings_layers.py` (a scratch settings folder, the layered list and
`write_app`) and `conformance_check.py` (a scratch application with one breach).
