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

import com.ash.drishtiplatform.api.kernel.data.TableScope;
import com.ash.drishtiplatform.framework.server.analytics.items.Tables;
import com.ash.drishtiplatform.framework.server.model.dataset.Dataset;
import com.ash.drishtiplatform.framework.server.model.dataset.Masks;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A model query over a personal table is its reader's alone (TableScope): the dataset's scope, and the security signature that keys the L1 result
 * cache and shared runs, carry the reader, so two readers with the same roles, rules and masks never share an answer over a personal table. A model
 * over shared tables keeps the signature it had (readers of the same security still share).
 */
@Tag("kernel")
class DatasetScopeTest {

    static final String TABLE = """
            rachana: 3
            table: sample.counterparties
            version: 1.0.0
            from: { kind: counterparty }
            columns:
              NAME:   { path: "$.NAME", type: string }
              SECTOR: { path: "$.SECTOR", type: string }
            """;

    static Dataset shared() {
        return Tables.dataset(TABLE).dataset();
    }

    /** The same dataset with its table read from a personal table. */
    static Dataset personal() {
        Dataset d = shared();
        Map<String, Dataset.Table> tables = new LinkedHashMap<>();
        d.tables().forEach((k, t) -> tables.put(k, new Dataset.Table(t.name(), t.connector(), "personal:sales", t.each(), t.mode(), t.onLoad(), t.schedule(),
                t.description(), t.columns(), t.live(), t.of(), t.shape())));
        return new Dataset(d.name(), d.version(), d.title(), d.description(), d.sample(), d.engine(), tables, d.relationships(), d.measures(), d.hierarchies(),
                d.security(), d.rollups(), d.refresh(), d.compose(), d.derived(), d.tests(), d.model());
    }

    static SecuritySignature.Reader reader(String user) {
        return new SecuritySignature.Reader(user, true, Set.of("analyst"), Map.of(), Masks.NONE, Set.of(), Set.of());
    }

    @Test
    void aDatasetOverAPersonalTableHasItsReadersScope() {
        assertThat(DatasetScope.readsPersonal(shared())).isFalse();
        assertThat(DatasetScope.readsPersonal(personal())).isTrue();
        assertThat(DatasetScope.of(shared(), "alice")).isEqualTo(TableScope.SHARED);
        assertThat(DatasetScope.of(personal(), "alice")).isEqualTo(TableScope.personal("alice"));
        assertThatThrownBy(() -> DatasetScope.of(personal(), "")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void twoReadersOfOneSecurityNeverShareASignatureOverAPersonalTable() {
        Dataset p = personal();
        assertThat(SecuritySignature.of(p, reader("alice"))).isNotEqualTo(SecuritySignature.of(p, reader("bob")));
        assertThat(SecuritySignature.rowPart(p, reader("alice"), false)).isNotEqualTo(SecuritySignature.rowPart(p, reader("bob"), false))
                .contains("scope=" + TableScope.personal("alice").key());
        assertThat(SecuritySignature.of(p, reader(""))).isNotEqualTo(SecuritySignature.of(p, reader("alice")));
    }

    @Test
    void aSharedModelsSignatureIsUnchanged() {
        Dataset s = shared();
        assertThat(SecuritySignature.of(s, reader("alice"))).isEqualTo(SecuritySignature.of(s, reader("bob")));
        assertThat(SecuritySignature.rowPart(s, reader("alice"), false)).doesNotContain("scope=");
    }

    @Test
    void aComposedDatasetThatNamesAPersonalTableIsPersonal() {
        Dataset d = shared();
        assertThat(List.of(d.name())).noneMatch(TableScope::isPersonal);
        Dataset named = new Dataset("personal:mine", d.version(), d.title(), d.description(), d.sample(), d.engine(), d.tables(), d.relationships(), d.measures(),
                d.hierarchies(), d.security(), d.rollups(), d.refresh(), d.compose(), d.derived(), d.tests(), d.model());
        assertThat(DatasetScope.readsPersonal(named)).isTrue();
    }
}
