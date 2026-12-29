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
package com.ash.drishtiplatform.framework.server.genui.drive;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The samples a data contract offers for a table's columns ({@code fields[].example}, then {@code fields[].enum}): the only source of a driven
 * session's rows. A column finds its field by its path (the last part of a dotted path) or else by its name, in any case; a column with no
 * field, or a field with neither, has no samples.
 */
public final class GenUiContractSamples {

    /** A table's column as the table definition says: its name and the record path it reads (null when it is computed). */
    public record Column(String name, String path) {}

    private GenUiContractSamples() {
    }

    /** Column → its samples, for the columns that have some. */
    public static Map<String, List<String>> of(List<Column> columns, JsonNode contract) {
        Map<String, JsonNode> fields = new LinkedHashMap<>();
        if (contract != null) {
            for (JsonNode f : contract.path("fields")) {
                String n = f.path("name").asText("");
                if (!n.isEmpty()) {
                    fields.putIfAbsent(n.toLowerCase(Locale.ROOT), f);
                }
            }
        }
        Map<String, List<String>> out = new LinkedHashMap<>();
        for (Column c : columns) {
            JsonNode f = null;
            if (c.path() != null && !c.path().isBlank()) {
                String p = c.path().strip();
                f = fields.get(p.substring(p.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT));
            }
            if (f == null) {
                f = fields.get(c.name().toLowerCase(Locale.ROOT));
            }
            if (f == null) {
                continue;
            }
            List<String> values = new ArrayList<>();
            if (f.hasNonNull("example") && f.get("example").isValueNode()) {
                values.add(f.get("example").asText());
            }
            for (JsonNode e : f.path("enum")) {
                if (e.isValueNode() && !values.contains(e.asText())) {
                    values.add(e.asText());
                }
            }
            if (!values.isEmpty()) {
                out.put(c.name(), List.copyOf(values));
            }
        }
        return out;
    }
}
