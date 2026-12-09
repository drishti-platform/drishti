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

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.engine.guards.scan.OneHealthShapeScan;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * H-T2: one health shape (docs/architecture/LIFECYCLE.md section 7, owner rule 2026-11-29) over the framework's classes. The scan is
 * {@link OneHealthShapeScan} of drishti-api's engine-guards, the same one the API repository runs on its own classes: engines, connectors,
 * modules and packs answer {@code com.ash.drishtiplatform.api.engine.Health}, the kernel's old copies are gone, no connector answers a string, and a
 * part's own check is never called directly but handed to {@code HealthCalls}. The boards below are the framework classes that do the handing.
 */
@Tag("kernel")
class OneHealthShapeGuardTest {

    /** The boards that hand a part's check to {@code HealthCalls}, by method reference. */
    private static final Set<String> BOARDS = Set.of("com.ash.drishtiplatform.framework.engine.source.SourceRegistry", "com.ash.drishtiplatform.framework.engine.source.ConnectionProbe",
            "com.ash.drishtiplatform.framework.server.lifecycle.ModuleLifecycles");

    private static final JavaClasses CLASSES = new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.ash.drishtiplatform.framework");

    @Test
    void theKernelsOldCopiesAreGone() {
        assertThat(OneHealthShapeScan.oldCopies(CLASSES)).as("one shape: com.ash.drishtiplatform.api.engine.Health").isEmpty();
    }

    @Test
    void everyPartAnswersTheOneShape() {
        assertThat(OneHealthShapeScan.partInterfacesAnswerHealth()).as("health() of the part interfaces").isEmpty();
        assertThat(OneHealthShapeScan.wrongAnswers(CLASSES)).as("every connector, module, engine and lifecycle part answers Health, never a string").isEmpty();
    }

    @Test
    void aPartsOwnCheckIsOnlyEverHandedToTheGuard() {
        // the plugin contract kits (framework.testkit) are tests of a part's own check, shipped as a jar
        assertThat(OneHealthShapeScan.directCalls(CLASSES, BOARDS, Set.of("com.ash.drishtiplatform.framework.testkit"))).as("a part's check goes through HealthCalls.bounded, never a direct call").isEmpty();
    }
}
