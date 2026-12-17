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
package com.ash.drishtiplatform.framework.plugin.lake;

import com.ash.drishtiplatform.api.PluginNotConfigured;
import com.ash.drishtiplatform.api.SourceContext;

/**
 * What differs between the stores the one plugin reads, in one place: the words a store refuses a start with, whether its table metadata
 * must be told to read again each cycle, and which settings say a lake is in memory. Everything else is the same code over the lake read API.
 */
final class LakeStores {

    private LakeStores() {
    }

    /** Whether the store keeps a table's current state until it is told to read again (Iceberg's metadata). */
    static boolean rereadsEachCycle(String format) {
        return "iceberg".equals(format);
    }

    /** The settings whose value may name a memory lake ({@code mem://}): the root, and an Iceberg catalog's warehouse. */
    static String[] memorySettings(String format) {
        return "iceberg".equals(format) ? new String[] {"root", "warehouse"} : new String[] {"root"};
    }

    /**
     * The start's refusals that are a store's own words: Iceberg needs a root, a REST catalog uri or a table bucket, and an s3tables
     * catalog its table bucket ARN; the other stores need a root (their lake file says where).
     */
    static void requireAddress(String format, String connector, SourceContext ctx) {
        if ("iceberg".equals(format)) {
            if ("s3tables".equalsIgnoreCase(ctx.setting("catalog", "")) && ctx.setting("table-bucket-arn", "").isBlank()) {
                throw new PluginNotConfigured("iceberg with catalog: s3tables needs settings.table-bucket-arn "
                        + "(arn:aws:s3tables:<region>:<account>:bucket/<name>)");
            }
            if (ctx.setting("root", "").isBlank() && ctx.setting("uri", "").isBlank() && ctx.setting("table-bucket-arn", "").isBlank()) {
                throw new PluginNotConfigured("iceberg needs settings.root (a folder or s3a://…) or settings.uri (a REST catalog)");
            }
            return;
        }
        if (ctx.setting("root", "").isBlank()) {
            throw new PluginNotConfigured("connector " + connector + " names no lake: give it lake: <name> (config/lakes/<name>.yaml says where its tables are)");
        }
    }
}
