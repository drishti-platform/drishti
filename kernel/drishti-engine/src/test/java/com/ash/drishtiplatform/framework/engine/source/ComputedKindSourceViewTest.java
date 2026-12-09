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
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.kernel.api.data.KindProvider;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The host's view of a module's provider: every call of the source goes through it; the raw object stays reachable; a fresh source keeps the view. */
@Tag("kernel")
class ComputedKindSourceViewTest {

    public static class Provider implements KindProvider {
        static final AtomicInteger FETCHES = new AtomicInteger();

        @Override
        public String name() {
            return "viewtest";
        }

        @Override
        public Set<String> kinds() {
            return Set.of("K");
        }

        @Override
        public Optional<EntityDocument> fetch(EntityRef ref, AsOf asOf) {
            FETCHES.incrementAndGet();
            return Optional.empty();
        }

        @Override
        public boolean documents(String kind, AsOf asOf, Consumer<EntityDocument> sink) {
            return true;
        }
    }

    @Test
    void everyCallGoesThroughTheViewAndAFreshSourceKeepsIt() throws Exception {
        AtomicInteger viewed = new AtomicInteger();
        AtomicInteger viewCalls = new AtomicInteger();
        UnaryOperator<KindProvider> view = p -> {
            viewed.incrementAndGet();
            return new KindProvider() {
                @Override
                public String name() {
                    return p.name();
                }

                @Override
                public Set<String> kinds() {
                    return p.kinds();
                }

                @Override
                public Optional<EntityDocument> fetch(EntityRef ref, AsOf asOf) {
                    viewCalls.incrementAndGet();
                    return p.fetch(ref, asOf);
                }

                @Override
                public boolean documents(String kind, AsOf asOf, Consumer<EntityDocument> sink) {
                    return p.documents(kind, asOf, sink);
                }
            };
        };
        Provider raw = new Provider();
        ComputedKindSource source = new ComputedKindSource(raw, view);
        assertThat(source.provider()).isSameAs(raw);
        assertThat(viewed.get()).isEqualTo(1);
        source.fetch(new EntityRef("K", "1"));
        assertThat(viewCalls.get()).isEqualTo(1);
        assertThat(source.manifest().name()).isEqualTo("viewtest");

        ComputedKindSource fresh = (ComputedKindSource) ComputedKindSource.fresh(source);
        assertThat(fresh.provider()).isNotSameAs(raw).isInstanceOf(Provider.class);
        assertThat(viewed.get()).isEqualTo(2);
        fresh.fetch(new EntityRef("K", "2"));
        assertThat(viewCalls.get()).isEqualTo(2);
    }

    @Test
    void withoutAViewTheProviderIsCalledAsItIs() {
        int before = Provider.FETCHES.get();
        new ComputedKindSource(new Provider()).fetch(new EntityRef("K", "1"));
        assertThat(Provider.FETCHES.get()).isEqualTo(before + 1);
    }
}
