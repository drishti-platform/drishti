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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * One administrator's document about one module of the cluster's module set: the text of a row of the override store, scope
 * {@code module}, name = the module id. {@code {id, version, contentHash, sha256, state, entitle, reason, actor}}.
 *
 * <p>The JSON is closed: a field this record does not know is refused (a typo must not be silently dropped). A document that is withdrawn
 * is not written with a state; the row is {@code removed}.
 *
 * @param id          the module id ({@link ModuleIds})
 * @param version     the version the administrator added (informative; the content hash selects)
 * @param contentHash SHA-256 of the package's {@code DMOD.MF} (64 lower-case hex), or empty: the package is whatever the folders offer
 * @param sha256      SHA-256 of the file as it was added (64 lower-case hex), or empty; what a peer checks before it uses a pulled file
 * @param state       staged, active or leaving
 * @param entitle     who the add entitles ({@code admins}, {@code everyone} or a list of roles), as written by {@code module add}; free text here
 * @param reason      why
 * @param actor       who
 */
public record ModuleSetDocument(String id, String version, String contentHash, String sha256, State state, String entitle, String reason, String actor) {

    /** The three states of a document (section 2.2 of the module model): staged is prepared nowhere live, active is in the set, leaving is on its way out. */
    public enum State {
        STAGED, ACTIVE, LEAVING;

        public String word() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private static final Set<String> FIELDS = Set.of("id", "version", "contentHash", "sha256", "state", "entitle", "reason", "actor");
    private static final Pattern HEX64 = Pattern.compile("[0-9a-f]{64}");
    private static final ObjectMapper JSON = new ObjectMapper();

    public ModuleSetDocument {
        id = com.ash.drishtiplatform.framework.common.support.ModuleIdMap.current(id);            // a document written before i9f names a hyphen id: it reads as the current id
        version = version == null ? "" : version;
        contentHash = contentHash == null ? "" : contentHash;
        sha256 = sha256 == null ? "" : sha256;
        entitle = entitle == null ? "" : entitle;
        reason = reason == null ? "" : reason;
        actor = actor == null ? "" : actor;
    }

    /** The reasons this document is not valid, in words; empty when it is. */
    public List<String> problems() {
        java.util.ArrayList<String> out = new java.util.ArrayList<>();
        if (id == null || !ModuleIds.isValid(id)) {
            out.add("the module id " + (id == null ? "is missing" : "`" + id + "` is not valid: " + ModuleIds.MESSAGE));
        }
        if (state == null) {
            out.add("`state` is missing (staged, active or leaving)");
        }
        if (!contentHash.isEmpty() && !HEX64.matcher(contentHash).matches()) {
            out.add("`contentHash` is not a SHA-256 in 64 lower-case hex digits");
        }
        if (!sha256.isEmpty() && !HEX64.matcher(sha256).matches()) {
            out.add("`sha256` is not a SHA-256 in 64 lower-case hex digits");
        }
        if (state == State.STAGED && contentHash.isEmpty() && sha256.isEmpty()) {
            out.add("a staged document names the package: `contentHash` or `sha256`");
        }
        if (!version.isEmpty() && !VersionRange.isVersion(version)) {
            out.add("`version` `" + version + "` is not a version");
        }
        return out;
    }

    /** True when the document names one package (by its content hash), not "whatever the folders offer". */
    public boolean namesPackage() {
        return !contentHash.isEmpty();
    }

    /** The JSON text stored as the row's document; the keys in one fixed order, so equal documents are equal text. */
    public String toJson() {
        ObjectNode n = JSON.createObjectNode();
        n.put("id", id);
        n.put("version", version);
        n.put("contentHash", contentHash);
        n.put("sha256", sha256);
        n.put("state", state == null ? "" : state.word());
        n.put("entitle", entitle);
        n.put("reason", reason);
        n.put("actor", actor);
        return n.toString();
    }

    /**
     * Reads and validates a document.
     *
     * @throws IllegalArgumentException with the reason in words: not JSON, not an object, an unknown field, a field that is not text, or {@link #problems()}
     */
    public static ModuleSetDocument read(String json) {
        JsonNode root;
        try {
            root = JSON.readTree(json == null ? "" : json);
        } catch (Exception e) {
            throw new IllegalArgumentException("a module set document is JSON: " + e.getMessage().lines().findFirst().orElse(""));
        }
        if (root == null || !root.isObject()) {
            throw new IllegalArgumentException("a module set document is one JSON object");
        }
        java.util.ArrayList<String> unknown = new java.util.ArrayList<>();
        root.fieldNames().forEachRemaining(f -> {
            if (!FIELDS.contains(f)) {
                unknown.add(f);
            }
        });
        if (!unknown.isEmpty()) {
            java.util.Collections.sort(unknown);
            throw new IllegalArgumentException("a module set document has no field " + String.join(", ", unknown) + " (the fields are " + new java.util.TreeSet<>(FIELDS) + ")");
        }
        for (String f : FIELDS) {
            JsonNode v = root.get(f);
            if (v != null && !v.isTextual() && !v.isNull()) {
                throw new IllegalArgumentException("the field `" + f + "` of a module set document is text");
            }
        }
        String st = text(root, "state");
        State state = null;
        if (!st.isEmpty()) {
            for (State s : State.values()) {
                if (s.word().equals(st)) {
                    state = s;
                }
            }
            if (state == null) {
                throw new IllegalArgumentException("`state` `" + st + "` is not staged, active or leaving");
            }
        }
        ModuleSetDocument d = new ModuleSetDocument(text(root, "id"), text(root, "version"), text(root, "contentHash"), text(root, "sha256"), state,
                text(root, "entitle"), text(root, "reason"), text(root, "actor"));
        List<String> p = d.problems();
        if (!p.isEmpty()) {
            throw new IllegalArgumentException("a module set document is not valid: " + String.join("; ", p));
        }
        return d;
    }

    private static String text(JsonNode n, String f) {
        JsonNode v = n.get(f);
        return v == null || v.isNull() ? "" : v.asText();
    }
}
