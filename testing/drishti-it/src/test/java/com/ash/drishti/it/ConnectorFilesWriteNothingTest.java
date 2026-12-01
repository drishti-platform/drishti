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
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Item 17 / review B5 (the rule of 2026-11-14: the server never writes connector files, no history folder): no class of
 * {@code com.ash.drishti.packs.ConnectorFiles} or {@code com.ash.drishti.server.connectors..} writes, copies, moves or deletes a file
 * ({@code java.nio.file.Files} write*, copy, move, delete*, create*, newOutputStream, newBufferedWriter; {@code FileReplace}). An Admin edit
 * is a row of {@code drishti_override} (ConnectorOverrideApiTest). RED until CONN-OVERRIDE removes {@code ConnectorFiles.write, backup,
 * delete, keepBeside, keepTextBeside, importRevision}; the empty violation list is the acceptance, there is no baseline.
 */
class ConnectorFilesWriteNothingTest {

    @ExpectedRed(blocker = "B5", because = "ConnectorFiles.write/backup/delete/keepBeside write and delete connector files and the history folder")
    @Test
    void theServerWritesNoConnectorFile() {
        var classes = new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.ash.drishti.packs", "com.ash.drishti.server.connectors");
        List<String> violations = new ArrayList<>();
        classes.stream().filter(c -> c.getFullName().equals("com.ash.drishti.packs.ConnectorFiles") || c.getFullName().startsWith("com.ash.drishti.packs.ConnectorFiles$")
                || c.getPackageName().startsWith("com.ash.drishti.server.connectors")).forEach(c -> {
            for (JavaMethodCall call : c.getMethodCallsFromSelf()) {
                String owner = call.getTarget().getOwner().getFullName();
                String m = call.getTarget().getName();
                boolean write = owner.equals("java.nio.file.Files") && (m.startsWith("write") || m.equals("move") || m.equals("copy") || m.startsWith("delete")
                        || m.startsWith("create") || m.startsWith("newOutputStream") || m.startsWith("newBufferedWriter"))
                        || owner.equals("com.ash.drishti.api.FileReplace");
                if (write) {
                    violations.add(call.getOriginOwner().getSimpleName() + "." + call.getOrigin().getName() + " -> Files." + m + " (line " + call.getLineNumber() + ")");
                }
            }
        });
        assertThat(classes.size()).as("the packages were imported").isPositive();
        assertThat(violations).as("a connector file or the history folder is written by the server").isEmpty();
    }
}
