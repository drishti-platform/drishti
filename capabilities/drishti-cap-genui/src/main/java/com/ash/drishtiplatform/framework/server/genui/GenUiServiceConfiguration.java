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
package com.ash.drishtiplatform.framework.server.genui;

import com.ash.drishtiplatform.api.kernel.preview.ActionHandler;
import com.ash.drishtiplatform.api.kernel.preview.ReadProvider;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.registry.ModuleManifest;
import com.ash.drishtiplatform.framework.server.collab.Principals;
import com.ash.drishtiplatform.framework.server.edit.ChangeRequests;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.zaxxer.hikari.HikariDataSource;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiPredicate;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Service actions and published reads (KV-D1): the handlers and providers the capabilities and Java modules install (beans of
 * {@link ActionHandler} and {@link ReadProvider}), the kernel's own declarations ({@link GenUiDeclarations}), the confirmations, the requests
 * that wait in the approvals queue and their place in it. {@link GenUiActions} is still the only class that runs an action.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
public class GenUiServiceConfiguration {

    /** The module is open to the person; the core (the kernel's own declarations) is always on, so its contracts' rights alone decide. */
    static BiPredicate<Principal, String> moduleOpen(GenUiVisibility visibility) {
        return (p, module) -> ModuleManifest.CORE.equals(module) || visibility.moduleOpen(p, module);
    }

    /** The handlers by id; a second handler with an id is refused at start-up (one handler per id). */
    static Map<String, ActionHandler> byId(List<ActionHandler> handlers) {
        Map<String, ActionHandler> out = new LinkedHashMap<>();
        for (ActionHandler h : handlers) {
            if (out.putIfAbsent(h.id(), h) != null) {
                throw new IllegalStateException("two action handlers have the id " + h.id());
            }
        }
        return out;
    }

    @Bean
    GenUiActionRequests genUiActionRequests(HikariDataSource identityDataSource) {
        return new GenUiActionRequests(new ChangeRequests(identityDataSource));
    }

    @Bean
    GenUiConfirmations genUiConfirmations() {
        return new GenUiConfirmations(System::currentTimeMillis);
    }

    @Bean
    GenUiServiceActions genUiServiceActions(ObjectProvider<ActionHandler> handlers, GenUiVisibility visibility, GenUiActionRequests requests,
            GenUiConfirmations confirmations, GenUiAudit audit, Principals principals) {
        Map<String, ActionHandler> installed = byId(handlers.orderedStream().toList());
        return new GenUiServiceActions(id -> Optional.ofNullable(installed.get(id)), moduleOpen(visibility), requests, confirmations, audit,
                fresh(principals));
    }

    /** A person as they are now, for a decision: the minute-old cache is dropped first; null for a user who no longer exists. */
    static GenUiServiceActions.People fresh(Principals principals) {
        return user -> {
            principals.invalidate(user);
            return principals.user(user).isPresent() ? principals.of(user) : null;
        };
    }

    @Bean
    GenUiReads genUiReads(ObjectProvider<ReadProvider> providers, ObjectProvider<GenUiDeclarations> declarations, GenUiVisibility visibility,
            Entitlements entitlements, GenUiAudit audit) {
        Map<String, ReadProvider> installed = new LinkedHashMap<>();
        providers.orderedStream().forEach(r -> {
            if (installed.putIfAbsent(r.id(), r) != null) {
                throw new IllegalStateException("two read providers have the id " + r.id());
            }
        });
        return new GenUiReads(() -> {
            List<GenUiReads.Declared> out = new ArrayList<>();
            declarations.orderedStream().forEach(d -> d.reads().forEach(r -> out.add(new GenUiReads.Declared(d.module(), r.table(d.tablePrefix()), r))));
            return out;
        }, id -> Optional.ofNullable(installed.get(id)), moduleOpen(visibility), entitlements::masked, audit);
    }

    @Bean
    GenUiActionApprovals genUiActionApprovals(GenUiActions actions, GenUiActionRequests requests, Entitlements entitlements) {
        return new GenUiActionApprovals(actions, requests, entitlements::isAdmin);
    }
}
