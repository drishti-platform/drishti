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
package com.ash.drishtiplatform.framework.server;

import com.ash.drishtiplatform.framework.packs.ConnectorFiles;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;

/** What an operator does to the connectors folder in a test: writes or removes a file by hand (the server itself never does). */
public final class SiteFiles {

    private SiteFiles() {}

    public static void write(ConnectorFiles files, String name, String text) {
        try {
            Files.createDirectories(files.dir());
            Files.writeString(files.file(name), text);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static boolean delete(ConnectorFiles files, String name) {
        try {
            return Files.deleteIfExists(files.file(name));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
