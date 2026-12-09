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
package com.ash.drishtiplatform.framework.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/**
 * Every shipped {@code *.sutra.yaml} (packs, modules, kernel, the examples and the guides' example Sutras) carries a {@code doc} block that
 * is valid against Rachana's doc schema (spec/1, the doc definitions of {@code sutra.schema.json}; the loose doc of a Sutra): an object
 * with a one-line {@code summary} and a {@code description}, whose keys are the doc block's properties, and whose lists are lists of
 * sentences. The GenUI catalogue and the AI agents read the doc; nothing else describes a Sutra. Test fixtures ({@code src/test},
 * {@code testing/}, {@code tools/testdata}) are not shipped Sutras. The baseline ({@code guards/sutra-doc.baseline}) only shrinks.
 */
@Tag("kernel")
class SutraDocBlockGuardTest {

    /** The doc block's properties (doc.schema.json {@code $defs.doc}; {@code aggregates} and {@code panel-id} are the kit's later keys). */
    static final Set<String> KEYS = Set.of("avoid-when", "category", "data", "description", "emits", "example", "examples", "expects", "intents",
            "keywords", "params", "see-also", "since", "summary", "tags", "use-when", "uses", "aggregates", "panel-id");

    static boolean shipped(String rel) {
        // a Sutra under a test folder is a test fixture, not a shipped Sutra: /src/test/ (Maven modules), /tests/ (the console's pytest shadow Sutras), testing/ and tools/testdata/
        return !rel.contains("/src/test/") && !rel.contains("/tests/") && !rel.startsWith("testing/") && !rel.startsWith("tools/testdata/");
    }

    /** What is wrong with a Sutra's doc block, or null when it is valid. */
    static String problem(String yaml) {
        Object root;
        try {
            root = new Yaml().load(yaml);
        } catch (RuntimeException e) {
            return "not YAML";
        }
        if (!(root instanceof Map<?, ?> m) || !(m.get("doc") instanceof Map<?, ?> doc)) {
            return "no doc block";
        }
        for (Object k : doc.keySet()) {
            if (!KEYS.contains(String.valueOf(k))) {
                return "unknown doc key " + k;
            }
        }
        if (!(doc.get("summary") instanceof String s) || s.isBlank() || s.contains("\n")) {
            return "doc.summary must be one non-blank line";
        }
        if (!(doc.get("description") instanceof String d) || d.isBlank()) {
            return "doc.description missing";
        }
        for (String list : List.of("use-when", "avoid-when")) {
            Object v = doc.get(list);
            if (v != null && !(v instanceof String) && !(v instanceof List<?> l && l.stream().allMatch(x -> x instanceof String t && !t.isBlank()))) {
                return "doc." + list + " must be sentences";
            }
        }
        return null;
    }

    @Test
    void everyShippedSutraHasAValidDocBlock() {
        List<String> found = new ArrayList<>();
        for (GuardSources.Source s : GuardSources.text(".sutra.yaml", SutraDocBlockGuardTest::shipped)) {
            String p = problem(s.code());
            if (p != null) {
                found.add(s.rel() + " : " + p);
            }
        }
        GuardBaseline.check("sutra-doc", "every shipped Sutra carries a valid doc block (summary + description; Rachana doc schema)", found);
    }

    @Test
    void theCheckNamesWhatIsWrong() {
        assertThat(problem("sutra: a\n")).isEqualTo("no doc block");
        assertThat(problem("doc:\n  summary: x\n")).isEqualTo("doc.description missing");
        assertThat(problem("doc:\n  summary: x\n  description: y\n  bogus: 1\n")).isEqualTo("unknown doc key bogus");
        assertThat(problem("doc:\n  summary: x\n  description: y\n  use-when: [a]\n")).isNull();
    }
}
