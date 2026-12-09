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

import java.util.Optional;

/**
 * A tamper-evidence seal kept apart from the rows it covers: {@code count} and {@code hash} under a key ({@code thread:<id>} the
 * number and last hash of a thread's revisions, {@code comment:<id>} the hash of the live comment row, {@code hold:<id>} and
 * {@code holds:head}, {@code audit:<id>} and {@code audit:head}). Evidence of change, not prevention.
 */
public record Seal(long count, String hash) {

    /** Where seals are kept: the identity database ({@link JpaSealStore}) or {@code seals.jsonl} ({@link FileSealStore}; {@code seals.log} before 2.9.4). */
    public interface Store {
        Optional<Seal> get(String key);

        void put(String key, Seal seal);

        /** Every seal (the one-time import into the content store reads it). */
        default java.util.Map<String, Seal> all() {
            return java.util.Map.of();
        }
    }
}
