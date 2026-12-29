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
package com.ash.drishtiplatform.framework.server.genui.sandbox;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import java.util.List;
import java.util.Map;

/**
 * Where a code panel's {@code read} is answered (L3 contract 1.0, 4.2 rule 2): by the same data service, as the caller, that a Core panel of
 * that page uses: the tables the caller may use, their row rules and masks, the module switches. The bridge never names a table or a query of
 * its own: the entry is the page's stored data entry.
 */
public interface SandboxData {

    /** One window of rows and the total, each row a column → value object as the caller may see it (masked values as the mask). */
    record Rows(List<Map<String, Object>> rows, long total) {}

    /** Why a read is refused: a bridge code ({@code BR-403}, {@code BR-422}) and the words. */
    final class Refused extends RuntimeException {
        private final String code;

        public Refused(String code, String why) {
            super(why, null, false, false);
            this.code = code;
        }

        public String code() {
            return code;
        }
    }

    /** The keys a data entry named by a code panel's {@code reads} may hold (Rachana 1.12: {@code table}, and {@code key} naming its rows). */
    java.util.Set<String> ENTRY_KEYS = java.util.Set.of("table", "key");

    /**
     * The table a code panel's data entry reads: an entry of {@code {table}} with an optional {@code key} (a column name or a list of them,
     * the identity of its rows; the read itself is the whole table as the caller); any other key ({@code where}, {@code limit}, arguments,
     * {@code as}: refused by the compiler too, {@code RCH-2183}) or a malformed one is {@code BR-422}, never ignored.
     */
    static String table(Map<String, Object> entry) {
        if (entry == null || !(entry.get("table") instanceof String table) || table.isBlank() || !ENTRY_KEYS.containsAll(entry.keySet())) {
            throw new Refused("BR-422", "a code panel reads a data entry of the form {table: <name>, key: <column(s)>}");
        }
        Object key = entry.get("key");
        boolean keyOk = key == null && !entry.containsKey("key") || key instanceof String k && !k.isBlank()
                || key instanceof List<?> l && !l.isEmpty() && l.stream().allMatch(c -> c instanceof String k && !k.isBlank());
        if (!keyOk) {
            throw new Refused("BR-422", "a data entry's key is a column name or a list of column names");
        }
        return table;
    }

    /**
     * @param entry the page's stored data entry ({@code {table: <name>}}, optionally with {@code key}; see {@link #table})
     * @param bind  the page state, already checked against the declared types
     */
    Rows read(Principal who, Map<String, Object> entry, Map<String, Object> bind, int start, int size);
}
