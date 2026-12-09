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
package com.ash.drishtiplatform.framework.server.genui;

import java.io.StringReader;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.error.YAMLException;
import org.yaml.snakeyaml.nodes.Node;

/**
 * The one YAML reader of the GenUI package for text a person or a model wrote (checked, published and card Sutras). Aliases are off (a
 * few hundred bytes of aliases compose into a graph the rules would walk as a tree, minutes of one core), duplicate keys are refused, and
 * the nesting and size are bounded. A refusal is a {@link YAMLException}, which callers read as "not a Sutra".
 */
final class GenUiYaml {

    /** Deepest nesting of a board; real boards stay under ten. */
    static final int MAX_DEPTH = 40;
    /** Largest text read, in code points (the check already cuts at its own byte limit). */
    static final int MAX_CODE_POINTS = 1_000_000;

    private GenUiYaml() {
    }

    static LoaderOptions options() {
        LoaderOptions o = new LoaderOptions();
        o.setMaxAliasesForCollections(0);
        o.setAllowDuplicateKeys(false);
        o.setNestingDepthLimit(MAX_DEPTH);
        o.setCodePointLimit(MAX_CODE_POINTS);
        return o;
    }

    /** The node tree of {@code text}; {@code null} for an empty document.
     *
     * @throws YAMLException when it is not YAML, uses an alias, repeats a key or nests too deep
     */
    static Node compose(String text) {
        return new Yaml(options()).compose(new StringReader(text));
    }

    /** The plain objects of {@code text} (maps, lists, scalars), read under the same limits. */
    static Object load(String text) {
        return new Yaml(options()).load(text);
    }
}
