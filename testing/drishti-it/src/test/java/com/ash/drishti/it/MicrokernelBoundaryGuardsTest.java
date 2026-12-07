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

import com.tngtech.archunit.core.domain.JavaCall;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Microkernel guards MK-G5, MK-G6, MK-G10 and MK-G13 (docs/architecture/MICROKERNEL.md, section "Guards"): the boundary calls, the health
 * contract, the switch ledger and the words of the containment codes. Each has a shrinking baseline ({@code guards/<id>.baseline}, see
 * {@link GuardBaseline}). MK-G5 and MK-G10 are ArchUnit call rules over the compiled classes; the others read the shipped sources.
 */
@Tag("kernel")
class MicrokernelBoundaryGuardsTest {

    private static final Set<String> OBJECT_METHODS = Set.of("toString", "hashCode", "equals", "getClass", "notify", "notifyAll", "wait");

    private static JavaClasses classes() {
        return new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS).importPackages("com.ash.drishti", "com.ash.engine");
    }

    /** The calls of the classes, as {@code Origin -> Owner.method} lines, for the targets and origins the rule names. */
    private static Set<String> calls(JavaClasses classes, java.util.function.Predicate<JavaCall<?>> match) {
        Set<String> out = new TreeSet<>();
        for (JavaClass c : classes) {
            List<JavaCall<?>> all = new java.util.ArrayList<>();
            all.addAll(c.getMethodCallsFromSelf());
            all.addAll(c.getConstructorCallsFromSelf());
            for (JavaCall<?> call : all) {
                if (match.test(call)) {
                    out.add(topLevel(call.getOriginOwner().getName()) + " -> " + call.getTargetOwner().getName() + "." + call.getName());
                }
            }
        }
        return out;
    }

    private static String topLevel(String className) {
        int i = className.indexOf('$');
        return i < 0 ? className : className.substring(0, i);
    }

    /** MK-G5: methods of Engine and Session are called only from EngineInstance and Sessions. */
    @Test
    void g5EngineCodeIsCalledOnlyThroughTheBoundary() {
        Set<String> found = calls(classes(), call -> {
            JavaClass owner = call.getTargetOwner();
            JavaClass origin = call.getOriginOwner();
            boolean engineType = owner.isAssignableTo("com.ash.engine.Engine") || owner.isAssignableTo("com.ash.engine.Session");
            String originTop = topLevel(origin.getName());
            return engineType && !OBJECT_METHODS.contains(call.getName())
                    && !origin.isAssignableTo("com.ash.engine.Engine") && !origin.isAssignableTo("com.ash.engine.Session")
                    && !originTop.equals("com.ash.engine.host.EngineInstance") && !originTop.equals("com.ash.engine.host.Sessions");
        });
        GuardBaseline.check("mk-g5", "methods of Engine and Session are invoked only through EngineInstance.request and Sessions (the boundary: ask pool, deadline, quarantine); the 2 HostedEngine lines are the calls inside the lambda passed to EngineInstance.request", found);
    }

    /** MK-G10 (call half): the switch ledger is written only from the Admin controllers (the CLI reaches it through them). */
    @Test
    void g10SwitchLedgerWritesOnlyFromAdmin() {
        Set<String> found = calls(classes(), call -> {
            String origin = topLevel(call.getOriginOwner().getName());
            String target = call.getTargetOwner().getName();
            return (target.equals("com.ash.drishti.identity.SwitchLedger") || target.equals("com.ash.drishti.identity.OverrideStore"))
                    && Set.of("set", "merge").contains(call.getName())
                    && !origin.equals("com.ash.drishti.identity.SwitchLedger") && !origin.equals("com.ash.drishti.identity.OverrideStore")
                    && !origin.endsWith("AdminController")
                    && !origin.equals("com.ash.drishti.server.modules.OverrideModuleLedger")      // the one writer of the module set documents (scope module), behind ModuleSetStore; its callers are Admin
                    && !origin.equals("com.ash.drishti.server.modules.ModuleAccessRows")      // the one writer of module access rows (role check, grant closure, audit, AccessChanged): ModuleAdminController's Access tab and a hot add behind ModuleSetCoordinator; its callers are Admin
                    && !origin.equals("com.ash.drishti.server.settings.SettingProposals")      // the four-eyes service behind Admin -> Configuration's controller
                    && !(origin.equals("com.ash.drishti.server.switches.SwitchSync") && call.getName().equals("merge"));   // gossip: correct for ever
        });
        found.addAll(changesWithAScopeOutsideTheLedger());
        GuardBaseline.check("mk-g10", "SwitchLedger.set and merge, and OverrideStore.set and merge (an Admin edit of a connector or a setting), are called only from Admin controllers (and the settings proposals they front) and, for merge, SwitchSync (gossip); every Change names a SwitchLedger scope constant, so run-time states never enter the ledger", found);
    }

    /** The second half of the ledger rule: {@code new SwitchLedger.Change(scope, ...)} names a scope of {@code SwitchLedger.SCOPES}, as a constant. */
    private static Set<String> changesWithAScopeOutsideTheLedger() {
        Set<String> scopes = new TreeSet<>();
        try {
            java.lang.reflect.Field f = Class.forName("com.ash.drishti.identity.SwitchLedger").getDeclaredField("SCOPES");
            f.setAccessible(true);
            for (Object o : (Set<?>) f.get(null)) {
                scopes.add(o.toString());
            }
            Class<?> ledger = Class.forName("com.ash.drishti.identity.SwitchLedger");
            Set<String> constants = new TreeSet<>();
            for (java.lang.reflect.Field c : ledger.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isPublic(c.getModifiers()) && c.getType() == String.class && scopes.contains(c.get(null))) {
                    constants.add(c.getName());
                }
            }
            Pattern change = Pattern.compile("\\bnew\\s+(?:com\\.ash\\.drishti\\.identity\\.)?SwitchLedger\\s*\\.\\s*Change\\s*\\(\\s*([^,]+),");
            Set<String> out = new TreeSet<>();
            for (GuardSources.Source s : GuardSources.main(r -> !GuardSources.name(r).equals("SwitchLedger.java"))) {
                Matcher m = change.matcher(s.code());
                while (m.find()) {
                    String arg = m.group(1).replaceAll("\\s+", "").replace("com.ash.drishti.identity.", "");
                    if (!arg.startsWith("SwitchLedger.") || !constants.contains(arg.substring("SwitchLedger.".length()))) {
                        out.add(s.rel() + " : Change scope not a SwitchLedger scope constant (" + arg + ")");
                    }
                }
            }
            return out;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("SwitchLedger.SCOPES is the rule's source: " + e, e);
        }
    }

    /** MK-G6: health only through the contract: no method health answering String or Map; DEGRADED and DOWN only in Health and HealthView. */
    @Test
    void g6HealthOnlyThroughTheContract() {
        Map<String, Pattern> kinds = Map.of(
                "health() answers String/Map", Pattern.compile("\\b(?:String|Map\\s*<[^;{()]*>|Map)\\s+health\\s*\\("),
                "literal DEGRADED/DOWN", Pattern.compile("\"(?:DEGRADED|DOWN)\""),
                "constant DEGRADED/DOWN", Pattern.compile("(?m)^\\s*(?:DEGRADED|DOWN)\\s*[,;(]"));
        Set<String> found = GuardSources.hits(GuardSources.main(r -> true), kinds,
                r -> GuardSources.name(r).equals("Health.java") || GuardSources.name(r).equals("HealthView.java"));
        GuardBaseline.check("mk-g6", "health is answered only through the Health contract: no health() answering String or Map, no DEGRADED or DOWN literal outside Health and HealthView", found);
    }

    /** The containment codes the design adds or uses and the code raises (ENG-1015, ENG-5026 and ENG-7003 were listed before; nothing raises or specifies them, so they left) (docs/architecture/ENGINES_IN_DRISHTI.md and the fault drill) and the file that gives each its sentence. */
    private static final List<String> CONTAINMENT_CODES = List.of("ENG-1016", "ENG-5002", "ENG-5010", "ENG-5011", "ENG-5023",
            "ENG-5027", "ENG-7004", "ENG-9000");
    private static final String CODES_FILE = "docs/architecture/ENGINES_IN_DRISHTI.md";

    /** MK-G13: every containment state has words: each code is in the codes file on a line that says what it means (more than the code alone). */
    @Test
    void g13EveryContainmentCodeHasWords() {
        String text = GuardSources.read(RepositoryFiles.root().resolve(CODES_FILE));
        Set<String> found = new TreeSet<>();
        for (String code : CONTAINMENT_CODES) {
            Matcher m = Pattern.compile("(?m)^.*" + Pattern.quote(code) + ".*$").matcher(text);
            boolean worded = false;
            while (m.find()) {
                worded |= m.group().replace(code, "").trim().split("\\s+").length >= 6;
            }
            if (!worded) {
                found.add(code + " : no sentence in " + CODES_FILE);
            }
        }
        GuardBaseline.check("mk-g13", "each containment code has a sentence in the codes file (" + CODES_FILE + ")", found);
    }

    /**
     * i9f MM07, one transport: the module set travels through the stores that replicate already; nothing under {@code server/modules} calls a
     * peer ({@code PeerHttp}, {@code net.http()}) or maps a new {@code /api/v1/net/} path (the one there is the status the nodes serve).
     */
    @Test
    void theModuleSetCallsNoPeer() {
        Set<String> found = new TreeSet<>();
        for (GuardSources.Source s : GuardSources.main(r -> r.contains("/com/ash/drishti/server/modules/"))) {
            if (s.code().contains("PeerHttp") || s.code().contains("net.http()") || s.code().contains(".http().")) {
                found.add(s.rel() + " : calls a peer");
            }
            if (s.code().contains("/api/v1/net/") && !s.rel().endsWith("/ModulePublicController.java")) {
                found.add(s.rel() + " : names a /api/v1/net/ path");
            }
        }
        org.assertj.core.api.Assertions.assertThat(found).as("the module set reads digests and stores; it calls no peer").isEmpty();
    }

    /** i9f MM07, one writer: the module set documents are written only by ModuleSets (the node asked), never by the follower or another class. */
    @Test
    void theModuleSetDocumentsHaveOneWriter() {
        Set<String> found = calls(classes(), call -> call.getTargetOwner().getName().equals("com.ash.drishti.module.runtime.ModuleSetStore")
                && Set.of("put", "remove", "restore").contains(call.getName())
                && !topLevel(call.getOriginOwner().getName()).equals("com.ash.drishti.server.modules.ModuleSets"));
        org.assertj.core.api.Assertions.assertThat(found).as("ModuleSetStore.put, remove and restore are called only by ModuleSets").isEmpty();
    }
}
