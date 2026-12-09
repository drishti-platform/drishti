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
package com.ash.drishtiplatform.framework.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Rule R9 on PostgreSQL 18 (Docker; skipped where Docker is not reachable): a database of the previous release differs as the two files do,
 * the statements upgrade it, a changed type or NOT NULL is named with its ALTER, and verify-only changes nothing.
 */
@Tag("kernel")
@Testcontainers(disabledWithoutDocker = true)
class PostgresSchemaDiffTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18-alpine");

    DataSource ds;

    @BeforeEach
    void emptyDatabase() throws SQLException {
        ds = new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        try (Connection c = ds.getConnection(); Statement st = c.createStatement()) {
            st.execute("DROP SCHEMA public CASCADE");
            st.execute("CREATE SCHEMA public");
        }
    }

    private IdentityProperties props() {
        return new IdentityProperties(null, null, null, null, null, null, null, null, null, null, null, null, null,
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword(), null, null);
    }

    @Test
    void aDatabaseOfThePreviousReleaseDiffersAsTheFilesDoAndTheStatementsUpgradeIt() throws SQLException {
        SchemaDiffTest.run(ds, SchemaDiffTest.previous(true));
        List<SchemaDiff.Difference> files = SchemaDiff.between(IdentitySchema.of(true), IdentitySchema.parse(SchemaDiffTest.previous(true), true));
        List<SchemaDiff.Difference> diffs = SchemaDiffTest.live(ds, true);
        assertThat(diffs.stream().map(SchemaDiff.Difference::what)).containsExactlyElementsOf(files.stream().map(SchemaDiff.Difference::what).toList());
        assertThatThrownBy(() -> IdentityDatabase.applySchema(ds, props(), true)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("drishti.identity.schema-verify-only");
        assertThat(SchemaDiffTest.live(ds, true)).as("verify-only changes nothing").isEqualTo(diffs);
        SchemaDiffTest.runEach(ds, diffs);
        assertThat(SchemaDiffTest.live(ds, true)).isEmpty();
        IdentityDatabase.applySchema(ds, props(), true);
    }

    @Test
    void aChangedTypeOrNotNullIsNamedWithItsAlter() throws SQLException {
        IdentityDatabase.applySchema(ds, props(), false);
        try (Connection c = ds.getConnection(); Statement st = c.createStatement()) {
            st.execute("ALTER TABLE drishti_user ALTER COLUMN email TYPE VARCHAR(100)");
            st.execute("ALTER TABLE drishti_user ALTER COLUMN desk DROP NOT NULL");
            st.execute("ALTER TABLE drishti_user ALTER COLUMN last_login_at SET NOT NULL");
            st.execute("ALTER TABLE drishti_audit ALTER COLUMN detail TYPE VARCHAR(50)");
        }
        List<SchemaDiff.Difference> diffs = SchemaDiffTest.live(ds, true);
        assertThat(diffs).extracting(SchemaDiff.Difference::what, SchemaDiff.Difference::statement).containsExactly(
                org.assertj.core.groups.Tuple.tuple("column drishti_user.email is VARCHAR(100), the schema says VARCHAR(320)",
                        "ALTER TABLE drishti_user ALTER COLUMN email TYPE VARCHAR(320);"),
                org.assertj.core.groups.Tuple.tuple("column drishti_user.desk may be null, the schema says NOT NULL",
                        "ALTER TABLE drishti_user ALTER COLUMN desk SET NOT NULL;"),
                org.assertj.core.groups.Tuple.tuple("column drishti_user.last_login_at is NOT NULL, the schema allows null",
                        "ALTER TABLE drishti_user ALTER COLUMN last_login_at DROP NOT NULL;"),
                org.assertj.core.groups.Tuple.tuple("column drishti_audit.detail is VARCHAR(50), the schema says TEXT",
                        "ALTER TABLE drishti_audit ALTER COLUMN detail TYPE TEXT;"));
        assertThat(diffs).noneMatch(SchemaDiff.Difference::additive);
        assertThatThrownBy(() -> IdentityDatabase.applySchema(ds, props(), true)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("  - column drishti_user.email is VARCHAR(100), the schema says VARCHAR(320)")
                .hasMessageContaining("ALTER TABLE drishti_user ALTER COLUMN desk SET NOT NULL;");
        SchemaDiffTest.runEach(ds, diffs);
        assertThat(SchemaDiffTest.live(ds, true)).isEmpty();
    }

    @Test
    void theStartOutsideVerifyOnlyMakesAMatchingDatabase() throws SQLException {
        IdentityDatabase.applySchema(ds, props(), false);
        assertThat(SchemaDiffTest.live(ds, true)).isEmpty();
        IdentityDatabase.applySchema(ds, props(), true);
    }
}
