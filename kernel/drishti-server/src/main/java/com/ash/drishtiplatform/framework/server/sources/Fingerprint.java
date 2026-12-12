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
package com.ash.drishtiplatform.framework.server.sources;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;

/**
 * A declared file's fingerprint (docs/architecture/EXTERNAL_MODELS design, "Refresh and drift"): the file's size and modification time, and a hash
 * of its schema (column names and types in file order). A file is "changed" when its size or time moved; its schema is "changed" when the schema
 * hash moved. No file content is hashed: a fingerprint is cheap enough to ask on every open.
 *
 * @param size bytes
 * @param modified epoch milliseconds
 * @param schema hex SHA-256 of {@code name:type} lines
 */
public record Fingerprint(long size, long modified, String schema) {

    /** The fingerprint of a file as inspected. */
    public static Fingerprint of(long size, long modified, Map<String, String> columns) {
        return new Fingerprint(size, modified, schemaHash(columns));
    }

    /** Hex SHA-256 of the columns, one {@code name:type} per line in order. */
    public static String schemaHash(Map<String, String> columns) {
        StringBuilder sb = new StringBuilder();
        columns.forEach((n, t) -> sb.append(n).append(':').append(t).append('\n'));
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(sb.toString().getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : d) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** True when the file itself moved (size or time), whatever its schema. */
    public boolean fileChanged(Fingerprint other) {
        return size != other.size || modified != other.modified;
    }

    /** True when the schema moved. */
    public boolean schemaChanged(Fingerprint other) {
        return !schema.equals(other.schema);
    }
}
