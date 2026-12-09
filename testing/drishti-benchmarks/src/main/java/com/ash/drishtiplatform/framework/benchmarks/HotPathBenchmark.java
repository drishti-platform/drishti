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
package com.ash.drishtiplatform.framework.benchmarks;

import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.framework.common.JsonCodec;
import com.ash.drishtiplatform.framework.common.ShapeFingerprinter;
import com.ash.drishtiplatform.framework.inference.InferenceEngine;
import com.ash.drishtiplatform.framework.inference.Rules;
import com.ash.drishtiplatform.framework.inference.Semantics;
import com.ash.drishtiplatform.rachana.el.ElCompiler;
import com.ash.drishtiplatform.rachana.el.EvalContext;
import com.ash.drishtiplatform.rachana.el.Expr;
import com.ash.drishtiplatform.rachana.format.Formats;
import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

/**
 * Hot paths of the view pipeline. Run with:
 * {@code ./mvnw -q -pl :drishti-benchmarks -am package -DskipTests && java -cp "testing/drishti-benchmarks/target/classes:$(cat cp.txt)" org.openjdk.jmh.Main}
 * (see docs/guides/CLUSTER_GUIDE.md).
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(1)
public class HotPathBenchmark {

    DataNode irs;
    ShapeFingerprinter fingerprinter;
    Expr direction;
    Expr sum;
    EvalContext ctx;
    Formats formats;
    InferenceEngine inference;

    @Setup
    public void setup() throws IOException {
        irs = new JsonCodec().read(com.ash.drishtiplatform.framework.common.PackSamples.document(Path.of("examples/packs/finance/samples"), "trade", "IRS-48213")
                .orElseThrow());                                    // samples/trade.jsonl, one document a line
        fingerprinter = new ShapeFingerprinter();
        ElCompiler el = new ElCompiler();
        direction = el.compile("$.direction == 'PAY_FIXED' ? 'Pay fixed' : 'Receive fixed'");
        sum = el.compile("sum($.legs[0].cashflows, 'pv')");
        formats = Formats.load(null, java.util.List.of("examples/packs/finance/config/formats.yaml"));
        ctx = EvalContext.of(irs, formats);
        inference = new InferenceEngine(Semantics.defaults(), Rules.builtIn());
    }

    @Benchmark
    public Object fingerprint() {
        return fingerprinter.fingerprint(irs);
    }

    @Benchmark
    public Object evalTernary() {
        return direction.eval(ctx);
    }

    @Benchmark
    public Object evalSum() {
        return sum.eval(ctx);
    }

    @Benchmark
    public String formatSigned() {
        return formats.format("signed2", -1962430.56);
    }

    @Benchmark
    public Object inferColdLayout() {
        return inference.infer(irs, "trade");
    }
}
