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
package com.ash.drishtiplatform.framework.server.model.mq;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.items.ItemStore;
import com.ash.drishtiplatform.framework.server.model.layer.ImplicitModels;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * One reference for the implicit model of a table: {@code table:<name>} (the written form, as Rachana's {@code model:} says it) and {@code dataset:<name>} (read for
 * stored reports and query clients) name the same model; an unknown name and a table that is not {@code rachana: 3} are refused in words.
 */
@Tag("kernel")
class ImplicitModelRefTest {

    static ItemStore.Item item(String id, String title, String body) {
        Instant now = Instant.EPOCH;
        return new ItemStore.Item(id, "w", "table", title, "", "o", List.of(), body, "published", 1, "", "", List.of(), List.of(), List.of(), "", now, now, now, "o", now, "o");
    }

    final Principal rita = new Principal("rita", List.of("risk-manager"));

    ModelCatalog catalog(ItemStore.Item... published) {
        ModelItems bi = mock(ModelItems.class);
        when(bi.publishedOfKind(any())).thenReturn(List.of());
        when(bi.publishedOfKind("table")).thenReturn(List.of(published));
        for (ItemStore.Item i : published) {
            when(bi.publishedBody(i)).thenReturn(i.body());
            when(bi.bodyFor(any(), org.mockito.ArgumentMatchers.eq(i))).thenReturn(i.body());
            when(bi.readableItem(any(), org.mockito.ArgumentMatchers.eq(i.id()))).thenReturn(i);
            when(bi.datasetNamed(i.title())).thenReturn(Optional.of(i));
        }
        return new ModelCatalog(bi, mock(ModelRuntime.class), mock(ReportModels.class), mock(com.ash.drishtiplatform.framework.server.model.layer.PackDatasets.class));
    }

    @Test
    void bothSpellingsReadOneName() {
        assertThat(ImplicitModels.nameOf("table:bi.trades")).contains("bi.trades");
        assertThat(ImplicitModels.nameOf("dataset:bi.trades")).contains("bi.trades");
        assertThat(ImplicitModels.nameOf("table: ")).isEmpty();
        assertThat(ImplicitModels.nameOf("trading-risk@1")).isEmpty();
        assertThat(ImplicitModels.nameOf(null)).isEmpty();
        assertThat(ImplicitModels.isImplicitRef("table:")).isTrue();
        assertThat(ImplicitModels.isImplicitRef("model:x")).isFalse();
    }

    @Test
    void aTableIsFoundThroughEitherSpellingAsTheSameImplicitModel() {
        ModelCatalog c = catalog(item("file:table:bi.trades", "bi.trades", MqEngineTest.TRADES));
        ModelCatalog.Found a = c.find(rita, "table:bi.trades");
        ModelCatalog.Found b = c.find(rita, "dataset:bi.trades");
        assertThat(a.view().id()).isEqualTo(b.view().id()).startsWith("implicit:");
        assertThat(a.view().hash()).isEqualTo(b.view().hash());
        assertThat(c.publishProblems("table:bi.trades")).isEmpty();
        assertThat(c.publishProblems("dataset:bi.trades")).isEmpty();
    }

    @Test
    void anUnknownNameIsRefusedInWordsWithEitherSpelling() {
        ModelCatalog c = catalog();
        for (String ref : List.of("table:nope", "dataset:nope")) {
            assertThatThrownBy(() -> c.find(rita, ref)).isInstanceOf(MqException.class).hasMessageContaining("no dataset 'nope'");
            assertThat(c.publishProblems(ref)).singleElement().asString().contains("no published dataset 'nope'");
        }
        assertThatThrownBy(() -> c.find(rita, "table:")).isInstanceOf(MqException.class).hasMessageContaining("names no table");
    }

    @Test
    void aTableThatIsNotRachana3IsRefusedInWords() {
        ItemStore.Item old = item("file:dataset:legacy", "legacy", "rachana: 1\ndataset: legacy\ntitle: Legacy\n");
        ModelCatalog c = catalog(old);
        for (String ref : List.of("table:legacy", "dataset:legacy")) {
            assertThatThrownBy(() -> c.find(rita, ref)).isInstanceOf(MqException.class).hasMessageContaining("rachana: 1 dataset, no longer read as a model");
        }
    }
}
