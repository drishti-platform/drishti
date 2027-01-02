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

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.EntityHit;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.framework.engine.ViewPipeline;
import com.ash.drishtiplatform.rachana.control.ControlValues;
import com.ash.drishtiplatform.framework.engine.command.RecentEntities;
import com.ash.drishtiplatform.rachana.view.ViewModel;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Entity views. Opening a view also records it in the user's recent list for the type-ahead. */
@RestController
@RequestMapping("/api/v1/views")
public class ViewController {

    private final ViewPipeline pipeline;
    private final RecentEntities recents;
    private final Timer timer;
    private final Entitlements entitlements;

    private final PageTimes pageTimes;

    private com.ash.drishtiplatform.framework.server.edition.EditionCommands edition = com.ash.drishtiplatform.framework.server.edition.EditionCommands.NONE;

    /** The edition's command allow-list (LENSES.md › The design); none: every command shown. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setEdition(com.ash.drishtiplatform.framework.server.edition.EditionCommands edition) {
        this.edition = edition;
    }

    public ViewController(ViewPipeline pipeline, RecentEntities recents, MeterRegistry meters, Entitlements entitlements, PageTimes pageTimes) {
        this.pipeline = pipeline;
        this.pageTimes = pageTimes;
        this.recents = recents;
        this.entitlements = entitlements;
        this.timer = Timer.builder("drishti.view").description("Time to build an entity view")
                .publishPercentiles(0.5, 0.95, 0.99).register(meters);
    }

    /** Says, on a page's answer, that a row rule limits the reader's view of its kind (docs/architecture/KERNEL_AND_MODULES.md section 19.10). */
    public static final String LIMITED = "Drishti-Limited-View";

    @GetMapping("/{kind}/{id}")
    public ViewModel view(@PathVariable String kind, @PathVariable String id, AsOf asOf,
            @RequestAttribute(Principal.ATTRIBUTE) Principal principal, jakarta.servlet.http.HttpServletRequest request,
            jakarta.servlet.http.HttpServletResponse response) {
        entitlements.requireOpenKind(principal, kind);
        edition.requireKind(kind);                                    // a page of a command the edition hides: DRS-4023
        if (entitlements.limited(principal, kind)) {
            response.setHeader(LIMITED, "true");                        // what the page offers with a limited view (raw, exports, comments) refuses
        }
        EntityRef ref = EntityRef.of(kind, id);
        long started = System.nanoTime();
        var chosen = ViewEventController.chosen(registry, designs, asCaller, principal, kind, request);   // ?sutra=book-desk, or ?design=<id>: the reader's own
        ViewModel v = entitlements.restrict(principal, timer.record(() -> pipeline.view(ref, asOf, entitlements.viewer(principal, request),
                ControlValues.of(request.getParameterMap()), chosen)));
        pageTimes.record(kind, System.nanoTime() - started);
        String subtitle = v.title().pill() == null ? kind : v.title().pill().replace("Trade · ", "")
                + (v.title().with() == null ? "" : " · " + v.title().with().text());
        recents.touch(principal.user(), new EntityHit(ref, v.title().id(), subtitle));
        v = com.ash.drishtiplatform.framework.server.edit.EditNotes.annotate(edits == null ? null : edits.getIfAvailable(), v, ref, asOf);   // overlays laid over it
        com.ash.drishtiplatform.framework.server.net.NetServedBy sb = servedBy == null ? null : servedBy.getIfAvailable();
        return sb == null ? v : sb.annotate(principal, v);       // Drishti*net: the node that answered, for administrators only
    }

    /** The source router, for a link to a trade of a switched-off source (absent in a test that makes the controller itself). */
    private com.ash.drishtiplatform.framework.engine.source.SourceRouter router;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void router(com.ash.drishtiplatform.framework.engine.source.SourceRouter r) {
        this.router = r;
    }

    /** The trading systems switched off that feed {@code kind}: a link to one of their records opens a plain "source X is switched off" page. */
    @GetMapping("/switched-off/{kind}")
    public java.util.Map<String, Object> switchedOff(@PathVariable String kind) {
        java.util.Set<String> off = router == null ? java.util.Set.of() : router.excluded(kind);
        return java.util.Map.of("kind", kind, "excludes", off);
    }

    /** Write-back: "How this view was built" names the overlays laid over the record (absent in a test that makes the controller itself). */
    private org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.server.edit.EditRuntime> edits;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void edits(org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.server.edit.EditRuntime> e) {
        this.edits = e;
    }

    /** The Sutras, for a view drawn with one the reader names (absent in a test that makes the controller itself). */
    private com.ash.drishtiplatform.framework.rachana.SutraRegistry registry;

    /** The Designs, for a view drawn with the reader's own Design ({@code ?design=<id>}). */
    private com.ash.drishtiplatform.framework.identity.design.DesignService designs;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void designs(com.ash.drishtiplatform.framework.identity.design.DesignService d) {
        this.designs = d;
    }

    private com.ash.drishtiplatform.framework.server.rachana.RachanaAsCaller asCaller;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void asCaller(com.ash.drishtiplatform.framework.server.rachana.RachanaAsCaller r) {
        this.asCaller = r;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void registry(com.ash.drishtiplatform.framework.rachana.SutraRegistry r) {
        this.registry = r;
    }

    /** Drishti*net's line naming the node that answered (absent in a test that makes the controller itself). */
    private org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.server.net.NetServedBy> servedBy;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void servedBy(org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.server.net.NetServedBy> s) {
        this.servedBy = s;
    }
}
