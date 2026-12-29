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
package com.ash.drishtiplatform.framework.server.quality;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Compiles a kind's data contract into the rules the quality engine runs (docs/guides/DATA_QUALITY.md, section 2): the rules of
 * {@code validation:} (each {@code required} field and each {@code enum}, {@code pattern}, {@code range}, {@code type}, {@code unique},
 * {@code link}, {@code row-count} and {@code total} rule) and the rules {@code fields:} implies (the required columns are present, a
 * required field is filled, a field's own {@code pattern} or {@code enum}), then the site's override (on-fail, tolerance, off). Pure: no
 * reading of data.
 */
public final class RuleCompiler {

    /** The rule words of {@code validation:} the engine knows. */
    public static final Set<String> WORDS = Set.of("required", "unique", "enum", "pattern", "link", "range", "vector-length", "type", "row-count", "total");

    /** A kind's rules and what could not be compiled (a rule word not known, a rule without its keys, more rules than allowed). */
    public record Compiled(List<Rule> rules, List<String> problems, String owner) {
        public Compiled {
            rules = List.copyOf(rules);
            problems = List.copyOf(problems);
        }
    }

    /** The site's change to one rule: its on-fail, tolerance, or off. */
    public record Change(String onFail, Double tolerance, boolean off) {}

    private RuleCompiler() {
    }

    /**
     * The rules of one kind.
     *
     * @param contract the kind's data contract (empty node when it has none)
     * @param changes  the site's changes by rule name (empty for none)
     * @param owner    the issue owner the site names for the kind, or null
     * @param maxRules the most rules a kind may have; the rest are left out with a problem
     */
    public static Compiled compile(JsonNode contract, Map<String, Change> changes, String owner, int maxRules) {
        List<Rule> out = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        Set<String> explicitRequired = new LinkedHashSet<>();
        Set<String> explicitPattern = new LinkedHashSet<>();
        Set<String> explicitEnum = new LinkedHashSet<>();
        int i = 0;
        for (JsonNode r : contract.path("validation")) {
            i++;
            String word = r.path("rule").asText("");
            if (!WORDS.contains(word)) {
                problems.add("rule " + i + ": the rule word '" + word + "' is not known; it is not run");
                continue;
            }
            String onFail = r.path("on-fail").asText(Rule.WARN);
            if (!Rule.WARN.equals(onFail) && !Rule.HOLD.equals(onFail)) {
                problems.add("rule " + i + " (" + word + "): on-fail is warn or hold, not '" + onFail + "'; warn is used");
                onFail = Rule.WARN;
            }
            Tolerance t = tolerance(r.get("tolerance"), word);
            if (t.problem != null) {
                problems.add("rule " + i + " (" + word + "): " + t.problem);
            }
            String given = r.hasNonNull("name") ? r.get("name").asText().strip() : null;
            switch (word) {
                case "required" -> {
                    List<String> fs = strings(r.get("fields"));
                    if (fs.isEmpty()) {
                        problems.add("rule " + i + " (required): no fields");
                    }
                    for (String f : fs) {                           // completeness is counted per field
                        explicitRequired.add(f);
                        out.add(new Rule(given != null && fs.size() == 1 ? given : "required:" + f, word, onFail, t.value, t.percent, List.of(f), r, false));
                    }
                }
                case "unique" -> {
                    List<String> key = strings(r.get("key"));
                    if (key.isEmpty()) {
                        problems.add("rule " + i + " (unique): no key");
                        continue;
                    }
                    List<String> read = new ArrayList<>(key);
                    String per = r.path("per").asText("");
                    if (!per.isEmpty() && !per.equalsIgnoreCase("business_date") && !per.equals("snapshot") && !read.contains(per)) {
                        read.add(per);                              // a key unique per a column (VALID_FROM): that column is part of the key
                    }
                    out.add(new Rule(given != null ? given : "unique:" + String.join("+", key), word, onFail, t.value, t.percent, read, r, false));
                }
                case "row-count" -> {
                    String against = r.path("against").asText("");
                    out.add(new Rule(given != null ? given : "row-count:" + (against.isEmpty() ? "range" : against), word, onFail, t.value, t.percent, List.of(), r, false));
                }
                default -> {
                    String f = r.path("field").asText("");
                    if (f.isEmpty()) {
                        problems.add("rule " + i + " (" + word + "): no field");
                        continue;
                    }
                    if ("pattern".equals(word)) {
                        explicitPattern.add(f);
                    } else if ("enum".equals(word)) {
                        explicitEnum.add(f);
                    }
                    List<String> fs = new ArrayList<>(List.of(f));
                    if ("total".equals(word) && r.hasNonNull("by")) {
                        fs.add(r.get("by").asText());
                    }
                    out.add(new Rule(given != null ? given : word + ":" + f, word, onFail, t.value, t.percent, fs, r, false));
                }
            }
        }
        implied(contract, out, explicitRequired, explicitPattern, explicitEnum);
        List<Rule> named = unique(out, problems);
        List<Rule> changed = new ArrayList<>();
        for (Rule r : named) {
            Change c = changes.get(r.name());
            if (c == null) {
                changed.add(r);
            } else if (!c.off()) {
                String of = "schema:extra".equals(r.name()) ? Rule.WARN : c.onFail();   // an unknown extra column is a warn, never a hold
                changed.add(r.with(of, c.tolerance(), null));
            }
        }
        changes.keySet().stream().filter(n -> named.stream().noneMatch(r -> r.name().equals(n)))
                .forEach(n -> problems.add("the site's override names the rule '" + n + "', which the contract does not have"));
        if (changed.size() > maxRules) {
            problems.add(changed.size() + " rules, more than " + maxRules + " (drishti.quality.rules.max): the first " + maxRules + " run");
            return new Compiled(changed.subList(0, maxRules), problems, owner);
        }
        return new Compiled(changed, problems, owner);
    }

    /** The rules {@code fields:} implies: the required columns are present, an unknown extra column (warn), a required field filled, a field's own pattern or enum. */
    private static void implied(JsonNode contract, List<Rule> out, Set<String> required, Set<String> patterns, Set<String> enums) {
        JsonNode fields = contract.path("fields");
        if (!fields.isArray() || fields.isEmpty()) {
            return;
        }
        ObjectNode none = JsonNodeFactory.instance.objectNode();
        List<String> needed = new ArrayList<>();
        for (JsonNode f : fields) {
            String name = f.path("name").asText("");
            if (name.isEmpty() || vector(f)) {
                continue;
            }
            if ("required".equals(f.path("presence").asText())) {
                needed.add(name);
                if (!required.contains(name)) {
                    out.add(new Rule("required:" + name, "required", Rule.WARN, 0, false, List.of(name), none, true));
                }
            }
            if (f.hasNonNull("pattern") && !patterns.contains(name)) {
                ObjectNode s = JsonNodeFactory.instance.objectNode().put("field", name).put("pattern", f.get("pattern").asText());
                out.add(new Rule("pattern:" + name, "pattern", Rule.WARN, 0, false, List.of(name), s, true));
            }
            if (f.path("enum").isArray() && !enums.contains(name)) {
                ObjectNode s = JsonNodeFactory.instance.objectNode().put("field", name);
                s.set("values", f.get("enum"));
                out.add(new Rule("enum:" + name, "enum", Rule.WARN, 0, false, List.of(name), s, true));
            }
        }
        out.add(new Rule("schema:required", "schema", Rule.WARN, 0, false, needed, none, true));
        List<String> all = new ArrayList<>();
        fields.forEach(f -> all.add(f.path("name").asText("")));
        out.add(new Rule("schema:extra", "schema", Rule.WARN, 0, false, all, JsonNodeFactory.instance.objectNode().put("extra", true), true));
    }

    /** True for a field holding a vector (never read by the quality engine). */
    static boolean vector(JsonNode field) {
        String t = field.path("type").asText("");
        return t.contains("vector") || t.startsWith("list<") && t.contains("double");
    }

    /** Names made unique: a second rule of the same name gets {@code #2}, with a problem. */
    private static List<Rule> unique(List<Rule> rules, List<String> problems) {
        Map<String, Integer> seen = new LinkedHashMap<>();
        List<Rule> out = new ArrayList<>();
        for (Rule r : rules) {
            int n = seen.merge(r.name(), 1, Integer::sum);
            if (n == 1) {
                out.add(r);
            } else if (!r.implied()) {
                problems.add("two rules are named '" + r.name() + "': the second is '" + r.name() + "#" + n + "' (give it a name:)");
                out.add(new Rule(r.name() + "#" + n, r.word(), r.onFail(), r.tolerance(), r.percent(), r.fields(), r.spec(), false));
            }
        }
        return out;
    }

    private record Tolerance(double value, boolean percent, String problem) {}

    private static Tolerance tolerance(JsonNode t, String word) {
        if (t == null || t.isNull()) {
            return new Tolerance(0, false, null);
        }
        String s = t.asText().strip();
        boolean pct = s.endsWith("%");
        try {
            double v = Double.parseDouble(pct ? s.substring(0, s.length() - 1).strip() : s);
            if (v < 0) {
                return new Tolerance(0, false, "tolerance cannot be negative; 0 is used");
            }
            if ("total".equals(word)) {
                return new Tolerance(pct ? v / 100 : v, pct, null);
            }
            double share = pct ? v / 100 : v;
            return share > 1 ? new Tolerance(0, false, "tolerance is a share of rows (0 to 1, or a %); 0 is used") : new Tolerance(share, false, null);
        } catch (NumberFormatException e) {
            return new Tolerance(0, false, "tolerance '" + s + "' is not a number or a %; 0 is used");
        }
    }

    static List<String> strings(JsonNode n) {
        List<String> out = new ArrayList<>();
        if (n != null && n.isArray()) {
            n.forEach(x -> out.add(x.asText()));
        } else if (n != null && n.isTextual()) {
            out.add(n.asText());
        }
        return out;
    }
}
