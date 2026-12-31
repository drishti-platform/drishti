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
package com.ash.drishtiplatform.framework.server.genui.promote;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.genui.GenUiAppFolder;
import com.ash.drishtiplatform.framework.server.genui.GenUiLayers;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The promoted applications of the installed modules (GenUI guide, promotion): each module that is on names its applications in
 * {@code apps:} and ships each as the folder {@code apps/<name>/} exported from an approved version ({@link GenUiPromotion#export}). This class
 * reads each folder with the one artifact reader ({@link GenUiAppFolder#read}, the same as a stored version) and serves it only when it still
 * stands on this server:
 * <ul>
 *   <li>every file is one the folder may hold (the application's files, {@code app.lock}, {@code review.json}, {@code bundles/<hex>.js}), no link,
 *   none larger than the site's limit;</li>
 *   <li>the lock names exactly these files with these hashes, the version is the hash of files and lock, and the review record says that version
 *   was approved;</li>
 *   <li>the lock's pin of every action equals the installed action's pin (module and contract hash), the pin of every non-Core kind equals this
 *   server's, every layer it uses is usable now, and every code panel's bundle is in the folder under its hash.</li>
 * </ul>
 * An application that fails is refused with the reasons (the module still loads: a refused application never refuses its module); two modules
 * that ship the same name both have it refused. The AI layer is never asked: an application is text the painter runs. The read files are kept
 * for one module snapshot; the pins, kinds and layers are judged at every call, since a module switched on or off or a sandbox that went down
 * changes them without a new snapshot.
 */
public final class GenUiPromoted {

    /** The folder of a module that holds its promoted applications. */
    public static final String FOLDER = "apps";
    /** The review record of a promoted application (who decided, when, the capability; never a row). */
    public static final String REVIEW = "review.json";
    /** The folder of an application's code bundles, each {@code <sha-256 hex>.js}. */
    public static final String BUNDLES = "bundles/";
    /** The largest code bundle (the contract's {@code drishti.genui.code.bundle.max-bytes} ceiling). */
    public static final int BUNDLE_MAX_BYTES = 262_144;

    /** The most applications one module ships (drishti-api {@code spec/module/apps.schema.json} {@code maxItems}). */
    public static final int MAX_APPS = 64;
    private static final Pattern BUNDLE_FILE = Pattern.compile("bundles/([0-9a-f]{64})\\.js");
    private static final Pattern BUNDLE_NAME = Pattern.compile("sha256:([0-9a-f]{64})");
    private static final ObjectMapper JSON = new ObjectMapper();

    /**
     * A module that is on and names applications: its id, its folder, the names of {@code apps:}. The core's row ({@code core}) names its
     * applications folder itself ({@code drishti.genui.kernel-apps.dir}) and its names are that folder's sub-folders.
     */
    public record Shipped(String module, Path dir, List<String> apps) {

        /** The folder that holds the applications: a module's {@code apps/}, the core's folder itself. */
        public Path appsDir() {
            return com.ash.drishtiplatform.framework.registry.ModuleManifest.CORE.equals(module) ? dir : dir.resolve(FOLDER);
        }
    }

    /** What is installed now. */
    public interface Installed {
        /** The modules that are on and name applications. */
        List<Shipped> modules();

        /** A number that changes whenever the modules change (the module snapshot's version). */
        long version();
    }

    /**
     * A promoted application that stands: where it came from, its version, its files (without the lock), its lock, its capability, its review
     * record and its bundles (hash → script text).
     */
    public record App(String module, String name, String version, Map<String, String> files, String lock, GenUiAppFolder.Capability capability,
            Map<String, Object> review, Map<String, String> bundles) {

        /** The answer a host reads: as a stored version answers, with {@code source: module <id>}. */
        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("app", name);
            m.put("version", version);
            m.put("state", "approved");
            m.put("source", "module " + module);
            m.put("module", module);
            m.put("review", review);
            m.put("capability", capability.toMap());
            return m;
        }
    }

    /** An application a module ships that is not served, with the reasons. */
    public record Refused(String module, String name, List<String> reasons) {
        public Map<String, Object> toMap() {
            return Map.of("module", module, "app", name, "reasons", reasons);
        }
    }

    /** Who may open a promoted application: its module is open to them and they hold every permission its {@code requires} names. */
    public interface Access {
        boolean moduleOpen(Principal who, String module);

        boolean holds(Principal who, String permission);
    }

    /**
     * The server's own word on a shipped code bundle: Rachana's {@code check_code} of the script against the
     * stored form the compile writes for that panel, at load; never the folder's word. Null when it passes, else why not.
     */
    @FunctionalInterface
    public interface BundleVerdict {
        String why(Map<String, String> files, String pageFile, String panel, String bundle, String script);

        /** No checker on this server: a shipped bundle is never taken on the folder's word. */
        BundleVerdict NONE = (files, pageFile, panel, bundle, script) -> "this server has no code checker: a shipped bundle is not served on the folder's word";
    }

    /** The judgement now: the applications served (by name) and those refused. */
    public record State(Map<String, App> apps, List<Refused> refused) {}

    /** A folder as read from the module, before the judgement of this moment. */
    private record Read(String module, String name, Map<String, String> files, String lock, Map<String, Object> review, Map<String, String> bundles,
            GenUiAppFolder.Folder folder, List<String> problems) {}

    private final Installed installed;
    private final Supplier<Map<String, Map<String, String>>> pins;
    private final Supplier<Map<String, String>> hostKinds;
    private final GenUiLayers layers;
    private final GenUiAppFolder.Limits limits;
    private final Access access;
    private final BundleVerdict verdict;
    private volatile long readVersion = Long.MIN_VALUE;
    private volatile List<Read> read = List.of();

    /**
     * @param installed the modules that are on and their folders
     * @param pins      every installed action pinned ({@code GenUiActions#installedPins})
     * @param hostKinds the host kinds this server knows → the hash of each manifest (as the check pins them)
     * @param layers    the layers this site offers now
     * @param limits    the site's limits of an application (as for a stored version)
     * @param access    who may open one
     * @param verdict   the server's check of each shipped code bundle, at load
     */
    public GenUiPromoted(Installed installed, Supplier<Map<String, Map<String, String>>> pins, Supplier<Map<String, String>> hostKinds, GenUiLayers layers,
            GenUiAppFolder.Limits limits, Access access, BundleVerdict verdict) {
        this.verdict = verdict == null ? BundleVerdict.NONE : verdict;
        this.installed = installed;
        this.pins = pins;
        this.hostKinds = hostKinds;
        this.layers = layers;
        this.limits = limits;
        this.access = access;
    }

    /** The judgement of every shipped application now. */
    public State now() {
        List<Read> all = folders();
        Map<String, List<Read>> byName = new TreeMap<>();
        all.forEach(r -> byName.computeIfAbsent(r.name(), k -> new ArrayList<>()).add(r));
        Map<String, Map<String, String>> pinsNow = pins.get();
        Map<String, String> kindsNow = hostKinds.get();
        Map<String, App> apps = new TreeMap<>();
        List<Refused> refused = new ArrayList<>();
        byName.forEach((name, list) -> {
            if (list.size() > 1) {
                String modules = String.join(", ", list.stream().map(Read::module).toList());
                list.forEach(r -> refused.add(new Refused(r.module(), name, List.of("the modules " + modules + " each ship an application named " + name
                        + ": none is served until one is removed"))));
                return;
            }
            Read r = list.get(0);
            List<String> why = new ArrayList<>(r.problems());
            if (why.isEmpty()) {
                why.addAll(judge(r, pinsNow, kindsNow));
            }
            if (why.isEmpty()) {
                apps.put(name, new App(r.module(), name, String.valueOf(r.review().get("version")), r.files(), r.lock(), r.folder().capability(), r.review(),
                        r.bundles()));
            } else {
                refused.add(new Refused(r.module(), name, List.copyOf(why)));
            }
        });
        return new State(Collections.unmodifiableMap(apps), List.copyOf(refused));
    }

    /** The promoted application of that name, when it stands now. */
    public Optional<App> app(String name) {
        return Optional.ofNullable(now().apps().get(name));
    }

    /** The promoted application of that name when it stands now and the person may open it (its module open, its {@code requires} held). */
    public Optional<App> open(Principal who, String name) {
        return app(name).filter(a -> mayOpen(who, a));
    }

    /** Whether the person may open the application. */
    public boolean mayOpen(Principal who, App a) {
        return access.moduleOpen(who, a.module()) && a.capability().requires().stream().allMatch(r -> access.holds(who, r));
    }

    /** The files of the application the person may open: a page whose {@code requires} they lack is left out, as for a stored version. */
    public Map<String, String> filesFor(Principal who, App a) {
        Map<String, String> files = new TreeMap<>(a.files());
        for (GenUiAppFolder.Page p : a.capability().pages()) {
            if (p.requires() != null && !access.holds(who, p.requires())) {
                files.remove(p.file());
            }
        }
        return files;
    }

    /** A code bundle a served promoted application ships, by its name ({@code sha256:<hex>}), for the frame service. */
    public Optional<String> bundle(String name) {
        Matcher m = name == null ? null : BUNDLE_NAME.matcher(name);
        if (m == null || !m.matches()) {
            return Optional.empty();
        }
        for (App a : now().apps().values()) {
            String text = a.bundles().get(m.group(1));
            if (text != null) {
                return Optional.of(text);
            }
        }
        return Optional.empty();
    }

    // ---- this moment's judgement ---------------------------------------------------------------------------------------------

    /** The rules that depend on what is installed and switched on now: actions, kinds, layers. */
    static List<String> judge(Read r, Map<String, Map<String, String>> pinsNow, Map<String, String> kindsNow, GenUiLayers layers) {
        List<String> why = new ArrayList<>();
        Map<String, Object> lock = lockMap(r.lock());
        Map<String, Object> actions = map(lock.get("actions"));
        for (String a : r.folder().capability().actions()) {
            Map<String, Object> pinned = map(actions.get(a));
            Map<String, String> now = pinsNow.get(a);
            if (now == null) {
                why.add("action " + a + " is not installed here (its module is off, absent, or its form does not resolve)");
            } else if (!Objects.equals(String.valueOf(pinned.get("module")), now.get("module"))
                    || !Objects.equals(String.valueOf(pinned.get("contract")), now.get("contract"))) {
                why.add("action " + a + " changed since the review (reviewed: " + pinned.get("module") + " " + short16(pinned.get("contract")) + "; installed: "
                        + now.get("module") + " " + short16(now.get("contract")) + "): review and promote the application again");
            }
        }
        Map<String, Object> kinds = map(lock.get("kinds"));
        for (String k : r.folder().capability().kinds()) {
            Object pinned = kinds.get(k);
            if (!kindsNow.containsKey(k) && !k.startsWith("el.") && !k.equals(GenUiLayers.CODE)) {
                why.add("kind " + k + " is not known on this server");
            } else if (!Objects.equals(pinned == null ? null : String.valueOf(pinned), kindsNow.get(k))) {
                why.add("kind " + k + " changed since the review: review and promote the application again");
            }
        }
        layers.refused(r.folder().capability().layers()).forEach((layer, reason) -> why.add("it uses the " + layer + " layer: " + reason));
        return why;
    }

    private List<String> judge(Read r, Map<String, Map<String, String>> pinsNow, Map<String, String> kindsNow) {
        return judge(r, pinsNow, kindsNow, layers);
    }

    // ---- reading the folders -------------------------------------------------------------------------------------------------

    private List<Read> folders() {
        long v = installed.version();
        if (v != readVersion) {
            synchronized (this) {
                if (v != readVersion) {
                    List<Read> out = new ArrayList<>();
                    Set<String> kinds = hostKinds.get().keySet();
                    for (Shipped s : installed.modules()) {
                        List<String> names = s.apps();
                        for (int i = 0; i < names.size(); i++) {
                            String name = names.get(i);
                            if (i >= MAX_APPS) {
                                out.add(new Read(s.module(), name, Map.of(), null, Map.of(), Map.of(), null,
                                        List.of("a module ships at most " + MAX_APPS + " applications")));
                            } else if (name == null || !GenUiAppFolder.NAME.matcher(name).matches()) {
                                // matched before any folder is resolved: a name such as ../.. never reaches the file system
                                out.add(new Read(s.module(), String.valueOf(name), Map.of(), null, Map.of(), Map.of(), null,
                                        List.of("'" + name + "' is not an application name (lower-case letters, digits and -, 2 to 64)")));
                            } else {
                                out.add(checked(readFolder(s.module(), name, s.appsDir().resolve(name), kinds, limits)));
                            }
                        }
                    }
                    read = List.copyOf(out);
                    readVersion = v;
                }
            }
        }
        return read;
    }

    /** A folder that stands, with each shipped code bundle judged by this server's checker (at load, kept until the modules change). */
    private Read checked(Read r) {
        if (!r.problems().isEmpty() || r.folder() == null || r.folder().capability().code().isEmpty()) {
            return r;
        }
        List<String> why = new ArrayList<>();
        for (GenUiAppFolder.CodePanel c : r.folder().capability().code()) {
            Matcher m = BUNDLE_NAME.matcher(c.bundle());
            String script = m.matches() ? r.bundles().get(m.group(1)) : null;
            String no;
            try {
                no = script == null ? "it ships no bundle " + c.bundle() : verdict.why(r.files(), c.file(), c.panel(), c.bundle(), script);
            } catch (RuntimeException e) {
                no = "the bundle could not be checked: " + e.getMessage();
            }
            if (no != null) {
                why.add("code panel " + c.panel() + " (" + c.file() + "): " + no);
            }
        }
        return why.isEmpty() ? r : new Read(r.module(), r.name(), r.files(), r.lock(), r.review(), r.bundles(), r.folder(), List.copyOf(why));
    }

    /** One application folder of a module, with every problem that does not depend on this moment (shape, lock, review, bundles). */
    static Read readFolder(String module, String name, Path dir, Set<String> hostKinds, GenUiAppFolder.Limits limits) {
        if (name == null || !GenUiAppFolder.NAME.matcher(name).matches()) {
            return new Read(module, String.valueOf(name), Map.of(), null, Map.of(), Map.of(), null, List.of("'" + name + "' is not an application name"));
        }
        List<String> problems = new ArrayList<>();
        Map<String, String> files = new TreeMap<>();
        Map<String, String> bundles = new TreeMap<>();
        String lock = null;
        Map<String, Object> review = Map.of();
        if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) {
            return new Read(module, name, files, null, review, bundles, null, List.of(com.ash.drishtiplatform.framework.registry.ModuleManifest.CORE.equals(module)
                    ? "its folder " + name + "/ is not in the core's applications folder" : "its folder apps/" + name + "/ is not in the module"));
        }
        List<Path> all;
        try (Stream<Path> s = Files.walk(dir)) {
            all = s.filter(p -> !Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS)).sorted().toList();
        } catch (IOException e) {
            return new Read(module, name, files, null, review, bundles, null, List.of("its folder does not read: " + e.getMessage()));
        }
        for (Path p : all) {
            String rel = dir.relativize(p).toString().replace('\\', '/');
            if (Files.isSymbolicLink(p) || !Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)) {
                problems.add(rel + " is not a plain file");
                continue;
            }
            Matcher bm = BUNDLE_FILE.matcher(rel);
            int max = bm.matches() ? BUNDLE_MAX_BYTES : limits.fileBytes();
            String text;
            try {
                if (Files.size(p) > max) {
                    problems.add(rel + " is larger than " + max + " bytes");
                    continue;
                }
                text = utf8(Files.readAllBytes(p));
            } catch (IOException e) {
                problems.add(rel + " does not read as UTF-8 text");
                continue;
            }
            if (rel.equals(GenUiAppFolder.LOCK)) {
                lock = text;
            } else if (rel.equals(REVIEW)) {
                review = reviewMap(text, problems);
            } else if (bm.matches()) {
                if (!bm.group(1).equals(GenUiAppFolder.sha256(text))) {
                    problems.add(rel + " is not the bundle its name says (its SHA-256 differs)");
                }
                bundles.put(bm.group(1), text);
            } else {
                files.put(rel, text);
            }
        }
        if (lock == null) {
            problems.add("it has no " + GenUiAppFolder.LOCK);
        }
        if (review.isEmpty()) {
            problems.add("it has no readable " + REVIEW);
        }
        List<GenUiAppFolder.Problem> shape = new ArrayList<>();
        GenUiAppFolder.Folder folder = GenUiAppFolder.read(files, limits, hostKinds, shape);
        shape.forEach(x -> problems.add(x.code() + " " + x.file() + ": " + x.message()));
        if (folder != null && !folder.capability().name().equals(name)) {
            problems.add("its document names the application " + folder.capability().name() + ", not " + name);
        }
        if (folder != null && lock != null && problems.isEmpty()) {
            problems.addAll(sealed(name, files, lock, review, folder, bundles));
        }
        return new Read(module, name, files, lock, review, bundles, folder, List.copyOf(problems));
    }

    /** The lock names exactly the files with their hashes, the version is files + lock, the review approved that version, every bundle is here. */
    static List<String> sealed(String name, Map<String, String> files, String lock, Map<String, Object> review, GenUiAppFolder.Folder folder,
            Map<String, String> bundles) {
        List<String> problems = new ArrayList<>();
        Map<String, Object> l = lockMap(lock);
        if (l.isEmpty()) {
            return List.of(GenUiAppFolder.LOCK + " does not read");
        }
        if (!name.equals(String.valueOf(l.get("app")))) {
            problems.add(GenUiAppFolder.LOCK + " is the lock of " + l.get("app") + ", not of " + name);
        }
        Map<String, Object> hashes = map(l.get("files"));
        Map<String, String> want = new TreeMap<>();
        files.forEach((p, t) -> want.put(p, GenUiAppFolder.sha256(t)));
        Map<String, String> have = new TreeMap<>();
        hashes.forEach((p, h) -> have.put(p, String.valueOf(h)));
        if (!want.equals(have)) {
            for (String p : want.keySet()) {
                if (!have.containsKey(p)) {
                    problems.add(p + " is not in the lock (a file added after the review)");
                } else if (!have.get(p).equals(want.get(p))) {
                    problems.add(p + " is not the file that was reviewed (its hash differs from the lock)");
                }
            }
            have.keySet().stream().filter(p -> !want.containsKey(p)).forEach(p -> problems.add(p + " is in the lock but not in the folder"));
        }
        String version = GenUiAppFolder.hash(files, lock);
        if (!version.equals(String.valueOf(review.get("version")))) {
            problems.add(REVIEW + " records the version " + review.get("version") + ", but these files and lock are " + version);
        }
        if (!name.equals(String.valueOf(review.get("app")))) {
            problems.add(REVIEW + " is the record of " + review.get("app") + ", not of " + name);
        }
        if (!"approved".equals(String.valueOf(review.get("state")))) {
            problems.add(REVIEW + " does not record an approval");
        }
        for (GenUiAppFolder.CodePanel c : folder.capability().code()) {
            Matcher m = BUNDLE_NAME.matcher(c.bundle());
            if (!m.matches()) {
                problems.add("code panel " + c.panel() + " of " + c.file() + " names the bundle '" + c.bundle() + "', not sha256:<hex>");
            } else if (!bundles.containsKey(m.group(1))) {
                problems.add("code panel " + c.panel() + " of " + c.file() + ": its bundle " + BUNDLES + m.group(1) + ".js is not in the folder");
            }
        }
        return problems;
    }

    // ---- small readers -------------------------------------------------------------------------------------------------------

    private static String utf8(byte[] b) throws CharacterCodingException {
        return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(b)).toString();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> reviewMap(String text, List<String> problems) {
        try {
            Object o = JSON.readValue(text, Object.class);
            if (o instanceof Map<?, ?> m) {
                return (Map<String, Object>) m;
            }
        } catch (IOException e) {
            // said below
        }
        problems.add(REVIEW + " does not read as a JSON object");
        return Map.of();
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> lockMap(String lock) {
        try {
            Object o = lock == null ? null : JSON.readValue(lock, Object.class);
            return o instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
        } catch (IOException e) {
            return Map.of();
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object o) {
        return o instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
    }

    private static String short16(Object hash) {
        String s = String.valueOf(hash);
        return s.length() > 16 ? s.substring(0, 16) : s;
    }
}
