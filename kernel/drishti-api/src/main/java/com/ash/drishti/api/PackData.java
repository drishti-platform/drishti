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
package com.ash.drishti.api;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;

/**
 * Where a pack's test data is: the one rule every reader follows (R6, "data out of packs"). A pack holds declarations only; its sample
 * documents and its Sutra test cases live in the module's own {@code testdata/<pack>/} folder, which {@code pack.yaml} names with an
 * anchored path ({@code samples: ${module.dir}/testdata/<pack>/samples}, {@code cases: ${module.dir}/testdata/<pack>/cases}) and which is never
 * packed into a {@code .dmod}. A pack outside a module (a site's own, {@code examples/packs}, what the pack wizard writes) may name its
 * folders the same way ({@code ${pack.dir}/...}) or leave them to the default {@code <pack>/samples} and {@code <pack>/tests}.
 * The Python twin is {@code tools/resolved.py} ({@code samples} and {@code cases} of each pack).
 * Stateless and thread-safe.
 */
public final class PackData {

    /** The anchor of the module's folder in a pack's {@code samples:} and {@code cases:}. */
    public static final String MODULE_DIR = "${module.dir}";
    /** The anchor of the pack's own folder (a pack outside a module). */
    public static final String PACK_DIR = "${pack.dir}";
    /** The key naming the sample documents' folder. */
    public static final String SAMPLES_KEY = "samples";
    /** The key naming the Sutra test cases' folder. */
    public static final String CASES_KEY = "cases";
    /** The file that marks a module's folder. */
    public static final String MODULE_FILE = "module.yaml";

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());

    private PackData() {
    }

    /** The two folders of one pack, absolute and normalised; either is {@code null} when the pack has none to name. They may not exist (an install). */
    public record Folders(Path samples, Path cases) {

        /** The sample documents' folder when it is there. */
        public Optional<Path> samplesDir() {
            return samples != null && Files.isDirectory(samples) ? Optional.of(samples) : Optional.empty();
        }

        /** The Sutra test cases' folder when it is there. */
        public Optional<Path> casesDir() {
            return cases != null && Files.isDirectory(cases) ? Optional.of(cases) : Optional.empty();
        }
    }

    /**
     * The module folder a pack is in ({@code <module>/packs/<pack>} with a {@code module.yaml} in {@code <module>}), or empty for a pack
     * that is not in a module.
     */
    public static Optional<Path> moduleDir(Path packDir) {
        if (packDir == null) {
            return Optional.empty();
        }
        Path pack = packDir.toAbsolutePath().normalize();
        Path packs = pack.getParent();
        Path module = packs == null ? null : packs.getParent();
        if (packs != null && module != null && "packs".equals(String.valueOf(packs.getFileName())) && Files.isRegularFile(module.resolve(MODULE_FILE))) {
            return Optional.of(module);
        }
        return Optional.empty();
    }

    /** The pack names a pack's {@code pack.yaml} lists under {@code extends:} (and the older {@code requires:}), in order; none when unreadable. */
    public static java.util.List<String> parents(Path packDir) {
        Path manifest = packDir.resolve("pack.yaml");
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
        if (Files.isRegularFile(manifest)) {
            try {
                Map<String, Object> m = YAML.readValue(Files.readAllBytes(manifest), new TypeReference<Map<String, Object>>() {});
                for (String key : new String[] {"extends", "requires"}) {
                    if (m != null && m.get(key) instanceof java.util.List<?> l) {
                        l.forEach(x -> out.add(String.valueOf(x).trim()));
                    }
                }
            } catch (IOException e) {
                // an unreadable manifest has no parents; the loader says why
            }
        }
        return java.util.List.copyOf(out);
    }

    /** The folders of the pack whose {@code pack.yaml} is read from its folder; none for a folder without one the defaults. */
    public static Folders read(Path packDir) {
        Path manifest = packDir.resolve("pack.yaml");
        if (!Files.isRegularFile(manifest)) {
            return of(packDir, Map.of());                       // a folder with no pack.yaml (a fixture): the defaults of a pack outside a module
        }
        try {
            Map<String, Object> m = YAML.readValue(Files.readAllBytes(manifest), new TypeReference<Map<String, Object>>() {});
            return of(packDir, m == null ? Map.of() : m);
        } catch (IOException | IllegalStateException e) {
            return new Folders(null, null);                      // an unreadable manifest names nothing; the loader says why
        }
    }

    /**
     * The folders a pack's manifest names. In a module a pack names both or none (no default folder inside a pack: one way); outside a module
     * the default is {@code <pack>/samples} and {@code <pack>/tests}. A value is anchored ({@code ${module.dir}}, {@code ${pack.dir}}) or
     * absolute.
     *
     * @throws IllegalStateException when a value is a bare relative path, or {@code ${module.dir}} is used outside a module
     */
    public static Folders of(Path packDir, Map<String, Object> manifest) {
        Path pack = packDir.toAbsolutePath().normalize();
        Optional<Path> module = moduleDir(pack);
        return new Folders(one(pack, module, manifest.get(SAMPLES_KEY), SAMPLES_KEY, "samples"), one(pack, module, manifest.get(CASES_KEY), CASES_KEY, "tests"));
    }

    private static Path one(Path pack, Optional<Path> module, Object declared, String key, String legacy) {
        if (declared == null || String.valueOf(declared).isBlank()) {
            return module.isPresent() ? null : pack.resolve(legacy).normalize();
        }
        String v = String.valueOf(declared).strip();
        if (v.contains(MODULE_DIR)) {
            if (module.isEmpty()) {
                throw new IllegalStateException(pack.getFileName() + "/pack.yaml: " + key + ": uses " + MODULE_DIR + " but the pack is not in a module");
            }
            v = v.replace(MODULE_DIR, module.get().toString());
        }
        v = v.replace(PACK_DIR, pack.toString());
        Path p = Path.of(v);
        if (!p.isAbsolute()) {
            if (module.isPresent()) {
                throw new IllegalStateException(pack.getFileName() + "/pack.yaml: " + key + ": '" + declared + "' is a bare relative path; anchor it with "
                        + MODULE_DIR + "/testdata/" + pack.getFileName() + "/" + legacyName(key));
            }
            p = pack.resolve(p);
        }
        return p.normalize();
    }

    private static String legacyName(String key) {
        return SAMPLES_KEY.equals(key) ? "samples" : "cases";
    }
}
