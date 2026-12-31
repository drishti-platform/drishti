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
package com.ash.drishtiplatform.framework.server.desktop;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A desktop grant refused in words (browser analytics): an HTTP status, a {@code DSK-} code and the words the page shows. A grant is refused
 * whole, never cut short and never masked: nothing has been sent when one is thrown.
 */
public final class DesktopRefusal extends RuntimeException {

    /** Not a person's console session (an API token, an embedded view, a GenUI board, the sandbox site, a forwarded call). */
    public static final String SESSION = "DSK-401";
    /** A kind the source reads is not allowed on the desktop here (not on the steward's list, or its contract says {@code desktop: never}). */
    public static final String KIND = "DSK-403";
    /** A column that does not exist, or that its contract keeps on the server. */
    public static final String COLUMN = "DSK-404";
    /** A column masked for this person, for every row or for some. */
    public static final String MASKED = "DSK-405";
    /** A text column with more distinct values than a dimension may hold. */
    public static final String DISTINCT = "DSK-406";
    /** The ask itself does not read (no source, no column, a bad scope). */
    public static final String ASK = "DSK-400";
    /** More rows or bytes than a grant may hold. */
    public static final String TOO_BIG = "DSK-413";
    /** More grants a minute than this person may take on this node. */
    public static final String RATE = "DSK-429";
    /** Too many grants being built or sent on this node now. */
    public static final String BUSY = "DSK-430";
    /** A source wrote something other than what it declared. */
    public static final String SOURCE = "DSK-502";
    /** The audit trail refused the grant's lines. */
    public static final String AUDIT = "DSK-503";

    private final int status;
    private final String code;
    private final long retryAfter;

    public DesktopRefusal(int status, String code, String words) {
        this(status, code, words, 0);
    }

    public DesktopRefusal(int status, String code, String words, long retryAfterSeconds) {
        super(words, null, false, false);
        this.status = status;
        this.code = code;
        this.retryAfter = retryAfterSeconds;
    }

    /** The HTTP status. */
    public int status() {
        return status;
    }

    /** The {@code DSK-} code. */
    public String code() {
        return code;
    }

    /** Seconds to wait before asking again (a 429), else 0. */
    public long retryAfter() {
        return retryAfter;
    }

    /** {@code {code, words}}: one refusal as an estimate lists it. */
    public Map<String, Object> asMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("code", code);
        m.put("words", getMessage());
        return m;
    }

    /** The problem answer: {@code {title, status, code, detail}}. */
    public Map<String, Object> problem() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("title", status == 404 ? "not found" : status == 429 ? "too many requests" : status >= 500 ? "refused" : "forbidden");
        m.put("status", status);
        m.put("code", code);
        m.put("detail", getMessage());
        return m;
    }

    /** What every route answers while the switch is off, and for a source that is unknown or not open to the person: the same words. */
    public static DesktopRefusal notFound() {
        return new DesktopRefusal(404, "DRS-404", "not found");
    }
}
