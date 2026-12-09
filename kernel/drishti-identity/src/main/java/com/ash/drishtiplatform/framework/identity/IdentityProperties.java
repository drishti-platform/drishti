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
package com.ash.drishtiplatform.framework.identity;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code drishti.identity.*}.
 *
 * @param usersFile the file user store's file
 * @param auditFile the file audit log's file
 * @param iterations PBKDF2 iterations for new hashes
 * @param minPasswordLength shortest accepted password
 * @param maxFailedAttempts failed sign-ins before a lockout
 * @param lockout how long a lockout lasts
 * @param seedAdmin create the development admin when the store is empty
 * @param seedUsername development admin user name
 * @param seedPassword development admin password (development only; change it after first sign-in)
 * @param seedRoles development admin roles
 * @param seedDisplayName development admin display name
 * @param forcePasswordChangeOnCreate new users must change their password at first sign-in, unless the admin
 *     says otherwise for that user (default false)
 * @param forcePasswordChangeOnReset users must change a password an admin reset for them (default false)
 * @param preferencesDir per-user documents of releases before 1.10, imported with the users
 * @param databaseUrl the identity database: {@code jdbc:sqlite:<file>} (default) or {@code jdbc:postgresql://...}
 * @param databaseUser database user (PostgreSQL)
 * @param databasePassword database password (PostgreSQL)
 * @param databasePoolSize connections in the pool; unset: {@code drishti.db.pool.size} (20) on PostgreSQL, 8 on SQLite (one writer at a time)
 */
@ConfigurationProperties("drishti.identity")
public record IdentityProperties(
        String usersFile, String auditFile, Integer iterations, Integer minPasswordLength, Integer maxFailedAttempts,
        Duration lockout, Boolean seedAdmin, String seedUsername, String seedPassword, List<String> seedRoles,
        Boolean forcePasswordChangeOnCreate, Boolean forcePasswordChangeOnReset, String preferencesDir,
        String databaseUrl, String databaseUser, String databasePassword, Integer databasePoolSize, String seedDisplayName) {

    public IdentityProperties {
        usersFile = usersFile == null ? com.ash.drishtiplatform.framework.common.support.Roots.data("identity/users.json") : usersFile;
        auditFile = auditFile == null ? com.ash.drishtiplatform.framework.common.support.Roots.data("identity/audit.jsonl") : auditFile;
        iterations = iterations == null ? 240_000 : iterations;
        minPasswordLength = minPasswordLength == null ? 10 : minPasswordLength;
        maxFailedAttempts = maxFailedAttempts == null ? 5 : maxFailedAttempts;
        lockout = lockout == null ? Duration.ofMinutes(15) : lockout;
        seedAdmin = seedAdmin == null || seedAdmin;
        seedUsername = seedUsername == null ? "drishti-dev-admin" : seedUsername;
        seedPassword = seedPassword == null || seedPassword.isBlank() ? DEFAULT_SEED_PASSWORD : seedPassword;
        seedRoles = seedRoles == null ? List.of("admin") : List.copyOf(seedRoles);
        forcePasswordChangeOnCreate = forcePasswordChangeOnCreate != null && forcePasswordChangeOnCreate;
        forcePasswordChangeOnReset = forcePasswordChangeOnReset != null && forcePasswordChangeOnReset;
        preferencesDir = preferencesDir == null ? com.ash.drishtiplatform.framework.common.support.Roots.data("identity/preferences") : preferencesDir;
        databaseUrl = databaseUrl == null || databaseUrl.isBlank() ? "jdbc:sqlite:./data/identity/drishti.db" : databaseUrl;
        databaseUser = databaseUser == null ? "" : databaseUser;
        databasePassword = databasePassword == null ? "" : databasePassword;
        // null: the site default drishti.db.pool.size (20) on PostgreSQL; 8 on SQLite (an embedded file, exempt from pooling)
        seedDisplayName = seedDisplayName == null || seedDisplayName.isBlank() ? "Development admin" : seedDisplayName;
    }

    /** The development admin's password when none is configured: known to everyone who has read the documentation. */
    public static final String DEFAULT_SEED_PASSWORD = "drishti-dev-admin123";

    /** Whether the seeded admin would have the well-known default password. */
    public boolean seedPasswordIsDefault() {
        return DEFAULT_SEED_PASSWORD.equals(seedPassword);
    }

    /** True for SQLite, false for PostgreSQL. */
    public boolean sqlite() {
        return databaseUrl.startsWith("jdbc:sqlite:");
    }
}
