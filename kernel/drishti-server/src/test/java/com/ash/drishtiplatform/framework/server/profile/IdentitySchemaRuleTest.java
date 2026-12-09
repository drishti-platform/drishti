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
package com.ash.drishtiplatform.framework.server.profile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

/** Rule U1 (docs/admin/PRODUCTION_STANDARD.md, section 3): under production the server only verifies the identity schema, never changes it. */
@Tag("kernel")
class IdentitySchemaRuleTest {

    private static StandardEnvironment env(Map<String, Object> m) {
        StandardEnvironment e = new StandardEnvironment();
        e.getPropertySources().addFirst(new MapPropertySource("t", m));
        return e;
    }

    @Test
    void productionRefusesASchemaTheServerWouldChange() {
        List<String> out = IdentitySchemaRule.refusals(env(Map.of("drishti.profile", "production", "drishti.identity.schema-verify-only", "false")));
        assertEquals(1, out.size(), out.toString());
        assertTrue(out.get(0).startsWith("drishti.identity.schema-verify-only is false"), out.get(0));
        assertTrue(out.get(0).contains("Fix: remove DRISHTI_IDENTITY_SCHEMA_VERIFY_ONLY"), out.get(0));
    }

    @Test
    void productionVerifiesByDefault() {
        assertEquals(List.of(), IdentitySchemaRule.refusals(env(Map.of("drishti.profile", "production"))));
        assertEquals(List.of(), IdentitySchemaRule.refusals(env(Map.of("drishti.profile", "production", "drishti.identity.schema-verify-only", "true"))));
    }

    @Test
    void outsideProductionNothingIsRefused() {
        assertEquals(List.of(), IdentitySchemaRule.refusals(env(Map.of("drishti.identity.schema-verify-only", "false"))));
        assertEquals(List.of(), IdentitySchemaRule.refusals(env(Map.of("drishti.profile", "demo", "drishti.identity.schema-verify-only", "false"))));
    }

    @Test
    void theProfileCheckRunsIt() {
        List<String> all = ProductionProfile.refusals(env(Map.of("drishti.profile", "production", "drishti.identity.schema-verify-only", "false")));
        assertTrue(all.stream().anyMatch(r -> r.startsWith("drishti.identity.schema-verify-only is false")), all.toString());
    }
}
