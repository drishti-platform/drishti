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

import java.time.Instant;
import java.util.List;

/** The audit trail: who did what, to whom, and when. Kept in the identity database ({@link JpaAuditLog}). */
public interface AuditLog {

    /**
     * @param at when
     * @param actor who did it ({@code system} for the seeder)
     * @param action what ({@code login}, {@code login-failed}, {@code user-created}, ...)
     * @param subject the user (or role, Sutra, cache) it concerns
     * @param detail extra context, never a password
     */
    record Event(Instant at, String actor, String action, String subject, String detail) {}

    void record(String actor, String action, String subject, String detail);

    /**
     * Records events that waited together (a background writer's backlog), in their order. The audit trail keeps each event's own time and writes them
     * in few writes; a log that does not override this records them one by one, at the time of writing.
     */
    default void recordAll(List<Event> events) {
        events.forEach(e -> record(e.actor(), e.action(), e.subject(), e.detail()));
    }

    /**
     * As {@link #recordAll}, but returns only when every event is stored and throws when the store refuses one, instead of logging it: for an
     * action that must not happen without its record (a desktop grant's data.view lines, written before its first byte leaves). No default:
     * every store says how it fails, so none can lose such a record silently. A store that writes events one by one throws at the first
     * failure; the events before it may stay (a line for an action that was then refused, never an action without its line).
     */
    void recordAllOrThrow(List<Event> events);

    /** Newest first, at most {@code limit}, optionally only events about or by {@code subject}. */
    List<Event> recent(int limit, String subject);
}
