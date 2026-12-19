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
import com.ash.drishtiplatform.framework.rachana.SutraRegistry;
import com.ash.drishtiplatform.rachana.parse.SutraBlocks;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The fragment library with its docstrings, for a component browser or an AI agent (Sutra Next phase 1, RACHANA_REFERENCE.md): the Drishti
 * UI kit's fragments (unqualified, {@code origin: kit}) and the enabled packs' own (namespaced, {@code trading/legs}); kept as an alias
 * beside {@code GET /api/v1/ui-kit} ({@link UiKitController}), which adds the assets and the brand.
 * {@code GET /api/v1/sutras/library} lists every fragment ({@code <name>.v<N>.fragment.yaml}) with its {@code doc:}, its
 * parameters and defaults and its source file; {@code ?blocks=true} adds the older shared blocks (their doc may be empty).
 * {@code GET /api/v1/sutras/library/{name}/{version}} reads one with its text. Read-only; a fragment is edited in its file.
 */
@RestController
@RequestMapping("/api/v1/sutras/library")
public class SutraLibraryController {

    private final SutraRegistry sutras;
    private final com.ash.drishtiplatform.framework.server.genui.GenUiVisibility visibility;

    public SutraLibraryController(SutraRegistry sutras, com.ash.drishtiplatform.framework.server.genui.GenUiVisibility visibility) {
        this.sutras = sutras;
        this.visibility = visibility;
    }

    /**
     * Whether the caller sees the block: the UI kit's and the site's are everyone's; a pack's namespaced block follows the pack and the
     * module that owns it (switches and the caller's rights, as the GenUI catalogue): unseen is absent.
     */
    public boolean sees(com.ash.drishtiplatform.api.kernel.security.Principal who, SutraBlocks.Block b) {
        int slash = b.name().indexOf('/');
        if (slash < 0 || com.ash.drishtiplatform.framework.rachana.DrishtiRachana.blocks().fromKit(b)) {
            return true;
        }
        String pack = b.name().substring(0, slash);
        return visibility.sees(who, pack, visibility.moduleOfPack(pack));
    }

    /** Whether the fragments of a Rachana library are listed for the caller ({@link com.ash.drishtiplatform.framework.server.genui.GenUiVisibility#listsLibrary}). */
    public boolean listsLibrary(com.ash.drishtiplatform.api.kernel.security.Principal who, Map<String, Object> libraryFragment) {
        return visibility.listsLibrary(who, String.valueOf(libraryFragment.get("library")));
    }

    @GetMapping
    public Map<String, Object> library(@RequestParam(name = "blocks", defaultValue = "false") boolean blocks,
            @org.springframework.web.bind.annotation.RequestAttribute(com.ash.drishtiplatform.api.kernel.security.Principal.ATTRIBUTE)
            com.ash.drishtiplatform.api.kernel.security.Principal who) {
        List<Map<String, Object>> out = new ArrayList<>();
        com.ash.drishtiplatform.framework.rachana.DrishtiRachana.blocks().blocks().stream().filter(b -> blocks || b.fragment()).filter(b -> sees(who, b))
                .forEach(b -> out.add(describe(b, false)));
        com.ash.drishtiplatform.framework.rachana.DrishtiLibraries.fragments(com.ash.drishtiplatform.framework.rachana.DrishtiRachana.libraries()).stream()   // Rachana libraries: core/..., finance/...
                .filter(m -> visibility.listsLibrary(who, String.valueOf(m.get("library")))).forEach(out::add);   // the libraries the caller's modules name (unseen is absent)
        return Map.of("fragments", out, "count", out.size());
    }

    @GetMapping("/{name}/{version}")
    public Map<String, Object> fragment(@PathVariable String name, @PathVariable int version,
            @org.springframework.web.bind.annotation.RequestAttribute(com.ash.drishtiplatform.api.kernel.security.Principal.ATTRIBUTE)
            com.ash.drishtiplatform.api.kernel.security.Principal who) {
        return com.ash.drishtiplatform.framework.rachana.DrishtiRachana.blocks().find(name + "@" + version).filter(b -> sees(who, b)).map(b -> describe(b, true))
                .or(() -> com.ash.drishtiplatform.framework.rachana.DrishtiLibraries.fragments(com.ash.drishtiplatform.framework.rachana.DrishtiRachana.libraries()).stream()
                        .filter(m -> (name + "@" + version).equals(m.get("ref")) && visibility.seesLibrary(who, String.valueOf(m.get("library")))).findFirst())
                .orElseThrow(() -> new DrishtiException(ErrorCode.SUTRA_NOT_FOUND, "no fragment " + name + "@" + version));
    }

    /** One block or fragment for a listing: its ref, docstring, parameters, origin ({@code kit}, a pack's name, or {@code site}) and source. */
    Map<String, Object> describe(SutraBlocks.Block b, boolean text) {
        Map<String, Object> doc = b.doc();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ref", b.ref());
        m.put("name", b.name());
        m.put("version", b.version());
        m.put("fragment", b.fragment());
        m.put("summary", doc.getOrDefault("summary", b.description()));
        m.put("params", b.params());
        m.put("doc", doc);
        m.put("origin", com.ash.drishtiplatform.framework.rachana.DrishtiRachana.blocks().fromKit(b) ? "kit" : b.name().contains("/") ? b.name().substring(0, b.name().indexOf('/')) : "site");
        m.put("source", sutras.relative(b.path()));
        if (text) {
            m.put("text", b.text());
        }
        return m;
    }
}
