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

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

/**
 * S-T7 (i9b lane C): one node key, stable across a restart and a change of advertise-url, port or host name, made even while
 * Drishti*net is off; node.yaml's {@code node-id} names it when set. The same key in the ledger stamp, the engine grantee and the engine
 * registry follows when those read {@link NodeKey}, after i9a merges.
 */
@Tag("kernel")
class NodeKeyTest {

    @TempDir
    Path tmp;

    private String key(Path net, Path state) {
        return NodeKey.of(net, state, name -> null);
    }

    @Test
    void theKeyIsMadeOnceEvenWithTheClusterOffAndHoldsNoAddress() {
        Path net = tmp.resolve("config/net");
        Path state = tmp.resolve("data/net");
        String first = key(net, state);
        assertThat(first).matches("n-[0-9a-f]{10}");
        assertThat(net).as("the net folder is not created").doesNotExist();
        assertThat(state.resolve("node-id")).exists();
        assertThat(key(net, state)).as("a restart").isEqualTo(first);
    }

    @Test
    void anAddressPortOrHostChangeKeepsTheKey() throws Exception {
        Path net = tmp.resolve("config/net");
        Path state = tmp.resolve("data/net");
        Files.createDirectories(net);
        Files.writeString(net.resolve("node.yaml"), "enabled: true\nadvertise-url: http://10.0.0.5:18480\n");
        String first = key(net, state);
        Files.writeString(net.resolve("node.yaml"), "enabled: true\nadvertise-url: http://other-host.example:19000\n");
        assertThat(key(net, state)).isEqualTo(first);
        Files.writeString(net.resolve("node.yaml"), "enabled: false\n");
        assertThat(key(net, state)).as("the cluster switched off again").isEqualTo(first);
    }

    @Test
    void nodeYamlNamesTheKeyWhenItSetsOne() throws Exception {
        Path net = tmp.resolve("config/net");
        Files.createDirectories(net);
        Files.writeString(net.resolve("node.yaml"), "enabled: false\nnode-id: risk-a\n");
        assertThat(key(net, tmp.resolve("data/net"))).isEqualTo("risk-a");
    }

    @Test
    void theServerSettingsNameTheFolders() {
        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().addFirst(new MapPropertySource("test", Map.of(
                "drishti.data.dir", tmp.resolve("data").toString(), "drishti.net.dir", tmp.resolve("config/net").toString())));
        String k = NodeKey.of(env);
        assertThat(k).isEqualTo(key(tmp.resolve("config/net"), tmp.resolve("data/net")));
    }
}
