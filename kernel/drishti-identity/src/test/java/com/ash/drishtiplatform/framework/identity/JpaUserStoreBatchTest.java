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

import com.ash.drishtiplatform.framework.identity.db.IdentityRepositories;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * {@link JpaUserStore#putAll} on the real identity database (SQLite) with the real transaction template: a save that fails inside the batch
 * rolls back every save before it, no listener hears of it, and a clean batch is heard of only after its commit. Read back through a new store
 * instance, so the store's short read cache cannot hide a row. Failing first: with {@code put} in a loop the first user stays changed.
 */
@Tag("kernel")
class JpaUserStoreBatchTest {

    @TempDir
    Path tmp;
    ConfigurableApplicationContext ctx;
    IdentityRepositories.Users real;
    TransactionTemplate tx;

    @BeforeEach
    void open() {
        AnnotationConfigApplicationContext c = new AnnotationConfigApplicationContext();
        Map<String, Object> props = new HashMap<>();
        props.put("drishti.identity.database-url", "jdbc:sqlite:" + tmp.resolve("identity/drishti.db"));
        props.put("drishti.identity.iterations", "1000");
        props.put("drishti.identity.seed-admin", "false");
        props.put("drishti.alerts.keep", "60");
        props.put("drishti.store.root", tmp.resolve("fstore").toString());
        props.put("drishti.collab.store", "jpa");
        props.put("drishti.audit.store", "jpa");
        props.put("drishti.embed.store", "jpa");
        props.put("drishti.identity.users-file", tmp.resolve("no-legacy/users.json").toString());
        c.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test", props));
        c.registerBean(RoleNames.class, () -> RoleNames.of(Set.of("admin", "trader", "risk")));
        c.register(IdentityConfiguration.class);
        c.refresh();
        ctx = c;
        real = ctx.getBean(IdentityRepositories.Users.class);
        tx = ctx.getBean("identityTransactions", TransactionTemplate.class);
    }

    @AfterEach
    void close() {
        ctx.close();
    }

    static User user(String name, String role) {
        Instant t = Instant.parse("2026-12-30T00:00:00Z");
        return new User(name, name, "", "", Set.of(role), true, false, "h", 0, null, t, t, null, null, null);
    }

    /** The real repository, except that the second {@code save} while armed throws (inside the store's transaction). */
    static IdentityRepositories.Users faulty(IdentityRepositories.Users real, AtomicBoolean armed, AtomicInteger saves) {
        return (IdentityRepositories.Users) Proxy.newProxyInstance(IdentityRepositories.Users.class.getClassLoader(),
                new Class<?>[] {IdentityRepositories.Users.class}, (proxy, m, args) -> {
                    if (m.getName().equals("save") && armed.get() && saves.incrementAndGet() == 2) {
                        throw new IllegalStateException("the second save fails");
                    }
                    try {
                        return m.invoke(real, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
    }

    private Set<String> rolesNow(String name) {
        return new JpaUserStore(real, tx).find(name).orElseThrow().roles();       // a new instance: nothing cached
    }

    @Test
    void aSaveFailingMidBatchRollsBackTheWholeBatchAndNoListenerHearsOfIt() {
        JpaUserStore plain = new JpaUserStore(real, tx);
        for (String n : List.of("ann", "ben", "cal")) {
            plain.put(user(n, "trader"));
        }
        AtomicBoolean armed = new AtomicBoolean(true);
        AtomicInteger saves = new AtomicInteger();
        JpaUserStore store = new JpaUserStore(faulty(real, armed, saves), tx);
        List<String> heard = new CopyOnWriteArrayList<>();
        List<Set<String>> committedWhenHeard = new CopyOnWriteArrayList<>();
        store.listen(new JpaUserStore.Listener() {
            @Override
            public void written(User u) {
                heard.add(u.username());
                committedWhenHeard.add(rolesNow(u.username()));
            }

            @Override
            public void deleted(String username) {
                heard.add("-" + username);
            }
        });
        List<User> batch = List.of(user("ann", "risk"), user("ben", "risk"), user("cal", "risk"));

        assertThatThrownBy(() -> store.putAll(batch)).as("the save's own failure, as the transaction rethrows it").isInstanceOf(IllegalStateException.class)
                .hasMessage("the second save fails");
        assertThat(saves.get()).isEqualTo(2);
        for (String n : List.of("ann", "ben", "cal")) {
            assertThat(rolesNow(n)).as(n + ": the first save rolled back too").containsExactly("trader");
        }
        assertThat(heard).as("no listener for a batch that did not happen").isEmpty();

        armed.set(false);
        store.putAll(batch);
        for (String n : List.of("ann", "ben", "cal")) {
            assertThat(rolesNow(n)).containsExactly("risk");
        }
        assertThat(heard).containsExactly("ann", "ben", "cal");
        assertThat(committedWhenHeard).as("each heard of after the commit").allMatch(r -> r.equals(Set.of("risk")));
    }
}
