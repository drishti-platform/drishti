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
package com.ash.drishtiplatform.framework.server.net;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.ServerSocket;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The ports of {@link NetNodes} are reserved (bound and held) until their node starts, so a server started beside the cluster tests cannot take one (i11 run 3: PortInUseException x8). */
@Tag("kernel")
class NetNodesPortsTest {

    @Test
    void reservedPortsAreDistinctAndHeldUntilReleased() throws Exception {
        int[] ports = NetNodes.freePorts(3);
        try {
            assertEquals(3, java.util.Arrays.stream(ports).distinct().count());
            for (int p : ports) {
                assertTrue(NetNodes.isHeld(p));
                assertThrows(java.net.BindException.class, () -> new ServerSocket(p).close());   // a server beside the tests gets "address in use"
            }
            NetNodes.release(ports[0]);
            assertFalse(NetNodes.isHeld(ports[0]));
            try (ServerSocket s = new ServerSocket(ports[0])) {                                   // the node's own bind succeeds after the release
                assertEquals(ports[0], s.getLocalPort());
            }
        } finally {
            for (int p : ports) {
                NetNodes.release(p);
            }
        }
    }
}
