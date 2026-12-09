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
package com.ash.drishtiplatform.framework.server.switches;

import com.ash.drishtiplatform.framework.engine.command.Mnemonics;
import com.ash.drishtiplatform.framework.packs.Pack;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Every command of the loaded packs with what it does, the same source as docs/guides/COMMAND_CATALOG.md (tools/command_catalog.py): the
 * pack's mnemonic and label, the one-line {@code description} of the kind's data contract ({@code contracts/<kind>.contract.yaml} in the
 * pack), and an example (the pack's own example command for it, else the mnemonic with the example id its contract records). Read once per
 * set of loaded packs.
 */
public final class CommandCatalog {

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());

    /** One command: its mnemonic, kind, label, what it does and an example. */
    public record Command(String code, String kind, String label, String description, String example) {}

    /**
     * How a kind may be listed, from its contract's {@code list:} (docs/contracts/README.md): {@code requires}, the fields one of which must
     * narrow a list of it, and {@code why}, the line the form and the refusal show. A vector-heavy input (scenario PVs: a million positions,
     * each with its scenarios) is never listed whole.
     */
    public record ListRule(String kind, List<String> requires, String why) {}

    /** One pack with its commands. */
    public record PackCommands(Pack pack, List<Command> commands) {}

    private record Cached(long version, List<PackCommands> packs) {}

    private final PackRegistry registry;
    private final Mnemonics mnemonics;
    private volatile Cached cached = new Cached(-1, List.of());

    private final com.ash.drishtiplatform.framework.packs.edition.Edition edition;

    public CommandCatalog(PackRegistry registry, Mnemonics mnemonics) {
        this(registry, mnemonics, com.ash.drishtiplatform.framework.packs.edition.Edition.NONE);
    }

    /** With an edition: the commands it hides are not in the catalogue (FUNC, Admin → Functions). */
    public CommandCatalog(PackRegistry registry, Mnemonics mnemonics, com.ash.drishtiplatform.framework.packs.edition.Edition edition) {
        this.registry = registry;
        this.mnemonics = mnemonics;
        this.edition = edition;
    }

    public List<PackCommands> packs() {
        Cached c = cached;
        long v = registry.version();
        if (c.version() != v) {
            c = new Cached(v, build());
            cached = c;
        }
        return c.packs();
    }

    /** The command named {@code code} (any case), if a loaded pack defines it. */
    public java.util.Optional<Command> command(String code) {
        String c = code == null ? "" : code.toUpperCase(Locale.ROOT);
        return packs().stream().flatMap(p -> p.commands().stream()).filter(x -> x.code().equals(c)).findFirst();
    }

    /** The list rule of a kind whose contract declares one (see {@link ListRule}). */
    public java.util.Optional<ListRule> listRule(String kind) {
        packs();
        return java.util.Optional.ofNullable(listRules.get(kind));
    }

    private volatile Map<String, ListRule> listRules = Map.of();

    private List<PackCommands> build() {
        Map<String, ListRule> rules = new java.util.HashMap<>();
        List<PackCommands> out = new ArrayList<>();
        for (Pack p : registry.packs().stream().sorted(Comparator.comparing(Pack::name)).toList()) {
            List<Command> commands = new ArrayList<>();
            for (String kind : p.kinds()) {
                String code = mnemonics.codeFor(kind);
                if (code == null || !edition.commandShown(code)) {
                    continue;
                }
                JsonNode contract = contract(p.dir(), kind);
                if (contract.path("list").path("requires").isArray() && !contract.path("list").path("requires").isEmpty()) {
                    List<String> req = new ArrayList<>();
                    contract.path("list").path("requires").forEach(n -> req.add(n.asText()));
                    rules.put(kind, new ListRule(kind, List.copyOf(req), contract.path("list").path("why").asText("")));
                }
                String label = mnemonics.of(code).map(m -> m.label()).filter(s -> s != null && !s.isBlank())
                        .orElse(contract.path("title").asText(kind));
                commands.add(new Command(code, kind, label, oneLine(contract.path("description").asText("")), example(code, p, contract)));
            }
            commands.sort(Comparator.comparing(Command::code));
            out.add(new PackCommands(p, List.copyOf(commands)));
        }
        listRules = Map.copyOf(rules);
        return List.copyOf(out);
    }

    private static JsonNode contract(Path dir, String kind) {
        Path f = dir == null ? null : dir.resolve("contracts").resolve(kind + ".contract.yaml");
        if (f == null || !Files.isRegularFile(f)) {
            return YAML.createObjectNode();
        }
        try {
            JsonNode n = YAML.readTree(java.nio.file.Files.readAllBytes(f));
            return n == null ? YAML.createObjectNode() : n;
        } catch (IOException e) {
            return YAML.createObjectNode();
        }
    }

    private static String oneLine(String text) {
        return String.join(" ", text.trim().split("\\s+"));
    }

    private static String example(String code, Pack p, JsonNode contract) {
        Object console = p.manifest().get("console");
        if (console instanceof Map<?, ?> c && c.get("examples") instanceof List<?> examples) {
            for (Object e : examples) {
                Object cmd = e instanceof List<?> l && !l.isEmpty() ? l.get(0) : e;
                String s = String.valueOf(cmd).trim();
                if (s.split("\\s+", 2)[0].equals(code)) {
                    return s;
                }
            }
        }
        String key = contract.path("key").path(0).asText("");
        for (JsonNode f : contract.path("fields")) {
            if (f.path("name").asText().equals(key) && !f.path("example").asText("").isEmpty()) {
                return code + " " + f.path("example").asText();
            }
        }
        return "";
    }
}
