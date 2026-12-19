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
package com.ash.drishtiplatform.framework.engine.source;

import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.SourceContext;
import com.ash.drishtiplatform.framework.common.JsonCodec;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.concurrent.ScheduledExecutorService;

/** The engine's implementation of {@link SourceContext}, one per plugin. */
record EngineSourceContext(Map<String, String> settings, JsonCodec codec, ScheduledExecutorService scheduler, com.ash.drishtiplatform.api.EntityReader reader,
        java.util.function.Supplier<com.ash.drishtiplatform.api.hot.HotAccess> hotSource) implements SourceContext {

    EngineSourceContext(Map<String, String> settings, JsonCodec codec, ScheduledExecutorService scheduler, com.ash.drishtiplatform.api.EntityReader reader) {
        this(settings, codec, scheduler, reader, null);
    }

    /** The node's hot memory, once it is up (it may start after the plugin); empty before, and on a host without one. */
    @Override
    public java.util.Optional<com.ash.drishtiplatform.api.hot.HotAccess> hot() {
        return hotSource == null ? java.util.Optional.empty() : java.util.Optional.ofNullable(hotSource.get());
    }


    /** A connector with no settings gets an empty map, not null (the Delta start's NullPointerException, retried until it was lucky). */
    EngineSourceContext {
        settings = settings == null ? Map.of() : settings;
    }

    @Override
    public DataNode parseJson(InputStream in) throws IOException {
        return codec.read(in);
    }
}
