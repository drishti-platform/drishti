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

"""The console's one mirror of the kernel's two name rules (no imports beyond re, so any console module can use it):
a module's id (kernel ModuleIds: letters, digits and "_", at least one letter; no hyphen since i9f) and a Home's or a lens's name
(kernel HomeIds: a role's name with "-" or a module's own, named like the module with "_"). Compared with the kernel's by
tests/test_module_id_rule_console.py and tests/test_home_id_rule_console.py; no other pattern in the console may judge these names."""
import re

MODULE_ID_CHARS = r"[a-z0-9][a-z0-9_]{0,63}"
MODULE_ID = re.compile(r"^(?=[^a-z]*[a-z])[a-z0-9][a-z0-9_]{0,63}$")
HOME_ID = re.compile(r"^[a-z][a-z0-9_-]{1,63}$")


def module_id(text: str) -> bool:
    """True when ``text`` is a module id."""
    return bool(MODULE_ID.match(text or ""))


def home_id(text: str) -> bool:
    """True when ``text`` is a Home's or a lens's name."""
    return bool(HOME_ID.match(text or ""))
