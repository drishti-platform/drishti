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

import com.tngtech.archunit.core.domain.JavaCall;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * E-D guard: an answer's table may be read in place from a mapped file, and the five array accessors of such a table copy the whole column.
 * So no class of Drishti outside the engine library ({@code com.ash.drishtiplatform.api.engine..}) calls {@code Table.texts}, {@code integers}, {@code numbers},
 * {@code flags} or {@code lists}: it reads {@code Table.columns()} (buffers and cell reads) or {@code Table.value}. The one exception is the
 * output gate's {@code Masked} record, whose five accessors forward to the table it wraps. The baseline is empty and stays so.
 */
@Tag("kernel")
class EngineTablesReadInPlaceGuardTest {

    private static final Set<String> ARRAYS = Set.of("texts", "integers", "numbers", "flags", "lists");

    @Test
    void noOneOutsideTheEngineLibraryReadsAWholeColumnAsAnArray() {
        JavaClasses classes = new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS).importPackages("com.ash.drishtiplatform.framework");
        Set<String> found = new TreeSet<>();
        for (JavaClass c : classes) {
            List<JavaCall<?>> calls = new ArrayList<>(c.getMethodCallsFromSelf());
            for (JavaCall<?> call : calls) {
                if (!ARRAYS.contains(call.getName()) || !call.getTargetOwner().isAssignableTo("com.ash.drishtiplatform.api.engine.Table")) {
                    continue;
                }
                String origin = call.getOriginOwner().getName();
                if (origin.equals("com.ash.drishtiplatform.framework.enginehost.OutputGate$Masked")) {
                    continue;
                }
                found.add(origin + " -> Table." + call.getName());
            }
        }
        assertThat(found).as("calls of Table's array accessors outside com.ash.drishtiplatform.api.engine (read Table.columns() instead)").isEmpty();
    }
}
