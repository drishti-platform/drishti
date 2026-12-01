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
package com.ash.drishti.server.engines;

import com.ash.tools.codec.Hashes;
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

    /**
     * @param dir the folder ({@code drishti.engines.dir})
     * @param envVars the environment variables (System::getenv; a test passes its own)
     */
    public EngineFiles(Path dir, Function<String, String> envVars) {
        this.dir = dir;
        this.envVars = envVars;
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

    /** The file's checksum now ({@code ""} when the site has no file). */
    public String checksum(EngineCatalogue.Entry e) {
        Path f = file(e);
        try {
            return Files.isRegularFile(f) ? sha(Files.readAllBytes(f)) : "";
        } catch (IOException x) {
            return "";
        }
    }

    /** The switch as the site's file says it now (its environment variable, when the file names one and it is set), or null without a file. */
    public Boolean enabledInFile(EngineCatalogue.Entry e) {
        Path f = file(e);
        if (!Files.isRegularFile(f)) {
            return null;
        }
        try {
            List<String> lines = Files.readAllLines(f, StandardCharsets.UTF_8);
            int at = switchLine(lines, e.id());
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
