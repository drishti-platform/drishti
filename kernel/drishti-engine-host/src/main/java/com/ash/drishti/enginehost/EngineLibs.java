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
package com.ash.drishti.enginehost;

import com.ash.engine.host.EngineLib;
import com.ash.engine.host.Licence;
import com.ash.engine.host.Provided;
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
 * {@link EngineLib} in its own class loaders. A JAR file name found in two folders, or an engine two JARs register, is refused
 * naming both files: one id, one JAR, across all folders. With one folder this is that folder's {@link EngineLib}, as it always was.
 */
final class EngineLibs implements AutoCloseable {

    private final List<EngineLib> libs;

    private EngineLibs(List<EngineLib> libs) {
        this.libs = libs;
    }

    /** Reads every folder in order; refuses (an {@link IOException} in words) a JAR name or an engine found twice. */
    static EngineLibs scan(List<Path> folders, ClassLoader platform, Provided provided, Map<String, Boolean> switches, Licence licence)
            throws IOException {
        refuseTwiceNamed(folders);
        List<EngineLib> libs = new ArrayList<>();
        try {
            for (Path folder : folders) {
                libs.add(EngineLib.scan(folder, platform, provided, switches, licence));
            }
            EngineLibs all = new EngineLibs(List.copyOf(libs));
            all.refuseEngineTwice();
            return all;
        } catch (IOException | RuntimeException e) {
            libs.forEach(EngineLib::close);
            throw e;
        }
    }

    /** The JAR file names, each folder's in turn: one name in two folders is refused, naming both files. */
    static void refuseTwiceNamed(List<Path> folders) throws IOException {
        Map<String, Path> seen = new LinkedHashMap<>();
        for (Path folder : folders) {
            if (!Files.isDirectory(folder)) {
                continue;
            }
            try (Stream<Path> s = Files.list(folder)) {
                for (Path jar : s.filter(p -> p.getFileName().toString().endsWith(".jar")).sorted().toList()) {
                    Path first = seen.putIfAbsent(jar.getFileName().toString(), jar);
                    if (first != null) {
                        throw new IOException("the engine JAR " + jar.getFileName() + " is in two engine folders (drishti.engine-lib.path): " + first
                                + " and " + jar + "; both are refused: remove one and restart");
                    }
                }
            }
        }
    }

    private void refuseEngineTwice() throws IOException {
        Map<String, String> jarOf = new LinkedHashMap<>();
        for (EngineLib lib : libs) {
            for (EngineLib.Entry e : lib.entries()) {
                if (e.jar() == null) {
                    continue;
                }
                String file = e.jar().path().toString();
                String first = jarOf.putIfAbsent(e.id(), file);
                if (first != null && !first.equals(file)) {
                    throw new IOException("the engine '" + e.id() + "' is registered by two JARs in different engine folders: " + first + " and "
                            + file + "; both are refused: remove one and restart");
                }
            }
        }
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
        return List.copyOf(out.values());
    }

    /** Every JAR of every folder. */
    List<EngineLib.JarLine> jars() {
        return libs.stream().flatMap(l -> l.jars().stream()).toList();
    }

    @Override
    public void close() {
        libs.forEach(EngineLib::close);
    }
}
