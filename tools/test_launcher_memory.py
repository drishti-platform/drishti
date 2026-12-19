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
"""SOAK-05: every server launcher Drishti ships sets the native memory settings CLUSTER_GUIDE.md (*Resident memory*) recommends:
MALLOC_ARENA_MAX=2 (glibc only, so not on Windows), -XX:MaxDirectMemorySize=256m, -XX:TrimNativeHeapInterval=60000,
-Djdk.nio.maxCachedBufferSize=262144 (the 2.9.6 direct-memory exhaustion) and -XX:NativeMemoryTracking=summary. The started launchers
give the 256m base and add what tools/lake/memory_caps.py sizes after it; an IntelliJ run configuration has no step that sizes, so it gives
the sum once, the base plus Arrow's exchange budget (768m), with that budget as -Ddrishti.arrow.max-bytes. The production
launchers also dump the heap on OutOfMemoryError and keep a rotated GC log; every lake loader caps the cached buffers too; and the JVM
accepts the flags.

    python3 -m unittest -q tools/test_launcher_memory.py
"""
from __future__ import annotations

import importlib.util
import os
import shutil
import subprocess
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
_SPEC = importlib.util.spec_from_file_location("drishti_memory_caps", ROOT / "tools" / "lake" / "memory_caps.py")
CAPS = importlib.util.module_from_spec(_SPEC)
_SPEC.loader.exec_module(CAPS)
FLAGS = (f"-XX:MaxDirectMemorySize={CAPS.BASE_MB}m", "-XX:TrimNativeHeapInterval=60000", "-Djdk.nio.maxCachedBufferSize=262144", "-XX:NativeMemoryTracking=summary",
         "--add-opens=java.base/java.nio=ALL-UNNAMED")   # the hot memory's zero-copy reads (H12 health is DEGRADED without it)
DIAGNOSTICS = ("HeapDumpOnOutOfMemoryError", "HeapDumpPath=", "-Xlog:gc*:file=", "filecount=5,filesize=20m")
PRODUCTION = ("tools/launch/serverstart.py", "deploy/jvm/server-service.args", "deploy/jvm/server-container.args")   # the images and the unit run java @server.args
LAUNCHERS = {  # file: whether it sets MALLOC_ARENA_MAX too (drishti.py start server sets it everywhere: Windows ignores it)
    "tools/launch/serverstart.py": True,
    "deploy/jvm/server-service.args": False,
    "deploy/jvm/server-container.args": False,
}


class LauncherMemory(unittest.TestCase):
    def test_every_server_launcher_sets_the_native_memory_settings(self):
        for rel, arenas in LAUNCHERS.items():
            text = (ROOT / rel).read_text(encoding="utf-8")
            with self.subTest(rel):
                for flag in self.flags(rel):
                    self.assertIn(flag.split("=")[0].replace("-XX:", ""), text)
                    self.assertTrue(flag in text or f'"{flag}"' in text or f"'{flag}'" in text, flag)
                if arenas:
                    self.assertIn("MALLOC_ARENA_MAX", text)
                else:
                    code = "\n".join(line for line in text.splitlines() if not line.lstrip().startswith("#"))
                    self.assertNotIn("MALLOC_ARENA_MAX", code, "glibc only: not set on Windows")
        self.assertIn("MALLOC_ARENA_MAX", (ROOT / "deploy/docker/compose.yaml").read_text(encoding="utf-8"))
        self.assertIn("MALLOC_ARENA_MAX=2", (ROOT / "deploy/docker/ecs/server.Dockerfile").read_text(encoding="utf-8"))

    @staticmethod
    def flags(rel: str) -> tuple:
        """The flags ``rel`` must give: an IntelliJ run configuration the direct memory sized once (the base plus Arrow's exchange budget,
        and that budget for Arrow); a started launcher the base, which it raises by what memory_caps.py sizes."""
        return FLAGS

    def test_the_ide_server_launchers_take_the_flags_from_the_one_function(self):
        """A server launcher of the IDE runs tools/ide_launch.py, which runs drishti.py start server: the JVM options are serverstart.jvm_flags,
        the function the terminal runs, so no flag is written in a launcher (and none twice)."""
        import sys
        sys.path[:0] = [str(ROOT / "tools"), str(ROOT / "tools" / "launch")]
        import serverstart
        flags = serverstart.jvm_flags(Path("/d"), "2g")
        for f in (*FLAGS, *[d for d in DIAGNOSTICS]):
            self.assertTrue(any(f.split("=")[0] in x for x in flags), f)
        servers = sorted((ROOT / "drishti-console" / "run-configs").glob("Drishti run server*.run.xml"))
        self.assertEqual(len(servers), 3)
        for f in servers:
            text = f.read_text(encoding="utf-8")
            with self.subTest(f.name):
                self.assertIn("tools/ide_launch.py", text)
                self.assertNotIn("MaxDirectMemorySize", text)
                self.assertNotIn("VM_PARAMETERS", text)

    def test_production_launchers_dump_the_heap_and_log_gc(self):
        for rel in PRODUCTION:
            text = (ROOT / rel).read_text(encoding="utf-8")
            with self.subTest(rel):
                for d in DIAGNOSTICS:
                    self.assertIn(d, text)

    def test_every_lake_loader_caps_the_cached_buffers(self):
        for p in (ROOT / "deploy/aws/ecs/templates/lake-task.json", ROOT / "tools/javacmd.py"):
            with self.subTest(p.name):
                self.assertIn("jdk.nio.maxCachedBufferSize=", p.read_text(encoding="utf-8"))
        # the store loaders (drishti.py data load) start every loader JVM through javacmd.java_cmd, which adds the cap
        import sys
        sys.path.insert(0, str(ROOT / "tools"))
        import javacmd
        import storeload
        javacmd._VERSIONS.setdefault("java", 21)            # no java is run: the command line is only built
        for store in sorted(storeload.STORES):
            if store in ("delta", "iceberg", "postgres", "aerospike"):
                continue                                    # Python first (load_rows.py starts the one Lake loader through javacmd, below)
            with self.subTest(store):
                _, steps = storeload.plan(store, [], 10, 1, [], data=ROOT / "data", env={}, cwd=ROOT, java="java", jar="drishti-server-exec.jar")
                javas = [s for s in steps if s[0] == "java"]
                self.assertEqual(len(javas), 1)               # the one demo tar, one loader run
                for s in javas:
                    self.assertIn("-Djdk.nio.maxCachedBufferSize=262144", s)
        for store in ("iceberg", "postgres", "aerospike"):
            with self.subTest(store + " via load_rows"):
                _, steps = storeload.plan(store, [], 10, 1, [], data=ROOT / "data", env={}, cwd=ROOT, java="java", jar="drishti-server-exec.jar")
                self.assertTrue(steps[1][1].endswith("load_rows.py"), steps[1])

    def test_the_iceberg_loader_starts_through_javacmd_too(self):
        text = (ROOT / "tools/lake/loaderows.py").read_text(encoding="utf-8")        # data load --store iceberg: load_rows.py -> loaderows.load
        self.assertIn("java_cmd(java_bin", text)

    def test_the_stack_starts_each_server_with_them(self):
        """drishti.py start cluster starts every node through drishti.py start server, which sets them (one launcher, not two)."""
        text = (ROOT / "tools/launch/clusterctl.py").read_text(encoding="utf-8")
        self.assertIn('run_command("server", "start"', text)
        self.assertNotIn("-XX:MaxDirectMemorySize", text)
        self.assertIn('env.setdefault("MALLOC_ARENA_MAX", "2")', (ROOT / "tools/launch/serverstart.py").read_text(encoding="utf-8"))

    def test_compact_headers_and_native_access_on_25(self):
        """2.9.7 (D5, PO-8) and i12 (Java 25 only): every launcher through javacmd adds -XX:+UseCompactObjectHeaders and
        --enable-native-access=ALL-UNNAMED (a flag given wins); the images and the unit add compact headers with no version test and never
        -XX:+ZGenerational (obsolete on 25: ZGC is generational only); a real JDK 25 accepts what it gets."""
        import sys
        sys.path.insert(0, str(ROOT / "tools"))
        import tempfile
        import javacmd
        holder = tempfile.TemporaryDirectory(prefix="drishti-launcher-")
        self.addCleanup(holder.cleanup)
        self.tmp = Path(holder.name)
        cmd = javacmd.java_cmd("/fake/java", ["-version"], tmp=self.tmp)
        self.assertIn(javacmd.COMPACT, cmd)
        self.assertIn(javacmd.NATIVE_ACCESS, cmd)
        self.assertEqual(javacmd.java_cmd("/fake/java", ["-XX:-UseCompactObjectHeaders"], tmp=self.tmp).count(
            javacmd.COMPACT), 0, "a flag given wins")
        self.assertEqual(javacmd.java_cmd("/fake/java", ["--enable-native-access=M"], tmp=self.tmp).count(
            javacmd.NATIVE_ACCESS), 0, "a flag given wins")
        for rel in ("deploy/docker/server.Dockerfile", "deploy/docker/ecs/server-entrypoint.sh", "deploy/systemd/prod/drishti-server.service"):
            text = (ROOT / rel).read_text(encoding="utf-8")
            with self.subTest(rel):
                self.assertIn("-XX:+UseCompactObjectHeaders", text)
                self.assertNotIn("-XX:+ZGenerational", text)
                self.assertNotIn("java.specification.version", text)    # no version branch: one JDK
                self.assertIn("server.args", text)                     # the generated options: ZGC is there
        for rel in ("deploy/jvm/server-container.args", "deploy/jvm/server-service.args"):
            self.assertIn("-XX:+UseZGC", (ROOT / rel).read_text(encoding="utf-8"), rel)
        java = Path("/usr/lib/jvm/java-25-openjdk-amd64") / "bin" / "java"
        if java.exists():
            r = subprocess.run([str(java), "-XX:+UseZGC", *javacmd.version_flags(java), "-version"], capture_output=True, text=True, timeout=60)
            self.assertEqual(r.returncode, 0, r.stderr)
            self.assertNotIn("WARNING", r.stderr)

    def test_java_accepts_the_flags(self):
        home = os.environ.get("JAVA_HOME")
        java = str(Path(home) / "bin" / "java") if home else shutil.which("java")
        if not java or not Path(java).exists() and not shutil.which(java):
            self.skipTest("no java")
        r = subprocess.run([java, *FLAGS, "-version"], capture_output=True, text=True, timeout=60)
        self.assertEqual(r.returncode, 0, r.stderr)


if __name__ == "__main__":
    unittest.main()


# --- test tags (tools/test_tags.py) ---
import pytest as _tag_pytest  # noqa: E402
_TAGGED = ['kernel']
_mine = globals().get('pytestmark', [])
pytestmark = [*(_mine if isinstance(_mine, (list, tuple)) else [_mine]), *(getattr(_tag_pytest.mark, _t) for _t in _TAGGED)]
