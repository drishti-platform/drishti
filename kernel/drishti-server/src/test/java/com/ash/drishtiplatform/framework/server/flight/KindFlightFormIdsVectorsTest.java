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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.compute.arrow.ArrowMemory;
import com.ash.drishtiplatform.framework.flight.FlightBackend;
import com.ash.drishtiplatform.framework.flight.FlightRefusal;
import com.ash.drishtiplatform.framework.flight.FlightRequest;
import com.ash.drishtiplatform.framework.server.data.DataSelection;
import com.ash.drishtiplatform.framework.server.data.DataViewController;
import com.ash.drishtiplatform.framework.server.data.DataViewService;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.arrow.memory.BufferAllocator;
import org.apache.arrow.vector.VectorSchemaRoot;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * The kind form's positive {@code ids} and {@code vectors} (i12 source contract): a kind with one key column and a vector column answers
 * only the rows of the ids, the vector as a fixed-size list of its width, in the order the source gives; {@code known_at} is an ISO-8601
 * instant carried to the read, anything else is refused in words.
 */
@Tag("kernel")
class KindFlightFormIdsVectorsTest {

    static final LocalDate DAY = LocalDate.of(2026, 12, 1);
    static final DataViewService.Dataset POS = new DataViewService.Dataset("pos", "banking", "POS", "Positions", "", "", "", "ID", "lake", "delta", "pos",
            true, false, List.of(new DataViewService.Column("ID", "text", ""), new DataViewService.Column("DESK", "text", ""),
                    new DataViewService.Column("PNL", "vector", "")));
    static final List<String> ALL = List.of("ID", "PNL");

    final Principal p = Mockito.mock(Principal.class);
    final DataViewController data = Mockito.mock(DataViewController.class);
    final KindFlightForm form = new KindFlightForm(data);
    Instant readKnownAt;

    KindFlightFormIdsVectorsTest() throws Exception {
        DataViewController.FlightSelection s = new DataViewController.FlightSelection(POS, DAY, DataSelection.parse(List.of(), List.of()), ALL);
        Mockito.when(data.flightSelection(any(), eq("pos"), any(), any(), any())).thenReturn(s);
        Mockito.when(data.masked(any(), anyString())).thenReturn(false);
        Mockito.when(data.atKnownTime(any(), any())).thenAnswer(a -> {
            DataViewController.FlightSelection in = a.getArgument(0);
            Instant at = a.getArgument(1);
            return at == null ? in : new DataViewController.FlightSelection(in.dataset(), in.day(), in.selection(), in.columns(), at);
        });
        Mockito.when(data.flightRead(any(), any(), any())).thenAnswer(a -> {
            DataViewController.FlightSelection in = a.getArgument(1);
            readKnownAt = in.knownAt();
            DataViewService.RowSink sink = a.getArgument(2);
            for (String id : List.of("A", "B", "C", "D")) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("ID", id);
                row.put("PNL", new double[] {id.charAt(0), id.charAt(0) + 0.5, id.charAt(0) + 1});
                if (!sink.row(row)) {
                    break;
                }
            }
            return null;
        });
    }

    ObjectNode request() {
        ObjectNode o = JsonNodeFactory.instance.objectNode().put("kind", "pos").put("on", "2026-12-01").put("vectors", "PNL");
        o.putArray("columns").add("ID").add("PNL");
        return o;
    }

    List<Object[]> read(ObjectNode o) throws Exception {
        FlightRequest r = new FlightRequest(FlightRequest.Form.KIND, o, -1, false, -1);
        List<Object[]> out = new ArrayList<>();
        try (BufferAllocator a = ArrowMemory.child("kind-form-ids-test", 0); FlightBackend.BatchSource src = form.open(p, r, 0, 10)) {
            try (VectorSchemaRoot root = VectorSchemaRoot.create(src.schema(), a)) {
                while (src.next(root)) {
                    for (int i = 0; i < root.getRowCount(); i++) {
                        out.add(new Object[] {root.getVector("ID").getObject(i).toString(), root.getVector("PNL").getObject(i).toString()});
                    }
                }
            }
        }
        return out;
    }

    @Test
    void positiveIdsGiveOnlyTheirRowsAndTheVectorKeepsItsWidth() throws Exception {
        List<Object[]> all = read(request());
        assertThat(all).extracting(r -> r[0]).containsExactly("A", "B", "C", "D");
        assertThat(all.get(0)[1]).isEqualTo("[65.0,65.5,66.0]");
        ObjectNode some = request();
        some.putArray("ids").add("D").add("B").add("missing");
        List<Object[]> picked = read(some);
        assertThat(picked).extracting(r -> r[0]).containsExactly("B", "D");           // the source's order, ids not in the date left out
        assertThat(picked.get(0)[1]).isEqualTo("[66.0,66.5,67.0]");
    }

    @Test
    void knownAtIsCarriedToTheReadAsAnInstant() throws Exception {
        ObjectNode o = request();
        o.put("known_at", "2026-11-30T12:00:00Z");
        read(o);
        assertThat(readKnownAt).isEqualTo(Instant.parse("2026-11-30T12:00:00Z"));
        read(request());
        assertThat(readKnownAt).as("without known_at the read is as now").isNull();
    }

    @Test
    void aKnownAtThatIsNoInstantIsRefusedInWords() {
        ObjectNode o = request();
        o.put("known_at", "2026-11-30");
        assertThatThrownBy(() -> form.select(p, new FlightRequest(FlightRequest.Form.KIND, o, -1, false, -1))).isInstanceOf(FlightRefusal.class)
                .hasMessageContaining("known_at").hasMessageContaining("not an instant");
    }
}
