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

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.common.support.PackFunctions;
import com.ash.drishtiplatform.framework.module.runtime.ModulePack;
import com.ash.drishtiplatform.framework.packs.PackLoader;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The live lookup's shipped files in the news_and_events module: its pack function in the module's python folder, the module package's
 * hash list of that folder, and the pack's read order. They read the real module, so they live here, not in the kernel's tests (which run
 * on fixtures).
 */
@Tag("kernel")
class NewsLookupShippedFilesTest {

    private static Path module() {
        Path repo = Path.of("").toAbsolutePath();
        while (repo != null && !Files.isDirectory(repo.resolve("modules/news_and_events"))) {
            repo = repo.getParent();
        }
        assertThat(repo).as("the repository's modules folder").isNotNull();
        return repo.resolve("modules/news_and_events");
    }

    @Test
    void theShippedNewsPackDeclaresItsLookupFunctionInTheModulesPythonFolder() throws Exception {
        Path pack = module().resolve("packs/news-and-markets");
        @SuppressWarnings("unchecked")
        Map<String, Object> manifest = new ObjectMapper(new YAMLFactory()).readValue(pack.resolve("pack.yaml").toFile(), Map.class);
        PackFunctions f = PackFunctions.of("news-and-markets", pack, manifest);
        assertThat(f.problems()).isEmpty();
        assertThat(f.usable()).extracting(PackFunctions.Function::name).containsExactly("lookup");
    }

    /** The module's python/ (the live lookup's pack function, shared by its pack) is in the package and its hash list. */
    @Test
    void theNewsModulesPythonFolderIsPackedAndHashed() {
        String hashes = ModulePack.digest(module(), null);
        assertThat(hashes).contains("  python/news_lookup/entry.py\n").contains("  python/news_lookup/__init__.py\n").doesNotContain("__pycache__");
    }

    /**
     * The news-and-markets pack's read order of a quote and a headline list, which its connector templates' order sets: the feed's own
     * store, then the live lookup, then the committed snapshot (docs/guides/WORLD_DATA_GUIDE.md, "Live lookup"; the router's first hit wins).
     */
    @Test
    void theNewsPacksOrderIsTheFeedThenTheLookupThenTheSnapshot() {
        PackLoader l = new PackLoader();
        Map<String, Object> p = l.properties(l.load(module().resolve("packs").toAbsolutePath().normalize(), List.of("news-and-markets")));
        for (String kind : List.of("quote", "news")) {
            assertThat(p).as(kind).containsEntry(PackLoader.DEFAULTS + kind, "news-feed-store,news-lookup,news-store");
        }
        assertThat(p).as("the lookup's cache kinds are never in that chain").containsEntry(PackLoader.DEFAULTS + "lookup-quote", "news-lookup-cache");
    }
}
