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

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** H2 on the lake-backed public packs (gleif, us-equities, funds, world-economy): {@link H2PanelEquivalence}. */
@Tag("kernel")
@org.springframework.test.context.TestPropertySource(properties = {"lake.lakes.dir=${lake.module.root}/../../config/lakes",
        "lake.worldlake.root=${drishti.g14.dir}/h2-lake-data/delta/worldlake", "lake.newslake.root=${drishti.g14.dir}/h2-lake-data/delta/newslake"})
class H2LakePanelEquivalenceTest extends PublicPacksOnLakes {

    private static final Path SITE;

    static {
        try {
            SITE = H2PanelEquivalence.site("lake");
            // the public-sector packs read their own lakes (worldlake, newslake: the shipped config/lakes files, @TestPropertySource): each
            // lake's root is the one test lake the packs' tables were built into (PublicPackLakes), as the demo lake's is (DRISHTI_DELTA_ROOT)
            Path lake = PublicPackLakes.lake("world-economy", "news-and-markets", "us-equities", "gleif", "funds", "central-banks",
                    "national-statistics", "oecd", "world-development", "official-news", "gdelt-events");
            Path delta = java.nio.file.Files.createDirectories(Path.of(System.getProperty("drishti.g14.dir"), "h2-lake-data", "delta"));
            for (String named : new String[] {"worldlake", "newslake"}) {
                java.nio.file.Files.deleteIfExists(delta.resolve(named));
                java.nio.file.Files.createSymbolicLink(delta.resolve(named), lake);
            }
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void rachana(DynamicPropertyRegistry r) {
        r.add("drishti.rachana.dirs", SITE::toString);
    }

    @org.springframework.beans.factory.annotation.Autowired com.ash.drishtiplatform.framework.rachana.SutraRegistry registry;

    @Test
    void theConvertedScreensDrawWhatTheInlinePanelsDrew() throws Exception {
        new H2PanelEquivalence() {
            { this.mvc = H2LakePanelEquivalenceTest.this.mvc; this.tokens = H2LakePanelEquivalenceTest.this.tokens; this.sutras = registry; }
            @Override List<String> packs() { return List.of("gleif", "us-equities", "funds", "world-economy", "central-banks", "national-statistics", "oecd", "world-development", "official-news", "gdelt-events"); }
            @Override Path siteDir() { return SITE; }
        }.proveSame();
    }
}
