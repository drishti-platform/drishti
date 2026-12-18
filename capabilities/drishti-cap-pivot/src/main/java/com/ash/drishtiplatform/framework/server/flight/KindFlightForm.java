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
package com.ash.drishtiplatform.framework.server.flight;

import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.compute.arrow.ArrowTable;
import com.ash.drishtiplatform.framework.flight.FlightBackend;
import com.ash.drishtiplatform.framework.flight.FlightRefusal;
import com.ash.drishtiplatform.framework.flight.FlightRequest;
import com.ash.drishtiplatform.framework.server.data.DataViewController;
import com.ash.drishtiplatform.framework.server.data.DataViewService;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * {@code form: kind}: a kind's rows on a day, its paths (columns) and filter lines, read by the Data view's reader with every check of a
 * download (the kind open to the person, internal only, masked columns left out, masks applied, busy protection, memory-only retention,
 * the audit line {@code data.flight}). Request: {@code {"kind": "trade", "date": "2026-10-30", "paths": ["TRADE_ID", "DESK"], "where":
 * ["DESK = RATES"]}} ({@code columns} is a synonym of {@code paths}; no date: the latest). One part, answered by any member (each reads
 * through the cluster). The schema follows the kind's data contract: integer as int64, amounts, rates and numbers as float64, boolean as
 * bool, the rest as text.
 */
final class KindFlightForm implements FlightForm {

    private static final Set<String> FLOATS = Set.of("amount", "rate", "number", "decimal");

    private final DataViewController data;

    KindFlightForm(DataViewController data) {
        this.data = data;
    }

    @Override
    public FlightRequest.Form form() {
        return FlightRequest.Form.KIND;
    }

    @Override
    public String domain(Principal p, FlightRequest r) {
        return select(p, r).dataset().pack();
    }

    @Override
    public FlightBackend.Plan plan(Principal p, FlightRequest r, FlightNodes nodes) {
        DataViewController.FlightSelection s = select(p, r);
        PushedBatches empty = batches(p, s, 1, true, spec(p, r, s));
        try {
            return new FlightBackend.Plan(empty.schema(), List.of(new FlightBackend.Part(s.dataset().kind(), nodes.anyMember(), -1)), -1, -1);
        } finally {
            empty.close();
        }
    }

    @Override
    public FlightBackend.BatchSource open(Principal p, FlightRequest r, int part, int batchRows) {
        DataViewController.FlightSelection s = select(p, r);
        int asked = r.request().path("batch_rows").asInt(0);
        return batches(p, s, asked > 0 ? Math.min(asked, batchRows) : batchRows, false, spec(p, r, s));
    }

    @Override
    public FlightBackend.Subscription subscribe(Principal p, FlightRequest r, int part, int batchRows) {
        throw new FlightRefusal(ErrorCode.FLIGHT_BAD_TICKET, "a kind is read as a snapshot; for live rows read a kind held in the in-memory lake "
                + "with form lake and stream: true");
    }

    @Override
    public List<FlightRequest> catalogue(Principal p) {
        List<FlightRequest> out = new ArrayList<>();
        for (DataViewService.Dataset d : data.flightKinds(p)) {
            ObjectNode o = JsonNodeFactory.instance.objectNode().put("kind", d.kind());
            out.add(new FlightRequest(FlightRequest.Form.KIND, o, -1, false, -1));
        }
        return out;
    }

    /** What a read adds to the kind's rows: the ids it keeps (by the kind's key) and the one column sent as a vector. */
    record Spec(Set<String> ids, String key, String vector, int width) {
        static final Spec NONE = new Spec(null, null, null, 0);
    }

    DataViewController.FlightSelection select(Principal p, FlightRequest r) {
        JsonNode q = r.request();
        if (!q.isObject() || !q.path("kind").isTextual()) {
            throw new FlightRefusal(ErrorCode.FLIGHT_BAD_TICKET, "form kind: request is {\"kind\": ..., \"on\", \"columns\", \"where\", \"ids\", \"vectors\"}");
        }
        java.time.Instant knownAt = knownAt(q);
        JsonNode paths = q.has("paths") ? q.get("paths") : q.get("columns");
        String date = q.path("on").isTextual() ? q.get("on").asText() : q.path("date").isTextual() ? q.get("date").asText() : null;
        String kind = q.get("kind").asText();
        List<String> columns = texts(paths);
        List<String> where = texts(q.get("where"));
        try {
            DataViewController.FlightSelection s = data.flightSelection(p, kind, date, columns, where);
            List<String> need = new ArrayList<>(columns == null ? List.of() : columns);
            String vector = q.path("vectors").isTextual() ? q.get("vectors").asText() : null;
            if (vector != null) {
                if (data.masked(p, vector)) {
                    throw new FlightRefusal(ErrorCode.FLIGHT_SCOPE, vector + " is masked for you: a masked vector column is not sent");
                }
                if (columns != null && !need.contains(vector)) {
                    need.add(vector);
                }
            }
            if (q.has("ids") && s.dataset().key() != null && !s.columns().contains(s.dataset().key()) && columns != null) {
                need.add(s.dataset().key());
            }
            return data.atKnownTime(need.size() == (columns == null ? 0 : columns.size()) ? s : data.flightSelection(p, kind, date, need, where), knownAt);
        } catch (com.ash.drishtiplatform.api.error.DrishtiException e) {
            throw FlightBackends.refusal(e);
        }
    }

    /** The ids and the vector column of a request, checked against the selection (the key and the vector must be left to the person). */
    Spec spec(Principal p, FlightRequest r, DataViewController.FlightSelection s) {
        JsonNode q = r.request();
        Set<String> ids = null;
        String key = s.dataset().key();
        if (q.has("ids")) {
            if (key == null || !s.columns().contains(key)) {
                throw new FlightRefusal(ErrorCode.FLIGHT_SCOPE, key == null ? s.dataset().kind() + " has no single key column: ids cannot select its rows"
                        : "ids select by " + key + ", which is masked for you or not a column of " + s.dataset().kind());
            }
            ids = new java.util.HashSet<>(texts(q.get("ids")) == null ? List.of() : texts(q.get("ids")));
        }
        String vector = q.path("vectors").isTextual() ? q.get("vectors").asText() : null;
        if (vector == null) {
            return ids == null ? Spec.NONE : new Spec(ids, key, null, 0);
        }
        if (!s.columns().contains(vector)) {
            throw new FlightRefusal(ErrorCode.FLIGHT_BAD_TICKET, vector + " is not a column of " + s.dataset().kind());
        }
        int[] width = {0};
        try {
            DataViewController.FlightSelection only = data.atKnownTime(data.flightSelection(p, s.dataset().kind(),
                    s.day() == null ? null : s.day().toString(), List.of(vector), List.of()), s.knownAt());
            data.flightRead(p, only, row -> {
                double[] v = row.get(vector) instanceof List<?> || row.get(vector) instanceof double[] ? PushedBatches.vector(row.get(vector),
                        row.get(vector) instanceof List<?> l ? l.size() : ((double[]) row.get(vector)).length) : null;
                width[0] = v == null ? 0 : v.length;
                return width[0] == 0;
            });
        } catch (java.io.IOException e) {
            throw new FlightRefusal(ErrorCode.FLIGHT_BAD_TICKET, "the vector column " + vector + " cannot be read: " + e.getMessage());
        } catch (com.ash.drishtiplatform.api.error.DrishtiException e) {
            throw FlightBackends.refusal(e);
        }
        if (width[0] == 0) {
            throw new FlightRefusal(ErrorCode.FLIGHT_BAD_TICKET, vector + " holds no vector on that date of " + s.dataset().kind());
        }
        return new Spec(ids, key, vector, width[0]);
    }

    PushedBatches batches(Principal p, DataViewController.FlightSelection s, int batchRows, boolean planOnly) {
        return batches(p, s, batchRows, planOnly, Spec.NONE);
    }

    PushedBatches batches(Principal p, DataViewController.FlightSelection s, int batchRows, boolean planOnly, Spec spec) {
        List<ArrowTable.Type> types = new ArrayList<>();
        for (String c : s.columns()) {
            types.add(c.equals(spec.vector()) ? ArrowTable.Type.FLOAT64_VECTOR : type(s.dataset(), c));
        }
        java.util.Map<String, Integer> widths = spec.vector() == null ? java.util.Map.of() : java.util.Map.of(spec.vector(), spec.width());
        if (planOnly) {
            return new PushedBatches(s.columns(), types, widths, batchRows, sink -> { });
        }
        Set<String> ids = spec.ids();
        String key = spec.key();
        return new PushedBatches(s.columns(), types, widths, batchRows, sink -> data.flightRead(p, s,
                row -> ids == null || ids.contains(String.valueOf(row.get(key))) ? sink.row(row) : true));
    }

    static ArrowTable.Type type(DataViewService.Dataset d, String column) {
        for (DataViewService.Column c : d.columns()) {
            if (c.name().equals(column)) {
                String t = c.type() == null ? "" : c.type();
                if ("integer".equals(t)) {
                    return ArrowTable.Type.INT64;
                }
                if (FLOATS.contains(t)) {
                    return ArrowTable.Type.FLOAT64;
                }
                if ("boolean".equals(t)) {
                    return ArrowTable.Type.BOOL;
                }
                return ArrowTable.Type.UTF8;
            }
        }
        return ArrowTable.Type.UTF8;
    }

    /** The request's {@code known_at}: an ISO-8601 instant ({@code 2026-01-01T00:00:00Z}), or null when absent; anything else is refused in words. */
    static java.time.Instant knownAt(JsonNode q) {
        if (!q.hasNonNull("known_at")) {
            return null;
        }
        String text = q.get("known_at").asText().trim();
        try {
            return java.time.Instant.parse(text);
        } catch (java.time.format.DateTimeParseException e) {
            throw new FlightRefusal(ErrorCode.FLIGHT_BAD_TICKET, "known_at '" + text + "' is not an instant: use ISO-8601, e.g. 2026-01-01T00:00:00Z");
        }
    }

    static List<String> texts(JsonNode n) {
        if (n == null || n.isNull() || n.isMissingNode()) {
            return null;
        }
        List<String> out = new ArrayList<>();
        if (n.isTextual()) {
            out.add(n.asText());
        } else if (n.isArray()) {
            n.forEach(x -> out.add(x.asText()));
        }
        return out;
    }
}
