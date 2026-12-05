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
package com.ash.drishti.packs;

import java.nio.file.Path;
import java.util.Map;

/**
 * A loaded domain pack.
 *
 * @param name pack name ({@code finance})
 * @param version pack version
 * @param title display title
 * @param description one paragraph
 * @param dir the pack's directory
 * @param manifest the parsed {@code pack.yaml}
 */
public record Pack(String name, String version, String title, String description, Path dir, Map<String, Object> manifest) {

    /** The entity kinds this pack owns. */
    @SuppressWarnings("unchecked")
    /** The pack's short code ({@code MKT}): typed alone on the command line it opens the pack's overview; "" when none. */
    public String code() {
        Object c = manifest.get("code");
        return c == null ? "" : String.valueOf(c).trim().toUpperCase(java.util.Locale.ROOT);
    }

    public java.util.List<String> kinds() {
        Object k = manifest.get("kinds");
        return k instanceof java.util.List<?> l ? l.stream().map(String::valueOf).toList() : java.util.List.of();
    }

    /**
     * The packs this one inherits from, in declaration order: {@code extends:} (and the older {@code requires:}, read
     * the same way). Everything a parent brings comes with the child; where two contributions conflict, the more
     * specific one wins: the child over its parents, and the rightmost parent over those to its left.
     */
    public java.util.List<String> parents() {
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
        for (String key : new String[] {"extends", "requires"}) {
            if (manifest.get(key) instanceof java.util.List<?> l) {
                l.forEach(x -> out.add(String.valueOf(x).trim()));
            }
        }
        return java.util.List.copyOf(out);
    }

    /** Same as {@link #parents()}; kept for callers written before inheritance. */
    public java.util.List<String> requires() {
        return parents();
    }

    /**
     * The connector definitions the pack suggests, by name: the {@code connectors:} mapping (a list of names has no
     * definitions to read), with the templates its source modules bring. The template layer of each connector: a site file of the same
     * name is merged over it in memory ({@link ConnectorLayers}); nothing is ever generated from it.
     */
    @SuppressWarnings("unchecked")
    public Map<String, Map<String, Object>> connectorTemplates() {
        Map<String, Map<String, Object>> out = new java.util.LinkedHashMap<>();
        if (manifest.get("connectors") instanceof Map<?, ?> m) {
            m.forEach((k, v) -> out.put(String.valueOf(k), v instanceof Map<?, ?> d ? anchored((Map<String, Object>) d) : Map.of()));
        }
        return out;
    }

    /** The anchor of a file in the pack's own folder, in a connector's settings (the owner's rule: paths anchor to a named root). */
    public static final String PACK_DIR = "${pack.dir}";

    /**
     * A connector the pack declares, with {@code ${pack.dir}} in its settings (a {@code map:} above all) replaced by the pack's absolute folder;
     * where the connector says no {@code map:} and has exactly one kind that the pack's {@code mappings:} names, that map is its {@code map:}.
     * A connector that came from a source module keeps its own anchor ({@code module-dir}).
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> anchored(Map<String, Object> def) {
        if (dir == null || !(def.get("settings") instanceof Map<?, ?> sm) || def.containsKey(com.ash.lake.config.ModuleConnectors.FROM_MODULE)) {
            return def;
        }
        String here = dir.toAbsolutePath().normalize().toString();
        Map<String, Object> settings = new java.util.LinkedHashMap<>();
        ((Map<String, Object>) sm).forEach((k, v) -> settings.put(k, v instanceof String t && t.contains(PACK_DIR) ? t.replace(PACK_DIR, here) : v));
        if (settings.get("map") == null && manifest.get("mappings") instanceof Map<?, ?> maps && def.get("kinds") instanceof java.util.List<?> kinds
                && kinds.size() == 1 && maps.get(String.valueOf(kinds.get(0))) != null) {
            settings.put("map", dir.toAbsolutePath().normalize().resolve(String.valueOf(maps.get(String.valueOf(kinds.get(0))))).normalize().toString());
        }
        Map<String, Object> out = new java.util.LinkedHashMap<>(def);
        out.put("settings", settings);
        return out;
    }

    /** The source module a template of this pack came from ({@code modules/source-<system>/connectors/}), or empty for the pack's own. */
    public java.util.Optional<String> moduleOfConnector(String name) {
        Object m = connectorTemplates().getOrDefault(name, Map.of()).get(com.ash.lake.config.ModuleConnectors.FROM_MODULE);
        return m == null ? java.util.Optional.empty() : java.util.Optional.of(String.valueOf(m));
    }

    /**
     * Every connector the pack names, in order: a {@code connectors:} list, the templates, and the connectors its
     * {@code routes:} send kinds to. These are logical names of site connectors ({@code config/connectors/<name>.yaml}).
     */
    public java.util.List<String> connectorRefs() {
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
        if (manifest.get("connectors") instanceof java.util.List<?> l) {
            l.forEach(x -> out.add(String.valueOf(x).trim()));
        }
        out.addAll(connectorTemplates().keySet());
        if (manifest.get("routes") instanceof Map<?, ?> r) {
            r.values().forEach(v -> out.add(String.valueOf(v).trim()));
        }
        return java.util.List.copyOf(out);
    }

    /** The kind-to-connector routes the pack declares. */
    public Map<String, String> routes() {
        Map<String, String> out = new java.util.LinkedHashMap<>();
        if (manifest.get("routes") instanceof Map<?, ?> r) {
            r.forEach((k, v) -> out.put(String.valueOf(k), String.valueOf(v)));
        }
        return out;
    }

    /** True for a sample pack ({@code sample: true} in {@code pack.yaml}): a demonstration, shown or hidden by {@code drishti.packs.samples}. */
    public boolean sample() {
        return manifest.get("sample") instanceof Boolean b ? b : "true".equalsIgnoreCase(String.valueOf(manifest.get("sample")));
    }

    /**
     * The domain the pack serves ({@code domain:} in {@code pack.yaml}: {@code core}, {@code banking}, {@code economy}); {@code core} when
     * not given. A pack of a domain whose modules are all off is not loaded (docs/architecture/KERNEL_AND_MODULES.md).
     */
    public String domain() {
        Object d = manifest.get("domain");
        return d == null || String.valueOf(d).isBlank() ? "core" : String.valueOf(d).strip().toLowerCase(java.util.Locale.ROOT);
    }

    /** The folders this pack's test data is in ({@code samples:} and {@code cases:}, see {@link com.ash.drishti.api.PackData}); the one accessor of every reader. */
    public com.ash.drishti.api.PackData.Folders data() {
        return dir == null ? new com.ash.drishti.api.PackData.Folders(null, null) : com.ash.drishti.api.PackData.of(dir, manifest);
    }

    /** The sample documents' folder when it is there; empty when the pack has none (an installed module brings no test data). */
    public java.util.Optional<Path> samplesDir() {
        return data().samplesDir();
    }

    /** The Sutra test cases' folder when it is there; empty when the pack has none. */
    public java.util.Optional<Path> casesDir() {
        return data().casesDir();
    }

    public Path resolve(String relative) {
        return dir.resolve(relative).normalize();
    }
}
