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
package com.ash.drishtiplatform.framework.server.bi.engine;

import com.ash.drishtiplatform.api.analytics.ModelQuery;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Reads a model query's JSON body into the API's {@link ModelQuery} (the record is frozen API; the JSON library is the host's): anything unexpected is
 * DRS-9020 naming the key.
 */
public final class ModelQueryJson {

    private ModelQueryJson() {}

    /** Reads the JSON body; anything unexpected is DRS-9020 naming the key. */
    public static ModelQuery of(JsonNode body) {
        if (body == null || !body.isObject()) {
            throw invalid("the query is a JSON object: { fields, measures, filters, dates, orderBy, limit }");
        }
        List<String> fields = strings(body, "fields");
        List<String> measures = strings(body, "measures");
        List<ModelQuery.Filter> filters = new ArrayList<>();
        for (JsonNode f : array(body, "filters")) {
            String op = f.path("op").asText("eq").toLowerCase(Locale.ROOT);
            if (!ModelQuery.OPS.contains(op) || !f.path("field").isTextual()) {
                throw invalid("a filter is { field, op, values }; op is one of " + new java.util.TreeSet<>(ModelQuery.OPS));
            }
            List<Object> values = new ArrayList<>();
            JsonNode vs = f.has("values") ? f.get("values") : f.get("value");
            if (vs != null && vs.isArray()) {
                vs.forEach(v -> values.add(scalar(v)));
            } else if (vs != null && !vs.isNull()) {
                values.add(scalar(vs));
            }
            filters.add(new ModelQuery.Filter(f.path("field").asText(), op, values));
        }
        List<ModelQuery.Sort> sorts = new ArrayList<>();
        for (JsonNode s : array(body, "orderBy")) {
            sorts.add(s.isTextual() ? new ModelQuery.Sort(s.asText(), false) : new ModelQuery.Sort(s.path("by").asText(), s.path("desc").asBoolean(false)));
        }
        JsonNode dates = body.path("dates");
        LocalDate from = date(dates.has("from") ? dates.path("from") : body.path("date"));
        LocalDate to = date(dates.path("to"));
        if (from == null && to != null) {
            from = to;
        }
        if (from != null && to != null && to.isBefore(from)) {
            throw invalid("dates.to is before dates.from");
        }
        Integer limit = body.has("limit") && body.get("limit").canConvertToInt() ? body.get("limit").asInt() : null;
        if (limit != null && limit < 1) {
            throw invalid("limit is a positive number");
        }
        if (fields.isEmpty() && measures.isEmpty()) {
            throw invalid("a query needs at least one field or measure");
        }
        return new ModelQuery(fields, measures, filters, from, to, sorts, limit, body.path("layer").asText("auto"));
    }

    private static List<JsonNode> array(JsonNode body, String key) {
        JsonNode n = body.path(key);
        if (n.isMissingNode() || n.isNull()) {
            return List.of();
        }
        if (!n.isArray()) {
            throw invalid("'" + key + "' is a list");
        }
        List<JsonNode> out = new ArrayList<>();
        n.forEach(out::add);
        return out;
    }

    private static List<String> strings(JsonNode body, String key) {
        List<String> out = new ArrayList<>();
        for (JsonNode n : array(body, key)) {
            if (!n.isTextual()) {
                throw invalid("'" + key + "' is a list of names");
            }
            out.add(n.asText());
        }
        return out;
    }

    private static Object scalar(JsonNode v) {
        if (v.isIntegralNumber() && v.canConvertToLong()) {
            return v.asLong();
        }
        if (v.isNumber()) {
            return v.asDouble();
        }
        if (v.isBoolean()) {
            return v.asBoolean();
        }
        if (v.isTextual()) {
            return v.asText();
        }
        throw invalid("a filter value is a number, text or true/false");
    }

    private static LocalDate date(JsonNode n) {
        if (n.isMissingNode() || n.isNull() || n.asText().isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(n.asText());
        } catch (RuntimeException e) {
            throw invalid("dates are yyyy-mm-dd, not '" + n.asText() + "'");
        }
    }

    static DrishtiException invalid(String message) {
        return new DrishtiException(ErrorCode.QUERY_INVALID, message);
    }
}
