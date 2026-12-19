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

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.lakehost.DrishtiLake;
import com.ash.drishtiplatform.lake.tck.DbContainers;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** {@link LakeSourceParityTest}'s fixture and comparison over the two stores that need a database: PostgreSQL and Aerospike (the containers leg). */
@Tag("containers")
class LakeSourceParityContainerTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static void same(String store, LakeSourcePlugin p) throws Exception {
        Map<String, Object> got = LakeSourceParityTest.answers(p);
        Map<String, Object> want = LakeSourceParityTest.reference();
        Map<String, Object> differences = new TreeMap<>();
        for (String k : want.keySet()) {
            if (!JSON.valueToTree(got.get(k)).equals(JSON.valueToTree(want.get(k)))) {
                differences.put(k, "got " + got.get(k) + " but Delta gives " + want.get(k));
            }
        }
        differences.keySet().removeIf(k -> k.equals("memoryOnly") || k.equals("sqlTarget present"));
        assertThat(differences).as(store + " differs from delta").isEmpty();
        LakeSourceParityTest.assertCapabilities(store, p);
    }

    @Test
    void postgresAnswersAsDeltaDoes() throws Exception {
        String root = "postgresql://" + DbContainers.postgresJdbcUrl().substring("jdbc:postgresql://".length()) + "/" + DbContainers.uniqueName("parity");
        Map<String, String> env = Map.of("postgres.user", DbContainers.PG_USER, "postgres.password-env", "SRC_PG_PASSWORD", "SRC_PG_PASSWORD", DbContainers.PG_PASSWORD);
        LakeSourceParityTest.reference();                      // the Delta answers first, on the default runtime
        DrishtiLake.use(DrishtiLake.build(env::get, env::keySet));
        LakeSourcePlugin p = LakeSourceParityTest.build("postgres", "postgres", root);
        try {
            same("postgres", p);
        } finally {
            p.close();
            DrishtiLake.use(null);
        }
    }

    @Test
    void aerospikeAnswersAsDeltaDoes() throws Exception {
        LakeSourceParityTest.reference();
        DbContainers.Endpoint e = DbContainers.aerospike();
        String root = "aerospike://" + e.host() + ":" + e.port() + "/" + DbContainers.AEROSPIKE_NAMESPACE;
        LakeSourcePlugin p = LakeSourceParityTest.build("aerospike", "aerospike", root);
        try {
            same("aerospike", p);
        } finally {
            p.close();
        }
    }
}
