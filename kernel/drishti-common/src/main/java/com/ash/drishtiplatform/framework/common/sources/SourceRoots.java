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
 */
package com.ash.drishtiplatform.framework.common.sources;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.common.ConnectorSecrets;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The source roots of a lake folder, and the rules of who may add and use one (docs/admin/ADMIN_GUIDE.md, "Source roots").
 * A root is a lake file with {@code managed: false}; a lake file without it (the default is {@code true}) is an ordinary managed lake and is
 * not read here. Reading is by hand-held rules so that a bad file is refused in words that name the file and the key, and never the value:
 * <ul>
 *   <li>{@code root:} is an absolute local folder (S3 roots come with the S3 piece);</li>
 *   <li>a credential setting under {@code storage:} is {@code ${ENV}} or {@code file:/path}, never a value; a literal is refused naming the key;</li>
 *   <li>only administrators add a root ({@link #add}); a role uses a root only with {@code sources:declare:<root>}.</li>
 * </ul>
 */
public final class SourceRoots {

    /** A root's name: the lake file's name rule. */
    public static final Pattern NAME = Pattern.compile("[a-z0-9][a-z0-9_-]*");

    private static final Set<String> KEYS = Set.of("lake", "format", "root", "managed", "storage", "description", "tables", "defaults", "catalog", "memory");
    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());

    private final Map<String, SourceRoot> roots;
    private final Map<String, String> refused;

    private SourceRoots(Map<String, SourceRoot> roots, Map<String, String> refused) {
        this.roots = roots;
        this.refused = refused;
    }

    /** What a caller is allowed to do: administrators and the permissions of the caller's roles. */
    public interface Access {
        boolean admin();

        boolean holds(String permission);
    }

    /** Reads every {@code *.yaml} of {@code dir}; a file that is a root but wrong is listed in {@link #refused()}, never skipped silently. */
    public static SourceRoots read(Path dir, Function<String, String> env) {
        Map<String, SourceRoot> found = new TreeMap<>();
        Map<String, String> refused = new TreeMap<>();
        if (dir != null && Files.isDirectory(dir)) {
            List<Path> files;
            try (Stream<Path> s = Files.list(dir)) {
                files = s.filter(f -> f.getFileName().toString().endsWith(".yaml")).sorted().toList();
            } catch (IOException e) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "the lake folder " + dir + " cannot be listed");
            }
            for (Path f : files) {
                String name = f.getFileName().toString().replaceFirst("\\.yaml$", "");
                try {
                    JsonNode doc = YAML.readTree(Files.readString(f, StandardCharsets.UTF_8));
                    if (doc == null || !doc.isObject() || !doc.has("managed")) {
                        continue;                                   // no managed: key means a managed lake
                    }
                    JsonNode m = doc.get("managed");
                    if (!m.isBoolean() && !(m.isTextual() && (m.asText().equalsIgnoreCase("true") || m.asText().equalsIgnoreCase("false")))) {
                        refused.put(name, f.getFileName() + ": managed: is true or false");
                        continue;
                    }
                    if (m.asBoolean(true) && !isFalseText(m)) {
                        continue;                                   // a managed lake: not a source root
                    }
                    found.put(name, parse(f, name, doc, env));
                } catch (IOException e) {
                    refused.put(name, f.getFileName() + " cannot be read as YAML");
                } catch (DrishtiException e) {
                    refused.put(name, e.getMessage());
                }
            }
        }
        return new SourceRoots(found, refused);
    }

    private static boolean isFalseText(JsonNode n) {
        return n.isTextual() && n.asText().equalsIgnoreCase("false");
    }

    static SourceRoot parse(Path file, String name, JsonNode doc, Function<String, String> env) {
        String where = "source root file " + file.getFileName();
        for (Iterator<String> it = doc.fieldNames(); it.hasNext(); ) {
            String k = it.next();
            if (!KEYS.contains(k)) {
                throw bad(where + ": unknown key " + k + " (allowed: " + KEYS.stream().sorted().toList() + ")");
            }
        }
        if (!NAME.matcher(name).matches()) {
            throw bad(where + ": a root's name is lower case letters, digits, '-' and '_'");
        }
        if (doc.has("lake") && !doc.get("lake").asText().equals(name)) {
            throw bad(where + ": lake: " + doc.get("lake").asText() + " differs from the file's name " + name);
        }
        for (String managedOnly : List.of("tables", "catalog", "memory")) {
            if (doc.has(managedOnly) && doc.get(managedOnly).size() > 0) {
                throw bad(where + ": " + managedOnly + ": belongs to a managed lake; a source root has no tables (users declare them, with the permission)");
            }
        }
        String rootText = doc.path("root").asText("");
        if (rootText.isBlank()) {
            throw bad(where + ": root: is the absolute folder users read under (an unmanaged root names its folder)");
        }
        String resolved = resolve(rootText, env);
        if (resolved.contains("://") || resolved.matches("^[A-Za-z][A-Za-z0-9+.-]*:.*") && !resolved.matches("^[A-Za-z]:[\\\\/].*")) {
            throw bad(where + ": root: only a local folder in this release (an S3 root comes with the S3 piece)");
        }
        Path folder = Path.of(resolved);
        if (!folder.isAbsolute()) {
            throw bad(where + ": root: must be an absolute folder (no invisible paths: a relative path changes meaning with the working folder)");
        }
        if (folder.normalize().getNameCount() == 0) {
            throw bad(where + ": root: the file system's own root is not a source root");
        }
        Map<String, String> secrets = new LinkedHashMap<>();
        JsonNode storage = doc.path("storage");
        for (Iterator<Map.Entry<String, JsonNode>> it = storage.fields(); it.hasNext(); ) {
            Map.Entry<String, JsonNode> e = it.next();
            String v = e.getValue().asText("");
            if (ConnectorSecrets.secretKey(e.getKey())) {
                if (!ConnectorSecrets.reference(v)) {
                    throw bad(where + ": storage." + e.getKey() + " holds a credential: give ${ENV_VARIABLE} or file:/path, never the value");
                }
                secrets.put(e.getKey(), v);
            } else if (ConnectorSecrets.urlPassword(v)) {
                throw bad(where + ": storage." + e.getKey() + " carries a password in its text: give it as a secret reference");
            }
        }
        return new SourceRoot(name, folder.normalize(), doc.path("description").asText(""), secrets, file);
    }

    private static String resolve(String text, Function<String, String> env) {
        java.util.regex.Matcher m = Pattern.compile("\\$\\{([A-Za-z_][A-Za-z0-9_.-]*)(?::([^}]*))?}").matcher(text);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String v = env.apply(m.group(1));
            if (v == null) {
                v = m.group(2);
            }
            if (v == null) {
                throw bad("root: names the variable " + m.group(1) + ", which is not set and has no default");
            }
            m.appendReplacement(out, java.util.regex.Matcher.quoteReplacement(v));
        }
        m.appendTail(out);
        return out.toString();
    }

    /** The words for a secret reference that cannot be resolved now, or null; never the value. */
    static String unresolved(String key, String ref, Function<String, String> env) {
        if (ref.startsWith("file:")) {
            Path p = Path.of(ref.substring("file:".length()).trim());
            return Files.isReadable(p) && Files.isRegularFile(p) ? null : "the secret file of storage." + key + " cannot be read";
        }
        java.util.regex.Matcher m = Pattern.compile("\\$\\{([A-Za-z_][A-Za-z0-9_.-]*)(:?)}").matcher(ref);
        while (m.find()) {
            if (m.group(2).isEmpty() && (env.apply(m.group(1)) == null)) {
                return "the variable " + m.group(1) + " (storage." + key + ") is not set";
            }
        }
        return null;
    }

    /** The roots, by name. */
    public Map<String, SourceRoot> all() {
        return roots;
    }

    /** Files that are roots but were refused, by name, with the words. */
    public Map<String, String> refused() {
        return refused;
    }

    /** The root, or a refusal listing the roots there are. */
    public SourceRoot get(String name) {
        SourceRoot r = roots.get(name);
        if (r == null) {
            throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "no source root '" + name + "' (the roots: " + roots.keySet()
                    + "); an administrator adds one as an unmanaged lake, managed: false");
        }
        return r;
    }

    /** The roots the caller may declare under. */
    public List<SourceRoot> usableBy(Access who) {
        List<SourceRoot> out = new ArrayList<>();
        for (SourceRoot r : roots.values()) {
            if (who.admin() || who.holds(r.permission())) {
                out.add(r);
            }
        }
        return out;
    }

    /** The real path of {@code relative} under the root; a caller without the root's permission is refused before the path is looked at. */
    public Path resolve(Access who, String root, String relative) {
        SourceRoot r = get(root);
        if (!who.admin() && !who.holds(r.permission())) {
            throw new DrishtiException(ErrorCode.FORBIDDEN, "you may not read under the source root '" + root + "': it needs the permission "
                    + r.permission() + " (Admin -> Roles: ask an administrator)");
        }
        return r.resolve(relative);
    }

    /**
     * Adds a root: writes {@code <dir>/<name>.yaml} with {@code managed: false}. Administrators only; an existing file is never overwritten;
     * the file is checked by the same rules as a read before it is written; a literal credential is refused and nothing is written.
     */
    public static SourceRoot add(Access who, Path dir, String name, String folder, String description, Map<String, String> storage,
            Function<String, String> env) {
        if (!who.admin()) {
            throw new DrishtiException(ErrorCode.FORBIDDEN, "only an administrator adds a source root (it opens a folder of the server to the users who hold its permission)");
        }
        if (name == null || !NAME.matcher(name).matches()) {
            throw bad("a root's name is lower case letters, digits, '-' and '_'");
        }
        Path file = dir.resolve(name + ".yaml");
        if (Files.exists(file)) {
            throw new DrishtiException(ErrorCode.PROPOSAL_CONFLICT, "a lake file " + file.getFileName() + " exists already: it is never overwritten");
        }
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("lake", name);
        doc.put("managed", false);
        doc.put("root", folder == null ? "" : folder);
        if (description != null && !description.isBlank()) {
            doc.put("description", description);
        }
        if (storage != null && !storage.isEmpty()) {
            doc.put("storage", new LinkedHashMap<>(storage));
        }
        JsonNode node = YAML.valueToTree(doc);
        SourceRoot r = parse(file, name, node, env);            // refuses before anything is written
        try {
            Files.createDirectories(dir);
            Files.writeString(file, "# A source root (managed: false): users declare external tables under it, with the permission " + r.permission()
                    + ".\n# Secrets only as ${ENV} or file:/path references.\n" + YAML.writeValueAsString(node).replaceFirst("^---\\n", ""), StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE_NEW);
        } catch (IOException e) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "the lake file " + file.getFileName() + " could not be written: " + e.getClass().getSimpleName());
        }
        return r;
    }

    private static DrishtiException bad(String words) {
        return new DrishtiException(ErrorCode.BAD_REQUEST, words);
    }

    /** True when {@code holds} says the permission is held: a shorthand for tests and callers with a bare predicate. */
    public static Access access(boolean admin, Predicate<String> holds) {
        return new Access() {
            @Override
            public boolean admin() {
                return admin;
            }

            @Override
            public boolean holds(String permission) {
                return holds.test(permission);
            }
        };
    }
}
