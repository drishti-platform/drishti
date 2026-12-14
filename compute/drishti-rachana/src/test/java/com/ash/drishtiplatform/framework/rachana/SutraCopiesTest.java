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
package com.ash.drishtiplatform.framework.rachana;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.rachana.model.Column;
import com.ash.drishtiplatform.rachana.model.Panel;
import com.ash.drishtiplatform.rachana.model.PanelKind;
import com.ash.drishtiplatform.rachana.model.Sutra;
import com.ash.drishtiplatform.rachana.model.Wiring;
import java.lang.reflect.RecordComponent;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** A host's copy of a Sutra it changed in part keeps everything the compile kept: the level, page arguments, page and overlays of a level 1.4 Sutra. */
@Tag("kernel")
class SutraCopiesTest {

    private static final String TEXT = """
            rachana: 1.4
            sutra: copy-me
            version: 1
            match: { kind: trade, priority: 1 }
            args:
              page: { type: integer, default: 1, min: 1 }
            page:
              title: "A page"
              section: test.page
            title: { id: "'Copy'" }
            panels:
              - { id: shown, kind: metric, value: "args.page" }
            """;

    private static Sutra copy(Sutra s, java.util.Map<String, Object> extensions) {
        return new Sutra(s.name(), s.version(), s.domain(), s.match(), s.title(), s.strip(), s.panels(), s.keys(), s.location(), s.description(),
                s.controls(), s.layout(), s.phone(), extensions);
    }

    @Test
    void theCompiledKeysTravelThroughACopy() {
        Sutra s = DrishtiRachana.parser().parse(TEXT, "copy-me.sutra.yaml", "test");
        assertThat(s.level()).isEqualTo("1.4");
        Sutra kept = copy(s, SutraCopies.extensions(s));
        assertThat(kept.level()).isEqualTo("1.4");
        assertThat(kept.args()).hasSize(1);
        assertThat(kept.page()).isNotNull();
    }

    @Test
    void theSubmitButtonsTravelThroughACopy() {
        Sutra s = DrishtiRachana.parser().parse("""
                rachana: 1.4
                sutra: copy-submit
                version: 1
                match: { kind: trade, priority: 1 }
                title: { id: "'Copy'" }
                controls:
                  - { id: region, kind: dropdown, label: Region, options: "$.regions", default: first }
                submit:
                  - { label: Apply, controls: [region] }
                panels:
                  - { id: shown, kind: metric, value: "1" }
                """, "copy-submit.sutra.yaml", "test");
        assertThat(s.submit()).hasSize(1);
        assertThat(copy(s, SutraCopies.extensions(s)).submit()).hasSize(1);
    }

    /** Every component of {@code a} and {@code b} equal, except the named ones (which the copy replaced). */
    private static void sameExcept(Record a, Record b, String... except) throws Exception {
        List<String> skip = List.of(except);
        for (RecordComponent c : a.getClass().getRecordComponents()) {
            if (!skip.contains(c.getName())) {
                assertThat(c.getAccessor().invoke(b)).as(a.getClass().getSimpleName() + "." + c.getName()).isEqualTo(c.getAccessor().invoke(a));
            }
        }
    }

    @Test
    void aRelabelledColumnKeepsEveryMemberButTheLabel() throws Exception {
        Column c = FilledRecords.of(Column.class);
        Column copy = SutraCopies.relabelled(c, "New");
        assertThat(copy.label()).isEqualTo("New");
        sameExcept(c, copy, "label");
    }

    @Test
    void aColumnWithoutItsTotalKeepsEveryOtherMember() throws Exception {
        Column c = FilledRecords.of(Column.class);
        assertThat(c.total()).isTrue();
        Column copy = SutraCopies.withoutTotal(c);
        assertThat(copy.total()).isFalse();
        sameExcept(c, copy, "total");
    }

    @Test
    void aPanelWithOtherColumnsBodyAndPartsKeepsEveryOtherMemberTheSourceLineIncluded() throws Exception {
        Panel p = FilledRecords.of(Panel.class);
        assertThat(p.srcLine()).isNotZero();
        Panel copy = SutraCopies.withColumns(p, List.of(), null, List.of());
        assertThat(copy.columns()).isEmpty();
        sameExcept(p, copy, "columns", "body", "parts");
        Panel same = SutraCopies.withColumns(p, List.of());
        sameExcept(p, same, "columns");
    }

    @Test
    void aPanelWithOtherOptionsKeepsEveryOtherMember() throws Exception {
        Panel p = FilledRecords.of(Panel.class);
        Panel copy = SutraCopies.withOptions(p, Map.of("span", 6));
        assertThat(copy.options()).containsEntry("span", 6);
        sameExcept(p, copy, "options");
    }

    @Test
    void aPanelUnderAnotherKeyKeepsEveryOtherMember() throws Exception {
        Panel p = FilledRecords.of(Panel.class);
        Panel copy = SutraCopies.withKey(p, "other");
        assertThat(copy.key()).isEqualTo("other");
        sameExcept(p, copy, "key");
    }

    @Test
    void aPanelShownAsKeyValueKeepsItsIdentityPlaceAndSourceLine() throws Exception {
        Panel p = FilledRecords.of(Panel.class);
        Panel copy = SutraCopies.asKeyValue(p, List.of(), Map.of("span", 6));
        assertThat(copy.kind()).isEqualTo(PanelKind.KV);
        assertThat(copy.wiring()).isEqualTo(Wiring.NONE);
        sameExcept(p, copy, "kind", "infer", "columns", "body", "options", "parts", "wiring");
    }
}
