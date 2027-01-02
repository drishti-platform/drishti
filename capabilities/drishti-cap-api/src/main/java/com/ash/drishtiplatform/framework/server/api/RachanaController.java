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
package com.ash.drishtiplatform.framework.server.api;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import com.ash.drishtiplatform.framework.rachana.SutraRegistry;
import com.ash.drishtiplatform.framework.server.rachana.RachanaAsCaller;
import com.ash.drishtiplatform.rachana.format.Formats;
import com.ash.drishtiplatform.rachana.parse.SutraBlocks;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The Rachana language for editors: {@code GET /api/v1/rachana/schema} is the JSON Schema of a Sutra with this server's
 * formats and kinds filled in. Sutra Studio completes and checks with it; any editor that reads JSON Schema can too. Every answer is the
 * caller's ({@link RachanaAsCaller}): no panel kind of a module they are not entitled to, no fragment of a pack they may not see.
 */
@RestController
@RequestMapping("/api/v1/rachana")
public class RachanaController {

    private final Formats formats;
    private final PackRegistry packs;
    private final SutraRegistry sutras;
    private final RachanaAsCaller asCaller;
    private final com.ash.drishtiplatform.framework.server.security.Entitlements entitlements;

    public RachanaController(Formats formats, PackRegistry packs, SutraRegistry sutras, RachanaAsCaller asCaller,
            com.ash.drishtiplatform.framework.server.security.Entitlements entitlements) {
        this.asCaller = asCaller;
        this.entitlements = entitlements;
        this.formats = formats;
        this.packs = packs;
        this.sutras = sutras;
        com.ash.drishtiplatform.framework.rachana.DrishtiRachana.servedKinds(() -> {          // the schema's match.kind list: the kinds the enabled packs serve
            TreeSet<String> kinds = new TreeSet<>();
            packs.packs().forEach(p -> kinds.addAll(p.kinds()));
            return kinds;
        });
    }

    @GetMapping(path = "/schema", produces = "application/schema+json")
    public Map<String, Object> schema(@RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        Object schema = mutable(asCaller.rachana(who).schema(formats.names()));
        onlyKinds(schema, k -> entitlements.mayOpenKind(who, k));
        @SuppressWarnings("unchecked")
        Map<String, Object> out = (Map<String, Object>) schema;
        return out;
    }

    /** A copy of a schema tree whose maps and lists may be changed. */
    private static Object mutable(Object n) {
        if (n instanceof Map<?, ?> m) {
            Map<String, Object> out = new LinkedHashMap<>();
            m.forEach((k, v) -> out.put(String.valueOf(k), mutable(v)));
            return out;
        }
        if (n instanceof List<?> l) {
            List<Object> out = new ArrayList<>();
            l.forEach(v -> out.add(mutable(v)));
            return out;
        }
        return n;
    }

    /** Leaves in every {@code match.kind} list only the kinds the caller may open (a kind of a module they are not entitled to is not there). */
    @SuppressWarnings("unchecked")
    private static void onlyKinds(Object n, java.util.function.Predicate<String> mayOpen) {
        if (n instanceof Map<?, ?> m) {
            if (m.get("properties") instanceof Map<?, ?> props && props.get("match") instanceof Map<?, ?> match
                    && match.get("properties") instanceof Map<?, ?> mp && mp.get("kind") instanceof Map<?, ?> kind && kind.get("enum") instanceof List<?> kinds) {
                ((List<Object>) kinds).removeIf(k -> !mayOpen.test(String.valueOf(k)));
            }
            m.values().forEach(v -> onlyKinds(v, mayOpen));
        } else if (n instanceof List<?> l) {
            l.forEach(v -> onlyKinds(v, mayOpen));
        }
    }

    /** The shared panel blocks loaded ({@code <name>.v<N>.block.yaml}) the caller sees: name, version, description, parameters and file, no text. */
    @GetMapping("/blocks")
    public Map<String, Object> blocks(@RequestAttribute(Principal.ATTRIBUTE) Principal who) {
        List<Map<String, Object>> out = new ArrayList<>();
        com.ash.drishtiplatform.framework.rachana.DrishtiRachana.blocks().blocks().stream().filter(b -> asCaller.seesBlock(who, b.name()))
                .forEach(b -> out.add(describe(b, false)));     // each once (a pack's block answers to two names)
        return Map.of("blocks", out);
    }

    /** One shared block with its text, for the designer's read-only view (a block is edited in its file); one the caller may not see is not found. */
    @GetMapping("/blocks/{name}/{version}")
    public Map<String, Object> block(@RequestAttribute(Principal.ATTRIBUTE) Principal who, @PathVariable String name, @PathVariable int version) {
        return com.ash.drishtiplatform.framework.rachana.DrishtiRachana.blocks().find(name + "@" + version).filter(b -> asCaller.seesBlock(who, b.name()))
                .map(b -> describe(b, true))
                .orElseThrow(() -> new DrishtiException(ErrorCode.SUTRA_NOT_FOUND, "no shared block " + name + "@" + version));
    }

    private Map<String, Object> describe(SutraBlocks.Block b, boolean text) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", b.name());
        m.put("version", b.version());
        m.put("ref", b.ref());
        m.put("description", b.description());
        m.put("params", b.params());
        m.put("file", b.file());
        m.put("source", sutras.relative(b.path()));
        if (text) {
            m.put("text", b.text());
        }
        return m;
    }
}
