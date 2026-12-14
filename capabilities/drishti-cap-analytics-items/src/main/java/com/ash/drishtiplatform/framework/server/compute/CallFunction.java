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

import com.ash.drishtiplatform.api.engine.ColumnSchema;
import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.FunctionInfo;
import com.ash.drishtiplatform.api.engine.FunctionResult;
import com.ash.drishtiplatform.api.engine.Table;
import com.ash.drishtiplatform.api.engine.TableSchema;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.compute.ComputeRequest;
import com.ash.drishtiplatform.framework.compute.arrow.ArrowTable;
import com.ash.drishtiplatform.framework.compute.functions.FunctionCall;
import com.ash.drishtiplatform.framework.compute.functions.FunctionCatalogue;
import com.ash.drishtiplatform.framework.server.net.NetCaller;
import com.ash.drishtiplatform.rachana.RachanaCode;
import com.ash.drishtiplatform.rachana.api.Node;
import com.ash.drishtiplatform.rachana.el.ElException;
import com.ash.drishtiplatform.rachana.el.FunctionProvider;
import com.ash.drishtiplatform.rachana.el.Values;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * {@code call(ref, [inputs], [params])}: a function of the catalogue (a pack's Python function or an engine's declared function) called from a
 * Sutra expression, as the person who asks. Reaches pure functions only (a provider's functions are pure); the same gate, audit and limits as
 * every other caller. The result is a list of records (one per row, at most {@value #MAX_ROWS}) or the scalar.
 */
final class CallFunction implements FunctionProvider {

    /** The most rows a call's result may bring back into an expression. */
    static final int MAX_ROWS = 50_000;

    private final FunctionCatalogue catalogue;

    CallFunction(FunctionCatalogue catalogue) {
        this.catalogue = catalogue;
    }

    @Override
    public String source() {
        return "the function catalogue";
    }

    @Override
    public List<Provided> functions() {
        return List.of(new Provided("call", 1, 3, "ref, [inputs], [params]", "scalar",
                "Calls a function of the catalogue (a pack's Python function or an engine's declared function) as the person who asks",
                "call('compute-demo/path-sum@1', {values: $.STRIPS[*]})", (a, c) -> call(a)));
    }

    private static ElException error(String why) {
        return new ElException(RachanaCode.EL_EVAL, "call: " + why);
    }

    private Object call(List<Object> a) {
        Object r = Values.simplify(a.get(0));
        if (!(r instanceof String ref)) {
            throw error("call needs the function's name as text");
        }
        Principal who = NetCaller.current().map(NetCaller.Caller::principal).orElseThrow(() -> error("call() needs a person's request"));
        FunctionInfo info = catalogue.info(ref).orElseThrow(() -> error(ref + " is not in the function catalogue"));
        if (!info.pure()) {
            throw error("call() in an expression reaches pure functions only; " + ref + " is not pure");
        }
        Map<String, ArrowTable> inputs = new LinkedHashMap<>();
        Object in = a.size() > 1 ? Values.simplify(a.get(1)) : null;
        if (in instanceof Node n) {
            for (Map.Entry<String, ? extends Node> e : n.fields().entrySet()) {
                TableSchema schema = info.inputs().get(e.getKey());
                if (schema == null) {
                    throw error(ref + " has no input " + e.getKey() + " (inputs: " + String.join(", ", info.inputs().keySet()) + ")");
                }
                inputs.put(e.getKey(), table(e.getKey(), schema, e.getValue()));
            }
        }
        Map<String, Object> params = new LinkedHashMap<>();
        Object ps = a.size() > 2 ? Values.simplify(a.get(2)) : null;
        if (ps instanceof Node n) {
            n.fields().forEach((k, v) -> params.put(k, v.unwrap()));
        }
        ComputeRequest.Viewer viewer = new ComputeRequest.Viewer(who.user(), who.roles(), "");
        try (FunctionResult res = catalogue.call(new FunctionCall(ref, inputs, params, viewer, null))) {
            if (res.value() != null) {
                return res.value() instanceof double[] d ? Node.of(java.util.Arrays.stream(d).boxed().toList()) : res.value();
            }
            Table t = res.tables().values().iterator().next();
            if (t.rows() > MAX_ROWS) {
                throw error("the result has " + t.rows() + " rows; call() returns at most " + MAX_ROWS);
            }
            List<Map<String, Object>> rows = new ArrayList<>();
            for (int i = 0; i < t.rows(); i++) {
                Map<String, Object> row = new LinkedHashMap<>();
                for (ColumnSchema c : t.schema().columns()) {
                    row.put(c.name(), t.value(c.name(), i));
                }
                rows.add(row);
            }
            return Node.of(rows);
        } catch (EngineException e) {
            throw error(e.getMessage());
        }
    }

    /** The records of a list as an Arrow table of the input's columns: a missing column is a null column, a value of another type names its column. */
    private static ArrowTable table(String input, TableSchema schema, Node list) {
        List<? extends Node> rows = list.elements();
        List<ArrowTable.Column> cols = new ArrayList<>();
        for (ColumnSchema c : schema.columns()) {
            int n = rows.size();
            BitSet nulls = new BitSet();
            switch (c.carrier()) {
                case NUMBER -> {
                    double[] v = new double[n];
                    for (int i = 0; i < n; i++) {
                        Object x = Values.simplify(rows.get(i).get(c.name()));
                        if (x == null) {
                            nulls.set(i);
                            v[i] = Double.NaN;
                        } else if (x instanceof Number num) {
                            v[i] = num.doubleValue();
                        } else {
                            throw error("the input " + input + ", column " + c.name() + ", row " + (i + 1) + " is not a number");
                        }
                    }
                    cols.add(new ArrowTable.Column(c.name(), ArrowTable.Type.FLOAT64, 1, v, nulls));
                }
                case INTEGER -> {
                    long[] v = new long[n];
                    for (int i = 0; i < n; i++) {
                        Object x = Values.simplify(rows.get(i).get(c.name()));
                        if (x == null) {
                            nulls.set(i);
                        } else if (x instanceof Number num && num.doubleValue() == Math.rint(num.doubleValue())) {
                            v[i] = num.longValue();
                        } else {
                            throw error("the input " + input + ", column " + c.name() + ", row " + (i + 1) + " is not a whole number");
                        }
                    }
                    cols.add(new ArrowTable.Column(c.name(), ArrowTable.Type.INT64, 1, v, nulls));
                }
                case FLAG -> {
                    boolean[] v = new boolean[n];
                    for (int i = 0; i < n; i++) {
                        Object x = Values.simplify(rows.get(i).get(c.name()));
                        if (x == null) {
                            nulls.set(i);
                        } else if (x instanceof Boolean b) {
                            v[i] = b;
                        } else {
                            throw error("the input " + input + ", column " + c.name() + ", row " + (i + 1) + " is not true or false");
                        }
                    }
                    cols.add(new ArrowTable.Column(c.name(), ArrowTable.Type.BOOL, 1, v, nulls));
                }
                default -> {
                    String[] v = new String[n];
                    for (int i = 0; i < n; i++) {
                        Object x = Values.simplify(rows.get(i).get(c.name()));
                        if (x == null) {
                            nulls.set(i);
                            v[i] = "";
                        } else {
                            v[i] = String.valueOf(x);
                        }
                    }
                    cols.add(new ArrowTable.Column(c.name(), ArrowTable.Type.UTF8, 1, v, nulls));
                }
            }
        }
        return new ArrowTable(cols);
    }
}
