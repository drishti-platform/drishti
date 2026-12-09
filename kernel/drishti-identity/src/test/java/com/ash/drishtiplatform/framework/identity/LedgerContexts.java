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

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;

/** An identity context on a SQLite file of a test's own (i9b lane C tests): the ledger as the server makes it. */
final class LedgerContexts {

    private LedgerContexts() {
    }

    static ConfigurableApplicationContext open(Path db, Path tmp) {
        AnnotationConfigApplicationContext c = new AnnotationConfigApplicationContext();
        Map<String, Object> props = new HashMap<>();
        props.put("drishti.identity.database-url", "jdbc:sqlite:" + db);
        props.put("drishti.identity.iterations", "1000");
        props.put("drishti.identity.seed-admin", "true");
        props.put("drishti.alerts.keep", "60");
        props.put("drishti.store.root", tmp.resolve("fstore-" + System.nanoTime()).toString());
        props.put("drishti.collab.store", "jpa");
        props.put("drishti.audit.store", "jpa");
        props.put("drishti.embed.store", "jpa");
        props.put("drishti.identity.users-file", tmp.resolve("no-legacy/users.json").toString());
        c.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test", props));
        c.registerBean(RoleNames.class, () -> RoleNames.of(Set.of("admin", "trader", "risk")));
        c.register(IdentityConfiguration.class);
        c.refresh();
        return c;
    }
}
