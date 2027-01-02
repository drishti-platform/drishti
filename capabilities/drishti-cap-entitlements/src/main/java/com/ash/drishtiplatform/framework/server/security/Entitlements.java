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
package com.ash.drishtiplatform.framework.server.security;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.engine.command.Suggestion;
import com.ash.drishtiplatform.rachana.view.PanelData;
import com.ash.drishtiplatform.rachana.view.ViewModel;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * What a principal may see. Denied entities are refused with 403; links to them stay visible but
 * disabled, with the reason, so people learn what exists without seeing it (the MAYA rule: visible, not
 * hidden).
 *
 * <p>Field masks: for roles without {@code raw}, every field named in {@code drishti.security.redact} reads
 * {@link DataNode#MASK} wherever the caller can see or infer its value. This class is the one place that decides what is
 * masked ({@link #redactor}); every path that serves documents or values computed from them (raw JSON, search, CSV,
 * compare, history, Calc columns, pivots, views and their panel records, live streams, monitors, Studio previews, Impact,
 * the type-ahead, alerts) applies that same function to the documents before it reads them, so a masked field shows as the
 * mask and cannot be probed by a condition, an ordering or a type-ahead match.
 */
public final class Entitlements {

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(Entitlements.class);
    /** The unreadable row rules already named in the log, each once. */
    private static final java.util.Set<String> UNREADABLE = java.util.concurrent.ConcurrentHashMap.newKeySet();
    public static final String DENIED = "no access";
    /** The actions of a page's keys that refuse a person with a row rule on its kind. */
    private static final java.util.Set<String> NOT_WITH_A_LIMITED_VIEW = java.util.Set.of("raw", "impact");
    /** A link's badge, and a panel's note, when an administrator turned the command off (Admin → Functions). */
    public static final String INACTIVE = "not active";
    public static final String INACTIVE_PANEL = "not active (turned off by an administrator)";
    private final SecurityProperties props;
    private final PackAccess packs;
    private final RoleCatalog roles;

    public Entitlements(SecurityProperties props, PackAccess packs, RoleCatalog roles) {
        this.props = props;
        this.packs = packs;
        this.roles = roles;
    }

    private volatile com.ash.drishtiplatform.framework.registry.AccessRegistry modules;

    /** The registry that decides which modules a person is entitled to (i9f module model, section 3.2); none: every module is open. */
    public void modules(com.ash.drishtiplatform.framework.registry.AccessRegistry registry) {
        this.modules = registry;
    }

    private volatile java.util.function.BiPredicate<Principal, String> nodeLimits;

    /**
     * Whether a person's node grants limit what they see of a kind: true when an engine that reads the kind gives them grants that are not
     * every node (the engine host registers it; none: no engine, so no grants). Set once, from KernelEngines' constructor: there is one engine
     * host per server, so one writer; a second call replaces the first (last writer wins).
     */
    public void nodeLimits(java.util.function.BiPredicate<Principal, String> limits) {
        this.nodeLimits = limits;
    }

    /**
     * The one definition of a reader who does not see the whole kind: a row rule on it ({@link #rowRule}), every role that opens it limited
     * ({@link #limited}), or node grants that are not every node on an engine reading it. Such a reader is given no figure computed over the
     * kind's every row (data quality's counts, an issue's failing count, sample keys).
     */
    public boolean limitedReader(Principal p, String kind) {
        if (rowRule(p, kind).isPresent() || limited(p, kind)) {
            return true;
        }
        java.util.function.BiPredicate<Principal, String> n = nodeLimits;
        return n != null && p != null && n.test(p, kind);
    }

    /**
     * The person as the access registry asks about them: the one place a {@link com.ash.drishtiplatform.framework.registry.Subject} is made. An administrator
     * is one by role, never through an embedded application's token; the groups are not known on the server ({@code Principal} has none).
     */
    public com.ash.drishtiplatform.framework.registry.Subject subject(Principal p) {
        return new com.ash.drishtiplatform.framework.registry.Subject(p.user(), java.util.Set.of(), java.util.Set.copyOf(p.roles()), isAdmin(p) && p.embedApp() == null);
    }

    /** The person is entitled to the module (a Home that needs it, a card, a menu): the registry decides; sign-in or modules off: yes. */
    public boolean mayModule(Principal p, String module) {
        com.ash.drishtiplatform.framework.registry.AccessRegistry r = modules;
        return r == null || r.moduleAllowed(subject(p), module);
    }

    /** The person is entitled to the module that lists the pack (a pack of no module: always): the pack lists and the console parts follow it. */
    public boolean mayPack(Principal p, String pack) {
        com.ash.drishtiplatform.framework.registry.AccessRegistry r = modules;
        return r == null || r.moduleOfPack(pack).map(m -> r.moduleAllowed(subject(p), m)).orElse(true);
    }

    /**
     * The person is entitled to the module that brings the kind's pack (a kind of the core or of no module: always): what decides whether a
     * name that carries the kind (a Sutra in the catalogue, its source) may be told to them at all.
     */
    public boolean mayKindModule(Principal p, String kind) {
        return moduleAllows(p, kind);
    }

    /** The person is entitled to the module that brings the kind's pack (a kind of the core or of no module: always). */
    private boolean moduleAllows(Principal p, String kind) {
        com.ash.drishtiplatform.framework.registry.AccessRegistry r = modules;
        String pack = r == null ? null : packs.ownerOf(kind);
        if (pack == null) {
            return true;
        }
        return r.moduleOfPack(pack).map(m -> r.moduleAllowed(subject(p), m)).orElse(true);
    }

    /**
     * Whether the person may open the kind without limit: their roles allow it, its pack is active for them and no row rule of theirs limits it
     * ({@link #limited}). This is the question of every way that does not apply row rules itself, and so the one gate in front of them
     * (KERNEL_AND_MODULES.md section 19.10): a way nobody thought of refuses such a person, it never shows them a record outside their rule.
     * Only a way that applies the rule to each record, or that tells nothing of any record, asks {@link #mayOpenKind}.
     */
    public boolean mayOpen(Principal p, String kind) {
        return mayOpenKind(p, kind) && !limited(p, kind);
    }

    /**
     * The user's roles allow the kind, and the kind's pack is active for the user: they see the kind, though perhaps only part of its records
     * ({@link #rowRule}). For the ways that apply the row rule to every record they read, and for what names a kind and no record.
     */
    public boolean mayOpenKind(Principal p, String kind) {
        return packs.kindAllowed(p.user(), kind) && roleAllows(p, kind) && moduleAllows(p, kind);
    }

    /**
     * Whether a row rule limits the person to part of the kind's records: every role of theirs that opens the kind declares one. Read from the
     * role settings alone (no attribute, no predicate, no record), since every way out asks it for everyone.
     */
    public boolean limited(Principal p, String kind) {
        if (p == null || !props.enabled()) {
            return false;
        }
        Map<String, SecurityProperties.Role> configured = roles.configured();
        boolean ruled = false;
        for (String held : p.roles()) {
            SecurityProperties.Role r = configured.get(held);
            if (r == null || !(r.kinds().contains("*") || r.kinds().contains(kind))) {
                continue;
            }
            String rule = r.rows().get(kind);
            if (rule == null || rule.isBlank()) {
                return false;                                  // this role opens every record of the kind
            }
            ruled = true;
        }
        return ruled && !isAdmin(p);
    }

    private boolean roleAllows(Principal p, String kind) {
        if (!props.enabled() || p.roles().contains("*")) {
            return true;
        }
        for (String r : p.roles()) {
            if (roles.find(r).map(role -> role.mayOpen(kind)).orElse(false)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Delivery check for a share or mention: the role opens the kind and the kind's pack is <em>assigned</em> to the user
     * (it may be switched off by the user: the recipient is still told, and the page offers to switch it on).
     */
    public boolean mayReach(Principal p, String kind) {
        return packs.kindAssigned(p.user(), kind) && roleAllows(p, kind) && moduleAllows(p, kind) && !limited(p, kind);
    }

    /** The reason {@link #mayReach} or {@link #mayOpen} fails, as a short code: ok, no-access (role), no-pack (not assigned), pack-off. */
    public String reachState(Principal p, String kind) {
        if (packs.commandOff(kind)) {
            return "command-off";
        }
        if (!roleAllows(p, kind) || !moduleAllows(p, kind) || limited(p, kind)) {
            return "no-access";
        }
        if (!packs.kindAssigned(p.user(), kind)) {
            return "no-pack";
        }
        return packs.kindAllowed(p.user(), kind) ? "ok" : "pack-off";
    }

    /** Roles with {@code collaborate}: share, comment and mention. */
    public boolean mayCollaborate(Principal p) {
        return has(p, com.ash.drishtiplatform.framework.identity.RoleDefinition::collaborate);
    }

    /**
     * The write-back {@code edit} power (ADMIN_GUIDE.md › The design and its reasons, section 12): without it every page reads as today. Like {@code compliance}, the
     * all-roles grant {@code *} does not imply it; with sign-in off it is held, as every power is.
     */
    public boolean mayEdit(Principal p) {
        return !props.enabled() || p.roles().stream().map(roles::find).anyMatch(r -> r.isPresent() && r.get().edit());
    }

    /** {@code 403} without the {@code edit} power. */
    public void requireEdit(Principal p) {
        if (!mayEdit(p)) {
            throw new DrishtiException(ErrorCode.FORBIDDEN, p.user() + " does not hold the edit power (Admin -> Roles)");
        }
    }

    /** Roles with {@code compliance}: holds, exports, reading any share. */
    public boolean mayCompliance(Principal p) {
        return props.enabled() ? p.roles().stream().map(roles::find).anyMatch(r -> r.isPresent() && r.get().compliance())
                : true;
    }

    /** Holds, exports and verification need the {@code compliance} power: {@code 403} otherwise (an administrator is not enough). */
    public void requireCompliance(Principal p) {
        if (!mayCompliance(p)) {
            throw new DrishtiException(ErrorCode.FORBIDDEN, p.user() + " does not hold the compliance power");
        }
    }

    /** True when the principal sees every field (no masks): used to decide whether text spans are scrubbed. */
    public boolean raw(Principal p) {
        return !masks(p);
    }

    /**
     * True when the principal holds the raw power (a role with {@code raw}, not through an embedded app), whatever
     * {@code drishti.security.redact} names. What a column a table or a dataset declares {@code masked} is decided by: such a column is
     * masked for everyone without the raw power, even in an installation that masks no field of its own (a declared mask never silently
     * stops applying).
     */
    public boolean rawPower(Principal p) {
        return p.embedApp() == null && has(p, com.ash.drishtiplatform.framework.identity.RoleDefinition::raw);
    }

    /**
     * The values of the document's masked fields that must not be typed into free text: the {@code mask-copies} rules,
     * whatever {@code mask-copies} says (collaboration always scrubs). Empty when nothing is masked.
     */
    public List<String> maskedValues(DataNode doc) {
        return props.redact().isEmpty() ? List.of() : copies(doc);
    }

    /** {@code 403} unless the person may open the kind without limit ({@link #mayOpen}); a person with a row rule on it is told so in words. */
    public void requireOpen(Principal p, String kind) {
        requireOpenKind(p, kind);
        if (limited(p, kind)) {
            throw limitedRefusal(kind);
        }
    }

    /**
     * What a person with a row rule on the kind reads where a way does not apply it. About the kind only: the words are the same for a record they
     * may see, one they may not and one that does not exist.
     */
    public static DrishtiException limitedRefusal(String kind) {
        return new DrishtiException(ErrorCode.FORBIDDEN, limitedWords(kind));
    }

    /** The words of {@link #limitedRefusal}. */
    public static String limitedWords(String kind) {
        return "your view of " + kind + " records is limited to some of them, and this is not available with a limited view; "
                + "use the record's page, search or the lists, which show what you may see";
    }

    /** Why {@link #mayOpen} says no, in words: the limited view's own, else that they may not open the kind. */
    public String refusal(Principal p, String kind) {
        return limited(p, kind) ? limitedWords(kind) : DENIED + ": you may not open " + kind + " entities";
    }

    /** {@code 403} unless the person may open the kind, limited or not ({@link #mayOpenKind}): for a way that applies the row rule itself. */
    public void requireOpenKind(Principal p, String kind) {
        String gone = packs.removedOwner(kind);
        if (gone != null) {
            throw new DrishtiException(ErrorCode.NO_SOURCE_FOR_KIND, "pack removed: '" + gone + "' provided " + kind
                    + " entities and was unloaded; its views are unavailable until it is loaded again");
        }
        requireActive(kind);
        if (!mayOpenKind(p, kind)) {
            throw new DrishtiException(ErrorCode.FORBIDDEN, p.user() + " may not open " + kind + " entities");
        }
    }

    /** {@code 403 DRS-1016} when an administrator turned the kind's command off, whoever asks; {@code 503 DRS-1037} while its pack is suspended. */
    public void requireActive(String kind) {
        if (packs.commandOff(kind)) {
            throw packs.commands().refusal(kind);
        }
        packs.requireServing(kind);                 // 503 DRS-1037 while the kind's pack is suspended (docs/architecture/LIFECYCLE.md)
    }

    private boolean has(Principal p, java.util.function.Predicate<com.ash.drishtiplatform.framework.identity.RoleDefinition> test) {
        if (!props.enabled() || p.roles().contains("*")) {
            return true;
        }
        return p.roles().stream().map(roles::find).anyMatch(r -> r.isPresent() && test.test(r.get()));
    }

    /** The console's own identity, used only to verify sign-ins. */
    public static final String SERVICE = "service";

    /**
     * The person's row rule on a kind (KERNEL_AND_MODULES.md section 19.10): the rules their configured roles declare for it ({@code rows:}), any of
     * them passing, with {@code $user.<attribute>} read from the person; empty when they see every record they may open (an administrator,
     * sign-in off, or one of their roles that opens the kind declares no rule for it). Row rules restrict record views (lists, blotters,
     * search, FORM, Raw JSON); aggregates (VaR, BI totals) keep their own scope model.
     *
     * <p>A rule that is not a row predicate lets no record through: what is wrong with it is the administrator's, so it goes to the log with the role
     * and the kind, never into an answer to the person.
     */
    public java.util.Optional<com.ash.drishtiplatform.framework.engine.source.RowPredicate> rowRule(Principal p, String kind) {
        if (p == null || !props.enabled() || isAdmin(p)) {
            return java.util.Optional.empty();
        }
        return rowRule(roles.configured(), p.roles(), kind, attributes.apply(p));
    }

    /** The row rule the roles give on a kind (see {@link #rowRule(Principal, String)}), the person's attributes given. */
    static java.util.Optional<com.ash.drishtiplatform.framework.engine.source.RowPredicate> rowRule(Map<String, SecurityProperties.Role> roles, List<String> held,
            String kind, Map<String, List<Object>> attributes) {
        List<String> rules = new java.util.ArrayList<>();
        for (String role : held) {
            SecurityProperties.Role r = roles.get(role);
            if (r == null || !(r.kinds().contains("*") || r.kinds().contains(kind))) {
                continue;
            }
            String rule = r.rows().get(kind);
            if (rule == null || rule.isBlank()) {
                return java.util.Optional.empty();             // this role opens every record of the kind
            }
            rules.add("(" + rule.strip() + ")");
        }
        if (rules.isEmpty()) {
            return java.util.Optional.empty();
        }
        try {
            return java.util.Optional.of(com.ash.drishtiplatform.framework.engine.source.RowPredicate.parse(String.join(" or ", rules), attributes));
        } catch (IllegalArgumentException e) {
            return java.util.Optional.of(readable(rules, kind, held, attributes));
        }
    }

    /** The rules that can be read, when one cannot: they still show their records, the other shows none. */
    private static com.ash.drishtiplatform.framework.engine.source.RowPredicate readable(List<String> rules, String kind, List<String> held,
            Map<String, List<Object>> attributes) {
        List<String> good = new java.util.ArrayList<>();
        for (String rule : rules) {
            try {
                com.ash.drishtiplatform.framework.engine.source.RowPredicate.parse(rule, attributes);
                good.add(rule);
            } catch (IllegalArgumentException e) {
                if (UNREADABLE.size() < 1_000 && UNREADABLE.add(kind + " " + rule)) {
                    LOG.error("the row rule on {} of one of the roles {} cannot be read, so it shows no record: {}", kind, held, e.getMessage());
                }
            }
        }
        return com.ash.drishtiplatform.framework.engine.source.RowPredicate.parse(good.isEmpty() ? "1 = 0" : String.join(" or ", good), attributes);
    }

    /** Whether the person may see this record of the kind under their row rule. */
    public boolean mayView(Principal p, String kind, DataNode record) {
        return rowRule(p, kind).map(r -> r.test(record)).orElse(true);
    }

    /**
     * Whether the person may change, through write-back, a record of this trading system ({@code edit-systems:} of their configured roles;
     * a person none of whose roles lists systems may change any; an administrator may change any).
     */
    public boolean mayEditSystem(Principal p, String system) {
        if (p == null || !props.enabled() || isAdmin(p) || system == null || system.isBlank()) {
            return true;
        }
        return mayEditSystem(roles.configured(), p.roles(), system);
    }

    /** Whether the roles may change a record of the system (see {@link #mayEditSystem(Principal, String)}). */
    static boolean mayEditSystem(Map<String, SecurityProperties.Role> roles, List<String> held, String system) {
        boolean listed = false;
        for (String role : held) {
            SecurityProperties.Role r = roles.get(role);
            if (r != null && !r.editSystems().isEmpty()) {
                listed = true;
                if (r.editSystems().contains(system)) {
                    return true;
                }
            }
        }
        return !listed;
    }

    public boolean isAdmin(Principal p) {
        return has(p, com.ash.drishtiplatform.framework.identity.RoleDefinition::admin);
    }

    public void requireAdmin(Principal p) {
        if (!isAdmin(p)) {
            throw new DrishtiException(ErrorCode.FORBIDDEN, p.user() + " is not an administrator");
        }
    }

    /**
     * A module permission ({@code var:system-baskets}, docs/architecture/KERNEL_AND_MODULES.md section 19.8): held by a role that lists it in
     * {@code permissions}, and by every administrator; with sign-in off, by everyone (as every power is).
     */
    public boolean holds(Principal p, String permission) {
        return has(p, r -> r.holds(permission));
    }

    /** {@code 403} without the module permission, naming it. */
    public void requirePermission(Principal p, String permission) {
        if (!holds(p, permission)) {
            throw new DrishtiException(ErrorCode.FORBIDDEN, p.user() + " does not hold the permission " + permission
                    + " (Admin -> Roles: a role with it)");
        }
    }

    public void requireService(Principal p) {
        if (props.enabled() && !p.roles().contains(SERVICE)) {
            throw new DrishtiException(ErrorCode.FORBIDDEN, "sign-in is verified by the console only");
        }
    }

    public boolean mayAuthor(Principal p) {
        return has(p, com.ash.drishtiplatform.framework.identity.RoleDefinition::author);
    }

    /** Calc (Python in the browser): roles with {@code calc}. What the code reads is still checked call by call. */
    public boolean mayCalc(Principal p) {
        return has(p, com.ash.drishtiplatform.framework.identity.RoleDefinition::calc);
    }

    public void requireCalc(Principal p) {
        if (!mayCalc(p)) {
            throw new DrishtiException(ErrorCode.FORBIDDEN, p.user() + " may not use Calc: ask an administrator for a role with calc");
        }
    }

    /**
     * Layout mode and personal layouts: roles with {@code layout}, which every role has unless configured with
     * {@code layout: false} (the built-in viewer).
     */
    public boolean mayLayout(Principal p) {
        return has(p, com.ash.drishtiplatform.framework.identity.RoleDefinition::layout);
    }

    public void requireLayout(Principal p) {
        if (!mayLayout(p)) {
            throw new DrishtiException(ErrorCode.FORBIDDEN, p.user() + " may not customise layouts: ask an administrator for a role with layout");
        }
    }

    /** Approvers review proposed Sutras: roles with {@code approve}, and admins. */
    public boolean mayApprove(Principal p) {
        return has(p, com.ash.drishtiplatform.framework.identity.RoleDefinition::approve) || has(p, com.ash.drishtiplatform.framework.identity.RoleDefinition::admin);
    }

    public DataNode redact(Principal p, DataNode data) {
        return redactor(p).apply(data);
    }

    /** True when the field of this name is masked for the principal (the same rule {@link #redactor} applies to a document's field). */
    public boolean masked(Principal p, String field) {
        return masks(p) && masked(field, field);
    }

    /** True when the field is one of those {@code redact} names, whoever asks (an administrator previewing what a user without raw sees). */
    public boolean redactNames(String field) {
        return masked(field, field);
    }

    /** True when the principal sees some fields masked: a role without {@code raw} while {@code redact} names fields. */
    public boolean masks(Principal p) {
        return !props.redact().isEmpty() && (p.embedApp() != null || !has(p, com.ash.drishtiplatform.framework.identity.RoleDefinition::raw));
    }

    /**
     * The principal's field masks as a function on documents: the identity when nothing is masked for them, else a copy of
     * the document with every field named in {@code redact} (at any depth) replaced by {@link DataNode#masked()}.
     */
    /**
     * True when masking this person's rows changes values inside unmasked fields too ({@code drishti.security.mask-copies}: a masked value
     * copied into another field is masked there), so a reader that leaves masked columns out is not enough and the rows must be masked one by one.
     */
    public boolean masksValues(Principal p) {
        return masks(p) && props.maskCopies();
    }

    /**
     * What a row rule may know of a person ({@code user.name}, {@code user.roles}, {@code user.desk}, {@code user.desks}, {@code user.email});
     * set once at start from the user directory (SecurityConfiguration). Until then: the name and the roles.
     */
    private volatile java.util.function.Function<Principal, Map<String, List<Object>>> attributes = p -> Map.of("name", List.of(p.user()),
            "roles", List.copyOf(p.roles()));

    /** Sets how a person's attributes are found (once, at start). */
    public void attributes(java.util.function.Function<Principal, Map<String, List<Object>>> f) {
        this.attributes = f;
    }

    /**
     * The person as the view pipeline sees them, one per request (multi-user isolation: passed with each call, never kept shared): their
     * id, roles, attributes, whether nothing is masked for them, their masks and the kinds they may open.
     */
    public com.ash.drishtiplatform.framework.engine.ViewerContext viewer(Principal p) {
        return new com.ash.drishtiplatform.framework.engine.ViewerContext(p.user(), java.util.Set.copyOf(p.roles()), attributes.apply(p), rawPower(p), redactor(p),
                k -> mayOpen(p, k), (k, doc) -> mayView(p, k, doc), permission -> denied(p, permission)).limited(k -> mayOpenKind(p, k) && limited(p, k));
    }

    /** The same viewer for a page request: what its address asks of the page (chrome, overlay, {@code args.<id>}) travels with them (level 1.4). */
    public com.ash.drishtiplatform.framework.engine.ViewerContext viewer(Principal p, jakarta.servlet.http.HttpServletRequest request) {
        return viewer(p).withAsk(com.ash.drishtiplatform.framework.engine.rachana.PageAsk.of(request.getParameterMap()));
    }

    /**
     * Drishti's answer to a Sutra's {@code requires: <permission>} for this person (Rachana's {@code Masker.denied}, language level 1.4): null when
     * they hold it (a role lists it, an administrator, sign-in off); the words why not when some role grants it (what needs it is drawn disabled
     * with them); {@code ""} when no role grants it at all (nobody could ask for it: what needs it is left out).
     */
    public String denied(Principal p, String permission) {
        if (holds(p, permission)) {
            return null;
        }
        boolean granted = roles.all().stream().anyMatch(r -> r.holds(permission));
        return granted ? "Needs the permission " + permission + ": ask an administrator for a role with it (Admin -> Roles)" : "";
    }

    public UnaryOperator<DataNode> redactor(Principal p) {
        return masks(p) ? this::mask : UnaryOperator.identity();
    }

    private DataNode mask(DataNode doc) {
        List<String> secrets = props.maskCopies() ? copies(doc) : List.of();
        return mask(doc, "", secrets);
    }

    private DataNode mask(DataNode n, String path, List<String> secrets) {
        if (n instanceof DataNode.Obj o) {
            Map<String, DataNode> out = new LinkedHashMap<>();
            o.fields().forEach((k, v) -> {
                String at = path.isEmpty() ? k : path + "." + k;
                out.put(k, masked(k, at) ? DataNode.masked() : mask(v, at, secrets));
            });
            return new DataNode.Obj(out);
        }
        if (n instanceof DataNode.Arr a) {
            return new DataNode.Arr(a.elements().stream().map(e -> mask(e, path, secrets)).toList());
        }
        if (!secrets.isEmpty() && n instanceof DataNode.Val v && v.value() instanceof String text) {
            String out = text;
            for (String secret : secrets) {
                out = out.replace(secret, DataNode.MASK);
            }
            return out.equals(text) ? n : new DataNode.Val(out);
        }
        return n;
    }

    /** A field is masked by its name, or by the end of its path when a {@code redact} entry has dots, in any naming convention. */
    private boolean masked(String name, String path) {
        return matches(props.redact(), name, path);
    }

    /**
     * True when one of the {@code redact} entries names this field: by its name, or by the end of its path when the entry has
     * dots. Names match in any case and convention ({@code counterpartyId}, {@code COUNTERPARTY_ID} and {@code counterparty-id}
     * are the same field), so a mask written before the 2.3.0 UPPER_SNAKE rename still masks the renamed field: a mask never
     * stops masking because the data's names changed convention.
     */
    public static boolean matches(List<String> redact, String name, String path) {
        if (redact.isEmpty()) {
            return false;
        }
        if (redact.contains(name)) {
            return true;
        }
        String n = canonical(name);
        String at = null;
        for (String entry : redact) {
            if (entry.indexOf('.') > 0) {
                at = at == null ? canonicalPath(path) : at;
                String e = canonicalPath(entry);
                if (at.equals(e) || at.endsWith("." + e)) {
                    return true;
                }
            } else if (canonical(entry).equals(n)) {
                return true;
            }
        }
        return false;
    }

    /** A field name without case or separators: {@code COUNTERPARTY_ID}, {@code counterpartyId} and {@code counterparty-id} read {@code counterpartyid}. */
    public static String canonical(String name) {
        StringBuilder b = new StringBuilder(name.length());
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c != '_' && c != '-' && c != ' ') {
                b.append(Character.toLowerCase(c));
            }
        }
        return b.toString();
    }

    private static String canonicalPath(String path) {
        StringBuilder b = new StringBuilder(path.length());
        for (String part : path.split("\\.", -1)) {
            b.append(b.isEmpty() ? "" : ".").append(canonical(part));
        }
        return b.toString();
    }

    /**
     * The values of the masked fields of one document that may be copied into its other text (S2-11, {@code mask-copies}): text
     * of at least {@code mask-copies-min-length} characters, numbers of four digits or more as text, longest first; none when the
     * document has more than {@code mask-copies-max-nodes} nodes. At most {@code mask-copies-max-values} are kept.
     */
    private List<String> copies(DataNode doc) {
        java.util.Set<String> found = new java.util.TreeSet<>();
        int[] budget = {props.maskCopiesMaxNodes()};
        if (!collect(doc, "", false, found, budget)) {
            return List.of();
        }
        return found.stream().sorted(java.util.Comparator.comparingInt(String::length).reversed().thenComparing(java.util.Comparator.naturalOrder()))
                .limit(props.maskCopiesMaxValues()).toList();
    }

    /** False when the node budget ran out: the document is too big to scan. */
    private boolean collect(DataNode n, String path, boolean underMask, java.util.Set<String> found, int[] budget) {
        if (--budget[0] < 0) {
            return false;
        }
        if (n instanceof DataNode.Obj o) {
            for (Map.Entry<String, DataNode> e : o.fields().entrySet()) {
                String at = path.isEmpty() ? e.getKey() : path + "." + e.getKey();
                if (!collect(e.getValue(), at, underMask || masked(e.getKey(), at), found, budget)) {
                    return false;
                }
            }
        } else if (n instanceof DataNode.Arr a) {
            for (DataNode e : a.elements()) {
                if (!collect(e, path, underMask, found, budget)) {
                    return false;
                }
            }
        } else if (underMask && n instanceof DataNode.Val v && v.value() != null) {
            Object x = v.value();
            if (x instanceof String t) {
                if (t.length() >= props.maskCopiesMinLength() && !DataNode.MASK.equals(t)) {
                    found.add(t);
                }
            } else if (x instanceof Number num) {
                String t = num instanceof Double || num instanceof Float ? new java.math.BigDecimal(num.toString()).stripTrailingZeros().toPlainString() : num.toString();
                if (t.chars().filter(Character::isDigit).count() >= 4) {
                    found.add(t);
                }
            }
        }
        return true;
    }

    public List<Suggestion> filter(Principal p, List<Suggestion> in) {
        return in.stream().filter(s -> s.kind() == null || (s.id() == null ? mayOpenKind(p, s.kind()) : mayOpen(p, s.kind()))).toList();
    }

    /** The roles a form's editable-by is checked against: {@code *} (every role) when sign-in is off or the principal holds every role. */
    public List<String> formRoles(Principal p) {
        return !props.enabled() || p.roles().contains("*") ? List.of("*") : p.roles();
    }

    /**
     * Disables links the principal may not follow: linked-entity rows, cell links of tables and link keys. A link to a kind whose command
     * an administrator turned off says "not active" (struck through, not clickable), and a panel that reads such a kind says so instead of
     * "no access". On a page of a kind a row rule limits for them, what would refuse is left out: the keys of the raw document and of the impact, and a
     * table's way to the pivot.
     */
    public ViewModel restrict(Principal p, ViewModel v) {
        boolean limited = v.ref() != null && limited(p, v.ref().kind());
        List<ViewModel.PanelView> panels = new ArrayList<>();
        for (ViewModel.PanelView pv : v.panels()) {
            if (pv.form() != null) {                 // a form's fields this person may not edit are locked and say so (RACHANA_REFERENCE.md 10)
                pv = pv.withForm(com.ash.drishtiplatform.rachana.wire.FormViews.forRoles(pv.form(), formRoles(p)));
            }
            if (pv.denied() != null && pv.denied().startsWith("no access to ") && packs.commandOff(pv.denied().substring("no access to ".length()))) {
                pv = com.ash.drishtiplatform.framework.engine.rachana.ViewCopies.withDenied(pv, INACTIVE_PANEL);
            }
            if (pv.data() instanceof PanelData.Links l) {
                List<PanelData.LinkItem> items = l.links().stream().map(i -> i.link() == null || mayOpenKind(p, i.link().kind()) ? i
                        : packs.commandOff(i.link().kind()) ? new PanelData.LinkItem(i.label(), i.text(), null, INACTIVE, "inactive")
                        : new PanelData.LinkItem(i.label(), i.text(), null, DENIED, "denied")).toList();
                panels.add(pv.withData(new PanelData.Links(items)));
            } else if (pv.data() instanceof PanelData.Table t && t.rows() != null) {
                PanelData.Table shown = com.ash.drishtiplatform.framework.engine.rachana.ViewCopies.withRows(t, rows(p, t.rows()));
                panels.add(pv.withData(limited && t.pivot() != null ? com.ash.drishtiplatform.framework.engine.rachana.ViewCopies.withoutPivot(shown) : shown));
            } else {
                panels.add(pv);
            }
        }
        List<ViewModel.KeyView> keys = v.keys().stream().filter(k -> !limited || !NOT_WITH_A_LIMITED_VIEW.contains(String.valueOf(k.action()))).map(k -> k.link() == null || mayOpenKind(p, k.link().kind()) ? k
                : new ViewModel.KeyView(k.key(), k.label() + " (" + (packs.commandOff(k.link().kind()) ? INACTIVE : DENIED) + ")", "denied", null, null))
                .toList();
        ViewModel.TitleView t = v.title();
        if (t.with() != null && t.with().link() != null && !mayOpenKind(p, t.with().link().kind())) {
            t = new ViewModel.TitleView(t.pill(), t.id(), new ViewModel.Cell(null, t.with().text(), null, null, false, null));
        }
        return com.ash.drishtiplatform.framework.engine.rachana.ViewCopies.retouched(v, t, panels, keys);
    }

    /** The rows with each cell link the principal may not follow taken away: "inactive" (struck through) when the command is off. */
    private List<PanelData.Row> rows(Principal p, List<PanelData.Row> rows) {
        List<PanelData.Row> out = new ArrayList<>(rows.size());
        for (PanelData.Row r : rows) {
            List<ViewModel.Cell> cells = r.cells() == null ? null : r.cells().stream().map(c -> c == null || c.link() == null || mayOpenKind(p, c.link().kind()) ? c
                    : com.ash.drishtiplatform.framework.engine.rachana.ViewCopies.retouched(c, packs.commandOff(c.link().kind()) ? "inactive" : c.tone(), null)).toList();
            List<PanelData.Row> kids = r.children() == null || r.children().isEmpty() ? r.children() : rows(p, r.children());
            out.add(com.ash.drishtiplatform.framework.engine.rachana.ViewCopies.retouched(r, cells, kids));
        }
        return out;
    }
}
