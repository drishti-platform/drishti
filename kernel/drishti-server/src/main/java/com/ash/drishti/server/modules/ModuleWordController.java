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
package com.ash.drishti.server.modules;

import com.ash.drishti.api.error.DrishtiException;
import com.ash.drishti.api.error.ErrorCode;
import com.ash.drishti.identity.PreferenceStore;
import com.ash.drishti.kernel.api.security.Principal;
import com.ash.drishti.module.runtime.LoadedModule;
import com.ash.drishti.module.runtime.ModuleCommands;
import com.ash.drishti.module.runtime.ModuleLanding;
import com.ash.drishti.module.runtime.ModuleWord;
import com.ash.drishti.registry.AccessRegistry;
import com.ash.drishti.registry.ModuleState;
import com.ash.drishti.registry.Subject;
import com.ash.drishti.server.security.Entitlements;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.core.env.Environment;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * The kernel word {@code MODULE} and a module's command catalogue, as the person (i9f module model, sections 5.2 and 7.3):
 * {@code POST /api/v1/modules/word} runs {@code MODULE}, {@code MODULE <id>}, {@code MODULE <id> COMMANDS}, {@code MODULE <id> ON|OFF}
 * ({@link ModuleWord}); {@code GET /api/v1/modules/{id}/commands} is the catalogue ({@code functions.yaml}). A module is there for a
 * person while it is loaded and on; a module that is not gets one sentence whatever the reason. The person's activation is the preference
 * document {@code modules/activation} ({@code {on: [], off: [], version}}), holding only what differs from the policy
 * ({@code drishti.modules.<id>.activation}: always, on or off; default {@code drishti.modules.activation.default}, on).
 */
@RestController
public class ModuleWordController {

    static final String NS = "modules";
    static final String NAME = "activation";
    private static final ObjectMapper JSON = new ObjectMapper();

    /** The word's text. */
    public record WordIn(String text) {}

    private final ModuleNode node;
    private final AccessRegistry registry;
    private final ModuleConfiguration.Started started;
    private final PreferenceStore store;
    private final Environment env;
    private final Entitlements entitlements;

    public ModuleWordController(ModuleNode node, AccessRegistry registry, ModuleConfiguration.Started started, PreferenceStore store, Environment env,
            Entitlements entitlements) {
        this.entitlements = entitlements;
        this.node = node;
        this.registry = registry;
        this.started = started;
        this.store = store;
        this.env = env;
    }

    @PostMapping("/api/v1/modules/word")
    public Map<String, Object> word(@RequestAttribute(Principal.ATTRIBUTE) Principal p, @RequestBody WordIn in) {
        String text = in == null ? null : in.text();
        ModuleWord.Result r = ModuleWord.run(text, directory(p)).orElseThrow(() -> new DrishtiException(ErrorCode.BAD_REQUEST,
                "this is not the MODULE word"));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("kind", r.kind().name().toLowerCase(Locale.ROOT));
        out.put("module", r.module());
        out.put("address", r.address());
        out.put("text", r.text());
        out.put("data", r.data());
        out.put("bar", r.bar());
        return out;
    }

    /**
     * My modules, as {@code GET /api/v1/modules} carries them (section 3.2): {@code {mine: [{id, title, about, family, landing, active, pinned,
     * requires}], selfService}}, every module the person is entitled to with what the manifest says of it; nothing about a module the person may
     * not use. The same entries {@code MODULE} counts.
     */
    public Map<String, Object> mineOf(Principal p) {
        ModuleWord.Directory dir = directory(p.user());
        List<Map<String, Object>> rows = new ArrayList<>();
        for (ModuleWord.Entry e : dir.entitled()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", e.id());
            m.put("title", e.title());
            var manifest = node.runtime().loaded(e.id()).map(LoadedModule::manifest).orElse(null);
            m.put("about", manifest == null || manifest.about() == null ? "" : manifest.about());
            m.put("family", manifest == null ? null : manifest.family());
            m.put("landing", e.landing());
            m.put("active", e.active());
            m.put("pinned", e.pinned());
            m.put("requires", e.requires());
            rows.add(m);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("mine", rows);
        out.put("selfService", dir.selfService());
        return out;
    }

    @GetMapping("/api/v1/modules/{id}/commands")
    public Map<String, Object> commands(@RequestAttribute(Principal.ATTRIBUTE) Principal p, @PathVariable String id) {
        String key = id.toLowerCase(Locale.ROOT);
        if (entitled(entitlements.subject(p), key) == null) {
            throw new DrishtiException(ErrorCode.MODULE_OFF, ModuleWord.none(id));
        }
        return commandsOf(key);
    }

    private Map<String, Object> commandsOf(String id) {
        return node.runtime().candidate(id).map(ModuleCommands::catalogue)
                .orElseThrow(() -> new DrishtiException(ErrorCode.MODULE_OFF, ModuleWord.none(id)));
    }

    /** The module's state when it is there for the person (on, loaded and theirs: the registry decides, never this class), else null. */
    private ModuleState entitled(Subject who, String id) {
        return registry.module(id).filter(s -> registry.moduleAllowed(who, s.id())).orElse(null);
    }

    private String policy(String id) {
        return env.getProperty("drishti.modules." + id + ".activation", env.getProperty("drishti.modules.activation.default", "on")).toLowerCase(Locale.ROOT);
    }

    ModuleWord.Directory directory(Principal p) {
        String user = p.user();
        Subject who = entitlements.subject(p);
        JsonNode doc = store.get(user, NS, NAME).orElse(null);
        Set<String> on = ids(doc, "on");
        Set<String> off = ids(doc, "off");
        List<ModuleWord.Entry> entries = new ArrayList<>();
        for (ModuleState s : registry.modules()) {
            if (entitled(who, s.id()) == null) {
                continue;
            }
            String pol = policy(s.id());
            boolean active = "always".equals(pol) || on.contains(s.id()) || ("on".equals(pol) && !off.contains(s.id()));
            List<String> requires = registry.manifest(s.id()).map(m -> m.requires()).orElse(List.of());
            String landing = node.runtime().loaded(s.id()).map(l -> ModuleLanding.address(l.manifest(), l.routes()).orElse(null)).orElse(null);
            entries.add(new ModuleWord.Entry(s.id(), s.title(), landing, active, "always".equals(pol), requires));
        }
        return new ModuleWord.Directory() {
            @Override
            public List<ModuleWord.Entry> entitled() {
                return entries;
            }

            @Override
            public Map<String, Object> commands(String id) {
                return commandsOf(id);
            }

            @Override
            public boolean selfService() {
                return !"false".equalsIgnoreCase(env.getProperty("drishti.modules.user-activation", "true"));
            }

            @Override
            public void activate(List<String> ids, boolean turnOn) {
                store(user, doc, ids, turnOn);
            }
        };
    }

    private static Set<String> ids(JsonNode doc, String field) {
        Set<String> out = new java.util.HashSet<>();
        if (doc != null && doc.path(field).isArray()) {
            doc.path(field).forEach(n -> out.add(n.asText()));
        }
        return out;
    }

    private void store(String user, JsonNode old, List<String> ids, boolean turnOn) {
        Set<String> on = ids(old, "on");
        Set<String> off = ids(old, "off");
        for (String id : ids) {
            // only what differs from the policy is kept, so a person follows every later policy change
            boolean policyOn = "on".equals(policy(id)) || "always".equals(policy(id));
            on.remove(id);
            off.remove(id);
            if (turnOn && !policyOn) {
                on.add(id);
            } else if (!turnOn && policyOn) {
                off.add(id);
            }
        }
        ObjectNode doc = JSON.createObjectNode();
        ArrayNode a = doc.putArray("on");
        on.stream().sorted().forEach(a::add);
        ArrayNode b = doc.putArray("off");
        off.stream().sorted().forEach(b::add);
        doc.put("version", (old == null ? 0 : old.path("version").asLong()) + 1);
        store.put(user, NS, NAME, doc);
    }
}
