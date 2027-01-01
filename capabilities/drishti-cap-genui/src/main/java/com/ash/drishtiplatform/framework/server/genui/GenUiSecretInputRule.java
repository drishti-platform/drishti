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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The generated path's rule for {@code secret} inputs ({@code RGK-230}; level 1.13 makes it a language rule): a secret input of
 * an action is fed only from a {@code password} field of the form that submits it, written {@code with: {<input>: event.<field>}} in that form
 * panel's {@code on.submit}. Refused: a secret given a literal, a state or row value, any other field, from anywhere but the submitting form's
 * {@code submit}, or an action with a secret named by {@code form.action} or {@code flow.action} (an editable table or a flow has no password
 * field).
 */
final class GenUiSecretInputRule {

    /** The code of this rule (the generated path's range for service actions). */
    static final String CODE = "RGK-230";
    private static final String WORDS = "a secret input is fed only from a password field of the form that submits it (with: {%s: event.<field>})";
    private static final Pattern EVENT = Pattern.compile("^event\\.([A-Za-z0-9_-]{1,64})$");

    private GenUiSecretInputRule() {}

    /**
     * Every RGK-230 problem of one page.
     *
     * @param file    the page's file, for the problems
     * @param root    the page as YAML reads it (mappings and lists)
     * @param secrets the secret input names of each action that has any
     */
    static List<GenUiAppFolder.Problem> check(String file, Object root, Map<String, List<String>> secrets) {
        List<GenUiAppFolder.Problem> out = new ArrayList<>();
        if (!secrets.isEmpty()) {
            walk(root, "", null, false, file, secrets, out);
        }
        return out;
    }

    private static void walk(Object node, String path, Map<String, String> fields, boolean submit, String file, Map<String, List<String>> secrets,
            List<GenUiAppFolder.Problem> out) {
        if (node instanceof List<?> l) {
            for (int i = 0; i < l.size(); i++) {
                walk(l.get(i), path + "/" + i, fields, submit, file, secrets, out);
            }
            return;
        }
        if (!(node instanceof Map<?, ?> m)) {
            return;
        }
        Object host = m.get("host");
        if (host instanceof String action && secrets.containsKey(action)) {
            Map<?, ?> with = m.get("with") instanceof Map<?, ?> w ? w : Map.of();
            for (String s : secrets.get(action)) {
                if (!with.containsKey(s)) {
                    continue;                                          // a required secret not given is the contract check's (RCH-2154)
                }
                Object v = with.get(s);
                Matcher e = v instanceof String text ? EVENT.matcher(text.strip()) : null;
                boolean ok = submit && fields != null && e != null && e.matches() && "password".equals(fields.get(e.group(1)));
                if (!ok) {
                    out.add(new GenUiAppFolder.Problem(CODE, String.format(WORDS, s), file, path + "/with/" + s));
                }
            }
        }
        Object action = m.get("action");
        if (action instanceof String a && secrets.containsKey(a) && !m.containsKey("host")) {
            out.add(new GenUiAppFolder.Problem(CODE, "action '" + a + "' takes a secret: only a form's submit with a password field may send it", file,
                    path + "/action"));
        }
        Map<String, String> mine = formFields(m);
        for (Map.Entry<?, ?> en : m.entrySet()) {
            // the key on: reads as the boolean true in the package's YAML reader (YAML 1.1), so both spellings are the page's on:
            String k = Boolean.TRUE.equals(en.getKey()) ? "on" : String.valueOf(en.getKey());
            if (k.equals("on") && en.getValue() instanceof Map<?, ?> on) {
                for (Map.Entry<?, ?> ev : on.entrySet()) {
                    boolean isSubmit = "submit".equals(String.valueOf(ev.getKey())) && mine != null;
                    walk(ev.getValue(), path + "/on/" + ev.getKey(), isSubmit ? mine : null, isSubmit, file, secrets, out);
                }
            } else if (!k.equals("host") && !k.equals("with")) {
                walk(en.getValue(), path + "/" + k, null, false, file, secrets, out);
            }
        }
    }

    /** A form panel's fields by id and type, or null when the mapping is not a form panel. */
    private static Map<String, String> formFields(Map<?, ?> m) {
        if (!"form".equals(m.get("kind")) || !(m.get("form") instanceof Map<?, ?> form) || !(form.get("fields") instanceof List<?> fs)) {
            return null;
        }
        Map<String, String> out = new LinkedHashMap<>();
        for (Object f : fs) {
            if (f instanceof Map<?, ?> fm && fm.get("id") != null) {
                out.put(String.valueOf(fm.get("id")), String.valueOf(fm.get("type")));
            }
        }
        return out;
    }
}
