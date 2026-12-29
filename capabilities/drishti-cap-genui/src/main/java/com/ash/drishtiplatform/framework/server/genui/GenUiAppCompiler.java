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

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.rachana.DrishtiRachana;
import com.ash.drishtiplatform.rachana.SutraExpressions;
import com.ash.drishtiplatform.rachana.SutraProblem;
import com.ash.drishtiplatform.rachana.app.AppCheck;
import com.ash.drishtiplatform.rachana.app.AppDocument;
import com.ash.drishtiplatform.rachana.el.ElCompiler;
import com.ash.drishtiplatform.rachana.model.ElementPanel;
import com.ash.drishtiplatform.rachana.model.ElementsManifest;
import com.ash.drishtiplatform.rachana.model.Sutra;
import com.ash.drishtiplatform.rachana.parse.SutraParser;
import com.ash.drishtiplatform.rachana.profile.Grammar;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.nodes.Node;

/**
 * The server's compile of an application (gate GB, X1 and X2): Rachana's {@code checkApp} over the whole folder, so propose and approve hold
 * the language's own rules ({@code RCH-2180..2189}, the output taint {@code RCH-2188}) and not the host's checks alone; and the stored form
 * of each code panel as the compile writes it ({@link ElementPanel#DECLARATIONS}, Rachana's {@code CodeDeclarations.stored}), which is the
 * only form the bridge hashes and serves.
 *
 * <p>A folder holds {@code pages/<name>.sutra.yaml}; Rachana names a page {@code <name>.v<N>.sutra.yaml}: the pages are handed under that name
 * and each problem is given back under the folder's. The {@code elements} profile is loaded only with the Elements kind manifest on the class
 * path ({@value #ELEMENTS_MANIFEST}); without it an element panel does not compile, and so is never approved. Stateless; thread-safe.
 */
public final class GenUiAppCompiler implements GenUiAppCheck.Language {

    /** Where the Elements kind manifest is read from on the class path. */
    public static final String ELEMENTS_MANIFEST = "elements/" + ElementsManifest.FILE;

    private final Supplier<Grammar> grammar;
    private final Supplier<ElCompiler> el;
    private final ElementsManifest elements;
    private final Supplier<com.ash.drishtiplatform.rachana.app.ActionContracts> contracts;

    /**
     * @param grammar  the host's grammar now (Core, the host profile, its kinds and functions)
     * @param el       the host's expression compiler now
     * @param elements the Elements kind manifest, or null when this server has none
     * @param contracts the action contracts the installed modules offer ({@link GenUiActions#rachanaContracts}), or null for none given
     */
    public GenUiAppCompiler(Supplier<Grammar> grammar, Supplier<ElCompiler> el, ElementsManifest elements,
            Supplier<com.ash.drishtiplatform.rachana.app.ActionContracts> contracts) {
        this.grammar = grammar;
        this.el = el;
        this.elements = elements;
        this.contracts = contracts;
    }

    /** Drishti's compiler: the instance now, the installed modules' action contracts, and the Elements manifest from the class path when there. */
    public static GenUiAppCompiler drishti(Supplier<com.ash.drishtiplatform.rachana.app.ActionContracts> contracts) {
        return new GenUiAppCompiler(() -> DrishtiRachana.current().grammar(), DrishtiRachana::compiler, classPathManifest(), contracts);
    }

    /** The Elements kind manifest on the class path, or null (then element panels do not compile). */
    static ElementsManifest classPathManifest() {
        ClassLoader cl = GenUiAppCompiler.class.getClassLoader();
        if (cl.getResource(ELEMENTS_MANIFEST) == null) {
            return null;
        }
        try {
            return ElementsManifest.load(path -> {
                try (InputStream in = cl.getResourceAsStream("elements/" + path)) {
                    return in == null ? null : new String(in.readAllBytes(), StandardCharsets.UTF_8);
                } catch (IOException e) {
                    return null;
                }
            });
        } catch (IllegalArgumentException e) {
            org.slf4j.LoggerFactory.getLogger(GenUiAppCompiler.class).warn("genui: the Elements kind manifest {} cannot stand: {}", ELEMENTS_MANIFEST, e.getMessage());
            return null;
        }
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public List<GenUiAppFolder.Problem> check(Principal who, Map<String, String> files) {
        Folder f = folder(files);
        if (f == null) {
            return List.of(new GenUiAppFolder.Problem("RCH-2141", "the folder holds no application document (<name>.app.yaml)", "", ""));
        }
        List<GenUiAppFolder.Problem> out = new ArrayList<>();
        try {
            Grammar g = grammar();
            ElCompiler compiler = el.get();
            List<SutraProblem> ps = AppCheck.check(f.appText(), f.appFile(), g, f.pages(), compiler,
                    (gr, text, file) -> new SutraParser(gr).parse(asScreen(text), file, "genui"),
                    (gr, sutra) -> new SutraExpressions(compiler).check(sutra));
            for (SutraProblem p : ps) {
                if (SutraProblem.ERROR.equals(p.severity())) {
                    String file = p.location() == null ? f.appFile() : f.back().getOrDefault(p.location().file(), p.location().file());
                    out.add(new GenUiAppFolder.Problem(p.code(), GenUiCheck.plain(p.message()), file, p.path() == null ? "" : p.path()));
                }
            }
        } catch (RuntimeException e) {
            out.add(new GenUiAppFolder.Problem("RCH-2001", "the application could not be compiled: " + GenUiCheck.plain(e.getMessage()), f.appFile(), ""));
        }
        return out;
    }

    /**
     * The stored forms of the code panels of one page of a folder, by panel id, as the compile writes them; empty for a page with none, null
     * when the page does not compile as a page of its application (then no panel of it is served).
     */
    public Map<String, Map<String, Object>> declarations(Map<String, String> files, String pageFile) {
        Sutra sutra = page(files, pageFile);
        if (sutra == null) {
            return null;
        }
        Map<String, Map<String, Object>> out = new LinkedHashMap<>();
        if (sutra.extension(ElementPanel.DECLARATIONS) instanceof Map<?, ?> m) {
            for (Map.Entry<?, ?> e : m.entrySet()) {
                if (e.getValue() instanceof Map<?, ?> d) {
                    Map<String, Object> one = new LinkedHashMap<>();
                    d.forEach((k, v) -> one.put(String.valueOf(k), v));
                    out.put(String.valueOf(e.getKey()), Collections.unmodifiableMap(one));
                }
            }
        }
        return Collections.unmodifiableMap(out);
    }

    /** One page of a folder compiled as a page of its application, or null when it does not compile. */
    public Sutra page(Map<String, String> files, String pageFile) {
        Folder f = folder(files);
        String text = files.get(pageFile);
        if (f == null || text == null) {
            return null;
        }
        try {
            Grammar g = grammar();
            AppDocument doc = AppDocument.read(f.appText(), f.appFile(), g.level(), el.get()).doc();
            if (doc == null) {
                return null;
            }
            return new SutraParser(g.withApps(name -> doc)).parse(asScreen(text), f.named().getOrDefault(pageFile, pageFile), "genui");
        } catch (RuntimeException e) {                      // a SutraException included: the page does not compile
            return null;
        }
    }

    private Grammar grammar() {
        Grammar g = grammar.get().withCode(true);
        if (contracts != null) {
            g = g.withActions(contracts.get());
        }
        return elements == null ? g : g.withElements(elements);
    }

    /** The folder as Rachana reads it: the application document, the pages under Rachana's names, and the way back to the folder's names. */
    private record Folder(String appFile, String appText, Map<String, String> pages, Map<String, String> back, Map<String, String> named) {}

    private static Folder folder(Map<String, String> files) {
        String appFile = null;
        for (String k : files.keySet()) {
            if (!k.contains("/") && k.endsWith(".app.yaml")) {
                appFile = k;
            }
        }
        if (appFile == null) {
            return null;
        }
        Map<String, String> pages = new LinkedHashMap<>();
        Map<String, String> back = new LinkedHashMap<>();
        Map<String, String> named = new LinkedHashMap<>();
        back.put(appFile, appFile);
        for (Map.Entry<String, String> e : files.entrySet()) {
            String k = e.getKey();
            if (k.startsWith("pages/") && k.endsWith(".sutra.yaml")) {
                String stem = k.substring("pages/".length(), k.length() - ".sutra.yaml".length());
                String rachana = stem + ".v" + version(e.getValue()) + ".sutra.yaml";
                pages.put(rachana, e.getValue());
                back.put(rachana, k);
                named.put(k, rachana);
            }
        }
        return new Folder(appFile, files.get(appFile), pages, back, named);
    }

    /** A page's {@code version} (1 when absent), as the folder check reads it. */
    private static String version(String text) {
        LoaderOptions o = new LoaderOptions();
        o.setMaxAliasesForCollections(0);
        o.setAllowDuplicateKeys(false);
        o.setNestingDepthLimit(40);
        o.setCodePointLimit(1_000_000);
        try {
            Object root = new Yaml(o).load(text);
            Object v = root instanceof Map<?, ?> m ? m.get("version") : null;
            return v == null ? "1" : String.valueOf(v);
        } catch (RuntimeException e) {
            return "1";
        }
    }

    /** Drishti's parser asks for {@code match:} (see {@link GenUiCheck#asScreen}); a page of an application names no entity. */
    private static String asScreen(String text) {
        Node root;
        try {
            LoaderOptions o = new LoaderOptions();
            o.setMaxAliasesForCollections(0);
            o.setNestingDepthLimit(40);
            o.setCodePointLimit(1_000_000);
            root = new Yaml(o).compose(new StringReader(text));
        } catch (RuntimeException e) {
            return text;
        }
        return GenUiCheck.asScreen(text, root);
    }
}
