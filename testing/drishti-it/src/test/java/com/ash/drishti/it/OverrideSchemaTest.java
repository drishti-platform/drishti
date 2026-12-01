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
package com.ash.drishti.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishti.testkit.ExpectedRed;
import com.ash.lake.tck.TestRoots;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Item 17 / review B5, the store's schema (section 5 of the review): {@code drishti_override} (scope, name, document, removed, version, stamp,
 * node, actor, reason, updated_at; primary key scope + name) and {@code drishti_override_log} (every earlier text) in BOTH complete schema
 * files, with no BOOLEAN or BIT column ({@code removed} is an INTEGER). {@code SchemaParityTest} then holds the two files to one shape.
 * RED until CONN-OVERRIDE adds the tables.
 */
class OverrideSchemaTest {

    private static final Path DB = Path.of(TestRoots.repo(), "kernel", "drishti-identity", "src", "main", "resources", "db");
    static final List<String> COLUMNS = List.of("scope", "name", "document", "removed", "version", "stamp", "node", "actor", "reason", "updated_at");

    private static String table(String file, String name) throws IOException {
        String sql = Files.readString(RepositoryFiles.root().resolve(DB).resolve(file));
        Matcher m = Pattern.compile("CREATE TABLE IF NOT EXISTS " + name + " \\((.*?)\\);", Pattern.DOTALL).matcher(sql);
        assertThat(m.find()).as(file + " creates the table " + name).isTrue();
        return m.group(1).toLowerCase(Locale.ROOT);
    }

    @ExpectedRed(blocker = "B5", because = "drishti_override and drishti_override_log are not in either schema file")
    @Test
    void bothSchemaFilesHoldTheOverrideStoreAndItsLog() throws IOException {
        for (String file : List.of("schema-sqlite.sql", "schema-postgres.sql")) {
            for (String t : List.of("drishti_override", "drishti_override_log")) {
                String body = table(file, t);
                for (String c : COLUMNS) {
                    assertThat(body).as(file + ": " + t + " has the column " + c).containsPattern("(?m)^\\s*" + c + "\\s");
                }
                assertThat(body).as(file + ": " + t + " has no BOOLEAN or BIT column (no migrations, one shape)").doesNotContain("boolean").doesNotContainPattern("\\bbit\\b");
            }
            assertThat(table(file, "drishti_override")).as(file + ": the primary key is (scope, name)").containsPattern("primary key\\s*\\(\\s*scope\\s*,\\s*name\\s*\\)");
        }
    }
}
