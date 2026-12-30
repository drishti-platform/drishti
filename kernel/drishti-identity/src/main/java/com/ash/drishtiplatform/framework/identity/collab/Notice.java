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
package com.ash.drishtiplatform.framework.identity.collab;

import java.time.Instant;

/**
 * One inbox row: a pointer to a share or comment, never its content or any data value. The text a reader sees is rendered
 * when read, for the reader's current rights.
 *
 * @param seq monotonic row number (the SSE event id); 0 before it is stored
 * @param username the recipient
 * @param type {@code share}, {@code mention}, {@code reply}, {@code thread}, {@code moderation}, {@code load}, {@code bi-*} (governance) or {@code alert} (an alert on a number or a board tile)
 * @param kind entity kind
 * @param entityId entity id
 * @param panelId a panel, or null
 * @param shareId the share, or null
 * @param threadId the thread, or null
 * @param commentId the comment, or null
 * @param actor who caused it
 * @param readAt when it was read, or null
 * @param noticeKind for a module's notice ({@code type} {@value #MODULE}), the kind its manifest declares ({@code loads.failed}); else null
 * @param fields for a module's notice, its declared facts as JSON (at most 4 KB; keys and small facts, never a row value); else null
 */
public record Notice(long seq, String username, Instant at, String type, String kind, String entityId, String panelId, String shareId,
        String threadId, String commentId, String actor, Instant readAt, String noticeKind, String fields) {

    public static final String SHARE = "share";
    /** The type of a notice a module raised (KV-D1 D1-12): its rows are kept apart from the shares' ({@code inbox.keep} counts them apart). */
    public static final String MODULE = "module";

    /** A share, mention, reply or other row of the collaboration layer (no module kind, no fields). */
    public Notice(long seq, String username, Instant at, String type, String kind, String entityId, String panelId, String shareId, String threadId,
            String commentId, String actor, Instant readAt) {
        this(seq, username, at, type, kind, entityId, panelId, shareId, threadId, commentId, actor, readAt, null, null);
    }

    /** Whether a module raised it. */
    public boolean module() {
        return MODULE.equals(type);
    }

    public Notice withSeq(long s) {
        return new Notice(s, username, at, type, kind, entityId, panelId, shareId, threadId, commentId, actor, readAt, noticeKind, fields);
    }

    public Notice withRead(Instant when) {
        return new Notice(seq, username, at, type, kind, entityId, panelId, shareId, threadId, commentId, actor, when, noticeKind, fields);
    }
}
