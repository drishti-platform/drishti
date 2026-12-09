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

import com.ash.drishtiplatform.framework.common.resolution.SwitchSnapshot;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.identity.SwitchLedger;
import com.ash.drishtiplatform.framework.registry.EmbeddedAccessRegistry;
import com.ash.drishtiplatform.framework.registry.ModuleManifest;
import java.util.ArrayList;
import java.util.List;

/**
 * The module switches as the switch ledger holds them, live (i9b lane C, decision S1): once the server's context runs, the access registry
 * reads a module's entry from the server's {@link SwitchLedger} (no longer the start's snapshot), and every change the ledger is told
 * about (made here by Admin, learned from a peer, written by another server on a shared database) recomputes the decisions. A module
 * switched after the start is loaded or unloaded at the next start ("restart needed"). A hand edit of a module's file that the ledger's
 * entry contradicts is not applied: it is kept in the audit log ({@code module-file-edited}, the History) and logged.
 */
public final class ModuleSwitchLedger implements AutoCloseable {

    private final List<AutoCloseable> handles = new ArrayList<>();

    public ModuleSwitchLedger(EmbeddedAccessRegistry registry, SwitchLedger ledger, AuditLog audit) {
        registry.liveLedger(id -> ledger.find(SwitchLedger.MODULE, ModuleManifest.id(id)).map(ModuleSwitchLedger::entry).orElse(null));
        // the role rows (module:<id>:role:<role>) are the entitlement of a role to a module (i9f module model, section 3.1); the registry decides
        registry.liveGrants(() -> ledger.entries().stream().filter(e -> SwitchLedger.MODULE.equals(e.scope())
                && e.grantee().startsWith(com.ash.drishtiplatform.framework.registry.ModuleGrants.ROLE)).map(ModuleSwitchLedger::entry).toList());
        ledger.onChange(moved -> {
            if (moved.stream().anyMatch(e -> SwitchLedger.MODULE.equals(e.scope()))) {
                registry.refresh();
            }
        });
        handles.add(registry.onFileEditNotApplied(edit -> {
            if (audit != null) {
                SwitchSnapshot.Entry x = edit.entry();
                audit.record("", "module-file-edited", "module/" + edit.module(), "edited in the file config/modules/" + edit.module() + ".yaml ("
                        + (edit.fileOn() ? "on" : "off") + ") | not applied: the switch ledger's entry (" + (x.on() ? "on" : "off")
                        + (x.actor().isBlank() ? "" : ", by " + x.actor()) + (x.at() == null ? "" : ", at " + x.at()) + ") stays in force");
            }
        }));
    }

    /** A ledger row as the registry reads it. */
    static SwitchSnapshot.Entry entry(SwitchLedger.Entry e) {
        return new SwitchSnapshot.Entry(e.scope(), e.name(), e.grantee(), e.on(), e.reason(), e.actor(), e.stamp(), e.node(), e.at());
    }

    @Override
    public void close() {
        for (AutoCloseable h : handles) {
            try {
                h.close();
            } catch (Exception e) {
                // closing a listener handle never fails the shutdown
            }
        }
    }
}
