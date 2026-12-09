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
package com.ash.drishtiplatform.framework.server.engines;

import com.ash.drishtiplatform.tools.codec.Hashes;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.List;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The site's engine files, {@code config/engines/<id>.yaml} (DRISHTI_ENGINES_DIR; docs/guides/ADMIN_GUIDE.md section 8): read only. The
 * server never writes them (i9b lane C, decision S1): a switch made in Admin is an entry of the switch ledger. What is read here is the
 * file's checksum and its switch, so an edit by hand is seen ({@link EngineRegistry#scan}).
 */
public final class EngineFiles {

    private static final Pattern ENGINE_SOURCE = Pattern.compile("(?s).*engines/[a-z0-9-]+\\.yaml\\].*");
    private static final Pattern PLACEHOLDER = Pattern.compile("^\\$\\{([A-Za-z0-9_.-]+):([^}]*)}$");

    private final Path dir;
    private final Function<String, String> envVars;
    /** The layers of an engine file by its file name, in reading order (the module's default, then the site's): the one resolution's {@code engines}. */
    private final Function<String, List<Path>> layers;

    /**
     * @param dir the folder (the site's engines folder)
     * @param envVars the environment variables (System::getenv; a test passes its own)
     */
    public EngineFiles(Path dir, Function<String, String> envVars) {
        this(dir, envVars, name -> Files.isRegularFile(dir.resolve(name)) ? List.of(dir.resolve(name)) : List.of());
    }

    /**
     * @param dir the site's folder (where its file is named in Admin; never written here)
     * @param envVars the environment variables
     * @param layers the layers of an engine file by name, module default first, the site's last (the one resolution's {@code engines}: the merge rule)
     */
    public EngineFiles(Path dir, Function<String, String> envVars, Function<String, List<Path>> layers) {
        this.dir = dir;
        this.envVars = envVars;
        this.layers = layers;
    }

    /** Whether a Spring property source's name is a site's engine file. */
    public static boolean isEngineFile(String sourceName) {
        String n = sourceName.replace('\\', '/');
        return n.startsWith("Config resource") && n.contains("file [") && ENGINE_SOURCE.matcher(n).matches();
    }

    public Path dir() {
        return dir;
    }

    public Path file(EngineCatalogue.Entry e) {
        return dir.resolve(e.file());
    }

    /** The checksum of the file's layers now, module default and site's (an edit of either shows); {@code ""} when there is none. */
    public String checksum(EngineCatalogue.Entry e) {
        List<Path> ls = layers.apply(e.file());
        if (ls.isEmpty()) {
            return "";
        }
        try {
            java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream();
            for (Path f : ls) {
                all.write(Files.readAllBytes(f));
            }
            return sha(all.toByteArray());
        } catch (IOException x) {
            return "";
        }
    }

    /**
     * The switch as the file's layers say it now: the last layer that states it wins (the site's over the module's default); its environment
     * variable, when the file names one and it is set; null when no layer states it.
     */
    public Boolean enabledInFile(EngineCatalogue.Entry e) {
        List<Path> ls = layers.apply(e.file());
        for (int i = ls.size() - 1; i >= 0; i--) {
            Boolean on = enabledIn(ls.get(i), e.id());
            if (on != null) {
                return on;
            }
        }
        return null;
    }

    private Boolean enabledIn(Path f, String id) {
        if (!Files.isRegularFile(f)) {
            return null;
        }
        try {
            List<String> lines = Files.readAllLines(f, StandardCharsets.UTF_8);
            int at = switchLine(lines, id);
            if (at < 0) {
                return null;
            }
            String raw = value(lines.get(at));
            Matcher m = PLACEHOLDER.matcher(raw);
            if (m.matches()) {
                String set = envVars.apply(m.group(1));
                return Boolean.parseBoolean((set != null ? set : m.group(2)).strip());
            }
            return Boolean.parseBoolean(raw.replace("\"", "").replace("'", "").strip());
        } catch (IOException x) {
            return null;
        }
    }

    /** The line of {@code drishti.engines.<id>.enabled}, or -1. */
    static int switchLine(List<String> lines, String id) {
        int d = indexOf(lines, "drishti:", 0);
        int eng = d < 0 ? -1 : indexOf(lines, "  engines:", d);
        int me = eng < 0 ? -1 : indexOf(lines, "    " + id + ":", eng);
        if (me < 0) {
            return -1;
        }
        for (int i = me + 1; i < lines.size(); i++) {
            String l = lines.get(i);
            if (l.isBlank() || l.strip().startsWith("#")) {
                continue;
            }
            if (indent(l) < 6) {
                return -1;
            }
            if (l.startsWith("      enabled:")) {
                return i;
            }
        }
        return -1;
    }

    private static int indexOf(List<String> lines, String start, int from) {
        if (from < 0) {
            return -1;
        }
        for (int i = from; i < lines.size(); i++) {
            String l = lines.get(i);
            if (l.equals(start) || l.startsWith(start + " ") || l.startsWith(start + "#")) {
                return i;
            }
        }
        return -1;
    }

    private static int indent(String l) {
        int i = 0;
        while (i < l.length() && l.charAt(i) == ' ') {
            i++;
        }
        return i;
    }

    /** A {@code key: value   # comment} line's value. */
    static String value(String line) {
        String rest = line.substring(line.indexOf(':') + 1);
        int hash = commentAt(rest);
        return (hash < 0 ? rest : rest.substring(0, hash)).strip();
    }

    /** Where a YAML comment starts in a value (a {@code #} after a space, outside quotes), or -1. */
    private static int commentAt(String s) {
        boolean dq = false;
        boolean sq = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' && !sq && (i == 0 || s.charAt(i - 1) != '\\')) {
                dq = !dq;
            } else if (c == '\'' && !dq) {
                sq = !sq;
            } else if (c == '#' && !dq && !sq && (i == 0 || s.charAt(i - 1) == ' ')) {
                return i;
            }
        }
        return -1;
    }

    static String sha(byte[] b) {
        return HexFormat.of().formatHex(Hashes.digest("SHA-256").digest(b), 0, 12);
    }
}
