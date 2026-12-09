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
package com.ash.drishtiplatform.framework.server.links;

import com.ash.drishtiplatform.framework.common.LiveSettings;
import com.ash.drishtiplatform.framework.graph.ReferenceCatalog;
import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import com.ash.drishtiplatform.framework.net.config.HostAddress;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.security.PackAccess;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.SortedSet;
import java.util.TreeSet;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.Environment;

/**
 * Where a record of a kind opens (GenUI entity links, PROTOCOL 4.1): the ONE source of every entity address outside the console's own routes.
 * The address is never written in code. It is the setting {@code drishti.links.entity} (a template of {@code {base}}, {@code {kind}} and
 * {@code {id}} only, default {@code {base}/v/{kind}/{id}}) over {@code drishti.links.base}, the console's public address. The base is checked
 * by the real-IP rule: a loopback or wildcard host (localhost, 127.0.0.1, 0.0.0.0) is refused; when the setting is empty the address is this
 * machine's primary IPv4 address on the console's port ({@code drishti.links.console-port}, default 17480). The kinds are the catalogue's
 * ({@code drishti.graph.fields}, the id patterns, the packs' owned kinds) that THIS reader may open; a kind the reader may not open is absent
 * from the map and has no {@code ref} on a column ("absent, not forbidden"). Follows the settings while the server runs ({@link LiveSettings}).
 *
 * <p>A kind may open in another system: {@code drishti.links.kinds.<kind>} is an address template ({@code {base}}, {@code {kind}} and
 * {@code {id}} only; it begins with {@code {base}}, {@code http://} or {@code https://}, and holds {@code {id}}) that overrides
 * {@code drishti.links.entity} for that kind. It is applied HERE, in the one place that builds the map, so every producer of a link (pages, grid
 * cells, GenUI boards, exports, Help, agents) that reads the published map follows it. A bad template stops the server at start.
 */
public final class EntityLinks implements LiveSettings {

    /** The default template (the console's entity page route, a setting's default, not a literal of any page). */
    public static final String DEFAULT_ENTITY = "{base}/v/{kind}/{id}";

    /** A column's {@code ref}: the kind its values name and, for a label column, the sibling column that holds the id (null: the column itself). */
    public record Ref(String kind, String id) {}

    private record State(String template, String base, Map<String, String> kinds) {}

    private final ReferenceCatalog catalogue;
    private final java.util.function.BiPredicate<Principal, String> mayOpen;
    private final java.util.function.Supplier<java.util.Set<String>> owned;
    private volatile State state;

    public EntityLinks(Environment env, ReferenceCatalog catalogue, Entitlements entitlements, PackAccess packs) {
        this(env, catalogue, entitlements::mayOpen, packs::ownedKinds);
    }

    /** {@code mayOpen}: whether a reader may open records of a kind; {@code owned}: the kinds the loaded packs own (besides the catalogue's). */
    public EntityLinks(Environment env, ReferenceCatalog catalogue, java.util.function.BiPredicate<Principal, String> mayOpen,
            java.util.function.Supplier<java.util.Set<String>> owned) {
        this.catalogue = catalogue;
        this.mayOpen = mayOpen;
        this.owned = owned;
        this.state = of(env);
    }

    @Override
    public Runnable prepare(Environment candidate) {
        State next = of(candidate);
        return () -> state = next;
    }

    static State of(Environment env) {
        String template = env.getProperty("drishti.links.entity", DEFAULT_ENTITY).strip();
        if (template.isEmpty()) {
            template = DEFAULT_ENTITY;
        }
        checkTemplate(template);
        Map<String, String> kinds = new java.util.TreeMap<>();
        Binder.get(env).bind("drishti.links.kinds", Bindable.mapOf(String.class, String.class)).orElse(Map.of()).forEach((k, v) -> {
            String t = v == null ? "" : v.strip();
            if (!t.isEmpty()) {
                checkKindTemplate(k, t);
                kinds.put(k, t);
            }
        });
        String base = env.getProperty("drishti.links.base", "").strip();
        if (base.isEmpty()) {
            int port = env.getProperty("drishti.links.console-port", Integer.class, 17480);
            base = HostAddress.primary().map(h -> "http://" + h + ":" + port).orElse("");
        }
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        if (!base.isEmpty()) {
            Optional<String> bad = HostAddress.urlProblem(base);
            if (bad.isPresent() || HostAddress.loopbackUrl(base)) {
                throw new IllegalStateException("drishti.links.base '" + base + "' is not a real address: " + bad.orElse("a loopback or wildcard host (localhost, 127.0.0.1, 0.0.0.0)")
                        + ". Fix: set drishti.links.base (DRISHTI_LINKS_BASE) to the console's address as other machines reach it, such as http://10.20.4.17:17480");
            }
        }
        return new State(template, base, Map.copyOf(kinds));
    }

    /** The template grammar is tiny: it begins with {base}; only {base}, {kind} and {id} may be in braces. */
    static void checkTemplate(String t) {
        if (!t.startsWith("{base}")) {
            throw new IllegalStateException("drishti.links.entity '" + t + "' must begin with {base}");
        }
        String rest = t.replace("{base}", "").replace("{kind}", "").replace("{id}", "");
        if (rest.contains("{") || rest.contains("}")) {
            throw new IllegalStateException("drishti.links.entity '" + t + "' may hold only {base}, {kind} and {id} in braces");
        }
        if (!t.contains("{id}")) {
            throw new IllegalStateException("drishti.links.entity '" + t + "' must hold {id}");
        }
    }

    /**
     * A per-kind template (drishti.links.kinds.&lt;kind&gt;): http(s) only, so it begins with {base} (itself http or https) or http:// or https://;
     * only {base}, {kind} and {id} in braces; it holds {id}; a loopback or wildcard host is refused (a link that opens only on the server is no link).
     */
    static void checkKindTemplate(String kind, String t) {
        String key = "drishti.links.kinds." + kind;
        if (!(t.startsWith("{base}") || t.startsWith("http://") || t.startsWith("https://")) || t.chars().anyMatch(Character::isWhitespace)) {
            throw new IllegalStateException(key + " '" + t + "' must be an http or https address (it begins with {base}, http:// or https://, with no spaces). "
                    + "Fix: for example https://trading.example.com/deal/{id}");
        }
        String rest = t.replace("{base}", "").replace("{kind}", "").replace("{id}", "");
        if (rest.contains("{") || rest.contains("}")) {
            throw new IllegalStateException(key + " '" + t + "' may hold only {base}, {kind} and {id} in braces");
        }
        if (!t.contains("{id}")) {
            throw new IllegalStateException(key + " '" + t + "' must hold {id}");
        }
        if (!t.startsWith("{base}") && HostAddress.loopbackUrl(t.replace("{kind}", "k").replace("{id}", "i"))) {
            throw new IllegalStateException(key + " '" + t + "' names a loopback or wildcard host (localhost, 127.0.0.1, 0.0.0.0): use the address other machines reach");
        }
    }

    /** Whether links are configured here (a real base address is known). */
    public boolean ready() {
        return !state.base().isEmpty();
    }

    /** The kinds this reader may open, sorted. */
    public SortedSet<String> kinds(Principal who) {
        SortedSet<String> all = new TreeSet<>(catalogue.kinds());
        all.addAll(owned.get());
        all.removeIf(k -> !mayOpen.test(who, k));
        return all;
    }

    /** The {@code ref} of a column of a table of {@code tableKind} for this reader; empty when the column names no kind or the reader may not open it. */
    public Optional<Ref> refOf(Principal who, String column, String tableKind) {
        if (!ready()) {
            return Optional.empty();
        }
        return catalogue.kindOfField(column, tableKind).filter(k -> mayOpen.test(who, k)).map(k -> new Ref(k, null));
    }

    /** Whether this reader may open records of the kind through the map. */
    public boolean opens(Principal who, String kind) {
        return ready() && kind != null && mayOpen.test(who, kind);
    }

    /** The link map's source (ProtocolHost.links): {@code {base, kinds: {kind: {address, title}}, signIn}} of this reader's kinds. */
    public Map<String, Object> map(Object caller) {
        State s = state;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("base", s.base());
        Map<String, Object> kinds = new LinkedHashMap<>();
        if (caller instanceof Principal who) {
            for (String k : kinds(who)) {
                Map<String, Object> e = new LinkedHashMap<>();
                e.put("address", s.kinds().getOrDefault(k, s.template()).replace("{kind}", k));   // the one place a per-kind target applies
                e.put("title", title(k));
                kinds.put(k, e);
            }
        }
        out.put("signIn", Map.of("how", "page"));
        out.put("kinds", kinds);
        return out;
    }

    private static String title(String kind) {
        String t = kind.replace('-', ' ').replace('_', ' ');
        return t.isEmpty() ? kind : t.substring(0, 1).toUpperCase(Locale.ROOT) + t.substring(1);
    }
}
