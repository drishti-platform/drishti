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
package com.ash.drishtiplatform.framework.packs.module;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;

/**
 * The settings the BI names cleanup renamed: the analytics, item and model capabilities read `drishti.analytics.*`, `drishti.items.*` and
 * `drishti.model.*` where they read `drishti.bi.*`. A site that still sets an old name (a file, the command line, an environment variable) is
 * refused at start with the new name, through {@link RetiredNames}; nothing is read from the old name and nothing is carried on with a warning.
 * Rupaka's own keys keep `drishti.bi.*` until its module declares them (the Rupaka rename).
 *
 * <p>The list is the resource {@code retired-settings.tsv}, generated from {@code tools/bi_names/bi-renames.yaml} (the table, and this list with
 * it, go in i13). Row kinds: {@code key} (an exact setting), {@code head} (every key below `<old>.`), {@code env} (a variable no key spells) and
 * {@code none} (retired with no setting to use instead: {@code use} is the words).
 */
public final class RetiredSettings {

    private static final String RESOURCE = "retired-settings.tsv";

    private RetiredSettings() {
    }

    /** One line of the list: its kind, the old name, and the new name (or the words). */
    public record Row(String kind, String old, String use) {
    }

    /** The whole list. */
    public static List<Row> rows() {
        List<Row> out = new ArrayList<>();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(RetiredSettings.class.getResourceAsStream(RESOURCE), StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null; ) {
                if (!line.isBlank() && !line.startsWith("#")) {
                    String[] p = line.split("\t", 3);
                    out.add(new Row(p[0], p[1], p[2]));
                }
            }
        } catch (IOException | NullPointerException e) {
            throw new IllegalStateException(RESOURCE + " cannot be read: " + e.getMessage(), e);
        }
        return out;
    }

    /** One refusal line for each old name a site sets in {@code env}, in the order of the list; empty when none is. */
    public static List<String> in(ConfigurableEnvironment env) {
        RetiredNames.Check check = RetiredNames.in(env);
        Set<String> said = new LinkedHashSet<>();
        List<String> out = new ArrayList<>();
        for (Row r : rows()) {
            switch (r.kind()) {
                case "key", "none" -> {
                    String where = check.whereSet(r.old());
                    if (where == null) {
                        continue;
                    }
                    boolean variable = where.startsWith("environment ");
                    String name = variable ? where.substring("environment ".length()) : r.old();
                    if (said.add(name)) {
                        out.add(RetiredNames.line(name, variable ? "environment" : where, r.use()));
                    }
                }
                case "env" -> {
                    PropertySource<?> vars = env.getPropertySources().get(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
                    Object set = vars == null ? null : vars.getProperty(r.old());
                    if (set != null && !set.toString().isBlank() && said.add(r.old())) {
                        out.add(RetiredNames.line(r.old(), "environment", r.use()));
                    }
                }
                case "head" -> {
                    for (PropertySource<?> ps : env.getPropertySources()) {
                        if (!(ps instanceof EnumerablePropertySource<?> e) || skip(ps)) {
                            continue;
                        }
                        for (String k : e.getPropertyNames()) {
                            if (k.startsWith(r.old() + ".") && !isBlank(ps, k) && said.add(k)) {
                                out.add(RetiredNames.line(k, ps.getName(), r.use() + k.substring(r.old().length())));
                            }
                        }
                    }
                }
                default -> throw new IllegalStateException("retired-settings.tsv: unknown kind '" + r.kind() + "'");
            }
        }
        return out;
    }

    private static boolean skip(PropertySource<?> ps) {
        String n = ps.getName();
        return "configurationProperties".equals(n) || RetiredNames.shipped(ps) || n.startsWith(ModuleSettingsEnvironmentPostProcessor.SOURCE)
                || StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME.equals(n);
    }

    private static boolean isBlank(PropertySource<?> ps, String key) {
        Object v = ps.getProperty(key);
        return v == null || v.toString().isBlank();
    }
}
