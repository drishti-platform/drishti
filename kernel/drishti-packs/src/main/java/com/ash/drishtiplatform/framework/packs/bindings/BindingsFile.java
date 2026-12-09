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
package com.ash.drishtiplatform.framework.packs.bindings;

import com.ash.drishtiplatform.framework.packs.ConnectorFiles;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.fasterxml.jackson.dataformat.yaml.YAMLGenerator;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * {@code config/bindings.yaml}, the one home of the site's data bindings (docs/architecture/KERNEL_AND_MODULES.md section 5.4, decision Q2).
 * The operator's file is read, never written. An edit in Admin is Drishti's own copy under the data folder ({@code <data>/admin/bindings.yaml}),
 * written whole and atomically (the previous copy kept as {@code bindings.yaml.bak}); while that copy exists it is the one read, whole, over the
 * operator's file. Where the operator's file lives: {@code drishti.bindings.file}, else {@code bindings.yaml} beside the connectors' folder.
 */
public final class BindingsFile {

    /** The setting naming the file. */
    public static final String PROPERTY = "drishti.bindings.file";

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory().disable(YAMLGenerator.Feature.WRITE_DOC_START_MARKER)
            .enable(YAMLGenerator.Feature.MINIMIZE_QUOTES));
    private static final String HEADER = """
            # The site's data bindings (docs/guides/DATA_LAKE_GUIDE.md, "Data bindings"; docs/architecture/KERNEL_AND_MODULES.md section 5.4).
            # One binding per kind, shared by every module that needs it: the connectors (config/connectors/<name>.yaml) that serve it, in read
            # order; union: one store across them; live: the connector that pushes changes; write: where a produced kind is written; demo: the
            # demo lake's samples. Never a host, a URL or a credential. Changed from Admin -> Data bindings (four eyes) or this file; applied
            # without a restart.
            """;

    private final Path file;
    /** Drishti's own copy of the bindings, written by Admin (under the data folder); read over {@link #file} when it exists. */
    private final Path adminCopy;
    private final java.util.concurrent.locks.ReentrantLock lock = new java.util.concurrent.locks.ReentrantLock();   // file I/O under a lock that never pins a virtual thread

    public BindingsFile(Path file, Path adminCopy) {
        this.file = file;
        this.adminCopy = adminCopy;
    }

    /**
     * The file beside a connectors' folder: {@code config/connectors} → {@code config/bindings.yaml}; a folder named otherwise ({@code site-a})
     * → {@code site-a-bindings.yaml} beside it, so two sites' folders in one parent never share a file.
     */
    public static BindingsFile besideConnectors(Path connectorsDir, Path adminCopy) {
        Path dir = connectorsDir.toAbsolutePath().normalize();
        String name = dir.getFileName() == null ? "connectors" : dir.getFileName().toString();
        return new BindingsFile(dir.resolveSibling("connectors".equals(name) ? "bindings.yaml" : name + "-bindings.yaml"), adminCopy);
    }

    /** The file read now: Drishti's copy of an Admin edit when there is one, else the operator's file. */
    private Path effective() {
        return adminCopy != null && Files.isRegularFile(adminCopy) ? adminCopy : file;
    }

    public Path path() {
        return effective();
    }

    public boolean exists() {
        return Files.isRegularFile(effective());
    }

    /** The file's bindings; {@link Bindings#NONE} when there is no file. */
    public Bindings read() {
        String text = text();
        if (text == null || text.isBlank()) {
            return Bindings.NONE;
        }
        try {
            Map<String, Object> m = YAML.readValue(text, new TypeReference<LinkedHashMap<String, Object>>() {});
            return Bindings.parse(m);
        } catch (IOException e) {
            throw new Bindings.Invalid("bindings.yaml is not YAML: " + e.getMessage().lines().findFirst().orElse(""));
        }
    }

    /** The file's text, or null when there is none. */
    public String text() {
        try {
            Path f = effective();
            return Files.isRegularFile(f) ? Files.readString(f, StandardCharsets.UTF_8) : null;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The file's version: its text's hash ({@code ""} when there is no file), so a change made meanwhile is not overwritten. */
    public String etag() {
        String t = text();
        return t == null ? "" : ConnectorFiles.etag(t);
    }

    /** The YAML text of {@code b}, with the file's header. */
    public static String render(Bindings b) {
        try {
            return HEADER + YAML.writeValueAsString(b.toMap());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Writes {@code b} to Drishti's own copy (never the operator's file), keeping the previous copy as {@code bindings.yaml.bak}. */
    public void write(Bindings b) {
        if (adminCopy == null) {
            throw new IllegalStateException("no folder is named for Admin's copy of the bindings");
        }
        Path out = adminCopy;
        lock.lock();
        try {
            Files.createDirectories(out.toAbsolutePath().getParent());
            if (Files.isRegularFile(out)) {
                Files.copy(out, out.resolveSibling(out.getFileName() + ".bak"), StandardCopyOption.REPLACE_EXISTING);
            }
            Path tmp = out.resolveSibling(out.getFileName() + ".tmp");
            Files.writeString(tmp, render(b), StandardCharsets.UTF_8);
            try {
                com.ash.drishtiplatform.framework.common.support.FileReplace.atomically(tmp, out);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, out, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            lock.unlock();
        }
    }
}
