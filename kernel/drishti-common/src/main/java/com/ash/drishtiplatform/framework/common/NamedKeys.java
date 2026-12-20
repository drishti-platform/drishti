/*
 * Project Drishti · Any data. Any domain. One grammar.
 *
 * Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
 * All rights reserved.
 *
 * PROPRIETARY AND CONFIDENTIAL.
 *
 * This file is the confidential and proprietary property of Ashutosh Sinha.
 * Unauthorised copying, use, modification, distribution or disclosure of this
 * file, via any medium, is strictly prohibited except with the express prior
 * written permission of the copyright holder.
 *
 * See the LICENSE file in the root of this repository for the full terms.
 */
package com.ash.drishtiplatform.framework.common;

import java.util.regex.Pattern;

/**
 * The settings whose last part is a name someone gave (a kind, a role, a node, a field), not a word of Drishti's: {@code
 * drishti.security.roles.<role>.rows.<kind>}, {@code drishti.sources.routes.<kind>}, a connector's {@code mode.<kind>}. Whether a setting is a
 * file or a folder is read from how its key ends ({@code -path}, {@code .dir}); such a name may end the same way ({@code exposure-path}) and its
 * value is never one. The one list, asked by both places that take relative paths under the install folder: the server's settings
 * (the launch roots) and a connector's ({@link NamedResources#anchored}).
 */
public final class NamedKeys {

    /** The server's settings that map a name to a value; {@code access} is a module's, by role and node ({@code drishti.var.access.<role>.<node>}). */
    private static final Pattern SERVER = Pattern.compile("^drishti\\.(?:"
            + "security\\.roles\\.[^.]+\\.rows|security\\.oidc\\.role-map|sources\\.(?:routes|defaults)|search\\.(?:columns|pivot)"
            + "|graph\\.(?:badges|impact\\.measures|impact\\.formats)|links\\.kinds|approvals\\.due-days|collab\\.retention\\.kinds|memory\\.weights"
            + "|homes\\.roles|mcp\\.(?:server-roles|tool-roles|server-features)|embed\\.scopes|packs\\.registry\\.trusted-keys|packs\\.kinds"
            + "|analytics\\.exec\\.nodes|.+\\.access)\\.[^.].*$");

    /** The same of a connector, in its file or as {@code drishti.sources.connectors.<name>.settings.*}: by kind, by field, by queue. */
    private static final Pattern CONNECTOR = Pattern.compile("^(?:drishti\\.sources\\.(?:connectors|plugins)\\.[^.]+\\.settings\\.)?(?:.+\\.)?"
            + "(?:table|mode|kind|id-field|metadata-location|set|bind|aliases|header|fields|rows|also-group-by|routes)\\.[^.]+$");

    private NamedKeys() {
    }

    /** Whether the key of a server's setting ends in a name, so its ending says nothing about its value. */
    public static boolean server(String key) {
        return SERVER.matcher(key).matches() || key.startsWith("drishti.sources.") && connector(key);
    }

    /** Whether the key of a connector's setting ends in a name. */
    public static boolean connector(String key) {
        return CONNECTOR.matcher(key).matches();
    }
}
