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
package com.ash.drishtiplatform.framework.engine.source;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.PluginManifest;
import com.ash.drishtiplatform.api.Provenance;
import com.ash.drishtiplatform.api.SourceCapabilities;
import com.ash.drishtiplatform.api.SourceContext;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.framework.common.JsonCodec;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

/**
 * The news-and-markets read order with the feed's store ON (docs/guides/WORLD_DATA_GUIDE.md, "Live lookup"): the packs' template order
 * (news-feed-store, news-lookup, news-store: PackLoaderTest) is the router's default order of a quote and a headline list, and the first
 * source that holds the id answers. The feed's row beats the lookup's; the lookup's beats the snapshot's; each answers when those before it
 * do not hold the id. The connectors are registered in the reverse order, so the order is the defaults', not the registry's.
 */
@Tag("kernel")
class SourceRouterNewsOrderTest {

    /** A connector of quote and news that holds the ids it is given and says its own name in the answer. */
    static final class Holds implements SourcePlugin {
        private final String name;
        private final Set<String> ids;

        Holds(String name, String... ids) {
            this.name = name;
            this.ids = Set.of(ids);
        }

        @Override
        public PluginManifest manifest() {
            return new PluginManifest(name, "t", Set.of("quote", "news"), new SourceCapabilities(false, false, false));
        }

        @Override
        public void start(SourceContext c) {
        }

        @Override
        public Optional<EntityDocument> fetch(EntityRef ref) {
            return ids.contains(ref.id())
                    ? Optional.of(new EntityDocument(ref, DataNode.of(Map.of("from", name)), new Provenance(name, 1, Instant.now(), false)))
                    : Optional.empty();
        }
    }

    private static SourceRouter router(SourcePlugin... sources) {
        var props = new SourcesProperties(Map.of(), null, Map.of(), Duration.ofSeconds(2), null, Map.of());
        SourceRouter r = new SourceRouter(new SourceRegistry(List.of(sources), props, new JsonCodec()), props, Executors.newVirtualThreadPerTaskExecutor());
        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().addFirst(new MapPropertySource("packs", Map.of(                  // what PackLoader writes for the pack
                "drishti.sources.defaults.quote", "news-feed-store,news-lookup,news-store",
                "drishti.sources.defaults.news", "news-feed-store,news-lookup,news-store")));
        r.prepare(env).run();
        return r;
    }

    private static String from(SourceRouter r, String kind, String id) {
        return r.fetch(EntityRef.of(kind, id), AsOf.LATEST).join().data().get("from").asText();
    }

    @Test
    void theFeedBeatsTheLookupWhichBeatsTheSnapshot() {
        SourceRouter r = router(new Holds("news-store", "QUOTE-AAPL", "QUOTE-MSFT", "QUOTE-IBM", "NEWS-Fed"),
                new Holds("news-lookup", "QUOTE-AAPL", "QUOTE-MSFT", "NEWS-Fed"),
                new Holds("news-feed-store", "QUOTE-AAPL", "NEWS-Fed"));
        assertThat(r.candidates("quote")).extracting(p -> p.manifest().name()).startsWith("news-feed-store", "news-lookup", "news-store");
        assertThat(from(r, "quote", "QUOTE-AAPL")).as("in all three").isEqualTo("news-feed-store");
        assertThat(from(r, "news", "NEWS-Fed")).as("a headline list in all three").isEqualTo("news-feed-store");
        assertThat(from(r, "quote", "QUOTE-MSFT")).as("looked up and in the snapshot").isEqualTo("news-lookup");
        assertThat(from(r, "quote", "QUOTE-IBM")).as("in the snapshot only").isEqualTo("news-store");
    }
}
