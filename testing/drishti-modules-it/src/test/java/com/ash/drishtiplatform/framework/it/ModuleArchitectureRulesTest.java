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
import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The architecture rules that name a module's packages (they moved here from {@code drishti-it} with E1: the kernel's rule project no longer
 * has a module on its class path). The rules read the modules' jars (packaging/dist) as files, so no module is on this project's class path: the servers of its other tests
 * run on the built packages.
 */
@Tag("kernel")
class ModuleArchitectureRulesTest {

    /** The classes of the modules' jars (packaging/dist/target/module-jars): imported from the files, never from this project's class path. */
    static final JavaClasses MODULES = imported();

    static JavaClasses imported() {
        try {
            List<java.util.jar.JarFile> files = new java.util.ArrayList<>();
            for (Path p : jars()) {
                files.add(new java.util.jar.JarFile(p.toFile()));
            }
            return new ClassFileImporter().importJars(files);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static List<Path> jars() {
        Path dir = Path.of(System.getProperty("drishti.module.jars"));
        try (Stream<Path> s = Files.list(dir)) {
            return s.filter(p -> p.toString().endsWith(".jar")).sorted().toList();
        } catch (IOException e) {
            throw new IllegalStateException("the modules' jars are built by packaging/dist (build all): " + dir, e);
        }
    }

    /**
     * The domain packages of the stock modules' jars: market_data's server part is the one module with code. The banking rules (banking and
     * economy never import each other, banking's compute is plain Java) went to the banking application with its module.
     */
    static final String[] DOMAINS = {"com.ash.drishtiplatform.framework.marketdata.."};

    @Test
    void theModulesHaveTheirClasses() {
        assertThat(MODULES.stream().map(c -> c.getPackageName().split("\\."))
                .filter(p -> p.length > 4 && p[2].equals("drishtiplatform") && p[3].equals("framework")).map(p -> p[4]).distinct().toList()).contains("marketdata");
    }

    @Test
    void everyRuleHolds() {
        List<ArchRule> rules = List.of(coreNeverImportsADomain);
        rules.forEach(r -> r.check(MODULES));
    }

    /** The rule of the core, over the classes of the modules: nothing outside a domain's packages depends on one inside them. */
    static final ArchRule coreNeverImportsADomain = noClasses()
            .that().resideOutsideOfPackages(DOMAINS)
            .should().dependOnClassesThat().resideInAnyPackage(DOMAINS)
            .because("the core knows no industry: a domain registers with the core through its SPIs (docs/architecture/KERNEL_AND_MODULES.md)")
            .allowEmptyShould(true);
}
