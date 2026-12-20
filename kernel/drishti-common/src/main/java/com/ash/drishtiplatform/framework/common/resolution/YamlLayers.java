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
package com.ash.drishtiplatform.framework.common.resolution;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.DumperOptions.FlowStyle;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.error.YAMLException;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.NodeTuple;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.SequenceNode;

/**
 * Several layers of one YAML file as one text, key over key: a later layer's value stands over the earlier's, a mapping goes into a mapping.
 * The layers are merged as written, not as values: a scalar keeps its own quotes or their absence, so {@code disk-gb: ${GB:0}} is still a
 * number once its placeholder is filled, and {@code "0"} still a text. Read as values and written again, every placeholder came out quoted.
 */
final class YamlLayers {

    private YamlLayers() {
    }

    static String merged(List<Path> layers) throws IOException {
        Node out = null;
        for (Path p : layers) {
            try {
                Node n = new Yaml(new LoaderOptions()).compose(new StringReader(Files.readString(p, StandardCharsets.UTF_8)));
                if (n == null) {
                    continue;                                          // an empty file, or one with every line a comment: it says nothing
                }
                if (!(n instanceof MappingNode)) {
                    throw new IOException("it is not a mapping of settings");
                }
                out = out == null ? copy(n, 0) : over((MappingNode) out, (MappingNode) n, 0);
            } catch (YAMLException | IOException e) {
                throw new IOException(p + " does not read: " + e.getMessage(), e);
            }
        }
        if (out == null) {
            return "";
        }
        DumperOptions o = new DumperOptions();
        o.setWidth(Integer.MAX_VALUE);                                 // one line a value: nothing is folded
        o.setSplitLines(false);
        StringWriter w = new StringWriter();
        new Yaml(o).serialize(out, w);
        return w.toString();
    }

    private static MappingNode over(MappingNode base, MappingNode over, int depth) {
        Map<String, NodeTuple> keys = keys(base, depth);
        for (Map.Entry<String, NodeTuple> e : keys(over, depth).entrySet()) {
            NodeTuple had = keys.get(e.getKey());
            NodeTuple now = e.getValue();
            if (had != null) {
                Node v = had.getValueNode() instanceof MappingNode b && now.getValueNode() instanceof MappingNode m ? over(b, m, depth + 1) : now.getValueNode();
                now = new NodeTuple(had.getKeyNode(), v);
            }
            keys.put(e.getKey(), now);
        }
        return mapping(base, keys, base.getFlowStyle() == FlowStyle.FLOW && over.getFlowStyle() == FlowStyle.FLOW);
    }

    /** A mapping's keys in order, the last of a repeated one, each value a copy of its own (an alias is written out, never as an alias). */
    private static Map<String, NodeTuple> keys(MappingNode m, int depth) {
        Map<String, NodeTuple> out = new LinkedHashMap<>();
        for (NodeTuple t : m.getValue()) {
            String key = t.getKeyNode() instanceof ScalarNode s ? s.getValue() : String.valueOf(t.getKeyNode());
            out.put(key, new NodeTuple(copy(t.getKeyNode(), depth + 1), copy(t.getValueNode(), depth + 1)));
        }
        return out;
    }

    private static Node copy(Node n, int depth) {
        if (depth > 50) {
            throw new YAMLException("it is nested more than 50 deep, or an alias holds itself");
        }
        if (n instanceof MappingNode m) {
            return mapping(m, keys(m, depth), m.getFlowStyle() == FlowStyle.FLOW);
        }
        if (n instanceof SequenceNode s) {
            List<Node> items = new ArrayList<>();
            s.getValue().forEach(i -> items.add(copy(i, depth + 1)));
            boolean flow = s.getFlowStyle() == FlowStyle.FLOW && items.stream().allMatch(YamlLayers::inFlow);
            return new SequenceNode(s.getTag(), true, items, null, null, flow ? FlowStyle.FLOW : FlowStyle.BLOCK);
        }
        ScalarNode s = (ScalarNode) n;
        return new ScalarNode(s.getTag(), s.getValue(), null, null, s.getScalarStyle());
    }

    /**
     * A mapping in braces only where {@code flow} says so (every layer wrote it in braces) and each mapping or list in it is in braces itself;
     * else as lines. The values are not looked at: what stood in braces in its own file may stand in them here.
     */
    private static MappingNode mapping(MappingNode like, Map<String, NodeTuple> keys, boolean flow) {
        boolean braces = flow && keys.values().stream().allMatch(t -> inFlow(t.getValueNode()));
        return new MappingNode(like.getTag(), true, new ArrayList<>(keys.values()), null, null, braces ? FlowStyle.FLOW : FlowStyle.BLOCK);
    }

    private static boolean inFlow(Node n) {
        return n instanceof MappingNode m ? m.getFlowStyle() == FlowStyle.FLOW : !(n instanceof SequenceNode s) || s.getFlowStyle() == FlowStyle.FLOW;
    }
}
