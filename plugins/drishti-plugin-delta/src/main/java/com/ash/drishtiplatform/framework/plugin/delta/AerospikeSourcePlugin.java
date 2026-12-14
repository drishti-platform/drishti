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
package com.ash.drishtiplatform.framework.plugin.delta;

import com.ash.drishtiplatform.api.SourceContext;
import java.io.IOException;

/**
 * An Aerospike lake read as a connector ({@code plugin: aerospike}, {@code lake: <name>} of a lake file whose format is {@code aerospike}): the Delta
 * connector's code over Drishti Lake's {@code aerospike} store. Dates, id maps, columns, vectors, searches, time travel and the caches are the ones
 * every lake connector has; only the store behind the lake read API differs. The cluster comes from the lake file's {@code database:} block
 * ({@code hosts}, {@code namespace}, {@code user}, {@code password-env}, {@code tls.*}, {@code tls-name}, {@code auth-mode}). The connector keys of the
 * older Aerospike plugin ({@code hosts} and {@code namespace} in the connector file, no lake) are refused in words.
 */
public final class AerospikeSourcePlugin extends DeltaSourcePlugin {

    /** The older plugin's connection settings: refused at start, so not settings of the catalogue. */
    private static final String RETIRED_HOSTS = "hosts";
    private static final String RETIRED_NAMESPACE = "namespace";

    @Override
    protected String format() {
        return "aerospike";
    }

    @Override
    public void start(SourceContext ctx) throws IOException {
        if (ctx.setting("lake", "").isBlank() && !(ctx.setting(RETIRED_HOSTS, "").isBlank() && ctx.setting(RETIRED_NAMESPACE, "").isBlank())) {
            throw new IllegalArgumentException("plugin: aerospike reads an Aerospike lake: give the connector lake: <name>, and put hosts and namespace in the lake file's "
                    + "database: block (config/lakes.examples/aerospike/aerospike.yaml); hosts and namespace in the connector file are no longer read");
        }
        super.start(ctx);
    }
}
