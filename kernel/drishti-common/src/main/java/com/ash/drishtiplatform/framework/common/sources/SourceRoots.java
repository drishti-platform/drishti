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
import com.ash.drishtiplatform.lake.config.Lake;
import com.ash.drishtiplatform.lake.config.Lakes;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The source roots of a lake folder, and the rules of who may add and use one (docs/admin/ADMIN_GUIDE.md, "Source roots").
 * A root is a lake file with {@code managed: false}; a lake file without it (the default is {@code true}) is an ordinary managed lake and is
 * not read here. Reading is through Drishti Lake's {@link Lakes} (the one reader of a lake file; a bad file is refused in words that name the file and the key, and never the value), then the rules of a root:
 * <ul>
 *   <li>{@code root:} is an absolute local folder (S3 roots come with the S3 piece);</li>
 *   <li>a credential setting under {@code storage:} is {@code ${ENV}} or {@code file:/path}, never a value; a literal is refused naming the key;</li>
 *   <li>only administrators add a root ({@link #add}); a role uses a root only with {@code sources:declare:<root>}.</li>
 * </ul>
 */
public final class SourceRoots {

    /** A root's name: the lake file's name rule. */
    public static final Pattern NAME = Pattern.compile("[a-z0-9][a-z0-9_-]*");

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());

    private final Map<String, SourceRoot> roots;
    private final Map<String, String> refused;
    private final UploadSpace personal;

    private SourceRoots(Map<String, SourceRoot> roots, Map<String, String> refused) {
        this(roots, refused, null);
    }

    private SourceRoots(Map<String, SourceRoot> roots, Map<String, String> refused, UploadSpace personal) {
        this.roots = roots;
        this.refused = refused;
        this.personal = personal;
    }

    /** These roots plus the special root {@code personal}: the caller's own upload space ({@link UploadSpace}); null is no upload space. */
    public SourceRoots withPersonal(UploadSpace space) {
        return new SourceRoots(roots, refused, space);
    }

    /** The upload space behind the {@code personal} root, or null when uploads are off. */
    public UploadSpace personal() {
        return personal;
    }

    /** What a caller is allowed to do: administrators and the permissions of the caller's roles. */
    public interface Access {
        boolean admin();

        boolean holds(String permission);

        /** The signed-in person's name, or null when not known: the {@code personal} root (the upload space) is read for this person only. */
        default String user() {
            return null;
        }
    }

    /**
     * Folders the server keeps for itself, by what they are ({@code "the data folder"}, {@code "the lake folder"}): a source root is never one of them
     * or over one of them, nor inside one. Managed lakes, other roots and {@code personal/} folders are found by the reader itself.
     */
    public record Reserved(Map<String, Path> folders) {
        /** Nothing reserved by the host (the reader's own rules still hold). */
        public static final Reserved NONE = new Reserved(Map.of());

        public Reserved {
            folders = Map.copyOf(folders);
        }

        /** The folders every server keeps: the data folder, the lake folder and the folder of a file-based (sqlite) identity database; {@code dbUrl} may be null. */
        public static Reserved standard(Path data, Path lakes, String dbUrl) {
            Map<String, Path> m = new LinkedHashMap<>();
            m.put("the data folder", data.toAbsolutePath().normalize());
            m.put("the lake folder", lakes.toAbsolutePath().normalize());
            if (dbUrl != null && dbUrl.startsWith("jdbc:sqlite:") && dbUrl.length() > "jdbc:sqlite:".length()) {
                Path parent = Path.of(dbUrl.substring("jdbc:sqlite:".length())).toAbsolutePath().normalize().getParent();
                if (parent != null) {
                    m.put("the content store's folder", parent);
                }
            }
            return new Reserved(m);
        }
    }

    /** The name a root can never take: personal tables live under {@code personal/}. */
    public static final String RESERVED_NAME = "personal";

    /** As {@link #read(Path, Function, Reserved)} with nothing reserved by the host. */
    public static SourceRoots read(Path dir, Function<String, String> env) {
        return read(dir, env, Reserved.NONE);
    }

    /**
     * Reads every {@code *.yaml} of {@code dir}; a file that is a root but wrong is listed in {@link #refused()}, never skipped silently. A root
     * that is, contains or lies inside the data folder or another reserved folder, a managed lake's root (raw files past the row rules and masks),
     * another root, or any {@code personal/} folder is refused too, in words; the file read first keeps its place.
     */
    public static SourceRoots read(Path dir, Function<String, String> env, Reserved reserved) {
        Map<String, SourceRoot> found = new TreeMap<>();
        Map<String, String> refused = new TreeMap<>();
        if (dir != null && Files.isDirectory(dir)) {
            List<Path> files;
            try (Stream<Path> s = Files.list(dir)) {
                files = s.filter(f -> f.getFileName().toString().endsWith(".yaml")).sorted().toList();
            } catch (IOException e) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "the lake folder " + dir + " cannot be listed");
            }
            Map<String, Path> managed = managedRoots(files, env);
            for (Path f : files) {
                String name = f.getFileName().toString().replaceFirst("\\.yaml$", "");
                try {
                    if (Lakes.managedOf(f)) {
                        continue;                                   // a managed lake (the default): not a source root
                    }
                    SourceRoot r = of(f, name, Lakes.readFile(f, env), env);
                    String why = conflict(name, r.folder(), reserved, found, managed);
                    if (why != null) {
                        throw bad(where(f) + ": " + why);
                    }
                    found.put(name, r);
                } catch (IllegalArgumentException e) {              // the lake reader's refusals name the file and the key, never the value
                    refused.put(name, e.getMessage());
                } catch (DrishtiException e) {
                    refused.put(name, e.getMessage());
                }
            }
        }
        return new SourceRoots(found, refused);
    }

    /** A root from its lake (read by {@link Lakes}, the one reader of a lake file) with the rules a root adds. */
    static SourceRoot of(Path file, String name, Lake lake, Function<String, String> env) {
        String where = "source root file " + file.getFileName();
        if (!NAME.matcher(name).matches()) {
            throw bad(where + ": a root's name is lower case letters, digits, '-' and '_'");
        }
        if (name.equals(RESERVED_NAME)) {
            throw bad(where + ": the name '" + RESERVED_NAME + "' is reserved (personal tables live under it)");
        }
        if (!lake.tables().isEmpty() || !lake.catalog().isEmpty() || !lake.memory().isEmpty()) {
            throw bad(where + ": tables:, catalog: and memory: belong to a managed lake; a source root has no tables (users declare them, with the permission)");
        }
        String resolved = lake.root();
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
        return new SourceRoot(name, folder.normalize(), lake.description(), storage(where, lake.storageRefs()), file);
    }

    /** The credential settings of {@code storage:} as references; a literal credential or a password in a URL is refused naming the key. */
    private static Map<String, String> storage(String where, Map<String, String> storage) {
        Map<String, String> secrets = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : storage.entrySet()) {
            String v = e.getValue();
            if (ConnectorSecrets.secretKey(e.getKey())) {
                if (!ConnectorSecrets.reference(v)) {
                    throw bad(where + ": storage." + e.getKey() + " holds a credential: give ${ENV_VARIABLE} or file:/path, never the value");
                }
                secrets.put(e.getKey(), v);
            } else if (ConnectorSecrets.urlPassword(v)) {
                throw bad(where + ": storage." + e.getKey() + " carries a password in its text: give it as a secret reference");
            }
        }
        return secrets;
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
        if (UploadSpace.ROOT.equals(root)) {
            if (personal == null) {
                throw new DrishtiException(ErrorCode.FORBIDDEN, "uploads are switched off on this server (drishti.sources.uploads-enabled)");
            }
            if (who.user() == null || who.user().isBlank()) {
                throw new DrishtiException(ErrorCode.UNAUTHENTICATED, "sign in to use your upload space");
            }
            return PathGuard.resolve(UploadSpace.ROOT, personal.folderCreated(who.user()), relative);
        }
        SourceRoot r = get(root);
        if (!who.admin() && !who.holds(r.permission())) {
            throw new DrishtiException(ErrorCode.FORBIDDEN, "you may not read under the source root '" + root + "': it needs the permission "
                    + r.permission() + " (Admin -> Roles: ask an administrator)");
        }
        return r.resolve(relative);
    }

    /** The most files one declared path, folder or glob may stand for. */
    public static final int MAX_FILES = 10_000;

    /**
     * The files a declared path stands for, each a real path under the root: a file is itself; a folder is every file under it (hive partitions
     * {@code day=2026-12-01/} included); a glob ({@code trades/*.csv}, {@code sales/year=*}{@code /*.parquet}) is the files it matches. Names
     * starting with {@code .} or {@code _} ({@code _SUCCESS}, {@code _delta_log}, {@code .crc}) are never files of a table. The part before the
     * first glob character is resolved by the guard, and <b>every hit is resolved by the guard again</b> (permission, then {@link PathGuard}),
     * so a link planted under the root cannot lead a match out of it. Links are not followed while walking. Sorted by path; at most
     * {@link #MAX_FILES}, else refused in words.
     *
     * @param accept which file names are table files (the format rule), checked on every hit
     */
    public List<Path> resolveAll(Access who, String root, String pattern, java.util.function.Predicate<String> accept) {
        String rel = pattern == null ? "" : pattern;
        int glob = firstGlob(rel);
        String fixed = glob < 0 ? rel : rel.substring(0, rel.lastIndexOf('/', glob) + 1);
        Path base = resolve(who, root, fixed);
        Path realRoot = resolve(who, root, "");
        if (glob < 0 && Files.isRegularFile(base, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            return List.of(base);
        }
        if (!Files.isDirectory(base, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "nothing at '" + (fixed.isEmpty() ? "." : fixed) + "' under the source root '" + root + "'");
        }
        java.nio.file.PathMatcher matcher = glob < 0 ? null : base.getFileSystem().getPathMatcher("glob:" + rel.substring(fixed.length()));
        List<Path> out = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(base)) {
            for (Path p : (Iterable<Path>) walk::iterator) {
                if (p.equals(base) || !Files.isRegularFile(p, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                    continue;
                }
                Path under = base.relativize(p);
                if (hiddenPart(under) || !accept.test(p.getFileName().toString()) || (matcher != null && !matcher.matches(under))) {
                    continue;
                }
                String again = realRoot.relativize(p).toString().replace(java.io.File.separatorChar, '/');
                Path checked = resolve(who, root, again);                       // every hit through the guard again
                if (!Files.isRegularFile(checked, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                    continue;
                }
                out.add(checked);
                if (out.size() > MAX_FILES) {
                    throw new DrishtiException(ErrorCode.PAYLOAD_TOO_LARGE, "'" + rel + "' under the source root '" + root + "' stands for more than " + MAX_FILES
                            + " files: narrow the folder or the glob");
                }
            }
        } catch (java.io.IOException | java.io.UncheckedIOException e) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "the files of '" + rel + "' under the source root '" + root + "' cannot be listed");
        }
        java.util.Collections.sort(out);
        return out;
    }

    /** The index of the first glob character ({@code * ? [ {}) in a path, or -1. */
    public static int firstGlob(String path) {
        for (int i = 0; i < path.length(); i++) {
            char c = path.charAt(i);
            if (c == '*' || c == '?' || c == '[' || c == '{') {
                return i;
            }
        }
        return -1;
    }

    private static boolean hiddenPart(Path relative) {
        for (Path part : relative) {
            String n = part.toString();
            if (n.startsWith(".") || n.startsWith("_")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Adds a root: writes {@code <dir>/<name>.yaml} with {@code managed: false}. Administrators only; an existing file is never overwritten;
     * the file is checked by the same rules as a read before it is written; a literal credential is refused and nothing is written.
     */
    public static SourceRoot add(Access who, Path dir, String name, String folder, String description, Map<String, String> storage,
            Function<String, String> env) {
        return add(who, dir, name, folder, description, storage, env, Reserved.NONE);
    }

    /** As above, refusing a folder that overlaps what {@link #read(Path, Function, Reserved)} refuses. */
    public static SourceRoot add(Access who, Path dir, String name, String folder, String description, Map<String, String> storage,
            Function<String, String> env, Reserved reserved) {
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
        if (storage != null) {
            storage(where(file), storage);                         // a literal credential is refused in the root's words before anything is read
        }
        JsonNode node = YAML.valueToTree(doc);
        SourceRoot r;
        try {
            r = of(file, name, Lakes.parse(YAML.writeValueAsString(node), name, env), env);       // refuses before anything is written
        } catch (IllegalArgumentException | IOException e) {
            throw bad(e.getMessage());
        }
        List<Path> files = new ArrayList<>();
        if (Files.isDirectory(dir)) {
            try (Stream<Path> st = Files.list(dir)) {
                st.filter(f -> f.getFileName().toString().endsWith(".yaml")).sorted().forEach(files::add);
            } catch (IOException e) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "the lake folder cannot be listed");
            }
        }
        String why = conflict(name, r.folder(), reserved, read(dir, env, reserved).all(), managedRoots(files, env));
        if (why != null) {
            throw bad(where(file) + ": " + why);
        }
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

    /** The root folders of the managed lakes among {@code files} (a local folder only; one that cannot be read is skipped: it is reported where it is read). */
    private static Map<String, Path> managedRoots(List<Path> files, Function<String, String> env) {
        Map<String, Path> out = new TreeMap<>();
        for (Path f : files) {
            try {
                if (!Lakes.managedOf(f)) {
                    continue;
                }
                Lake l = Lakes.readFile(f, env);
                String root = l.root();
                if (l.inMemory() || root == null || root.isBlank() || root.matches("^[A-Za-z][A-Za-z0-9+.-]*:.*") && !root.matches("^[A-Za-z]:[\\\\/].*")) {
                    continue;
                }
                Path p = Path.of(root);
                if (p.isAbsolute()) {
                    out.put(l.name(), real(p));
                }
            } catch (RuntimeException e) {
                // not a lake this reader can place: skipped
            }
        }
        return out;
    }

    /** The folder as the file system has it (links resolved) where it exists, else normalised: a link cannot hide an overlap. */
    private static Path real(Path p) {
        try {
            return p.toRealPath();
        } catch (IOException | RuntimeException e) {
            return p.toAbsolutePath().normalize();
        }
    }

    private static boolean overlap(Path a, Path b) {
        return a.startsWith(b) || b.startsWith(a);
    }

    /** The words for a root folder that must not be one, or null: the host's reserved folders, a managed lake's root, another root, a personal/ folder. */
    private static String conflict(String name, Path folder, Reserved reserved, Map<String, SourceRoot> others, Map<String, Path> managed) {
        Path f = real(folder);
        for (Map.Entry<String, Path> e : reserved.folders().entrySet()) {
            if (overlap(f, real(e.getValue()))) {
                return "root: this folder is, contains or lies inside " + e.getKey() + ", which the server keeps for itself: choose a folder of its own";
            }
        }
        for (Map.Entry<String, Path> e : managed.entrySet()) {
            if (overlap(f, e.getValue())) {
                return "root: this folder is, contains or lies inside the root of the managed lake '" + e.getKey() + "' (its raw files lie past the row rules "
                        + "and masks): choose a folder of its own";
            }
        }
        for (SourceRoot o : others.values()) {
            if (!o.name().equals(name) && overlap(f, real(o.folder()))) {
                return "root: this folder overlaps the source root '" + o.name() + "': two roots never share files";
            }
        }
        for (Path part : f) {
            if (part.toString().equalsIgnoreCase("personal")) {
                return "root: this folder is, or lies inside, a personal/ folder (personal tables of one person are that person's alone)";
            }
        }
        if (Files.isDirectory(f.resolve("personal"))) {
            return "root: this folder holds a personal/ folder (personal tables of one person are that person's alone): choose a folder without it";
        }
        return null;
    }

    private static String where(Path file) {
        return "source root file " + file.getFileName();
    }

    private static DrishtiException bad(String words) {
        return new DrishtiException(ErrorCode.BAD_REQUEST, words);
    }

    /** True when {@code holds} says the permission is held: a shorthand for tests and callers with a bare predicate. */
    public static Access access(boolean admin, Predicate<String> holds) {
        return access(admin, holds, null);
    }

    /** As {@link #access(boolean, Predicate)}, for the named person (who may use the {@code personal} root: their own upload space). */
    public static Access access(boolean admin, Predicate<String> holds, String user) {
        return new Access() {
            @Override
            public String user() {
                return user;
            }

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
