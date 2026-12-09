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

import java.util.function.UnaryOperator;

/**
 * The one place that decides which Python the server starts. The precedence, first that is not blank:
 * <ol>
 * <li>{@code DRISHTI_PYTHON} (the environment variable): beats everything;</li>
 * <li>the caller's own setting, where it still has one (the pivot functions' client; none for feeds, compute and workers: their
 * {@code drishti.feeds.python} and {@code compute.python} are retired and stop the start);</li>
 * <li>{@code drishti.python}: the interpreter {@code tools/drishti.py setup} ran with, written into the settings file
 * (an absolute path, see the explicit-paths rule);</li>
 * <li>empty: the caller's own last resort (feeds: {@code python3}, {@code python} on Windows; Drishti makes and uses no venv).</li>
 * </ol>
 */
public final class PythonSetting {

    /** The shared setting. */
    public static final String PROPERTY = "drishti.python";
    /** The variable that overrides every setting. */
    public static final String ENV = "DRISHTI_PYTHON";
    /** The oldest Python that runs Drishti's workers and jobs ({@code major.minor}): the one constant every message and check names. */
    public static final String FLOOR = "3.10";

    private PythonSetting() {
    }

    /**
     * The interpreter to start, or {@code ""} when none is configured.
     *
     * @param own the work's own setting (may be null or blank)
     * @param property reads a setting by key (the Spring environment's {@code getProperty}); null reads nothing
     * @param env reads an environment variable by name ({@code System::getenv} in the server)
     */
    public static String resolve(String own, UnaryOperator<String> property, UnaryOperator<String> env) {
        for (String v : new String[] {env == null ? null : env.apply(ENV), own, property == null ? null : property.apply(PROPERTY)}) {
            if (v != null && !v.isBlank()) {
                return v.strip();
            }
        }
        return "";
    }

    /**
     * The interpreter of the node's workers, jobs and checks: {@link #resolve} with no setting of the caller's own, and when nothing is
     * configured the PATH's Python by its name on this operating system ({@link #orDefault}: {@code python3}, {@code python} on Windows).
     */
    public static String interpreter(UnaryOperator<String> property, UnaryOperator<String> env) {
        return orDefault(resolve(null, property, env));
    }

    /**
     * {@code configured} when it is not blank, else the PATH's Python by its name on this operating system: {@code python} on Windows
     * (where the installer and the Store put no {@code python3}), {@code python3} elsewhere. Every place that starts Python asks here.
     */
    public static String orDefault(String configured) {
        if (configured != null && !configured.isBlank()) {
            return configured.strip();
        }
        return System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).startsWith("windows") ? "python" : "python3";
    }

    /**
     * Why Drishti will not run workers or jobs with this interpreter, in words, or {@code null} when it may: a path under a {@code Scripts}
     * folder (a launcher stub of a virtual environment's installer, not a Python) or under {@code WindowsApps} (the Microsoft Store's alias,
     * which opens the Store instead of running Python). A bare name ({@code python3}) is the PATH's and is not judged here. The supervisor
     * judges the rest (found, a Python, at least {@link #FLOOR}).
     */
    public static String refusal(String interpreter) {
        if (interpreter == null || interpreter.isBlank()) {
            return null;
        }
        String path = interpreter.strip();
        if (path.indexOf('/') < 0 && path.indexOf('\\') < 0) {
            return null;
        }
        String[] parts = path.split("[/\\\\]");
        for (int i = 0; i < parts.length - 1; i++) {
            if (parts[i].equalsIgnoreCase("WindowsApps")) {
                return "the interpreter " + path + " is the Microsoft Store's alias (under WindowsApps), which opens the Store instead of running "
                        + "Python; set drishti.python (or DRISHTI_PYTHON) to a real Python " + FLOOR + " or later";
            }
            if (parts[i].equalsIgnoreCase("Scripts")) {
                return "the interpreter " + path + " is under a Scripts folder (an installer's launcher, not a Python); set drishti.python "
                        + "(or DRISHTI_PYTHON) to the Python itself, Python " + FLOOR + " or later";
            }
        }
        return null;
    }
}
