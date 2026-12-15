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
package com.ash.drishtiplatform.framework.server.enginehost;

import com.ash.drishtiplatform.api.kernel.health.HealthFigures;
import com.ash.drishtiplatform.framework.enginehost.EngineHost;
import com.ash.drishtiplatform.framework.enginehost.HostedEngine;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * The health figure {@code engine-images}: where the kept images live, their bytes against the limit, the build queue (what runs, who waits,
 * the limit and why), each engine's images and disk, and {@code degraded}: the queue's warnings (a forced count above an engine's memory
 * fit turns Health DEGRADED). {@code notes} says what is not a fault: images in use that alone pass an engine's limit.
 */
@Component
public class EngineImagesHealth implements HealthFigures {

    private final ObjectProvider<EngineHost> host;

    public EngineImagesHealth(ObjectProvider<EngineHost> host) {
        this.host = host;
    }

    @Override
    public String key() {
        return "engine-images";
    }

    @Override
    @SuppressWarnings("unchecked")
    public Object value() {
        Map<String, Object> m = new LinkedHashMap<>();
        EngineHost h = host.getIfAvailable();
        List<String> notes = new ArrayList<>();
        if (h == null) {
            m.put("degraded", List.of());
            m.put("notes", notes);
            return m;
        }
        Map<String, Object> builds = h.builds().describe();
        Map<String, Object> engines = new LinkedHashMap<>();
        for (HostedEngine e : h.engines()) {
            Map<String, Object> card = e.keptCard();
            if (card.isEmpty() || !card.containsKey("disk")) {
                continue;
            }
            engines.put(e.id(), card);
            Map<String, Object> disk = (Map<String, Object>) card.get("disk");
            long limit = ((Number) disk.get("limitBytes")).longValue();
            long bytes = ((Number) disk.get("diskBytes")).longValue();
            if (limit > 0 && bytes > limit) {
                notes.add(e.id() + ": " + ((bytes - limit) >> 20) + " MB of images in use are over its limit");
            }
        }
        m.put("keptDir", h.keptRoot().toString());
        m.put("keptLimitBytes", h.keptLimitBytes());
        m.put("keptBytes", h.keptBytes());
        m.put("builds", builds);
        m.put("engines", engines);
        m.put("legacyRemoved", h.legacyRemoved());
        m.put("notes", notes);
        m.put("degraded", builds.get("warnings"));
        return m;
    }
}
