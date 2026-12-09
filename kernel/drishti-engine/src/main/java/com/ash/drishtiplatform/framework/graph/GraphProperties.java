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
package com.ash.drishtiplatform.framework.graph;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code drishti.graph.*}: how identifiers become links between entities.
 *
 * @param idPatterns identifier regex to kind, tried in order, for values whose kind is not stated
 * @param fields document field name to the kind and label of the entity it references
 * @param badges kind to a Rachana-EL expression over the target document, shown beside the link ({@code EE 4.1m})
 * @param linkBudget how long a view waits for linked entities before showing them as pending
 * @param impact how impact analysis (F8) rolls dependents up and what it measures
 */
@ConfigurationProperties("drishti.graph")
public record GraphProperties(
        List<IdPattern> idPatterns, Map<String, FieldRef> fields, Map<String, String> badges, Duration linkBudget, Impact impact) {

    public GraphProperties {
        idPatterns = idPatterns == null ? List.of() : List.copyOf(idPatterns);
        fields = fields == null ? Map.of() : Map.copyOf(fields);
        badges = badges == null ? Map.of() : Map.copyOf(badges);
        linkBudget = linkBudget == null ? Duration.ofMillis(40) : linkBudget;
        impact = impact == null ? new Impact(null, null, null) : impact;
    }

    /** The settings for {@code env}: what packs contribute to {@code drishti.graph.*} at this moment (all defaults when nothing is set). */
    public static GraphProperties of(org.springframework.core.env.Environment env) {
        return org.springframework.boot.context.properties.bind.Binder.get(env).bind("drishti.graph", GraphProperties.class)
                .orElseGet(() -> new GraphProperties(null, null, null, null, null));
    }

    /**
     * @param follow reference fields followed upward from dependents (a trade's {@code nettingSet}) to find what they roll into
     * @param measures kind to a Rachana-EL expression summed per group ({@code $.mtm})
     * @param formats kind to the format for its measure
     */
    public record Impact(List<String> follow, Map<String, String> measures, Map<String, String> formats) {
        public Impact {
            follow = follow == null ? List.of() : List.copyOf(follow);
            measures = measures == null ? Map.of() : Map.copyOf(measures);
            formats = formats == null ? Map.of() : Map.copyOf(formats);
        }
    }

    /**
     * @param pattern a regular expression over identifiers
     * @param kind the kind of entities it identifies
     */
    public record IdPattern(String pattern, String kind) {}

    /**
     * @param kind the kind of the referenced entity
     * @param label the label in the linked-entities panel; defaults to the humanised field name
     * @param from the kinds whose documents the field links from (a pack's {@code scope: pack} is its own kinds); empty: every kind.
     *     Another pack's field of the same name is then plain data, not a link that names nothing
     */
    public record FieldRef(String kind, String label, List<String> from) {

        public FieldRef {
            from = from == null ? List.of() : List.copyOf(from);
        }

        /** Whether a document of {@code sourceKind} links through this field (always, when the kind is not known). */
        public boolean appliesTo(String sourceKind) {
            return from.isEmpty() || sourceKind == null || from.contains(sourceKind);
        }
    }
}
