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
import com.ash.drishtiplatform.rachana.Rachana;
import com.ash.drishtiplatform.rachana.SutraException;
import com.ash.drishtiplatform.rachana.SutraExpressions;
import com.ash.drishtiplatform.rachana.SutraProblem;
import com.ash.drishtiplatform.rachana.el.ElCompiler;
import com.ash.drishtiplatform.rachana.el.EvalContext;
import com.ash.drishtiplatform.rachana.model.Sutra;
import com.ash.drishtiplatform.rachana.parse.SutraParser;
import com.ash.drishtiplatform.rachana.table.DataPlan;
import com.ash.drishtiplatform.rachana.table.TableSchema;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.yaml.snakeyaml.error.YAMLException;
import org.yaml.snakeyaml.nodes.Node;

/**
 * {@code check_sutra}: a posted Sutra compiled AS THE CALLER (design 3.3, 3.4). The compiler runs over exactly the tables and fragments the
 * caller may use ({@link GenUiData}, {@link GenUiVisibility}); one they may not see is "not offered" or "not in the catalogue", with only
 * the caller's own names in {@code expected}, so a check cannot map what exists. A module the caller is not entitled to is not installed for
 * their check ({@link GenUiVisibility#rachana}): its functions and panel kinds are unknown words, the same answer as for a module that is not
 * there. A fragment the caller may not see stops the check at the rules, so the compiler never tells its shape. The kit's rules ({@link GenUiRules}) come first, then the
 * Rachana parser and expression check, then the plan of each table the Sutra reads against the caller's columns (a filter on a masked column
 * is refused). Nothing here reads a row. Attempts are counted per caller and Sutra name (a caller's count is never another's) and stop at
 * {@code max}; an ok check clears the count. The check token is the Sutra's hash and carries no trust: publish compiles again.
 */
public final class GenUiCheck {

    public static final int MAX_BYTES = 65536;
    private static final int MAX_PROBLEMS = 25;
    private static final int TRACKED_USERS = 5000;
    private static final int NAMES_PER_USER = 100;

    private final GenUiData data;
    private final GenUiCatalogue catalogue;
    private final GenUiVisibility visibility;
    private final int maxAttempts;
    /** Per node, per caller: a bounded map of Sutra name to count (the oldest name goes first); one caller's names never evict another's counts until 5000 callers are tracked. */
    private final Lru<String, Lru<String, Integer>> attempts = new Lru<>(TRACKED_USERS);

    /** An access-ordered map that drops its eldest entry past a bound; composed over a LinkedHashMap (not a subclass of it, so it is not Serializable). Callers synchronise on the owner. */
    private static final class Lru<K, V> {
        private final int bound;
        private final java.util.LinkedHashMap<K, V> map = new java.util.LinkedHashMap<>(16, 0.75f, true);

        Lru(int bound) {
            this.bound = bound;
        }

        V get(K key) {
            return map.get(key);
        }

        V computeIfAbsent(K key, java.util.function.Function<K, V> make) {
            V v = map.computeIfAbsent(key, make);
            trim();
            return v;
        }

        int merge(K key, int one) {
            Object old = map.get(key);
            @SuppressWarnings("unchecked") V next = (V) Integer.valueOf((old == null ? 0 : (Integer) old) + one);
            map.put(key, next);
            trim();
            return (Integer) next;
        }

        void remove(K key) {
            map.remove(key);
        }

        private void trim() {
            while (map.size() > bound) {
                map.remove(map.keySet().iterator().next());
            }
        }
    }

    private int count(String user, String name) {
        synchronized (attempts) {
            Lru<String, Integer> mine = attempts.computeIfAbsent(user, u -> new Lru<>(NAMES_PER_USER));
            return mine.merge(name, 1);
        }
    }

    private void clear(String user, String name) {
        synchronized (attempts) {
            Lru<String, Integer> mine = attempts.get(user);
            if (mine != null) {
                mine.remove(name);
            }
        }
    }

    public GenUiCheck(GenUiData data, GenUiCatalogue catalogue, GenUiVisibility visibility, int maxAttempts) {
        this.data = data;
        this.catalogue = catalogue;
        this.visibility = visibility;
        this.maxAttempts = Math.max(1, maxAttempts);
    }

    /** The check of {@code text} for {@code who}: {@code {ok, problems, summary, plan, attempt, engine, sutra_hash, check_token?, stop?}}. */
    public Map<String, Object> check(Principal who, String text) {
        return run(who, text, true);
    }

    /**
     * The same compile as the caller for a publish: counts no attempt and clears none (a publish is not an agent's retry), and its answer
     * is never trusted from an earlier check, only from this one.
     */
    public Map<String, Object> verify(Principal who, String text) {
        return run(who, text, false);
    }

    private Map<String, Object> run(Principal who, String text, boolean counted) {
        if (text == null || text.isBlank()) {
            throw GenUiException.bad("sutra is required: the text of the Sutra");
        }
        Node root = null;
        String name = "";
        boolean tooBig = text.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES;
        if (!tooBig) {
            try {
                root = GenUiYaml.compose(text);
            } catch (YAMLException e) {
                root = null;
            }
        }
        GenUiProblems problems = new GenUiProblems(root);
        GenUiRules.Plan plan = new GenUiRules.Plan();
        if (tooBig) {
            problems.error("RGK-101", "the Sutra is larger than " + MAX_BYTES + " bytes: make it smaller", "", null);
        } else {
            name = nameOf(root);
            compile(who, text, root, problems, plan, counted);
        }
        int n = counted ? count(who.user(), name) : 0;
        boolean ok = !problems.hasErrors();
        boolean stop = !ok && n > maxAttempts;
        List<Map<String, Object>> items = problems.sorted();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("ok", ok);
        List<Map<String, Object>> shown = new ArrayList<>(items.subList(0, Math.min(MAX_PROBLEMS, items.size())));
        if (stop) {
            Map<String, Object> s = new LinkedHashMap<>();
            s.put("code", "RGK-140");
            s.put("severity", "error");
            s.put("message", n + " attempts for '" + name + "'; stop: simplify the board (fewer fragments) or ask the user");
            s.put("range", Map.of("start", Map.of("line", 1, "column", 1)));
            s.put("path", "");
            shown.add(0, s);
        }
        result.put("problems", shown);
        if (items.size() > MAX_PROBLEMS) {
            result.put("more", items.size() - MAX_PROBLEMS);
        }
        Map<String, Object> planJson = new LinkedHashMap<>();
        planJson.put("fragments", plan.fragments());
        planJson.put("libraries", List.copyOf(plan.libraries()));
        planJson.put("tables", List.copyOf(plan.tables()));
        result.put("plan", planJson);
        Map<String, Object> attempt = new LinkedHashMap<>();
        attempt.put("n", n);
        attempt.put("max", maxAttempts);
        result.put("attempt", attempt);
        result.put("engine", "server");
        String hash = sha256(text);
        result.put("sutra_hash", hash);
        if (stop) {
            result.put("stop", true);
        }
        if (ok) {
            result.put("check_token", hash);
            if (counted) {
                clear(who.user(), name);
            }
        }
        result.put("summary", summary(ok, shown, plan, stop));
        return result;
    }

    private void compile(Principal who, String text, Node root, GenUiProblems problems, GenUiRules.Plan planOut, boolean offerFixes) {
        List<GenUiData.Table> mine = data.tables(who);
        Map<String, GenUiData.Table> offered = new TreeMap<>();
        mine.forEach(t -> offered.put(t.name(), t));
        var visible = visibility.ofCall(who);
        GenUiRules.Plan plan = new GenUiRules(root, offered, ref -> catalogue.has(ref, visible), ref -> catalogue.aggregates(ref, visible), problems).run();
        planOut.tables().addAll(plan.tables());
        planOut.fragments().addAll(plan.fragments());
        planOut.libraries().addAll(plan.libraries());
        if (root != null && !(root instanceof org.yaml.snakeyaml.nodes.MappingNode)) {
            return;                                        // RGK-102 said it
        }
        if (problems.has("RGK-121")) {
            return;                                        // a fragment the caller may not see is never read by the compiler: the answer is the one for a fragment that does not exist
        }
        // the instance as the caller may use it: what they may not use is not installed for this check (unknown words, no expansion)
        Rachana rachana = visibility.rachana(who);
        ElCompiler el = rachana.compiler();
        SutraExpressions exprs = new SutraExpressions(el);
        Sutra sutra;
        String screen = asScreen(text, root);
        try {
            sutra = rachana.parser().parse(screen, SutraParser.STUDIO, "genui");
        } catch (SutraException e) {
            Inside inside = new Inside(root, text, plan.fragments());
            List<Map<String, Object>> placed = new ArrayList<>();
            e.problems().forEach(p -> placed.add(place(problems, p, inside)));
            if (offerFixes) {
                fixes(rachana, text, screen, e.problems(), placed);
            }
            return;
        } catch (RuntimeException e) {
            problems.error("RCH-2001", "the text could not be read as a Sutra: " + plain(e.getMessage()), "", null);
            return;
        }
        Inside inside = new Inside(root, text, plan.fragments());
        List<SutraProblem> raw = exprs.check(sutra);
        List<Map<String, Object>> placed = new ArrayList<>();
        raw.forEach(p -> placed.add(place(problems, p, inside)));
        if (offerFixes) {
            fixes(rachana, text, screen, raw, placed);
        }
        if (inside.said()) {
            return;                                        // a fragment that cannot be used here: no plan of what it expands to
        }
        Map<String, TableSchema> schemas = new LinkedHashMap<>();
        for (GenUiData.Table t : mine) {
            List<TableSchema.Column> cols = new ArrayList<>();
            for (GenUiData.Col c : t.columns()) {
                cols.add(new TableSchema.Column(c.name(), schemaType(c.type()), true, c.masked()));
            }
            schemas.put(t.name(), new TableSchema(t.name(), cols, List.of(), java.util.Set.of(), Map.of("name", t.name())));
        }
        try {
            Map<String, Object> planDoc = DataPlan.plan(sutra, schemas, el, EvalContext.of(null, DrishtiRachana.formats()),
                    SutraParser.declaredLevel(text));
            for (Object o : (List<?>) planDoc.getOrDefault("problems", List.of())) {
                if (!(o instanceof Map<?, ?> p)) {
                    continue;
                }
                String code = String.valueOf(p.get("code"));
                if (code.equals("RCH-2070")) {
                    continue;                              // the rules said it: RGK-111, with the caller's names
                }
                String message = String.valueOf(p.get("message"));   // planned only when every expression compiled for the caller
                List<String> expected = p.get("expected") instanceof List<?> l ? l.stream().map(String::valueOf).toList() : null;
                problems.error(code.equals("RCH-2071") ? "RGK-112" : code, plain(message), "", expected);
            }
        } catch (RuntimeException e) {
            problems.error("RCH-2001", "the tables could not be planned: " + plain(e.getMessage()), "", null);
        }
    }

    /**
     * Drishti's parser reads the Sutras of entity pages and so requires {@code match:}; a board names no entity. The key is appended at the
     * end of the text (so no posted line moves) when the Sutra has none; nothing is registered, the Sutra is only read.
     */
    static String asScreen(String text, Node root) {
        if (root instanceof org.yaml.snakeyaml.nodes.MappingNode m && GenUiRules.get(m, "match") == null) {
            return text + (text.endsWith("\n") ? "" : "\n") + "match: { kind: genui-board }\n";
        }
        return text;
    }

    private static final java.util.regex.Pattern KNOWN_TAIL = java.util.regex.Pattern.compile(";?\\s*known:[^\\n]*");
    private static final java.util.regex.Pattern OFF_WORDS = java.util.regex.Pattern.compile("the function '([^']+)' is off: its module '[^']*' is not running on this server");

    /** A parser answer as a GenUI caller reads it: no list of every function name ("known: ...") and no module name (a function of a stopped module is just unknown). */
    static String plain(String message) {
        if (message == null) {
            return "";
        }
        String m = OFF_WORDS.matcher(message).replaceAll("unknown function '$1'");
        return KNOWN_TAIL.matcher(m).replaceAll("").stripTrailing();
    }

    /**
     * The problems the compiler found inside a fragment's own text (not the caller's): said as one line per fragment, "fragment '<ref>' cannot
     * be used here", at the caller's {@code use:}, with none of the fragment's inner words. The caller did not write that text, and it may name
     * what they may not see (a function of a module they are not entitled to, a fragment of a pack they may not see): whatever the cause, the
     * answer is the same.
     */
    static final class Inside {
        private final Node root;
        private final String text;
        private final List<String> uses;
        private final java.util.Set<String> said = new java.util.LinkedHashSet<>();

        Inside(Node root, String text, java.util.Collection<String> uses) {
            this.root = root;
            this.text = text;
            this.uses = List.copyOf(uses);
        }

        /** Whether {@code p} lies in a fragment's text: a file that is not the Sutra's own. */
        static boolean inFragmentFile(SutraProblem p) {
            String file = p.location() == null ? null : p.location().file();
            return file != null && !file.isEmpty() && !file.equals(SutraParser.STUDIO);
        }

        /**
         * Whether {@code p} is placed in the caller's own YAML: when the Sutra uses no fragment, always; otherwise its place must be where a
         * node of {@link #root} starts or within one of its scalars, with the line, column and offset of that place in {@link #text}. A fragment's body expanded into the Sutra
         * is checked under the Sutra's file name but keeps the fragment's own places, so it is not the caller's (and is said as the
         * fragment's, whatever its words). With a fragment in use, a problem with no place, or one placed on a {@code use:} (its mapping, its key
         * or its value), is the fragment's: fail closed, since a fragment's own problem may be placed there.
         */
        boolean theirs(SutraProblem p) {
            return uses.isEmpty() || placedIn(text, root, p);
        }

        /**
         * Whether {@code p}'s place is at a node of {@code root} in {@code text} (see {@link #atNode}): its line, column and offset all agree,
         * and it is not on a {@code use:}. Asked only when the Sutra uses a fragment: a problem with no place is then not the caller's.
         */
        static boolean placedIn(String text, Node root, SutraProblem p) {
            var r = p.range();
            if (r == null) {
                return false;
            }
            int offset = r.offset();
            if (offset < 0 || offset > text.length()) {
                return false;
            }
            int line = 1, start = 0;
            for (int i = 0; i < offset; i++) {
                if (text.charAt(i) == '\n') {
                    line++;
                    start = i + 1;
                }
            }
            if (line != r.line() || text.codePointCount(start, offset) + 1 != r.column()) {
                return false;
            }
            int cp = text.codePointCount(0, offset);
            return !onUse(root, cp) && atNode(root, cp);
        }

        /** Whether the code point index {@code cp} is where a mapping with a {@code use:} starts, or within that key or its value. */
        private static boolean onUse(Node n, int cp) {
            if (n instanceof org.yaml.snakeyaml.nodes.MappingNode m) {
                for (org.yaml.snakeyaml.nodes.NodeTuple t : m.getValue()) {
                    if (t.getKeyNode() instanceof org.yaml.snakeyaml.nodes.ScalarNode k && "use".equals(k.getValue())
                            && (m.getStartMark() != null && m.getStartMark().getIndex() == cp || within(k, cp) || within(t.getValueNode(), cp))) {
                        return true;
                    }
                    if (onUse(t.getValueNode(), cp)) {
                        return true;
                    }
                }
            } else if (n instanceof org.yaml.snakeyaml.nodes.SequenceNode q) {
                for (Node c : q.getValue()) {
                    if (onUse(c, cp)) {
                        return true;
                    }
                }
            }
            return false;
        }

        private static boolean within(Node n, int cp) {
            return n != null && n.getStartMark() != null && n.getEndMark() != null && n.getStartMark().getIndex() <= cp && cp <= n.getEndMark().getIndex();
        }

        /** Whether the code point index {@code cp} is where a node of {@code n} starts, or lies within a scalar (a key or a value). */
        private static boolean atNode(Node n, int cp) {
            if (n == null || n.getStartMark() == null) {
                return false;
            }
            if (n.getStartMark().getIndex() == cp) {
                return true;
            }
            if (n instanceof org.yaml.snakeyaml.nodes.ScalarNode sc) {
                return sc.getEndMark() != null && sc.getStartMark().getIndex() <= cp && cp <= sc.getEndMark().getIndex();
            }
            if (n instanceof org.yaml.snakeyaml.nodes.MappingNode m) {
                for (org.yaml.snakeyaml.nodes.NodeTuple t : m.getValue()) {
                    if (atNode(t.getKeyNode(), cp) || atNode(t.getValueNode(), cp)) {
                        return true;
                    }
                }
            } else if (n instanceof org.yaml.snakeyaml.nodes.SequenceNode q) {
                for (Node c : q.getValue()) {
                    if (atNode(c, cp)) {
                        return true;
                    }
                }
            }
            return false;
        }

        /** Whether the Sutra under {@code n} has a {@code use:} (a fragment). */
        static boolean usesFragments(Node n) {
            if (n instanceof org.yaml.snakeyaml.nodes.MappingNode m) {
                if (GenUiRules.get(m, "use") instanceof org.yaml.snakeyaml.nodes.ScalarNode) {
                    return true;
                }
                for (org.yaml.snakeyaml.nodes.NodeTuple t : m.getValue()) {
                    if (usesFragments(t.getValueNode())) {
                        return true;
                    }
                }
            } else if (n instanceof org.yaml.snakeyaml.nodes.SequenceNode q) {
                for (Node c : q.getValue()) {
                    if (usesFragments(c)) {
                        return true;
                    }
                }
            }
            return false;
        }

        boolean said() {
            return !said.isEmpty();
        }

        void say(GenUiProblems out, SutraProblem p) {
            String ref = refOf(p == null || p.location() == null ? "" : p.location().file());
            if (!said.add(ref == null ? "" : ref)) {
                return;
            }
            int[] at = ref == null ? new int[] {1, 1} : useAt(root, ref);
            out.placed("RGK-122", "error", ref == null ? "a fragment this Sutra uses cannot be used here" : "fragment '" + ref + "' cannot be used here",
                    at[0], at[1], 0, 0);
        }

        /** The caller's use whose fragment file is {@code file} ({@code <name>.v<major>.}...), else the only one the Sutra uses, else null. */
        private String refOf(String file) {
            String base = file.substring(Math.max(file.lastIndexOf('/'), file.lastIndexOf('\\')) + 1);
            for (String ref : uses) {
                int at = ref.lastIndexOf('@');
                String name = ref.substring(ref.lastIndexOf('/') + 1, at < 0 ? ref.length() : at);
                String major = at < 0 ? "" : ref.substring(at + 1);
                if (base.startsWith(name + ".v" + major + ".") || base.startsWith(name + "@" + major + ".")) {
                    return ref;
                }
            }
            return uses.size() == 1 ? uses.get(0) : null;
        }

        /** The line and column of the first {@code use: ref} of the Sutra, else 1:1. */
        private static int[] useAt(Node n, String ref) {
            int[] found = find(n, ref);
            return found == null ? new int[] {1, 1} : found;
        }

        private static int[] find(Node n, String ref) {
            if (n instanceof org.yaml.snakeyaml.nodes.MappingNode m) {
                if (GenUiRules.get(m, "use") instanceof org.yaml.snakeyaml.nodes.ScalarNode u && ref.equals(u.getValue())) {
                    return new int[] {u.getStartMark().getLine() + 1, u.getStartMark().getColumn() + 1};
                }
                for (org.yaml.snakeyaml.nodes.NodeTuple t : m.getValue()) {
                    int[] found = find(t.getValueNode(), ref);
                    if (found != null) {
                        return found;
                    }
                }
            } else if (n instanceof org.yaml.snakeyaml.nodes.SequenceNode q) {
                for (Node c : q.getValue()) {
                    int[] found = find(c, ref);
                    if (found != null) {
                        return found;
                    }
                }
            }
            return null;
        }
    }

    /** The problem as the caller reads it, or null when it is said as a fragment's ({@link Inside}): a fix is attached to the first only. */
    private static Map<String, Object> place(GenUiProblems out, SutraProblem p, Inside inside) {
        if (Inside.inFragmentFile(p) || !inside.theirs(p)) {
            inside.say(out, p);
            return null;
        }
        return place(out, p);
    }

    private static Map<String, Object> place(GenUiProblems out, SutraProblem p) {
        var r = p.range();
        int line = r != null ? r.line() : p.location() != null ? p.location().line() : 1;
        int col = r != null ? r.column() : p.location() != null ? p.location().column() : 1;
        return out.placed(p.code(), p.severity(), plain(p.message()), line, col, r != null ? r.endLine() : 0, r != null ? r.endColumn() : 0);
    }

    /** The most problems, and the largest text, a check seeks certain fixes for (each fix is proved by compiling the text again). */
    static final int FIX_PROBLEMS = 20, FIX_BYTES = 16 * 1024;

    /**
     * Rachana's certain fixes (SPEC 6.1 {@code fix}) of the compiler's own problems, on a check only (never on a publish's verify), for at most
     * {@link #FIX_PROBLEMS} problems of a text of at most {@link #FIX_BYTES}. Sought with the instance the check compiled with, and writing no
     * function a module provides (a fix names only what every caller has: a name the caller may not see neither appears in a fix nor changes
     * which fix is given). Each fix is attached by its problem's place to that problem as the caller reads it; a problem said as a fragment's,
     * a plan's or the kit's rules' gets none, and an edit that ends past the caller's text (the {@code match:} a check appends) is dropped.
     */
    private static void fixes(Rachana rachana, String text, String screen, List<SutraProblem> raw, List<Map<String, Object>> placed) {
        if (raw.isEmpty() || raw.size() > FIX_PROBLEMS || text.getBytes(StandardCharsets.UTF_8).length > FIX_BYTES
                || placed.stream().allMatch(java.util.Objects::isNull)) {
            return;
        }
        java.util.Set<String> hostFunctions = DrishtiRachana.hostFunctions().keySet();
        for (com.ash.drishtiplatform.rachana.ProblemFixes.Fix f : rachana.fixes(screen, SutraParser.STUDIO, "genui", raw, name -> !hostFunctions.contains(name))) {
            Map<String, Object> to = f.problem() >= 0 && f.problem() < placed.size() ? placed.get(f.problem()) : null;
            if (to == null || to.containsKey("fix") || f.offset() < 0 || f.offset() > f.endOffset() || f.endOffset() > text.length()) {
                continue;
            }
            Map<String, Object> range = new LinkedHashMap<>();
            range.put("start", at(text, f.offset()));
            range.put("end", at(text, f.endOffset()));
            Map<String, Object> edit = new LinkedHashMap<>();
            edit.put("range", range);
            edit.put("text", f.text());
            to.put("fix", List.of(edit));
        }
    }

    /** The 1-based line and column (in code points) and the 0-based UTF-16 offset of {@code offset} in {@code text} (SPEC 4.13). */
    private static Map<String, Object> at(String text, int offset) {
        int line = 1, start = 0;
        for (int i = 0; i < offset; i++) {
            if (text.charAt(i) == '\n') {
                line++;
                start = i + 1;
            }
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("line", line);
        m.put("column", text.codePointCount(start, offset) + 1);
        m.put("offset", offset);
        return m;
    }

    private static String schemaType(String t) {
        return t.equals("text") ? "string" : t;
    }

    static String nameOf(Node root) {
        if (root instanceof org.yaml.snakeyaml.nodes.MappingNode m && GenUiRules.get(m, "sutra") instanceof org.yaml.snakeyaml.nodes.ScalarNode s) {
            return s.getValue();
        }
        return "";
    }

    private static String summary(boolean ok, List<Map<String, Object>> problems, GenUiRules.Plan plan, boolean stop) {
        if (ok) {
            return "OK: " + plan.fragments().size() + " fragment" + (plan.fragments().size() == 1 ? "" : "s") + " over "
                    + (plan.tables().isEmpty() ? "no tables" : "tables " + String.join(", ", plan.tables())) + ". Publish it with publish_ui and this check_token.";
        }
        List<Map<String, Object>> errors = problems.stream().filter(p -> "error".equals(p.get("severity"))).toList();
        StringBuilder first = new StringBuilder();
        for (Map<String, Object> p : errors.subList(0, Math.min(3, errors.size()))) {
            @SuppressWarnings("unchecked")
            Map<String, Object> start = (Map<String, Object>) ((Map<String, Object>) p.get("range")).get("start");
            first.append(first.length() == 0 ? "" : "; ").append("line ").append(start.get("line")).append(": ").append(p.get("message"));
            if (p.get("expected") instanceof List<?> e && !e.isEmpty()) {
                first.append(" (expected one of ").append(String.join(", ", e.stream().limit(6).map(String::valueOf).toList())).append(')');
            }
        }
        return errors.size() + " error" + (errors.size() == 1 ? "" : "s") + ". " + first + "." + (stop ? " Stop and simplify." : " Change only the lines named and check again.");
    }

    private static String sha256(String s) {
        return com.ash.drishtiplatform.tools.codec.Hashes.sha256Hex(s);
    }
}
