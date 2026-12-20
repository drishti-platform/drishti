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
package com.ash.drishtiplatform.framework.enginehost;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.engine.host.EngineFile;
import com.ash.drishtiplatform.api.engine.text.StrictYaml;
import com.ash.drishtiplatform.framework.common.resolution.ModuleResources;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.env.StandardEnvironment;

/**
 * An engine file a site changes (the module's default, the site's file over it, key over key) says the same to the host as the module's own
 * file: every value the site does not name keeps its type, a placeholder's too, and a value its author quoted stays a text.
 */
@Tag("kernel")
class EngineFileLayersTest {

    private static final String SHIPPED = """
            # an engine of any module
            drishti:
              engines:
                sample:
                  enabled: ${SAMPLE_ON:true}   # a switch
                  inputs:
                    rows: { kinds: [ sample-row ], as-of: on-or-before }
                    other: { kinds: [ "${sample.other-kind:sample-other}" ] }
                  options:
                    whole: ${SAMPLE_WHOLE:7}
                    decimal: ${SAMPLE_DECIMAL:0.94}
                    yes-or-no: ${SAMPLE_FLAG:false}
                    list: ${SAMPLE_LIST:[a, b]}
                    text: ${SAMPLE_TEXT:${SAMPLE_TEXT_OLD:mapped}}
                    quoted-whole: "${SAMPLE_WHOLE:7}"
                    quoted-flag: 'true'
                    version: "1.10"
                    plain-decimal: 1.10
                    words: yes
                    nothing:
                    code: "a: b # c"
                    cut: |
                      first line
                        second: ${SAMPLE_WHOLE:7}
                    rules:
                      - { name: one, levels: "A > B", parts: [ 1, 0.50, "2" ] }
                      - name: two
                        share: ${SAMPLE_DECIMAL:0.94}
                        parts:
                          - ${SAMPLE_WHOLE:7}
                          - [ x, y ]
                    empty: {}
                    none: []
                  triggers:
                    - { "on": request }
                  limits:
                    memory-share: 0.10
                    disk-gb: ${SAMPLE_KEPT_GB:0}
                    disk-dates: 60
                  access:
                    visibility: row-rules
            """;

    @TempDir
    Path dir;

    @Test
    void everyValueTheSiteDoesNotNameKeepsItsType() throws Exception {
        Map<String, Object> alone = read(List.of(SHIPPED));
        Map<String, Object> options = at(alone, "drishti", "engines", "sample", "options");
        assertThat(options).containsEntry("whole", 7L).containsEntry("decimal", 0.94).containsEntry("yes-or-no", false).containsEntry("list", List.of("a", "b"))
                .containsEntry("text", "mapped").containsEntry("quoted-whole", "7").containsEntry("quoted-flag", "true").containsEntry("version", "1.10");
        Map<String, Object> over = read(List.of(SHIPPED, "drishti:\n  engines:\n    sample:\n      limits:\n        disk-dates: 30\n"));
        assertThat(at(over, "drishti", "engines", "sample", "limits")).containsEntry("disk-dates", 30L).containsEntry("disk-gb", 0L).containsEntry("memory-share", 0.1);
        at(over, "drishti", "engines", "sample", "limits").put("disk-dates", 60L);
        assertThat(over).isEqualTo(alone);
    }

    @Test
    void theHostReadsTheMergedFileAsItReadsTheModulesOwn() throws Exception {
        EngineFile alone = EngineFile.read("sample", text(List.of(SHIPPED)));
        EngineFile over = EngineFile.read("sample", text(List.of(SHIPPED, "drishti:\n  engines:\n    sample:\n      limits: { disk-dates: 60 }\n")));
        assertThat(over).isEqualTo(alone);
        assertThat(over.limits().diskGb()).isZero();
        EngineFile named = EngineFile.read("sample", text(List.of(SHIPPED, "drishti:\n  engines:\n    sample:\n      limits:\n        disk-gb: ${SITE_GB:12}\n")));
        assertThat(named.limits().diskGb()).as("a site's own placeholder").isEqualTo(12);
    }

    @Test
    void aSitesWholeOlderCopyOverTheNewFileGivesThatCopysValues() throws Exception {
        String copy = SHIPPED.replace("disk-dates: 60", "disk-dates: 45").replace("          empty: {}\n", "");
        Map<String, Object> over = read(List.of(SHIPPED, copy));
        Map<String, Object> alone = read(List.of(copy));
        at(alone, "drishti", "engines", "sample", "options").put("empty", new LinkedHashMap<>());
        assertThat(over).isEqualTo(alone);
    }

    @Test
    void theSitesTypeIsItsOwnAndAQuotedNumberStaysAText() throws Exception {
        Map<String, Object> over = read(List.of(SHIPPED, """
                drishti:
                  engines:
                    sample:
                      options: { whole: "9", quoted-whole: 9, list: [ c ], rules: }
                """));
        assertThat(at(over, "drishti", "engines", "sample", "options")).containsEntry("whole", "9").containsEntry("quoted-whole", 9L)
                .containsEntry("list", List.of("c")).containsEntry("rules", null).containsEntry("decimal", 0.94);
    }

    @Test
    void anAnchorASiteUsesIsWrittenOutAsBefore() throws Exception {
        Map<String, Object> over = read(List.of(SHIPPED, """
                drishti:
                  engines:
                    sample:
                      options:
                        whole: &n 3
                        shared: &m { a: 1, b: "2" }
                        again: *m
                        decimal: *n
                """));
        assertThat(at(over, "drishti", "engines", "sample", "options")).containsEntry("again", Map.of("a", 1L, "b", "2")).containsEntry("decimal", 3L);
    }

    @Test
    void aQuotedPlaceholderInBracesStaysATextWhenTheSiteChangesItsNeighbour() throws Exception {
        String shipped = """
                asks:
                  one: { prepare: true, params: { confidence: "${SAMPLE_CONFIDENCE:0.95}", scope: ALL, window: 250, share: 0.50 } }
                """;
        List<String> braces = List.of(shipped, "asks: { one: { params: { scope: PART } } }\n");
        List<String> lines = List.of(shipped, "asks:\n  one:\n    params:\n      scope: PART\n      window: ${SITE_WINDOW:120}\n");
        assertThat(at(read(braces), "asks", "one", "params")).isEqualTo(Map.of("confidence", "0.95", "scope", "PART", "window", 250L, "share", 0.5));
        assertThat(at(read(lines), "asks", "one", "params")).isEqualTo(Map.of("confidence", "0.95", "scope", "PART", "window", 120L, "share", 0.5));
        assertThat(at(read(lines), "asks", "one")).containsEntry("prepare", true);
    }

    @Test
    void anEmptySiteFileChangesNothing() throws Exception {
        assertThat(read(List.of(SHIPPED, "# nothing set here\n"))).isEqualTo(read(List.of(SHIPPED)));
    }

    private Map<String, Object> read(List<String> layers) throws IOException {
        return StrictYaml.readMap(text(layers));
    }

    /** The text the host reads: the layers merged, then the placeholders filled, as the server does it. */
    private String text(List<String> layers) throws IOException {
        List<Path> files = new ArrayList<>();
        for (String l : layers) {
            files.add(Files.writeString(Files.createTempFile(dir, "layer", ".yaml"), l));
        }
        return new StandardEnvironment().resolvePlaceholders(ModuleResources.merged(files));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> at(Map<String, Object> m, String... keys) {
        Map<String, Object> at = m;
        for (String k : keys) {
            at = (Map<String, Object>) at.get(k);
        }
        return at;
    }
}
