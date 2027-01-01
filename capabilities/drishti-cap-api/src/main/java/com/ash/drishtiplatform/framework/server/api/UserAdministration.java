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

import com.ash.drishtiplatform.framework.identity.ApiTokenStore;
import com.ash.drishtiplatform.framework.identity.PreferenceStore;
import com.ash.drishtiplatform.framework.identity.SessionStore;
import com.ash.drishtiplatform.framework.identity.User;
import com.ash.drishtiplatform.framework.identity.UserService;
import com.ash.drishtiplatform.framework.identity.collab.InboxStore;
import com.ash.drishtiplatform.framework.identity.design.DesignService;
import com.ash.drishtiplatform.framework.server.security.PackAccess;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * The one way an administrator changes a user account: the {@link UserService} change and everything that must follow it (the
 * user's cached packs, sessions, preferences, Build designs, inbox and personal API tokens). The admin routes of
 * {@link IdentityController} call it; any other caller that changes accounts calls it too, so none skips a follow-up.
 * The caller checks that the actor is an administrator; this class does not.
 *
 * <p>It lives here and not in {@code UserService} because the pack cache ({@link PackAccess}) sits above the identity module.
 */
@Component
public class UserAdministration {

    private final UserService users;
    private final PackAccess packAccess;
    private final PreferenceStore preferences;
    private final DesignService designs;
    private final InboxStore inbox;
    private final ApiTokenStore apiTokens;
    private final SessionStore sessions;

    private volatile com.ash.drishtiplatform.framework.server.collab.Principals principals;

    /**
     * The principals cache (a minute) is told of every change of roles, enabled or existence, so a demoted or disabled user's old rights are
     * not used for that minute (by a decision on a request, among others). Optional: absent in tests and on a server without it.
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void principals(com.ash.drishtiplatform.framework.server.collab.Principals p) {
        this.principals = p;
    }

    private void forgetRights(String user) {
        var p = principals;
        if (p != null) {
            p.invalidate(user);
        }
    }

    public UserAdministration(UserService users, PackAccess packAccess, PreferenceStore preferences, DesignService designs, InboxStore inbox,
            ApiTokenStore apiTokens, SessionStore sessions) {
        this.users = users;
        this.packAccess = packAccess;
        this.preferences = preferences;
        this.designs = designs;
        this.inbox = inbox;
        this.apiTokens = apiTokens;
        this.sessions = sessions;
    }

    /**
     * Creates a user after checking the packs named.
     *
     * @param mustChangePassword ask for a new password at first sign-in; {@code null}: the {@code force-password-change-on-create} setting
     */
    public User create(String actor, String username, UserService.Profile profile, String password, Boolean mustChangePassword) {
        packAccess.validate(profile.packs());
        return users.create(actor, username, profile, password, mustChangePassword == null ? users.forceChangeOnCreate() : mustChangePassword);
    }

    /** Changes a profile: the user's packs count as changed from the next request; a user now disabled is signed out everywhere. */
    public User update(String actor, String username, UserService.Profile profile) {
        packAccess.validate(profile.packs());
        User u = users.update(actor, username, profile);
        packAccess.forget(username);
        forgetRights(u.username());
        if (!u.enabled()) {
            sessions.endAll(u.username(), actor, "disabled");
        }
        return u;
    }

    /**
     * Sets the roles of several users in one atomic write, all or nothing ({@link UserService#setRolesMany}); the follow-ups run once per user
     * only after the write: their packs count as changed from the next request. Nobody is signed out (enabled does not change).
     */
    public List<User> setRolesMany(String actor, Map<String, Set<String>> roles) {
        List<User> written = users.setRolesMany(actor, roles);
        for (User u : written) {
            packAccess.forget(u.username());
            forgetRights(u.username());
        }
        return written;
    }

    /** Enables or disables sign-in; disabling signs the user out everywhere (enabling again needs a new sign-in). */
    public User setEnabled(String actor, String username, boolean enabled) {
        User u = users.setEnabled(actor, username, enabled);
        forgetRights(u.username());
        if (!u.enabled()) {
            sessions.endAll(u.username(), actor, "disabled");
        }
        return u;
    }

    /** Sets a password chosen by the administrator and signs the user out everywhere. */
    public User resetPassword(String actor, String username, String password) {
        User u = users.resetPassword(actor, username, password);
        sessions.endAll(u.username(), actor, "password reset");
        return u;
    }

    /** Sets a one-time password a second administrator approved ({@link UserService#resetPasswordOnce}) and signs the user out everywhere. */
    public UserService.OneTime resetPasswordOnce(String actor, String username, java.time.Duration lasts) {
        UserService.OneTime t = users.resetPasswordOnce(actor, username, lasts);
        sessions.endAll(t.user().username(), actor, "password reset");
        return t;
    }

    /**
     * Deletes the account and what belongs to it: cached packs, preferences, Build designs and their samples, inbox (shares the user
     * sent stay: they are the record), personal API tokens; then ends every session.
     */
    public void delete(String actor, String username) {
        users.delete(actor, username);
        packAccess.forget(username);
        preferences.forget(username);
        designs.forget(username);
        inbox.forget(username);
        apiTokens.forget(username);
        sessions.endAll(username.trim().toLowerCase(Locale.ROOT), actor, "deleted");
        forgetRights(username.trim().toLowerCase(Locale.ROOT));
    }
}
