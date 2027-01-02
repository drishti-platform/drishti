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

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.genui.GenUiAppFolder;
import com.ash.drishtiplatform.framework.server.genui.GenUiApps;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;

/**
 * Finds a code panel as it is <b>stored</b> (L3 contract 1.0, 4.2 rule 1): the application version the caller may see, its page, the panel by
 * id at the top level, in a group or in a tab, held to the stored form ({@code declaration-1.schema.json} › {@code codePanel}: every key known,
 * every value of its form). Nothing a request says about a declaration, a right, a table or a query is read: only the four names. Every
 * answer is read for the caller from the store; nothing is kept.
 *
 * <p>{@code version} in a body is the version's hash, or a prefix of it of 16 to 60 hexadecimal characters that names exactly one version the
 * caller may see (the contract's version pattern is at most 60 characters; a version hash has 64: addendum A2). A version is offered as
 * follows: an approved one to whom may open it; a draft to its author only; a proposal to its author and the approvers (to review it); a retired
 * one to nobody. A page whose {@code requires} the caller lacks is not offered, nor a page that does not compile for the caller (a function, host
 * kind, library or fragment it uses they may not use): they get the answer of a panel that does not exist. The stored declaration and its hash
 * stay the compile's for everyone.
 */
public final class CodePanels {

    /** The keys of the stored form (Rachana's one list, {@code CodeDeclarations.KEYS}), and those that must be there ({@code on} may be left out). */
    static final Set<String> KEYS = Set.copyOf(com.ash.drishtiplatform.rachana.app.CodeDeclarations.KEYS);
    static final List<String> REQUIRED = com.ash.drishtiplatform.rachana.app.CodeDeclarations.KEYS.stream().filter(k -> !k.equals("on")).toList();
    static final Set<String> STATE_TYPES = Set.of("text", "number", "boolean", "date", "list");
    static final Set<String> DETAIL_TYPES = Set.of("text", "number", "boolean", "date");
    static final Pattern LOCAL = Pattern.compile("[a-z][a-z0-9-]{0,39}");
    static final Pattern ENTRY = Pattern.compile("[a-z][a-zA-Z0-9_-]{0,39}");
    static final Pattern ACTION = Pattern.compile("[a-z][a-z0-9-]*(\\.[a-z][a-z0-9-]*){1,5}");
    static final Pattern BUNDLE = Pattern.compile("sha256:[0-9a-f]{64}");
    static final Pattern PREFIX = Pattern.compile("[0-9a-f]{16,64}");

    /**
     * A code panel found for the caller.
     *
     * @param version     the application version
     * @param ver         the version as the token carries it (its first 32 hexadecimal characters)
     * @param page        the page id
     * @param panel       the stored declaration, as plain values
     * @param declHash    SHA-256 hex of the declaration's canonical JSON (what check_code passed against)
     * @param data        the page's data entries (id → entry)
     * @param stateTypes  each declared state id (in and out) → its type
     * @param appActions  the application's {@code actions:}
     * @param pageState   every state the page and its application declare → its type (what a {@code bind} may carry)
     * @param height      the panel's {@code height} as written (layout, not part of the declaration), or null
     */
    public record Found(GenUiApps.Version version, String ver, String page, Map<String, Object> panel, String declHash, Map<String, Object> data,
            Map<String, String> stateTypes, List<String> appActions, Map<String, String> pageState, Integer height) {

        public String id() {
            return (String) panel.get("id");
        }

        public String bundle() {
            return (String) panel.get("bundle");
        }

        @SuppressWarnings("unchecked")
        public Map<String, String> reads() {
            return (Map<String, String>) panel.get("reads");
        }

        @SuppressWarnings("unchecked")
        public List<String> actions() {
            return (List<String>) panel.get("actions");
        }

        @SuppressWarnings("unchecked")
        public List<String> stateIn() {
            return (List<String>) ((Map<String, Object>) panel.get("state")).get("in");
        }

        @SuppressWarnings("unchecked")
        public List<String> stateOut() {
            return (List<String>) ((Map<String, Object>) panel.get("state")).get("out");
        }

        @SuppressWarnings("unchecked")
        public Map<String, Map<String, String>> emits() {
            return (Map<String, Map<String, String>>) panel.get("emits");
        }

        public boolean approved() {
            return GenUiApps.APPROVED.equals(version.state());
        }
    }

    /**
     * The compile's stored forms of one page's code panels, by panel id ({@code GenUiAppCompiler#declarations}); null when the
     * page does not compile as a page of its application.
     */
    @FunctionalInterface
    public interface Declarations {
        Map<String, Map<String, Object>> of(Map<String, String> files, String pageFile);
    }

    /** Whether a page compiles for one caller ({@code GenUiAppCompiler#page(Principal, Map, String)} not null). */
    @FunctionalInterface
    public interface Compiles {
        boolean test(Principal who, Map<String, String> files, String pageFile);
    }

    /**
     * How a page is judged for its reader.
     *
     * @param seen     what a caller's compile is made with ({@code GenUiVisibility#rachana}): the same instance for every caller refused the same
     *                 names, so an answer is kept per instance
     * @param compiles whether the page compiles for the caller
     */
    public record Readers(java.util.function.Function<Principal, Object> seen, Compiles compiles) {
        public Readers {
            java.util.Objects.requireNonNull(seen, "seen");
            java.util.Objects.requireNonNull(compiles, "compiles");
        }
    }

    private static final int KEPT = 64;

    private final GenUiApps apps;
    private final Declarations declarations;
    private final java.util.function.Supplier<String> stamp;
    /**
     * The compile's answer per version and page, kept under the compile's stamp: the files of a version never change, but the
     * grammar does (modules, their contracts, the Elements manifest), so a new stamp is a new entry. A null answer (the page does not compile) is
     * never kept: it is asked again. Bounded, oldest first.
     */
    private final Map<String, Map<String, Map<String, Object>>> compiled = new LinkedHashMap<>(16, 0.75f, true);

    private final Readers readers;
    /** The pages that compiled per caller's instance (held weakly: a replaced instance drops its answers), keyed as {@link #compiled}; a no is never kept. */
    private final Map<Object, Set<String>> readable = new java.util.WeakHashMap<>();

    /**
     * @param stamp   what the compile depends on besides the files ({@code GenUiAppCompiler#stamp})
     * @param readers how a page is judged for its reader
     */
    public CodePanels(GenUiApps apps, Declarations declarations, java.util.function.Supplier<String> stamp, Readers readers) {
        this.apps = apps;
        this.declarations = declarations;
        this.stamp = stamp == null ? () -> "" : stamp;
        this.readers = java.util.Objects.requireNonNull(readers, "readers");
    }

    /** Whether the page compiles for {@code who}, kept per (version, page, the caller's instance) under the compile's stamp. */
    private boolean readable(Principal who, GenUiApps.Version v, Map<String, String> files, String pageFile) {
        Object seen = readers.seen().apply(who);
        String key = stamp.get() + "\u0000" + v.app() + "\u0000" + v.hash() + "\u0000" + pageFile;
        synchronized (readable) {
            Set<String> yes = readable.get(seen);
            if (yes != null && yes.contains(key)) {
                return true;
            }
        }
        if (!readers.compiles().test(who, files, pageFile)) {
            return false;
        }
        synchronized (readable) {
            Set<String> yes = readable.computeIfAbsent(seen, k -> new java.util.LinkedHashSet<>());
            yes.add(key);
            while (yes.size() > KEPT) {
                yes.remove(yes.iterator().next());
            }
        }
        return true;
    }

    private Map<String, Map<String, Object>> compiled(GenUiApps.Version v, Map<String, String> files, String pageFile) {
        String key = stamp.get() + "\u0000" + v.app() + "\u0000" + v.hash() + "\u0000" + pageFile;
        synchronized (compiled) {
            Map<String, Map<String, Object>> hit = compiled.get(key);
            if (hit != null) {
                return hit;
            }
        }
        Map<String, Map<String, Object>> out = declarations.of(files, pageFile);
        if (out == null) {
            return null;
        }
        synchronized (compiled) {
            compiled.put(key, out);
            while (compiled.size() > KEPT) {
                compiled.remove(compiled.keySet().iterator().next());
            }
        }
        return out;
    }

    /** The panel, when the caller is offered it; empty for anything unknown, unseen or not standing (one answer for all, so nothing leaks). */
    public Optional<Found> find(Principal who, String app, String version, String page, String panel) {
        if (app == null || version == null || page == null || panel == null || !PREFIX.matcher(version).matches() || !LOCAL.matcher(panel).matches()) {
            return Optional.empty();
        }
        List<GenUiApps.Version> hits = new ArrayList<>();
        for (GenUiApps.Version v : apps.versions(who, app)) {
            if (v.hash().startsWith(version)) {
                hits.add(v);
            }
        }
        if (hits.size() != 1) {
            return Optional.empty();
        }
        GenUiApps.Version v = hits.get(0);
        if (!offered(who, v)) {
            return Optional.empty();
        }
        GenUiAppFolder.Page p = v.capability().pages().stream().filter(x -> x.id().equals(page)).findFirst().orElse(null);
        if (p == null || p.requires() != null && !apps.holds(who, p.requires())) {
            return Optional.empty();
        }
        Map<String, String> files = apps.files(v);
        if (!readable(who, v, files, p.file())) {
            return Optional.empty();                                           // a page that does not compile for the caller is not theirs (mount and frame alike)
        }
        Map<?, ?> sutra = map(load(files.get(p.file())));
        if (sutra == null) {
            return Optional.empty();
        }
        Map<?, ?> found = panel(sutra.get("panels"), panel);
        if (found == null || !"code".equals(found.get("kind"))) {
            return Optional.empty();
        }
        Map<String, Map<String, Object>> page0 = compiled(v, files, p.file());       // the stored form is the compile's, never rebuilt here
        Map<String, Object> decl = page0 == null ? null : page0.get(panel);
        if (decl == null || !(decl.get("bundle") instanceof String b) || !BUNDLE.matcher(b).matches()) {
            return Optional.empty();
        }
        Map<String, Object> data = new LinkedHashMap<>();
        if (sutra.get("data") instanceof Map<?, ?> d) {
            d.forEach((k, val) -> data.put(String.valueOf(k), val));
        }
        Map<String, String> reads = castReads(decl);
        for (String entry : reads.values()) {
            if (!(data.get(entry) instanceof Map<?, ?> e) || !(e.get("table") instanceof String)) {
                return Optional.empty();
            }
        }
        Map<?, ?> appDoc = null;
        for (Map.Entry<String, String> f : files.entrySet()) {
            if (f.getKey().endsWith(".app.yaml")) {
                appDoc = map(load(f.getValue()));
            }
        }
        Map<String, String> types = new LinkedHashMap<>();
        @SuppressWarnings("unchecked")
        Map<String, Object> state = (Map<String, Object>) decl.get("state");
        List<String> ids = new ArrayList<>();
        ids.addAll(strings(state.get("in")));
        ids.addAll(strings(state.get("out")));
        for (String id : ids) {
            String t = stateType(sutra, id);
            if (t == null && appDoc != null) {
                t = stateType(appDoc, id);
            }
            if (t == null || !STATE_TYPES.contains(t)) {
                return Optional.empty();
            }
            types.put(id, t);
        }
        List<String> appActions = appDoc == null ? List.of() : strings(appDoc.get("actions"));
        Map<String, String> pageState = new LinkedHashMap<>();
        for (Map<?, ?> doc : appDoc == null ? List.<Map<?, ?>>of(sutra) : List.<Map<?, ?>>of(appDoc, sutra)) {
            if (doc.get("state") instanceof Map<?, ?> st) {
                for (Object k : st.keySet()) {
                    String t = stateType(doc, String.valueOf(k));
                    if (t != null) {
                        pageState.put(String.valueOf(k), t);
                    }
                }
            }
        }
        Integer height = found.get("height") instanceof Integer h && h >= 60 && h <= 2000 ? h : null;
        return Optional.of(new Found(v, v.hash().substring(0, 32), page, decl, hash(decl), data, types, appActions, pageState, height));
    }

    /** See the class comment: what a person may mount. */
    boolean offered(Principal who, GenUiApps.Version v) {
        return switch (v.state()) {
            case GenUiApps.APPROVED -> apps.mayOpen(who, v);
            case GenUiApps.DRAFT -> same(v.author(), who.user());
            case GenUiApps.PROPOSED -> apps.visible(who, v);
            default -> false;
        };
    }

    private static boolean same(String a, String b) {
        return a != null && b != null && a.strip().equalsIgnoreCase(b.strip());
    }

    /** The panel of that id at the top level, in a group's {@code panels} or a tab's; never in an overlay, a flow step or another code panel. */
    static Map<?, ?> panel(Object list, String id) {
        if (!(list instanceof List<?> l)) {
            return null;
        }
        for (Object o : l) {
            if (!(o instanceof Map<?, ?> p)) {
                continue;
            }
            if (id.equals(p.get("id"))) {
                return p;
            }
            if ("code".equals(p.get("kind"))) {
                continue;
            }
            Map<?, ?> in = panel(p.get("panels"), id);
            if (in == null) {
                in = panel(p.get("tabs"), id);
            }
            if (in != null) {
                return in;
            }
        }
        return null;
    }

    /**
     * A declaration a client sends in its stored form (a bundle's publish), or null when it does not stand (a key outside the form is refused,
     * never ignored). A served panel's stored form is never read through here: it is the compile's ({@link Declarations}).
     */
    @SuppressWarnings("unchecked")
    static Map<String, Object> stored(Map<?, ?> p) {
        for (Object k : p.keySet()) {
            if (!(k instanceof String s) || !KEYS.contains(s)) {
                return null;
            }
        }
        for (String k : REQUIRED) {
            if (!p.containsKey(k)) {
                return null;
            }
        }
        if (!(p.get("id") instanceof String id) || !LOCAL.matcher(id).matches() || !"code".equals(p.get("kind"))) {
            return null;
        }
        if (!(p.get("bundle") instanceof String b) || !BUNDLE.matcher(b).matches()) {
            return null;
        }
        if (!text(p.get("why"), 10, 300) || !text(p.get("alt"), 3, 300)) {
            return null;
        }
        if (!(p.get("reads") instanceof Map<?, ?> reads) || reads.size() > 8) {
            return null;
        }
        for (Map.Entry<?, ?> e : reads.entrySet()) {
            if (!(e.getKey() instanceof String k) || !LOCAL.matcher(k).matches() || !(e.getValue() instanceof String v) || !ENTRY.matcher(v).matches()) {
                return null;
            }
        }
        if (!(p.get("state") instanceof Map<?, ?> state) || state.size() != 2 || !ids(state.get("in"), 16) || !ids(state.get("out"), 8)) {
            return null;
        }
        if (!(p.get("emits") instanceof Map<?, ?> emits) || emits.size() > 8) {
            return null;
        }
        for (Map.Entry<?, ?> e : emits.entrySet()) {
            if (!(e.getKey() instanceof String k) || !LOCAL.matcher(k).matches() || !(e.getValue() instanceof Map<?, ?> fields) || fields.size() > 12) {
                return null;
            }
            for (Map.Entry<?, ?> f : fields.entrySet()) {
                if (!(f.getKey() instanceof String fk) || !LOCAL.matcher(fk).matches() || !(f.getValue() instanceof String t) || !DETAIL_TYPES.contains(t)) {
                    return null;
                }
            }
        }
        if (!(p.get("actions") instanceof List<?> actions) || actions.size() > 4 || actions.size() != new java.util.HashSet<>(actions).size()) {
            return null;
        }
        for (Object a : actions) {
            if (!(a instanceof String s) || s.length() > 80 || !ACTION.matcher(s).matches()) {
                return null;
            }
        }
        if (p.containsKey("on")) {
            if (!(p.get("on") instanceof Map<?, ?> on)) {
                return null;
            }
            for (Map.Entry<?, ?> e : on.entrySet()) {
                if (!(e.getKey() instanceof String k) || !LOCAL.matcher(k).matches() || !(e.getValue() instanceof List<?> l) || l.size() > 8
                        || l.stream().anyMatch(x -> !(x instanceof Map<?, ?>))) {
                    return null;
                }
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        p.forEach((k, v) -> out.put((String) k, v));
        return out;
    }

    private static boolean text(Object o, int min, int max) {
        return o instanceof String s && s.codePointCount(0, s.length()) >= min && s.codePointCount(0, s.length()) <= max;
    }

    private static boolean ids(Object o, int max) {
        if (!(o instanceof List<?> l) || l.size() > max || l.size() != new java.util.HashSet<>(l).size()) {
            return false;
        }
        return l.stream().allMatch(x -> x instanceof String s && ENTRY.matcher(s).matches());
    }

    /**
     * SHA-256 hex of the declaration's canonical JSON: Rachana's one writer ({@code CodeDeclarations.hash}, level 1.12, 2.20.6), the same
     * bytes the compiler hashes for approval, without the {@code sha256:} prefix.
     */
    public static String hash(Map<String, Object> decl) {
        return com.ash.drishtiplatform.rachana.app.CodeDeclarations.hash(decl).substring("sha256:".length());
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> castReads(Map<String, Object> decl) {
        return (Map<String, String>) decl.get("reads");
    }

    /** {@code state: { id: { type: t } }} (or {@code id: t}) of a page or an application. */
    private static String stateType(Map<?, ?> doc, String id) {
        if (!(doc.get("state") instanceof Map<?, ?> s)) {
            return null;
        }
        Object d = s.get(id);
        if (d instanceof Map<?, ?> m && m.get("type") instanceof String t) {
            return t;
        }
        return d instanceof String t ? t : null;
    }

    private static List<String> strings(Object o) {
        List<String> out = new ArrayList<>();
        if (o instanceof List<?> l) {
            for (Object x : l) {
                if (x instanceof String s) {
                    out.add(s);
                }
            }
        }
        return out;
    }

    private static Map<?, ?> map(Object o) {
        return o instanceof Map<?, ?> m ? m : null;
    }

    /** YAML under the GenUI reader's limits: no alias, no repeated key, bounded nesting and size. */
    static Object load(String text) {
        if (text == null) {
            return null;
        }
        LoaderOptions o = new LoaderOptions();
        o.setMaxAliasesForCollections(0);
        o.setAllowDuplicateKeys(false);
        o.setNestingDepthLimit(40);
        o.setCodePointLimit(1_000_000);
        try {
            return new Yaml(o).load(text);
        } catch (RuntimeException e) {
            return null;
        }
    }
}
