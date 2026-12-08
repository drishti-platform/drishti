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

"""A compute worker process (docs/guides/bi/README.md section 7.2), started and watched by the node's one worker supervisor.

The supervisor starts it (``boot.py drishti_compute.worker --engines ...``), lays the wire (``channel``) and the sandbox (``guard``) first on
its path and speaks to it in frames: a call's body is the request as JSON, its answer a result (rows, tables, meta, files as JSON) or an error
whose code says what kind (``DRC-4002`` a refusal in words, ``DRC-2072`` a limit, ``DRC-7001`` a crash, ``DRC-9000`` a failure, ``DRC-5010``
cancelled). The mode, the isolation and the limits come from the supervisor's environment, never from arguments. ``print`` in an engine goes to
standard error, which the supervisor logs, so it cannot corrupt the wire. Data travels as Arrow files in the request's scratch folder: inputs in
``in/``, large results written to ``out/``.

One call at a time. Two modes:

- **fork** (Linux, macOS): the engines are imported once here; each request runs in a forked child with a fresh copy of that memory, its own
  limits and the sandbox, and exits when done: nothing a request leaves behind reaches the next one. The supervisor learns the child's pid
  (``started``) and stops that request alone.
- **warm** (Windows, where there is no fork): the request runs in this process; afterwards registered caches are cleared, the scratch folder
  released and the sandbox closed to writes. The supervisor replaces the worker after ``recycle-after`` requests or any error.
"""
from __future__ import annotations

import _thread
import argparse
import gc
import importlib
import json
import math
import os
import signal
import sys
import time
import traceback

from . import __version__, arrow, engine as contract

import channel  # noqa: E402 (the supervisor's wire, first on the path)
import guard  # noqa: E402 (the supervisor's sandbox and limits)

_OUT_NAME = "out"
E_REFUSED, E_LIMIT, E_CRASHED, E_FAILED, E_CANCELLED = "DRC-4002", "DRC-2072", "DRC-7001", "DRC-9000", "DRC-5010"


def _clean(v):
    """JSON values only: NaN and infinities become null, numpy scalars and memoryviews become numbers and lists."""
    if isinstance(v, float):
        return v if math.isfinite(v) else None
    if isinstance(v, dict):
        return {str(k): _clean(x) for k, x in v.items()}
    if isinstance(v, (list, tuple)):
        return [_clean(x) for x in v]
    if isinstance(v, (str, int, bool)) or v is None:
        return v
    if isinstance(v, memoryview):
        return [_clean(x) for x in v.tolist()]
    item = getattr(v, "item", None)  # numpy scalar, without importing numpy
    if callable(item):
        try:
            return _clean(item())
        except (TypeError, ValueError):
            pass
    tolist = getattr(v, "tolist", None)
    if callable(tolist):
        return _clean(tolist())
    return str(v)


def load_engines(entries: list[str]) -> dict:
    engines = {}
    for entry in entries:
        module, _, cls = entry.partition(":")
        obj = getattr(importlib.import_module(module), cls)
        engines[entry] = obj() if isinstance(obj, type) else obj
    return engines


def _body(m: dict) -> bytes:
    return json.dumps(_clean(m), separators=(",", ":"), allow_nan=False).encode("utf-8")


class Worker:
    def __init__(self, args, ch, settings: dict, isolation: dict):
        self.args = args
        self.ch = ch
        mode = settings["mode"]
        self.mode = mode if mode in ("fork", "warm") else ("fork" if hasattr(os, "fork") else "warm")
        if self.mode == "fork" and not hasattr(os, "fork"):
            self.mode = "warm"
        self.isolate = settings["isolation"]
        self.memory = int(settings["memory"])
        self.cpu_seconds = int(settings["cpu_seconds"])
        self.engines = load_engines(args.engines.split(","))
        self.first = args.engines.split(",")[0]
        self.sandbox = guard.Sandbox()
        self.home = os.getcwd()
        self.isolation = isolation
        self.child = 0                                     # the forked child of the call being run (fork mode)
        self.cancelled = False

    # ------------------------------------------------------------------------------------------------------- one request
    def execute(self, call_id: int, msg: dict) -> None:
        """Runs one request and sends its result or error (in the fork child, or in this process when warm)."""
        rid = msg["id"]
        scratch = msg["scratch"]
        req = contract.Request(id=rid, kind=msg.get("kind", ""), params=msg.get("params") or {}, user=msg.get("user", ""),
                               roles=tuple(msg.get("roles") or ()), view_signature=msg.get("viewSignature", ""),
                               cls=msg.get("cls", "interactive"), seed=int(msg.get("seed") or 0), scratch=scratch,
                               chunk=msg.get("chunk"))
        inputs = contract.Inputs(scratch, msg.get("inputs") or {})

        def report(d):
            done, of = d.get("done"), d.get("of")
            frac = min(1.0, done / of) if isinstance(done, (int, float)) and isinstance(of, (int, float)) and of > 0 else 0.0
            self.ch.progress(call_id, frac, json.dumps(_clean(d), separators=(",", ":"), allow_nan=False))

        progress = contract.Progress(report)
        self.sandbox.refused = None
        try:
            entry = msg.get("engine") or self.first
            eng = self.engines.get(entry)
            if eng is None:
                raise contract.ComputeError(f"this pool has no engine {entry}")
            kinds = tuple(getattr(eng, "kinds", ()) or ())
            if kinds and req.kind not in kinds:
                raise contract.ComputeError(f"the engine computes {', '.join(kinds)}, not '{req.kind}'")
            result = eng.compute(req, inputs, progress)
            self.ch.result(call_id, _body(self._answer(scratch, result)))
        except contract.ComputeError as e:
            self.ch.error(call_id, E_REFUSED, str(e))
        except KeyboardInterrupt:
            self.ch.error(call_id, E_CANCELLED, "the computation was cancelled")
        except MemoryError:
            self.ch.error(call_id, E_LIMIT, "the computation passed its memory limit")
        except Exception as e:  # noqa: BLE001 - every other failure is "failed", its traceback to the log only
            if self.sandbox.refused is not None:
                self.ch.error(call_id, E_LIMIT, f"the compute sandbox refused {self.sandbox.refused}")
            else:
                sys.stderr.write(f"drishti-compute {rid}: the engine failed\n{traceback.format_exc()}")
                sys.stderr.flush()
                self.ch.error(call_id, E_FAILED, f"the computation failed ({type(e).__name__})")
        finally:
            inputs.close()

    def _answer(self, scratch: str, result) -> dict:
        if isinstance(result, dict):
            result = contract.Result(**result)
        elif isinstance(result, list):
            result = contract.Result(rows=result)
        elif not isinstance(result, contract.Result):
            raise TypeError("an engine returns a Result")
        tables = {}
        if result.tables:
            out = os.path.join(scratch, _OUT_NAME)
            os.makedirs(out, exist_ok=True)
            for name, t in result.tables.items():
                if not isinstance(name, str) or not name.replace("-", "").replace("_", "").replace(".", "").isalnum():
                    raise contract.ComputeError(f"a result table's name is letters, digits, dots, hyphens and underscores, not '{name}'")
                rel = f"{_OUT_NAME}/{name}.arrows"
                path = os.path.join(scratch, _OUT_NAME, name + ".arrows")
                if isinstance(t, arrow.Table):
                    arrow.write_file(t, path)
                else:  # a pyarrow table
                    import pyarrow as pa  # noqa: WPS433
                    with pa.OSFile(path, "wb") as sink, pa.ipc.new_stream(sink, t.schema) as w:
                        w.write_table(t)
                tables[name] = rel
        files = {}
        for name in result.files or []:
            if not isinstance(name, str) or not name.replace("-", "").replace("_", "").replace(".", "").isalnum() or name.startswith("."):
                raise contract.ComputeError(f"a result file's name is letters, digits, dots, hyphens and underscores, not '{name}'")
            if not os.path.isfile(os.path.join(scratch, _OUT_NAME, name)):
                raise contract.ComputeError(f"the engine names a result file it did not write: {name}")
            files[name] = f"{_OUT_NAME}/{name}"
        meta = dict(result.meta or {})
        return {"rows": result.rows, "tables": tables, "meta": meta, "files": files}

    # ------------------------------------------------------------------------------------------------------- the two modes
    def on_cancel(self, call_id: int) -> None:
        """Called on the channel's reader thread: stops the call's child (fork), or interrupts the call (warm)."""
        self.cancelled = True
        if self.mode == "fork":
            if self.child > 0:
                try:
                    os.kill(self.child, signal.SIGKILL)
                except OSError:
                    pass
        else:
            _thread.interrupt_main()

    def run_forked(self, call) -> None:
        msg = json.loads(call.body.decode("utf-8"))
        go_r, go_w = os.pipe()
        ans_r, ans_w = os.pipe()
        self.cancelled = False
        parent = os.getpid()
        pid = os.fork()
        if pid == 0:
            code = 0
            try:
                _die_with_parent(parent)
                os.close(go_w)
                os.close(ans_r)
                os.read(go_r, 1)  # wait until the parent has said "started": frames never interleave
                os.close(go_r)
                signal.signal(signal.SIGTERM, signal.SIG_DFL)
                os.chdir(msg["scratch"])
                guard.set_limits(self.memory, int(msg.get("cpuSeconds") or self.cpu_seconds))
                self.sandbox.scratch = msg["scratch"]
                if self.isolate == "strict":
                    guard.restrict_files(msg["scratch"])          # the kernel's own rule (Landlock), before any engine code
                self.sandbox.install()
                self.execute(call.id, msg)
                os.write(ans_w, b"1")                              # the answer (result or error) is out
            except BaseException:  # noqa: BLE001 - the child must never return into the parent's loop
                code = 70
                try:
                    sys.stderr.write(traceback.format_exc())
                    sys.stderr.flush()
                except BaseException:  # noqa: BLE001
                    pass
            finally:
                os._exit(code)
        os.close(go_r)
        os.close(ans_w)
        self.child = pid
        self.ch.started(call.id, pid)
        os.write(go_w, b"g")
        os.close(go_w)
        _, status = os.waitpid(pid, 0)
        self.child = 0
        answered = os.read(ans_r, 1) == b"1"
        os.close(ans_r)
        if self.cancelled:
            self.ch.error(call.id, E_CANCELLED, "the computation was cancelled")
        elif os.WIFSIGNALED(status):
            sig = os.WTERMSIG(status)
            if sig == signal.SIGXCPU:
                self.ch.error(call.id, E_LIMIT, "the computation passed its CPU-time limit and was stopped")
            elif sig == signal.SIGKILL:
                self.ch.error(call.id, E_LIMIT, "the computation was killed (memory or a limit of the machine)")
            else:
                name = signal.Signals(sig).name if sig in signal.Signals._value2member_map_ else f"signal {sig}"
                self.ch.error(call.id, E_CRASHED, f"the computation crashed ({name})")
        elif os.WEXITSTATUS(status) != 0:
            self.ch.error(call.id, E_CRASHED, f"the computation crashed (exit code {os.WEXITSTATUS(status)})")
        elif not answered:
            self.ch.error(call.id, E_CRASHED, "the computation crashed (it ended without an answer)")

    def run_warm(self, call) -> None:
        msg = json.loads(call.body.decode("utf-8"))
        self.cancelled = False
        try:
            os.chdir(msg["scratch"])
            self.sandbox.scratch = msg["scratch"]
            self.execute(call.id, msg)
        finally:
            self.sandbox.scratch = None
            os.chdir(self.home)
            contract.clear_caches()
            gc.collect()

    def serve(self) -> int:
        warm = self.mode == "warm"
        if warm:
            guard.start_watchdog(self.memory)
            self.sandbox.install()  # after the engines' imports, before any request
        self.ch.ready(mode=self.mode, sdk=__version__, isolation=self.isolate, **self.isolation,
                      engines=",".join(f"{k}={'+'.join(getattr(v, 'kinds', ()) or ())}" for k, v in self.engines.items()))
        for call in self.ch.calls(on_cancel=self.on_cancel):
            self.ch.running(call)
            try:
                try:
                    (self.run_warm if warm else self.run_forked)(call)
                except KeyboardInterrupt:                           # a cancel that came between two statements
                    self.ch.error(call.id, E_CANCELLED, "the computation was cancelled")
                except (ValueError, KeyError) as e:                 # a body that is not a request: the host's bug, said in words
                    self.ch.error(call.id, "ENG-7002", f"the call's body is not a request ({type(e).__name__})")
            finally:
                self.ch.running(None)
        return 0


def _die_with_parent(parent: int) -> None:
    """Linux: the request's child gets SIGKILL when its worker dies (PR_SET_PDEATHSIG), so a worker killed by the supervisor or the machine's
    memory killer does not leave its request running on and answering no one."""
    if sys.platform.startswith("linux"):
        try:
            import ctypes  # noqa: WPS433

            ctypes.CDLL(None, use_errno=True).prctl(1, int(signal.SIGKILL), 0, 0, 0)
        except (OSError, AttributeError):
            pass
    if os.getppid() != parent:                                 # the worker died between the fork and now
        os._exit(70)


THREAD_VARIABLES = ("OMP_NUM_THREADS", "OPENBLAS_NUM_THREADS", "MKL_NUM_THREADS", "NUMEXPR_NUM_THREADS", "POLARS_MAX_THREADS")


def cap_threads(n: int, environ=None) -> None:
    """Caps the threads of native libraries (OpenMP, OpenBLAS, MKL, NumExpr, Polars) at ``n`` for this worker and what it forks: without it one
    numpy call takes every core of the node. Set before an engine imports anything; the kernel's ``python.pool.threads`` is the one source."""
    environ = os.environ if environ is None else environ
    for name in THREAD_VARIABLES:
        environ[name] = str(max(1, int(n)))


def host_site_folders() -> list:
    """The node Python's own site-packages folders (what ``host-requires`` libraries live in), in the order ``site`` knows them."""
    import site
    out = []
    try:
        out.extend(site.getsitepackages())
    except AttributeError:  # an old isolated-environment site module
        pass
    user = site.getusersitepackages() if site.ENABLE_USER_SITE else None
    if user:
        out.append(user)
    return [f for f in out if os.path.isdir(f)]


def main(argv=None) -> int:
    p = argparse.ArgumentParser(prog="drishti_compute.worker")
    p.add_argument("--threads", type=int, default=0, help="cap the threads of native libraries (OMP, OpenBLAS, MKL, NumExpr, Polars); 0: no cap")
    p.add_argument("--host-site", action="store_true", help="put the node Python's own site-packages after everything else on the module path")
    p.add_argument("--engines", required=True, help="module:Class[,module:Class...]")
    p.add_argument("--path", action="append", default=[], help="a folder put on the module path (a locked environment's libraries, an administrator's engines)")
    args = p.parse_args(argv)
    if args.threads > 0:
        cap_threads(args.threads)                             # before any engine import: OpenBLAS reads its variable when it loads
    for folder in reversed(args.path):
        sys.path.insert(0, folder)
    if args.host_site:                                         # after the SDK, the module's vendored site and its packages: the module's own win
        for folder in host_site_folders():
            if folder not in sys.path:
                sys.path.append(folder)
    proto = os.fdopen(os.dup(1), "wb")
    os.dup2(2, 1)  # print() in an engine goes to standard error, never into the protocol
    sys.stdout = sys.stderr
    settings = channel.settings()
    started = time.monotonic()
    isolation: dict = {}
    if settings["isolation"] == "strict":                      # before the engines' imports start any thread: unshare needs one thread
        mode = settings["mode"] if settings["mode"] in ("fork", "warm") else ("fork" if hasattr(os, "fork") else "warm")
        why = guard.strict_unavailable(mode)
        if why is None:
            try:
                isolation.update(network=guard.leave_network(), files=f"landlock {guard.landlock_abi()}")
            except OSError as e:
                why = f"the network namespace could not be made ({e})"
        if why is not None:
            sys.stderr.write("the strict sandbox is not available on this machine: " + why + "\n")
            return 3
    ch = channel.Channel(stdout=proto)
    try:
        worker = Worker(args, ch, settings, isolation)
    except BaseException as e:  # noqa: BLE001 - say why, then stop
        sys.stderr.write(traceback.format_exc())
        sys.stderr.write(f"the engines could not be loaded: {type(e).__name__}: {e}\n")
        return 3
    sys.stderr.write(f"drishti-compute {settings['name']}: ready in {time.monotonic() - started:.3f}s ({worker.mode})\n")
    return worker.serve()


if __name__ == "__main__":
    status = main()
    sys.stderr.flush()
    os._exit(status)  # the channel's reader may still be blocked on input: leave without interpreter finalization
