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
 */
package com.ash.drishtiplatform.framework.common.sources;

import java.util.regex.Pattern;

/**
 * Words for a person never carry a server path. A query engine's own message (a file that went away or broke in the middle of a read) names the
 * file by its full path; this turns every absolute path in such a message into {@code <path>} and keeps only the first line.
 */
public final class PathWords {

    private static final Pattern PATH = Pattern.compile("(?:[A-Za-z]:)?[\\\\/][^\\s'\"<>|,;]+(?:[\\\\/][^\\s'\"<>|,;]+)+");

    private PathWords() {
    }

    /** The first line of {@code message} with every absolute path replaced by {@code <path>}. */
    public static String hide(String message) {
        if (message == null) {
            return "";
        }
        return PATH.matcher(message.lines().findFirst().orElse(message)).replaceAll("<path>");
    }
}
