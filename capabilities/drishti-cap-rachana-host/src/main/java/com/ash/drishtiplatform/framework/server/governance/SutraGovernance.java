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
package com.ash.drishtiplatform.framework.server.governance;

import com.ash.drishtiplatform.framework.server.rachana.RachanaAsCaller;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.identity.UserService;
import com.ash.drishtiplatform.framework.rachana.SutraRegistry;
import com.ash.drishtiplatform.rachana.model.Sutra;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.security.SecurityProperties;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * The review workflow for Sutras (W19). Authors propose; approvers approve (the Sutra goes live) or reject with a
 * reason; authors may withdraw their own. With four-eyes on, nobody approves their own proposal. Approval refuses
 * when the live Sutra changed after the proposal was made, so a reviewer never approves against a stale diff.
 * Every step is audited.
 */
@Service
public class SutraGovernance {

    private final ProposalStore store;
    private final SutraRegistry sutras;
    private final Entitlements entitlements;
    private final GovernanceProperties props;
    private final SecurityProperties security;
    private final UserService users;

    private RachanaAsCaller asCaller;

    /** What each author may use of Rachana (not wired: nobody's modules, libraries or pack fragments, {@link RachanaAsCaller#of}). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void asCaller(RachanaAsCaller r) {
        this.asCaller = r;
    }

    public SutraGovernance(ProposalStore store, SutraRegistry sutras, Entitlements entitlements, GovernanceProperties props,
            SecurityProperties security, UserService users) {
        this.store = store;
        this.sutras = sutras;
        this.entitlements = entitlements;
        this.props = props;
        this.security = security;
        this.users = users;
    }

    private final java.util.List<ProposalListener> listeners = new java.util.concurrent.CopyOnWriteArrayList<>();
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(SutraGovernance.class);

    /** Registers a listener told after every proposal is made or decided. */
    public void addListener(ProposalListener l) {
        listeners.add(l);
    }

    private Proposal told(Proposal p) {
        for (ProposalListener l : listeners) {
            try {
                l.changed(p);
            } catch (RuntimeException e) {
                LOG.warn("proposal listener failed for {}: {}", p.id(), e.toString());
            }
        }
        return p;
    }

    public boolean enabled() {
        return props.enabled();
    }

    /** Validates the Sutra (it must be publishable as it stands) and records it as pending. */
    public Proposal propose(String text, String note, Principal p) {
        return propose(text, note, p, null);
    }

    /** As {@link #propose(String, String, Principal)}, with the evidence the workbench attaches (shown to reviewers). */
    public Proposal propose(String text, String note, Principal p, com.fasterxml.jackson.databind.JsonNode evidence) {
        requireAuthor(p);
        Sutra s = sutras.check(text, RachanaAsCaller.of(asCaller, p));   // what the author may use of Rachana: a hidden function is unknown, as anywhere
        if (!com.ash.drishtiplatform.framework.server.rachana.SutraSeen.seenName(sutras, entitlements, p, s.name())) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, s.name() + " is taken: choose another name");   // a module's Sutra that is not theirs
        }
        String base = sutras.source(s.name(), s.version()).orElse("");
        if (base.equals(text)) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, s.id() + " is already live exactly as proposed");
        }
        Proposal made = store.create(s.name(), s.version(), text, base, note == null ? "" : note.trim(), p.user(), evidence);
        users.recordAudit(p.user(), "sutra-proposed", s.id(), made.id() + (made.note().isEmpty() ? "" : ": " + made.note()));
        return told(made);
    }

    public Proposal approve(String id, String comment, Principal p) {
        requireApprover(p);
        get(id, p);                                                    // one they may not know of is a proposal that does not exist
        Proposal done = store.decide(id, current -> {
            if (secondPerson(current) && same(current.author(), p.user())) {
                throw new DrishtiException(ErrorCode.FOUR_EYES, "four eyes: " + p.user() + " proposed " + id + " and cannot approve it");
            }
            if (!sutras.source(current.name(), current.version()).orElse("").equals(current.baseText())) {
                throw new DrishtiException(ErrorCode.PROPOSAL_CONFLICT, current.name() + "@" + current.version()
                        + " changed after " + id + " was proposed; reject it and propose again from the live version");
            }
        }, () -> save(store.require(id).text()), Proposal.APPROVED, p.user(), comment);
        users.recordAudit(p.user(), "sutra-approved", done.name() + "@" + done.version(), id + " by " + done.author());
        return told(done);
    }

    public Proposal reject(String id, String comment, Principal p) {
        requireApprover(p);
        get(id, p);                                                    // one they may not know of is a proposal that does not exist
        if (comment == null || comment.isBlank()) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "say why the proposal is rejected");
        }
        Proposal done = store.decide(id, c -> { }, () -> { }, Proposal.REJECTED, p.user(), comment);
        users.recordAudit(p.user(), "sutra-rejected", done.name() + "@" + done.version(), id + ": " + comment.trim());
        return told(done);
    }

    public Proposal withdraw(String id, Principal p) {
        Proposal done = store.decide(id, c -> {
            if (!same(c.author(), p.user()) && !entitlements.isAdmin(p)) {
                throw new DrishtiException(ErrorCode.FORBIDDEN, "only " + c.author() + " can withdraw " + id);
            }
        }, () -> { }, Proposal.WITHDRAWN, p.user(), "withdrawn");
        users.recordAudit(p.user(), "sutra-withdrawn", done.name() + "@" + done.version(), id);
        return told(done);
    }

    /** The proposals {@code p} may read: none of a Sutra they may not know of ({@link com.ash.drishtiplatform.framework.server.rachana.SutraSeen}). */
    public List<Proposal> list(String status, String name, Principal p) {
        requireReader(p);
        return store.list(status, name).stream().filter(x -> seen(p, x)).toList();
    }

    /** One proposal; one of a Sutra {@code p} may not know of is read as a proposal that does not exist. */
    public Proposal get(String id, Principal p) {
        requireReader(p);
        Proposal pr = store.require(id);
        if (!seen(p, pr)) {
            throw new DrishtiException(ErrorCode.PROPOSAL_NOT_FOUND, "no Sutra proposal '" + id + "'");
        }
        return pr;
    }

    private boolean seen(Principal p, Proposal pr) {
        return com.ash.drishtiplatform.framework.server.rachana.SutraSeen.seenName(sutras, entitlements, p, pr.name());
    }

    /**
     * For a proposal of a new version: the text of the latest earlier version (what the new version changes), so a
     * reviewer sees a diff rather than the whole Sutra; empty when there is none, or the proposal changes a live version.
     */
    public String previousText(Proposal pr) {
        if (!liveText(pr).isEmpty()) {
            return "";
        }
        return sutras.versions(pr.name()).stream().filter(v -> v < pr.version()).max(Integer::compare)
                .flatMap(v -> sutras.source(pr.name(), v)).orElse("");
    }

    /**
     * What a proposal is compared with, whatever its status: the text it was proposed on (a change to a live version), else the latest
     * version before it (a new version), else nothing. Once approved, the live text is the proposal itself, so it is never the base.
     */
    public String comparedWith(Proposal pr) {
        if (pr.baseText() != null && !pr.baseText().isEmpty()) {
            return pr.baseText();
        }
        return sutras.versions(pr.name()).stream().filter(v -> v < pr.version()).max(Integer::compare).flatMap(v -> sutras.source(pr.name(), v)).orElse("");
    }

    /** The live text of the proposal's Sutra now (empty when that version is new). */
    public String liveText(Proposal pr) {
        return sutras.source(pr.name(), pr.version()).orElse("");
    }

    /** Whether {@code p} may approve {@code pr} now (for the console's buttons; the server checks again). */
    public boolean mayApprove(Proposal pr, Principal p) {
        return pr.pending() && entitlements.mayApprove(p) && !(secondPerson(pr) && same(pr.author(), p.user()));
    }

    /** User names compared the way sign-in canonicalises them (trimmed, lower case), so a differently spelled name is the same person. */
    public static boolean same(String a, String b) {
        return a != null && b != null && a.trim().toLowerCase(java.util.Locale.ROOT).equals(b.trim().toLowerCase(java.util.Locale.ROOT));
    }

    /**
     * The evidence as {@code p} may see it: the author's notes only for the author and for someone who may approve, and the names of
     * reference samples (they carry entity ids) only for someone who may open that kind; others see {@code kind (reference)}.
     */
    public com.fasterxml.jackson.databind.JsonNode evidenceFor(Proposal pr, Principal p) {
        com.fasterxml.jackson.databind.JsonNode ev = pr.evidence();
        if (ev == null || !ev.isObject()) {
            return ev;
        }
        com.fasterxml.jackson.databind.node.ObjectNode out = ev.deepCopy();
        if (!(same(pr.author(), p.user()) || entitlements.mayApprove(p))) {
            out.remove("notes");
        }
        java.util.List<String[]> hidden = new java.util.ArrayList<>();      // {name, id, label} of references this viewer may not open
        ev.path("refSamples").forEach(r -> {
            if (!entitlements.mayOpen(p, r.path("kind").asText())) {
                hidden.add(new String[] {r.path("name").asText(), r.path("id").asText(), r.path("kind").asText() + " (reference)"});
            }
        });
        out.remove("refSamples");
        if (hidden.isEmpty()) {
            return out;
        }
        String text = out.toString();      // names, and the ids that error messages of the check matrix quote
        for (String[] h : hidden) {
            text = text.replace(quote(h[0]), quote(h[2]));
            if (!h[1].isEmpty()) {
                text = text.replace(h[1], "***");
            }
        }
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper().readTree(text);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String quote(String text) {
        return com.fasterxml.jackson.databind.node.TextNode.valueOf(text).toString();
    }

    public boolean stale(Proposal pr) {
        return pr.pending() && !liveText(pr).equals(pr.baseText());
    }

    /**
     * Whether another person must decide this proposal: always for a generated view (evidence {@code source: genui}: GenUI design D9, four eyes whatever
     * {@code drishti.governance.four-eyes} says), otherwise when the setting is on; both only while security is on (without sign-in there are no two people).
     */
    private boolean secondPerson(Proposal pr) {
        boolean generated = pr.evidence() != null && "genui".equals(pr.evidence().path("source").asText(""));
        return security.enabled() && (props.fourEyes() || generated);
    }

    private void save(String text) {
        try {
            sutras.save(text);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void requireAuthor(Principal p) {
        if (!entitlements.mayAuthor(p)) {
            throw new DrishtiException(ErrorCode.FORBIDDEN, p.user() + " is not a Sutra author");
        }
    }

    private void requireApprover(Principal p) {
        if (!entitlements.mayApprove(p)) {
            throw new DrishtiException(ErrorCode.FORBIDDEN, p.user() + " may not approve Sutras");
        }
    }

    private void requireReader(Principal p) {
        if (!entitlements.mayAuthor(p) && !entitlements.mayApprove(p)) {
            throw new DrishtiException(ErrorCode.FORBIDDEN, p.user() + " is neither a Sutra author nor an approver");
        }
    }
}
