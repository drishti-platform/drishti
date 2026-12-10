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
package com.ash.drishtiplatform.framework.common.support;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The one way a written file takes the place of the previous one in the framework: the site-folder policy ({@link Roots#guardWrite}: a
 * site file is never written into the release folder) is checked, then {@code tmp} is moved over {@code file} by tools-files'
 * {@link com.ash.drishtiplatform.tools.files.FileReplace}, which holds the atomic move and the Windows retry. Code outside the framework
 * (the engines) calls the tools class directly; whoever hands such code a path calls {@link Roots#guardWrite} first.
 */
public final class FileReplace {

    private FileReplace() {
    }

    /** {@code tmp} moved over {@code file} atomically; a refused write location deletes {@code tmp} and throws. */
    public static void atomically(Path tmp, Path file) throws IOException {
        try {
            Roots.guardWrite(file);          // a site file is never written into the release folder (Roots.guardWrite)
        } catch (RuntimeException e) {
            Files.deleteIfExists(tmp);
            throw e;
        }
        com.ash.drishtiplatform.tools.files.FileReplace.atomically(tmp, file);
    }
}
