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
package com.ash.drishtiplatform.framework.server.lakes.maintain;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.module.runtime.placement.NodeView;
import com.ash.drishtiplatform.framework.server.placement.PlacementService;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Two nodes, one due schedule: only the first live node by name runs the schedules; when it stops the next one takes over; a single node always does. */
@Tag("kernel")
class LakeMaintenanceSingletonTest {

    @TempDir
    Path tmp;

    private PlacementService on(String self, List<NodeView> members, boolean single) {
        PlacementService s = new PlacementService(tmp.resolve("placement.yaml"), tmp.resolve("plans.json"), () -> members, () -> self, List::of, null, Clock.systemUTC());
        s.singleNode(() -> single);
        return s;
    }

    @Test
    void theFirstLiveNodeByNameOwnsTheSchedulesAndFailoverIsTheNext() {
        List<NodeView> members = new ArrayList<>(List.of(new NodeView("node-a", List.of(), true), new NodeView("node-b", List.of(), true)));
        PlacementService a = on("node-a", members, false);
        PlacementService b = on("node-b", members, false);
        assertThat(a.ownsSingleton("lake-maintenance.schedules")).isTrue();
        assertThat(b.ownsSingleton("lake-maintenance.schedules")).as("one owner, not two").isFalse();
        members.set(0, new NodeView("node-a", List.of(), false));                      // node-a goes down: node-b takes the schedules
        assertThat(b.ownsSingleton("lake-maintenance.schedules")).isTrue();
        assertThat(a.ownsSingleton("lake-maintenance.schedules")).isFalse();
    }

    @Test
    void aSingleNodeAlwaysRunsItsSchedules() {
        assertThat(on("solo", List.of(), true).ownsSingleton("lake-maintenance.schedules")).isTrue();
    }
}
