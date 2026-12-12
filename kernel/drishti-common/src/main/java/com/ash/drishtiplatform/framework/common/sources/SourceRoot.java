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
 */
package com.ash.drishtiplatform.framework.common.sources;

import com.ash.drishtiplatform.api.engine.Health;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * A source root: an unmanaged lake entry ({@code config/lakes/<name>.yaml} with {@code managed: false}) that an administrator named as a
 * place users may read external tables from (plans/i10-external-models.md, decisions D1 and D3). Drishti never writes into it.
 *
 * @param name        the root's name (its file's name); the permission is {@code sources:declare:<name>}
 * @param folder      the resolved absolute folder
 * @param description what it is, for the pickers
 * @param secrets     the credential settings by name, each a reference ({@code ${ENV}} or {@code file:/path}), never a value
 * @param file        the lake file it was read from
 */
public record SourceRoot(String name, Path folder, String description, Map<String, String> secrets, Path file) {

    public SourceRoot {
        secrets = Map.copyOf(secrets);
    }

    /** The permission that lets a role declare tables under this root (administrators hold every permission). */
    public String permission() {
        return permissionOf(name);
    }

    /** The permission family of the roots ({@code RoleDefinition.PERMISSION_FAMILIES} lists the same text; a test keeps them equal). */
    public static final String PERMISSION_PREFIX = "sources:declare:";

    /** {@code sources:declare:<root>}. */
    public static String permissionOf(String root) {
        return PERMISSION_PREFIX + root;
    }

    /** The real path of a path a user gave under this root, or a refusal in words ({@link PathGuard}). */
    public Path resolve(String relative) {
        return PathGuard.resolve(name, folder, relative);
    }

    /**
     * The root's health (the one shape of docs/architecture/LIFECYCLE.md section 7): DOWN when the folder is missing, not a folder or
     * unreadable; DEGRADED when a secret reference cannot be resolved or the folder is reached through a link; UP otherwise. The words
     * name keys and variables, never a value.
     */
    public Health health(Function<String, String> env, Instant at) {
        if (!Files.exists(folder)) {
            return Health.down(at, "the folder of source root '" + name + "' does not exist");
        }
        if (!Files.isDirectory(folder)) {
            return Health.down(at, "the root of '" + name + "' is not a folder");
        }
        if (!Files.isReadable(folder)) {
            return Health.down(at, "the folder of source root '" + name + "' cannot be read by the server's account");
        }
        List<String> why = new ArrayList<>();
        for (Map.Entry<String, String> s : secrets.entrySet()) {
            String problem = SourceRoots.unresolved(s.getKey(), s.getValue(), env);
            if (problem != null) {
                why.add(problem);
            }
        }
        if (Files.isSymbolicLink(folder)) {
            why.add("the root folder is a link; reads are held to the folder it leads to");
        }
        return why.isEmpty() ? Health.up(at) : Health.degraded(at, why);
    }
}
