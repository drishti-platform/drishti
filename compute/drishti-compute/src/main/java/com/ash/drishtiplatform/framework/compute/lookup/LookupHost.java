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
package com.ash.drishtiplatform.framework.compute.lookup;

import com.ash.drishtiplatform.api.compute.Viewer;
import com.ash.drishtiplatform.framework.compute.functions.WebGet;
import java.io.IOException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * What the server gives the {@code lookup} connector (docs/guides/WORLD_DATA_GUIDE.md, "Live lookup"): the person of the request, whether
 * they hold the permission to start a lookup, offline mode, compute, the pack function's call as the pack's own code, the host's write of the
 * cache rows into a lake, the web broker and audit. The server installs it with {@link LookupHub#install}; tests install their own. Nothing
 * here keeps anything per person.
 */
public interface LookupHost {

    /** The permission that starts a lookup (admin only as shipped: no shipped role lists it, every administrator holds it). */
    String PERMISSION = "data:lookup";

    /** One cache row as the host writes it: the id, the document as JSON, the promoted columns. */
    record Row(String id, String doc, Map<String, Object> columns) {
    }

    /** The person of the request being served, if any. */
    Optional<Viewer> viewer();

    /** Whether the person may start a lookup ({@link #PERMISSION}). */
    boolean mayLookup(Viewer viewer);

    /** Offline mode ({@code DRISHTI_OFFLINE}). */
    boolean offline();

    /** Why the pack function cannot be called now (compute off, the function off, in words); empty when it can. */
    Optional<String> functionOff(String ref);

    /** Calls the pack function {@code ref} as {@code pack:<pack>} with the parameters, within {@code budget}: its first row by column. */
    Map<String, String> call(String ref, String pack, Map<String, Object> params, Duration budget) throws Exception;

    /** The business today: the date what is fetched now is kept under, the one a load that names no date gets (never a date it refuses). */
    LocalDate businessToday();

    /** Appends the rows to the table {@code domain.kind} of {@code lake}, business date {@code date}, in one commit. */
    void write(String lake, String domain, String kind, LocalDate date, List<Row> rows, List<String> promote) throws IOException;

    /** Why the table {@code domain.kind} of {@code lake} cannot be written (the lake or its entry missing); empty when it can. */
    Optional<String> tableProblem(String lake, String domain, String kind);

    /** The web broker the pack function's {@code ctx.call} reaches; null when this server has none. */
    WebGet web();

    /** One audit line. */
    void audit(String user, String action, String subject, String detail);

    /** No server (a test of the connector alone): nobody, nothing callable, nothing written. */
    LookupHost NONE = new LookupHost() {
        @Override
        public Optional<Viewer> viewer() {
            return Viewer.current();
        }

        @Override
        public boolean mayLookup(Viewer viewer) {
            return false;
        }

        @Override
        public boolean offline() {
            return false;
        }

        @Override
        public Optional<String> functionOff(String ref) {
            return Optional.of("this server has no function catalogue");
        }

        @Override
        public Map<String, String> call(String ref, String pack, Map<String, Object> params, Duration budget) {
            throw new IllegalStateException("this server has no function catalogue");
        }

        @Override
        public LocalDate businessToday() {
            return LocalDate.now(java.time.ZoneOffset.UTC);     // nothing is written without a server
        }

        @Override
        public void write(String lake, String domain, String kind, LocalDate date, List<Row> rows, List<String> promote) throws IOException {
            throw new IOException("this server writes no lake");
        }

        @Override
        public Optional<String> tableProblem(String lake, String domain, String kind) {
            return Optional.of("this server writes no lake");
        }

        @Override
        public WebGet web() {
            return null;
        }

        @Override
        public void audit(String user, String action, String subject, String detail) {
        }
    };
}
