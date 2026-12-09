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
package com.ash.drishtiplatform.framework.server.bi.report;

import com.ash.drishtiplatform.framework.server.bi.BiFolder;
import com.ash.drishtiplatform.framework.server.net.DigestService;
import com.ash.drishtiplatform.framework.server.net.ReportKinds;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The BI reports as the cluster sees them: the kinds a report reads (view forwarding) and the reports this node ships (gossiped in its digest). */
@Configuration(proxyBeanMethods = false)
public class ReportKindsConfiguration {

    @Bean
    public ReportKinds reportKinds(ObjectProvider<BiReportService> reports, ObjectProvider<BiFolder> biFolder, DigestService digests) {
        // the BI reports this node ships, gossiped in its digest: a report's query goes to a node that has it and holds its data
        digests.reports(() -> {
            var folder = biFolder.getIfAvailable();
            return folder == null ? List.of() : folder.items().stream().filter(i -> "report".equals(i.kind())).map(i -> i.id()).toList();
        });
        return (person, reportId) -> {
            BiReportService service = reports.getIfAvailable();
            return service == null ? Set.of() : service.kinds(person, reportId);
        };
    }
}
