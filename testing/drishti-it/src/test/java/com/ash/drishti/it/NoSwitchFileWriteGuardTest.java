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

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * S-T3 (i9b lane C, decision S1): the switch ledger is the only store of module, engine and connector switches, and Admin never writes a
 * file. Red until the file writers are deleted, after i9a merges. The rule that {@code ModuleSwitches.decide} is reached only with a
 * {@code SwitchSnapshot} joins when {@code decide} takes one. Names, not classes, so the rules outlive the methods they forbid.
 */
@AnalyzeClasses(packages = "com.ash.drishti", importOptions = ImportOption.DoNotIncludeTests.class)
class NoSwitchFileWriteGuardTest {

    private static DescribedPredicate<JavaMethodCall> calls(String owner, String method) {
        return DescribedPredicate.describe(owner + "." + method, c -> c.getTarget().getOwner().getFullName().equals(owner)
                && c.getTarget().getName().equals(method));
    }

    @ArchTest
    static final ArchRule noModuleSwitchFileIsWritten = noClasses()
            .should().callMethodWhere(calls("com.ash.drishti.registry.YamlAccessStore", "setEnabled"))
            .because("a module switch is a ledger entry (S1): Admin never writes config/modules/<id>.yaml");

    @ArchTest
    static final ArchRule noEngineSwitchFileIsWritten = noClasses()
            .should().callMethodWhere(calls("com.ash.drishti.server.engines.EngineFiles", "write"))
            .because("an engine switch is a ledger entry for a node or for all (S1): Admin never writes config/engines/<id>.yaml");

    @ArchTest
    static final ArchRule noConnectorSwitchFileIsWritten = noClasses()
            .should().callMethodWhere(calls("com.ash.drishti.server.connectors.ConnectorManager", "switchOverride"))
            .because("a connector switch is a ledger entry (S1): Admin never writes the connector file's enabled");
}
