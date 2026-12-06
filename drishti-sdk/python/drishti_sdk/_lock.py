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

"""One portable exclusive file lock (internal): ``msvcrt.locking`` on Windows, ``fcntl`` elsewhere. Standard library only."""
from __future__ import annotations

import contextlib
import os
import time
from pathlib import Path
from typing import Iterator


def _try(fd: int) -> bool:
    try:
        if os.name == "nt":
            import msvcrt
            os.lseek(fd, 0, os.SEEK_SET)
            msvcrt.locking(fd, msvcrt.LK_NBLCK, 1)
        else:
            import fcntl
            fcntl.flock(fd, fcntl.LOCK_EX | fcntl.LOCK_NB)
        return True
    except OSError:
        return False


def _release(fd: int) -> None:
    try:
        if os.name == "nt":
            import msvcrt
            os.lseek(fd, 0, os.SEEK_SET)
            msvcrt.locking(fd, msvcrt.LK_UNLCK, 1)
        else:
            import fcntl
            fcntl.flock(fd, fcntl.LOCK_UN)
    except OSError:
        pass


@contextlib.contextmanager
def locked(file: str | os.PathLike[str], seconds: float = 60.0, poll: float = 0.05) -> Iterator[None]:
    """Holds the exclusive lock of ``file`` (made when missing) for the block; ``TimeoutError`` naming the file after ``seconds``."""
    path = Path(file)
    path.parent.mkdir(parents=True, exist_ok=True)
    fd = os.open(str(path), os.O_RDWR | os.O_CREAT, 0o644)
    try:
        if os.name == "nt" and os.fstat(fd).st_size == 0:
            os.write(fd, b"0")                                  # msvcrt locks a byte range: the file needs a byte
        end = time.monotonic() + seconds
        while not _try(fd):
            if time.monotonic() >= end:
                raise TimeoutError(f"the lock {path} was not free within {seconds:g} s: another process holds it")
            time.sleep(poll)
        try:
            yield
        finally:
            _release(fd)
    finally:
        os.close(fd)
