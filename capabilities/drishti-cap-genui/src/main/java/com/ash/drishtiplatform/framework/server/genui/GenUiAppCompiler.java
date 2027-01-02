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
import java.io.StringReader;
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
 * The server's compile of an application: Rachana's {@code checkApp} over the whole folder, so propose and approve hold
 * the language's own rules ({@code RCH-2180..2189}, the output taint {@code RCH-2188}) and not the host's checks alone; and the stored form
 * of each code panel as the compile writes it ({@link ElementPanel#DECLARATIONS}, Rachana's {@code CodeDeclarations.stored}), which is the
 * only form the bridge hashes and serves.
 *
 * <p>A folder holds {@code pages/<name>.sutra.yaml}; Rachana names a page {@code <name>.v<N>.sutra.yaml}: the pages are handed under that name
 * and each problem is given back under the folder's. The {@code elements} profile holds the kinds of the one Elements source of this server
 * ({@link GenUiElementsSource}: the manifest {@code drishti.genui.elements.manifest} names, held to {@code drishti.genui.elements.offered}), the
 * same object the tools' card reads; without one an element panel does not compile, and so is never approved. Stateless; thread-safe.
 */
public final class GenUiAppCompiler implements GenUiAppCheck.Language {

    private final Supplier<Grammar> grammar;
    private final Supplier<ElCompiler> el;
    private final ElementsManifest elements;
    private final Supplier<com.ash.drishtiplatform.rachana.app.ActionContracts> contracts;
    private final Supplier<String> modules;
    /** The instance as one person may use it ({@link GenUiVisibility#rachana}); null only for a compiler made with a fixed grammar (a test, a tool). */
    private final java.util.function.Function<Principal, com.ash.drishtiplatform.rachana.Rachana> asCaller;

    /**
     * @param grammar  the host's grammar now (Core, the host profile, its kinds and functions)
     * @param el       the host's expression compiler now
     * @param elements the offered Elements kinds ({@link GenUiElementsSource#manifest}), or null when this server has none
     * @param contracts the action contracts the installed modules offer ({@link GenUiActions#rachanaContracts}), or null for none given
     */
    public GenUiAppCompiler(Supplier<Grammar> grammar, Supplier<ElCompiler> el, ElementsManifest elements,
            Supplier<com.ash.drishtiplatform.rachana.app.ActionContracts> contracts) {
        this(grammar, el, elements, contracts, () -> String.valueOf(System.identityHashCode(grammar.get())), null);
    }

    private GenUiAppCompiler(Supplier<Grammar> grammar, Supplier<ElCompiler> el, ElementsManifest elements,
            Supplier<com.ash.drishtiplatform.rachana.app.ActionContracts> contracts, Supplier<String> modules,
            java.util.function.Function<Principal, com.ash.drishtiplatform.rachana.Rachana> asCaller) {
        this.asCaller = asCaller;
        this.grammar = grammar;
        this.el = el;
        this.elements = elements;
        this.contracts = contracts;
        this.modules = modules;
    }

    /**
     * Drishti's compiler: the instance now, the installed modules' action contracts, and the Elements kinds of the server's one source.
     *
     * @param elements the server's Elements source (the tools read the same one); null: none
     */
    /** For tests of this package only: the instance now for everyone. */
    static GenUiAppCompiler drishti(Supplier<com.ash.drishtiplatform.rachana.app.ActionContracts> contracts, GenUiElementsSource elements) {
        return new GenUiAppCompiler(() -> DrishtiRachana.current().grammar(), DrishtiRachana::compiler, elements == null ? null : elements.manifest(), contracts,
                () -> System.identityHashCode(DrishtiRachana.current()) + "|" + DrishtiRachana.hostKinds() + "|" + new java.util.TreeMap<>(DrishtiRachana.hostFunctions()),
                null);
    }

    /**
     * Drishti's compiler, and a check or a page view made for a person compiles with the instance as they may use it ({@code visibility}):
     * a function, host kind, library or fragment they may not use is unknown to their compile. The stored forms
     * ({@link #declarations}, keyed by {@link #stamp}) are the author's and the approvers' only and compile with the instance now.
     */
    public static GenUiAppCompiler drishti(Supplier<com.ash.drishtiplatform.rachana.app.ActionContracts> contracts, GenUiElementsSource elements,
            GenUiVisibility visibility) {
        return new GenUiAppCompiler(() -> DrishtiRachana.current().grammar(), DrishtiRachana::compiler, elements == null ? null : elements.manifest(), contracts,
                () -> System.identityHashCode(DrishtiRachana.current()) + "|" + DrishtiRachana.hostKinds() + "|" + new java.util.TreeMap<>(DrishtiRachana.hostFunctions()),
                java.util.Objects.requireNonNull(visibility, "visibility")::rachana);
    }

    /**
     * What a compile's answer depends on besides the files: the host's grammar now (its modules' kinds and functions),
     * the modules' action contracts and the Elements manifest. Two calls answer the same stamp only while none of these changed; a reader that
     * keeps a compiled answer keys it on this.
     */
    public String stamp() {
        StringBuilder b = new StringBuilder(modules.get());
        b.append('|').append(contracts == null ? "" : contractsText(contracts.get()));
        b.append('|').append(elements == null ? "" : elements.elementsVersion() + elements.names());
        return GenUiAppFolder.sha256(b.toString());
    }

    /**
     * The contracts' content, by name: the host builds a new {@code ActionContracts} at each call and the class has no text of
     * its own, so the stamp is made from the records (their text is their content), never from the object's identity.
     */
    static String contractsText(com.ash.drishtiplatform.rachana.app.ActionContracts c) {
        if (c == null) {
            return "";
        }
        StringBuilder b = new StringBuilder();
        for (String name : new java.util.TreeSet<>(c.names())) {
            b.append(c.get(name)).append('\n');
        }
        return b.toString();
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
            com.ash.drishtiplatform.rachana.Rachana mine = asCaller == null ? null : asCaller.apply(java.util.Objects.requireNonNull(who, "who"));
            Grammar g = mine == null ? grammar() : grammar(mine.grammar());
            ElCompiler compiler = mine == null ? el.get() : mine.compiler();

            List<SutraProblem> ps = AppCheck.check(f.appText(), f.appFile(), g, f.pages(), compiler,
                    (gr, text, file) -> new SutraParser(gr).parse(asScreen(text), file, "genui"),
                    (gr, sutra) -> new SutraExpressions(compiler).check(sutra));
            for (SutraProblem p : ps) {
                if (SutraProblem.ERROR.equals(p.severity())) {
                    String at = p.location() == null ? null : p.location().file();
                    boolean theirs = at == null ? !anyFragments(f) : at.equals(f.appFile()) || f.back().containsKey(at) && placedInPage(f, at, p);
                    if (!theirs) {
                        // a fragment's own text (a file not in the folder, or words the folder does not hold): one line, none of its words
                        GenUiAppFolder.Problem one = new GenUiAppFolder.Problem("RGK-122", "a fragment this application uses cannot be used here", f.appFile(), "");
                        if (!out.contains(one)) {
                            out.add(one);
                        }
                        continue;
                    }
                    String file = f.back().getOrDefault(at == null ? "" : at, at == null ? f.appFile() : at);
                    out.add(new GenUiAppFolder.Problem(p.code(), GenUiCheck.plain(p.message()), file, p.path() == null ? "" : p.path()));
                }
            }
        } catch (RuntimeException e) {
            out.add(new GenUiAppFolder.Problem("RCH-2001", "the application could not be compiled: " + GenUiCheck.plain(e.getMessage()), f.appFile(), ""));
        } catch (StackOverflowError e) {                     // an expression nested past what the parser walks: refused in words, never a 500
            out.add(new GenUiAppFolder.Problem("RCH-2001", "the application could not be compiled: an expression or a structure is nested too deeply", f.appFile(), ""));
        }
        return out;
    }

    /**
     * The stored forms of the code panels of one page of a folder, by panel id, as the compile writes them; empty for a page with none, null
     * when the page does not compile as a page of its application (then no panel of it is served).
     */
    public Map<String, Map<String, Object>> declarations(Map<String, String> files, String pageFile) {
        Sutra sutra = stored(files, pageFile);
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

    /** One page compiled as the stored forms are (the instance now), or null: the author's and the approvers' reads and the stored declarations only. */
    private Sutra stored(Map<String, String> files, String pageFile) {
        return compilePage(null, files, pageFile);
    }

    /** One page of a folder compiled for {@code who} as a page of its application, or null when it does not compile for them. */
    public Sutra page(Principal who, Map<String, String> files, String pageFile) {
        return compilePage(asCaller == null ? null : asCaller.apply(java.util.Objects.requireNonNull(who, "who")), files, pageFile);
    }

    private Sutra compilePage(com.ash.drishtiplatform.rachana.Rachana mine, Map<String, String> files, String pageFile) {
        Folder f = folder(files);
        String text = files.get(pageFile);
        if (f == null || text == null) {
            return null;
        }
        try {
            Grammar g = mine == null ? grammar() : grammar(mine.grammar());
            AppDocument doc = AppDocument.read(f.appText(), f.appFile(), g.level(), mine == null ? el.get() : mine.compiler()).doc();
            if (doc == null) {
                return null;
            }
            return new SutraParser(g.withApps(name -> doc)).parse(asScreen(text), f.named().getOrDefault(pageFile, pageFile), "genui");
        } catch (RuntimeException | StackOverflowError e) { // a SutraException included: the page does not compile
            return null;
        }
    }

    /**
     * Whether a problem of page {@code at} is placed in that page's own YAML ({@link GenUiCheck.Inside#placedIn}): always when the page uses no
     * fragment; otherwise a fragment's body expanded into it keeps the fragment's places and is said as the fragment's.
     */
    /** Whether a page of the folder uses a fragment (or does not read): then a problem with no file is not the folder's (fail closed). */
    private static boolean anyFragments(Folder f) {
        for (String text : f.pages().values()) {
            try {
                if (GenUiCheck.Inside.usesFragments(GenUiYaml.compose(text))) {
                    return true;
                }
            } catch (RuntimeException e) {
                return true;
            }
        }
        return false;
    }

    private static boolean placedInPage(Folder f, String at, SutraProblem p) {
        String text = f.pages().get(at);
        if (text == null) {
            return true;
        }
        org.yaml.snakeyaml.nodes.Node root;
        try {
            root = GenUiYaml.compose(text);
        } catch (RuntimeException e) {
            return true;                                     // the page itself does not read: its problems are its own
        }
        return !GenUiCheck.Inside.usesFragments(root) || GenUiCheck.Inside.placedIn(text, root, p);
    }

    private Grammar grammar() {
        return grammar(grammar.get());
    }

    private Grammar grammar(Grammar base) {
        Grammar g = base.withCode(true);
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

    /** A page's {@code version} (1 when absent), as the folder check reads it: a whole number only; any other value names no version (0). */
    private static String version(String text) {
        LoaderOptions o = new LoaderOptions();
        o.setMaxAliasesForCollections(0);
        o.setAllowDuplicateKeys(false);
        o.setNestingDepthLimit(40);
        o.setCodePointLimit(1_000_000);
        try {
            Object root = new Yaml(o).load(text);
            Object v = root instanceof Map<?, ?> m ? m.get("version") : null;
            if (v == null) {
                return "1";
            }
            return v instanceof Integer || v instanceof Long || v instanceof java.math.BigInteger ? String.valueOf(v) : "0";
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
