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
package com.ash.drishtiplatform.framework.module.runtime;

import com.ash.drishtiplatform.framework.common.Branding;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The libraries a module needs the node's own Python to have ({@code python.host-requires}, KERNEL_AND_MODULES.md section 4.6): one short
 * run of the node's one Python ({@code drishti.python}) reports its version and the installed version of each name, and the answer is
 * checked against the module's conditions. A miss is the {@code PY} refusal, in words with the exact {@code pip install} command, which is
 * <b>printed and never run</b>: nothing here creates an environment, reads a registry or installs anything. Pure apart from {@link #probe}.
 */
public final class HostLibraries {

    /** What the server is called before a product name is configured (the words name the product from drishti.branding). */
    private static final String SYSTEM = "The server";

    /** The check word of the refusal. */
    public static final String CHECK = "PY";

    /** The script one probe runs ({@code -c}); its arguments are the distribution names. The working folder is taken off the path first. */
    static final String SCRIPT = "import sys\nsys.path[:] = [p for p in sys.path if p]\nfrom importlib import metadata\n"
            + "print('py\\t%d.%d.%d\\t%s' % (sys.version_info[0], sys.version_info[1], sys.version_info[2], sys.executable))\n"
            + "for n in sys.argv[1:]:\n    try:\n        v = metadata.version(n)\n    except Exception:\n        v = ''\n    print('lib\\t%s\\t%s' % (n, v))\n";

    private HostLibraries() {
    }

    /**
     * What the probe found.
     *
     * @param executable the interpreter's own path ({@code sys.executable}), or the configured name when it did not answer
     * @param version    its version ({@code 3.12.1}), empty when it did not answer
     * @param found      name to installed version, empty text when not installed
     * @param error      why the probe did not answer (the interpreter missing, a timeout), or null
     */
    public record Probe(String executable, String version, Map<String, String> found, String error) {
        public Probe {
            found = found == null ? Map.of() : java.util.Collections.unmodifiableMap(new LinkedHashMap<>(found));
        }
    }

    /**
     * What running the probe script came to: the interpreter's exit code and its output, or {@code error} when it could not run at all (not
     * started, timed out). The kernel starts no process itself (guard mk-g4): the server's supervisor does, and answers with this.
     *
     * @param exit  the exit code, meaningless when {@code error} is set
     * @param out   what the script printed
     * @param error why it could not run, or null
     */
    public record Run(int exit, String out, String error) {
    }

    /** Runs the probe script once with the given names and answers what it printed; supplied by the server (a supervised, bounded job). */
    @FunctionalInterface
    public interface Runner {
        Run run(String script, List<String> names);
    }

    /** The probe script (what {@link Runner#run} is given): the Python's version and the installed version of each name. */
    public static String script() {
        return SCRIPT;
    }

    /** Runs the node's Python once, through {@code runner}, and reads its version and the installed version of each name. Never installs anything. */
    public static Probe probe(String python, Collection<String> names, Runner runner) {
        Run r = runner.run(SCRIPT, new ArrayList<>(names));
        if (r.error() != null) {
            return new Probe(python, "", Map.of(), r.error());
        }
        return parse(python, r.out(), r.exit());
    }

    /** Reads the probe's output; a non-zero exit or no {@code py} line is an error. */
    static Probe parse(String python, String out, int exit) {
        String exe = python;
        String version = "";
        Map<String, String> found = new LinkedHashMap<>();
        for (String line : out.split("\\R")) {
            String[] f = line.split("\t", -1);
            if (f.length == 3 && f[0].equals("py")) {
                version = f[1];
                exe = f[2];
            } else if (f.length == 3 && f[0].equals("lib")) {
                found.put(f[1], f[2]);
            }
        }
        if (exit != 0 || version.isEmpty()) {
            String tail = out.strip();
            return new Probe(python, "", Map.of(), "did not run the check" + (tail.isEmpty() ? "" : ": " + tail.substring(Math.max(0, tail.length() - 200))));
        }
        return new Probe(exe, version, found, null);
    }

    /** The versions to publish: each name to what was found, or the empty text. */
    public static Map<String, String> versions(Probe probe, Collection<String> names) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String n : names) {
            out.put(n, probe.found().getOrDefault(n, ""));
        }
        return out;
    }

    /**
     * The refusal's words, or null when this Python has what the part needs: the version, then every library. The pip command lists the missing
     * and the too-old libraries and is only printed.
     *
     * @param label  the module's label ({@code energy_analytics_py 0.2.0})
     * @param moduleId the id the {@code module add} command names
     */
    public static String refusal(String label, String moduleId, PythonPart part, Probe probe) {
        if (probe.error() != null) {
            return label + ": this node's Python (" + probe.executable() + ") " + probe.error()
                    + "; set drishti.python (or DRISHTI_PYTHON) to a Python " + part.version() + " or later that has "
                    + String.join(", ", part.hostRequires().keySet());
        }
        List<String> problems = new ArrayList<>();
        List<String> install = new ArrayList<>();
        if (compare(probe.version(), part.version()) < 0) {
            problems.add("is Python " + probe.version() + " (needs " + part.version() + " or later)");
        }
        List<String> lacks = new ArrayList<>();
        List<String> has = new ArrayList<>();
        for (Map.Entry<String, String> e : part.hostRequires().entrySet()) {
            String found = probe.found().getOrDefault(e.getKey(), "");
            if (found.isEmpty()) {
                lacks.add(e.getKey() + " " + e.getValue());
                install.add("\"" + e.getKey() + e.getValue() + "\"");
            } else if (!satisfies(found, e.getValue())) {
                has.add(e.getKey() + " " + found + " (needs " + e.getValue() + ")");
                install.add("\"" + e.getKey() + e.getValue() + "\"");
            }
        }
        if (!lacks.isEmpty()) {
            problems.add("lacks " + String.join(", ", lacks));
        }
        if (!has.isEmpty()) {
            problems.add((lacks.isEmpty() ? "has " : "and has ") + String.join(", ", has));
        }
        if (problems.isEmpty()) {
            return null;
        }
        String words = label + ": this node's Python (" + probe.executable() + ") " + String.join(" ", problems) + ".";
        if (!install.isEmpty()) {
            words += " Run: " + probe.executable() + " -m pip install " + String.join(" ", install) + " then drishti.py module add " + moduleId
                    + " (" + Branding.name(SYSTEM) + " prints this command and never runs it).";
        }
        return words;
    }

    /** One verdict per declared library, for the doctor and setup rows: name, condition, found, ok. */
    public static List<Verdict> verdicts(PythonPart part, Map<String, String> found) {
        List<Verdict> out = new ArrayList<>();
        for (Map.Entry<String, String> e : part.hostRequires().entrySet()) {
            String f = found.getOrDefault(e.getKey(), "");
            out.add(new Verdict(e.getKey(), e.getValue(), f, !f.isEmpty() && satisfies(f, e.getValue())));
        }
        return out;
    }

    /** A library's condition, what was found ({@code ""}: not installed) and whether it holds. */
    public record Verdict(String name, String condition, String found, boolean ok) {
    }

    /** True when {@code found} meets every clause of {@code condition} ({@code >=2.0,<3}). */
    public static boolean satisfies(String found, String condition) {
        for (String clause : condition.split(",")) {
            String c = clause.strip();
            String op = c.startsWith(">=") ? ">=" : c.startsWith("<=") ? "<=" : c.startsWith("==") ? "==" : c.startsWith(">") ? ">" : "<";
            int cmp = compare(found, c.substring(op.length()).strip());
            boolean ok = switch (op) {
                case ">=" -> cmp >= 0;
                case "<=" -> cmp <= 0;
                case "==" -> cmp == 0;
                case ">" -> cmp > 0;
                default -> cmp < 0;
            };
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    /**
     * True when one version can meet both conditions on one library (two modules, one library).
     * Reads the release numbers only (a pre-release suffix is ignored), as {@link #compare} does.
     */
    public static boolean compatible(String a, String b) {
        return satisfiable(a + "," + b);
    }

    /** True when some version meets every clause: the largest lower bound is below the smallest upper bound (or equal, when both are inclusive). */
    static boolean satisfiable(String condition) {
        String lo = null;
        boolean loIn = true;
        String hi = null;
        boolean hiIn = true;
        List<String> eq = new ArrayList<>();
        for (String clause : condition.split(",")) {
            String c = clause.strip();
            if (c.startsWith("==")) {
                eq.add(c.substring(2).strip());
            } else if (c.startsWith(">")) {
                boolean in = c.startsWith(">=");
                String v = c.substring(in ? 2 : 1).strip();
                int k = lo == null ? 1 : compare(v, lo);
                if (k > 0 || (k == 0 && !in)) {
                    lo = v;
                    loIn = in;
                }
            } else {
                boolean in = c.startsWith("<=");
                String v = c.substring(in ? 2 : 1).strip();
                int k = hi == null ? -1 : compare(v, hi);
                if (k < 0 || (k == 0 && !in)) {
                    hi = v;
                    hiIn = in;
                }
            }
        }
        for (String e : eq) {
            if (!satisfies(e, bounds(lo, loIn, hi, hiIn)) || eq.stream().anyMatch(o -> compare(o, e) != 0)) {
                return false;
            }
        }
        if (!eq.isEmpty()) {
            return true;
        }
        if (lo == null || hi == null) {
            return true;
        }
        int k = compare(lo, hi);
        return k < 0 || (k == 0 && loIn && hiIn);
    }

    private static String bounds(String lo, boolean loIn, String hi, boolean hiIn) {
        List<String> c = new ArrayList<>();
        if (lo != null) {
            c.add((loIn ? ">=" : ">") + lo);
        }
        if (hi != null) {
            c.add((hiIn ? "<=" : "<") + hi);
        }
        return c.isEmpty() ? ">=0" : String.join(",", c);
    }

    /** Compares two versions by their release numbers ({@code 2.1.4} against {@code 2.2}; missing parts are zero; a suffix such as {@code rc1} is ignored). */
    public static int compare(String a, String b) {
        int[] x = release(a);
        int[] y = release(b);
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? x[i] : 0;
            int q = i < y.length ? y[i] : 0;
            if (p != q) {
                return Integer.compare(p, q);
            }
        }
        return 0;
    }

    private static int[] release(String v) {
        String s = v == null ? "" : v.strip();
        int end = 0;
        while (end < s.length() && (Character.isDigit(s.charAt(end)) || s.charAt(end) == '.')) {
            end++;
        }
        String[] parts = s.substring(0, end).split("\\.");
        List<Integer> out = new ArrayList<>();
        for (String p : parts) {
            if (!p.isEmpty()) {
                try {
                    out.add(Integer.parseInt(p));
                } catch (NumberFormatException e) {
                    out.add(Integer.MAX_VALUE);
                }
            }
        }
        return out.stream().mapToInt(Integer::intValue).toArray();
    }
}
