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

import com.ash.drishtiplatform.rachana.model.Sutra;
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
}
