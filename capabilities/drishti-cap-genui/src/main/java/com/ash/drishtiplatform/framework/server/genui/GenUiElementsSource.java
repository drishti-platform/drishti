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
package com.ash.drishtiplatform.framework.server.genui;

import com.ash.drishtiplatform.rachana.model.ElementsManifest;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * The one source of the Elements kinds this server offers (review S15 R1 2.1): the kind manifest ({@code drishti_kinds.json} of Drishti Elements,
 * format 1) that {@code drishti.genui.elements.manifest} names, read once at start through Rachana's own reader ({@link ElementsManifest#load}),
 * and held to the site's list {@code drishti.genui.elements.offered}. The compiler of applications ({@link GenUiAppCompiler}) and the tools'
 * {@code search_elements} / {@code get_element} read this one object, so a kind the card offers is a kind that compiles, and a kind the site does
 * not offer does not compile ({@code RCH-2021}).
 *
 * <p>A kind is offered when its manifest says {@code genui: offered} and the site's list, when it lists any, names it. The manifest handed to the
 * compiler keeps the offered kinds and the kinds no Sutra places (those naming {@code use} or slots: the compiler answers them with the Core
 * construct to write, {@code RCH-2161}); every other kind is left out. A manifest that cannot stand stops the start: a defect of the site's
 * settings is never ignored. Immutable; thread-safe.
 */
public final class GenUiElementsSource {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final GenUiElementsSource NONE = new GenUiElementsSource(null, Map.of(), null, List.of());

    private final ElementsManifest manifest;
    private final Map<String, Map<String, Object>> entries;
    private final Path folder;
    private final List<String> offered;

    private GenUiElementsSource(ElementsManifest manifest, Map<String, Map<String, Object>> entries, Path folder, List<String> offered) {
        this.manifest = manifest;
        this.entries = entries;
        this.folder = folder;
        this.offered = offered;
    }

    /** No manifest: the elements layer offers nothing, and an element panel does not compile. */
    public static GenUiElementsSource none() {
        return NONE;
    }

    /**
     * Reads the manifest.
     *
     * @param manifest the {@code drishti_kinds.json} file or its folder; blank: {@link #none()}
     * @param allow    the kinds the site offers; empty: every kind the manifest marks offered
     * @throws IllegalArgumentException a manifest that cannot be read or cannot stand, with the words why
     */
    @SuppressWarnings("unchecked")
    public static GenUiElementsSource read(String manifest, List<String> allow) {
        if (manifest == null || manifest.isBlank()) {
            return NONE;
        }
        Path p = Path.of(manifest.strip()).toAbsolutePath().normalize();
        Path file = Files.isDirectory(p) ? p.resolve(ElementsManifest.FILE) : p;
        Path folder = file.getParent();
        Map<String, Object> doc;
        try {
            doc = JSON.readValue(Files.readString(file), LinkedHashMap.class);
        } catch (IOException | RuntimeException e) {
            throw new IllegalArgumentException("drishti.genui.elements.manifest: " + file + " cannot be read as a kind manifest: " + e.getMessage(), e);
        }
        Set<String> site = new TreeSet<>();
        for (String k : allow == null ? List.<String>of() : allow) {
            if (k != null && !k.isBlank()) {
                site.add(k.strip());
            }
        }
        Map<String, Map<String, Object>> entries = new LinkedHashMap<>();
        List<Object> kept = new ArrayList<>();
        List<String> offered = new ArrayList<>();
        if (doc.get("kinds") instanceof List<?> list) {
            for (Object o : list) {
                if (!(o instanceof Map<?, ?> k) || !(k.get("kind") instanceof String name)) {
                    kept.add(o);                                   // the reader refuses it in words below
                    continue;
                }
                boolean offers = "offered".equals(k.get("genui")) && (site.isEmpty() || site.contains(name));
                boolean unplaced = k.get("use") instanceof String u && !u.isBlank() || k.get("slots") instanceof List<?> s && !s.isEmpty();
                if (offers || unplaced) {
                    kept.add(o);
                }
                if (offers) {
                    entries.put(name, Collections.unmodifiableMap(new LinkedHashMap<>((Map<String, Object>) k)));
                    offered.add(name);
                } else if (unplaced) {
                    entries.put(name, Collections.unmodifiableMap(new LinkedHashMap<>((Map<String, Object>) k)));
                }
            }
        }
        Map<String, Object> held = new LinkedHashMap<>(doc);
        held.put("kinds", kept);
        String heldText;
        try {
            heldText = JSON.writeValueAsString(held);
        } catch (IOException e) {
            throw new IllegalArgumentException("drishti.genui.elements.manifest: " + file + ": " + e.getMessage(), e);
        }
        ElementsManifest m;
        try {
            m = ElementsManifest.load(path -> ElementsManifest.FILE.equals(path) ? heldText : inside(folder, path));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("drishti.genui.elements.manifest: " + file + " cannot stand: " + e.getMessage(), e);
        }
        List<String> compiled = new ArrayList<>();
        for (String k : offered) {
            if (m.kind(k) != null) {
                compiled.add(k);                                    // a kind the reader left out (not stable, open details) is not offered either
            }
        }
        compiled.sort(null);
        entries.keySet().retainAll(new TreeSet<>(m.kinds().keySet()));
        return new GenUiElementsSource(m, Collections.unmodifiableMap(entries), folder, List.copyOf(compiled));
    }

    /** A file of the manifest's folder, never outside it; null when there is none. */
    static String inside(Path folder, String path) {
        if (folder == null || path == null) {
            return null;
        }
        Path f = folder.resolve(path).normalize();
        if (!f.startsWith(folder) || !Files.isRegularFile(f)) {
            return null;
        }
        try {
            return Files.readString(f);
        } catch (IOException e) {
            return null;
        }
    }

    /** The manifest the compiler holds (the offered kinds and the unplaced ones), or null when this server has none. */
    public ElementsManifest manifest() {
        return manifest;
    }

    /** The kinds offered, sorted: each one compiles. */
    public List<String> offered() {
        return offered;
    }

    /** The manifest's own entry of a kind the compiler holds (an offered one, or one no Sutra places), or null. */
    public Map<String, Object> entry(String kind) {
        return kind == null ? null : entries.get(kind);
    }

    /** The folder the manifest was read from (its schema files sit there), or null. */
    public Path folder() {
        return folder;
    }

    /** The Elements release of the manifest, or null with none (part of the compile's stamp). */
    public String elementsVersion() {
        return manifest == null ? null : manifest.elementsVersion();
    }
}
