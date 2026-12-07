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
package com.ash.drishti.server.data;

import com.ash.drishti.server.data.ArrowAnswers;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * ArrowAnswers' one-time initialisation reads nothing from the class path: a thread-context class loader that offers a broken
 * {@code META-INF/services} file for Jackson must not leave the class dead (the i9b drill's shared server answered
 * {@code NoClassDefFoundError: Could not initialize class ArrowAnswers} for good after a failed first touch).
 */
@Tag("kernel")
class ArrowAnswersInitTest {

    private static final String SERVICE = "META-INF/services/com.fasterxml.jackson.databind.Module";

    @Test
    void firstTouchUnderALoaderWithABrokenJacksonServiceFileStillAnswers(@TempDir Path tmp) throws Exception {
        Path bad = tmp.resolve("module-services");
        Files.writeString(bad, "no.such.JacksonModule\n");
        URL[] cp = java.util.Arrays.stream(System.getProperty("java.class.path").split(java.io.File.pathSeparator))
                .map(p -> {
                    try {
                        return Path.of(p).toUri().toURL();
                    } catch (IOException e) {
                        throw new IllegalStateException(e);
                    }
                }).toArray(URL[]::new);
        Thread t = Thread.currentThread();
        ClassLoader before = t.getContextClassLoader();
        try (URLClassLoader fresh = new URLClassLoader(cp, ClassLoader.getPlatformClassLoader())) {
            t.setContextClassLoader(new ClassLoader(fresh) {
                @Override
                public Enumeration<URL> getResources(String name) throws IOException {
                    if (!SERVICE.equals(name)) {
                        return super.getResources(name);
                    }
                    java.util.Vector<URL> all = new java.util.Vector<>(java.util.Collections.list(super.getResources(name)));
                    all.add(bad.toUri().toURL());
                    return all.elements();
                }
            });
            Class<?> c = fresh.loadClass(ArrowAnswers.class.getName());
            Map<String, Object> answer = new LinkedHashMap<>();
            answer.put("rows", List.of());
            Object first = c.getMethod("encode", Map.class, String.class, String.class).invoke(null, answer, "records", "rows");
            Object second = c.getMethod("encode", Map.class, String.class, String.class).invoke(null, answer, "records", "rows");
            assertThat(first).isInstanceOf(Optional.class);
            assertThat(second).isInstanceOf(Optional.class);
        } finally {
            t.setContextClassLoader(before);
        }
    }
}
