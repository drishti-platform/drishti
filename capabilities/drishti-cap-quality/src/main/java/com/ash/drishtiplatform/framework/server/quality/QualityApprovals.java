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
package com.ash.drishtiplatform.framework.server.quality;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.approvals.ApprovalSource;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The four-eyes release of a data hold in the one Approvals queue (kind {@code data-hold}, on only with
 * {@code drishti.quality.release.four-eyes=true}): a release asked for waits here; a second person with the release power, who neither
 * placed the hold nor asked, approves (released) or rejects (held again).
 */
public final class QualityApprovals implements ApprovalSource {

    private final QualityService quality;
    private final Entitlements entitlements;

    public QualityApprovals(QualityService quality, Entitlements entitlements) {
        this.quality = quality;
        this.entitlements = entitlements;
    }

    @Override
    public String kind() {
        return "data-hold";
    }

    @Override
    public String group() {
        return "data";
    }

    @Override
    public String label() {
        return "Data hold release";
    }

    @Override
    public boolean enabled() {
        return quality.settings().enabled() && quality.settings().fourEyes();
    }

    @Override
    public List<Item> items(Principal p, int limit) {
        List<Item> out = new ArrayList<>();
        for (QualityStore.Hold h : quality.releasing()) {
            if (out.size() >= limit) {
                break;
            }
            if (entitlements.mayOpen(p, h.kind())) {
                out.add(item(p, h));
            }
        }
        return out;
    }

    @Override
    public Detail detail(String id, Principal p) {
        QualityStore.Hold h = quality.releasing().stream().filter(x -> x.id().equals(id) && entitlements.mayOpen(p, x.kind())).findFirst()
                .orElseThrow(() -> new DrishtiException(ErrorCode.PROPOSAL_NOT_FOUND, "no data hold release '" + id + "' for you"));
        return new Detail(item(p, h), ApprovalSource.fieldDiff(List.of(ApprovalSource.row("state", "held", "released"))),
                List.of("official results of " + h.kind() + " " + h.date() + " may be published again", "scheduled sends that read it go again"),
                List.of("a person with the " + QualityService.RELEASE + " permission who neither placed the hold nor asked for its release decides"),
                Map.of("placedBy", h.placedBy(), "reason", h.reason(), "rule", h.rule() == null ? "" : h.rule()));
    }

    @Override
    public Item decide(String id, String action, String comment, Map<String, Object> params, Principal p) {
        QualityStore.Hold after = switch (action) {
            case "approve" -> quality.decide(p, id, true, comment);
            case "reject" -> {
                if (comment == null || comment.isBlank()) {
                    throw new DrishtiException(ErrorCode.BAD_REQUEST, "say why the release is rejected");
                }
                yield quality.decide(p, id, false, comment);
            }
            default -> throw new DrishtiException(ErrorCode.BAD_REQUEST, "a data hold release is approved or rejected");
        };
        return item(p, after);
    }

    private Item item(Principal p, QualityStore.Hold h) {
        boolean pending = QualityStore.Hold.RELEASING.equals(h.state());
        String asker = pending ? h.releasedBy() : null;
        boolean mayDecide = pending && entitlements.holds(p, QualityService.RELEASE) && !p.user().equals(asker) && !p.user().equals(h.placedBy());
        return new Item(kind(), h.id(), "Release the data hold on " + h.kind() + " " + h.date(), asker == null ? h.placedBy() : asker,
                Instant.ofEpochMilli(h.releasedAtMs() == null ? h.placedAtMs() : h.releasedAtMs()), pending ? PENDING : h.state(), h.releaseReason(), null,
                mayDecide, p.user().equals(asker), false, "/quality?kind=" + h.kind() + "&date=" + h.date(), pending ? null : h.releasedBy(),
                pending || h.releasedAtMs() == null ? null : Instant.ofEpochMilli(h.releasedAtMs()), null);
    }
}
