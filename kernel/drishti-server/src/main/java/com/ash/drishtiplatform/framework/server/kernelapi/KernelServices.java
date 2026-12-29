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
package com.ash.drishtiplatform.framework.server.kernelapi;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.kernel.module.PersonCache;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.api.kernel.services.Access;
import com.ash.drishtiplatform.api.kernel.services.BusinessDates;
import com.ash.drishtiplatform.api.kernel.services.History;
import com.ash.drishtiplatform.api.kernel.services.Kernel;
import com.ash.drishtiplatform.api.kernel.services.Lenses;
import com.ash.drishtiplatform.api.kernel.services.LiveQueries;
import com.ash.drishtiplatform.api.kernel.services.Operations;
import com.ash.drishtiplatform.api.kernel.services.Person;
import com.ash.drishtiplatform.api.kernel.services.PersonSettings;
import com.ash.drishtiplatform.api.kernel.services.Pivots;
import com.ash.drishtiplatform.api.kernel.services.Records;
import com.ash.drishtiplatform.framework.module.runtime.KernelPersonCache;
import com.ash.drishtiplatform.framework.server.http.AsOfResolver;
import com.ash.drishtiplatform.framework.server.edition.EditionContext;
import com.ash.drishtiplatform.framework.server.modules.host.RequestPerson;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.security.TokenFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * The kernel's typed services, in process (KERNEL_AND_MODULES.md section 2.3): each answers what the REST path it replaces answers for
 * the same person, by the same body the controller calls, through the same doors ({@link KernelDoors}). {@link #person()} copies the
 * person of the request in hand; every service takes that person explicitly.
 */
@Component
public class KernelServices implements Kernel, com.ash.drishtiplatform.api.kernel.preview.FreshnessSource {

    private final com.ash.drishtiplatform.framework.engine.time.BusinessDates calendar;
    private final Entitlements entitlements;
    private final ObjectProvider<com.ash.drishtiplatform.framework.identity.UserService> users;
    private final KernelRecords records;
    private final KernelHistory history;
    private final KernelDates dates;
    private final KernelSettings settings;
    private final KernelLiveQueries live;
    private final KernelPivots pivots;
    private final KernelLenses lenses;
    private final KernelAccess access;
    private final KernelOperations operations;
    private final ObjectProvider<com.ash.drishtiplatform.api.kernel.services.Engines> engines;
    private final ObjectProvider<com.ash.drishtiplatform.framework.engine.source.SourceRegistry> sources;
    private final ObjectProvider<com.ash.drishtiplatform.api.kernel.quality.Quality> quality;

    public KernelServices(com.ash.drishtiplatform.framework.engine.time.BusinessDates calendar, Entitlements entitlements,
            ObjectProvider<com.ash.drishtiplatform.framework.identity.UserService> users, KernelRecords records, KernelHistory history, KernelDates dates,
            KernelSettings settings, KernelLiveQueries live, KernelPivots pivots, KernelLenses lenses, KernelAccess access,
            KernelOperations operations, ObjectProvider<com.ash.drishtiplatform.api.kernel.services.Engines> engines,
            ObjectProvider<com.ash.drishtiplatform.framework.engine.source.SourceRegistry> sources,
            ObjectProvider<com.ash.drishtiplatform.api.kernel.quality.Quality> quality) {
        this.quality = quality;
        this.calendar = calendar;
        this.entitlements = entitlements;
        this.users = users;
        this.records = records;
        this.history = history;
        this.dates = dates;
        this.settings = settings;
        this.live = live;
        this.pivots = pivots;
        this.lenses = lenses;
        this.access = access;
        this.operations = operations;
        this.engines = engines;
        this.sources = sources;
    }

    @Override
    public com.ash.drishtiplatform.api.kernel.preview.Freshness freshness() {
        return kind -> {
            com.ash.drishtiplatform.framework.engine.source.SourceRegistry r = sources.getIfAvailable();
            return r == null ? java.util.Optional.empty() : r.staleSince(kind);
        };
    }

    @Override
    public com.ash.drishtiplatform.api.kernel.quality.Quality quality() {
        com.ash.drishtiplatform.api.kernel.quality.Quality q = quality.getIfAvailable();
        return q == null ? com.ash.drishtiplatform.api.kernel.quality.Quality.NONE : q;
    }

    @Override
    public com.ash.drishtiplatform.api.kernel.services.Engines engines() {
        com.ash.drishtiplatform.api.kernel.services.Engines e = engines.getIfAvailable();
        if (e == null) {
            throw new Refused(503, "ENG-5030", "this server hosts no engines");
        }
        return e;
    }

    @Override
    public Person person() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes a)) {
            throw new IllegalStateException("a person is the person of a request: there is no request on this thread");
        }
        HttpServletRequest req = a.getRequest();
        Principal p = req.getAttribute(Principal.ATTRIBUTE) instanceof Principal x ? x : Principal.anonymous("anonymous");
        AsOf asOf = AsOfResolver.read(req.getHeader(AsOfResolver.HEADER), req.getParameter("asOf"), req.getHeader(AsOfResolver.KNOWN_AT_HEADER),
                req.getParameter("knownAt"), calendar);
        java.util.List<String> scopes = req.getAttribute(TokenFilter.GRANT_ATTRIBUTE) instanceof TokenFilter.Grant g ? g.scopes() : null;
        return person(p, req.getHeader(EditionContext.HEADER), asOf, scopes);
    }

    /**
     * The person of an operation another node forwarded (KERNEL_AND_MODULES.md section 2.3): the identity its verified on-behalf-of claims
     * carry, and the lens, date box, known-at and token scopes the calling node's person had.
     */
    RequestPerson person(Principal p, String lens, String dateBox, String knownAt, java.util.List<String> scopes) {
        return person(p, lens, AsOfResolver.read(dateBox, null, knownAt, null, calendar), scopes);
    }

    private RequestPerson person(Principal p, String lens, AsOf asOf, java.util.List<String> scopes) {
        String display = "";
        com.ash.drishtiplatform.framework.identity.UserService us = users.getIfAvailable();
        if (us != null) {
            display = us.find(p.user()).map(u -> u.displayName() == null ? "" : u.displayName()).orElse("");
        }
        return new RequestPerson(p, display, entitlements.isAdmin(p), lens, asOf, scopes, calendar);
    }

    @Override
    public Records records() {
        return records;
    }

    @Override
    public History history() {
        return history;
    }

    @Override
    public BusinessDates dates() {
        return dates;
    }

    @Override
    public PersonSettings settings() {
        return settings;
    }

    @Override
    public LiveQueries live() {
        return live;
    }

    @Override
    public Pivots pivots() {
        return pivots;
    }

    @Override
    public Lenses lenses() {
        return lenses;
    }

    @Override
    public Access access() {
        return access;
    }

    @Override
    public Operations operations() {
        return operations;
    }

    @Override
    public <V> PersonCache<V> cache(int size, long ttlMillis) {
        return new KernelPersonCache<>(size, ttlMillis);
    }
}
