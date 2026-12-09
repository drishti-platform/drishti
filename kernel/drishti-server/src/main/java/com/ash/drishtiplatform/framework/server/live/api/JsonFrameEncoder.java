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
package com.ash.drishtiplatform.framework.server.live.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * The server-sent event of a change, as {@code SseEmitter} writes it today: {@code event: <t>}, {@code id: <epoch>:<seq>} when the change
 * has a position, then the change as one line of JSON, and a blank line. Kept equal byte for byte so the seam changes nothing for a reader
 * that asks for {@code text/event-stream}.
 */
public final class JsonFrameEncoder implements FrameEncoder {

    private final ObjectMapper json;

    public JsonFrameEncoder(ObjectMapper json) {
        this.json = json;
    }

    @Override
    public String mediaType() {
        return "text/event-stream";
    }

    @Override
    public void write(Map<String, Object> delta, OutputStream out) throws IOException {
        StringBuilder b = new StringBuilder();
        b.append("event:").append(delta.get("t")).append('\n');
        if (delta.get("epoch") != null) {
            b.append("id:").append(delta.get("epoch")).append(':').append(delta.get("seq")).append('\n');
        }
        b.append("data:").append(json.writeValueAsString(delta)).append("\n\n");
        out.write(b.toString().getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    /** The SSE comment {@code : hb} (PROTOCOL 8.2): a reader's event parser skips it. */
    @Override
    public void heartbeat(OutputStream out) throws IOException {
        out.write(HB);
        out.flush();
    }

    private static final byte[] HB = ": hb\n\n".getBytes(StandardCharsets.UTF_8);
}
