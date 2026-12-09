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
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

/**
 * Rule R9 (docs/admin/PRODUCTION_STANDARD.md, U1, U2): the identity schema of two releases compared, file against file and file against a
 * live SQLite database. The previous release's two files are kept under {@code src/test/resources/db/previous-release/}, copied from
 * {@link #PREVIOUS_TAG}; at each release the files of the tag just made replace them and the constant names it. The PostgreSQL twin is
 * {@link PostgresSchemaDiffTest}.
 */
@Tag("kernel")
class SchemaDiffTest {

    /** The release whose schema files are kept as the previous release's. */
    static final String PREVIOUS_TAG = "v2.9.11.i_9b";

    @TempDir Path dir;

    static String previous(boolean postgres) {
        String name = "db/previous-release/" + (postgres ? "schema-postgres.sql" : "schema-sqlite.sql");
        try (InputStream in = SchemaDiffTest.class.getClassLoader().getResourceAsStream(name)) {
            assertThat(in).as(name).isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    static void run(DataSource ds, String sql) {
        ResourceDatabasePopulator p = new ResourceDatabasePopulator(new ByteArrayResource(sql.getBytes(StandardCharsets.UTF_8)));
        p.setSqlScriptEncoding("UTF-8");
        p.execute(ds);
    }

    static void runEach(DataSource ds, List<SchemaDiff.Difference> diffs) throws SQLException {
        try (Connection c = ds.getConnection(); Statement st = c.createStatement()) {
            for (SchemaDiff.Difference d : diffs) {
                for (String s : SchemaDiff.split(d.statement())) {
                    st.execute(s);
                }
            }
        }
    }

    static List<SchemaDiff.Difference> live(DataSource ds, boolean postgres) throws SQLException {
        try (Connection c = ds.getConnection()) {
            return SchemaDiff.between(IdentitySchema.of(postgres), IdentitySchema.read(c, postgres));
        }
    }

    private DataSource sqlite(String name) {
        DriverManagerDataSource ds = new DriverManagerDataSource("jdbc:sqlite:" + dir.resolve(name));
        ds.setDriverClassName("org.sqlite.JDBC");
        return ds;
    }

    private static IdentityProperties props(String url) {
        return new IdentityProperties(null, null, null, null, null, null, null, null, null, null, null, null, null, url, null, null, null, null);
    }

    @Test
    void theKeptFilesAreThePreviousTagsFiles() throws Exception {
        for (String f : List.of("schema-postgres.sql", "schema-sqlite.sql")) {
            String tagged = git("show", PREVIOUS_TAG + ":kernel/drishti-identity/src/main/resources/db/" + f);
            assumeTrue(tagged != null, "git or the tag " + PREVIOUS_TAG + " is not here (a shallow checkout): the copy is taken as it is");
            assertThat(previous(f.contains("postgres"))).as(f + " under db/previous-release is " + PREVIOUS_TAG + "'s").isEqualTo(tagged);
        }
    }

    @Test
    void bothFilesAreReadWholeAndHoldTheSameTables() {
        IdentitySchema pg = IdentitySchema.of(true);
        IdentitySchema lite = IdentitySchema.of(false);
        assertThat(pg.tables()).hasSizeGreaterThan(40);
        assertThat(pg.tables().keySet()).containsExactlyInAnyOrderElementsOf(lite.tables().keySet());
        pg.tables().forEach((name, t) -> assertThat(t.columns().keySet()).as(name).containsExactlyInAnyOrderElementsOf(lite.tables().get(name).columns().keySet()));
        assertThat(pg.indexes().keySet()).containsExactlyInAnyOrderElementsOf(lite.indexes().keySet());
        // a column added by ALTER TABLE in the PostgreSQL file is a column of its table
        assertThat(pg.tables().get("drishti_collab_hold").columns()).containsKeys("date_from", "date_to");
        assertThat(pg.tables().get("drishti_user").columns().get("email").type()).isEqualTo("VARCHAR(320)");
        assertThat(pg.tables().get("drishti_user").columns().get("email").notNull()).isTrue();
        assertThat(pg.tables().get("drishti_user").columns().get("locked_until").notNull()).isFalse();
    }

    @Test
    void aStatementTheCheckDoesNotReadIsRefused() {
        assertThatThrownBy(() -> IdentitySchema.parse("CREATE TABLE IF NOT EXISTS t (a INTEGER);\nDROP TABLE t;", true))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("DROP TABLE t");
    }

    @Test
    void releaseToReleaseTheSchemaOnlyGrows() {
        for (boolean postgres : new boolean[] {true, false}) {
            IdentitySchema now = IdentitySchema.of(postgres);
            IdentitySchema before = IdentitySchema.parse(previous(postgres), postgres);
            List<SchemaDiff.Difference> diffs = SchemaDiff.between(now, before);
            assertThat(diffs).as("every change since " + PREVIOUS_TAG + " has its statement").allSatisfy(d -> {
                assertThat(d.statement()).isNotBlank();
                assertThat(d.additive()).as(d.what() + ": a release adds; a change of type or of NOT NULL needs its own decision").isTrue();
            });
            assertThat(SchemaDiff.extras(now, before)).as("nothing " + PREVIOUS_TAG + " had is gone (a rollback reads it)").isEmpty();
        }
    }

    @Test
    void aDatabaseOfThePreviousReleaseDiffersAsTheFilesDoAndTheStatementsUpgradeIt() throws SQLException {
        DataSource ds = sqlite("previous.db");
        run(ds, previous(false));
        List<SchemaDiff.Difference> files = SchemaDiff.between(IdentitySchema.of(false), IdentitySchema.parse(previous(false), false));
        List<SchemaDiff.Difference> diffs = live(ds, false);
        assertThat(diffs.stream().map(SchemaDiff.Difference::what)).containsExactlyElementsOf(files.stream().map(SchemaDiff.Difference::what).toList());
        runEach(ds, diffs);
        assertThat(live(ds, false)).isEmpty();
    }

    @Test
    void verifyOnlyRefusesNamingEachDifferenceWithItsStatementAndChangesNothing() throws SQLException {
        DataSource ds = sqlite("old.db");
        run(ds, IdentitySchema.text(false));
        try (Connection c = ds.getConnection(); Statement st = c.createStatement()) {
            st.execute("ALTER TABLE drishti_api_token DROP COLUMN scopes");
            st.execute("DROP INDEX drishti_genui_board_owner");
        }
        List<SchemaDiff.Difference> before = live(ds, false);
        assertThat(before.stream().map(SchemaDiff.Difference::what)).containsExactly(
                "column drishti_api_token.scopes is missing", "index drishti_genui_board_owner is missing");
        assertThatThrownBy(() -> IdentityDatabase.applySchema(ds, props("jdbc:sqlite:" + dir.resolve("old.db")), true))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("will not start: the identity database")
                .hasMessageContaining("drishti.identity.schema-verify-only")
                .hasMessageContaining("  - column drishti_api_token.scopes is missing")
                .hasMessageContaining("  - index drishti_genui_board_owner is missing")
                .hasMessageContaining("ALTER TABLE drishti_api_token ADD COLUMN scopes TEXT;")
                .hasMessageContaining("CREATE INDEX IF NOT EXISTS drishti_genui_board_owner ON drishti_genui_board (owner_user);");
        assertThat(live(ds, false)).as("verify-only changes nothing").isEqualTo(before);
    }

    @Test
    void verifyOnlyOnAnEmptyDatabaseListsTheWholeSchema() {
        DataSource ds = sqlite("empty.db");
        assertThatThrownBy(() -> IdentityDatabase.applySchema(ds, props("jdbc:sqlite:" + dir.resolve("empty.db")), true))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("  - table drishti_user is missing")
                .hasMessageContaining("CREATE TABLE IF NOT EXISTS drishti_user (");
    }

    @Test
    void verifyOnlyStartsOnADatabaseThatMatches() throws SQLException {
        DataSource ds = sqlite("current.db");
        IdentityDatabase.applySchema(ds, props("jdbc:sqlite:" + dir.resolve("current.db")), false);
        IdentityDatabase.applySchema(ds, props("jdbc:sqlite:" + dir.resolve("current.db")), true);
        assertThat(live(ds, false)).isEmpty();
    }

    @Test
    void outsideVerifyOnlyTheStartAddsWhatIsMissing() throws SQLException {
        DataSource ds = sqlite("grow.db");
        run(ds, previous(false));
        try (Connection c = ds.getConnection(); Statement st = c.createStatement()) {
            st.execute("ALTER TABLE drishti_api_token DROP COLUMN scopes");   // a column made by a start before the file named it
        }
        IdentityDatabase.applySchema(ds, props("jdbc:sqlite:" + dir.resolve("grow.db")), false);
        assertThat(live(ds, false)).isEmpty();
    }

    /** The output of a git command run from this module, or null when git or the object is not here. */
    private static String git(String... args) throws InterruptedException {
        List<String> cmd = new java.util.ArrayList<>(List.of("git"));
        cmd.addAll(List.of(args));
        try {
            Process p = new ProcessBuilder(cmd).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            byte[] out = p.getInputStream().readAllBytes();
            return p.waitFor() == 0 ? new String(out, StandardCharsets.UTF_8) : null;
        } catch (IOException e) {
            return null;
        }
    }
}
