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
package com.ash.drishtiplatform.framework.server.compute;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.engine.ColumnSchema;
import com.ash.drishtiplatform.api.engine.FunctionInfo;
import com.ash.drishtiplatform.api.engine.FunctionResult;
import com.ash.drishtiplatform.api.engine.TableSchema;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.compute.ComputeRequest;
import com.ash.drishtiplatform.framework.compute.arrow.ArrowTable;
import com.ash.drishtiplatform.framework.compute.functions.EngineTables;
import com.ash.drishtiplatform.framework.compute.functions.FunctionCall;
import com.ash.drishtiplatform.framework.compute.functions.FunctionCatalogue;
import com.ash.drishtiplatform.framework.compute.functions.FunctionGate;
import com.ash.drishtiplatform.framework.compute.functions.FunctionSource;
import com.ash.drishtiplatform.framework.server.net.NetCaller;
import com.ash.drishtiplatform.rachana.api.Node;
import com.ash.drishtiplatform.rachana.el.ElException;
import com.ash.drishtiplatform.rachana.el.FunctionProvider;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** {@code call(ref, inputs, params)} of a Sutra expression over a fake function source. */
@Tag("kernel")
class CallFunctionTest {

    private static final TableSchema IN = new TableSchema("values", List.of(ColumnSchema.of("PNL", "number", true)), List.of(), List.of());

    private static FunctionInfo info(String ref, boolean pure) {
        return new FunctionInfo(ref, "t", "t", "d", Map.of("values", IN), Map.of(), null, "table", false, pure, FunctionInfo.State.AVAILABLE, null);
    }

    private static final class Source implements FunctionSource {
        @Override
        public String kind() {
            return "python";
        }

        @Override
        public List<FunctionInfo> list() {
            return List.of(info("t/sum@1", true), info("t/impure@1", false), info("t/many@1", true));
        }

        @Override
        public FunctionResult call(FunctionCall c) {
            if (c.ref().equals("t/many@1")) {
                return FunctionResult.ofTables(Map.of("result", EngineTables.of(ArrowTable.builder().doubles("X", new double[CallFunction.MAX_ROWS + 1]).build())));
            }
            double s = 0;
            for (double d : c.inputs().get("values").doubles("PNL")) {
                s += d;
            }
            return FunctionResult.ofTables(Map.of("result", EngineTables.of(ArrowTable.builder().doubles("SUM", s).build())));
        }
    }

    private final CallFunction provider = new CallFunction(catalogue());

    private static FunctionCatalogue catalogue() {
        FunctionCatalogue c = new FunctionCatalogue(new FunctionGate() {
            @Override
            public boolean may(ComputeRequest.Viewer v, FunctionInfo f) {
                return true;
            }

            @Override
            public void audit(ComputeRequest.Viewer v, String ref, String outcome, long millis) {
            }
        });
        c.add(new Source());
        return c;
    }

    private Object run(List<Object> args) {
        AtomicReference<Object> out = new AtomicReference<>();
        AtomicReference<RuntimeException> err = new AtomicReference<>();
        NetCaller.with(new NetCaller.Caller(new Principal("me", List.of("admin")), null, "r1"), () -> {
            try {
                out.set(provider.functions().get(0).function().apply(args, null));
            } catch (RuntimeException e) {
                err.set(e);
            }
        });
        if (err.get() != null) {
            throw err.get();
        }
        return out.get();
    }

    private static Node values(double... v) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (double d : v) {
            rows.add(Map.of("PNL", d));
        }
        return Node.of(Map.of("values", rows));
    }

    @Test
    void aTableResultIsAListOfRecords() {
        Node n = (Node) run(List.of("t/sum@1", values(1.5, 2.5)));
        assertThat(n.elements()).hasSize(1);
        assertThat(n.elements().get(0).get("SUM").asDouble()).isEqualTo(4.0);
    }

    @Test
    void withoutAPersonsRequestItIsRefusedInWords() {
        assertThatThrownBy(() -> provider.functions().get(0).function().apply(List.of("t/sum@1", values(1)), null)).isInstanceOf(ElException.class)
                .hasMessageContaining("call() needs a person's request");
    }

    @Test
    void aFunctionThatIsNotPureIsRefused() {
        assertThatThrownBy(() -> run(List.of("t/impure@1", values(1)))).isInstanceOf(ElException.class).hasMessageContaining("pure functions only");
    }

    @Test
    void moreRowsThanTheLimitIsRefused() {
        assertThatThrownBy(() -> run(List.of("t/many@1", values(1)))).isInstanceOf(ElException.class).hasMessageContaining("returns at most 50000");
    }

    @Test
    void anUnknownFunctionAndAnUnknownInputAreNamed() {
        assertThatThrownBy(() -> run(List.of("t/none@1"))).hasMessageContaining("t/none@1");
        assertThatThrownBy(() -> run(List.of("t/sum@1", Node.of(Map.of("nope", List.of()))))).hasMessageContaining("no input nope");
    }

    @Test
    void theProviderIsNamedCallWithOneToThreeArguments() {
        FunctionProvider.Provided p = provider.functions().get(0);
        assertThat(p.name()).isEqualTo("call");
        assertThat(p.minArgs()).isEqualTo(1);
        assertThat(p.maxArgs()).isEqualTo(3);
    }
}
