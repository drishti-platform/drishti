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
package com.ash.drishtiplatform.framework.server.compute;

import com.ash.drishtiplatform.api.engine.FunctionInfo;
import com.ash.drishtiplatform.api.engine.FunctionResult;
import com.ash.drishtiplatform.api.kernel.health.HealthFigures;
import com.ash.drishtiplatform.framework.compute.functions.FunctionCall;
import com.ash.drishtiplatform.framework.compute.functions.FunctionCatalogue;
import com.ash.drishtiplatform.framework.compute.functions.FunctionSource;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/** Beans of the functions Admin and health tests: a figure whose value a test sets, and a Python-kind source with a function that is switched off. */
@TestConfiguration(proxyBeanMethods = false)
public class FunctionsTestBeans {

    /** A health figure of the test: its value is whatever the test set last. */
    public static final class Figure implements HealthFigures {
        public volatile Object value = Map.of();

        @Override
        public String key() {
            return "functionsTestFigure";
        }

        @Override
        public Object value() {
            return value;
        }
    }

    /** A source of kind python with one function that is switched off until cleared. */
    public static final class Stuck implements FunctionSource {
        public final AtomicBoolean off = new AtomicBoolean(true);

        @Override
        public String kind() {
            return "python";
        }

        @Override
        public List<FunctionInfo> list() {
            boolean o = off.get();
            return List.of(new FunctionInfo("probe-pack/stuck@2", "probe-pack", "stuck", "stuck", Map.of(), Map.of(), null, "table", false, true,
                    o ? FunctionInfo.State.OFF : FunctionInfo.State.AVAILABLE,
                    o ? "switched off after 3 failures in a row (last: crashed x) at 2026-12-14T10:00:00Z; an administrator switches it on again (Admin → Compute → Functions)" : null));
        }

        @Override
        public FunctionResult call(FunctionCall c) {
            return FunctionResult.ofValue(1);
        }

        @Override
        public boolean clear(String ref) {
            return "probe-pack/stuck@2".equals(ref) && off.getAndSet(false);
        }

        @Override
        public String pool(String ref) {
            return "fn-probe-pack-functions";
        }
    }

    @Bean
    public Figure functionsTestFigure() {
        return new Figure();
    }

    @Bean
    public Stuck functionsTestSource(FunctionCatalogue catalogue) {
        Stuck s = new Stuck();
        catalogue.add(s);
        return s;
    }
}
