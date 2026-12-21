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

import com.ash.drishtiplatform.api.engine.host.EngineJar;
import com.ash.drishtiplatform.api.engine.host.EngineLib;
import com.ash.drishtiplatform.api.engine.host.Licence;
import com.ash.drishtiplatform.api.engine.host.Provided;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * The engine folders of one host ({@code drishti.engine-lib.path}: one folder or a comma-joined list), each read by the kit's
 * {@link EngineLib} in its own class loaders. A JAR file name found in two folders, or an engine two JARs register, blocks the engines
 * of those JARs only: each shows as blocked, with the words naming both files, in Admin and Health; every other engine of every
 * folder runs. With one folder this is that folder's {@link EngineLib}, as it always was.
 *
 * <p>The class path is one more source of engines ({@link EngineJar#classPath}): an engine whose classes the host ships once, on its
 * own class path, registered by a {@code META-INF/services} file. It goes through the same states and checks as an engine of a JAR. An
 * engine id found on the class path and in a folder is blocked ({@code ENG-1006}, both sources named): its classes exist once.
 */
final class EngineLibs implements AutoCloseable {

    private final List<EngineLib> libs;
    /** The engines a clash blocks, by id: the words that name both files. */
    private final Map<String, String> clashes;

    private EngineLibs(List<EngineLib> libs, Map<String, String> clashes) {
        this.libs = libs;
        this.clashes = clashes;
    }

    /** Reads every folder in order; a JAR name or an engine found twice blocks those engines only (see {@link #entries}). */
    static EngineLibs scan(List<Path> folders, ClassLoader platform, Provided provided, Map<String, Boolean> switches, Licence licence)
            throws IOException {
        return scan(folders, platform, provided, switches, licence, false);
    }

    /** As {@link #scan(List, ClassLoader, Provided, Map, Licence)}; {@code classPath} true: the engines registered on {@code platform}'s class path are read too. */
    static EngineLibs scan(List<Path> folders, ClassLoader platform, Provided provided, Map<String, Boolean> switches, Licence licence,
            boolean classPath) throws IOException {
        Map<String, String> twice = twiceNamed(folders);
        List<EngineLib> libs = new ArrayList<>();
        try {
            for (Path folder : folders) {
                libs.add(EngineLib.scan(folder, platform, provided, switches, licence));
            }
            if (classPath) {                                           // last: a folder's words about an engine nobody provides come first
                libs.add(EngineLib.scan(Path.of(EngineJar.CLASS_PATH), platform, provided, switches, licence,
                        EngineJar.classPath(platform, provided)));
            }
            Map<String, String> clashes = new LinkedHashMap<>();
            for (EngineLib lib : libs) {
                for (EngineLib.Entry e : lib.entries()) {
                    if (e.jar() != null && twice.containsKey(e.jar().path().getFileName().toString())) {
                        clashes.putIfAbsent(e.id(), twice.get(e.jar().path().getFileName().toString()));
                    }
                }
            }
            engineTwice(libs).forEach(clashes::putIfAbsent);
            return new EngineLibs(List.copyOf(libs), Map.copyOf(clashes));
        } catch (IOException | RuntimeException e) {
            libs.forEach(EngineLib::close);
            throw e;
        }
    }

    /** One source of its own (a module's Python engines). */
    static EngineLibs of(EngineLib lib) {
        return new EngineLibs(List.of(lib), Map.of());
    }

    /** The JAR file names found in two folders (name to words naming both files); a missing folder is skipped. */
    static Map<String, String> twiceNamed(List<Path> folders) throws IOException {
        Map<String, Path> seen = new LinkedHashMap<>();
        Map<String, String> twice = new LinkedHashMap<>();
        for (Path folder : folders) {
            if (!Files.isDirectory(folder)) {
                continue;
            }
            try (Stream<Path> s = Files.list(folder)) {
                for (Path jar : s.filter(p -> p.getFileName().toString().endsWith(".jar")).sorted().toList()) {
                    String name = jar.getFileName().toString();
                    Path first = seen.putIfAbsent(name, jar);
                    if (first != null) {
                        twice.putIfAbsent(name, "the engine JAR " + name + " is in two engine folders (drishti.engine-lib.path): " + first + " and "
                                + jar + "; the engines of both are blocked: remove one and restart");
                    }
                }
            }
        }
        return twice;
    }

    private static Map<String, String> engineTwice(List<EngineLib> libs) {
        Map<String, String> jarOf = new LinkedHashMap<>();
        Map<String, String> out = new LinkedHashMap<>();
        for (EngineLib lib : libs) {
            for (EngineLib.Entry e : lib.entries()) {
                if (e.jar() == null) {
                    continue;
                }
                String file = e.jar().isClassPath() ? "the class path" : e.jar().path().toString();
                String first = jarOf.putIfAbsent(e.id(), file);
                if (first != null && !first.equals(file)) {
                    boolean cp = e.jar().isClassPath() || "the class path".equals(first);
                    out.put(e.id(), cp
                            ? "the engine '" + e.id() + "' is registered on the class path and by a JAR in an engine folder: " + first + " and " + file
                                    + "; an engine's classes exist once; this engine is blocked: remove the JAR (or the class-path copy) and restart"
                            : "the engine '" + e.id() + "' is registered by two JARs in different engine folders: " + first + " and " + file
                                    + "; this engine is blocked: remove one and restart");
                }
            }
        }
        return out;
    }

    /** The engines of every folder: an engine a folder lacks a JAR for is shown once, from the folder that has the JAR. */
    List<EngineLib.Entry> entries() {
        Map<String, EngineLib.Entry> out = new LinkedHashMap<>();
        for (EngineLib lib : libs) {
            for (EngineLib.Entry e : lib.entries()) {
                EngineLib.Entry held = out.get(e.id());
                if (held == null || held.jar() == null && e.jar() != null) {
                    out.put(e.id(), e);
                }
            }
        }
        clashes.forEach((id, words) -> {
            EngineLib.Entry e = out.get(id);
            if (e != null) {
                out.put(id, new EngineLib.Entry(id, EngineLib.State.BLOCKED, words, "ENG-1006", null, null));
            }
        });
        return List.copyOf(out.values());
    }

    /** Every JAR of every folder; the class path is listed only when it holds an engine (as before it was a source, a host with none shows none). */
    List<EngineLib.JarLine> jars() {
        return libs.stream().flatMap(l -> l.jars().stream())
                .filter(j -> !EngineJar.CLASS_PATH.equals(j.file()) || !j.engines().isEmpty() || !j.notes().isEmpty()).toList();
    }

    @Override
    public void close() {
        libs.forEach(EngineLib::close);
    }
}
