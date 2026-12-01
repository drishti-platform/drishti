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

import com.ash.drishti.it.RouteShapes.Case;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;

/**
 * T12 of i9a lane T (docs/plans/I9A_ANALYSIS.md, section 6; "How i9 is built", rule 5): every route of the three families on the release
 * default (no {@code path}), against the recorded i7n shapes: the keys of the recorded answers all there (additions only), the goldens equal
 * (250 scenarios, USD), BANK VaR 167,372,692 and ES 210,131,972, DESK:RATES VaR 74,633,680 and ES 79,246,576. Green before the flip; it must
 * stay green after: the day the default is the engine, this is the behaviour diff the drill reads. One class a family
 * ({@link BehaviourDiffVarTest}, {@link BehaviourDiffExposureTest}, {@link BehaviourDiffSimmTest}: each under 300 s, TEST_SERVERS_REPLAN (c)),
 * all three on the lane's server of the release default ({@link PackagedServer.Profile#ENGINE}) over the one shared lake; the cases of T1 to
 * T3 (no case names a cause here: none is expected short). The three floors of answers compared (more than 80, 55 and 13) add up to the
 * one class's floor they replace (more than 150).
 */
final class BehaviourDiff {

    final List<String> wrong = new ArrayList<>();
    final List<String> additions = new ArrayList<>();
    int checked;

    private BehaviourDiff() {}

    /** The lane's server of the release default (the engine JARs are the precondition, as for every engine test). */
    static PackagedServer server() throws Exception {
        SideBySide.requireRiskJars(SideBySide.riskJars());
        return PackagedServer.shared(PackagedServer.Profile.ENGINE);
    }

    /** One family's cases on the release default against its recorded shapes; the answers that lost a key or changed a figure are kept. */
    static BehaviourDiff check(PackagedServer server, List<Case> cases) throws Exception {
        BehaviourDiff b = new BehaviourDiff();
        for (Case c0 : cases) {
            Case c = c0.plain();
            PackagedServer.Answer a = server.exchange(c.method(), c.url(), c.body());
            // a refusal that the recorded answer also was (an in-tree status) is kept as recorded
            JsonNode rec = RouteShapes.recorded(c, a);
            List<String> added = new ArrayList<>();
            List<String> d = RouteShapes.differences(rec, a, added);
            b.checked++;
            if (!d.isEmpty()) {
                b.wrong.add(c.file() + " " + d.stream().limit(3).toList());
            }
            if (!added.isEmpty()) {
                b.additions.add(c.file() + " +" + added.size());
            }
        }
        return b;
    }

    void print(String family) {
        System.out.println("behaviour diff, " + family + ": " + checked + " answers against the recorded i7n shapes; keys added: " + additions.size() + " answers");
    }
}
