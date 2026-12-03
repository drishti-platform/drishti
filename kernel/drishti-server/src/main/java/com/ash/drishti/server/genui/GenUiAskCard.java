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
package com.ash.drishti.server.genui;

import com.ash.drishti.kernel.api.security.Principal;
import com.ash.drishti.rachana.LiveCompiler;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.NodeTuple;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.SequenceNode;

/**
 * The prompt card of Ask (design D16, lane GK): the system prompt the server loop sends word for word, kept in one file
 * ({@code genui/ask_card.md}, the text between the two {@code card} markers) or, when {@code drishti.genui.ask.card} names a file, in the site's own. The card is
 * held to checks before it is ever used: it fits the size cap, every {@code yaml sutra} block in it is a Sutra the server's own check ({@link GenUiCheck}) accepts
 * with no problem and no warning over the five table shapes of {@code genui/ask_card_tables.json}, no block writes rows or an address or a hand-made panel, and every
 * block's doc answers a question. A card that fails is refused with the reason and Ask answers "switched off", never a half-working prompt. Its hash goes into the audit
 * detail of every answer.
 */
public final class GenUiAskCard {

    /** The size cap of the card between the markers (design section 6: about 3,250 tokens). */
    public static final int MAX_CHARS = 14_000;
    public static final String BEGIN = "<!-- card:begin -->";
    public static final String END = "<!-- card:end -->";
    private static final Pattern BLOCK = Pattern.compile("```yaml sutra\\R(.*?)\\R```", Pattern.DOTALL);
    private static final ObjectMapper JSON = new ObjectMapper();

    private final String text;
    private final String hash;
    private final String problem;

    private GenUiAskCard(String text, String hash, String problem) {
        this.text = text;
        this.hash = hash;
        this.problem = problem;
    }

    /** True when the card passed its checks and Ask may use it. */
    public boolean usable() {
        return problem == null;
    }

    /** The card, for the system message; empty when it is not usable. */
    public String text() {
        return usable() ? text : "";
    }

    /** The first 16 hex characters of the card's SHA-256: which card produced an answer. */
    public String hash() {
        return hash;
    }

    /** Why the card is refused, or null. */
    public String problem() {
        return problem;
    }

    /** A card refused outright (the file could not be read, ...). */
    public static GenUiAskCard refused(String why) {
        return new GenUiAskCard("", "", why);
    }

    /**
     * Reads the built-in card, or the file {@code override} names when it is not blank, and checks it with {@code checker} (the server's own check over the card's
     * tables: see {@link #checker}).
     */
    public static GenUiAskCard load(String override, GenUiCheck checker) {
        String raw;
        try {
            if (override == null || override.isBlank()) {
                raw = builtIn();
            } else {
                raw = Files.readString(Path.of(override.strip()), StandardCharsets.UTF_8);
            }
        } catch (IOException | RuntimeException e) {
            return refused("the card could not be read" + (override == null || override.isBlank() ? "" : " from " + override.strip()) + ": " + e.getMessage());
        }
        String card = between(raw);
        List<String> why = validate(card, checker);
        return new GenUiAskCard(card, com.ash.tools.codec.Hashes.sha256Hex(card).substring(0, 16), why.isEmpty() ? null : String.join("; ", why));
    }

    /** The whole built-in resource. */
    public static String builtIn() {
        try (InputStream in = GenUiAskCard.class.getResourceAsStream("/genui/ask_card.md")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException("the built-in Ask card is missing from the server: " + e.getMessage(), e);
        }
    }

    /** The text between the card markers (the whole text when a site's file has none). */
    public static String between(String raw) {
        int a = raw.indexOf(BEGIN);
        int b = raw.indexOf(END);
        return a >= 0 && b > a ? raw.substring(a + BEGIN.length(), b).strip() : raw.strip();
    }

    /** The {@code yaml sutra} blocks of a card. */
    public static List<String> sutras(String card) {
        List<String> out = new ArrayList<>();
        Matcher m = BLOCK.matcher(card);
        while (m.find()) {
            out.add(m.group(1) + "\n");
        }
        return out;
    }

    /** The five tables of the card's examples, columns only (read from {@code genui/ask_card_tables.json}). */
    public static List<GenUiData.Table> tables() {
        try (InputStream in = GenUiAskCard.class.getResourceAsStream("/genui/ask_card_tables.json")) {
            JsonNode all = JSON.readTree(in).get("tables");
            List<GenUiData.Table> out = new ArrayList<>();
            all.fields().forEachRemaining(e -> {
                List<GenUiData.Col> cols = new ArrayList<>();
                for (JsonNode c : e.getValue().get("columns")) {
                    cols.add(new GenUiData.Col(c.get("name").asText(), c.get("type").asText(), null, null, false, c.has("additive") ? c.get("additive").asBoolean() : null));
                }
                out.add(new GenUiData.Table(e.getKey(), e.getKey(), "", null, false, true, "card", false, cols));
            });
            return out;
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException("the card's table shapes are missing from the server: " + e.getMessage(), e);
        }
    }

    /** A check over {@code tables} for everyone, with every fragment of {@code catalogue} visible: the card's own examples are judged by the server's own rules. */
    public static GenUiCheck checker(List<GenUiData.Table> tables, GenUiCatalogue catalogue, LiveCompiler compiler) {
        GenUiVisibility.Access all = new GenUiVisibility.Access() {
            @Override
            public boolean moduleOn(String module) {
                return true;
            }

            @Override
            public String moduleOfPack(String pack) {
                return null;
            }

            @Override
            public boolean packVisible(Principal who, String pack) {
                return true;
            }
        };
        return new GenUiCheck(who -> tables, catalogue, new GenUiVisibility(all), compiler, 100);
    }

    /** The reasons a card is refused: empty when it passes (size, blocks that compile with no warning, blocks that obey the card, a question in every doc). */
    public static List<String> validate(String card, GenUiCheck checker) {
        List<String> why = new ArrayList<>();
        if (card.length() > MAX_CHARS) {
            why.add("the card is " + card.length() + " characters; at most " + MAX_CHARS);
        }
        List<String> blocks = sutras(card);
        if (blocks.isEmpty()) {
            why.add("the card has no yaml sutra block: its examples are what the model copies");
        }
        Principal who = new Principal("ask-card", List.of());
        int n = 0;
        for (String b : blocks) {
            n++;
            Map<String, Object> r = checker.verify(who, b);
            List<?> problems = (List<?>) r.get("problems");
            if (!Boolean.TRUE.equals(r.get("ok")) || !problems.isEmpty()) {
                why.add("example " + n + " does not check clean: " + r.get("summary") + (problems.isEmpty() ? "" : " " + problems.stream().map(p -> String.valueOf(((Map<?, ?>) p).get("code"))).toList()));
            }
            obeys(b, n, why);
        }
        return why;
    }

    /** Test 2 of the card test: no block writes data, an address or a hand-made panel, and every doc description starts with the question. */
    private static void obeys(String block, int n, List<String> why) {
        Node root;
        try {
            root = new Yaml(new LoaderOptions()).compose(new java.io.StringReader(block));
        } catch (RuntimeException e) {
            why.add("example " + n + " is not YAML");
            return;
        }
        if (!(root instanceof MappingNode m)) {
            why.add("example " + n + " is not a mapping");
            return;
        }
        if (GenUiRules.get(m, "data") instanceof MappingNode d) {
            for (NodeTuple t : d.getValue()) {
                if (!(t.getValueNode() instanceof MappingNode e) || e.getValue().stream().anyMatch(x -> !(x.getKeyNode() instanceof ScalarNode k)
                        || !(k.getValue().equals("table") || k.getValue().equals("as")))) {
                    why.add("example " + n + ": a data entry other than { table: <name> } (and as: record)");
                }
            }
        }
        if (anyKey(GenUiRules.get(m, "panels"), "kind")) {
            why.add("example " + n + ": a hand-written panel (kind:); the card builds from fragments");
        }
        if (!(GenUiRules.get(m, "doc") instanceof MappingNode doc) || !(GenUiRules.get(doc, "description") instanceof ScalarNode desc)
                || !desc.getValue().startsWith("Answers the question: ")) {
            why.add("example " + n + ": doc.description does not start with 'Answers the question: '");
        }
    }

    private static boolean anyKey(Node n, String key) {
        if (n instanceof MappingNode m) {
            return m.getValue().stream().anyMatch(t -> t.getKeyNode() instanceof ScalarNode k && k.getValue().equals(key) || anyKey(t.getValueNode(), key));
        }
        if (n instanceof SequenceNode s) {
            return s.getValue().stream().anyMatch(x -> anyKey(x, key));
        }
        return false;
    }
}
