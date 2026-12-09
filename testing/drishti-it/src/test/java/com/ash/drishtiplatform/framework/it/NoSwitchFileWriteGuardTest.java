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
package com.ash.drishtiplatform.framework.it;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * S-T3 (i9b lane C, decision S1): the switch ledger is the only store of module, engine and connector switches, and Admin never writes a
 * file: no module, engine or connector switch writer is called (module: the store, the registry; engine: EngineFiles.write; connector:
 * the switch override), and the access model's store writes no file at all. Names, not classes, so the rules outlive the methods they
 * forbid. The tools' offline decision ({@code ModuleSwitches.decide}, no server) still reads the files only: a rule that it takes a
 * {@code SwitchSnapshot} joins when it does.
 */
@AnalyzeClasses(packages = {"com.ash.drishtiplatform.framework", "com.ash.drishtiplatform.api"}, importOptions = ImportOption.DoNotIncludeTests.class)
class NoSwitchFileWriteGuardTest {

    private static DescribedPredicate<JavaMethodCall> calls(String owner, String method) {
        return DescribedPredicate.describe(owner + "." + method, c -> c.getTarget().getOwner().getFullName().equals(owner)
                && c.getTarget().getName().equals(method));
    }

    @ArchTest
    static final ArchRule noModuleSwitchFileIsWritten = noClasses()
            .should().callMethodWhere(calls("com.ash.drishtiplatform.framework.registry.YamlAccessStore", "setEnabled"))
            .orShould().callMethodWhere(calls("com.ash.drishtiplatform.framework.registry.AccessStore", "setEnabled"))
            .orShould().callMethodWhere(calls("com.ash.drishtiplatform.framework.registry.AccessRegistry", "setEnabled"))
            .orShould().callMethodWhere(calls("com.ash.drishtiplatform.framework.registry.EmbeddedAccessRegistry", "setEnabled"))
            .because("a module switch is a ledger entry (S1): Admin never writes config/modules/<id>.yaml");

    /** The access model's store reads the module and access files; it writes none of them (the switch lives in the ledger). */
    @ArchTest
    static final ArchRule theAccessStoreWritesNoFile = noClasses().that().resideInAPackage("com.ash.drishtiplatform.framework.registry..")
            .should().callMethodWhere(DescribedPredicate.describe("a file write", (JavaMethodCall c) -> {
                String owner = c.getTarget().getOwner().getFullName();
                String m = c.getTarget().getName();
                return owner.equals("java.nio.file.Files") && (m.startsWith("write") || m.equals("move") || m.equals("copy") || m.startsWith("delete")
                        || m.startsWith("create") || m.startsWith("newOutputStream") || m.startsWith("newBufferedWriter"))
                        || owner.equals("com.ash.drishtiplatform.framework.common.support.FileReplace");
            }))
            .because("a module switch is a ledger entry (S1): config/modules and config/access are read-only to the server");

    @ArchTest
    static final ArchRule noEngineSwitchFileIsWritten = noClasses()
            .should().callMethodWhere(calls("com.ash.drishtiplatform.framework.server.engines.EngineFiles", "write"))
            .because("an engine switch is a ledger entry for a node or for all (S1): Admin never writes config/engines/<id>.yaml");

    @ArchTest
    static final ArchRule noConnectorSwitchFileIsWritten = noClasses()
            .should().callMethodWhere(calls("com.ash.drishtiplatform.framework.server.connectors.ConnectorManager", "switchOverride"))
            .because("a connector switch is a ledger entry (S1): Admin never writes the connector file's enabled");
}
