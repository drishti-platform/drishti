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
package com.ash.drishtiplatform.framework.server.genui.sandbox;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The settings of the code sandbox (L3 contract 1.0, section 8), read once at start and held to their ranges. Nothing here is per person.
 *
 * @param layers          the words of {@code drishti.genui.layers}
 * @param origin          {@code drishti.genui.sandbox.origin}, normalised ({@code scheme://host[:port]}), or empty
 * @param consoleOrigins  {@code drishti.genui.sandbox.console.origin}, normalised, in the order written
 * @param tokenTtl        seconds a frame token lives (10–300)
 * @param confirmTtl      seconds a confirmation lives (15–300)
 * @param harness         harness mode (test builds only)
 * @param production      the site is production ({@code drishti.profile} production or prod, or the Spring profile prod or production)
 * @param browsers        the supported browsers, family → lowest major
 * @param panelsPerPage   code panels a page may hold (1–3)
 * @param bundleMaxBytes  the largest bundle (4 096–262 144)
 * @param nodes           the renderer's node limit (100–5 000)
 * @param startMs         ms the frame waits for hello and ready (1 000–10 000)
 * @param heightMax       the frame's tallest height (120–2 000)
 * @param readsPerMinute  bridge reads per person, application, version and panel a minute (10–600)
 * @param requestsPerMinute bridge requests per person, application, version and panel a minute (1–30)
 */
public record SandboxSettings(List<String> layers, String origin, List<String> consoleOrigins, int tokenTtl, int confirmTtl, boolean harness, boolean production,
        Map<String, Integer> browsers, int panelsPerPage, int bundleMaxBytes, int nodes, int startMs, int heightMax, int readsPerMinute, int requestsPerMinute) {

    /** The contract this server speaks. */
    public static final String CONTRACT = "1.0";

    public SandboxSettings {
        layers = List.copyOf(layers);
        consoleOrigins = List.copyOf(consoleOrigins);
        browsers = Map.copyOf(browsers);
    }

    /** Reads the raw settings; a value outside its range is held to the range (the start-up line says so through {@link #problems()} only for origins). */
    public static SandboxSettings of(List<String> layers, String origin, String consoleOrigins, int tokenTtl, int confirmTtl, boolean harness, boolean production,
            String browsers, int panelsPerPage, int bundleMaxBytes, int nodes, int startMs, int heightMax, int readsPerMinute, int requestsPerMinute) {
        List<String> words = new ArrayList<>();
        for (String w : layers == null ? List.<String>of() : layers) {
            if (w != null && !w.isBlank()) {
                words.add(w.strip().toLowerCase(Locale.ROOT));
            }
        }
        List<String> consoles = new ArrayList<>();
        for (String c : (consoleOrigins == null ? "" : consoleOrigins).split(",")) {
            if (!c.isBlank()) {
                consoles.add(normal(c.strip()));
            }
        }
        return new SandboxSettings(words, origin == null || origin.isBlank() ? "" : normal(origin.strip()), consoles, clamp(tokenTtl, 10, 300), clamp(confirmTtl, 15, 300),
                harness, production, browsers(browsers), clamp(panelsPerPage, 1, 3), clamp(bundleMaxBytes, 4096, 262_144), clamp(nodes, 100, 5000), clamp(startMs, 1000, 10_000),
                clamp(heightMax, 120, 2000), clamp(readsPerMinute, 10, 600), clamp(requestsPerMinute, 1, 30));
    }

    /** The shipped defaults with the two origins given (tests and tools). */
    public static SandboxSettings defaults(List<String> layers, String origin, String consoleOrigins) {
        return of(layers, origin, consoleOrigins, 60, 60, false, false, "chromium>=156,firefox>=157", 3, 262_144, 5000, 3000, 480, 120, 6);
    }

    static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /** {@code chromium>=156,firefox>=157}: only the two families of the contract; anything else is left out. */
    static Map<String, Integer> browsers(String text) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (String part : (text == null ? "" : text).split(",")) {
            String p = part.strip().toLowerCase(Locale.ROOT);
            int at = p.indexOf(">=");
            if (at <= 0) {
                continue;
            }
            String family = p.substring(0, at).strip();
            if (!family.equals("chromium") && !family.equals("firefox")) {
                continue;
            }
            try {
                out.put(family, Integer.parseInt(p.substring(at + 2).strip()));
            } catch (NumberFormatException e) {
                // left out: a family with no number is not supported
            }
        }
        return out;
    }

    /** {@code scheme://host[:port]} in lower case, or the text as written when it is not an origin (then {@link #problems()} names it). */
    static String normal(String text) {
        try {
            URI u = new URI(text);
            if (u.getScheme() == null || u.getHost() == null) {
                return text;
            }
            String path = u.getRawPath();
            if (path != null && !path.isEmpty() && !path.equals("/") || u.getRawQuery() != null || u.getRawFragment() != null || u.getRawUserInfo() != null) {
                return text;
            }
            return u.getScheme().toLowerCase(Locale.ROOT) + "://" + u.getHost().toLowerCase(Locale.ROOT) + (u.getPort() >= 0 ? ":" + u.getPort() : "");
        } catch (java.net.URISyntaxException e) {
            return text;
        }
    }

    /** The host of a normalised origin, or null. */
    static String host(String origin) {
        try {
            return new URI(origin).getHost();
        } catch (java.net.URISyntaxException | RuntimeException e) {
            return null;
        }
    }

    /** Whether the text is a usable origin: https with a host, or http on a loopback address (development only); no path. */
    static boolean usable(String origin) {
        if (origin == null || origin.isEmpty() || !origin.equals(normal(origin))) {
            return false;
        }
        URI u;
        try {
            u = new URI(origin);
        } catch (java.net.URISyntaxException e) {
            return false;
        }
        String path = u.getRawPath();
        if (u.getHost() == null || path != null && !path.isEmpty() || u.getRawQuery() != null || u.getRawFragment() != null || u.getRawUserInfo() != null) {
            return false;                                       // normal() leaves a text it cannot read as an origin as written: refuse it here
        }
        if ("https".equals(u.getScheme())) {
            return true;
        }
        return "http".equals(u.getScheme()) && loopback(u.getHost());
    }

    /**
     * Whether the host is a loopback address, read as an address and never resolved: {@code localhost}, an IPv4
     * literal {@code 127.a.b.c} of four numbers 0..255, or {@code ::1}; a name such as {@code 127.evil.com} is not.
     */
    static boolean loopback(String host) {
        if (host == null) {
            return false;
        }
        if (host.equals("localhost") || host.equals("[::1]") || host.equals("::1")) {
            return true;
        }
        java.util.regex.Matcher m = IPV4.matcher(host);
        if (!m.matches() || !m.group(1).equals("127")) {
            return false;
        }
        for (int i = 1; i <= 4; i++) {
            if (Integer.parseInt(m.group(i)) > 255) {
                return false;
            }
        }
        return true;
    }

    private static final java.util.regex.Pattern IPV4 = java.util.regex.Pattern.compile("(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})");

    /**
     * What stops the code layer before any request (contract 4.5), in a person's words, first problem first; empty when the settings stand.
     * The Elements files are judged apart ({@link SandboxFiles}).
     */
    public List<String> problems() {
        List<String> out = new ArrayList<>();
        if (!layers.contains("code")) {
            out.add("the code layer is off (drishti.genui.layers)");
        }
        if (origin.isEmpty()) {
            out.add("no sandbox origin is set (drishti.genui.sandbox.origin)");
            return out;
        }
        if (!usable(origin)) {
            out.add("the sandbox origin is not https://host[:port] without a path (http only on a loopback address)");
        }
        if (consoleOrigins.isEmpty()) {
            out.add("drishti.genui.sandbox.console.origin is not set");
        }
        String sh = host(origin);
        for (String c : consoleOrigins) {
            if (!usable(c)) {
                out.add("the console origin " + c + " is not https://host[:port] without a path");
                continue;
            }
            if (c.equals(origin)) {
                out.add("the sandbox origin is one of the console origins: it must be another site");
                continue;
            }
            String ch = host(c);
            if (sh != null && ch != null && (sh.equals(ch) || sh.endsWith("." + ch) || ch.endsWith("." + sh))) {
                out.add("the sandbox host and the console host " + ch + " are the same host or one is a sub-domain of the other");
            }
        }
        if (harness && production) {
            out.add("harness mode is on and the site is marked production");
        }
        if (browsers.isEmpty()) {
            out.add("no supported browser is listed (drishti.genui.code.browsers)");
        }
        return out;
    }
}
