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
package com.ash.drishtiplatform.framework.common.sources;

import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The content sniffers of the upload door, one per file ending (KG-2 fix 8): a contract's {@code accept} names only endings this table holds (the
 * kernel API's {@code ActionContract.SNIFFED} is the same list; a test compares the two). Each sniffer reads the first bytes and answers the media
 * type or refuses in words: an ending says what the content must be, and content that is something else (a program, an archive under a text
 * name, binary under a text name) is refused. Nothing is decided by the name alone.
 */
public final class UploadSniffers {

    private UploadSniffers() {
    }

    /** The endings with a sniffer, and the media type each answers. */
    public static final Map<String, String> MEDIA = media();

    private static Map<String, String> media() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put(".csv", "text/csv");
        m.put(".tsv", "text/tab-separated-values");
        m.put(".txt", "text/plain");
        m.put(".json", "application/json");
        m.put(".jsonl", "application/x-ndjson");
        m.put(".ndjson", "application/x-ndjson");
        m.put(".parquet", "application/vnd.apache.parquet");
        m.put(".gz", "application/gzip");
        m.put(".zip", "application/zip");
        m.put(".xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        m.put(".pdf", "application/pdf");
        m.put(".png", "image/png");
        m.put(".jpg", "image/jpeg");
        m.put(".jpeg", "image/jpeg");
        return java.util.Collections.unmodifiableMap(m);
    }

    private static final List<String> TEXT = List.of(".csv", ".tsv", ".txt", ".json", ".jsonl", ".ndjson");

    /** The ending of {@code name} among {@code endings} (the longest that matches, any case), or null. */
    public static String endingOf(String name, List<String> endings) {
        String low = name == null ? "" : name.toLowerCase(Locale.ROOT);
        String best = null;
        for (String e : endings) {
            if (low.length() > e.length() && low.endsWith(e) && (best == null || e.length() > best.length())) {
                best = e;
            }
        }
        return best;
    }

    /**
     * The media type of content that says it is {@code ending}, from its first {@code n} bytes; refuses in words (an
     * {@link IllegalArgumentException}) when the content is not what the ending says.
     */
    public static String sniff(String ending, byte[] b, int n) {
        String media = MEDIA.get(ending);
        if (media == null) {
            throw new IllegalArgumentException("files ending in " + ending + " cannot be checked by content");
        }
        boolean ok = switch (ending) {
            case ".gz" -> starts(b, n, 0x1f, 0x8b);
            case ".zip", ".xlsx" -> starts(b, n, 'P', 'K', 3, 4);
            case ".parquet" -> starts(b, n, 'P', 'A', 'R', '1');
            case ".pdf" -> starts(b, n, '%', 'P', 'D', 'F', '-');
            case ".png" -> starts(b, n, 0x89, 'P', 'N', 'G', 0x0d, 0x0a, 0x1a, 0x0a);
            case ".jpg", ".jpeg" -> starts(b, n, 0xff, 0xd8, 0xff);
            default -> text(ending, b, n);
        };
        if (!ok) {
            throw new IllegalArgumentException(TEXT.contains(ending) ? "it says it is " + ending.substring(1) + " text, but its content is not"
                    : "it says it is " + ending.substring(1) + ", but its content is not");
        }
        return media;
    }

    private static boolean starts(byte[] b, int n, int... magic) {
        if (n < magic.length) {
            return false;
        }
        for (int i = 0; i < magic.length; i++) {
            if ((b[i] & 0xff) != magic[i]) {
                return false;
            }
        }
        return true;
    }

    /** Text: no program or archive header, no NUL, UTF-8 (a character cut at the end of the window allowed); JSON starts with { or [. */
    private static boolean text(String ending, byte[] b, int n) {
        int len = Math.min(n, 8192);
        if (starts(b, len, 'M', 'Z') || starts(b, len, 'P', 'K') || starts(b, len, 0x7f, 'E', 'L', 'F') || starts(b, len, 0x1f, 0x8b)) {
            return false;
        }
        for (int i = 0; i < len; i++) {
            if (b[i] == 0) {
                return false;
            }
        }
        java.nio.charset.CoderResult r = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(b, 0, len), java.nio.CharBuffer.allocate(len), false);
        if (r.isError()) {
            return false;                                             // a character cut at the end of the window is no error (not the end of input)
        }
        if (ending.equals(".json") || ending.equals(".jsonl") || ending.equals(".ndjson")) {
            int i = 0;
            if (len >= 3 && (b[0] & 0xff) == 0xef && (b[1] & 0xff) == 0xbb && (b[2] & 0xff) == 0xbf) {
                i = 3;
            }
            while (i < len && Character.isWhitespace(b[i])) {
                i++;
            }
            return i < len && (b[i] == '{' || (b[i] == '[' && ending.equals(".json")));
        }
        return true;
    }
}
