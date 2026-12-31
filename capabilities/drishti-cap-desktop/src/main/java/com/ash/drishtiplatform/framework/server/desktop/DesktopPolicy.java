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
package com.ash.drishtiplatform.framework.server.desktop;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.kernel.preview.DesktopSource;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.data.DataViewService;
import com.ash.drishtiplatform.framework.server.edition.EditionCommands;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.security.TokenFilter;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Who may ask for desktop data and what a grant may hold (browser analytics, the policy): the caller (a person's console session only), the
 * three locks (the site switch, the steward's list of kinds, a contract's {@code desktop: never} for a kind or a column, which no list
 * overrides), the person's view of each kind (entitlements, edition, mnemonic switch) and the columns (known, not kept on the server, not
 * masked for the person). Each check refuses in words ({@link DesktopRefusal}); the first that fails wins, in the order of the design.
 */
public final class DesktopPolicy {

    /** The header the console sets on a desktop call it forwards from a person's own page: {@code console}; anything else is refused. */
    public static final String SURFACE_HEADER = "X-Drishti-Surface";
    /** The one surface allowed. */
    public static final String CONSOLE = "console";

    private final DesktopSettings settings;
    private final Entitlements entitlements;
    private final EditionCommands edition;
    private final DataViewService data;

    public DesktopPolicy(DesktopSettings settings, Entitlements entitlements, EditionCommands edition, DataViewService data) {
        this.settings = settings;
        this.entitlements = entitlements;
        this.edition = edition;
        this.data = data;
    }

    /** The settings. */
    public DesktopSettings settings() {
        return settings;
    }

    /**
     * Check 1: a person signed in to the console. API tokens (their door is Data out, Arrow Flight), embedded views, calls another node
     * forwarded, service identities and every surface other than the console's own page (a GenUI board, the sandbox site, generated code)
     * are refused, the channel named.
     */
    public void requireConsoleSession(HttpServletRequest request, Principal p) {
        String channel = null;
        if (p == null || p.user() == null || p.user().isBlank()) {
            throw new DesktopRefusal(401, DesktopRefusal.SESSION, "Desktop analysis needs a person signed in to the console");
        }
        if (p.embedApp() != null) {
            channel = "an embedded view (" + p.embedApp() + ")";
        } else if (request != null && request.getAttribute(TokenFilter.NET_PEER_ATTRIBUTE) != null) {
            channel = "a call another node forwarded";
        } else if (request != null && request.getAttribute(TokenFilter.GRANT_ATTRIBUTE) != null) {
            channel = "an API token (programs read data through Data out, Arrow Flight)";
        } else if (p.user().startsWith("node:") || Entitlements.SERVICE.equals(p.user())) {
            channel = "a service identity";
        } else {
            String surface = request == null ? null : request.getHeader(SURFACE_HEADER);
            if (surface == null || surface.isBlank()) {
                channel = "a caller that is not the console's own page";
            } else if (!CONSOLE.equals(surface.strip())) {
                channel = "the surface '" + oneWord(surface) + "' (GenUI boards, the sandbox site and generated code cannot ask)";
            }
        }
        if (channel != null) {
            throw new DesktopRefusal(403, DesktopRefusal.SESSION, "Desktop analysis is for a person signed in to the console; "
                    + channel + " cannot ask for desktop data");
        }
    }

    private static String oneWord(String s) {
        String t = s.strip().replaceAll("[^A-Za-z0-9._-]", "?");
        return t.length() > 40 ? t.substring(0, 40) : t;
    }

    /** Check 2, lock 1: off, every route answers 404. */
    public void requireOn() {
        if (!settings.enabled()) {
            throw DesktopRefusal.notFound();
        }
    }

    /**
     * Check 3: the source is open to the person: every kind it reads is shown by the edition, its mnemonic is on, its pack active and the
     * person's roles open it (a row rule does not hide it: the source applies the rule to every row).
     */
    public boolean visible(Principal p, DesktopSource s) {
        List<String> kinds = s.kinds();
        if (kinds == null || kinds.isEmpty()) {
            return false;
        }
        for (String k : allKinds(s)) {
            try {
                entitlements.requireOpenKind(p, k);
            } catch (DrishtiException e) {
                return false;
            }
            if (!edition.kindShown(k)) {
                return false;
            }
        }
        return true;
    }

    /** The kinds whose data the source sends: {@link DesktopSource#kinds()} and {@link DesktopSource#attributeKinds()}, each once. */
    static Set<String> allKinds(DesktopSource s) {
        Set<String> all = new java.util.LinkedHashSet<>(s.kinds());
        List<String> attributes = s.attributeKinds();
        if (attributes != null) {
            all.addAll(attributes);
        }
        return all;
    }

    /**
     * For an attribute kind (its columns ride beside the source's own), the locks that follow its data wherever it goes: its contract's
     * {@code desktop: never} on the whole kind, internal only, and the person's row rule on it (the source cannot apply a rule to a joined
     * kind exactly as the kernel does, so a limited person is refused in the limited view's words). The steward's list names the kinds a
     * source reads ({@link DesktopSource#kinds()}).
     */
    public Optional<DesktopRefusal> attributeRefusal(Principal p, DesktopSource s, Set<String> internal) {
        List<String> attributes = s.attributeKinds();
        if (attributes == null) {
            return Optional.empty();
        }
        for (String k : attributes) {
            if (data.desktopRule(k).kind() || internal.contains(k)) {
                return Optional.of(new DesktopRefusal(403, DesktopRefusal.KIND, k + " may not be analysed on the desktop here"));
            }
            if (p != null && (entitlements.rowRule(p, k).isPresent() || entitlements.limitedReader(p, k))) {
                return Optional.of(new DesktopRefusal(403, DesktopRefusal.KIND, Entitlements.limitedWords(k)));
            }
        }
        return Optional.empty();
    }

    /**
     * Check 4 for this person: {@link #kindRefusal(DesktopSource)}, then a module source's row-rule lock, then the attribute kinds' locks.
     * A module's source says it applies a person's row rules, and the kernel cannot check that; until a source can declare it and prove it
     * by a test, a person limited on any kind a module source reads (a row rule, a limited role, node grants short of every node) is refused
     * in the limited view's words. The built-in {@code kind:} source applies a row rule itself on the server, row by row; a person limited
     * otherwise (node grants) is refused there too, since a grant would let them compute over rows the limit keeps from them.
     */
    public Optional<DesktopRefusal> kindRefusal(Principal p, DesktopSource s) {
        Optional<DesktopRefusal> r = kindRefusal(s);
        if (r.isPresent()) {
            return r;
        }
        if (p != null) {
            boolean module = s.id() == null || !s.id().startsWith(KindDesktopSource.PREFIX);
            for (String k : s.kinds()) {
                boolean rule = entitlements.rowRule(p, k).isPresent();
                // a module source: any limit at all; the built-in source applies a row rule, but not node grants short of every node
                if (module && (rule || entitlements.limitedReader(p, k)) || !module && !rule && entitlements.limitedReader(p, k)) {
                    return Optional.of(new DesktopRefusal(403, DesktopRefusal.KIND, Entitlements.limitedWords(k)));
                }
            }
        }
        return attributeRefusal(p, s, internalKinds());
    }

    private Set<String> internalKinds() {
        Set<String> internal = new HashSet<>();
        data.datasets().forEach(d -> {
            if (d.internalOnly()) {
                internal.add(d.kind());
            }
        });
        return internal;
    }

    /**
     * Check 4, locks 2 and 3, for every kind the source reads, a module's source too: the first kind refused, in words. A kind marked
     * internal only (its sources' terms restrict reuse) is never copied to a desktop, whatever the list says.
     */
    public Optional<DesktopRefusal> kindRefusal(DesktopSource s) {
        Set<String> internal = internalKinds();
        for (String k : s.kinds()) {
            if (!settings.kinds().contains(k) || data.desktopRule(k).kind() || internal.contains(k)) {
                return Optional.of(new DesktopRefusal(403, DesktopRefusal.KIND, k + " may not be analysed on the desktop here"));
            }
        }
        return Optional.empty();
    }

    /** Whether a kind the source reads keeps this column on the server ({@code desktop: never} in its contract). */
    private boolean never(DesktopSource s, DesktopSource.Column c) {
        if (c.never()) {
            return true;
        }
        for (String k : allKinds(s)) {                                    // an attribute kind's never column too
            if (data.desktopRule(k).never(c.name())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Check 5: each column asked exists, is not kept on the server and is not masked for the person (a mask that applies to some rows only
     * refuses the column too). Every refusal, in the order asked.
     */
    public List<DesktopRefusal> columnRefusals(Principal p, DesktopSource s, List<String> asked, List<DesktopSource.Column> columns) {
        Map<String, DesktopSource.Column> byName = new LinkedHashMap<>();
        columns.forEach(c -> byName.putIfAbsent(c.name(), c));
        List<DesktopRefusal> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        if (asked.isEmpty()) {
            out.add(new DesktopRefusal(400, DesktopRefusal.ASK, "Name the columns to analyse: nothing is sent that was not asked for"));
        }
        for (String name : asked) {
            if (name == null || name.isBlank() || !seen.add(name)) {
                out.add(new DesktopRefusal(400, DesktopRefusal.ASK, "Each column is named once: '" + name + "'"));
                continue;
            }
            DesktopSource.Column c = byName.get(name);
            if (c == null) {
                out.add(new DesktopRefusal(400, DesktopRefusal.COLUMN, s.id() + " has no column '" + name + "'"));
            } else if (never(s, c)) {
                out.add(new DesktopRefusal(403, DesktopRefusal.COLUMN, name + " may not leave the server: its contract says desktop: never"));
            } else if (c.masked() || entitlements.masked(p, name)) {
                out.add(new DesktopRefusal(403, DesktopRefusal.MASKED, name + " is masked for you"));
            }
        }
        return out;
    }

    /** The columns this person could be granted now (none kept on the server, none masked): what the policy route lists. */
    public List<DesktopSource.Column> grantable(Principal p, DesktopSource s) {
        return s.columns(p).stream().filter(c -> !never(s, c) && !c.masked() && !entitlements.masked(p, c.name())).toList();
    }
}
