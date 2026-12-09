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

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Microkernel guards MK-G1 and MK-G2 (docs/architecture/MICROKERNEL.md, section "Guards"): who reaches what. Each has a shrinking baseline
 * ({@code guards/<id>.baseline}, see {@link GuardBaseline}). The scan is over the shipped sources (the module's own source tree), which names every
 * type the compiled class names; banking's general reach stays with {@code BankingReachTest} and {@code kernel-internals.txt}, not repeated here.
 */
@Tag("kernel")
class MicrokernelReachGuardsTest {

    private static final Pattern MODULE_SOURCE = Pattern.compile("^modules/([^/]+)/java/.+");
    private static final Pattern DRISHTI_PACKAGE = Pattern.compile("\\bcom\\.ash\\.drishti\\.((?:[a-z0-9_]+\\.)*[a-z0-9_]+)\\.[A-Z]");
    /** A wildcard import names no class, so the pattern above misses it: {@code import com.ash.drishtiplatform.framework.x.y.*;}. */
    private static final Pattern DRISHTI_WILDCARD = Pattern.compile("\\bcom\\.ash\\.drishti\\.((?:[a-z0-9_]+\\.)*[a-z0-9_]+)\\.\\*");
    private static final Pattern PACKAGE_DECLARATION = Pattern.compile("(?m)^\\s*package\\s+([\\w.]+)\\s*;");
    private static final Pattern ENGINE_HOST = Pattern.compile("\\bcom\\.ash\\.engine\\.host\\.");

    /** What no module may ever name: an engine host, the server's engine hosting, the compute engine. */
    private static final Set<String> FORBIDDEN = Set.of("com.ash.drishtiplatform.framework.enginehost", "com.ash.drishtiplatform.framework.server.enginehost", "com.ash.drishtiplatform.framework.server.compute");

    /** MK-G1: a module reaches only the kernel API, the engine API and its own code; never an engine host, never the server's compute. */
    @Test
    void g1ModulesReachOnlyTheKernelApi() {
        Set<String> found = new TreeSet<>();
        for (GuardSources.Source s : GuardSources.main(r -> MODULE_SOURCE.matcher(r).matches())) {
            String module = moduleOf(s.rel());
            Matcher host = ENGINE_HOST.matcher(s.code());
            if (host.find()) {
                found.add(module + " : FORBIDDEN com.ash.drishtiplatform.api.engine.host");
            }
            for (Pattern named : List.of(DRISHTI_PACKAGE, DRISHTI_WILDCARD)) {
                Matcher m = named.matcher(s.code());
                while (m.find()) {
                    String pkg = "com.ash.drishtiplatform.framework." + m.group(1);
                    if (kernelApi(pkg) || ownPackage(module, pkg)) {
                        continue;
                    }
                    if (FORBIDDEN.stream().anyMatch(f -> pkg.equals(f) || pkg.startsWith(f + "."))) {
                        found.add(module + " : FORBIDDEN " + pkg);
                    } else if (!module.equals("banking")) {          // banking's general reach: BankingReachTest + kernel-internals.txt
                        found.add(module + " : " + pkg);
                    }
                }
            }
        }
        GuardBaseline.check("mk-g1", "a module reaches only the kernel API, the engine API and its own code, never an engine host or server.compute (named or by wildcard import); a domain module's wider list is its own java/kernel-internals.txt, held by the module's reach test", found);
    }

    /** MK-G2 (source half): a module takes nothing of the kernel's Spring context but kernel-API beans: no ApplicationContext, Environment, DataSource, BeanFactory. */
    @Test
    void g2ModulesTakeOnlyKernelApiBeansFromTheKernelContext() {
        Map<String, Pattern> kinds = Map.of(
                "ApplicationContext", Pattern.compile("\\bimport\\s+org\\.springframework\\.context\\.(?:Configurable)?ApplicationContext\\s*;"),
                "BeanFactory", Pattern.compile("\\bimport\\s+org\\.springframework\\.beans\\.factory\\.(?:\\w+\\.)?\\w*BeanFactory\\s*;"),
                "Environment", Pattern.compile("\\bimport\\s+org\\.springframework\\.core\\.env\\.(?:Configurable)?Environment\\s*;"),
                "DataSource", Pattern.compile("\\bimport\\s+javax\\.sql\\.DataSource\\s*;"));
        Set<String> found = GuardSources.hits(GuardSources.main(r -> MODULE_SOURCE.matcher(r).matches()), kinds, r -> false);
        GuardBaseline.check("mk-g2", "source half only: a module takes only kernel-API beans from the kernel's context, so its sources import no ApplicationContext, Environment, DataSource or BeanFactory (the run-time half is not built yet)", found);
    }

    private static String moduleOf(String rel) {
        Matcher m = MODULE_SOURCE.matcher(rel);
        return m.matches() ? m.group(1) : rel;
    }

    private static boolean kernelApi(String pkg) {
        return pkg.equals("com.ash.drishtiplatform.api") || pkg.startsWith("com.ash.drishtiplatform.api.") || pkg.startsWith("com.ash.drishtiplatform.api.kernel.api");
    }

    /** A module's own code: the packages its sources declare (found on first use, per module). */
    private static final Map<String, Set<String>> OWN = new java.util.concurrent.ConcurrentHashMap<>();

    private static boolean ownPackage(String module, String pkg) {
        Set<String> own = OWN.computeIfAbsent(module, k -> {
            Set<String> out = new TreeSet<>();
            for (GuardSources.Source s : GuardSources.main(r -> moduleOf(r).equals(k))) {
                Matcher m = PACKAGE_DECLARATION.matcher(s.code());
                if (m.find()) {
                    out.add(m.group(1));
                }
            }
            return out;
        });
        return own.stream().anyMatch(o -> pkg.equals(o) || pkg.startsWith(o + ".") || o.startsWith(pkg + "."));
    }
}
