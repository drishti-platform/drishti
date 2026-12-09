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
package com.ash.drishtiplatform.framework.server;

import com.ash.drishtiplatform.framework.module.runtime.ModuleHealth;
import com.ash.drishtiplatform.framework.server.modules.ModuleNode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * The loud check of an integration run (i9d): a module of the install's packages that the server refused is a failed run, with the refusal's
 * reason, never a run that carries on without the module. Expected modules are {@code drishti.test.expect-modules} (comma list), or every
 * {@code .dmod} package of (the install's packages folder). Only the tests' check: the product keeps logging a refusal as it does.
 */
public final class ExpectedModules {

    private static final String REFUSED = "module refused: ";

    private ExpectedModules() {
    }

    /** The module ids expected: the property, or the packages' ids ({@code banking-1.0.0.dmod} is {@code banking}). */
    public static Set<String> expected() {
        String set = System.getProperty("drishti.test.expect-modules", "").strip();
        if (!set.isEmpty()) {
            return new TreeSet<>(Arrays.stream(set.split(",")).map(String::strip).filter(x -> !x.isEmpty()).toList());
        }
        Set<String> ids = new TreeSet<>();
        String home = System.getProperty("drishti.modules.home");
        if (home == null || !Files.isDirectory(Path.of(home))) {
            return ids;                                 // a run without the install's packages expects none
        }
        try (Stream<Path> s = Files.list(Path.of(System.getProperty("drishti.modules.home")))) {
            s.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".dmod"))
                    .forEach(n -> ids.add(n.substring(0, n.length() - ".dmod".length()).replaceFirst("-\\d[\\w.]*$", "")));
        } catch (IOException e) {
            throw new IllegalStateException("the packages cannot be listed: " + e, e);
        }
        return ids;
    }

    /** Fails with the refusal lines (the reasons) of the expected modules in the server's log; a log not yet written has none. */
    public static void check(Path serverLog, Set<String> expected) {
        List<String> text;
        try {
            text = Files.exists(serverLog) ? Files.readAllLines(serverLog, StandardCharsets.UTF_8) : List.of();
        } catch (IOException e) {
            throw new IllegalStateException("the server log cannot be read: " + e, e);
        }
        check(text, expected, serverLog.toString());
    }

    public static void check(List<String> logLines, Set<String> expected, String where) {
        List<String> refused = new ArrayList<>();
        for (String line : logLines) {
            int at = line.indexOf(REFUSED);
            if (at >= 0) {
                String rest = line.substring(at + REFUSED.length());
                String id = rest.split("[ :]", 2)[0];
                if (expected.contains(id)) {
                    refused.add(rest);
                }
            }
        }
        if (!refused.isEmpty()) {
            throw new IllegalStateException("an expected module was refused (" + where + "), so this run would go on without it: "
                    + String.join(" | ", refused) + ". Install the matching module, or name the modules this run expects with -Ddrishti.test.expect-modules=");
        }
    }

    /**
     * The check of an in-process server (a Spring test context): once it is refreshed, a {@link ModuleNode} that refused an expected module
     * fails the context with the reason. A context without module node, or without expected modules, passes.
     */
    static void check(ConfigurableApplicationContext context) {
        Set<String> expected = expected();
        ModuleNode node = expected.isEmpty() ? null : context.getBeanProvider(ModuleNode.class).getIfAvailable();
        if (node == null || node.runtime() == null) {
            return;
        }
        List<String> refused = node.runtime().health().stream()
                .filter(h -> h.state() == ModuleHealth.State.REFUSED && expected.contains(h.id())).map(ModuleHealth::line).toList();
        if (!refused.isEmpty()) {
            throw new IllegalStateException("an expected module was refused, so this run would go on without it: " + String.join(" | ", refused)
                    + ". Install the matching module, or name the modules this run expects with -Ddrishti.test.expect-modules=");
        }
    }

    /** The check of a server that is ready: its log, against the expected modules. */
    public static void check(Path work) {
        check(work.resolve("server.log"), expected());
    }
}
