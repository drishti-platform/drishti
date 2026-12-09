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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * The module ids the product retired (docs/plans/MODULE_RATIONALISATION.md): a site that still holds a switch for one stops the start,
 * with the new modules and packs to switch instead. No alias is read and no file is migrated: the server never rewrites a site's files.
 * A site names a module in {@code config/modules/<id>.yaml} or in the setting {@code drishti.modules.<id>.enabled}.
 */
public final class RetiredModules {

    private RetiredModules() {
    }

    /**
     * Each retired module id of the stock modules and what replaces it, in words. An application's own retired ids are its modules' to declare
     * ({@code settings.retired-modules} of a manifest: {@code [{id, use}]}, read by {@link #declared}).
     */
    public static final Map<String, String> RETIRED = Map.of(
            "economy", "the modules external_data (packs world-economy, world-development, national-statistics, oecd, central-banks) and news_and_events "
                    + "(packs official-news, gdelt-events, news-and-markets); switch the one you meant",
            "capitalmarkets", "the module external_data (packs funds, us-equities)",
            "capital-markets", "the module external_data (packs funds, us-equities)");

    /** The retired module ids a module's manifest declares ({@code settings.retired-modules}: each {@code {id, use}}), in its order. */
    public static Map<String, String> declared(com.fasterxml.jackson.databind.JsonNode manifest) {
        Map<String, String> out = new java.util.LinkedHashMap<>();
        for (com.fasterxml.jackson.databind.JsonNode r : manifest.path("settings").path("retired-modules")) {
            String id = r.path("id").asText("").strip();
            if (!id.isEmpty()) {
                out.put(id, r.path("use").asText("").strip());
            }
        }
        return out;
    }

    /**
     * The refusal lines for the retired module ids a site still names.
     *
     * @param modulesDir the site's module switch files ({@code config/modules}), or null
     * @param whereSet   where a setting key is set by a site (RetiredNames.Check#whereSet), null when it is not
     */
    public static List<String> lines(Path modulesDir, Function<String, String> whereSet) {
        return lines(modulesDir, whereSet, Map.of());
    }

    /**
     * The refusal lines for the retired module ids a site still names: the stock ones and those the installed modules declare ({@code more}).
     */
    public static List<String> lines(Path modulesDir, Function<String, String> whereSet, Map<String, String> more) {
        List<String> out = new ArrayList<>();
        Map<String, String> all = new java.util.TreeMap<>(RETIRED);
        more.forEach(all::putIfAbsent);
        // the hyphen ids of before i9f: one more source of retired ids (the one map, com.ash.drishtiplatform.framework.common.support.ModuleIdMap); a site's setting under
        // an old id would otherwise be ignored without a word (gate G-BC M3)
        com.ash.drishtiplatform.framework.common.support.ModuleIdMap.all().forEach((old, now) -> all.putIfAbsent(old, "the module " + now + " (the id lost its hyphen; the key is now "
                + "drishti.modules." + now + ".<setting>)"));
        all.forEach((id, use) -> {
            if (modulesDir != null) {
                for (String ext : List.of("yaml", "yml")) {
                    Path f = modulesDir.resolve(id + "." + ext);
                    if (Files.isRegularFile(f)) {
                        out.add(RetiredNames.line("the module switch file " + f.toAbsolutePath().normalize(), null,
                                use + "; delete the file and switch the new module in config/modules/<id>.yaml"));
                    }
                }
            }
            for (String setting : List.of("enabled", "activation")) {
                String key = "drishti.modules." + id + "." + setting;
                String where = whereSet.apply(key);
                if (where != null) {
                    out.add(RetiredNames.line(key, where, "drishti.modules.<id>." + setting + " of " + use));
                }
            }
        });
        return List.copyOf(out);
    }
}
