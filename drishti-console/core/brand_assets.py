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


"""The default logo, favicon and app icons: the one place in the console that names the files of the { eye } brand (amber braces around an eye;
tools/make_icons.py writes the icons). A page, the manifest and /favicon.ico take them from here, and a white label
overrides them with ui.logo, ui.favicon and ui.apple_touch_icon (config/application.yaml) or an edition's branding; no other template, route or
script names a logo file (tests/test_brand_assets_guard.py)."""
from pathlib import Path

IMG = "/static/img"
ICONS_DIR = Path(__file__).resolve().parent.parent / "web" / "static" / "img" / "icons"
LOGO = IMG + "/drishti_logo.svg"                         # adapts to the text colour (theme)
LOGO_ON_LIGHT = IMG + "/drishti_logo-on-light.svg"       # for a fixed light ground (an email, a PDF cover, a light-only page)
LOGO_ON_DARK = IMG + "/drishti_logo-on-dark.svg"         # for a fixed dark ground
FAVICON_SVG = IMG + "/icons/drishti_favicon.svg"
FAVICON_ICO_FILE = ICONS_DIR / "drishti_favicon.ico"     # served at /favicon.ico
APPLE_TOUCH_ICON = IMG + "/icons/drishti_apple-touch-icon.png"
APP_ICONS = [{"src": IMG + "/icons/drishti_icon-192.png", "sizes": "192x192", "type": "image/png", "purpose": "any"},
             {"src": IMG + "/icons/drishti_icon-512.png", "sizes": "512x512", "type": "image/png", "purpose": "any"},
             {"src": IMG + "/icons/drishti_icon-maskable-512.png", "sizes": "512x512", "type": "image/png", "purpose": "maskable"},
             {"src": FAVICON_SVG, "sizes": "any", "type": "image/svg+xml", "purpose": "any"}]


def template_globals() -> dict:
    """What the templates may use as BRAND_ASSETS (the defaults; a configured value always wins in the page)."""
    return {"logo": LOGO, "logo_on_light": LOGO_ON_LIGHT, "logo_on_dark": LOGO_ON_DARK, "favicon_svg": FAVICON_SVG, "apple_touch_icon": APPLE_TOUCH_ICON}
