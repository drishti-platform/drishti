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

import com.ash.drishtiplatform.framework.identity.IdentityDatabase;
import java.util.List;
import org.springframework.core.env.PropertyResolver;

/**
 * Rule U1 (docs/admin/PRODUCTION_STANDARD.md, section 3): under production the server never changes the identity schema. It only compares the
 * database with the release's schema file ({@link IdentityDatabase#VERIFY_ONLY}, on by default under production) and refuses a difference,
 * naming each with the statements the database administrator runs. This part of the profile check refuses the setting that would let it
 * change the schema; the comparison itself runs when the identity database is opened.
 */
final class IdentitySchemaRule {

    private IdentitySchemaRule() {
    }

    /** One line when the profile is production and verify-only is turned off; empty otherwise. */
    static List<String> refusals(PropertyResolver env) {
        if (!ProductionProfile.production(env)) {
            return List.of();
        }
        String v = env.getProperty(IdentityDatabase.VERIFY_ONLY, "").strip();
        if (v.isEmpty() || Boolean.parseBoolean(v)) {
            return List.of();
        }
        return List.of(IdentityDatabase.VERIFY_ONLY + " is " + v + ": the server would change the identity database's schema itself at start. Fix: remove "
                + "DRISHTI_IDENTITY_SCHEMA_VERIFY_ONLY (production only verifies the schema); the database administrator runs the statements the start names");
    }
}
