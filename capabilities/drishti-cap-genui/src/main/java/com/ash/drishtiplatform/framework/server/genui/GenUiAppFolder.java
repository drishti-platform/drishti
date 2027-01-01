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

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * An application as an artifact (GenUI design section 7; Rachana level 1.10, 2.18.1): a folder of text files, never a row. The files are
 * {@code <name>.app.yaml} (header {@code app:}), its pages {@code pages/<sutra>.sutra.yaml} and its scenarios {@code tests/<name>.scenario.yaml}.
 * A page may also be sent under Rachana's name {@code <sutra>.v<N>.sutra.yaml}, N being the version the application gives it; the folder keeps it
 * under the plain name. {@code brief.yaml}, {@code plan.yaml} and {@code README.md} are carried: text within the limits, never compiled or served.
 * {@code app.lock} is written by the server, never taken from a sender. This class reads a sent folder into what the host must know (the
 * application's name, pages, the tables they read, the actions it uses, the layers and the non-Core kinds), says what cannot stand, writes the
 * lock, names a version by the hash of its content and compares two versions as data for the review screen.
 *
 * <p>It does the host's part only: the files resolve to one another (the host's application resolver), no data entry carries rows, an address
 * or a record (rows never come from a model, RGK-110), the site's limits hold (RGK-202). The language itself (every expression, route and
 * effect) is the Rachana compiler's {@code checkApp}.
 */
public final class GenUiAppFolder {

    /** The lock's file name; the server writes it. */
    public static final String LOCK = "app.lock";
    /** The lock format. */
    public static final int LOCK_FORMAT = 1;
    /** An application's name (Rachana 2.18.1). */
    public static final Pattern NAME = Pattern.compile("[a-z][a-z0-9-]{1,63}");
    private static final Pattern PATH = Pattern.compile("(?:([a-z][a-z0-9-]{1,63})\\.app\\.yaml|pages/([A-Za-z0-9][A-Za-z0-9_-]{0,63})(?:\\.v([1-9][0-9]{0,9}))?\\.sutra\\.yaml"
            + "|tests/([A-Za-z0-9][A-Za-z0-9_-]{0,63})\\.scenario\\.yaml)");
    /** Files that travel with an application and are not part of it: not compiled, never a page. */
    private static final Set<String> CARRIED = Set.of("brief.yaml", "plan.yaml", "README.md");
    private static final Pattern PAGE_REF = Pattern.compile("([A-Za-z0-9][A-Za-z0-9_-]{0,63})@([1-9][0-9]{0,9})");
    private static final Pattern LEVEL = Pattern.compile("(?m)^rachana:\\s*[\"']?([0-9]+)(?:\\.([0-9]+))?[\"']?\\s*(?:#.*)?$");
    /** Keys of a screen that an application document does not take (2.18.1, RCH-2140), and data (an application holds none). */
    private static final Set<String> SCREEN_KEYS = Set.of("panels", "controls", "data", "strip", "layout", "overlays", "page", "args", "let", "functions",
            "keys", "phone", "refresh", "on", "sutra");
    private static final Set<String> PANEL_LISTS = Set.of("panels", "overlays", "steps", "tabs");
    /**
     * The JSON writer of the lock and of a promoted folder's {@code review.json}: keys sorted, indented, and every line ended by {@code \n} on
     * every platform (Jackson's default indenter ends lines with the system's separator, which would change a version's hash on Windows).
     */
    public static final com.fasterxml.jackson.databind.ObjectWriter LF_JSON = new ObjectMapper().enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
            .writer(new com.fasterxml.jackson.core.util.DefaultPrettyPrinter().withObjectIndenter(new com.fasterxml.jackson.core.util.DefaultIndenter("  ", "\n")));
    private static final com.fasterxml.jackson.databind.ObjectWriter LOCK_JSON = LF_JSON;

    /** The site's limits (design O13, as settings). */
    public record Limits(int pages, int panels, int files, int fileBytes, int codePanels) {
        public static Limits defaults() {
            return new Limits(12, 60, 64, GenUiCheck.MAX_BYTES, 3);
        }
    }

    /** One thing that cannot stand: the code, the words, the file it is in and the path inside it. */
    public record Problem(String code, String message, String file, String path) {
        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("code", code);
            m.put("severity", "error");
            m.put("message", message);
            m.put("file", file);
            m.put("path", path);
            return m;
        }
    }

    /** One page: its id in the application, its Sutra as {@code name@version}, its file and the one permission it needs (or null). */
    public record Page(String id, String sutra, String file, String requires) {
        Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", id);
            m.put("sutra", sutra);
            m.put("file", file);
            if (requires != null) {
                m.put("requires", requires);
            }
            return m;
        }
    }

    /**
     * What an application asks of the host, names only: kept with each version, compared between versions (the capability diff) and used to
     * decide who may open it.
     */
    public record Capability(String name, String level, String title, List<String> requires, List<Page> pages, List<String> tables, List<String> actions,
            List<String> layers, List<String> kinds, List<CodePanel> code) {

        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", name);
            m.put("level", level);
            m.put("title", title);
            m.put("requires", requires);
            m.put("pages", pages.stream().map(Page::toMap).toList());
            m.put("tables", tables);
            m.put("actions", actions);
            m.put("layers", layers);
            m.put("kinds", kinds);
            m.put("code", code.stream().map(CodePanel::toMap).toList());
            return m;
        }

        public String toJson() {
            try {
                return new ObjectMapper().writeValueAsString(toMap());
            } catch (JsonProcessingException e) {
                throw new IllegalStateException(e);
            }
        }

        @SuppressWarnings("unchecked")
        public static Capability fromJson(String json) {
            try {
                Map<String, Object> m = new ObjectMapper().readValue(json, Map.class);
                List<Page> pages = new ArrayList<>();
                for (Object o : (List<Object>) m.getOrDefault("pages", List.of())) {
                    Map<String, Object> p = (Map<String, Object>) o;
                    pages.add(new Page(str(p.get("id")), str(p.get("sutra")), str(p.get("file")), p.get("requires") == null ? null : str(p.get("requires"))));
                }
                List<CodePanel> code = new ArrayList<>();
                for (Object o : (List<Object>) m.getOrDefault("code", List.of())) {
                    Map<String, Object> c = (Map<String, Object>) o;
                    code.add(new CodePanel(str(c.get("file")), str(c.get("panel")), str(c.get("bundle")), str(c.get("why"))));
                }
                return new Capability(str(m.get("name")), str(m.get("level")), str(m.get("title")), strs(m.get("requires")), pages, strs(m.get("tables")),
                        strs(m.get("actions")), strs(m.get("layers")), strs(m.get("kinds")), code);
            } catch (JsonProcessingException e) {
                throw new IllegalStateException("a stored capability is not readable: " + e.getMessage(), e);
            }
        }
    }

    /**
     * A code panel (layer {@code code}): where it is, the bundle it names (pinned by the lock as written: a bundle is named by its hash) and its
     * written {@code why:}, which the reviewer reads.
     */
    public record CodePanel(String file, String panel, String bundle, String why) {
        Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("file", file);
            m.put("panel", panel);
            m.put("bundle", bundle);
            m.put("why", why);
            return m;
        }
    }

    /** A folder that stands: its files (sorted by path, without the lock), the read YAML of each, and what it asks. */
    public record Folder(Map<String, String> files, Map<String, Object> roots, Capability capability) {}

    private GenUiAppFolder() {
    }

    // ---- reading -------------------------------------------------------------------------------------------------------------

    /**
     * Reads a sent folder. Every problem found is added to {@code out}; the answer is null when the folder cannot stand.
     *
     * @param sent      path → text, as sent ({@code app.lock} is dropped: the server writes it)
     * @param hostKinds the host kinds the server knows (a module's or the kernel's), which with {@code el.*} and {@code code} are the non-Core kinds
     */
    public static Folder read(Map<String, String> sent, Limits limits, Set<String> hostKinds, List<Problem> out) {
        int before = out.size();
        Map<String, String> files = new TreeMap<>();
        if (sent == null || sent.isEmpty()) {
            out.add(new Problem("RCH-2140", "an application is a folder: <name>.app.yaml and its pages as pages/<sutra>.sutra.yaml", "", ""));
            return null;
        }
        String appFile = null;
        Map<String, String> versioned = new TreeMap<>();                // plain page file -> the version its sent name carried
        for (Map.Entry<String, String> e : sent.entrySet()) {
            String path = e.getKey() == null ? "" : e.getKey();
            if (path.equals(LOCK)) {
                continue;
            }
            String text = e.getValue();
            Matcher pm = PATH.matcher(path);
            boolean carried = CARRIED.contains(path);
            if (!carried && !pm.matches()) {
                out.add(new Problem("RGK-202", "'" + path + "' is not a file of an application: <name>.app.yaml, pages/<sutra>.sutra.yaml, "
                        + "tests/<name>.scenario.yaml, brief.yaml, plan.yaml or README.md", path, ""));
                continue;
            }
            if (text == null) {
                out.add(new Problem("RGK-202", "'" + path + "' has no text", path, ""));
                continue;
            }
            if (text.getBytes(StandardCharsets.UTF_8).length > limits.fileBytes()) {
                out.add(new Problem("RGK-202", "'" + path + "' is larger than " + limits.fileBytes() + " bytes", path, ""));
                continue;
            }
            if (!plainText(text)) {
                out.add(new Problem("RGK-202", "'" + path + "' is not plain text (an application is text only)", path, ""));
                continue;
            }
            if (!carried && pm.group(1) != null) {
                if (appFile != null) {
                    out.add(new Problem("RCH-2140", "one application document in a folder: " + appFile + " and " + path, path, ""));
                    continue;
                }
                appFile = path;
            }
            String kept = path;
            if (!carried && pm.group(2) != null) {
                kept = "pages/" + pm.group(2) + ".sutra.yaml";
                if (pm.group(3) != null) {
                    versioned.put(kept, pm.group(3));
                }
            }
            if (files.put(kept, text) != null) {
                out.add(new Problem("RGK-202", "one page under two names: " + kept + " is also sent with a version in its name", path, ""));
            }
        }
        if (files.size() > limits.files()) {
            out.add(new Problem("RGK-202", files.size() + " files; at most " + limits.files(), "", ""));
        }
        if (appFile == null) {
            out.add(new Problem("RCH-2140", "the folder has no application document <name>.app.yaml", "", ""));
        }
        if (out.size() > before) {
            return null;
        }
        Map<String, Object> roots = new TreeMap<>();
        for (Map.Entry<String, String> e : files.entrySet()) {
            if (CARRIED.contains(e.getKey())) {
                continue;
            }
            try {
                Object root = GenUiYaml.load(e.getValue());
                if (!(root instanceof Map<?, ?>)) {
                    out.add(new Problem("RCH-2001", "'" + e.getKey() + "' is not a YAML mapping", e.getKey(), ""));
                } else {
                    roots.put(e.getKey(), root);
                }
            } catch (RuntimeException ex) {
                out.add(new Problem("RCH-2001", "'" + e.getKey() + "' is not readable YAML (aliases and repeated keys are refused)", e.getKey(), ""));
            }
        }
        if (out.size() > before) {
            return null;
        }
        Capability cap = application(appFile, files, versioned, roots, limits, hostKinds, out);
        return out.size() > before || cap == null ? null : new Folder(files, roots, cap);
    }

    private static Capability application(String appFile, Map<String, String> files, Map<String, String> versioned, Map<String, Object> roots,
            Limits limits, Set<String> hostKinds, List<Problem> out) {
        Map<?, ?> doc = (Map<?, ?>) roots.get(appFile);
        String fileName = appFile.substring(0, appFile.length() - ".app.yaml".length());
        if (!(doc.get("app") instanceof String name) || !NAME.matcher(name).matches()) {
            out.add(new Problem("RCH-2020", "app: must be the application's name ([a-z][a-z0-9-], 2 to 64 characters)", appFile, "/app"));
            return null;
        }
        if (!name.equals(fileName)) {
            out.add(new Problem("RCH-2140", "the file of the application '" + name + "' is " + name + ".app.yaml", appFile, "/app"));
        }
        String level = level(files.get(appFile));
        if (level == null || !atLeast(level, 1, 10)) {
            out.add(new Problem("RCH-2008", "an application document declares rachana: 1.10 or later", appFile, "/rachana"));
        }
        for (Object k : doc.keySet()) {
            if (SCREEN_KEYS.contains(String.valueOf(k))) {
                out.add(new Problem("RCH-2140", "an application holds no " + k + ": (that belongs in a page)", appFile, "/" + k));
            }
        }
        Object req = doc.get("requires");
        if (req != null && !(req instanceof String) && !(req instanceof List<?> rl && rl.stream().allMatch(x -> x instanceof String))) {
            // a requires that is not text would read as none and open the application for all
            out.add(new Problem("RCH-2140", "requires: is a list of permission names (text): the application opens to no one until it is", appFile, "/requires"));
        }
        List<String> requires = strs(req);
        List<String> actions = strs(doc.get("actions"));
        String title = doc.get("title") instanceof String t ? t : name;
        if (!(doc.get("pages") instanceof Map<?, ?> pagesMap) || pagesMap.isEmpty()) {
            out.add(new Problem("RCH-2140", "an application has pages: (1 to " + limits.pages() + " on this server)", appFile, "/pages"));
            return null;
        }
        if (pagesMap.size() > limits.pages()) {
            out.add(new Problem("RGK-202", pagesMap.size() + " pages; at most " + limits.pages() + " on this server (drishti.genui.apps.max-pages)", appFile, "/pages"));
        }
        List<Page> pages = new ArrayList<>();
        Set<String> named = new TreeSet<>();
        TreeSet<String> tables = new TreeSet<>();
        TreeSet<String> kinds = new TreeSet<>();
        TreeSet<String> layers = new TreeSet<>(GenUiLayers.used(doc));
        List<CodePanel> code = new ArrayList<>();
        for (Map.Entry<?, ?> pe : pagesMap.entrySet()) {
            String id = String.valueOf(pe.getKey());
            String at = "/pages/" + id;
            if (!(pe.getValue() instanceof Map<?, ?> page) || !(page.get("sutra") instanceof String ref)) {
                out.add(new Problem("RCH-2141", "page '" + id + "' needs sutra: <name>@<version>", appFile, at));
                continue;
            }
            Matcher rm = PAGE_REF.matcher(ref);
            if (!rm.matches()) {
                out.add(new Problem("RCH-2141", "page '" + id + "': sutra must be <name>@<version>, not '" + ref + "'", appFile, at + "/sutra"));
                continue;
            }
            String file = "pages/" + rm.group(1) + ".sutra.yaml";
            if (!(roots.get(file) instanceof Map<?, ?> sutra)) {
                out.add(new Problem("RCH-2141", "page '" + id + "' names " + ref + ", which is not in the folder (" + file + ")", appFile, at + "/sutra"));
                continue;
            }
            named.add(file);
            String inName = versioned.get(file);
            if (inName != null && !inName.equals(rm.group(2))) {
                out.add(new Problem("RGK-202", "pages/" + rm.group(1) + ".v" + inName + ".sutra.yaml: its name says version " + inName
                        + ", the application gives page '" + id + "' version " + rm.group(2), file, ""));
            }
            Object v = sutra.get("version") == null ? 1 : sutra.get("version");
            boolean whole = v instanceof Integer || v instanceof Long || v instanceof java.math.BigInteger;   // a quoted or decimal version names none
            if (!rm.group(1).equals(sutra.get("sutra")) || !whole || !rm.group(2).equals(String.valueOf(v))) {
                out.add(new Problem("RCH-2141", file + " is " + sutra.get("sutra") + "@" + v + ", not " + ref, file, "/sutra"));
            }
            if (!name.equals(sutra.get("app"))) {
                out.add(new Problem("RCH-2141", file + " is a page of the application '" + name + "': it declares app: " + name, file, "/app"));
            }
            page(file, sutra, limits, tables, kinds, code, out);
            layers.addAll(GenUiLayers.used(sutra));
            Object pr = page.get("requires");
            if (pr != null && !(pr instanceof String)) {
                // a page's requires is one permission name; a list or a mapping would read as none and open the page for all
                out.add(new Problem("RCH-2141", "page '" + id + "': requires: is one permission name (text), not " + (pr instanceof List<?> ? "a list" : "'" + pr + "'"),
                        appFile, at + "/requires"));
            }
            pages.add(new Page(id, ref, file, pr instanceof String r ? r : null));
        }
        for (String f : files.keySet()) {
            if (f.startsWith("pages/") && !named.contains(f)) {
                out.add(new Problem("RCH-2141", f + " is not a page of the application: name it in pages: or leave it out", f, ""));
            } else if (f.startsWith("tests/")) {
                noRows(roots.get(f), f, "", out);
            }
        }
        List<String> nonCore = kinds.stream().filter(k -> k.startsWith("el.") || k.equals(GenUiLayers.CODE) || hostKinds.contains(k)).toList();
        List<String> layerList = new ArrayList<>(GenUiLayers.ALL);
        layerList.retainAll(layers);
        return new Capability(name, level == null ? "" : level, title, requires, pages, List.copyOf(tables), actions, layerList, nonCore, List.copyOf(code));
    }

    /** A page: no rows, address or record in its data; within the panel limit; its tables and kinds. */
    private static void page(String file, Map<?, ?> sutra, Limits limits, Set<String> tables, Set<String> kinds, List<CodePanel> code, List<Problem> out) {
        if (sutra.get("data") instanceof Map<?, ?> data) {
            for (Map.Entry<?, ?> e : data.entrySet()) {
                String at = "/data/" + e.getKey();
                if (!(e.getValue() instanceof Map<?, ?> entry)) {
                    out.add(new Problem("RGK-110", "data entry '" + e.getKey() + "' reads an address; a page reads the tables it was offered only ({ table: <name> })", file, at));
                } else if (entry.containsKey("url")) {
                    out.add(new Problem("RGK-110", "data entry '" + e.getKey() + "' reads an address; a page reads the tables it was offered only ({ table: <name> })", file, at));
                } else if (entry.containsKey("rows") || entry.containsKey("record")) {
                    out.add(new Problem("RGK-110", "data entry '" + e.getKey() + "' writes rows; an application never holds a row: name an offered table ({ table: <name> })", file, at));
                } else if (entry.get("table") instanceof String t) {
                    tables.add(t);
                }
            }
        }
        sources(sutra, tables);
        int[] count = {0};
        for (Map.Entry<?, ?> e : sutra.entrySet()) {
            if (PANEL_LISTS.contains(String.valueOf(e.getKey()))) {
                panels(file, e.getValue(), kinds, code, count);
            }
        }
        if (count[0] > limits.panels()) {
            out.add(new Problem("RGK-202", count[0] + " panels; at most " + limits.panels() + " a page on this server (drishti.genui.apps.max-panels)", file, "/panels"));
        }
    }

    private static void panels(String file, Object list, Set<String> kinds, List<CodePanel> code, int[] count) {
        if (!(list instanceof List<?> l)) {
            return;
        }
        for (Object o : l) {
            if (o instanceof Map<?, ?> p) {
                count[0]++;
                if (p.get("kind") instanceof String k) {
                    kinds.add(k);
                    if (k.equals(GenUiLayers.CODE)) {
                        code.add(new CodePanel(file, str(p.get("id")), str(p.get("bundle")), str(p.get("why"))));
                    }
                }
                for (Map.Entry<?, ?> e : p.entrySet()) {
                    if (PANEL_LISTS.contains(String.valueOf(e.getKey()))) {
                        panels(file, e.getValue(), kinds, code, count);
                    }
                }
            }
        }
    }

    /** {@code source: { table: x }} anywhere in the page. */
    private static void sources(Object node, Set<String> tables) {
        if (node instanceof Map<?, ?> m) {
            for (Map.Entry<?, ?> e : m.entrySet()) {
                if ("source".equals(e.getKey()) && e.getValue() instanceof Map<?, ?> s && s.get("table") instanceof String t) {
                    tables.add(t);
                } else {
                    sources(e.getValue(), tables);
                }
            }
        } else if (node instanceof List<?> l) {
            l.forEach(x -> sources(x, tables));
        }
    }

    /** A scenario holds assertions and steps, never rows: its test data is made by the server from the contracts' sample rows. */
    private static void noRows(Object node, String file, String path, List<Problem> out) {
        if (node instanceof Map<?, ?> m) {
            for (Map.Entry<?, ?> e : m.entrySet()) {
                String k = String.valueOf(e.getKey());
                if ((k.equals("rows") || k.equals("record")) && (e.getValue() instanceof Map<?, ?> || e.getValue() instanceof List<?>)) {   // a scalar under expect is an assertion
                    out.add(new Problem("RGK-110", "a scenario holds no " + k + ": its data is made by the server from the contracts' sample rows", file, path + "/" + k));
                } else {
                    noRows(e.getValue(), file, path + "/" + k, out);
                }
            }
        } else if (node instanceof List<?> l) {
            for (int i = 0; i < l.size(); i++) {
                noRows(l.get(i), file, path + "/" + i, out);
            }
        }
    }

    // ---- lock, hash, diff ----------------------------------------------------------------------------------------------------

    /**
     * The lock as text: what the application was checked against, so it runs the same later or says it needs review. Deterministic (sorted keys,
     * no time, no person), so the same folder checked against the same server gives the same lock and the same version hash.
     *
     * @param actions    action id → its pin ({@code module}, {@code contract} hash)
     * @param kinds      non-Core kind → the hash of its manifest, or null when this server has none (an Elements kind before its manifest)
     * @param provenance what made it (model, prompt card hash, tool pack version, the question), as sent, words only
     */
    public static String lock(Folder f, Map<String, Map<String, String>> actions, Map<String, String> kinds, Map<String, String> provenance) {
        Map<String, Object> m = new TreeMap<>();
        m.put("lock", LOCK_FORMAT);
        m.put("app", f.capability().name());
        Map<String, String> levels = new TreeMap<>();
        Map<String, String> hashes = new TreeMap<>();
        f.files().forEach((path, text) -> {
            String lv = CARRIED.contains(path) ? null : level(text);
            if (lv != null) {
                levels.put(path, lv);
            }
            hashes.put(path, sha256(text));
        });
        m.put("levels", levels);
        m.put("files", hashes);
        m.put("layers", f.capability().layers());
        m.put("actions", new TreeMap<>(actions));
        m.put("kinds", new TreeMap<>(kinds));
        Map<String, String> bundles = new TreeMap<>();
        f.capability().code().forEach(c -> bundles.put(c.file() + "#" + c.panel(), c.bundle()));
        m.put("bundles", bundles);
        m.put("provenance", new TreeMap<>(provenance));
        try {
            return LOCK_JSON.writeValueAsString(m) + "\n";
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A version's name: the SHA-256 of its files and lock (each path, its length and its text, in path order). */
    public static String hash(Map<String, String> files, String lock) {
        Map<String, String> all = new TreeMap<>(files);
        all.put(LOCK, lock);
        MessageDigest d = com.ash.drishtiplatform.tools.codec.Hashes.sha256();
        for (Map.Entry<String, String> e : all.entrySet()) {
            byte[] text = e.getValue().getBytes(StandardCharsets.UTF_8);
            d.update((e.getKey() + "\n" + text.length + "\n").getBytes(StandardCharsets.UTF_8));
            d.update(text);
        }
        return HexFormat.of().formatHex(d.digest());
    }

    /**
     * Two versions compared for the review screen, as data: the capability diff (pages, tables read, actions, layers, kinds, permissions: each
     * {@code added} and {@code removed}) and the files (added, removed, changed, each changed one with its line diff). {@code before} may be null
     * (a first version: everything is added).
     */
    public static Map<String, Object> diff(Map<String, String> beforeFiles, Capability before, Map<String, String> afterFiles, Capability after) {
        Map<String, String> bf = beforeFiles == null ? Map.of() : beforeFiles;
        Map<String, Object> cap = new LinkedHashMap<>();
        cap.put("pages", delta(before == null ? List.of() : before.pages().stream().map(p -> p.id() + " = " + p.sutra()).toList(),
                after.pages().stream().map(p -> p.id() + " = " + p.sutra()).toList()));
        cap.put("tables", delta(before == null ? List.of() : before.tables(), after.tables()));
        cap.put("actions", delta(before == null ? List.of() : before.actions(), after.actions()));
        cap.put("layers", delta(before == null ? List.of() : before.layers(), after.layers()));
        cap.put("kinds", delta(before == null ? List.of() : before.kinds(), after.kinds()));
        cap.put("code", delta(before == null ? List.of() : before.code().stream().map(GenUiAppFolder::codeLine).toList(),
                after.code().stream().map(GenUiAppFolder::codeLine).toList()));
        cap.put("requires", delta(before == null ? List.of() : before.requires(), after.requires()));
        List<String> added = new ArrayList<>();
        List<String> removed = new ArrayList<>();
        List<Map<String, Object>> changed = new ArrayList<>();
        for (String p : new TreeSet<>(afterFiles.keySet())) {
            if (!bf.containsKey(p)) {
                added.add(p);
            } else if (!bf.get(p).equals(afterFiles.get(p))) {
                Map<String, Object> c = new LinkedHashMap<>();
                c.put("file", p);
                c.put("diff", com.ash.drishtiplatform.framework.server.governance.LineDiff.approvalDiff(bf.get(p), afterFiles.get(p)));
                changed.add(c);
            }
        }
        for (String p : new TreeSet<>(bf.keySet())) {
            if (!afterFiles.containsKey(p)) {
                removed.add(p);
            }
        }
        Map<String, Object> files = new LinkedHashMap<>();
        files.put("added", added);
        files.put("removed", removed);
        files.put("changed", changed);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("capability", cap);
        out.put("files", files);
        out.put("widens", widens(cap));
        return out;
    }

    /** Whether the newer version asks for more than the older: a table, an action, a layer, a kind it did not read or use before. */
    @SuppressWarnings("unchecked")
    private static boolean widens(Map<String, Object> cap) {
        for (String k : List.of("tables", "actions", "layers", "kinds", "code")) {
            if (!((List<String>) ((Map<String, Object>) cap.get(k)).get("added")).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private static Map<String, Object> delta(List<String> before, List<String> after) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("added", after.stream().filter(x -> !before.contains(x)).sorted().toList());
        m.put("removed", before.stream().filter(x -> !after.contains(x)).sorted().toList());
        return m;
    }

    /** A code panel as one line of the capability diff: a changed bundle or why is a removed and an added line. */
    private static String codeLine(CodePanel c) {
        return c.file() + "#" + c.panel() + " bundle=" + c.bundle() + " why=" + c.why();
    }

    // ---- small helpers -------------------------------------------------------------------------------------------------------

    /** The level a text declares as written ({@code 1.10} is ten), or null. */
    static String level(String text) {
        Matcher m = LEVEL.matcher(text);
        return m.find() ? m.group(1) + (m.group(2) == null ? "" : "." + m.group(2)) : null;
    }

    static boolean atLeast(String level, int major, int minor) {
        String[] p = level.split("\\.");
        int a = Integer.parseInt(p[0]);
        int b = p.length > 1 ? Integer.parseInt(p[1]) : 0;
        return a > major || (a == major && b >= minor);
    }

    /** Text only: no NUL and no control character but tab, line feed and carriage return. */
    static boolean plainText(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c < 0x20 && c != '\t' && c != '\n' && c != '\r') || c == 0x7f) {
                return false;
            }
        }
        return true;
    }

    public static String sha256(String s) {
        return com.ash.drishtiplatform.tools.codec.Hashes.sha256Hex(s);
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    static List<String> strs(Object o) {
        if (o instanceof List<?> l) {
            return l.stream().map(String::valueOf).toList();
        }
        if (o instanceof String s && !s.isBlank()) {
            return List.of(s);
        }
        return List.of();
    }
}
