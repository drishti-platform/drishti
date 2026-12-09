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
package com.ash.drishtiplatform.framework.common;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

/**
 * The kernel's one way to build a JSON mapper that writes and reads {@code java.time} values: the modules it uses are registered by name.
 * No class-path module scan (Jackson's find-modules calls): they scan the class path through a {@code ServiceLoader} on the
 * thread-context class loader, and inside a static initialiser a failed scan (a deleted jar, a foreign loader) leaves the class dead for
 * the life of the JVM. A guard test ({@code NoModuleScanGuardTest}) keeps the scans out of the main code.
 */
public final class KernelJson {

    private KernelJson() {
    }

    /** A mapper with the Java time module, dates written as ISO text (never as timestamps). */
    public static ObjectMapper mapper() {
        return JsonMapper.builder().addModule(new JavaTimeModule()).disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS).build();
    }

    /** A mapper with the Java time module and Jackson's own defaults for dates (no setting changed). */
    public static ObjectMapper plainMapper() {
        return JsonMapper.builder().addModule(new JavaTimeModule()).build();
    }
}
