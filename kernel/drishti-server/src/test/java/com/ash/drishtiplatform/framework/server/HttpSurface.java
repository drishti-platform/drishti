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
package com.ash.drishtiplatform.framework.server;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * The published HTTP surface of API 1.0 (drishti-api {@code spec/http/surface-1.0.txt}, carried in the {@code drishti-plugin-api} artefact
 * as {@link #RESOURCE}): one line per route, {@code METHOD /api/v1/path  stability}, the stability {@code stable}, {@code preview} or
 * {@code console}. A route is known by its method and its path with every variable as {@code {}} (a variable's name is not the wire).
 * {@link #problems} is the guard's rule: a {@code stable} line the server no longer serves is a break (removed, or renamed: the new
 * path is then also unlisted); a route the server serves with no line is unlisted (it is added with {@code tools/api_surface.py --write}
 * and a stability). A {@code preview} or {@code console} line the server dropped is no break.
 */
final class HttpSurface {
    /** the pin, as a class-path resource of the drishti-api artefact */
    static final String RESOURCE = "com/ash/drishtiplatform/api/http/surface-1.0.txt";
    static final Set<String> STABILITIES = Set.of("stable", "preview", "console");

    /** One line of the pin. */
    record Line(String method, String path, String stability) {
        String key() {
            return HttpSurface.key(method, path);
        }
    }

    private HttpSurface() {}

    /** {@code GET /api/v1/views/{}/{}}: the identity of a route. */
    static String key(String method, String path) {
        return method + " " + path.replaceAll("\\{[^}]*}", "{}");
    }

    /** The pin's lines by key; a malformed line or an unknown stability is refused with its number. */
    static Map<String, Line> parse(String text) {
        Map<String, Line> out = new LinkedHashMap<>();
        int n = 0;
        for (String raw : text.split("\\R")) {
            n++;
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            String[] p = line.split("\\s+");
            if (p.length != 3 || !p[1].startsWith("/") || !STABILITIES.contains(p[2])) {
                throw new IllegalArgumentException("surface-1.0.txt:" + n + ": expected 'METHOD /path stable|preview|console', got '" + line + "'");
            }
            Line l = new Line(p[0], p[1], p[2]);
            if (out.put(l.key(), l) != null) {
                throw new IllegalArgumentException("surface-1.0.txt:" + n + ": " + l.key() + " is listed twice");
            }
        }
        return out;
    }

    /** The pin from the class path; null when the drishti-api artefact on it carries none. */
    static String read(ClassLoader loader) throws IOException {
        try (InputStream in = loader.getResourceAsStream(RESOURCE)) {
            return in == null ? null : new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** What the guard refuses, one line each, sorted: a stable line not served, a served route with no line. */
    static List<String> problems(Map<String, Line> pin, Collection<String> served) {
        Set<String> keys = new TreeSet<>();
        for (String route : served) {
            int sp = route.indexOf(' ');
            keys.add(key(route.substring(0, sp), route.substring(sp + 1)));
        }
        List<String> out = new ArrayList<>();
        for (Line l : pin.values()) {
            if (l.stability().equals("stable") && !keys.contains(l.key())) {
                out.add("REMOVED " + l.method() + " " + l.path() + ": a stable route of API 1.0 is no longer served (removed or renamed): a break, "
                        + "allowed only in 2.0");
            }
        }
        for (String route : new TreeSet<>(served)) {
            int sp = route.indexOf(' ');
            if (!pin.containsKey(key(route.substring(0, sp), route.substring(sp + 1)))) {
                out.add("UNLISTED " + route + ": the server serves a route the published surface does not list: add it with a stability "
                        + "(python tools/api_surface.py --write, then release drishti-api)");
            }
        }
        return out;
    }
}
