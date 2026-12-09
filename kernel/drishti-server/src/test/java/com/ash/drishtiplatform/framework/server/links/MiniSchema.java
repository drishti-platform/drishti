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
package com.ash.drishtiplatform.framework.server.links;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * A small JSON Schema checker (draft 2020-12) over the keywords of Rachana's Data Protocol schemas (links.json, schema.json): type, required,
 * properties, items, enum, const, pattern, length and size bounds, minimum/maximum, $ref into $defs, allOf, anyOf, oneOf, if/then/else,
 * additionalProperties and propertyNames. Unknown keywords are ignored, as a schema's readers do. The contract tests check Drishti's answers with it.
 */
public final class MiniSchema {

    private final JsonNode root;

    public MiniSchema(JsonNode root) {
        this.root = root;
    }

    /** The problems of {@code doc} against the whole schema, empty when it is valid. */
    public List<String> check(JsonNode doc) {
        List<String> out = new ArrayList<>();
        walk(root, doc, "$", out);
        return out;
    }

    private void walk(JsonNode schema, JsonNode v, String at, List<String> out) {
        if (schema.isBoolean()) {
            if (!schema.asBoolean()) {
                out.add(at + ": nothing is allowed here");
            }
            return;
        }
        if (schema.has("$ref")) {
            walk(resolve(schema.get("$ref").asText()), v, at, out);
        }
        if (schema.has("type") && !typeOk(schema.get("type"), v)) {
            out.add(at + ": expected " + schema.get("type") + " but found " + v.getNodeType());
            return;
        }
        if (schema.has("const") && !schema.get("const").equals(v) && !(schema.get("const").isNumber() && v.isNumber() && schema.get("const").asDouble() == v.asDouble())) {
            out.add(at + ": must be " + schema.get("const"));
        }
        if (schema.has("enum") && !contains(schema.get("enum"), v)) {
            out.add(at + ": " + v + " is not one of " + schema.get("enum"));
        }
        if (v.isTextual()) {
            String t = v.asText();
            if (schema.has("minLength") && t.codePointCount(0, t.length()) < schema.get("minLength").asInt()) {
                out.add(at + ": shorter than " + schema.get("minLength"));
            }
            if (schema.has("maxLength") && t.codePointCount(0, t.length()) > schema.get("maxLength").asInt()) {
                out.add(at + ": longer than " + schema.get("maxLength"));
            }
            if (schema.has("pattern") && !Pattern.compile(schema.get("pattern").asText()).matcher(t).find()) {
                out.add(at + ": '" + t + "' does not match " + schema.get("pattern").asText());
            }
        }
        if (v.isNumber()) {
            if (schema.has("minimum") && v.asDouble() < schema.get("minimum").asDouble()) {
                out.add(at + ": below " + schema.get("minimum"));
            }
            if (schema.has("maximum") && v.asDouble() > schema.get("maximum").asDouble()) {
                out.add(at + ": above " + schema.get("maximum"));
            }
        }
        if (v.isArray()) {
            if (schema.has("minItems") && v.size() < schema.get("minItems").asInt()) {
                out.add(at + ": fewer than " + schema.get("minItems") + " items");
            }
            if (schema.has("maxItems") && v.size() > schema.get("maxItems").asInt()) {
                out.add(at + ": more than " + schema.get("maxItems") + " items");
            }
            if (schema.has("items")) {
                for (int i = 0; i < v.size(); i++) {
                    walk(schema.get("items"), v.get(i), at + "[" + i + "]", out);
                }
            }
        }
        if (v.isObject()) {
            if (schema.has("required")) {
                schema.get("required").forEach(r -> {
                    if (!v.has(r.asText())) {
                        out.add(at + ": '" + r.asText() + "' is required");
                    }
                });
            }
            JsonNode props = schema.get("properties");
            Iterator<Map.Entry<String, JsonNode>> it = v.fields();
            while (it.hasNext()) {
                Map.Entry<String, JsonNode> f = it.next();
                if (schema.has("propertyNames")) {
                    walk(schema.get("propertyNames"), com.fasterxml.jackson.databind.node.TextNode.valueOf(f.getKey()), at + "{" + f.getKey() + "}", out);
                }
                if (props != null && props.has(f.getKey())) {
                    walk(props.get(f.getKey()), f.getValue(), at + "." + f.getKey(), out);
                } else if (schema.has("additionalProperties")) {
                    walk(schema.get("additionalProperties"), f.getValue(), at + "." + f.getKey(), out);
                }
            }
        }
        if (schema.has("allOf")) {
            schema.get("allOf").forEach(s -> walk(s, v, at, out));
        }
        if (schema.has("anyOf")) {
            boolean any = false;
            for (JsonNode s : schema.get("anyOf")) {
                List<String> sub = new ArrayList<>();
                walk(s, v, at, sub);
                any |= sub.isEmpty();
            }
            if (!any) {
                out.add(at + ": matches none of the alternatives");
            }
        }
        if (schema.has("oneOf")) {
            int n = 0;
            for (JsonNode s : schema.get("oneOf")) {
                List<String> sub = new ArrayList<>();
                walk(s, v, at, sub);
                n += sub.isEmpty() ? 1 : 0;
            }
            if (n != 1) {
                out.add(at + ": matches " + n + " of the alternatives, not exactly one");
            }
        }
        if (schema.has("if")) {
            List<String> cond = new ArrayList<>();
            walk(schema.get("if"), v, at, cond);
            if (cond.isEmpty() && schema.has("then")) {
                walk(schema.get("then"), v, at, out);
            } else if (!cond.isEmpty() && schema.has("else")) {
                walk(schema.get("else"), v, at, out);
            }
        }
    }

    private JsonNode resolve(String ref) {
        if (!ref.startsWith("#/")) {
            throw new IllegalArgumentException("only local references: " + ref);
        }
        JsonNode n = root;
        for (String part : ref.substring(2).split("/")) {
            n = n.get(part.replace("~1", "/").replace("~0", "~"));
            if (n == null) {
                throw new IllegalArgumentException("no such reference: " + ref);
            }
        }
        return n;
    }

    private static boolean contains(JsonNode list, JsonNode v) {
        for (JsonNode e : list) {
            if (e.equals(v)) {
                return true;
            }
        }
        return false;
    }

    private static boolean typeOk(JsonNode type, JsonNode v) {
        if (type.isArray()) {
            for (JsonNode t : type) {
                if (typeOk(t, v)) {
                    return true;
                }
            }
            return false;
        }
        return switch (type.asText()) {
            case "object" -> v.isObject();
            case "array" -> v.isArray();
            case "string" -> v.isTextual();
            case "boolean" -> v.isBoolean();
            case "null" -> v.isNull();
            case "integer" -> v.isIntegralNumber() || v.isNumber() && v.asDouble() == Math.rint(v.asDouble());
            case "number" -> v.isNumber();
            default -> true;
        };
    }
}
