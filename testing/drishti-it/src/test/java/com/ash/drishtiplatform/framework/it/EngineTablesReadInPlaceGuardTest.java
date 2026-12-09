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

import com.ash.drishtiplatform.api.engine.guards.scan.EngineTablesReadInPlaceScan;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * E-D guard over the framework's classes: an answer's table may be read in place from a mapped file, so nothing outside the engine library
 * calls the five whole-column array accessors of {@code Table}. The scan is {@link EngineTablesReadInPlaceScan} of drishti-api's engine-guards, the
 * same one the API repository runs on its own classes. The one exception is the output gate's {@code Masked} record, whose accessors forward
 * to the table it wraps. The baseline is empty and stays so.
 */
@Tag("kernel")
class EngineTablesReadInPlaceGuardTest {

    @Test
    void noOneOutsideTheEngineLibraryReadsAWholeColumnAsAnArray() {
        JavaClasses classes = new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS).importPackages("com.ash.drishtiplatform.framework");
        assertThat(EngineTablesReadInPlaceScan.found(classes, Set.of("com.ash.drishtiplatform.framework.enginehost.OutputGate$Masked")))
                .as("calls of Table's array accessors outside com.ash.drishtiplatform.api.engine (read Table.columns() instead)").isEmpty();
    }
}
