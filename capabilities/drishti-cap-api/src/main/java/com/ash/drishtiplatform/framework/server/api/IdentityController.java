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
package com.ash.drishtiplatform.framework.server.api;

import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.identity.User;
import com.ash.drishtiplatform.framework.identity.UserService;
import com.ash.drishtiplatform.framework.identity.UserView;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.api.access.ApprovalPolicy;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Sign-in verification (for the console), self service ({@code /auth/me}, password change) and user
 * administration ({@code /admin/**}, admins only). Password hashes never leave the server.
 *
 * <p>Four eyes on access ({@link ApprovalPolicy#access}): where a second administrator is needed (the default {@code one}, with at least two
 * active administrators), a route that would change a user's roles or packs, create a user with them, disable an administrator or reset a
 * password applies none of that itself. It files the same request as the published action ({@code kernel.users.set-roles},
 * {@code set-packs}, {@code set-admin-enabled}, {@code one-time-password}) as the caller and answers {@code 202} with the user and the waiting
 * requests; another administrator decides it in Approvals. A password reset then carries no password: the approval sets a one-time password the
 * approver takes once ({@code POST .../one-time-password}). With a sole administrator, or where the site says {@code none}, the routes change
 * the account at once, as before.
 */
@RestController
@RequestMapping("/api/v1")
public class IdentityController {

    /** @param username user name @param password password */
    public record LoginRequest(String username, String password) {}

    /** @param current current password @param next new password */
    public record PasswordChange(String current, String next) {}

    /** @param password new password chosen by an admin */
    public record PasswordReset(String password) {}

    /** @param enabled whether the user may sign in */
    public record EnabledChange(boolean enabled) {}

    /**
     * @param username user name
     * @param displayName display name
     * @param email email
     * @param desk desk
     * @param roles roles
     * @param enabled may sign in
     * @param password initial password
     * @param mustChangePassword ask the user to change it at first sign-in (default: {@code force-password-change-on-create})
     */
    public record NewUser(String username, String displayName, String email, String desk, Set<String> roles, Boolean enabled,
            String password, Boolean mustChangePassword, Set<String> packs) {}

    private final UserService users;
    private final Entitlements entitlements;
    private final UserAdministration administration;
    private final com.ash.drishtiplatform.framework.server.security.PackAccess packAccess;
    private final ApprovalPolicy access;

    /** The published actions a change that needs a second administrator is filed as. */
    static final String SET_ROLES = "kernel.users.set-roles";
    static final String SET_PACKS = "kernel.users.set-packs";
    static final String ADMIN_ENABLED = "kernel.users.set-admin-enabled";
    static final String ONE_TIME = "kernel.users.one-time-password";

    /**
     * Account changes go through {@code administration} (the one path with every follow-up); reads go to {@code users}; {@code access} says
     * whether a change of access waits for a second administrator.
     */
    public IdentityController(UserService users, Entitlements entitlements, UserAdministration administration,
            com.ash.drishtiplatform.framework.server.security.PackAccess packAccess,
            @org.springframework.beans.factory.annotation.Qualifier(ApprovalPolicy.Beans.ACCESS_BEAN) ApprovalPolicy access) {
        this.users = users;
        this.entitlements = entitlements;
        this.administration = administration;
        this.packAccess = packAccess;
        this.access = access;
    }

    private org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.server.genui.GenUiActions> actions;

    /** The published actions (their approvals): absent when GenUI is off on this server. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void actions(org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.server.genui.GenUiActions> a) {
        this.actions = a;
    }

    private com.ash.drishtiplatform.framework.server.genui.GenUiActions door() {
        return actions == null ? null : actions.getIfAvailable();
    }

    private static final com.fasterxml.jackson.databind.ObjectMapper JSON = new com.fasterxml.jackson.databind.ObjectMapper();

    /**
     * Files {@code action} with {@code input} as the person, as the published action's own confirm and submit do: every check, then the request
     * that waits for another administrator. Answers {@code {action, request}}; a refusal in the action's words.
     */
    private Map<String, Object> file(Principal p, String action, Map<String, Object> input) {
        if (com.ash.drishtiplatform.framework.server.api.access.UserActionHandlers.approversFor(users, p.user(),
                List.of(String.valueOf(input.get("username")))) == 0) {
            throw new DrishtiException(ErrorCode.PROPOSAL_CONFLICT, com.ash.drishtiplatform.framework.server.api.access.UserActionHandlers.NO_APPROVER);
        }
        var door = door();
        if (door == null) {
            throw new DrishtiException(ErrorCode.FOUR_EYES, "this change needs a second administrator (" + ApprovalPolicy.ACCESS
                    + "), and the approvals of published actions are off on this server (drishti.genui.enabled)");
        }
        var body = JSON.createObjectNode();
        body.set("input", JSON.valueToTree(input));
        Map<String, Object> sent;
        try {
            Map<String, Object> asked = door.confirm(p, action, body);
            if (!Boolean.TRUE.equals(asked.get("ok"))) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, problems(asked.get("problems")));
            }
            body.put("confirmation", String.valueOf(asked.get("token")));
            sent = door.submit(p, action, body);
        } catch (com.ash.drishtiplatform.framework.server.genui.GenUiException e) {
            throw new DrishtiException(e.status() == 409 ? ErrorCode.PROPOSAL_CONFLICT : e.status() == 404 || e.status() == 403 ? ErrorCode.FORBIDDEN
                    : ErrorCode.BAD_REQUEST, e.getMessage());
        }
        Object request = null;
        if (sent.get("changes") instanceof List<?> changes) {
            for (Object c : changes) {
                if (c instanceof Map<?, ?> m && m.get("request") != null) {
                    request = m.get("request");
                }
            }
        }
        if (request == null) {
            String words = sent.get("answer") instanceof Map<?, ?> a ? problems(a.get("problems")) : "";
            throw new DrishtiException("ACT-409".equals(sent.get("code")) ? ErrorCode.PROPOSAL_CONFLICT : ErrorCode.BAD_REQUEST,
                    words.isBlank() ? "the request was not filed" : words);
        }
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("action", action);
        out.put("request", request);
        return out;
    }

    /** Problems as one line of their words. */
    private static String problems(Object problems) {
        List<String> words = new java.util.ArrayList<>();
        if (problems instanceof List<?> l) {
            for (Object o : l) {
                words.add(o instanceof Map<?, ?> m && m.get("message") != null ? String.valueOf(m.get("message")) : String.valueOf(o));
            }
        }
        return String.join("; ", words);
    }

    /** {@code 202}: the account as it now is and the requests that wait for another administrator. */
    private static ResponseEntity<Object> waiting(User u, List<Map<String, Object>> filed) {
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("user", view(u));
        out.put("waiting", filed);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(out);
    }

    /** The packs a user has now, as a change of packs compares them (the defaults when none are set for them). */
    private Set<String> packsOf(User u) {
        return u.packs() == null ? Set.copyOf(packAccess.assigned(u.username())) : u.packs();
    }

    /** The audit line of an access change made at once because no second administrator exists ({@link ApprovalPolicy#SOLE}). */
    private void soleDirect(Principal p, String username, String what) {
        if (access.sole() && !access.lowered()) {
            users.recordAudit(p.user(), "access-change-direct", username.strip().toLowerCase(java.util.Locale.ROOT), ApprovalPolicy.SOLE + ": " + what);
        }
    }

    private static List<String> sorted(Set<String> s) {
        return List.copyOf(new java.util.TreeSet<>(s));
    }

    private static UserView view(User u) {
        return UserView.of(u, Instant.now());
    }

    // ---- sign-in and self service --------------------------------------------------------------

    /** Busy protection (docs/guides/OPERATIONS_GUIDE.md, "Busy protection"): a new sign-in waits when the server is very short of memory. */
    private com.ash.drishtiplatform.framework.server.admission.AdmissionGate gate;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void gate(com.ash.drishtiplatform.framework.server.admission.AdmissionGate g) {
        this.gate = g;
    }

    @PostMapping("/auth/login")
    public UserView login(@RequestBody LoginRequest req, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireService(p);
        if (gate != null) {
            gate.admit(com.ash.drishtiplatform.framework.server.admission.Work.SIGN_IN, req.username(), "Sign in");
        }
        return view(users.authenticate(req.username(), req.password()));
    }

    @GetMapping("/auth/me")
    public UserView me(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        return view(users.require(p.user()));
    }

    @PostMapping("/auth/password")
    public UserView changePassword(@RequestBody PasswordChange req, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        return view(users.changeOwnPassword(p.user(), req.current(), req.next()));
    }

    // ---- administration ------------------------------------------------------------------------

    @GetMapping("/admin/users")
    public List<UserView> list(@RequestParam(defaultValue = "") String q, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        return users.list(q).stream().map(IdentityController::view).toList();
    }

    /**
     * {@code 201} with the new account; where a second administrator is needed and roles or packs are asked, the account is created with none
     * and {@code 202} answers it with the requests that give them.
     */
    @PostMapping("/admin/users")
    public ResponseEntity<Object> create(@RequestBody NewUser n, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        Set<String> roles = n.roles() == null ? Set.of() : n.roles();
        boolean waits = !access.direct();
        boolean fileRoles = waits && !roles.isEmpty();
        boolean filePacks = waits && n.packs() != null && !n.packs().isEmpty();
        User u = administration.create(p.user(), n.username(), new UserService.Profile(n.displayName(), n.email(), n.desk(),
                fileRoles ? Set.of() : roles, n.enabled(), filePacks ? Set.of() : n.packs()), n.password(), n.mustChangePassword());
        if (!fileRoles && !filePacks) {
            if (!roles.isEmpty() || n.packs() != null && !n.packs().isEmpty()) {
                soleDirect(p, u.username(), "created with roles " + sorted(roles) + (n.packs() == null ? "" : " and packs " + sorted(n.packs())));
            }
            return ResponseEntity.status(HttpStatus.CREATED).body(view(u));
        }
        List<Map<String, Object>> filed = new java.util.ArrayList<>();
        if (fileRoles) {
            filed.add(file(p, SET_ROLES, Map.of("username", u.username(), "roles", sorted(roles))));
        }
        if (filePacks) {
            filed.add(file(p, SET_PACKS, Map.of("username", u.username(), "packs", sorted(n.packs()))));
        }
        return waiting(u, filed);
    }

    @GetMapping("/admin/users/{username}")
    public UserView get(@PathVariable String username, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        return view(users.require(username));
    }

    /**
     * The profile at once; a change of roles or packs at once only where no second administrator is needed, else filed ({@code 202} with the
     * account and the waiting requests). Roles or packs equal to the user's own change nothing and file nothing; disabling an administrator in the
     * same body waits too ({@code kernel.users.disable-admin}).
     */
    @PutMapping("/admin/users/{username}")
    public ResponseEntity<Object> update(@PathVariable String username, @RequestBody UserService.Profile profile,
            @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        if (access.direct()) {
            User before = users.require(username);
            User after = administration.update(p.user(), username, profile);
            if (!after.roles().equals(before.roles()) || profile.packs() != null && !profile.packs().equals(packsOf(before))
                    || activeAdmin(before) && !after.enabled()) {
                soleDirect(p, username, "roles " + sorted(after.roles()) + (profile.packs() == null ? "" : ", packs " + sorted(profile.packs()))
                        + (after.enabled() ? "" : ", disabled"));
            }
            return ResponseEntity.ok(view(after));
        }
        User before = users.require(username);
        boolean fileRoles = profile.roles() != null && !profile.roles().equals(before.roles());
        boolean filePacks = profile.packs() != null && !profile.packs().equals(packsOf(before));
        boolean fileEnabled = profile.enabled() != null && profile.enabled() != before.enabled() && before.roles().contains(UserService.ADMIN);
        Boolean enabled = fileEnabled ? null : profile.enabled();
        User now = before;
        if (profile.displayName() != null || profile.email() != null || profile.desk() != null || enabled != null) {
            now = administration.update(p.user(), username, new UserService.Profile(profile.displayName(), profile.email(), profile.desk(), null,
                    enabled, null));
        }
        List<Map<String, Object>> filed = new java.util.ArrayList<>();
        if (fileRoles) {
            filed.add(file(p, SET_ROLES, Map.of("username", before.username(), "roles", sorted(profile.roles()))));
        }
        if (filePacks) {
            filed.add(file(p, SET_PACKS, Map.of("username", before.username(), "packs", sorted(profile.packs()))));
        }
        if (fileEnabled) {
            filed.add(file(p, ADMIN_ENABLED, Map.of("username", before.username(), "enabled", profile.enabled())));
        }
        return filed.isEmpty() ? ResponseEntity.ok(view(now)) : waiting(now, filed);
    }

    private static boolean activeAdmin(User u) {
        return u.enabled() && u.roles().contains(UserService.ADMIN);
    }

    /** Sign-in on or off; disabling an administrator waits for another administrator where one is needed ({@code 202}). */
    @PostMapping("/admin/users/{username}/enabled")
    public ResponseEntity<Object> enable(@PathVariable String username, @RequestBody EnabledChange req, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        User before = users.require(username);
        boolean admin = before.roles().contains(UserService.ADMIN);
        if (admin && !access.direct() && req.enabled() != before.enabled() && !before.username().equals(p.user())) {
            return waiting(before, List.of(file(p, ADMIN_ENABLED, Map.of("username", before.username(), "enabled", req.enabled()))));
        }
        User after = administration.setEnabled(p.user(), username, req.enabled());
        if (admin && req.enabled() != before.enabled()) {
            soleDirect(p, username, req.enabled() ? "administrator enabled" : "administrator disabled");
        }
        return ResponseEntity.ok(view(after));
    }

    /**
     * A password reset: the administrator's chosen password where no second administrator is needed; elsewhere a request for a one-time
     * password ({@code 202}), which carries no password (a body that names one is refused: a password cannot wait for an approval).
     */
    @PostMapping("/admin/users/{username}/password")
    public ResponseEntity<Object> reset(@PathVariable String username, @RequestBody(required = false) PasswordReset req,
            @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        if (access.direct()) {
            User after = administration.resetPassword(p.user(), username, req == null ? null : req.password());
            soleDirect(p, username, "password reset");
            return ResponseEntity.ok(view(after));
        }
        if (req != null && req.password() != null && !req.password().isEmpty()) {
            throw new DrishtiException(ErrorCode.FOUR_EYES, "a password reset needs a second administrator on this site: send no password; "
                    + "the administrator who approves sees a one-time password once");
        }
        User u = users.require(username);
        return waiting(u, List.of(file(p, ONE_TIME, Map.of("username", u.username()))));
    }

    /**
     * The one-time password an approval by the caller set for {@code username}: answered once, to that approver only, within a few minutes of the
     * approval ({@code 404} otherwise). Never cached.
     */
    @PostMapping("/admin/users/{username}/one-time-password")
    public ResponseEntity<Map<String, Object>> oneTime(@PathVariable String username, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        var door = door();
        String value = door == null ? null : door.takeApprovedOnce(p.user(), ONE_TIME, username).orElse(null);
        if (value == null) {
            throw new DrishtiException(ErrorCode.USER_NOT_FOUND, "no one-time password of " + username.strip() + " waits for you (it is shown once, "
                    + "to the administrator who approved, within a few minutes)");
        }
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("username", username.strip().toLowerCase(java.util.Locale.ROOT));
        out.put("password", value);
        return ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore()).header("Pragma", "no-cache").body(out);
    }

    @DeleteMapping("/admin/users/{username}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String username, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        administration.delete(p.user(), username);
    }

    @GetMapping("/admin/audit")
    public List<AuditLog.Event> audit(@RequestParam(defaultValue = "200") int limit, @RequestParam(defaultValue = "") String subject,
            @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        return users.audit(limit, subject);
    }

    @GetMapping("/admin/roles")
    public Set<String> roles(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        return users.knownRoles();
    }

    @GetMapping("/admin/status")
    public Map<String, Object> status(@RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        entitlements.requireAdmin(p);
        com.ash.drishtiplatform.framework.server.connectors.ConnectorManager t = connectorManager == null ? null : connectorManager.getIfAvailable();
        int superseded = 0;
        try {
            superseded = t == null ? 0 : t.supersededFiles().size();
        } catch (RuntimeException e) {
            // the badge is a hint: a connector folder that cannot be read never closes the Admin pages
        }
        java.util.List<String> published = users.defaultPasswordUsers();
        var door = door();
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("defaultAdminPasswordInUse", !published.isEmpty());
        out.put("defaultPasswordUsers", published);
        out.put("users", users.list("").size());
        out.put("forceChangeOnCreate", users.forceChangeOnCreate());
        out.put("installedPacks", packAccess.installed());
        out.put("connectorSupersededFiles", superseded);
        // four eyes on access: "waits" (a second administrator approves), "sole" (one active administrator: changes run at once), "off" (none)
        out.put("accessChanges", access.sole() ? "sole" : access.direct() ? "off" : "waits");
        out.put("oneTimePasswordsForMe", door == null ? List.of() : door.approvedOnceSubjects(p.user(), ONE_TIME));
        return out;
    }

    private org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.server.connectors.ConnectorManager> connectorManager;

    /** The generated files of an earlier release that are ignored (safe to delete): the count the Admin menu's Connectors badge shows. */
    @org.springframework.beans.factory.annotation.Autowired
    void connectorManager(org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.server.connectors.ConnectorManager> t) {
        this.connectorManager = t;
    }
}
