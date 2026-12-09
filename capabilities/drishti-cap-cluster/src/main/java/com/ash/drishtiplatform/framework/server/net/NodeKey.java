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

import com.ash.drishtiplatform.framework.net.config.NetFolder;
import com.ash.drishtiplatform.framework.net.config.NetSchema;
import com.ash.drishtiplatform.framework.net.member.NodeIdentity;
import java.nio.file.Path;
import java.util.function.Function;
import org.springframework.core.env.Environment;

/**
 * This node's key (i9b lane C): the one id that names this node in the switch ledger's stamps, its per-node engine entries (the
 * grantee), the engine registry and Drishti*net. It is {@code node-id} from {@code config/net/node.yaml} when set, else the id kept in
 * {@code <data dir>/net/node-id} ({@code n-} and ten hex digits), generated once, <em>even while Drishti*net is off</em>, so a single
 * node's engine entries still name it after it joins a cluster. It holds no host, port or address: it stays the same across a restart and
 * a change of address, port or host name. A copied data folder copies the id; Drishti*net refuses a second node with the same id.
 */
public final class NodeKey {

    private NodeKey() {
    }

    /** The key, from the server's settings ({@code drishti.net.dir}, {@code drishti.data.dir}), as {@code NetConfiguration} finds them. */
    public static String of(Environment env) {
        Path state = Path.of(env.getProperty("drishti.data.dir", com.ash.drishtiplatform.framework.common.support.Roots.data()), "net");
        Path dir = Path.of(env.getProperty("drishti.net.dir", com.ash.drishtiplatform.framework.common.support.Roots.site("net")));
        return of(dir, state, name -> {
            String v = System.getenv(name);
            return v != null ? v : env.getProperty(name);
        });
    }

    /**
     * The key for the net folder {@code netDir} and the state folder {@code state} ({@code <data dir>/net}); {@code variables} resolves
     * {@code ${ENV}} references in the files. A node.yaml that is refused names no id, as it does for Drishti*net.
     */
    public static String of(Path netDir, Path state, Function<String, String> variables) {
        NetFolder folder = new NetFolder(netDir, state, new NetSchema(variables));
        String configured = folder.load(null).config().node().nodeId();
        return NodeIdentity.resolve(configured, state.resolve("node-id"));
    }
}
