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
package com.ash.drishtiplatform.framework.server.quality;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * The site's changes to the shipped rules (docs/guides/DATA_QUALITY.md, section 2): one file per pack, {@code <quality dir>/config/<pack>.yaml},
 * read when it changes; the pack's own files are never written. Per kind: {@code owner:} (who an issue of the kind goes to) and
 * {@code rules: {<rule name>: {on-fail: hold, tolerance: 0.01, enabled: false}}}.
 * <pre>
 * kinds:
 *   trade:
 *     owner: raj
 *     rules:
 *       unique:TRADE_ID: { on-fail: hold }
 *       row-count:announced: { on-fail: hold, tolerance: 0.001 }
 *       required:TRANSIT: { enabled: false }
 * </pre>
 */
public final class QualityOverrides {

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,63}");
    private final Path dir;
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

    private record Cached(long modified, JsonNode doc) {}

    public QualityOverrides(Path dir) {
        this.dir = dir.toAbsolutePath().normalize();
    }

    /** The override file of a pack (it may not exist). */
    public Path file(String pack) {
        if (!NAME.matcher(pack).matches()) {
            throw new IllegalArgumentException("not a pack name: " + pack);
        }
        return dir.resolve("config").resolve(pack + ".yaml");
    }

    /** The site's changes to the rules of a kind, by rule name. */
    public Map<String, RuleCompiler.Change> changes(String pack, String kind) {
        Map<String, RuleCompiler.Change> out = new LinkedHashMap<>();
        doc(pack).path("kinds").path(kind).path("rules").properties().forEach(e -> {
            JsonNode r = e.getValue();
            String of = r.hasNonNull("on-fail") ? r.get("on-fail").asText() : null;
            Double tol = r.hasNonNull("tolerance") ? tolerance(r.get("tolerance").asText()) : null;
            boolean off = r.has("enabled") && !r.get("enabled").asBoolean(true);
            out.put(e.getKey(), new RuleCompiler.Change(of, tol, off));
        });
        return out;
    }

    /** The issue owner the site names for a kind, or null. */
    public String owner(String pack, String kind) {
        JsonNode o = doc(pack).path("kinds").path(kind).path("owner");
        return o.isTextual() && !o.asText().isBlank() ? o.asText().strip() : null;
    }

    private JsonNode doc(String pack) {
        Path f;
        try {
            f = file(pack);
        } catch (IllegalArgumentException e) {
            return YAML.createObjectNode();
        }
        try {
            if (!Files.isRegularFile(f)) {
                cache.remove(pack);
                return YAML.createObjectNode();
            }
            long m = Files.getLastModifiedTime(f).toMillis();
            Cached c = cache.get(pack);
            if (c != null && c.modified == m) {
                return c.doc;
            }
            JsonNode n = YAML.readTree(Files.readAllBytes(f));
            JsonNode doc = n == null ? YAML.createObjectNode() : n;
            cache.put(pack, new Cached(m, doc));
            return doc;
        } catch (IOException e) {
            org.slf4j.LoggerFactory.getLogger(QualityOverrides.class).warn("the data quality override {} could not be read: {}", f, e.getMessage());
            return YAML.createObjectNode();
        }
    }

    private static Double tolerance(String s) {
        String t = s.strip();
        try {
            double v = Double.parseDouble(t.endsWith("%") ? t.substring(0, t.length() - 1).strip() : t);
            return t.endsWith("%") ? v / 100 : v;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
