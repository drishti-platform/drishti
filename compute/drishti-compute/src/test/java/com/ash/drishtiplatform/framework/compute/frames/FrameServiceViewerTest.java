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
package com.ash.drishtiplatform.framework.compute.frames;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.compute.ComputeRequest;
import com.ash.drishtiplatform.framework.compute.ComputeService;
import com.ash.drishtiplatform.framework.compute.ComputeSettings;
import com.ash.drishtiplatform.framework.compute.TestCompute;
import com.ash.drishtiplatform.math.frame.Column;
import com.ash.drishtiplatform.math.frame.Expr;
import com.ash.drishtiplatform.math.frame.Frame;
import com.ash.drishtiplatform.math.frame.LazyFrame;
import com.ash.drishtiplatform.math.frame.polars.FrameArrow;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** {@code collect(lf, viewer)} sends the caller's viewer to the frames pool, so per-user scheduling limits count the person; {@code collect(lf)} sends the system user. */
@Tag("kernel")
class FrameServiceViewerTest {

    private static final ComputeRequest.Viewer ALICE = new ComputeRequest.Viewer("alice", List.of("risk"), "sig-1");

    @TempDir
    Path dir;

    private ComputeSettings settings() {
        String yaml = "compute:\n  enabled: true\n  frames: { engine: polars, pool: frames, streaming-above: 1GB, timeout: 2m }\n  pools:\n    frames:\n"
                + "      engines: [" + FrameService.ENGINE + "]\n      workers: { min: 0, max: 1 }\n      mode: auto\n      isolation: standard\n      memory: 2GB\n";
        return TestCompute.settings(dir.resolve("data"), yaml);
    }

    @Test
    void theRequestCarriesTheCallersViewerAndTheSystemViewerByDefault() throws Exception {
        try (ComputeService svc = TestCompute.service(settings(), dir.resolve("config"))) {
            ComputeFrameWorker w = new ComputeFrameWorker(svc, "frames", p -> SourceView.OPEN);
            Duration t = Duration.ofMinutes(1);
            assertThat(w.requestFor("{}", false, t).build().viewer()).isEqualTo(new ComputeRequest.Viewer("frames", List.of(), ""));
            assertThat(w.forViewer(ALICE).requestFor("{}", false, t).build().viewer()).isEqualTo(ALICE);
            assertThat(w.requestFor("{}", false, t).build().viewer().user()).isEqualTo("frames");     // forViewer made a copy: the original is unchanged
        }
    }

    @Test
    void aRunAsTheCallerAnswersLikeTheSystemRunAndKeepsTheHealth() throws Exception {
        try (ComputeService svc = TestCompute.service(settings(), dir.resolve("config"))) {
            FrameService fs = new FrameService(svc);
            fs.start();
            assertThat(fs.reasons()).isEmpty();
            Path file = dir.resolve("src.arrow");
            FrameArrow.write(Frame.of(Column.strings("K", "a", "b", "a"), Column.doubles("V", 1, 2, 3)), file);
            LazyFrame lf = LazyFrame.scan("t", FrameArrow.open(file)).groupBy("K").agg(Expr.col("V").sum().alias("S"));
            Frame system = fs.collect(lf);
            Frame asAlice = fs.collect(lf, ALICE);
            assertThat(asAlice.rows()).isEqualTo(system.rows());
            assertThat(asAlice.column("S").getDouble(0)).isEqualTo(system.column("S").getDouble(0)).isEqualTo(4.0);
            assertThat(fs.collect(lf, null).rows()).isEqualTo(system.rows());          // no viewer: the system user
            assertThat(fs.polars().get().health().state()).isEqualTo(com.ash.drishtiplatform.math.spi.MathHealth.State.UP);
        }
    }
}
