#   Project Drishti · Any data. Any domain. One grammar.
#
#   Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
#   All rights reserved.
#
#   PROPRIETARY AND CONFIDENTIAL.
#
#   This file is the confidential and proprietary property of Ashutosh Sinha.
#   Unauthorised copying, use, modification, distribution or disclosure of this
#   file, via any medium, is strictly prohibited except with the express prior
#   written permission of the copyright holder.
#
#   See the LICENSE file in the root of this repository for the full terms.

"""Builds the console's favicon and app icons from the logo mark (concept 3, "Mothership orbit").

The mark is a ring and an amber core with a dashed orbit and three satellites, on a dark tile so it reads on light and dark browser
tabs alike. Sizes of 48 pixels and under drop the orbit (the eye alone). Also writes the drishti_logo*.svg files, drishti_mark.svg,
the logo and icon PNGs of static/img/ and the UI kit's default copies under config/ui-kit/assets/.

    python3 tools/make_icons.py            # writes drishti-console/web/static/img/icons/
    python3 tools/make_icons.py --check    # exit 1 when the committed icons are not what this script makes

Needs Inkscape (SVG to PNG) and ImageMagick (the .ico) on the PATH.
"""
from __future__ import annotations

import argparse
import hashlib
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
IMG = ROOT / "drishti-console" / "web" / "static" / "img"
OUT = IMG / "icons"

TILE, AMBER, INK = "#161B22", "#E8A33D", "#EDEBE4"      # concept 3, "Mothership orbit": the tile, the core, the ink on dark
INK_LIGHT, AMBER_LIGHT = "#14171C", "#B86E0F"           # the same mark on a light ground
# the mark's drawing (viewBox 0 0 120 120): a ring and a core, the dashed orbit, three satellites; sizes of 48 px and under drop the orbit
ORBIT = ('<g transform="rotate(-20 60 60)"><ellipse cx="60" cy="60" rx="50" ry="20" fill="none" stroke="{ink}" stroke-width="{w}" '
         'stroke-dasharray="2 6" stroke-linecap="round"/><circle cx="110" cy="60" r="6" fill="{ink}"/><circle cx="35" cy="77.3" r="6" fill="{ink}"/>'
         '<circle cx="35" cy="42.7" r="4.5" fill="{ink}"/></g>')


def mark_body(ink: str, core: str, *, orbit: bool, heavy: bool = False) -> str:
    """The mark's shapes in a 120 x 120 box."""
    if not orbit:   # the eye alone: a heavy ring and the core
        return f'<circle cx="60" cy="60" r="{36 if heavy else 34}" fill="none" stroke="{ink}" stroke-width="{16 if heavy else 20}"/><circle cx="60" cy="60" r="16" fill="{core}"/>'
    return (ORBIT.format(ink=ink, w=4) + f'<circle cx="60" cy="60" r="20" fill="none" stroke="{ink}" stroke-width="6"/><circle cx="60" cy="60" r="8" fill="{core}"/>')


def icon_svg(*, fill: float, radius: float, heavy: bool, orbit: bool = False) -> str:
    """A square icon: dark tile (corner radius as a fraction of the side), the mark scaled to `fill` of the side."""
    side = 200.0
    scale = side * fill / 120.0
    t = (side - 120.0 * scale) / 2
    r = side * radius
    return f"""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 200 200" width="200" height="200">
  <title>Drishti</title>
  <rect width="200" height="200" rx="{r:.1f}" fill="{TILE}"/>
  <g transform="translate({t:.2f} {t:.2f}) scale({scale:.4f})">{mark_body(INK, AMBER, orbit=orbit, heavy=heavy)}</g>
</svg>
"""


def logo_svg(variant: str) -> str:
    """The framework mark alone: on-dark, on-light, or adaptive (the page's text colour; the core is the accent)."""
    ink, core = {"on-dark": (INK, AMBER), "on-light": (INK_LIGHT, AMBER_LIGHT), "adaptive": ("currentColor", AMBER)}[variant]
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="120" height="120" viewBox="0 0 120 120" role="img" aria-label="Drishti framework mark">'
            f'<title>Drishti</title>{mark_body(ink, core, orbit=True)}</svg>\n')


# name -> (pixels, svg options); the svg files themselves are written too
PNGS = {
    "drishti_favicon-16.png": (16, dict(fill=0.90, radius=0.18, heavy=True)),
    "drishti_favicon-32.png": (32, dict(fill=0.92, radius=0.18, heavy=True)),
    "drishti_favicon-48.png": (48, dict(fill=0.92, radius=0.18, heavy=False)),
    "drishti_apple-touch-icon.png": (180, dict(fill=0.80, radius=0.0, heavy=False, orbit=True)),     # iOS rounds the corners itself
    "drishti_icon-192.png": (192, dict(fill=0.86, radius=0.18, heavy=False, orbit=True)),
    "drishti_icon-512.png": (512, dict(fill=0.86, radius=0.18, heavy=False, orbit=True)),
    "drishti_icon-maskable-512.png": (512, dict(fill=0.66, radius=0.0, heavy=False, orbit=True)),   # mark inside the 80 % safe zone
}
SVGS = {"drishti_favicon.svg": dict(fill=0.92, radius=0.18, heavy=False)}
# the logo files (static/img/), and the same marks the UI kit serves by default (config/ui-kit/assets/): name -> variant
LOGOS = {"drishti_logo.svg": "adaptive", "drishti_logo-on-dark.svg": "on-dark", "drishti_logo-on-light.svg": "on-light", "drishti_mark.svg": "adaptive"}
KIT = ROOT / "config" / "ui-kit" / "assets"
# a copy of an icon for the UI kit: kit path -> generated file
KIT_COPIES = {"icons/favicon.svg": "drishti_favicon.svg", "icons/favicon-32.png": "drishti_favicon-32.png", "icons/icon-192.png": "drishti_icon-192.png",
              "icons/icon-512.png": "drishti_icon-512.png", "logos/drishti-icon.png": "drishti_icon-512.png"}


def build(dest: Path) -> list[Path]:
    for tool in ("inkscape", "convert"):
        if not shutil.which(tool):
            sys.exit(f"make_icons: {tool} is not on the PATH")
    dest.mkdir(parents=True, exist_ok=True)
    made = []
    for name, opts in SVGS.items():
        (dest / name).write_text(icon_svg(**opts), encoding="utf-8")
        made.append(dest / name)
    with tempfile.TemporaryDirectory() as tmp:
        for name, (px, opts) in PNGS.items():
            src = Path(tmp) / (name + ".svg")
            src.write_text(icon_svg(**opts), encoding="utf-8")
            subprocess.run(["inkscape", str(src), "--export-type=png", f"--export-filename={dest / name}",
                            f"--export-width={px}", f"--export-height={px}"], check=True, capture_output=True)
            made.append(dest / name)
    if dest == OUT:   # the logo files and the UI kit's copies belong to the committed tree only
        for name, variant in LOGOS.items():
            (IMG / name).write_text(logo_svg(variant), encoding="utf-8")
            made.append(IMG / name)
        _png(IMG / "drishti_logo-on-light.svg", IMG / "drishti_logo.png", 512)
        _png(IMG / "drishti_logo-on-dark.svg", IMG / "drishti_logo-on-dark.png", 512)
        shutil.copyfile(OUT / "drishti_icon-512.png", IMG / "drishti_icon.png")
        made += [IMG / "drishti_logo.png", IMG / "drishti_logo-on-dark.png", IMG / "drishti_icon.png"]
    ico = dest / "drishti_favicon.ico"
    subprocess.run(["convert", str(dest / "drishti_favicon-16.png"), str(dest / "drishti_favicon-32.png"), str(dest / "drishti_favicon-48.png"), str(ico)],
                   check=True, capture_output=True)
    made.append(ico)
    if dest == OUT:
        for kit, src in KIT_COPIES.items():
            shutil.copyfile(OUT / src, KIT / kit)
        shutil.copyfile(IMG / "drishti_logo.png", KIT / "logos" / "drishti-logo.png")
        shutil.copyfile(IMG / "drishti_mark.svg", KIT / "logos" / "drishti-mark.svg")
    return made


def _png(svg: Path, png: Path, px: int) -> None:
    subprocess.run(["inkscape", str(svg), "--export-type=png", f"--export-filename={png}", f"--export-width={px}", f"--export-height={px}"],
                   check=True, capture_output=True)


def digest(p: Path) -> str:
    return hashlib.sha256(p.read_bytes()).hexdigest()


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--check", action="store_true", help="compare the SVG icons with the committed ones (PNG output varies by renderer version)")
    args = ap.parse_args(argv)
    if args.check:
        stale = [n for n, o in SVGS.items() if not (OUT / n).is_file() or (OUT / n).read_text(encoding="utf-8") != icon_svg(**o)]
        stale += [n for n, v in LOGOS.items() if not (IMG / n).is_file() or (IMG / n).read_text(encoding="utf-8") != logo_svg(v)]
        missing = [n for n in [*PNGS, "drishti_favicon.ico"] if not (OUT / n).is_file()]
        for n in stale + missing:
            print(f"make_icons: {n} is stale or missing; run python3 tools/make_icons.py")
        return 1 if stale or missing else 0
    for p in build(OUT):
        print(f"{p.relative_to(ROOT)}  {p.stat().st_size:,} bytes")
    return 0


if __name__ == "__main__":
    __import__("sys").path.append(str(__import__("pathlib").Path(__file__).resolve().parents[0])); import javacmd; javacmd.use_drishti_tmp()   # the temp folder is Drishti's, never /tmp
    sys.exit(main())
