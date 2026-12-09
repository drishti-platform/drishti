# Project Drishti · Any data. Any domain. One grammar.
# Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Proprietary and confidential.
"""Test support: a ``drishti_compute.worker`` process driven over the supervisor's frames (wire 1), as the node's supervisor drives it.

The supervisor's worker library (``boot.py``, ``channel.py``, ``guard.py``) is found in ``DRISHTI_WORKER_LIB`` (a folder) or
``DRISHTI_ENGINE_HOST_JAR`` (the engine-host JAR); a test that needs it skips when neither is set. Nothing is installed.
"""
import json
import os
import struct
import subprocess
import sys

_HEAD = struct.Struct(">BqqH")
CALL, RESULT, ERROR, PROGRESS, SHUTDOWN, STARTED = 2, 3, 4, 6, 7, 8


def host_lib(tmp_path):
    """The folder of boot.py, channel.py and guard.py, or None."""
    folder = os.environ.get("DRISHTI_WORKER_LIB")
    if folder and os.path.isfile(os.path.join(folder, "boot.py")):
        return folder
    jar = os.environ.get("DRISHTI_ENGINE_HOST_JAR")
    if not jar or not os.path.isfile(jar):
        return None
    import zipfile
    to = tmp_path / "hostlib"
    os.makedirs(to, exist_ok=True)
    with zipfile.ZipFile(jar) as z:
        for n in ("boot.py", "channel.py", "guard.py"):
            (to / n).write_bytes(z.read("com/ash/drishtiplatform/api/engine/host/process/" + n))
    return str(to)


class FrameWorker:
    def __init__(self, tmp_path, lib, sdk_paths, engines, mode="fork", isolation="standard", memory=0, cpu_seconds=0, extra_env=None):
        env = {"DRISHTI_WORKER_PATH": os.pathsep.join(sdk_paths), "PATH": os.environ.get("PATH", ""), "PYTHONHASHSEED": "0",
               "SYSTEMROOT": os.environ.get("SYSTEMROOT", ""), "DRISHTI_WORKER_MODE": mode, "DRISHTI_WORKER_ISOLATION": isolation,
               "DRISHTI_WORKER_MEMORY": str(memory), "DRISHTI_WORKER_CPU_SECONDS": str(cpu_seconds), "DRISHTI_WORKER_NAME": "test/w",
               "DRISHTI_WORKER_WIRE": "1", **(extra_env or {})}
        self.tmp = tmp_path
        self.p = subprocess.Popen([sys.executable, "-I", "-B", "-W", "ignore", os.path.join(lib, "boot.py"), "drishti_compute.worker", "--engines", engines],
                                  stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, env=env, cwd=str(tmp_path))
        self.ready = self.read()
        assert self.ready is not None and self.ready[0] == 1, "the worker did not say ready (the strict sandbox or an engine refused?)"
        self.n = 0

    def read(self):
        head = self.p.stdout.read(_HEAD.size)
        if len(head) < _HEAD.size:
            return None
        t, i, d, ol = _HEAD.unpack(head)
        op = self.p.stdout.read(ol).decode()
        (bl,) = struct.unpack(">i", self.p.stdout.read(4))
        return t, i, op, self.p.stdout.read(bl)

    def send(self, request):
        """One call with the request (a dict, the pool's ``run`` message); the frames it answered with as dicts: ``result``, ``error``,
        ``progress`` (``words``), ``started`` (``pid``); the call ends with the first result or error."""
        self.n += 1
        body = json.dumps({"type": "run", **request}).encode()
        self.p.stdin.write(_HEAD.pack(CALL, self.n, 0, 3) + b"run" + struct.pack(">i", len(body)) + body)
        self.p.stdin.flush()
        out = []
        while True:
            f = self.read()
            if f is None:
                return out
            t, i, op, b = f
            if t == RESULT:
                out.append({"type": "result", **json.loads(b)})
                return out
            if t == ERROR:
                out.append({"type": "error", "code": op, "message": b.decode()})
                return out
            if t == PROGRESS:
                out.append({"type": "progress", "words": op})
            elif t == STARTED:
                out.append({"type": "started", "pid": int(b)})

    def close(self):
        self.p.stdin.write(_HEAD.pack(SHUTDOWN, 0, 0, 0) + struct.pack(">i", 0))
        self.p.stdin.flush()
        self.p.wait(timeout=10)
