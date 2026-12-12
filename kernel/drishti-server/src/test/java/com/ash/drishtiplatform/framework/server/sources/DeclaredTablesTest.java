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
package com.ash.drishtiplatform.framework.server.sources;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.kernel.data.TableScope;
import com.ash.drishtiplatform.framework.common.sources.SourceRoots;
import com.ash.drishtiplatform.framework.identity.content.FileContentStore;
import com.ash.drishtiplatform.framework.tables.catalog.Catalogue;
import com.ash.drishtiplatform.framework.tables.def.TableDef;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The declared-entry store: inference on CSV, JSON Lines and Parquet, the typed preview, the fingerprint, refresh and drift in words, the path guard
 * on declared files, the limits, and two people whose personal tables never meet.
 */
@Tag("kernel")
class DeclaredTablesTest {

    static final SourceRoots.Access ADMIN = SourceRoots.access(true, p -> true);
    static final SourceRoots.Access MAY = SourceRoots.access(false, "sources:declare:files"::equals);
    static final SourceRoots.Access NOT = SourceRoots.access(false, p -> false);
    static final TableScope ALICE = TableScope.personal("alice");
    static final TableScope BOB = TableScope.personal("bob");

    @TempDir Path base;
    Path data;
    DeclaredTables store;

    @BeforeEach
    void layout() throws Exception {
        Path lakes = Files.createDirectories(base.resolve("lakes"));
        data = Files.createDirectories(base.resolve("data"));
        Files.writeString(lakes.resolve("files.yaml"), "lake: files\nmanaged: false\nroot: " + data + "\n");
        Files.writeString(data.resolve("sales.csv"), "desk,qty,price,day,live\nA,1,1.5,2026-12-01,true\nB,2,2.5,2026-12-02,false\nA,3,3.5,2026-12-03,true\n");
        Files.writeString(data.resolve("trades.jsonl"), "{\"id\":1,\"name\":\"x\",\"amt\":1.5}\n{\"id\":2,\"name\":\"y\",\"amt\":2.5}\n");
        try (java.io.OutputStream o = new GZIPOutputStream(Files.newOutputStream(data.resolve("zipped.csv.gz")))) {
            o.write("a,b\n1,x\n2,y\n".getBytes());
        }
        try (Connection c = DriverManager.getConnection("jdbc:duckdb:"); Statement s = c.createStatement()) {
            s.execute("COPY (SELECT 1::INTEGER AS id, 'p'::VARCHAR AS name, 2.5::DECIMAL(10,2) AS amt, DATE '2026-12-01' AS day, TRUE AS ok "
                    + "UNION ALL SELECT 2, 'q', 3.5, DATE '2026-12-02', FALSE) TO '" + data.resolve("marks.parquet") + "' (FORMAT PARQUET)");
        }
        Files.createDirectories(base.resolve("content"));
        store = new DeclaredTables(new FileContentStore(base.resolve("content")), () -> SourceRoots.read(lakes, k -> null), Clock.systemUTC(), 0, 0);
    }

    @Test
    void inferenceOfCsvJsonlGzAndParquet() {
        assertThat(store.inspect(MAY, "files", "sales.csv", 0).types()).containsExactly(Map.entry("desk", "string"), Map.entry("qty", "integer"),
                Map.entry("price", "decimal"), Map.entry("day", "date"), Map.entry("live", "boolean"));
        assertThat(store.inspect(MAY, "files", "trades.jsonl", 0).types()).containsEntry("id", "integer").containsEntry("name", "string").containsEntry("amt", "decimal");
        FileInspection gz = store.inspect(MAY, "files", "zipped.csv.gz", 2);
        assertThat(gz.format()).isEqualTo("csv");
        assertThat(gz.types()).containsEntry("a", "integer").containsEntry("b", "string");
        FileInspection pq = store.inspect(MAY, "files", "marks.parquet", 5);
        assertThat(pq.format()).isEqualTo("parquet");
        assertThat(pq.types()).containsEntry("id", "integer").containsEntry("amt", "decimal").containsEntry("day", "date").containsEntry("ok", "boolean");
    }

    @Test
    void theTypedPreviewHasTheFirstRowsAndHonoursEditedTypes() {
        FileInspection p = store.inspect(MAY, "files", "sales.csv", 2);
        assertThat(p.preview()).hasSize(2);
        assertThat(p.preview().get(0)).containsEntry("desk", "A").containsEntry("qty", 1L).containsEntry("price", 1.5).containsEntry("day", "2026-12-01").containsEntry("live", true);
        store.declare(MAY, "alice", ALICE, "sales", "files", "sales.csv", Map.of("qty", "string"), "one row per sale", false);
        FileInspection edited = store.preview(MAY, "alice", ALICE, "sales", 3);
        assertThat(edited.preview()).hasSize(3);
        assertThat(edited.preview().get(2)).containsEntry("qty", "3");               // cast to the declared type
        assertThat(store.get("alice", ALICE, "sales").columns()).containsEntry("qty", "string").containsEntry("price", "decimal");
    }

    @Test
    void anUnknownColumnOrTypeInTheEditsIsRefused() throws Exception {
        assertThatThrownBy(() -> store.declare(MAY, "alice", ALICE, "s", "files", "sales.csv", Map.of("nope", "string"), null, false)).hasMessageContaining("no column 'nope'");
        assertThatThrownBy(() -> store.declare(MAY, "alice", ALICE, "s", "files", "sales.csv", Map.of("qty", "blob"), null, false)).hasMessageContaining("not a type");
        Files.writeString(data.resolve("notes.txt"), "hello");
        assertThatThrownBy(() -> store.inspect(MAY, "files", "notes.txt", 0)).hasMessageContaining("not a file Drishti reads");
    }

    @Test
    void theFingerprintIsSizeTimeAndSchemaAndARefreshOfAnUntouchedFileFindsNothing() {
        DeclaredEntry e = store.declare(MAY, "alice", ALICE, "sales", "files", "sales.csv", Map.of(), null, false);
        assertThat(e.fingerprint().size()).isEqualTo(data.resolve("sales.csv").toFile().length());
        assertThat(e.fingerprint().schema()).hasSize(64);
        assertThat(store.state(MAY, "alice", ALICE, "sales")).isEqualTo("current");
        DeclaredTables.Refresh r = store.refresh(MAY, "alice", ALICE, "sales", false);
        assertThat(r.drift().none()).isTrue();
        assertThat(r.fileChanged()).isFalse();
        assertThat(r.words()).isEmpty();
    }

    @Test
    void moreRowsInTheSameColumnsChangeTheFileButDriftNothing() throws Exception {
        store.declare(MAY, "alice", ALICE, "sales", "files", "sales.csv", Map.of(), null, false);
        Files.writeString(data.resolve("sales.csv"), Files.readString(data.resolve("sales.csv")) + "C,4,4.5,2026-12-04,false\n");
        assertThat(store.state(MAY, "alice", ALICE, "sales")).isEqualTo("changed");
        DeclaredTables.Refresh r = store.refresh(MAY, "alice", ALICE, "sales", false);
        assertThat(r.fileChanged()).isTrue();
        assertThat(r.drift().none()).isTrue();
        assertThat(store.state(MAY, "alice", ALICE, "sales")).isEqualTo("current");
    }

    @Test
    void aNewColumnIsOfferedNotAdded() throws Exception {
        store.declare(MAY, "alice", ALICE, "trades", "files", "trades.jsonl", Map.of(), null, false);
        Files.writeString(data.resolve("trades.jsonl"), "{\"id\":1,\"name\":\"x\",\"amt\":1.5,\"desk\":\"A\"}\n");
        DeclaredTables.Refresh r = store.refresh(MAY, "alice", ALICE, "trades", false);
        assertThat(r.drift().added()).containsEntry("desk", "string");
        assertThat(r.drift().breaking()).isFalse();
        assertThat(r.words()).singleElement().asString().contains("new column 'desk'").contains("not added");
        assertThat(store.get("alice", ALICE, "trades").columns()).doesNotContainKey("desk");
        assertThat(store.tables("alice").get(0).columns()).doesNotContainKey("desk").containsKey("amt");
        store.refresh(MAY, "alice", ALICE, "trades", true);
        assertThat(store.get("alice", ALICE, "trades").columns()).containsKey("desk");
        assertThat(store.get("alice", ALICE, "trades").drift().none()).isTrue();
    }

    @Test
    void aRemovedOrRetypedColumnDriftsTheTableAndLeavesItsDefinitionByName() throws Exception {
        store.declare(MAY, "alice", ALICE, "sales", "files", "sales.csv", Map.of(), null, false);
        Files.writeString(data.resolve("sales.csv"), "desk,qty,day,live\nA,x,2026-12-01,true\nB,y,2026-12-02,false\n");   // price removed, qty is text now
        DeclaredTables.Refresh r = store.refresh(MAY, "alice", ALICE, "sales", false);
        assertThat(r.entry().drifted()).isTrue();
        assertThat(r.drift().removed()).containsExactly("price");
        assertThat(r.drift().retyped()).containsEntry("qty", List.of("integer", "string"));
        assertThat(r.words()).anyMatch(w -> w.contains("column 'price' is no longer in files:sales.csv") && w.contains("personal:sales") && w.contains("refused"))
                .anyMatch(w -> w.contains("column 'qty' was declared integer") && w.contains("now has it as string"));
        TableDef t = store.tables("alice").get(0);
        assertThat(t.columns()).containsOnlyKeys("desk", "day", "live");            // the rest still runs
        assertThat(t.about()).containsKey("drift");
        // declared columns are kept until the person accepts, so restoring the file clears the drift
        Files.writeString(data.resolve("sales.csv"), "desk,qty,price,day,live\nA,1,1.5,2026-12-01,true\n");
        assertThat(store.refresh(MAY, "alice", ALICE, "sales", false).entry().drifted()).isFalse();
        assertThat(store.tables("alice").get(0).columns()).containsKeys("price", "qty");
    }

    @Test
    void aMissingFileIsSaidInWords() throws Exception {
        store.declare(MAY, "alice", ALICE, "sales", "files", "sales.csv", Map.of(), null, false);
        Files.delete(data.resolve("sales.csv"));
        assertThat(store.state(MAY, "alice", ALICE, "sales")).isEqualTo("missing");
        assertThatThrownBy(() -> store.refresh(MAY, "alice", ALICE, "sales", false)).isInstanceOf(DrishtiException.class);
    }

    @Test
    void thePathGuardAndTheRootPermissionApplyToDeclaredFiles() throws Exception {
        Path outside = Files.writeString(base.resolve("secret.csv"), "a\n1\n");
        for (String bad : List.of("../secret.csv", "/etc/passwd", "file:///etc/passwd", "~/x.csv", "a\\..\\secret.csv", "%2e%2e/secret.csv")) {
            assertThatThrownBy(() -> store.declare(MAY, "alice", ALICE, "x", "files", bad, Map.of(), null, false)).as(bad).isInstanceOf(DrishtiException.class);
        }
        Files.createSymbolicLink(data.resolve("link.csv"), outside);
        assertThatThrownBy(() -> store.declare(MAY, "alice", ALICE, "x", "files", "link.csv", Map.of(), null, false)).isInstanceOf(DrishtiException.class);
        assertThatThrownBy(() -> store.declare(NOT, "alice", ALICE, "x", "files", "sales.csv", Map.of(), null, false)).hasMessageContaining("sources:declare:files");
        assertThatThrownBy(() -> store.declare(MAY, "alice", ALICE, "x", "nosuchroot", "sales.csv", Map.of(), null, false)).hasMessageContaining("no source root");
        assertThat(store.list("alice", ALICE)).isEmpty();
        // a link planted after the declaration is caught at the next read too
        store.declare(MAY, "alice", ALICE, "sales", "files", "sales.csv", Map.of(), null, false);
        Files.delete(data.resolve("sales.csv"));
        Files.createSymbolicLink(data.resolve("sales.csv"), outside);
        assertThatThrownBy(() -> store.preview(MAY, "alice", ALICE, "sales", 5)).isInstanceOf(DrishtiException.class);
        // a permission taken away stops the read of an existing entry
        assertThatThrownBy(() -> store.preview(NOT, "alice", ALICE, "sales", 5)).hasMessageContaining("sources:declare:files");
    }

    @Test
    void limitsAndNames() {
        DeclaredTables small = new DeclaredTables(new FileContentStore(base.resolve("content")), () -> SourceRoots.read(base.resolve("lakes"), k -> null), Clock.systemUTC(), 50, 120);
        assertThatThrownBy(() -> small.inspect(MAY, "files", "sales.csv", 0)).hasMessageContaining("limit for one declared file");
        assertThatThrownBy(() -> store.declare(MAY, "alice", ALICE, "Bad Name", "files", "sales.csv", Map.of(), null, false)).hasMessageContaining("not a name");
        store.declare(MAY, "alice", ALICE, "sales", "files", "sales.csv", Map.of(), null, false);
        assertThatThrownBy(() -> store.declare(MAY, "alice", ALICE, "sales", "files", "sales.csv", Map.of(), null, false)).hasMessageContaining("declared already");
        store.declare(MAY, "alice", ALICE, "sales", "files", "sales.csv", Map.of("qty", "string"), null, true);     // an edit
        assertThat(store.get("alice", ALICE, "sales").columns()).containsEntry("qty", "string");
        long size = data.resolve("sales.csv").toFile().length();
        DeclaredTables tight = new DeclaredTables(new FileContentStore(base.resolve("content")), () -> SourceRoots.read(base.resolve("lakes"), k -> null), Clock.systemUTC(), 0, size + 10);
        assertThatThrownBy(() -> tight.declare(MAY, "alice", ALICE, "more", "files", "sales.csv", Map.of(), null, false)).hasMessageContaining("limit per person");
        tight.declare(MAY, "alice", ALICE, "sales", "files", "sales.csv", Map.of(), null, true);                      // replacing does not count twice
    }

    @Test
    void aSharedTableIsPublishedByAnAdministratorOnly() {
        assertThatThrownBy(() -> store.declare(MAY, "alice", TableScope.SHARED, "reports.sales", "files", "sales.csv", Map.of(), null, false)).hasMessageContaining("administrator");
        store.declare(ADMIN, "root", TableScope.SHARED, "reports.sales", "files", "sales.csv", Map.of(), null, false);
        assertThat(store.sharedTables()).extracting(TableDef::name).containsExactly("reports.sales");
        assertThat(store.tables("alice")).isEmpty();                                   // not a personal table of anyone
        assertThatThrownBy(() -> store.delete(MAY, "alice", TableScope.SHARED, "reports.sales")).hasMessageContaining("administrator");
        assertThat(store.delete(ADMIN, "root", TableScope.SHARED, "reports.sales")).isTrue();
    }

    @Test
    void twoPeopleKeepTheSameNameAndNeverSeeEachOthers() throws Exception {
        store.declare(MAY, "alice", ALICE, "sales", "files", "sales.csv", Map.of(), null, false);
        store.declare(MAY, "bob", BOB, "sales", "files", "trades.jsonl", Map.of(), null, false);
        store.declare(MAY, "bob", BOB, "marks", "files", "marks.parquet", Map.of(), null, false);
        assertThat(store.tables("alice")).extracting(TableDef::name).containsExactly("personal:sales");
        assertThat(store.tables("alice").get(0).columns()).containsKey("desk").doesNotContainKey("name");
        assertThat(store.tables("bob")).extracting(TableDef::name).containsExactlyInAnyOrder("personal:sales", "personal:marks");
        assertThat(store.tables("carol")).isEmpty();
        assertThat(store.tables(null)).isEmpty();
        assertThat(store.list("alice", ALICE)).hasSize(1);
        // one person may not touch the other's
        assertThatThrownBy(() -> store.declare(MAY, "alice", BOB, "x", "files", "sales.csv", Map.of(), null, false)).hasMessageContaining("owner");
        assertThatThrownBy(() -> store.delete(MAY, "alice", BOB, "sales")).hasMessageContaining("owner");
        assertThatThrownBy(() -> store.refresh(MAY, "alice", BOB, "sales", true)).hasMessageContaining("owner");
        // a name that is a prefix of another user's name is still another person
        store.declare(MAY, "ali", TableScope.personal("ali"), "mine", "files", "sales.csv", Map.of(), null, false);
        assertThat(store.tables("ali")).extracting(TableDef::name).containsExactly("personal:mine");
        assertThat(store.tables("alice")).extracting(TableDef::name).containsExactly("personal:sales");
        // the stamp moves for the owner whose entry changed, and only for that owner
        String a = store.stamp("alice");
        String b = store.stamp("bob");
        store.refresh(MAY, "bob", BOB, "sales", false);
        assertThat(store.stamp("alice")).isEqualTo(a);
        assertThat(store.stamp("bob")).isNotEqualTo(b);
        // a user name that looks like a path stays one key segment
        TableScope odd = TableScope.personal("../alice");
        store.declare(MAY, "../alice", odd, "x", "files", "sales.csv", Map.of(), null, false);
        assertThat(store.tables("alice")).extracting(TableDef::name).containsExactly("personal:sales");
        assertThat(store.tables("../alice")).hasSize(1);
    }

    @Test
    void theStoreFeedsTheViewersCatalogueAndNoOtherViewersCatalogue() {
        store.declare(MAY, "alice", ALICE, "sales", "files", "sales.csv", Map.of(), null, false);
        store.declare(MAY, "bob", BOB, "sales", "files", "trades.jsonl", Map.of(), null, false);
        Catalogue shared = Catalogue.of(List.of(), List.of());
        Catalogue alice = shared.forViewer(ALICE, store.tables("alice"));
        Catalogue bob = shared.forViewer(BOB, store.tables("bob"));
        Catalogue carol = shared.forViewer(TableScope.personal("carol"), store.tables("carol"));
        assertThat(alice.table("personal:sales")).get().satisfies(t -> assertThat(t.columns()).containsKey("desk"));
        assertThat(bob.table("personal:sales")).get().satisfies(t -> assertThat(t.columns()).containsKey("name").doesNotContainKey("desk"));
        assertThat(carol.table("personal:sales")).isEmpty();
        assertThat(shared.table("personal:sales")).isEmpty();
    }

    @Test
    void deletingAnEntryNeverTouchesTheFile() {
        store.declare(MAY, "alice", ALICE, "sales", "files", "sales.csv", Map.of(), null, false);
        assertThat(store.delete(MAY, "alice", ALICE, "sales")).isTrue();
        assertThat(store.delete(MAY, "alice", ALICE, "sales")).isFalse();
        assertThat(data.resolve("sales.csv")).exists();
        assertThat(store.tables("alice")).isEmpty();
    }

    // G3 F2: every read checks the scope against the requesting user

    @Test
    void aPersonalTableIsReadByItsOwnerOnly() {
        store.declare(MAY, "alice", ALICE, "sales", "files", "sales.csv", Map.of(), null, false);
        assertThat(store.get("alice", ALICE, "sales").name()).isEqualTo("sales");
        assertThat(store.list("alice", ALICE)).hasSize(1);
        assertThat(store.preview(MAY, "alice", ALICE, "sales", 1).preview()).hasSize(1);
        assertThat(store.state(MAY, "alice", ALICE, "sales")).isEqualTo("current");
        // bob (and an administrator, and nobody signed in) ask for alice's scope: refused on every way in, whatever the permission
        for (String who : new String[] {"bob", "admin", null}) {
            SourceRoots.Access a = who == null || who.equals("bob") ? MAY : ADMIN;
            assertThatThrownBy(() -> store.get(who, ALICE, "sales")).isInstanceOf(DrishtiException.class).hasMessageContaining("owner's alone");
            assertThatThrownBy(() -> store.list(who, ALICE)).isInstanceOf(DrishtiException.class).hasMessageContaining("owner's alone");
            assertThatThrownBy(() -> store.preview(a, who, ALICE, "sales", 1)).isInstanceOf(DrishtiException.class).hasMessageContaining("owner's alone");
            assertThatThrownBy(() -> store.state(a, who, ALICE, "sales")).isInstanceOf(DrishtiException.class).hasMessageContaining("owner's alone");
        }
        assertThat(store.list("bob", BOB)).isEmpty();
        // the shared scope is for everyone (its own rules apply)
        assertThat(store.list("bob", TableScope.SHARED)).isEmpty();
    }

    // G3 F6: no absolute server path in an error; a file swapped for a link is not opened

    @Test
    void errorsNameTheFileNeverTheServerPath() throws Exception {
        Files.writeString(data.resolve("broken.parquet"), "this is not parquet");
        Files.writeString(data.resolve("empty.csv"), "");
        Path dir = Files.createDirectories(data.resolve("adir.csv"));
        for (String f : List.of("broken.parquet", "empty.csv", "adir.csv", "absent.csv")) {
            Throwable t = org.assertj.core.api.Assertions.catchThrowable(() -> store.inspect(MAY, "files", f, 5));
            assertThat(t).as(f).isInstanceOf(DrishtiException.class);
            assertThat(t.getMessage()).as(f).doesNotContain(base.toString()).doesNotContain(data.toString()).doesNotContain(System.getProperty("java.io.tmpdir"));
        }
        // the file inspector alone, handed the real path of a broken file
        Throwable t = org.assertj.core.api.Assertions.catchThrowable(() -> FileInspector.inspect(data.resolve("broken.parquet").toRealPath(), 0, 5));
        assertThat(t.getMessage()).contains("broken.parquet").doesNotContain(data.toRealPath().toString());
        assertThat(dir).isDirectory();
    }

    @Test
    void theEngineWordsLoseEveryAbsolutePath() {
        Path f = Path.of("/srv/data/files/x.parquet");
        assertThat(FileInspector.withoutPaths("No files found that match the pattern \"/srv/data/files/x.parquet\" in /srv/other/place/y", f))
                .doesNotContain("/srv").contains("x.parquet");
    }

    @Test
    void aLinkWhereTheGuardGaveARealPathIsNotOpened() throws Exception {
        Path secret = Files.writeString(base.resolve("outside.csv"), "a,b\n1,2\n");
        Path link = Files.createSymbolicLink(data.resolve("planted.csv"), secret);
        // the guard resolved a real file; before the read a link was planted at that path: the check against the real path refuses it
        assertThatThrownBy(() -> FileInspector.inspect(link, 0, 5)).isInstanceOf(DrishtiException.class).hasMessageContaining("not a file under the source root")
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain(base.toString()));
        // and through the store: the guard refuses the link itself
        assertThatThrownBy(() -> store.inspect(MAY, "files", "planted.csv", 5)).isInstanceOf(DrishtiException.class);
    }
}
