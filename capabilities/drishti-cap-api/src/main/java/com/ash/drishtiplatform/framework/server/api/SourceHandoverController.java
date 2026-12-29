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
import com.ash.drishtiplatform.api.BulkRequest;
import com.ash.drishtiplatform.api.Handover;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.engine.source.SourceRouter;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Issues a hand-over ticket: how a worker process reads the bulk answer for a kind and a date (a mapped file for a worker the host
 * launched, otherwise a Flight ticket served as the caller). The ticket is bound to the calling user, is redeemed once and expires
 * ({@link com.ash.drishtiplatform.api.HandoverTickets}); the caller must be allowed to open the kind, and masks, limits and admission stay
 * with the server that redeems it. Writes nothing the caller could keep, so a personal API token may ask for it.
 */
@RestController
@RequestMapping("/api/v1/sources")
public class SourceHandoverController {

    private final SourceRouter router;
    private final Entitlements entitlements;

    public SourceHandoverController(SourceRouter router, Entitlements entitlements) {
        this.router = router;
        this.entitlements = entitlements;
    }

    /** What to hand over: the business date {@code on} (required), the {@code columns} (none = all) and one {@code vectors} column. */
    public record Ask(String on, List<String> columns, String vectors) {}

    @PostMapping("/{kind}/handover")
    public Handover issue(@PathVariable String kind, @RequestBody Ask ask, @RequestAttribute(Principal.ATTRIBUTE) Principal principal) {
        entitlements.requireOpen(principal, kind);
        if (ask == null || ask.on() == null || ask.on().isBlank()) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "name the business date to hand over: on = 2026-12-01");
        }
        LocalDate day;
        try {
            day = LocalDate.parse(ask.on());
        } catch (DateTimeParseException e) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "on is a business date (2026-12-01), not '" + ask.on() + "'");
        }
        List<SourcePlugin> readers = router.readers(kind);
        if (readers.isEmpty()) {
            throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "no source serves '" + kind + "': there is nothing to hand over");
        }
        java.util.List<String> asked = ask.columns() == null || ask.columns().isEmpty() ? null : ask.columns();
        if (router.overrides(kind, asked, AsOf.of(day)).touches(asked)) {
            // a hand-over gives the source's file or stream as it is: it would not show write-back's corrections, which every route does
            throw new DrishtiException(ErrorCode.BAD_REQUEST, kind + " on " + day + " has write-back corrections on the columns asked, and a hand-over "
                    + "gives the source's data as it is: read it through the data routes, which lay the corrections over");
        }
        BulkRequest request = new BulkRequest(kind, AsOf.of(day), ask.columns(),
                ask.vectors() == null || ask.vectors().isBlank() ? List.of() : List.of(ask.vectors()), null, null);
        for (SourcePlugin p : readers) {
            try {
                var h = p.handover(request, principal.user());
                if (h.isPresent()) {
                    Handover got = h.get();
                    // a mapped ticket redeemed through Flight ends with its own code: the hand-over says which, so no client matches words
                    return got.kind() == Handover.Kind.MAPPED_FILE && got.releaseCode() == null
                            ? new Handover(got.kind(), got.location(), got.ticket(), got.rows(), got.stamp(), ErrorCode.FLIGHT_TICKET_RELEASED.code())
                            : got;
                }
            } catch (DrishtiException e) {
                throw e;
            } catch (Exception e) {
                throw new DrishtiException(ErrorCode.SOURCE_FAILED, "the hand-over of '" + kind + "' failed: " + e.getMessage());
            }
        }
        throw new DrishtiException(ErrorCode.BAD_REQUEST,
                "no source of '" + kind + "' hands over here (no Flight endpoint is set and no mapped file is given to this caller): read it through the data routes");
    }
}
