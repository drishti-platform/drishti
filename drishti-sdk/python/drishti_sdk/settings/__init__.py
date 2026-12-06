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

"""The settings files: the format, the layered list of one settings folder, and the one guarded writer. Standard library only.

A tool resolves its settings in one line::

    argv, given = settings.pop_option(sys.argv[1:])
    named = settings.named(given)            # --settings as given, else the layered files of DRISHTI_ENVS
    keys = settings.read_all(named)
"""
from __future__ import annotations

from drishti_sdk.settings._format import (PROPERTY, SettingsError, check, console_keys, env_name, files, java_flag, named_server, origins,
                                          pop_option, pop_profile, profile_of, read, read_all, resolve, server_url, with_profiles)
from drishti_sdk.settings._layers import (BASE, CONSOLE, ENVS, FORBIDDEN_IN_APP, RESERVED, SECRETS, WriteRefused, app_file, app_problems,
                                          envs_dir, layered, named, problems, write_app)

__all__ = ["BASE", "CONSOLE", "ENVS", "FORBIDDEN_IN_APP", "PROPERTY", "RESERVED", "SECRETS", "SettingsError", "WriteRefused", "app_file",
           "app_problems", "check", "console_keys", "env_name", "envs_dir", "files", "java_flag", "layered", "named", "named_server",
           "origins", "pop_option", "pop_profile", "problems", "profile_of", "read", "read_all", "resolve", "server_url", "write_app",
           "with_profiles"]
