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
package com.ash.drishtiplatform.framework.server.issues;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.identity.collab.Notice;
import com.ash.drishtiplatform.framework.server.collab.InboxHub;
import com.ash.drishtiplatform.framework.server.collab.InboxService;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * The one issue lifecycle (docs/guides/DATA_QUALITY.md, section 5): a failed check, a late or failed load, an engine's finding or a
 * person opens an issue; one issue per kind, business date and rule (a rerun updates it, never opens a second); it resolves by itself
 * when the rule passes again. Four states, no workflow designer. A person sees an issue only if they may open its kind; its sample keys
 * only if no row rule and no mask of theirs touches the kind's rows; every change is audited.
 */
public final class IssueService {

    /** The power to change an issue's state or owner (administrators hold it). */
    public static final String MANAGE = "issues:manage";
    /** The power a waive of a hold issue needs too: waiving a hold rule releases its hold. */
    public static final String RELEASE = "quality:release";
    /** The notice type of the issue notices (assigned, overdue). */
    public static final String NOTICE = "data-quality-issue";

    /** What a check, a load or an engine raises: the subject, the counts, the sample, the severity and the due date. */
    public record Raise(String source, String pack, String kind, LocalDate date, String rule, String title, List<String> columns, List<String> sampleKeys,
            String severity, long failing, String runId, String owner, LocalDate due) {}

    /** What a waive of a hold issue does with the hold: true when it is released now, false when it waits (four-eyes). */
    public interface HoldWaiver {
        boolean waive(Principal p, Issue issue, String reason);
    }

    private final IssueStore store;
    private final Entitlements entitlements;
    private final AuditLog audit;
    private final InboxService inbox;
    private final InboxHub hub;
    private final Clock clock;
    private final int dueHold;
    private final int dueWarn;
    private volatile HoldWaiver waiver = (p, i, r) -> true;
    private volatile Function<LocalDate, LocalDate> nextBusinessDay = IssueService::nextWeekday;

    @SuppressWarnings("java:S107")
    public IssueService(IssueStore store, Entitlements entitlements, AuditLog audit, InboxService inbox, InboxHub hub, Clock clock, int dueHold, int dueWarn) {
        this.store = store;
        this.entitlements = entitlements;
        this.audit = audit;
        this.inbox = inbox;
        this.hub = hub;
        this.clock = clock;
        this.dueHold = Math.max(0, dueHold);
        this.dueWarn = Math.max(0, dueWarn);
    }

    /** Data quality registers what a waive of a hold issue does (release the hold, or ask four-eyes). */
    public void holdWaiver(HoldWaiver w) {
        this.waiver = w;
    }

    /** Data quality registers the site's business calendar (the next business day after a date); weekdays without it. */
    public void businessDays(Function<LocalDate, LocalDate> next) {
        this.nextBusinessDay = next;
    }

    // ---- raised by the system ------------------------------------------------------------------------------------------------------

    /**
     * Opens or updates the issue of a kind, date and rule. A rerun updates the count, the sample and the last run; a resolved issue that
     * fails again reopens; a waived one stays waived until its "until" date has passed.
     */
    public Issue raise(Raise r) {
        long now = clock.millis();
        Issue there = store.find(r.kind(), r.date(), r.rule()).orElse(null);
        if (there == null) {
            LocalDate due = r.due() != null ? r.due() : dueFrom(today(), "hold".equals(r.severity()) ? dueHold : dueWarn);
            Issue made = store.add(new Issue(null, 0, r.title(), r.source(), r.pack(), r.kind(), r.date(), r.rule(), r.columns(), cut(r.sampleKeys()),
                    sev(r.severity()), Issue.OPEN, blank(r.owner()), due, null, null, null, "system", now, now, r.runId(), r.failing()));
            audit.record("system", "data-issue-opened", made.kind() + " " + made.date(), made.id() + " " + made.rule() + ": " + made.failing() + " failing");
            if (made.owner() != null) {
                tell(made.owner(), made, "assigned to you: " + made.id() + " " + made.title(), "system");
            }
            return made;
        }
        Issue seen = there.seen(sev(r.severity()), r.runId(), r.failing(), cut(r.sampleKeys()), r.columns(), now);
        boolean waiverOver = Issue.WAIVED.equals(there.state()) && there.waivedUntil() != null && today().isAfter(there.waivedUntil());
        if (Issue.RESOLVED.equals(there.state()) || waiverOver) {
            seen = seen.with(Issue.OPEN, seen.owner(), seen.due(), "failed-again", null, null, now);
            audit.record("system", "data-issue-reopened", seen.kind() + " " + seen.date(), seen.id() + " failed again in " + r.runId());
        }
        store.update(seen);
        return seen;
    }

    /** How many issues of a kind on a date are live (the mark's count; the reader may open the kind, as the answer it marks shows). */
    public int liveCount(String kind, LocalDate date) {
        return store.liveCount(kind, date);
    }

    /** The rule passed: a live issue of the kind, date and rule resolves by itself. */
    public void passed(String kind, LocalDate date, String rule, String runId) {
        store.find(kind, date, rule).filter(Issue::live).ifPresent(i -> {
            Issue done = i.seen(i.severity(), runId, 0, List.of(), i.columns(), clock.millis())
                    .with(Issue.RESOLVED, i.owner(), i.due(), "passed", "resolved by itself: the rule passed in " + runId, null, clock.millis());
            store.update(done);
            audit.record("system", "data-issue-resolved", kind + " " + date, i.id() + " resolved by itself (" + runId + ")");
        });
    }

    /** Tells the owners of overdue live issues, once a day per issue (one node does it: the store marks the day). Returns how many were told. */
    public int remindOverdue() {
        LocalDate today = today();
        int n = 0;
        for (String state : List.of(Issue.OPEN, Issue.ACKNOWLEDGED)) {
            for (Issue i : store.list(state, null, 5000)) {
                if (i.owner() != null && i.due() != null && today.isAfter(i.due()) && store.remind(i.id(), today)) {
                    n += tell(i.owner(), i, "overdue since " + i.due() + ": " + i.id() + " " + i.title(), "system") ? 1 : 0;
                }
            }
        }
        return n;
    }

    // ---- a person's actions --------------------------------------------------------------------------------------------------------

    /** Opens an issue by hand (source {@code person}); the person must hold issues:manage and may open the kind. */
    public Issue open(Principal p, String pack, String kind, LocalDate date, String rule, String title, String severity) {
        requireManage(p);
        entitlements.requireOpen(p, kind);
        if (title == null || title.isBlank() || title.length() > 200) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "an issue needs a title of at most 200 characters");
        }
        String r = rule == null || rule.isBlank() ? "person:" + clock.millis() : rule.strip();
        Issue i = raise(new Raise("person", pack == null ? "" : pack, kind, date, r, title.strip(), List.of(), List.of(), sev(severity), 0, null, null, null));
        audit.record(p.user(), "data-issue-opened-by-person", kind + " " + date, i.id() + ": " + i.title());
        return i;
    }

    /**
     * An action on an issue: {@code acknowledge}, {@code resolve}, {@code waive}, {@code reopen} or {@code assign}. {@code DRS-4093} when
     * the state does not allow it; a waive needs a reason (and the release power for a hold issue, whose hold it releases).
     */
    public Issue act(Principal p, String id, String action, String reason, String user, LocalDate until) {
        requireManage(p);
        Issue i = visible(p, id);
        long now = clock.millis();
        String why = reason == null ? null : reason.strip();
        if (why != null && why.length() > 1000) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "a reason is at most 1,000 characters");
        }
        Issue next = switch (action == null ? "" : action) {
            case "acknowledge" -> {
                need(Issue.OPEN.equals(i.state()), i, "acknowledged");
                yield i.with(Issue.ACKNOWLEDGED, i.owner() == null ? p.user() : i.owner(), i.due(), i.reasonCode(), i.reason(), null, now);
            }
            case "resolve" -> {
                need(i.live(), i, "resolved");
                yield i.with(Issue.RESOLVED, i.owner(), i.due(), "resolved", why, null, now);
            }
            case "waive" -> {
                need(i.live(), i, "waived");
                if (why == null || why.isEmpty()) {
                    throw new DrishtiException(ErrorCode.ISSUE_STATE_REFUSED, "say why the issue is waived");
                }
                if ("hold".equals(i.severity())) {
                    if (!entitlements.holds(p, RELEASE)) {
                        throw new DrishtiException(ErrorCode.FORBIDDEN, p.user() + " does not hold the permission " + RELEASE
                                + ": waiving a hold rule releases its data hold (Admin -> Roles)");
                    }
                    if (!waiver.waive(p, i, why)) {
                        audit.record(p.user(), "data-issue-waive-asked", i.kind() + " " + i.date(), i.id() + ": the release of its hold waits for approval");
                        yield i.with(i.state(), i.owner(), i.due(), "waive-asked", why, until, now);
                    }
                }
                yield i.with(Issue.WAIVED, i.owner(), i.due(), "waived", why, until, now);
            }
            case "reopen" -> {
                need(Issue.RESOLVED.equals(i.state()) || Issue.WAIVED.equals(i.state()), i, "reopened");
                yield i.with(Issue.OPEN, i.owner(), i.due(), "reopened", why, null, now);
            }
            case "assign" -> {
                need(i.live(), i, "assigned");
                String to = blank(user);
                yield i.with(i.state(), to, i.due(), i.reasonCode(), i.reason(), i.waivedUntil(), now);
            }
            default -> throw new DrishtiException(ErrorCode.BAD_REQUEST, "an action is acknowledge, resolve, waive, reopen or assign");
        };
        store.update(next);
        audit.record(p.user(), "data-issue-" + action, i.kind() + " " + i.date(), i.id() + ": " + i.state() + " -> " + next.state()
                + (why == null || why.isEmpty() ? "" : " (" + why + ")") + ("assign".equals(action) ? " owner " + next.owner() : ""));
        if ("assign".equals(action) && next.owner() != null && !next.owner().equals(p.user())) {
            tell(next.owner(), next, "assigned to you: " + next.id() + " " + next.title(), p.user());
        }
        return next;
    }

    /** One issue the person may see, or {@code 404}. */
    public Issue visible(Principal p, String id) {
        Issue i = store.get(id).orElse(null);
        if (i == null || !entitlements.mayOpen(p, i.kind())) {
            throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "no issue " + id);
        }
        return i;
    }

    /** The issues a person may see: state (null: every), kind (null: every), mine (owned by them), at most {@code limit}. */
    public List<Issue> list(Principal p, String state, String kind, boolean mine, int limit) {
        if (state != null && !Issue.STATES.contains(state) && !"live".equals(state)) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "state is open, acknowledged, resolved, waived or live");
        }
        Predicate<Issue> keep = i -> entitlements.mayOpen(p, i.kind()) && (!mine || p.user().equals(i.owner()))
                && (!"live".equals(state) || i.live());
        List<Issue> out = new ArrayList<>();
        for (Issue i : store.list("live".equals(state) ? null : state, kind, Math.max(limit * 4, 200))) {
            if (keep.test(i)) {
                out.add(i);
                if (out.size() >= limit) {
                    break;
                }
            }
        }
        return out;
    }

    /**
     * The issue as this reader may see it: its failing count and sample keys only when no row rule and no mask of theirs touches the kind
     * or the issue's columns (else no count and no key: the count is over every row of the kind and date, not only theirs). Never a value
     * of a row.
     */
    public Map<String, Object> view(Principal p, Issue i) {
        boolean limited = entitlements.limitedReader(p, i.kind());     // a row rule, a limited role or node grants short of every node
        boolean masked = i.columns().stream().anyMatch(c -> entitlements.masked(p, c));
        boolean keys = !limited && !masked;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", i.id());
        m.put("title", i.title());
        m.put("source", i.source());
        m.put("pack", i.pack());
        m.put("kind", i.kind());
        m.put("date", i.date().toString());
        m.put("rule", i.rule());
        m.put("columns", i.columns());
        m.put("severity", i.severity());
        m.put("state", i.state());
        m.put("owner", i.owner());
        m.put("due", i.due() == null ? null : i.due().toString());
        m.put("overdue", i.live() && i.due() != null && today().isAfter(i.due()));
        m.put("reasonCode", i.reasonCode());
        m.put("reason", i.reason());
        m.put("waivedUntil", i.waivedUntil() == null ? null : i.waivedUntil().toString());
        m.put("openedBy", i.openedBy());
        m.put("openedAt", java.time.Instant.ofEpochMilli(i.openedAtMs()).toString());
        m.put("updatedAt", java.time.Instant.ofEpochMilli(i.updatedAtMs()).toString());
        m.put("lastRun", i.lastRun());
        m.put("failing", keys ? i.failing() : null);
        m.put("failingWords", keys ? i.failing() + " row" + (i.failing() == 1 ? "" : "s") + " fail" + (i.failing() == 1 ? "s" : "")
                : masked ? "no count is shown: a column of the rule is masked for you" : "no count is shown: your access covers part of the rows");
        m.put("countsHidden", !keys);
        m.put("sampleKeys", keys ? i.sampleKeys() : List.of());
        m.put("keysHidden", !keys && !i.sampleKeys().isEmpty());
        m.put("thread", Map.of("kind", i.kind(), "id", i.threadEntity()));
        return m;
    }

    // ---- helpers -------------------------------------------------------------------------------------------------------------------

    private void requireManage(Principal p) {
        if (!entitlements.holds(p, MANAGE)) {
            throw new DrishtiException(ErrorCode.FORBIDDEN, p.user() + " does not hold the permission " + MANAGE + " (Admin -> Roles: a role with it)");
        }
    }

    private static void need(boolean ok, Issue i, String to) {
        if (!ok) {
            throw new DrishtiException(ErrorCode.ISSUE_STATE_REFUSED, i.id() + " is " + i.state() + ": it cannot be " + to);
        }
    }

    /** An inbox notice to one person who may open the kind: ids, the rule and counts, never a key or a value. */
    private boolean tell(String user, Issue i, String line, String actor) {
        try {
            Notice n = inbox.add(new Notice(0, user, clock.instant(), NOTICE, i.kind(), i.date().toString(), line, null, i.pack(), null, actor, null));
            hub.publish(n);
            return true;
        } catch (RuntimeException e) {
            org.slf4j.LoggerFactory.getLogger(IssueService.class).warn("could not tell {} about issue {}: {}", user, i.id(), e.getMessage());
            return false;
        }
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(ZoneOffset.UTC));
    }

    private LocalDate dueFrom(LocalDate from, int days) {
        LocalDate d = from;
        for (int k = 0; k < days; k++) {
            d = nextBusinessDay.apply(d);
        }
        return d;
    }

    static LocalDate nextWeekday(LocalDate d) {
        LocalDate n = d.plusDays(1);
        while (n.getDayOfWeek() == DayOfWeek.SATURDAY || n.getDayOfWeek() == DayOfWeek.SUNDAY) {
            n = n.plusDays(1);
        }
        return n;
    }

    private static List<String> cut(List<String> keys) {
        List<String> k = keys == null ? List.of() : keys;
        return k.size() > 20 ? k.subList(0, 20) : k;
    }

    private static String sev(String s) {
        return "hold".equals(s) ? "hold" : "warn";
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
