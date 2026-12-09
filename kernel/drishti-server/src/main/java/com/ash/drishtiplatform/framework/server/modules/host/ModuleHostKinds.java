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
package com.ash.drishtiplatform.framework.server.modules.host;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A module's host kinds (Rachana language level 1.4, SPEC 2.11.12): the components a module draws itself inside a Sutra ({@code bi.report},
 * {@code bi.designer}), declared in its jars at {@value #RESOURCE} as {@code kinds:}, a list of kind manifests (kind, label, options, events, alt,
 * doc), and joined to the {@code drishti} profile while the module is loaded ({@code Profile.Builder.hostKind(HostKind.of(manifest))}).
 */
final class ModuleHostKinds {

    /** Where a module declares its host kinds. */
    static final String RESOURCE = "META-INF/drishti/host-kinds.yaml";

    private ModuleHostKinds() {}

    /** The kind manifests of the file ({@code kinds:}); none when it lists none. */
    @SuppressWarnings("unchecked")
    static List<Map<String, Object>> read(InputStream in) {
        Object doc;
        try (in) {
            doc = new org.yaml.snakeyaml.Yaml(new org.yaml.snakeyaml.constructor.SafeConstructor(new org.yaml.snakeyaml.LoaderOptions())).load(in);
        } catch (IOException e) {
            throw new UncheckedIOException(RESOURCE + " does not read", e);
        }
        if (doc == null) {
            return List.of();
        }
        if (!(doc instanceof Map<?, ?> m) || !(m.get("kinds") instanceof List<?> kinds)) {
            throw new IllegalArgumentException(RESOURCE + " is a mapping with kinds: (a list of kind manifests)");
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object k : kinds) {
            if (!(k instanceof Map<?, ?>)) {
                throw new IllegalArgumentException(RESOURCE + ": each kind is a mapping (kind, label, options, events, alt, doc)");
            }
            out.add((Map<String, Object>) k);
        }
        return out;
    }

    /** Joins the module's declared host kinds to Rachana while it is loaded; the returned action takes them out. No file: nothing joins. */
    static Runnable register(String moduleId, ClassLoader loader) {
        InputStream in = loader == null ? null : loader.getResourceAsStream(RESOURCE);
        if (in == null) {
            return null;
        }
        return com.ash.drishtiplatform.framework.rachana.DrishtiRachana.addHostKinds(moduleId, read(in));
    }
}
