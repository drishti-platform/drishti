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
package com.ash.drishtiplatform.framework.server;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The equivalence tool's canonical form, diff, grouping and accepted-difference matching (no server). */
@Tag("kernel")
class ViewEquivalenceDiffTest {

    private final ObjectMapper json = new ObjectMapper();

    private JsonNode run(String views) throws Exception {
        return json.readTree("{\"views\":" + views + "}");
    }

    @Test
    void canonicalSortsKeysAndDropsTheNamedVolatileFields() throws Exception {
        JsonNode c = ViewEquivalenceDiff.canonical(json.readTree("{\"z\":1,\"a\":{\"tookMs\":5,\"y\":[{\"timings\":{},\"b\":2,\"a\":1}]}}"));
        assertThat(c.toString()).isEqualTo("{\"a\":{\"y\":[{\"a\":1,\"b\":2}]},\"z\":1}");
        assertThat(ViewEquivalenceDiff.VOLATILE.values()).allMatch(why -> !why.isBlank());
    }

    @Test
    void diffNamesEachKindOfChangeAndGroupsByNormalisedPath() throws Exception {
        JsonNode a = run("{\"admin|x\":{\"status\":200,\"body\":{\"panels\":[{\"id\":\"p\",\"n\":1},{\"id\":\"q\"}],\"gone\":1}},\"admin|old\":{\"status\":200,\"body\":{}}}");
        JsonNode b = run("{\"admin|x\":{\"status\":200,\"body\":{\"panels\":[{\"id\":\"p\",\"n\":2,\"notices\":[]}],\"historical\":true}},\"admin|new\":{\"status\":404,\"body\":{}}}");
        List<ViewEquivalenceDiff.Change> d = ViewEquivalenceDiff.diff(a, b);
        assertThat(d).extracting(ViewEquivalenceDiff.Change::kind).containsExactlyInAnyOrder("VIEW_ADDED", "VIEW_REMOVED", "VALUE_CHANGED", "FIELD_ADDED",
                "FIELD_ADDED", "FIELD_REMOVED", "ELEMENT_REMOVED");
        assertThat(d).filteredOn(c -> c.kind().equals("VALUE_CHANGED")).singleElement().satisfies(c -> {
            assertThat(c.path()).isEqualTo("$.panels[0].n");
            assertThat(c.normalised()).isEqualTo("$.panels[*].n");
        });
    }

    @Test
    void anAcceptedEntryCoversByKindPathAndViewAndNeedsAReason() throws Exception {
        JsonNode a = run("{\"masked|t\":{\"status\":200,\"body\":{\"panels\":[{\"id\":\"p\"}]}},\"admin|t\":{\"status\":200,\"body\":{\"panels\":[{\"id\":\"p\"}]}}}");
        JsonNode b = run("{\"masked|t\":{\"status\":200,\"body\":{\"panels\":[{\"id\":\"p\",\"notices\":[{\"text\":\"x\"}]}]}},"
                + "\"admin|t\":{\"status\":200,\"body\":{\"panels\":[{\"id\":\"p\",\"notices\":[{\"text\":\"x\"}]}]}}}");
        var changes = ViewEquivalenceDiff.diff(a, b);
        var notices = new ViewEquivalenceDiff.Accepted("FIELD_ADDED", "$.panels[*].notices", "masked|*", "a masked reader's panel carries its notices");
        var r = ViewEquivalenceDiff.classify(changes, List.of(notices));
        assertThat(r.accepted()).extracting(ViewEquivalenceDiff.Change::view).containsExactly("masked|t");
        assertThat(r.unlisted()).extracting(ViewEquivalenceDiff.Change::view).containsExactly("admin|t");      // an unmasked reader gets no addition
        assertThat(ViewEquivalenceDiff.glob("$.panels[*].notices", "$.panels[*].notices[*].text", true)).isTrue();   // everything under a path
        assertThat(ViewEquivalenceDiff.glob("$.panels[*].notice", "$.panels[*].notices", true)).isFalse();
    }

    @Test
    void stabiliseDropsTheViewsThatDifferBetweenTwoRunsAndKeepsWhatItNamedBefore() throws Exception {
        JsonNode one = run("{\"a|x\":{\"status\":200,\"body\":{\"n\":1}},\"a|y\":{\"status\":200,\"body\":{\"n\":1}},\"a|z\":{\"status\":200,\"body\":{\"n\":1}}}");
        ((com.fasterxml.jackson.databind.node.ObjectNode) one).set("meta", json.readTree("{}"));
        JsonNode two = run("{\"a|x\":{\"status\":200,\"body\":{\"n\":1}},\"a|y\":{\"status\":200,\"body\":{\"n\":2}},\"a|z\":{\"status\":200,\"body\":{\"n\":1}}}");
        JsonNode base = ViewEquivalenceDiff.stabilise(one, two);
        assertThat(base.path("views").fieldNames()).toIterable().containsExactly("a|x", "a|z");
        assertThat(base.path("meta").path("unstable").path("a|y").asText()).isEqualTo("VALUE_CHANGED $.n");
        JsonNode three = run("{\"a|x\":{\"status\":200,\"body\":{\"n\":1}},\"a|y\":{\"status\":200,\"body\":{\"n\":3}},\"a|z\":{\"status\":200,\"body\":{\"n\":9}}}");
        JsonNode again = ViewEquivalenceDiff.stabilise(base, three);
        assertThat(again.path("views").fieldNames()).toIterable().containsExactly("a|x");
        assertThat(again.path("meta").path("unstable").fieldNames()).toIterable().containsExactly("a|y", "a|z");
        assertThat(ViewEquivalenceDiff.diff(again, ViewEquivalenceDiff.withoutUnstable(three, again.path("meta")))).isEmpty();
    }
}
