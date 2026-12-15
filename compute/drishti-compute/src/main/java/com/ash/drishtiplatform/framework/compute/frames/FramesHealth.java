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
package com.ash.drishtiplatform.framework.compute.frames;

import com.ash.drishtiplatform.api.kernel.health.HealthFigures;
import com.ash.drishtiplatform.framework.compute.ComputeService;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The health figure {@code frames}: the setting, which engine serves, Polars' version and what it cannot run, and {@code degraded}, which is
 * not empty only when compute is on, the setting is not {@code java}, and Polars is missing, out of range or its probe failed (the health
 * answer turns DEGRADED then; frame plans keep running on the Java engine under {@code auto}).
 */
public final class FramesHealth implements HealthFigures {

    private final FrameService frames;
    private final ComputeService compute;

    public FramesHealth(FrameService frames, ComputeService compute) {
        this.frames = frames;
        this.compute = compute;
    }

    @Override
    public String key() {
        return "frames";
    }

    @Override
    public Object value() {
        boolean polars = frames.polars().isPresent();
        boolean wanted = compute.enabled() && !"java".equals(frames.setting());
        List<String> reasons = polars ? List.of() : frames.reasons();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("engine", frames.setting());
        m.put("serving", polars && !"java".equals(frames.setting()) ? "polars" : "java");
        m.put("polars", frames.capabilities().get("polars"));
        m.put("unsupported", frames.capabilities().getOrDefault("unsupported", List.of()));
        m.put("reasons", reasons);
        m.put("degraded", wanted && !polars ? reasons : List.of());
        return m;
    }
}
