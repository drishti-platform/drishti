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
package com.ash.drishtiplatform.framework.server.modules;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import com.ash.drishtiplatform.framework.module.runtime.LoadedModule;
import com.ash.drishtiplatform.framework.module.runtime.ModuleCommands;
import com.ash.drishtiplatform.framework.module.runtime.ModuleLanding;
import com.ash.drishtiplatform.framework.module.runtime.ModuleWord;
import com.ash.drishtiplatform.framework.registry.AccessRegistry;
import com.ash.drishtiplatform.framework.registry.ModuleState;
import com.ash.drishtiplatform.framework.registry.Subject;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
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

    /** The word's text. */
    public record WordIn(String text) {}

    private final ModuleNode node;
    private final AccessRegistry registry;
    private final ModuleActivation activation;
    private final Entitlements entitlements;

    public ModuleWordController(ModuleNode node, AccessRegistry registry, ModuleActivation activation, Entitlements entitlements) {
        this.entitlements = entitlements;
        this.node = node;
        this.registry = registry;
        this.activation = activation;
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
        ModuleWord.Directory dir = directory(p);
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

    ModuleWord.Directory directory(Principal p) {
        List<ModuleState> entitled = activation.entitled(p);
        Set<String> active = activation.effective(entitled, activation.document(p.user()));
        List<ModuleWord.Entry> entries = new ArrayList<>();
        for (ModuleState s : entitled) {
            boolean pinned = activation.policy(s.id()) == ModuleActivation.Policy.ALWAYS;
            List<String> requires = registry.manifest(s.id()).map(m -> m.requires()).orElse(List.of());
            String landing = node.runtime().loaded(s.id()).map(l -> ModuleLanding.address(l.manifest(), l.routes()).orElse(null)).orElse(null);
            entries.add(new ModuleWord.Entry(s.id(), s.title(), landing, active.contains(s.id()), pinned, requires,
                    pinned && activation.required().is(s.id()) ? activation.required().application() : null));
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
                return activation.selfService();
            }

            @Override
            public void activate(List<String> ids, boolean turnOn) {
                activation.change(p, ids, turnOn);
            }
        };
    }

    /** {@code PUT /api/v1/modules/mine/{id}} {@code {active}}: the person's own switch, the same step as {@code MODULE <id> ON|OFF}. */
    @PutMapping("/api/v1/modules/mine/{id}")
    public Map<String, Object> switchMine(@RequestAttribute(Principal.ATTRIBUTE) Principal p, @PathVariable String id, @RequestBody SwitchIn in) {
        if (in == null || in.active() == null) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "send {\"active\": true|false}");
        }
        String key = id.toLowerCase(Locale.ROOT);
        ModuleWord.Result r = ModuleWord.run("MODULE " + key + (in.active() ? " ON" : " OFF"), directory(p)).orElseThrow();
        if (r.kind() == ModuleWord.Kind.REFUSED) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, r.text());
        }
        Map<String, Object> out = new LinkedHashMap<>(mineOf(p));
        out.put("text", r.text());
        out.put("changed", r.data());
        return out;
    }

    /** The switch's body. */
    public record SwitchIn(Boolean active) {}

    /** {@code DELETE /api/v1/admin/modules/activation/{user}}: support forgets one person's choices (administrators). */
    @DeleteMapping("/api/v1/admin/modules/activation/{user}")
    public Map<String, Object> reset(@RequestAttribute(Principal.ATTRIBUTE) Principal p, @PathVariable String user) {
        entitlements.requireAdmin(p);
        return Map.of("user", user, "reset", activation.reset(p.user(), user));
    }
}
