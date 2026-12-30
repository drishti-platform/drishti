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
 * Writes an {@link ArrowIpcWriter.Stream} answer body to the response as it goes (data-transport design 3.3, TR15-2): batch by batch, no
 * {@code Content-Length}, never a whole {@code byte[]} on the heap. Any controller (a module's too) answers Arrow with
 * {@code ResponseEntity.ok().contentType(ARROW).body(stream)}; {@link ArrowAnswers#negotiate} does. Write only.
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
        table.writeTo(output.getBody());
    }
}
