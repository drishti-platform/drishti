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
package com.ash.drishtiplatform.framework.plugin.jdbc;

import com.ash.drishtiplatform.tools.net.TlsException;
import com.ash.drishtiplatform.tools.net.TlsSettings;
import java.util.Locale;
import java.util.Map;

/**
 * TLS for the JDBC connector. {@code jdbc:postgresql://} is connected through Drishti Lake's {@code PostgresDatabase}, which maps the shared
 * {@code tls.*} settings ({@link TlsSettings}) onto the driver (the one place that does); the other drivers have their own options and no hook for a shared
 * context, so {@code tls.*} against them is a start-up error that says where their settings go (the URL), see
 * {@code plugins/drishti-plugin-jdbc/README.md}.
 */
final class JdbcTls {

    private JdbcTls() {}

    /** Refuses {@code tls.*} for a driver other than PostgreSQL's, in words. */
    static void check(Map<String, String> settings, String url) {
        if (TlsSettings.anyGiven(settings, "tls.") && !url.toLowerCase(Locale.ROOT).startsWith("jdbc:postgresql:")) {
            throw new TlsException("tls.* is only mapped for jdbc:postgresql:// urls; this driver takes its TLS options in the url "
                    + "(MySQL: sslMode=VERIFY_IDENTITY&trustCertificateKeyStoreUrl=...; SQL Server: encrypt=true&trustServerCertificate=false"
                    + "&trustStore=...; Oracle: a tcps:// url with an Oracle wallet). See plugins/drishti-plugin-jdbc/README.md");
        }
    }
}
