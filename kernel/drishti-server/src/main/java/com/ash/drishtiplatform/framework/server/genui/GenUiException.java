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

/** A refusal of the GenUI endpoint set: the HTTP status and the {@code {error:{code,message}}} body the Rachana kit's Drishti backend reads. */
public final class GenUiException extends RuntimeException {

    private final int status;
    private final String code;

    public GenUiException(int status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    /** An unknown or unseen thing: the same answer for both, so existence does not leak (never 403). */
    public static GenUiException notFound(String what) {
        return new GenUiException(404, "DRS-404", what + " not found");
    }

    public static GenUiException bad(String message) {
        return new GenUiException(400, "DRS-400", message);
    }

    /** The audit event of a publish could not be written: the board was removed again, and the reason is said as it is. */
    public static GenUiException notRecorded() {
        return new GenUiException(500, "DRS-500", "the board could not be recorded in the audit log, so it was not published (nothing was kept); try again later");
    }

    public int status() {
        return status;
    }

    public String code() {
        return code;
    }
}
