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
 */
package com.ash.drishtiplatform.framework.common.sources;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.engine.Health;
import com.ash.drishtiplatform.api.error.DrishtiException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Source roots: read from unmanaged lake files, a permission per root, only administrators add one, secrets by reference only, health. */
@Tag("kernel")
class SourceRootsTest {

    static final String SECRET = "s3cr3t-VALUE-do-not-print";
    static final SourceRoots.Access ADMIN = SourceRoots.access(true, p -> true);
    static final SourceRoots.Access NOBODY = SourceRoots.access(false, p -> false);

    @TempDir Path base;
    Path lakes;
    Path data;
    Function<String, String> env = k -> k.equals("BUCKET_KEY") ? SECRET : null;

    @BeforeEach
    void layout() throws Exception {
        lakes = Files.createDirectories(base.resolve("lakes"));
        data = Files.createDirectories(base.resolve("data"));
        Files.writeString(lakes.resolve("managed.yaml"), "lake: managed\nformat: delta\nroot: " + base.resolve("managed-data") + "\n");
        Files.writeString(lakes.resolve("files.yaml"), "lake: files\nmanaged: false\nroot: " + data + "\ndescription: shared files\n"
                + "storage:\n  access-key: ${BUCKET_KEY}\n  region: us-east-1\n");
    }

    @Test
    void onlyUnmanagedLakesAreRoots() {
        SourceRoots r = SourceRoots.read(lakes, env);
        assertThat(r.all()).containsOnlyKeys("files");
        assertThat(r.refused()).isEmpty();
        assertThat(r.get("files").folder()).isEqualTo(data);
        assertThat(r.get("files").permission()).isEqualTo("sources:declare:files");
        assertThat(r.get("files").secrets()).containsOnlyKeys("access-key");
    }

    @Test
    void aRoleWithoutThePermissionIsRefusedBeforeThePathIsLooked_atAndAnAdministratorIsNot() throws Exception {
        SourceRoots r = SourceRoots.read(lakes, env);
        Files.writeString(data.resolve("a.csv"), "x");
        assertThatThrownBy(() -> r.resolve(NOBODY, "files", "a.csv")).isInstanceOf(DrishtiException.class).hasMessageContaining("sources:declare:files");
        assertThatThrownBy(() -> r.resolve(NOBODY, "files", "../../etc")).hasMessageContaining("sources:declare:files");   // permission first, no path hint
        assertThat(r.resolve(SourceRoots.access(false, "sources:declare:files"::equals), "files", "a.csv")).isEqualTo(data.toRealPath().resolve("a.csv"));
        assertThatThrownBy(() -> r.resolve(SourceRoots.access(false, "sources:declare:other"::equals), "files", "a.csv")).hasMessageContaining("permission");
        assertThat(r.resolve(ADMIN, "files", "a.csv")).exists();
        assertThat(r.usableBy(NOBODY)).isEmpty();
        assertThat(r.usableBy(SourceRoots.access(false, "sources:declare:files"::equals))).hasSize(1);
    }

    @Test
    void aNonAdministratorCannotAddARootAndNothingIsWritten() {
        assertThatThrownBy(() -> SourceRoots.add(SourceRoots.access(false, p -> true), lakes, "x", data.toString(), "", Map.of(), env))
                .isInstanceOf(DrishtiException.class).hasMessageContaining("only an administrator");
        assertThat(lakes.resolve("x.yaml")).doesNotExist();
    }

    @Test
    void anAdministratorAddsOneAndItIsNeverOverwritten() throws Exception {
        Path reports = Files.createDirectories(base.resolve("reports-folder"));
        SourceRoot added = SourceRoots.add(ADMIN, lakes, "reports", reports.toString(), "monthly reports", Map.of("region", "eu"), env);
        assertThat(added.folder()).isEqualTo(reports);
        assertThat(Files.readString(lakes.resolve("reports.yaml"))).contains("managed: false");
        assertThat(SourceRoots.read(lakes, env).all()).containsKeys("files", "reports");
        assertThatThrownBy(() -> SourceRoots.add(ADMIN, lakes, "reports", reports.toString(), "", Map.of(), env)).hasMessageContaining("never overwritten");
        for (String bad : List.of("../x", "Up", "a/b", "")) {
            assertThatThrownBy(() -> SourceRoots.add(ADMIN, lakes, bad, data.toString(), "", Map.of(), env)).hasMessageContaining("name");
        }
    }

    @Test
    void aRelativeRootANonLocalRootAndTheFileSystemRootAreRefused() {
        for (String root : List.of("data/relative", "s3://bucket/p", "file:/etc", "/")) {
            assertThatThrownBy(() -> SourceRoots.add(ADMIN, lakes, "bad", root, "", Map.of(), env)).isInstanceOf(DrishtiException.class);
            assertThat(lakes.resolve("bad.yaml")).doesNotExist();
        }
    }

    @Test
    void aLiteralCredentialIsRefusedNamingTheKeyNotTheValue() throws Exception {
        assertThatThrownBy(() -> SourceRoots.add(ADMIN, lakes, "leaky", data.toString(), "", Map.of("secret-key", SECRET), env))
                .hasMessageContaining("storage.secret-key").hasMessageContaining("${ENV_VARIABLE}").satisfies(e -> assertThat(e.getMessage()).doesNotContain(SECRET));
        assertThat(lakes.resolve("leaky.yaml")).doesNotExist();
        assertThatThrownBy(() -> SourceRoots.add(ADMIN, lakes, "leaky", data.toString(), "", Map.of("endpoint", "https://u:" + SECRET + "@host/x"), env))
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain(SECRET));
        Files.writeString(lakes.resolve("hand.yaml"), "lake: hand\nmanaged: false\nroot: " + data + "\nstorage:\n  password: " + SECRET + "\n");
        SourceRoots r = SourceRoots.read(lakes, env);
        assertThat(r.all()).doesNotContainKey("hand");
        assertThat(r.refused().get("hand")).contains("storage.password").doesNotContain(SECRET);
    }

    @Test
    void secretsAreReferencesEverywhereTheyAreShown() {
        SourceRoot r = SourceRoots.read(lakes, env).get("files");
        assertThat(r.toString()).doesNotContain(SECRET);
        assertThat(r.secrets().get("access-key")).isEqualTo("${BUCKET_KEY}");
        Health h = r.health(env, Instant.now());
        assertThat(h.toString()).doesNotContain(SECRET);
    }

    @Test
    void healthIsUpDegradedOrDownInWords() throws Exception {
        SourceRoot r = SourceRoots.read(lakes, env).get("files");
        assertThat(r.health(env, Instant.now()).state()).isEqualTo(Health.State.UP);
        Health noVar = r.health(k -> null, Instant.now());
        assertThat(noVar.state()).isEqualTo(Health.State.DEGRADED);
        assertThat(noVar.reasons()).anyMatch(s -> s.contains("BUCKET_KEY") && s.contains("not set"));
        Files.writeString(lakes.resolve("filesecret.yaml"), "lake: filesecret\nmanaged: false\nroot: " + Files.createDirectories(base.resolve("secret-folder")) + "\nstorage:\n  token: file:" + base.resolve("none") + "\n");
        assertThat(SourceRoots.read(lakes, env).get("filesecret").health(env, Instant.now()).reasons()).anyMatch(s -> s.contains("secret file"));
        Path gone = base.resolve("gone");
        Files.writeString(lakes.resolve("gone.yaml"), "lake: gone\nmanaged: false\nroot: " + gone + "\n");
        Health down = SourceRoots.read(lakes, env).get("gone").health(env, Instant.now());
        assertThat(down.state()).isEqualTo(Health.State.DOWN);
        assertThat(down.reasons()).anyMatch(s -> s.contains("does not exist"));
        Path file = Files.writeString(base.resolve("afile"), "x");
        Files.writeString(lakes.resolve("isfile.yaml"), "lake: isfile\nmanaged: false\nroot: " + file + "\n");
        assertThat(SourceRoots.read(lakes, env).get("isfile").health(env, Instant.now()).state()).isEqualTo(Health.State.DOWN);
    }

    @Test
    void badFilesAreListedWithWordsNotSkipped() throws Exception {
        Files.writeString(lakes.resolve("typo.yaml"), "lake: typo\nmanaged: false\nroot: " + data + "\nrot: x\n");
        Files.writeString(lakes.resolve("tabled.yaml"), "lake: tabled\nmanaged: false\nroot: " + data + "\ntables:\n  a.b: {path: x}\n");
        Files.writeString(lakes.resolve("maybe.yaml"), "lake: maybe\nmanaged: maybe\nroot: " + data + "\n");
        Files.writeString(lakes.resolve("renamed.yaml"), "lake: other\nmanaged: false\nroot: " + data + "\n");
        SourceRoots r = SourceRoots.read(lakes, env);
        assertThat(r.refused().keySet()).containsExactlyInAnyOrder("typo", "tabled", "maybe", "renamed");
        assertThat(r.refused().get("typo")).contains("unknown key rot");
        assertThat(r.refused().get("tabled")).contains("no tables");
        assertThat(Set.copyOf(r.all().keySet())).containsExactly("files");
    }

    @Test
    void noLakeFolderIsNoRootsAndAnUnknownRootIsRefusedListingTheOnesThereAre() {
        assertThat(SourceRoots.read(base.resolve("absent"), env).all()).isEmpty();
        assertThatThrownBy(() -> SourceRoots.read(lakes, env).get("zzz")).hasMessageContaining("no source root 'zzz'").hasMessageContaining("files");
    }

    // G3 F5: a root never opens what the server keeps for itself

    @Test
    void aRootOverOrInsideAManagedLakesRootIsRefusedAtReadAndAtAdd() throws Exception {
        Path managed = Files.createDirectories(base.resolve("managed-data"));
        Files.createDirectories(managed.resolve("risk"));
        for (Path bad : List.of(managed, managed.resolve("risk"), base)) {                        // is, inside, contains
            String name = "m" + Math.abs(bad.hashCode());
            assertThatThrownBy(() -> SourceRoots.add(ADMIN, lakes, name, bad.toString(), "", Map.of(), env)).isInstanceOf(DrishtiException.class)
                    .hasMessageContaining("managed lake 'managed'");
            assertThat(lakes.resolve(name + ".yaml")).doesNotExist();
            Files.writeString(lakes.resolve(name + ".yaml"), "lake: " + name + "\nmanaged: false\nroot: " + bad + "\n");
        }
        SourceRoots r = SourceRoots.read(lakes, env);
        assertThat(r.all()).containsOnlyKeys("files");
        assertThat(r.refused()).hasSize(3).allSatisfy((k, v) -> assertThat(v).contains("managed lake 'managed'"));
    }

    @Test
    void aRootThroughALinkIntoAManagedLakeIsRefused() throws Exception {
        Path managed = Files.createDirectories(base.resolve("managed-data"));
        Path link = Files.createSymbolicLink(base.resolve("sneaky-link"), managed);
        assertThatThrownBy(() -> SourceRoots.add(ADMIN, lakes, "linked", link.toString(), "", Map.of(), env)).hasMessageContaining("managed lake");
    }

    @Test
    void aRootThatIsContainsOrLiesInsideTheDataFolderOrAnyReservedFolderIsRefused() throws Exception {
        Path dataFolder = Files.createDirectories(base.resolve("server-data"));
        Path inside = Files.createDirectories(dataFolder.resolve("declared"));
        Path content = Files.createDirectories(base.resolve("identity"));
        SourceRoots.Reserved reserved = new SourceRoots.Reserved(Map.of("the data folder", dataFolder, "the content store's folder", content));
        for (Path bad : List.of(dataFolder, inside, base, content)) {
            assertThatThrownBy(() -> SourceRoots.add(ADMIN, lakes, "x", bad.toString(), "", Map.of(), env, reserved)).isInstanceOf(DrishtiException.class)
                    .hasMessageContaining("keeps for itself");
        }
        assertThat(lakes.resolve("x.yaml")).doesNotExist();
        assertThat(SourceRoots.add(ADMIN, lakes, "elsewhere", Files.createDirectories(base.resolve("shared-files")).toString(), "", Map.of(), env, reserved).name())
                .isEqualTo("elsewhere");
        Files.writeString(lakes.resolve("hand.yaml"), "lake: hand\nmanaged: false\nroot: " + dataFolder + "\n");     // by hand: refused at read, with the words
        SourceRoots r = SourceRoots.read(lakes, env, reserved);
        assertThat(r.all()).doesNotContainKey("hand");
        assertThat(r.refused().get("hand")).contains("the data folder");
    }

    @Test
    void aPersonalFolderOrTheNamePersonalIsNeverARoot() throws Exception {
        Path personal = Files.createDirectories(base.resolve("elsewhere/personal/ann"));
        assertThatThrownBy(() -> SourceRoots.add(ADMIN, lakes, "p1", personal.toString(), "", Map.of(), env)).hasMessageContaining("personal/");
        assertThatThrownBy(() -> SourceRoots.add(ADMIN, lakes, "p2", personal.getParent().toString(), "", Map.of(), env)).hasMessageContaining("personal/");
        assertThatThrownBy(() -> SourceRoots.add(ADMIN, lakes, "p3", personal.getParent().getParent().toString(), "", Map.of(), env)).hasMessageContaining("personal/");
        assertThatThrownBy(() -> SourceRoots.add(ADMIN, lakes, "personal", Files.createDirectories(base.resolve("fine")).toString(), "", Map.of(), env))
                .hasMessageContaining("reserved");
        Files.writeString(lakes.resolve("personal.yaml"), "lake: personal\nmanaged: false\nroot: " + base.resolve("fine") + "\n");
        assertThat(SourceRoots.read(lakes, env).refused().get("personal")).contains("reserved");
    }

    @Test
    void twoRootsNeverShareFiles() throws Exception {
        Path sub = Files.createDirectories(data.resolve("sub"));
        assertThatThrownBy(() -> SourceRoots.add(ADMIN, lakes, "inner", sub.toString(), "", Map.of(), env)).hasMessageContaining("overlaps the source root 'files'");
        assertThat(lakes.resolve("inner.yaml")).doesNotExist();
    }
}
