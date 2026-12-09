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
package com.ash.drishtiplatform.framework.server.bi.gov;

import com.ash.drishtiplatform.framework.server.bi.Tables;
import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.server.governance.LineDiff;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("kernel")
class LineDiffTest {

    @Test
    void identicalTextsHaveNoChanges() {
        LineDiff.Result r = LineDiff.diff("a: 1\nb: 2\n", "a: 1\nb: 2\n");
        assertThat(r.identical()).isTrue();
        assertThat(r.rows()).hasSize(2).allMatch(x -> x.op().equals("same"));
    }

    @Test
    void aChangedLineIsPairedAndAddedAndRemovedLinesStandAlone() {
        LineDiff.Result r = LineDiff.diff("a: 1\nb: 2\nc: 3\n", "a: 1\nb: 9\nc: 3\nd: 4\n");
        assertThat(r.changed()).isEqualTo(1);
        assertThat(r.added()).isEqualTo(1);
        assertThat(r.removed()).isZero();
        assertThat(r.rows().get(1).left()).isEqualTo("b: 2");
        assertThat(r.rows().get(1).right()).isEqualTo("b: 9");
        assertThat(r.rows().get(3).op()).isEqualTo("added");
        assertThat(r.rows().get(3).rightNo()).isEqualTo(4);
        LineDiff.Result gone = LineDiff.diff("a\nb\nc\n", "a\nc\n");
        assertThat(gone.removed()).isEqualTo(1);
        assertThat(gone.rows().get(1).left()).isEqualTo("b");
    }

    @Test
    void anEmptySideIsAllAdded() {
        LineDiff.Result r = LineDiff.diff("", "x\ny\n");
        assertThat(r.added()).isEqualTo(2);
        assertThat(LineDiff.diff(null, "").identical()).isTrue();
    }

    @Test
    void aFieldRemovedFromADatasetIsFoundByName() {
        String model = """
                rachana: 3
                model: d
                version: 1.0.0
                tables:
                  t: { table: bi.d_t, role: fact }
                measures:
                  "N": { expr: count(t) }
                """;
        String before = """
                rachana: 3
                table: bi.d_t
                version: 1.0.0
                from: { kind: trade }
                columns:
                  a: { path: "$.a", type: string }
                  b: { path: "$.b", type: string }
                materialize: on-load
                """;
        String after = before.replace("b: { path: \"$.b\"", "c: { path: \"$.c\"");
        Surface.Change c = Surface.change(Surface.Offer.of(Tables.dataset(model, before).dataset()), Surface.Offer.of(Tables.dataset(model, after).dataset()));
        assertThat(c.breaking()).isTrue();
        assertThat(c.removedFields()).containsExactly("t.b");
        assertThat(c.addedFields()).containsExactly("t.c");
        assertThat(c.removedMeasures()).isEmpty();
        assertThat(Surface.change(Surface.Offer.of(Tables.dataset(model, after).dataset()), Surface.Offer.of(Tables.dataset(model, before).dataset())).removedFields()).containsExactly("t.c");
    }
}
