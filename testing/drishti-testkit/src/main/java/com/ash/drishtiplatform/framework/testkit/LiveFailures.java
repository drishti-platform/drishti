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
package com.ash.drishtiplatform.framework.testkit;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.LifecycleMethodExecutionExceptionHandler;
import org.junit.jupiter.api.extension.TestWatcher;

/**
 * Failure details the moment a test fails (owner rule 2026-11-30): a JUnit 5 extension, registered by the integration-test modules'
 * {@code META-INF/services} (autodetection on in their junit-platform.properties), that appends one block per failed test to the live file
 * at once: {@code FAILED class#method worker time}, the exception's first 40 lines and the last 200 lines of every packaged server log
 * registered by {@link #registerLog(Path)} (a failure in {@code @BeforeAll}/{@code @AfterAll} included). The file is
 * {@code $DRILL_LIVE_FAILURES}, else {@code target/live-failures.log}; forks append to it with one write each. It changes no test outcome:
 * every step is caught, the lifecycle handler rethrows what it was given.
 */
public final class LiveFailures implements TestWatcher, LifecycleMethodExecutionExceptionHandler {

    static final int EXCEPTION_LINES = 40;
    static final int LOG_LINES = 200;
    private static final List<Path> LOGS = new CopyOnWriteArrayList<>();

    /** A live server's log (test code only: PackagedServer registers its server.log); the last three are saved with a failure. */
    public static void registerLog(Path log) {
        LOGS.add(log);
    }

    @Override
    public void testFailed(ExtensionContext context, Throwable cause) {
        record(liveFile(), context.getUniqueId(), name(context), cause, LOGS);
    }

    @Override
    public void handleBeforeAllMethodExecutionException(ExtensionContext context, Throwable throwable) throws Throwable {
        record(liveFile(), context.getUniqueId(), name(context) + " (@BeforeAll)", throwable, LOGS);
        throw throwable;
    }

    @Override
    public void handleAfterAllMethodExecutionException(ExtensionContext context, Throwable throwable) throws Throwable {
        record(liveFile(), context.getUniqueId(), name(context) + " (@AfterAll)", throwable, LOGS);
        throw throwable;
    }

    static Path liveFile() {
        String env = System.getenv("DRILL_LIVE_FAILURES");
        return Path.of(env == null || env.isBlank() ? "target/live-failures.log" : env);
    }

    private static String name(ExtensionContext context) {
        Optional<Class<?>> type = context.getTestClass();
        String cls = type.map(Class::getName).orElse(context.getDisplayName());
        return context.getTestMethod().map(m -> cls + "#" + m.getName()).orElse(cls);
    }

    /** Appends the block; never throws. */
    static void record(Path file, String id, String name, Throwable cause, List<Path> logs) {
        try {
            StringBuilder b = new StringBuilder("FAILED ").append(name).append(' ').append(worker()).append(' ')
                    .append(LocalDateTime.now(java.time.ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))).append('\n');
            b.append(firstLines(stack(cause), EXCEPTION_LINES));
            int from = Math.max(0, logs.size() - 3);
            for (Path log : logs.subList(from, logs.size())) {
                b.append("--- last ").append(LOG_LINES).append(" lines of ").append(log).append('\n').append(lastLines(log, LOG_LINES));
            }
            append(file, b.append('\n').toString());
        } catch (Throwable t) {                                    // the extension never changes an outcome
            try {
                append(file, "live-failures: could not record " + name + ": " + t + "\n");
            } catch (Throwable ignored) {
                // nothing more to do
            }
        }
    }

    private static String worker() {
        return "pid" + ProcessHandle.current().pid();
    }

    private static String stack(Throwable t) {
        StringWriter w = new StringWriter();
        t.printStackTrace(new PrintWriter(w));
        return w.toString();
    }

    private static String firstLines(String text, int n) {
        String[] lines = text.split("\n", -1);
        if (lines.length <= n) {
            return text.endsWith("\n") ? text : text + "\n";
        }
        return String.join("\n", List.of(lines).subList(0, n)) + "\n... (" + (lines.length - n) + " more lines)\n";
    }

    private static String lastLines(Path log, int n) {
        try {
            List<String> lines = Files.readAllLines(log, StandardCharsets.UTF_8);
            return String.join("\n", lines.subList(Math.max(0, lines.size() - n), lines.size())) + "\n";
        } catch (IOException | RuntimeException e) {
            return "(cannot read " + log + ": " + e + ")\n";
        }
    }

    /** One write, forced to disk: a tail sees the block when the test fails; forks share the file (append mode). */
    private static void append(Path file, String text) throws IOException {
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        try (FileChannel ch = FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.APPEND)) {
            ch.write(java.nio.ByteBuffer.wrap(text.getBytes(StandardCharsets.UTF_8)));
            ch.force(false);
        }
    }
}
