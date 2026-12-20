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

import com.ash.drishtiplatform.framework.lakehost.DrishtiLake;
import com.ash.drishtiplatform.lake.tck.DbContainers;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** {@link RecordFieldsByStoreTest} over the two stores that need a database: PostgreSQL and Aerospike (the containers leg). */
@Tag("containers")
class RecordFieldsByStoreContainerTest {

    @TempDir
    Path tmp;

    @Test
    void postgres() throws Exception {
        String root = "postgresql://" + DbContainers.postgresJdbcUrl().substring("jdbc:postgresql://".length()) + "/" + DbContainers.uniqueName("fields");
        Map<String, String> env = Map.of("postgres.user", DbContainers.PG_USER, "postgres.password-env", "SRC_PG_PASSWORD", "SRC_PG_PASSWORD", DbContainers.PG_PASSWORD);
        DrishtiLake.use(DrishtiLake.build(env::get, env::keySet));
        try {
            RecordFieldsByStoreTest.check("postgres", root, tmp);
        } finally {
            DrishtiLake.use(null);
        }
    }

    @Test
    void aerospike() throws Exception {
        DbContainers.Endpoint e = DbContainers.aerospike();
        RecordFieldsByStoreTest.check("aerospike", "aerospike://" + e.host() + ":" + e.port() + "/" + DbContainers.AEROSPIKE_NAMESPACE, tmp);
    }
}
