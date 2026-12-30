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

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * The GenUI layers a site offers ({@code drishti.genui.layers}, design section 2): {@code sutra} (Sutra text, level 1.10, always on: it is the
 * ladder's first rung), {@code elements} (a Sutra panel whose kind is an Elements kind, level 1.11) and {@code code} (a code panel in the sandbox,
 * level 1.12). Default {@code sutra} only. A layer that is off is refused where an application is checked, stored, proposed and approved
 * ({@code RGK-214}), and the tools leave it out of the language card they hand a model. An unknown word stops the start (a defect of the site's
 * settings, never silently ignored).
 *
 * <p>The {@code code} layer needs more than the word: sign-in must be on (four eyes between real people), and its sandbox (a separate site, {@code drishti.genui.sandbox.origin}) must be set and
 * healthy now. Without it a code panel is refused with the sandbox's own reason, never accepted on the word alone.
 *
 * <p>Which layers a Sutra uses is read from its text: the profiles it claims ({@code profiles: [elements]}, {@code [code]}) and the kinds of its
 * panels ({@code el.<name>}, {@code code}), whichever says more, so a claim cannot hide a panel and a panel cannot hide behind a missing claim.
 */
public final class GenUiLayers {

    public static final String SUTRA = "sutra";
    public static final String ELEMENTS = "elements";
    public static final String CODE = "code";
    /** Every layer, lowest first (the ladder's order). */
    public static final List<String> ALL = List.of(SUTRA, ELEMENTS, CODE);

    /** The keys under which a Sutra holds panels (a group's and a tab's panels, a flow's steps and the page's overlays nest the same way). */
    private static final Set<String> PANEL_LISTS = Set.of("panels", "overlays", "steps", "tabs");

    /** The state of the sandbox that runs code panels: {@code ok}, or the reason in a person's words. */
    public record Sandbox(boolean ok, String reason) {
        public static Sandbox none() {
            return new Sandbox(false, "no sandbox site is set (drishti.genui.sandbox.origin)");
        }
    }

    /** The sandbox service's answer for the configured sandbox site (the bridge and frame service provide it). */
    public interface SandboxHealth {
        Sandbox now(String origin);
    }

    private final Set<String> on;
    private final Supplier<Sandbox> sandbox;
    private final BooleanSupplier signIn;

    /** @param setting the words of {@code drishti.genui.layers}; {@code sutra} is always on, whatever the list says */
    public GenUiLayers(Collection<String> setting) {
        this(setting, Sandbox::none, () -> false);
    }

    /**
     * @param setting the words of {@code drishti.genui.layers}
     * @param sandbox the code sandbox's state now, asked at every judgement (a sandbox that goes down refuses the next proposal)
     * @param signIn whether sign-in is on now: without it the person comes from a header that any caller may set, so four eyes on code would
     *     compare names only, and the code layer is refused
     */
    public GenUiLayers(Collection<String> setting, Supplier<Sandbox> sandbox, BooleanSupplier signIn) {
        this.sandbox = sandbox == null ? Sandbox::none : sandbox;
        this.signIn = signIn == null ? () -> false : signIn;
        Set<String> s = new LinkedHashSet<>();
        s.add(SUTRA);
        if (setting != null) {
            for (String w : setting) {
                String x = w == null ? "" : w.strip().toLowerCase(Locale.ROOT);
                if (x.isEmpty()) {
                    continue;
                }
                if (!ALL.contains(x)) {
                    throw new IllegalArgumentException("drishti.genui.layers: unknown layer '" + w + "' (the layers are " + String.join(", ", ALL) + ")");
                }
                s.add(x);
            }
        }
        List<String> ordered = new ArrayList<>(ALL);
        ordered.retainAll(s);
        this.on = Set.copyOf(new LinkedHashSet<>(ordered));
    }

    /** Only {@code sutra}: the shipped default. */
    public static GenUiLayers sutraOnly() {
        return new GenUiLayers(List.of(SUTRA));
    }

    /** The layers that are on, lowest first. */
    public List<String> on() {
        List<String> out = new ArrayList<>(ALL);
        out.retainAll(on);
        return out;
    }

    /** Whether the layer is usable now: switched on, and for {@code code} a healthy sandbox. */
    public boolean allows(String layer) {
        return why(layer) == null;
    }

    /** Why the layer cannot be used now, or null when it can. */
    public String why(String layer) {
        if (!on.contains(layer)) {
            return "the " + layer + " layer is off on this server (drishti.genui.layers: " + String.join(", ", on()) + ")";
        }
        if (CODE.equals(layer)) {
            if (!signIn.getAsBoolean()) {
                return "the code layer needs sign-in (drishti.security.enabled): without it a person is a header name and four eyes cannot be kept";
            }
            Sandbox s;
            try {
                s = sandbox.get();
            } catch (RuntimeException e) {
                s = new Sandbox(false, "the sandbox could not be asked: " + e.getMessage());
            }
            if (s == null || !s.ok()) {
                return "the code layer needs its sandbox, which is not available: " + (s == null || s.reason() == null ? "no answer" : s.reason());
            }
        }
        return null;
    }

    /** The layers {@code used} names that cannot be used here now, lowest first, each with its reason. */
    public Map<String, String> refused(Collection<String> used) {
        Map<String, String> out = new java.util.LinkedHashMap<>();
        for (String l : ALL) {
            String why = used.contains(l) ? why(l) : null;
            if (why != null) {
                out.put(l, why);
            }
        }
        return out;
    }

    /** The layers usable now, lowest first (what a language card may offer). */
    public List<String> usable() {
        List<String> out = new ArrayList<>();
        for (String l : ALL) {
            if (allows(l)) {
                out.add(l);
            }
        }
        return out;
    }

    /** The layers a Sutra (its plain YAML objects) uses, lowest first; {@code sutra} for every Sutra. */
    public static List<String> used(Object root) {
        Set<String> s = new LinkedHashSet<>();
        s.add(SUTRA);
        if (root instanceof Map<?, ?> m) {
            if (m.get("profiles") instanceof List<?> profiles) {
                for (Object p : profiles) {
                    String w = String.valueOf(p).strip();
                    if (ELEMENTS.equals(w) || CODE.equals(w)) {
                        s.add(w);
                    }
                }
            }
            for (Map.Entry<?, ?> e : m.entrySet()) {
                if (PANEL_LISTS.contains(String.valueOf(e.getKey()))) {
                    panels(e.getValue(), s);
                }
            }
        }
        List<String> out = new ArrayList<>(ALL);
        out.retainAll(s);
        return out;
    }

    private static void panels(Object list, Set<String> out) {
        if (!(list instanceof List<?> l)) {
            return;
        }
        for (Object o : l) {
            if (!(o instanceof Map<?, ?> panel)) {
                continue;
            }
            if (panel.get("kind") instanceof String k) {
                if (k.startsWith("el.")) {
                    out.add(ELEMENTS);
                } else if (CODE.equals(k)) {
                    out.add(CODE);
                }
            }
            for (Map.Entry<?, ?> e : panel.entrySet()) {
                if (PANEL_LISTS.contains(String.valueOf(e.getKey()))) {
                    panels(e.getValue(), out);
                } else if ("form".equals(e.getKey()) && e.getValue() instanceof Map<?, ?> form) {
                    panels(form.get("steps"), out);                 // a flow's steps are the form's (flat form.steps, LEVEL 1.10 2.18.5)
                }
            }
        }
    }
}
