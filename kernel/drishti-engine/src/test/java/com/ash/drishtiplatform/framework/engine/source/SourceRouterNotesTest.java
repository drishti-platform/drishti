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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.PluginManifest;
import com.ash.drishtiplatform.api.Provenance;
import com.ash.drishtiplatform.api.SourceCapabilities;
import com.ash.drishtiplatform.api.SourceContext;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.common.JsonCodec;
import com.ash.drishtiplatform.framework.common.support.NotHeldNote;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** A not-held answer carries the line of a connector that can say why it does not hold the id (the live lookup: off, offline, unknown, failed). */
@Tag("kernel")
class SourceRouterNotesTest {

    static class Held implements SourcePlugin {
        public PluginManifest manifest() {
            return new PluginManifest("store", "t", java.util.Set.of("quote"), new SourceCapabilities(false, false, false));
        }

        public void start(SourceContext c) {
        }

        public Optional<EntityDocument> fetch(EntityRef ref) {
            return "QUOTE-ACME".equals(ref.id())
                    ? Optional.of(new EntityDocument(ref, DataNode.of(Map.of("from", "store")), new Provenance("store", 1, Instant.now(), false)))
                    : Optional.empty();
        }
    }

    static final class Lookup extends Held implements NotHeldNote {
        @Override
        public PluginManifest manifest() {
            return new PluginManifest("lookup", "t", java.util.Set.of("quote"), new SourceCapabilities(false, false, false));
        }

        @Override
        public Optional<EntityDocument> fetch(EntityRef ref) {
            return Optional.empty();
        }

        @Override
        public Optional<String> whyNotHeld(String kind, String id) {
            return "QUOTE-BOOM".equals(id) ? Optional.of("Live lookup: the quote service knows no BOOM.") : Optional.empty();
        }
    }

    private static SourceRouter router(SourcePlugin... sources) {
        var props = new SourcesProperties(Map.of(), null, Map.of(), Duration.ofSeconds(2), null, Map.of());
        return new SourceRouter(new SourceRegistry(List.of(sources), props, new JsonCodec()), props, Executors.newVirtualThreadPerTaskExecutor());
    }

    @Test
    void theNotFoundCarriesTheConnectorsLineAndAHeldIdIsUntouched() {
        SourceRouter r = router(new Held(), new Lookup());
        assertThat(r.fetch(EntityRef.of("quote", "QUOTE-ACME"), AsOf.LATEST).join().data().get("from").asText()).isEqualTo("store");
        assertThatThrownBy(() -> r.fetch(EntityRef.of("quote", "QUOTE-BOOM"), AsOf.LATEST).join()).cause().isInstanceOf(DrishtiException.class)
                .satisfies(e -> assertThat(((DrishtiException) e).errorCode()).isEqualTo(ErrorCode.ENTITY_NOT_FOUND))
                .hasMessageContaining("Live lookup: the quote service knows no BOOM.");
        assertThatThrownBy(() -> r.fetch(EntityRef.of("quote", "QUOTE-XYZ"), AsOf.LATEST).join()).cause()
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain("Live lookup"));
        assertThat(r.notes(EntityRef.of("quote", "QUOTE-BOOM"))).contains("knows no BOOM");
    }
}
