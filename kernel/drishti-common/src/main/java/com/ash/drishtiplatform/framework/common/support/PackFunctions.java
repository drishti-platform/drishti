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
package com.ash.drishtiplatform.framework.common.support;

import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The Python functions a pack declares: the keys {@code version-range}, {@code requires} and {@code functions} of the pack's {@code python:}
 * key (the same key {@link PackPython} reads for Calc snippets; one key, no second). The guide of the keys is the Python runtime guide of
 * the platform engines ({@code python/README.md}). Immutable.
 *
 * <p>Each function is checked on its own: one with a problem is listed with that problem (and so is off, in words) and the others stay on.
 * A function whose name or version cannot make a reference is only in {@link #problems()}.
 *
 * @param versionRange the Python versions the pack's functions need, such as {@code >=3.10}; "" for any
 * @param requires the distributions the functions need
 * @param functions the declared functions, in the order written
 * @param problems every problem found, each naming the pack, the function and the key
 */
public record PackFunctions(String versionRange, List<Requirement> requires, List<Function> functions, List<String> problems) {

    /** A distribution a function needs: checked at registration by its installed version, never imported, never installed. */
    public record Requirement(String name, String range, boolean optional) {
    }

    /**
     * A declared input table: its columns (type words) and the most rows a call may bring. {@code mapped}: the function may be handed the table
     * as a file of the host's, read in place (the key {@code mapped: true}); only a mapped input may declare {@code rows: unbounded}.
     */
    public record Input(Map<String, String> columns, long maxRows, boolean mapped) {

        public Input(Map<String, String> columns, long maxRows) {
            this(columns, maxRows, false);
        }
    }

    /** A declared parameter: a type word, a default, and a range for a number. */
    public record Param(String type, Object dflt, Double min, Double max) {
    }

    /**
     * One function; {@code problem} is null when it is as it should be.
     *
     * @param output the result table's columns, in order, as type words
     * @param pool the compute pool the function runs in ({@code compute.yaml}); {@code functions} when not named
     * @param people true when a person may call it (the permission is {@code functions:<pack>}); else only the pack's own code
     */
    public record Function(String name, int version, String entry, String title, Map<String, Input> inputs, Map<String, Param> params,
            Map<String, String> output, String kind, boolean pure, boolean mergeable, String pool, Duration timeout, long memoryBytes,
            List<String> needs, boolean people, String problem) {

        /** {@code <pack>/<name>@<version>}. */
        public String ref(String pack) {
            return pack + "/" + name + "@" + version;
        }
    }

    /** The plain type words of this release (the SDK's one table; {@code decimal128(p,s)} and {@code list_float64[w]} take numbers: {@link #typeWord}). */
    public static final Set<String> TYPES = Set.of("float64", "int64", "bool", "utf8", "date32", "timestamp_us_utc", "dict_utf8");
    /** The words of a parameter: scalars only. */
    public static final Set<String> PARAM_TYPES = Set.of("float64", "int64", "bool", "utf8");
    private static final Pattern DECIMAL = Pattern.compile("decimal128\\(\\s*([1-9]|[1-3][0-9])\\s*,\\s*([0-9]|[1-3][0-9])\\s*\\)");
    private static final Pattern LIST = Pattern.compile("list_float64\\[([1-9][0-9]{0,4}|100000)\\]");
    private static final String WORDS = "float64, int64, bool, utf8, date32, timestamp_us_utc, dict_utf8, decimal128(p,s), list_float64[w]";

    /** True when {@code word} is a column type word: a plain one, {@code decimal128(p,s)} (p 1 to 38, s 0 to p) or {@code list_float64[w]} (w 1 to 100000). */
    public static boolean typeWord(String word) {
        if (TYPES.contains(word) || LIST.matcher(word).matches()) {
            return true;
        }
        java.util.regex.Matcher m = DECIMAL.matcher(word);
        return m.matches() && Integer.parseInt(m.group(1)) <= 38 && Integer.parseInt(m.group(2)) <= Integer.parseInt(m.group(1));
    }
    /** The kinds of function this release offers. */
    public static final Set<String> KINDS = Set.of("table");

    public static final PackFunctions NONE = new PackFunctions("", List.of(), List.of(), List.of());

    private static final Set<String> KEYS = Set.of("name", "version", "entry", "title", "inputs", "params", "output", "kind", "pure", "mergeable", "pool",
            "timeout", "memory", "needs", "people");
    private static final Pattern NAME = Pattern.compile("[a-z0-9][a-z0-9-]*(/[a-z0-9][a-z0-9-]*)*");
    private static final Pattern IDENT = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
    private static final Pattern ENTRY = Pattern.compile("([A-Za-z_][A-Za-z0-9_]*(\\.[A-Za-z_][A-Za-z0-9_]*)+):([A-Za-z_][A-Za-z0-9_]*)");
    private static final Pattern POOL = Pattern.compile("[a-z][a-z0-9_-]{0,40}");
    private static final Pattern RANGE = Pattern.compile("\\s*(==|!=|>=|<=|>|<)\\s*[0-9]+(\\.[0-9]+)*\\S*\\s*");
    private static final ObjectMapper JSON = new ObjectMapper().enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
            .enable(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY);

    public PackFunctions {
        versionRange = versionRange == null ? "" : versionRange;
        requires = List.copyOf(requires == null ? List.of() : requires);
        functions = List.copyOf(functions == null ? List.of() : functions);
        problems = List.copyOf(problems == null ? List.of() : problems);
    }

    /**
     * Reads a pack's {@code python:} key ({@code manifest} is the pack's {@code pack.yaml}, {@code dir} the pack's folder); {@link #NONE} when it
     * declares no function and no requirement.
     */
    public static PackFunctions of(String packName, Path dir, Map<String, Object> manifest) {
        Object raw = manifest.get("python");
        if (!(raw instanceof Map<?, ?> m) || m.get("functions") == null && m.get("requires") == null && m.get("version-range") == null) {
            return NONE;
        }
        Reader r = new Reader(packName, dir, m);
        return r.read();
    }

    /** The functions that are as they should be. */
    public List<Function> usable() {
        return functions.stream().filter(f -> f.problem() == null).toList();
    }

    /**
     * The canonical JSON the Python worker reads ({@code --functions}): keys sorted, every usable function with its reference. {@code dir} is the
     * absolute folder the entries are imported from.
     */
    public String toJson(String pack, Path dir) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("pack", pack);
        m.put("dir", dir.toAbsolutePath().normalize().toString());
        m.put("versionRange", versionRange);
        List<Object> req = new ArrayList<>();
        for (Requirement q : requires) {
            req.add(Map.of("name", q.name(), "range", q.range(), "optional", q.optional()));
        }
        m.put("requires", req);
        List<Object> fns = new ArrayList<>();
        for (Function f : usable()) {
            Map<String, Object> o = new LinkedHashMap<>();
            o.put("ref", f.ref(pack));
            o.put("name", f.name());
            o.put("version", f.version());
            o.put("entry", f.entry());
            o.put("title", f.title());
            o.put("kind", f.kind());
            o.put("pure", f.pure());
            o.put("mergeable", f.mergeable());
            o.put("people", f.people());
            o.put("pool", f.pool());
            o.put("needs", f.needs());
            o.put("timeoutMillis", f.timeout().toMillis());
            o.put("memoryBytes", f.memoryBytes());
            Map<String, Object> ins = new LinkedHashMap<>();
            f.inputs().forEach((n, i) -> ins.put(n, Map.of("columns", i.columns(), "maxRows", i.maxRows(), "mapped", i.mapped())));
            o.put("inputs", ins);
            Map<String, Object> ps = new LinkedHashMap<>();
            f.params().forEach((n, p) -> {
                Map<String, Object> q = new LinkedHashMap<>();
                q.put("type", p.type());
                if (p.dflt() != null) {
                    q.put("default", p.dflt());
                }
                if (p.min() != null) {
                    q.put("min", p.min());
                }
                if (p.max() != null) {
                    q.put("max", p.max());
                }
                ps.put(n, q);
            });
            o.put("params", ps);
            o.put("output", f.output());
            fns.add(o);
        }
        m.put("functions", fns);
        try {
            return JSON.writeValueAsString(m);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("the functions' manifest could not be written", e);
        }
    }

    /**
     * The Python folder of the module a pack belongs to ({@code <module>/python} for a pack at {@code <module>/packs/<pack>} where
     * {@code <module>/module.yaml} exists): a module's packs share their module's Python part (one copy of a source, as the news_and_events
     * module's headlines.py and quotes.py), so a pack's {@code python.dir} may name it as well as a folder of its own. For any other pack (a
     * site's or the kernel's {@code packs} folder, which holds no module.yaml beside it), the pack's own folder.
     */
    static Path moduleDir(Path packDir) {
        Path parent = packDir.getParent();
        if (parent != null && parent.getFileName() != null && "packs".equals(parent.getFileName().toString()) && parent.getParent() != null
                && Files.isRegularFile(parent.getParent().resolve(com.ash.drishtiplatform.framework.common.resolution.ModuleHomes.MANIFEST))) {
            return parent.getParent().resolve("python").normalize();
        }
        return packDir;
    }

    /** The reading, kept apart so the record stays a value. */
    private static final class Reader {
        private final String packName;
        private final Path packDir;
        private final Map<?, ?> python;
        private final List<String> problems = new ArrayList<>();
        private final Path dir;

        Reader(String packName, Path packDir, Map<?, ?> python) {
            this.packName = packName;
            this.packDir = packDir.toAbsolutePath().normalize();
            this.python = python;
            Object d = python.get("dir");
            this.dir = this.packDir.resolve(d == null ? "python" : String.valueOf(d)).normalize();
        }

        PackFunctions read() {
            String range = text(python.get("version-range"), "");
            if (!range.isEmpty()) {
                for (String clause : range.split(",")) {
                    if (!RANGE.matcher(clause).matches()) {
                        problems.add(where("python.version-range") + " has '" + clause.strip() + "', which is not an operator (==, !=, >=, <=, >, <) and a version");
                    }
                }
            }
            List<Requirement> requires = requires();
            Set<String> required = new LinkedHashSet<>();
            requires.forEach(q -> required.add(q.name()));
            List<Function> out = new ArrayList<>();
            Set<String> seen = new LinkedHashSet<>();
            Object fs = python.get("functions");
            if (fs != null && !(fs instanceof List<?>)) {
                problems.add(where("python.functions") + " is a list of functions");
            } else if (fs instanceof List<?> list) {
                int n = 0;
                for (Object o : list) {
                    n++;
                    function(o, n, required, seen, out);
                }
            }
            return new PackFunctions(range, requires, out, problems);
        }

        private List<Requirement> requires() {
            List<Requirement> out = new ArrayList<>();
            Object rs = python.get("requires");
            if (rs == null) {
                return out;
            }
            if (!(rs instanceof List<?> list)) {
                problems.add(where("python.requires") + " is a list of {name, range, optional}");
                return out;
            }
            for (Object o : list) {
                if (!(o instanceof Map<?, ?> m) || !(m.get("name") instanceof String name) || name.isBlank()) {
                    problems.add(where("python.requires") + " has an entry without a name");
                    continue;
                }
                String rng = text(m.get("range"), "");
                boolean ok = true;
                for (String clause : rng.isEmpty() ? new String[0] : rng.split(",")) {
                    ok &= RANGE.matcher(clause).matches();
                }
                if (!ok) {
                    problems.add(where("python.requires." + name + ".range") + " is '" + rng + "': operators (==, !=, >=, <=, >, <) and versions joined by commas");
                    continue;
                }
                out.add(new Requirement(name.strip(), rng.strip(), Boolean.parseBoolean(String.valueOf(m.get("optional")))));
            }
            return out;
        }

        private void function(Object o, int n, Set<String> required, Set<String> seen, List<Function> out) {
            if (!(o instanceof Map<?, ?> m)) {
                problems.add(where("python.functions[" + n + "]") + " is a mapping");
                return;
            }
            String label = m.get("name") == null ? "functions[" + n + "]" : String.valueOf(m.get("name"));
            List<String> own = new ArrayList<>();
            for (Object k : m.keySet()) {
                String key = String.valueOf(k);
                if ("permission".equals(key)) {
                    own.add(where(label, "permission") + " is not a key: use people: true; the permission is functions:" + packName);
                } else if (!KEYS.contains(key)) {
                    own.add(where(label, key) + " is not a key of a function (keys: " + String.join(", ", KEYS.stream().sorted().toList()) + ")");
                }
            }
            String name = text(m.get("name"), "");
            if (!NAME.matcher(name).matches()) {
                problems.add(where(label, "name") + " is '" + name + "': lower case letters, digits and hyphens, with / between parts");
                problems.addAll(own);
                return;
            }
            int version = 0;
            if (m.get("version") instanceof Integer v && v >= 1) {
                version = v;
            } else {
                own.add(where(label, "version") + " is a whole number from 1");
            }
            if (version >= 1 && !seen.add(name + "@" + version)) {
                own.add(where(label, "version") + " repeats " + name + "@" + version + " in this pack");
            }
            String entry = text(m.get("entry"), "");
            java.util.regex.Matcher em = ENTRY.matcher(entry);
            if (!em.matches()) {
                own.add(where(label, "entry") + " is '" + entry + "': package.module:callable, with at least one dot (a top-level module is a Calc snippet's place)");
            } else if (!moduleExists(em.group(1))) {
                own.add(where(label, "entry") + " names module " + em.group(1) + ", which is not under " + packDir.relativize(dir).toString().replace('\\', '/')
                        + "/ (" + em.group(1).replace('.', '/') + ".py or " + em.group(1).replace('.', '/') + "/__init__.py)");
            }
            String kind = text(m.get("kind"), "table");
            if (!KINDS.contains(kind)) {
                own.add(where(label, "kind") + " is '" + kind + "': kind " + kind + " is not offered by this server (table is)");
            }
            Map<String, Input> inputs = inputs(m.get("inputs"), label, own);
            Map<String, Param> params = params(m.get("params"), label, own);
            Map<String, String> output = columns(m.get("output"), where(label, "output"), own, true);
            Duration timeout = Duration.ofSeconds(30);
            long memory = 0;
            try {
                timeout = m.get("timeout") == null ? timeout : Units.duration(String.valueOf(m.get("timeout")), where(label, "timeout"));
                memory = m.get("memory") == null ? 0 : Units.bytes(String.valueOf(m.get("memory")), where(label, "memory"));
            } catch (IllegalArgumentException e) {
                own.add(e.getMessage());
            }
            String pool = text(m.get("pool"), "functions");
            if (!POOL.matcher(pool).matches()) {
                own.add(where(label, "pool") + " is '" + pool + "': a pool name (lower case letters, digits, hyphens and underscores)");
            }
            List<String> needs = new ArrayList<>();
            if (m.get("needs") instanceof List<?> l) {
                for (Object x : l) {
                    if (!required.contains(String.valueOf(x))) {
                        own.add(where(label, "needs") + " names '" + x + "', which python.requires does not list");
                    }
                    needs.add(String.valueOf(x));
                }
            } else if (m.get("needs") != null) {
                own.add(where(label, "needs") + " is a list of names from python.requires");
            }
            boolean people = flag(m, "people", label, own);
            boolean pure = flag(m, "pure", label, own);
            boolean mergeable = flag(m, "mergeable", label, own);
            problems.addAll(own);
            if (version >= 1) {
                out.add(new Function(name, version, entry, text(m.get("title"), name), inputs, params, output, kind, pure, mergeable, pool, timeout, memory,
                        needs, people, own.isEmpty() ? null : own.get(0)));
            }
        }

        private boolean flag(Map<?, ?> m, String key, String label, List<String> own) {
            Object v = m.get(key);
            if (v == null) {
                return false;
            }
            if (v instanceof Boolean b) {
                return b;
            }
            own.add(where(label, key) + " is true or false, not '" + v + "'");
            return false;
        }

        private boolean moduleExists(String module) {
            if (!dir.startsWith(packDir) && !dir.startsWith(moduleDir(packDir))) {
                return false;
            }
            String rel = module.replace('.', '/');
            Path file = dir.resolve(rel + ".py").normalize();
            Path init = dir.resolve(rel).resolve("__init__.py").normalize();
            return file.startsWith(dir) && Files.isRegularFile(file) || init.startsWith(dir) && Files.isRegularFile(init);
        }

        private Map<String, Input> inputs(Object o, String label, List<String> own) {
            Map<String, Input> out = new LinkedHashMap<>();
            if (o == null) {
                return out;
            }
            if (!(o instanceof Map<?, ?> m)) {
                own.add(where(label, "inputs") + " is a mapping of input name to {columns, rows}");
                return out;
            }
            for (Map.Entry<?, ?> e : m.entrySet()) {
                String name = String.valueOf(e.getKey());
                String at = where(label, "inputs." + name);
                if (!IDENT.matcher(name).matches()) {
                    own.add(at + " is not a name (letters, digits and underscores: it is the function's argument)");
                    continue;
                }
                if (!(e.getValue() instanceof Map<?, ?> in)) {
                    own.add(at + " is a mapping {columns, rows}");
                    continue;
                }
                long rows = Long.MAX_VALUE;
                Object r = in.get("rows");
                Object mp = in.get("mapped");
                boolean mapped = Boolean.TRUE.equals(mp);
                if (mp != null && !(mp instanceof Boolean)) {
                    own.add(at + ".mapped is true or false, not '" + mp + "'");
                }
                if (r instanceof Number num && num.longValue() > 0) {
                    rows = num.longValue();
                } else if (r != null && !"unbounded".equals(String.valueOf(r))) {
                    own.add(at + ".rows is a positive number or unbounded, not '" + r + "'");
                } else if (r != null && !mapped) {
                    own.add(at + ".rows: unbounded needs mapped: true (a copied input is capped)");
                }
                out.put(name, new Input(columns(in.get("columns") == null ? Map.of() : Map.of("columns", in.get("columns")), at, own, true), rows, mapped));
            }
            return out;
        }

        private Map<String, String> columns(Object holder, String at, List<String> own, boolean required) {
            Map<String, String> out = new LinkedHashMap<>();
            Object cols = holder instanceof Map<?, ?> m ? m.get("columns") : null;
            if (!(cols instanceof Map<?, ?> c) || c.isEmpty()) {
                if (required || holder != null) {
                    own.add(at + ".columns is a mapping of column name to type (" + WORDS + ")");
                }
                return out;
            }
            for (Map.Entry<?, ?> e : c.entrySet()) {
                String type = String.valueOf(e.getValue());
                if (!typeWord(type)) {
                    own.add(at + ".columns." + e.getKey() + " is type '" + type + "': one of " + WORDS);
                } else {
                    out.put(String.valueOf(e.getKey()), type);
                }
            }
            return out;
        }

        private Map<String, Param> params(Object o, String label, List<String> own) {
            Map<String, Param> out = new LinkedHashMap<>();
            if (o == null) {
                return out;
            }
            if (!(o instanceof Map<?, ?> m)) {
                own.add(where(label, "params") + " is a mapping of name to {type, default, min, max}");
                return out;
            }
            for (Map.Entry<?, ?> e : m.entrySet()) {
                String name = String.valueOf(e.getKey());
                String at = where(label, "params." + name);
                if (!IDENT.matcher(name).matches() || !(e.getValue() instanceof Map<?, ?> p)) {
                    own.add(at + " is a name (letters, digits, underscores) with a mapping {type, default, min, max}");
                    continue;
                }
                String type = text(p.get("type"), "");
                if (!PARAM_TYPES.contains(type)) {
                    own.add(at + ".type is '" + type + "': one of " + String.join(", ", PARAM_TYPES.stream().sorted().toList()) + " (a parameter is a scalar)");
                    continue;
                }
                Double min = number(p.get("min"), at + ".min", own);
                Double max = number(p.get("max"), at + ".max", own);
                Object d = p.get("default");
                if (d != null && !matches(type, d)) {
                    own.add(at + ".default is '" + d + "', not a " + type);
                    continue;
                }
                out.put(name, new Param(type, d, min, max));
            }
            return out;
        }

        private static boolean matches(String type, Object v) {
            return switch (type) {
                case "float64" -> v instanceof Number;
                case "int64" -> v instanceof Integer || v instanceof Long;
                case "bool" -> v instanceof Boolean;
                default -> v instanceof String;
            };
        }

        private static Double number(Object v, String at, List<String> own) {
            if (v == null) {
                return null;
            }
            if (v instanceof Number n) {
                return n.doubleValue();
            }
            own.add(at + " is a number, not '" + v + "'");
            return null;
        }

        private String where(String key) {
            return "pack " + packName + ": " + key;
        }

        private String where(String function, String key) {
            return "pack " + packName + ": function " + function + ": " + key;
        }

        private static String text(Object v, String dflt) {
            return v == null ? dflt : String.valueOf(v).strip();
        }
    }
}
