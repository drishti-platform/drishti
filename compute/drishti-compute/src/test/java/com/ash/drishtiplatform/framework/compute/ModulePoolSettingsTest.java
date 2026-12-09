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
package com.ash.drishtiplatform.framework.compute;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** A module's pool: the thread cap of native libraries and the node's site-packages flag come from the module's {@code python:} part. */
@Tag("kernel")
class ModulePoolSettingsTest {

    @Test
    void aModulePoolCapsNativeThreadsAndSeesHostSiteOnlyWhenAsked() {
        PoolSettings p = PoolSettings.forModule("m-x", Map.of("workers", Map.of("max", 1)), List.of("a.b:C"), List.of("/m/python"), 2, true);
        assertThat(p.threads()).isEqualTo(2);
        assertThat(p.hostSite()).isTrue();
        PoolSettings q = PoolSettings.forModule("m-x", Map.of(), List.of("a.b:C"), List.of("/m/python"));
        assertThat(q.threads()).isEqualTo(1);
        assertThat(q.hostSite()).isFalse();
    }

    @Test
    void anAdministratorsPoolIsNotCappedUnlessItSaysSo() {
        PoolSettings p = PoolSettings.parse("p", new ConfigValues(Map.of("engines", List.of("a.b:C")), "compute.pools.p", java.util.function.UnaryOperator.identity()),
                new ConfigValues(Map.of(), "", null));
        assertThat(p.threads()).isZero();
        assertThat(p.hostSite()).isFalse();
    }
}
