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
package com.ash.drishtiplatform.framework.server.net;

/**
 * Whether an Arrow IPC stream is whole: it walks the stream's framing, message by message (the continuation {@code FFFFFFFF}, the metadata
 * length, the message's body length from its metadata, the body skipped), and is true only when the last message is the end-of-stream
 * marker ({@code FFFFFFFF 00000000}) and nothing follows it. A stream cut anywhere, mid-message or at a message boundary, is not whole. The
 * last eight bytes are never compared alone: a body can end in the same bytes (an int64 4294967295). No batch is decoded. A writer that
 * fails part-way leaves the marker out, so every reader of Drishti's Arrow answers (the forwarder, the console, the clients) asks this.
 */
public final class ArrowFraming {

    /** The Arrow IPC stream's media type. */
    public static final String ARROW = "application/vnd.apache.arrow.stream";

    private ArrowFraming() {}

    /** True when {@code bytes} is a whole stream: at least one message, then the end-of-stream marker as its last eight bytes. */
    public static boolean complete(byte[] bytes) {
        return bytes != null && complete(bytes, bytes.length);
    }

    /** As {@link #complete(byte[])} for the first {@code length} bytes of {@code bytes}. */
    public static boolean complete(byte[] bytes, int length) {
        if (bytes == null || length < 0 || length > bytes.length) {
            return false;
        }
        int n = length;
        long p = 0;
        int messages = 0;
        while (true) {
            if (n - p < 8 || int32(bytes, (int) p) != -1) {
                return false;
            }
            int meta = int32(bytes, (int) p + 4);
            if (meta == 0) {
                return messages > 0 && p + 8 == n;
            }
            long start = p + 8;
            if (meta < 0 || start + meta > n) {
                return false;
            }
            long body = bodyLength(bytes, (int) start, meta);
            if (body < 0 || start + meta + body > n) {
                return false;
            }
            p = start + meta + body;
            messages++;
        }
    }

    /** The {@code bodyLength} of the Message table in {@code bytes[at, at + len)} (0 when absent), or -1 when the metadata is not a Message. */
    static long bodyLength(byte[] b, int at, int len) {
        int end = at + len;
        if (len < 4) {
            return -1;
        }
        long table = (long) at + uint32(b, at);
        if (table < at || table + 4 > end) {
            return -1;
        }
        long vt = table - int32(b, (int) table);
        if (vt < at || vt + 4 > end) {
            return -1;
        }
        int vtSize = uint16(b, (int) vt);
        if (vtSize < 4 || vt + vtSize > end) {
            return -1;
        }
        if (vtSize < 12) {                                              // bodyLength is the Message's fourth field: its slot is at 4 + 3 * 2
            return 0;
        }
        int off = uint16(b, (int) vt + 10);
        if (off == 0) {
            return 0;
        }
        if (table + off + 8 > end) {
            return -1;
        }
        long v = 0;
        for (int i = 7; i >= 0; i--) {
            v = v << 8 | (b[(int) table + off + i] & 0xFF);
        }
        return v;
    }

    private static int int32(byte[] b, int at) {
        return b[at] & 0xFF | (b[at + 1] & 0xFF) << 8 | (b[at + 2] & 0xFF) << 16 | (b[at + 3] & 0xFF) << 24;
    }

    private static long uint32(byte[] b, int at) {
        return int32(b, at) & 0xFFFFFFFFL;
    }

    private static int uint16(byte[] b, int at) {
        return b[at] & 0xFF | (b[at + 1] & 0xFF) << 8;
    }
}
