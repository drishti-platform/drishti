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
package com.ash.drishtiplatform.framework.server.modules;

import com.ash.drishtiplatform.framework.identity.SwitchLedger;
import com.ash.drishtiplatform.framework.registry.ModuleGrants;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Tells open consoles that what a person may list changed: every signed-in person's live stream ({@code /api/v1/alerts/stream}) carries a
 * {@code modules} event, so the console forgets its cached answer for that person and draws again without waiting for
 * {@code ui.user_cache_seconds}. Two sources: a person's own activation ({@code ActivationChanged(user)}: only that person is told) and a change
 * of the role rows of the switch ledger (a grant or a deny: everyone is told, on every node, because the ledger tells at each node that learns
 * a row, not only where it was written). The event names the module ids when it can and never anything of a person.
 */
@Component
public final class ModuleEvents {

    /**
     * The event.
     *
     * @param user    the person it concerns, or null for everyone
     * @param modules the modules whose entitlement moved (empty: not said)
     */
    public record Changed(String user, List<String> modules) {
    }

    private final List<Consumer<Object>> listeners = new CopyOnWriteArrayList<>();

    /** Listens until the returned handle is closed. */
    public AutoCloseable listen(Consumer<Object> l) {
        listeners.add(l);
        return () -> listeners.remove(l);
    }

    /** True when the stream of {@code user} is to carry the event. */
    public static boolean concerns(Changed c, String user) {
        return c.user() == null || c.user().equals(user);
    }

    public void publish(Changed c) {
        for (Consumer<Object> l : listeners) {
            try {
                l.accept(c);
            } catch (RuntimeException e) {
                org.slf4j.LoggerFactory.getLogger(ModuleEvents.class).debug("modules: a listener failed: {}", e.toString());
            }
        }
    }

    @EventListener
    void activation(ModuleActivation.ActivationChanged e) {
        publish(new Changed(e.user(), List.of()));
    }

    /** The ledger's role rows moved (here or learned from another node): everyone's lists may differ. */
    void rows(List<SwitchLedger.Entry> moved) {
        List<String> ids = moved.stream().filter(e -> SwitchLedger.MODULE.equals(e.scope()) && e.grantee() != null && e.grantee().startsWith(ModuleGrants.ROLE))
                .map(SwitchLedger.Entry::name).distinct().sorted().toList();
        if (!ids.isEmpty()) {
            publish(new Changed(null, ids));
        }
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void ledger(SwitchLedger ledger) {
        if (ledger != null) {
            ledger.onChange(this::rows);
        }
    }
}
