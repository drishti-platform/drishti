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

import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.api.lifecycle.HealthCalls;
import com.ash.drishtiplatform.api.lifecycle.Lifecycle;
import com.ash.drishtiplatform.api.kernel.api.module.DrishtiModule;
import com.ash.drishtiplatform.api.engine.Engine;
import com.ash.drishtiplatform.api.engine.Health;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaCodeUnit;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * H-T2: one health shape (docs/architecture/LIFECYCLE.md section 7, owner rule 2026-11-29). Engines, connectors, modules and packs answer
 * {@code com.ash.drishtiplatform.api.engine.Health}; the kernel's old copies ({@code ComponentHealth}, the {@code SourceHealth} words and their prefix parse) are
 * gone; no connector answers a string; and a part's own check is never called directly: it is handed to {@link HealthCalls} (the bound,
 * one call in flight, a throw or a late answer DEGRADED), so a hanging or throwing check can stop no page, no metric and no start. A
 * part's own {@code health()} may still ask the part it wraps (a connector instance its plugin): that is the same check, not a caller.
 */
@Tag("kernel")
class OneHealthShapeGuardTest {

    private static final List<Class<?>> PARTS = List.of(SourcePlugin.class, DrishtiModule.class, Engine.class);

    /** The boards that hand a part's check to {@link HealthCalls}, by method reference. */
    private static final Set<String> BOARDS = Set.of("com.ash.drishtiplatform.framework.engine.source.SourceRegistry", "com.ash.drishtiplatform.framework.engine.source.ConnectionProbe",
            "com.ash.drishtiplatform.framework.server.lifecycle.ModuleLifecycles");

    private static final JavaClasses CLASSES = new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.ash.drishtiplatform.framework");

    @Test
    void theKernelsOldCopiesAreGone() {
        List<String> found = new ArrayList<>();
        for (JavaClass c : CLASSES) {
            if (c.getSimpleName().equals("ComponentHealth") || c.getSimpleName().equals("SourceHealth")) {
                found.add(c.getName());
            }
        }
        assertThat(found).as("one shape: com.ash.drishtiplatform.api.engine.Health").isEmpty();
    }

    @Test
    void everyPartAnswersTheOneShape() throws Exception {
        for (Class<?> part : List.of(SourcePlugin.class, DrishtiModule.class, Engine.class, Lifecycle.class)) {
            assertThat(part.getMethod("health").getReturnType()).as(part.getName() + ".health()").isEqualTo(Health.class);
        }
        List<String> wrong = new ArrayList<>();
        for (JavaClass c : CLASSES) {
            if (PARTS.stream().noneMatch(c::isAssignableTo) && !c.isAssignableTo(Lifecycle.class)) {
                continue;
            }
            for (JavaMethod m : c.getMethods()) {
                if (m.getName().equals("health") && m.getRawParameterTypes().isEmpty() && !m.getRawReturnType().isEquivalentTo(Health.class)) {
                    wrong.add(c.getName() + ".health() answers " + m.getRawReturnType().getName());
                }
            }
        }
        assertThat(wrong).as("every connector, module, engine and lifecycle part answers com.ash.drishtiplatform.api.engine.Health, never a string").isEmpty();
    }

    @Test
    void aPartsOwnCheckIsOnlyEverHandedToTheGuard() {
        List<String> direct = new ArrayList<>();
        for (JavaClass c : CLASSES) {
            if (c.getPackageName().startsWith("com.ash.drishtiplatform.framework.testkit")) {
                continue;                                              // the plugin contract kits: tests of a part's own check, shipped as a jar
            }
            c.getMethodCallsFromSelf().forEach(call -> {
                JavaClass owner = call.getTargetOwner();
                if (!call.getName().equals("health") || !call.getTarget().getRawParameterTypes().isEmpty() || !isPart(owner)) {
                    return;
                }
                JavaCodeUnit from = call.getOrigin();
                boolean delegation = from.getName().equals("health") && isPart(c);     // a wrapper's own health() asking what it wraps
                if (!delegation) {
                    direct.add(c.getName() + "." + from.getName() + " calls " + owner.getName() + ".health() (line " + call.getLineNumber() + ")");
                }
            });
            c.getMethodReferencesFromSelf().forEach(ref -> {
                if (ref.getName().equals("health") && isPart(ref.getTargetOwner()) && !BOARDS.contains(c.getName())) {
                    direct.add(c.getName() + " takes " + ref.getTargetOwner().getName() + "::health outside the boards " + BOARDS);
                }
            });
        }
        assertThat(direct).as("a part's check goes through HealthCalls.bounded, never a direct call").isEmpty();
    }

    private static boolean isPart(JavaClass c) {
        return PARTS.stream().anyMatch(c::isAssignableTo);
    }
}
