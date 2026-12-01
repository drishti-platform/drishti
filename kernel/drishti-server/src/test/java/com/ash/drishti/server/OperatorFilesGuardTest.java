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
package com.ash.drishti.server;

import com.ash.lake.tck.TestRoots;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * The operator-files guard (owner rule of 2026-11-14): the server never generates, rewrites, moves, archives or retires an operator's file
 * (a connector file, the site's configuration, the module and pack files of the site's folders). An edit in Admin is a database override
 * ({@code drishti_override}) or Drishti's own copy under the data folder; a removal is a switch in the ledger, with the words that tell the
 * operator what to remove ({@code ConnectorManager.removeYourself}). A server class of the kernel or a module that writes, moves or deletes
 * files and names an operator root ({@code Roots.site/config/connectors/localFile/guardWrite}, the connectors', packs', BI and site-tables
 * folders' settings, {@code application.local}) is refused. {@link #BASELINE} only shrinks: an entry that no longer breaks the rule fails
 * the test until it is removed. The command-line tools ({@code server/cli/}) are the operator's own act and are not server classes.
 */
class OperatorFilesGuardTest {

    /** Classes that still write an operator's file, with what has to change; an empty list is the goal. */
    static final List<String> BASELINE = List.of(
            // approved Admin -> Configuration settings are written to application.local.yaml, which application.yaml imports before any database exists:
            // moving them needs a data-folder import (the owner's decision)
            "kernel/drishti-server/src/main/java/com/ash/drishti/server/settings/SettingProposals.java");

    /** Classes that name an operator root only to read it; every write of theirs is under Drishti's data folder (checked by name, with the reason). */
    static final List<String> READS_THE_ROOT_WRITES_THE_DATA_FOLDER = List.of(
            "kernel/drishti-server/src/main/java/com/ash/drishti/server/deploy/PackDeployService.java");     // reads the site's packs folder; deploys, keeps and rolls back under <data>/packs/installed

    private static final Pattern WRITES = Pattern.compile("Files\\.(write|writeString|move|copy|delete|deleteIfExists|newOutputStream|newBufferedWriter|createFile|"
            + "createDirectories|createTempFile|walkFileTree)\\b|FileReplace\\.atomically\\(|new FileWriter|new FileOutputStream|\\.renameTo\\(|\\.delete\\(\\)");
    private static final Pattern OPERATOR_ROOT = Pattern.compile("Roots\\.(site|config|connectors|localFile|guardWrite)\\(|PackPaths\\.packsDir|\"drishti\\.bi\\.dir\"|"
            + "\"drishti\\.tables\\.site\"|\"drishti\\.packs\\.dir\"|\"drishti\\.sources\\.connectors-dir\"|application\\.local");
    /** The two classes that are the one resolver of the roots and the one atomic replace. */
    private static final List<String> EXEMPT = List.of("/api/Roots.java", "/api/FileReplace.java", "/server/cli/");

    private static List<String> offenders() throws IOException {
        Path root = SiteFolderGuardTest.root();
        List<Path> sources = new ArrayList<>();
        for (String top : List.of("kernel", "modules")) {
            if (!Files.isDirectory(root.resolve(top))) {
                continue;
            }
            try (Stream<Path> w = Files.walk(root.resolve(top))) {
                sources.addAll(w.filter(p -> p.toString().endsWith(".java") && p.toString().contains("/src/main/java/")
                        && !p.toString().contains("/target/")).toList());
            }
        }
        List<String> bad = new ArrayList<>();
        for (Path f : sources) {
            String rel = root.relativize(f).toString().replace('\\', '/');
            if (EXEMPT.stream().anyMatch(rel::contains) || READS_THE_ROOT_WRITES_THE_DATA_FOLDER.contains(rel)) {
                continue;
            }
            String src = Files.readString(f);
            if (WRITES.matcher(src).find() && OPERATOR_ROOT.matcher(src).find()) {
                bad.add(rel);
            }
        }
        return bad;
    }

    @Test
    void noServerClassWritesUnderTheOperatorsRoots() throws IOException {
        List<String> bad = new ArrayList<>(offenders());
        bad.removeAll(BASELINE);
        assertThat(bad).as("server classes that write, move or delete files and name an operator root: write Drishti's own copy under the data folder"
                + " (or a drishti_override row), never the operator's file").isEmpty();
    }

    @Test
    void theBaselineOnlyShrinks() throws IOException {
        List<String> offenders = offenders();
        assertThat(BASELINE.stream().filter(b -> !offenders.contains(b)).toList()).as("baseline entries that no longer break the rule: remove them").isEmpty();
    }

    @Test
    void anUninstallNeverMovesAnOperatorsFile() throws IOException {
        Path root = SiteFolderGuardTest.root();
        String service = Files.readString(root.resolve("kernel/drishti-server/src/main/java/com/ash/drishti/server/admin/ArtifactService.java"));
        assertThat(service).as("ArtifactService names no operator root for a write").doesNotContain("guardWrite(");
        String paths = Files.readString(root.resolve("kernel/drishti-server/src/main/java/com/ash/drishti/server/admin/ArtifactPaths.java"));
        assertThat(paths).as("an archive is restored only into Drishti's own areas").doesNotContain("case \"packs\" ->").doesNotContain("case \"connectors\" ->");
    }
}
