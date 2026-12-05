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
package com.ash.drishti.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** {@link ExposureHomesSideBySide}: the credit officer's Home tables and the netting-set and counterparty pages' exposure figures, equal on both paths. */
@Tag("module")
@Tag("module-banking")
class ExposureHomesTablesSideBySideTest {

    @Test
    void theExposureHomeTablesAndPagesAreTheSameOnBothPaths() throws Exception {
        List<Map<String, List<String>>> both = ExposureHomesSideBySide.bothPaths("tables", ExposureHomesSideBySide::tables);
        Map<String, List<String>> inTree = both.get(0);
        Map<String, List<String>> engine = both.get(1);
        int rows = 0;
        int exposureRows = 0;
        int pages = 0;
        int pagesOk = 0;
        for (var e : inTree.entrySet()) {
            if (e.getKey().startsWith("page ")) {
                pages++;
                pagesOk += e.getValue().get(0).contains("exposureEngine") && !e.getValue().get(0).contains("no-paths")
                        && !e.getValue().get(0).contains("unavailable") ? 1 : 0;
            }
            rows += e.getValue().size();
            if (e.getKey().endsWith("home_exposure")) {
                exposureRows += e.getValue().size();
            }
        }
        List<String> differences = ExposureHomesSideBySide.differences(inTree, engine);
        System.out.println("side by side, exposure Homes and pages (tier " + System.getProperty("sbs.tier", "mapped") + "): " + inTree.size()
                + " tables and pages, " + rows + " rows (" + exposureRows + " counterparty rows; " + pages + " pages, " + pagesOk
                + " with figures); differences: " + differences);
        inTree.entrySet().stream().filter(e -> e.getKey().startsWith("page netting-set/")).findFirst()
                .ifPresent(e -> System.out.println("exposure page sample: " + e.getKey() + " in-tree " + e.getValue().get(0).substring(0, Math.min(3000,
                        e.getValue().get(0).length())) + "; engine " + engine.get(e.getKey())));
        System.out.println("exposure homes sample: " + inTree.entrySet().stream().filter(e -> !e.getKey().startsWith("page "))
                .map(e -> e.getKey() + "=" + ExposureHomesSideBySide.cut(e.getValue())).toList());
        // coverage first, so the floors follow the lake (the committed lake: 8 netting sets with paths, 5 counterparties with paths): every counterparty and
        // netting set the tree names has its page compared, every netting set with paths has its figures, the Home has a row for every counterparty with paths
        List<String> lake = inTree.get(ExposureHomesSideBySide.COVERAGE);
        int cps = Integer.parseInt(lake.get(0));
        int cpsPaths = Integer.parseInt(lake.get(1));
        int nss = Integer.parseInt(lake.get(2));
        int nssPaths = Integer.parseInt(lake.get(3));
        assertThat(pages).as("every counterparty and netting set of the lake has its page compared").isEqualTo(cps + nss);
        assertThat(pagesOk).as("every netting set with paths has a page with exposure figures").isGreaterThanOrEqualTo(nssPaths);
        assertThat(exposureRows).as("the exposure Home has a row for every counterparty with paths").isGreaterThanOrEqualTo(cpsPaths);
        assertThat(nssPaths).as("netting sets with paths in the lake").isGreaterThanOrEqualTo(8);
        assertThat(cpsPaths).as("counterparties with paths in the lake").isGreaterThanOrEqualTo(5);
        assertThat(differences).as("Home tables and pages that differ between in-tree and engine").isEmpty();
    }
}
