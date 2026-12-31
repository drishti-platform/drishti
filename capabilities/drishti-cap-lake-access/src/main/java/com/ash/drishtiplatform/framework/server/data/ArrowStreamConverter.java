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
package com.ash.drishtiplatform.framework.server.data;

import java.io.IOException;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.HttpOutputMessage;
import org.springframework.http.MediaType;
import org.springframework.http.converter.AbstractHttpMessageConverter;
import org.springframework.http.converter.HttpMessageNotReadableException;

/**
 * Writes an {@link ArrowIpcWriter.Stream} answer body to the response as it goes (data-transport design 3.3): batch by batch, no
 * {@code Content-Length}, never a whole {@code byte[]} on the heap. Any controller (a module's too) answers Arrow with
 * {@code ResponseEntity.ok().contentType(ARROW).body(stream)}; {@link ArrowAnswers#negotiate} does. Write only. Admission (busy) is decided
 * before the first byte and answered in words; a failure after it breaks the connection off (the stream never gets its end marker).
 */
public final class ArrowStreamConverter extends AbstractHttpMessageConverter<ArrowIpcWriter.Stream> {

    public ArrowStreamConverter() {
        super(MediaType.parseMediaType(ArrowIpcWriter.ARROW));
    }

    @Override
    protected boolean supports(Class<?> clazz) {
        return ArrowIpcWriter.Stream.class.isAssignableFrom(clazz);
    }

    @Override
    protected boolean canRead(MediaType mediaType) {
        return false;
    }

    @Override
    protected ArrowIpcWriter.Stream readInternal(Class<? extends ArrowIpcWriter.Stream> clazz, HttpInputMessage input) {
        throw new HttpMessageNotReadableException("an Arrow answer is never read", input);
    }

    @Override
    protected Long getContentLength(ArrowIpcWriter.Stream t, MediaType contentType) {
        return null;                                                   // streamed: chunked
    }

    @Override
    protected void writeInternal(ArrowIpcWriter.Stream table, HttpOutputMessage output) throws IOException {
        Lazy body = new Lazy(output);
        try {
            table.writeTo(body);
        } catch (IOException | RuntimeException e) {
            // an Error is never caught here: it goes on as it is, the stream already broken off without its end marker by the writer
            if (!body.started) {
                throw e;                                               // nothing sent (a busy refusal): the error handlers answer it in words
            }
            // bytes are out: the stream was broken off without its end marker; an IOException no handler maps reaches the container,
            // which closes the connection on a committed answer, so the reader sees an error and never a shorter valid table
            throw e instanceof Aborted a ? a : new Aborted(e);
        }
    }

    /** An Arrow answer broken off after its first byte. */
    public static final class Aborted extends IOException {
        private static final long serialVersionUID = 1L;

        Aborted(Throwable cause) {
            super("the Arrow answer was broken off: " + cause, cause);
        }
    }

    /** The response body, taken (and its headers sent) only when the first byte is written. */
    private static final class Lazy extends java.io.OutputStream {
        private final HttpOutputMessage output;
        private java.io.OutputStream body;
        boolean started;

        Lazy(HttpOutputMessage output) {
            this.output = output;
        }

        private java.io.OutputStream body() throws IOException {
            if (body == null) {
                started = true;
                body = output.getBody();
            }
            return body;
        }

        @Override
        public void write(int b) throws IOException {
            body().write(b);
        }

        @Override
        public void write(byte[] b, int off, int len) throws IOException {
            body().write(b, off, len);
        }

        @Override
        public void flush() throws IOException {
            if (body != null) {
                body.flush();
            }
        }
    }
}
