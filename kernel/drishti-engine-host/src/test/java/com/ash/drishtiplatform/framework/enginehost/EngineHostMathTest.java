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
package com.ash.drishtiplatform.framework.enginehost;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.engine.host.EngineJarLoader;
import com.ash.drishtiplatform.math.spi.DrishtiMath;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Drishti Math is the host's fourth family library (engine API 0.1.4): its version is stated, an engine's loader hands out the host's one class, and the host's switch is the engine's. */
@Tag("kernel")
class EngineHostMathTest {

    @Test
    void theHostStatesTheDrishtiMathItProvides() {
        var provided = EngineHostSettings.builtProvided();
        assertThat(provided.math()).matches("\\d+\\.\\d+");
        assertThat(provided.line()).contains(", Math " + provided.math());
        assertThat(provided.of("math")).isEqualTo(provided.math());
    }

    @Test
    void anEnginesLoaderTakesTheHostsDrishtiMathAndTheHostsSwitchFlipsWhatTheEngineSees(@TempDir Path dir) throws Exception {
        Path f = dir.resolve("empty.jar");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(f))) {
            out.putNextEntry(new JarEntry("x.txt"));
            out.closeEntry();
        }
        DrishtiMath.Mode before = DrishtiMath.mode();
        try (EngineJarLoader l = new EngineJarLoader(f, getClass().getClassLoader())) {
            Class<?> theirs = l.loadClass(DrishtiMath.class.getName());
            assertThat(theirs).isSameAs(DrishtiMath.class);
            DrishtiMath.setMode(DrishtiMath.Mode.JAVA);
            assertThat(theirs.getMethod("mode").invoke(null)).isEqualTo(DrishtiMath.Mode.JAVA);
            DrishtiMath.setMode(DrishtiMath.Mode.AUTO);
            assertThat(theirs.getMethod("mode").invoke(null)).isEqualTo(DrishtiMath.Mode.AUTO);
            assertThat(l.loadClass("org.bytedeco.javacpp.Loader")).isSameAs(org.bytedeco.javacpp.Loader.class);
        } finally {
            DrishtiMath.setMode(before);
        }
    }

    @Test
    void anEnginesLoaderTakesTheHostsMathViews(@TempDir Path dir) throws Exception {
        Path f = dir.resolve("empty3.jar");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(f))) {
            out.putNextEntry(new JarEntry("x.txt"));
            out.closeEntry();
        }
        try (EngineJarLoader l = new EngineJarLoader(f, getClass().getClassLoader())) {
            assertThat(l.loadClass("com.ash.drishtiplatform.api.engine.math.MathViews")).isSameAs(com.ash.drishtiplatform.api.engine.math.MathViews.class);
        }
    }
}
