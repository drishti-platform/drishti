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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.error.DrishtiException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * {@link UserService#setRolesMany}: the roles of up to 200 users in one atomic write of the store, all or nothing; a batch never falls back
 * to single writes; the last-administrator rule over the whole batch.
 */
@Tag("kernel")
class UserServiceBatchTest {

    @TempDir
    Path dir;

    /** A file store whose batch write can be made to fail (as a database transaction that rolls back): nothing is written then. */
    static final class Failing implements UserStore {
        final FileUserStore real;
        boolean fail;
        int singlePuts;

        Failing(Path file) {
            real = new FileUserStore(file);
        }

        @Override public Optional<User> find(String username) { return real.find(username); }
        @Override public List<User> all() { return real.all(); }
        @Override public void put(User user) { singlePuts++; real.put(user); }
        @Override public boolean delete(String username) { return real.delete(username); }
        @Override public boolean putIfEmpty(User user) { return real.putIfEmpty(user); }

        @Override
        public void putAll(List<User> users) {
            if (fail) {
                throw new IllegalStateException("the transaction rolled back");
            }
            real.putAll(users);
        }
    }

    Failing store;
    boolean auditFails;

    private UserService service() {
        IdentityProperties p = new IdentityProperties(dir.resolve("users.json").toString(), dir.resolve("audit.jsonl").toString(),
                1000, 10, 3, Duration.ofMinutes(15), true, null, null, null, false, false, dir.resolve("prefs").toString(), null, null, null, null, null);
        store = new Failing(Path.of(p.usersFile()));
        FileAuditLog file = new FileAuditLog(Path.of(p.auditFile()));
        AuditLog audit = new AuditLog() {
            @Override
            public void recordAllOrThrow(java.util.List<com.ash.drishtiplatform.framework.identity.AuditLog.Event> events) {
                recordAll(events);
            }

            @Override
            public void record(String actor, String action, String subject, String detail) {
                if (auditFails && action.equals("user-updated")) {
                    throw new IllegalStateException("audit store down");
                }
                file.record(actor, action, subject, detail);
            }

            @Override
            public List<Event> recent(int limit, String subject) {
                return file.recent(limit, subject);
            }
        };
        return new UserService(store, new PasswordHasher(1000), audit, p, Set.of("admin", "trader", "risk", "author"));
    }

    private static void user(UserService s, String name, String... roles) {
        s.create("root", name, new UserService.Profile(name, null, null, Set.of(roles), true, null), "a-long-password-1", false);
    }

    private static Set<String> roles(UserService s, String name) {
        return s.require(name).roles();
    }

    @Test
    void aFailureMidBatchChangesNobody() {
        UserService s = service();
        user(s, "ada", "admin");
        user(s, "eve", "trader");
        user(s, "fay", "trader");
        Map<String, Set<String>> batch = new LinkedHashMap<>();
        batch.put("eve", Set.of("risk"));
        batch.put("zed", Set.of("risk"));                                     // no such user, second of three
        batch.put("fay", Set.of("risk"));
        assertThatThrownBy(() -> s.setRolesMany("ada", batch)).isInstanceOf(DrishtiException.class);
        assertThat(roles(s, "eve")).containsExactly("trader");
        batch.remove("zed");
        batch.put("eve", Set.of("wizard"));                                  // an unknown role
        assertThatThrownBy(() -> s.setRolesMany("ada", batch)).isInstanceOf(DrishtiException.class);
        assertThat(roles(s, "fay")).containsExactly("trader");

        batch.put("eve", Set.of("risk"));
        int puts = store.singlePuts;
        store.fail = true;                                                    // the store's one write fails
        assertThatThrownBy(() -> s.setRolesMany("ada", batch)).isInstanceOf(IllegalStateException.class);
        assertThat(roles(s, "eve")).containsExactly("trader");
        assertThat(roles(s, "fay")).containsExactly("trader");
        assertThat(store.singlePuts).as("never a run of single writes").isEqualTo(puts);

        store.fail = false;
        assertThat(s.setRolesMany("ada", batch)).extracting(User::username).containsExactly("eve", "fay");
        assertThat(new FileUserStore(dir.resolve("users.json")).find("fay").orElseThrow().roles()).as("durable").containsExactly("risk");
    }

    @Test
    void twoHundredAreAcceptedAndTwoHundredAndOneRefused() {
        UserService s = service();
        user(s, "ada", "admin");
        Map<String, Set<String>> batch = new LinkedHashMap<>();
        for (int i = 0; i < 201; i++) {
            String n = String.format("u%03d", i);
            user(s, n, "trader");
            batch.put(n, Set.of("risk"));
        }
        assertThatThrownBy(() -> s.setRolesMany("ada", batch)).isInstanceOf(DrishtiException.class).hasMessageContaining("1 to 200");
        assertThat(roles(s, "u000")).containsExactly("trader");
        batch.remove("u200");
        assertThat(s.setRolesMany("ada", batch)).hasSize(UserService.MAX_BATCH);
        assertThat(roles(s, "u199")).containsExactly("risk");
        assertThat(roles(s, "u200")).containsExactly("trader");
    }

    @Test
    void theBatchMayNotRemoveEveryAdministrator() {
        UserService s = service();
        user(s, "ada", "admin");
        user(s, "bob", "admin");
        assertThatThrownBy(() -> s.setRolesMany("root", Map.of("ada", Set.of("trader"), "bob", Set.of("trader"))))
                .isInstanceOf(DrishtiException.class).hasMessageContaining("no enabled admin");
        assertThat(roles(s, "ada")).containsExactly("admin");
        assertThat(s.setRolesMany("root", Map.of("ada", Set.of("trader")))).hasSize(1);
        assertThatThrownBy(() -> s.setRolesMany("root", Map.of("Eve", Set.of(), "eve", Set.of()))).isInstanceOf(DrishtiException.class);
    }

    @Test
    void anAuditFailureAfterTheWriteDoesNotReportTheChangeAsFailed() {
        UserService s = service();
        user(s, "ada", "admin");
        user(s, "eve", "trader");
        auditFails = true;
        assertThat(s.setRolesMany("ada", Map.of("eve", Set.of("risk")))).hasSize(1);        // written: the caller's follow-ups still run
        assertThat(roles(s, "eve")).containsExactly("risk");
        assertThat(s.update("ada", "eve", new UserService.Profile(null, null, null, Set.of("trader"), null, null)).roles()).containsExactly("trader");
    }
}
