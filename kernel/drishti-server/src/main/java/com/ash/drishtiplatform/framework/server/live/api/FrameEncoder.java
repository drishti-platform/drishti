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

import java.io.IOException;
import java.io.OutputStream;
import java.util.Map;

/**
 * The last step of the live channel: one change of a table ({@code t}: msg, gap, subd, ...; {@code epoch} and {@code seq}: the position
 * the sequence token names) written as bytes in the form the reader's {@code Accept} chose. Conflation, windows and the cluster forward
 * path happen before it and never see a form. The SSE JSON event writer is the default ({@link JsonFrameEncoder}); the Arrow stream form
 * ({@link ArrowFrameEncoder}: length-prefixed frames carrying the same sequence token) is chosen by {@code Accept}.
 * One encoder per stream: an encoder may remember what it has sent (the Arrow form's schemas).
 */
public interface FrameEncoder extends AutoCloseable {

    /** The media type of the stream this encoder writes. */
    String mediaType();

    /** One change, written whole (a reader never sees half a frame). */
    void write(Map<String, Object> delta, OutputStream out) throws IOException;

    /**
     * A keep-alive: nothing for the reader's table, only that the stream is alive (PROTOCOL 8.2: the minimal SSE form's {@code : hb}
     * comment; the Arrow form's heartbeat frame). The host sends one after a stream has been quiet for {@code HEARTBEAT_MS}.
     */
    void heartbeat(OutputStream out) throws IOException;

    /** Lets go of what the stream held (the Arrow form's buffers). */
    @Override
    default void close() {
    }
}
