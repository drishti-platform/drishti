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

"""The Rachana examples (``docs/guides/examples``): each a ``<name>.sutra.yaml``, a self-contained ``<name>.json`` and a note, its
section of the gallery's ``README.md`` (the section after the line ``<!-- example: <name> -->``). Studio opens them and the help
centre lists them. A name is served only if its two files and its section are present in the directory when asked, so a request
can never name a path."""
from __future__ import annotations

import re
from dataclasses import dataclass
from pathlib import Path

_KIND = re.compile(r"^match:\s*\{[^}]*?\bkind:\s*([A-Za-z0-9_-]+)", re.M)
_NAME = re.compile(r"^[a-z0-9]+(?:-[a-z0-9]+)*$")
_MARK = re.compile(r"^<!-- example: ([a-z0-9-]+) -->\s*$", re.M)


@dataclass(frozen=True)
class Example:
    name: str
    title: str
    kind: str
    yaml: str
    json: str
    readme: str
    directory: Path | None = None       # the folder it was read from (its note is a section of the README.md there)


class Examples:
    """Reads the examples directories on demand (the files are small); safe for concurrent reads. ``directory`` is the framework's gallery;
    ``more()`` lists the others: the ``examples/rachana`` folder of each module the console hosts (module layout), each with its own
    README.md notes. The framework's gallery wins a name two folders share."""

    def __init__(self, directory: Path, default: str = "", more=None):
        self.directory = directory
        self.default = default
        self.more = more or (lambda: [])

    def directories(self) -> list[Path]:
        return [self.directory] + [Path(d) for d in self.more() if Path(d) != self.directory]

    def _homes(self) -> dict[str, Path]:
        """Name -> the folder that holds it complete (its two files and its note)."""
        out: dict[str, Path] = {}
        for d in self.directories():
            if not d.is_dir():
                continue
            notes = self._notes_of(d)
            for p in sorted(d.glob("*.sutra.yaml")):
                name = p.name[: -len(".sutra.yaml")]
                if _NAME.match(name) and name not in out and (d / f"{name}.json").is_file() and name in notes:
                    out[name] = d
        return out

    def names(self) -> list[str]:
        """Every example with all three files, the default first, the rest alphabetically."""
        return sorted(self._homes(), key=lambda n: (n != self.default, n))

    def notes(self) -> dict[str, str]:
        """Every example's note: its section of README.md, its ``##`` heading raised to the note's one ``#`` heading."""
        out: dict[str, str] = {}
        for d in self.directories():
            for k, v in self._notes_of(d).items():
                out.setdefault(k, v)
        return out

    @staticmethod
    def _notes_of(directory: Path) -> dict[str, str]:
        gallery = directory / "README.md"
        text = gallery.read_text(encoding="utf-8") if gallery.is_file() else ""
        marks = list(_MARK.finditer(text))
        out = {}
        for i, m in enumerate(marks):
            body = text[m.end():marks[i + 1].start() if i + 1 < len(marks) else len(text)].strip("\n")
            out[m.group(1)] = re.sub(r"^## ", "# ", body, count=1) + "\n"
        return out

    def get(self, name: str | None) -> Example | None:
        """The named example, or None: names are checked against the files present, never joined into a path first."""
        homes = self._homes()
        if not name or not _NAME.match(name) or name not in homes:
            return None
        d = homes[name]
        text = lambda ext: (d / f"{name}{ext}").read_text(encoding="utf-8")  # noqa: E731
        readme = self._notes_of(d)[name]
        heading = next((ln[2:].strip() for ln in readme.splitlines() if ln.startswith("# ")), name)
        yaml_text = text(".sutra.yaml")
        kind = _KIND.search(yaml_text)
        return Example(name, heading, kind.group(1) if kind else "", yaml_text, text(".json"), readme, d)

    def all(self) -> list[Example]:
        return [e for e in (self.get(n) for n in self.names()) if e]
