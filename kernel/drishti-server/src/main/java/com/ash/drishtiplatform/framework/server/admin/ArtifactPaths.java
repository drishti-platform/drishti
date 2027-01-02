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
package com.ash.drishtiplatform.framework.server.admin;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.yaml.snakeyaml.Yaml;

/** Where each kind of artifact lives on disk, and the lookups that turn a name into a path. One place, so every action agrees. */
public final class ArtifactPaths {

    /** BI file kinds and the folder each lives in under the BI folder of the one resolution. */
    public static final Map<String, String> BI_FOLDERS = Map.of("report", "reports", "board", "boards", "notebook", "notebooks", "python", "python", "theme", "themes");
    /** The table layer's kinds, whose files live under the tables kind of the one resolution in a folder per domain ({@code <domain>/<name>.table.yaml}). */
    public static final Set<String> LAYER_KINDS = Set.of("table", "model");
    /** A BI file's name: what the file name and the item's own key agree on. */
    public static final Pattern BI_NAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_-]{0,80}");
    /** A table's name, {@code <domain>.<name>}. */
    public static final Pattern TABLE_NAME = Pattern.compile("([a-z][a-z0-9_]{0,63})\\.([a-z][a-z0-9_]{0,79})");
    /** A model's name, {@code <name>} or {@code <domain>.<name>}. */
    public static final Pattern MODEL_NAME = Pattern.compile("(?:([a-z][a-z0-9_]{0,63})\\.)?([a-z0-9][a-z0-9_-]{0,79})");
    /** The domain folder a model without a domain in its name is written to. */
    public static final String DEFAULT_DOMAIN = "bi";

    /** A pack folder: where it is, which area it is in ({@code packs} or {@code installed}) and what its {@code pack.yaml} says. */
    public record PackFolder(Path dir, String area, String name, String title, String version, String problem) {}

    private final Path packs;
    private final Path installed;
    private final Path connectors;
    private final Path bi;
    private final Path tables;
    private final java.util.function.Supplier<com.ash.drishtiplatform.framework.common.resolution.ConfigResolution> resolution;

    public ArtifactPaths(Path packs, Path installed, Path connectors, Path bi, Path tables) {
        this(packs, installed, connectors, bi, tables, com.ash.drishtiplatform.framework.common.resolution.ConfigResolution::currentOrOffline);
    }

    /** As above, the packs found by {@code resolution} (the server's own: KERNEL_AND_MODULES.md section 18). */
    public ArtifactPaths(Path packs, Path installed, Path connectors, Path bi, Path tables, java.util.function.Supplier<com.ash.drishtiplatform.framework.common.resolution.ConfigResolution> resolution) {
        this.resolution = resolution;
        this.packs = packs.toAbsolutePath().normalize();
        this.installed = installed.toAbsolutePath().normalize();
        this.connectors = connectors.toAbsolutePath().normalize();
        this.bi = bi.toAbsolutePath().normalize();
        this.tables = tables.toAbsolutePath().normalize();
    }

    /** Drishti's own folder of uploaded BI files (under the data folder), laid out like the BI folder; null until named. */
    private volatile Path uploadsBi;
    /** Its folder of uploaded table-layer files, laid out like the table layer's folder. */
    private volatile Path uploadsTables;

    /**
     * Names Drishti's own folders of BI files uploaded in Admin. The operator's BI and table folders are never written: an upload lands
     * here, and the BI folder reads it after the operator's files (an upload wins by path).
     */
    public ArtifactPaths withUploads(Path bi, Path tables) {
        this.uploadsBi = bi == null ? null : bi.toAbsolutePath().normalize();
        this.uploadsTables = tables == null ? null : tables.toAbsolutePath().normalize();
        return this;
    }

    /** The files of a module resource kind, read now ({@link com.ash.drishtiplatform.framework.packs.PackPaths#scan}); by default the resolution's own. */
    private volatile java.util.function.Function<String, List<com.ash.drishtiplatform.framework.common.resolution.ModuleResources.Located>> scan;

    /** Names how the files of a kind are found (this context's environment). */
    public ArtifactPaths withScan(java.util.function.Function<String, List<com.ash.drishtiplatform.framework.common.resolution.ModuleResources.Located>> scan) {
        this.scan = scan;
        return this;
    }

    /** The override folders ({@code drishti.overrides.dir}, KERNEL_AND_MODULES.md section 18.10), the last wins; read when asked. */
    private volatile java.util.function.Supplier<List<Path>> overrideDirs = List::of;

    /** Names the override folders, where a replacement of a file a module ships goes (never a same-name copy in the site's folder). */
    public ArtifactPaths withOverrides(java.util.function.Supplier<List<Path>> dirs) {
        this.overrideDirs = dirs == null ? List::of : dirs;
        return this;
    }

    /** The file of {@code rel} the one resolution found for the kind of a BI file ({@code tables} or {@code rupaka}), or null. */
    private com.ash.drishtiplatform.framework.common.resolution.ModuleResources.Located located(String subtype, String name) {
        String kind = LAYER_KINDS.contains(subtype) ? "tables" : "rupaka";
        String rel = biRel(subtype, name);
        java.util.function.Function<String, List<com.ash.drishtiplatform.framework.common.resolution.ModuleResources.Located>> f = scan;
        return (f != null ? f.apply(kind) : resolution.get().scan(kind)).stream().filter(l -> l.rel().equals(rel)).findFirst().orElse(null);
    }

    /**
     * Where a replacement of a BI file goes when a module ships the file: {@code <override folder>/<module>/<its folder>/<path>} (the one rule
     * of a site changing a module's file, read from the next start), else null (a file of the kernel, the site or no file: an upload).
     * A module's file with no override folder named is refused in words: nothing is written beside it by name.
     */
    public Path overrideFor(String subtype, String name) {
        com.ash.drishtiplatform.framework.common.resolution.ModuleResources.Located l = located(subtype, name);
        if (l == null || l.layer() != com.ash.drishtiplatform.framework.common.resolution.PackResolver.Layer.MODULE) {
            return null;
        }
        List<Path> dirs = overrideDirs.get();
        if (dirs.isEmpty()) {
            throw new DrishtiException(ErrorCode.ARTIFACT_CONFLICT, "the " + subtype + " '" + name + "' is shipped by the module " + l.module()
                    + ": a change to it goes in an override folder (drishti.overrides.dir), and none is named");
        }
        String folder = com.ash.drishtiplatform.framework.common.resolution.ModuleResources.kind(LAYER_KINDS.contains(subtype) ? "tables" : "rupaka").orElseThrow().module();
        return dirs.get(dirs.size() - 1).resolve(l.module()).resolve(folder).resolve(l.rel());
    }

    public Path uploadsBi() {
        return uploadsBi;
    }

    public Path uploadsTables() {
        return uploadsTables;
    }

    /** The upload folder a BI file of {@code subtype} is kept in, or null when none is named. */
    private Path uploadRoot(String subtype) {
        return LAYER_KINDS.contains(subtype) ? uploadsTables : uploadsBi;
    }

    /** Where an upload of a BI file is placed: Drishti's own folder, never the operator's. */
    public Path uploadFile(String subtype, String name) {
        Path root = uploadRoot(subtype);
        if (root == null) {
            throw new DrishtiException(ErrorCode.ARTIFACT_INVALID, "no folder is named for BI files uploaded in Admin (drishti.admin.bi-uploads-dir)");
        }
        return root.resolve(biRel(subtype, name));
    }

    /** True when {@code file} is one Drishti keeps itself (an upload), false for the operator's or the release's own file. */
    public boolean isUpload(Path file) {
        Path f = file.toAbsolutePath().normalize();
        return uploadsBi != null && f.startsWith(uploadsBi) || uploadsTables != null && f.startsWith(uploadsTables);
    }

    public Path tables() {
        return tables;
    }

    public Path packs() {
        return packs;
    }

    public Path installed() {
        return installed;
    }

    public Path connectors() {
        return connectors;
    }

    public Path bi() {
        return bi;
    }

    /** Every pack the resolution finds (KERNEL_AND_MODULES.md section 18), its area its origin: installed, site, module:<id>, kernel. */
    public List<PackFolder> packFolders() {
        List<PackFolder> out = new ArrayList<>();
        com.ash.drishtiplatform.framework.common.resolution.ConfigResolution r = resolution.get();
        r.packs().packs().values().forEach(l -> out.add(read(l.dir(), l.dir().startsWith(installed) ? "installed"
                : l.layer() == com.ash.drishtiplatform.framework.common.resolution.PackResolver.Layer.SITE ? "packs" : l.origin())));
        return out;
    }

    public Optional<PackFolder> packFolder(String name) {
        return packFolders().stream().filter(p -> p.name().equals(name)).findFirst();
    }

    @SuppressWarnings("unchecked")
    private static PackFolder read(Path d, String area) {
        String folder = d.getFileName().toString();
        try (InputStream in = Files.newInputStream(d.resolve("pack.yaml"))) {
            Object y = new Yaml().load(in);
            Map<String, Object> m = y instanceof Map<?, ?> ? (Map<String, Object>) y : Map.of();
            String name = String.valueOf(m.getOrDefault("pack", folder));
            return new PackFolder(d, area, name, String.valueOf(m.getOrDefault("title", name)), String.valueOf(m.getOrDefault("version", "")), "");
        } catch (IOException | RuntimeException e) {
            return new PackFolder(d, area, folder, folder, "", "pack.yaml cannot be read: " + e.getMessage());
        }
    }

    /**
     * The path of a shipped BI file; the name and kind are checked so nothing outside the BI folder or the table layer's folder can be named.
     * A table {@code <domain>.<name>} is {@code <domain>/<name>.table.yaml} under the table layer's folder; a model is found in any domain
     * folder, and a new one without a domain goes to {@value #DEFAULT_DOMAIN}.
     */
    public Path biFile(String subtype, String name) {
        Path site = siteBiFile(subtype, name);
        Path up = uploadRoot(subtype);
        if (up != null) {
            Path mine = up.resolve(biRel(subtype, name));
            if (Files.isRegularFile(mine)) {
                return mine;                // an upload wins by path, as the BI folder reads it
            }
        }
        com.ash.drishtiplatform.framework.common.resolution.ModuleResources.Located l = located(subtype, name);
        return l == null ? site : l.path();                  // the file the one resolution reads (a module's, the site's, the kernel's)
    }

    /** As {@link #biFile}, but always the operator's path (read only: Drishti never writes there). */
    public Path siteBiFile(String subtype, String name) {
        if (LAYER_KINDS.contains(subtype)) {
            return tables.resolve(layerRel(subtype, name));
        }
        String dir = BI_FOLDERS.get(subtype);
        if (dir == null) {
            throw new DrishtiException(ErrorCode.ARTIFACT_INVALID, "a BI file is a table, model, report, board, notebook or python, not '" + subtype + "'");
        }
        if (name == null || !BI_NAME.matcher(name).matches()) {
            throw new DrishtiException(ErrorCode.ARTIFACT_INVALID, "'" + name + "' is not a BI file name (letters, digits, hyphen, underscore)");
        }
        return bi.resolve(dir).resolve(name + "." + subtype + ".yaml");
    }

    /** The path an archive records: relative to the BI folder ({@code reports/x.report.yaml}) or to the table layer's ({@code bi/x.table.yaml}). */
    public String biRel(String subtype, String name) {
        return LAYER_KINDS.contains(subtype) ? layerRel(subtype, name) : BI_FOLDERS.get(subtype) + "/" + name + "." + subtype + ".yaml";
    }

    /** The area an archive records an uploaded BI file under: {@code uploads-tables} for the table layer's kinds, {@code uploads-bi} for the rest. */
    public static String biArea(String subtype) {
        return LAYER_KINDS.contains(subtype) ? "uploads-tables" : "uploads-bi";
    }

    /** The key the BI folder reads a file under ({@code reports/x.report.yaml}, {@code tables/bi/x.table.yaml}), which its problems carry. */
    public String biKey(String subtype, String name) {
        return LAYER_KINDS.contains(subtype) ? "tables/" + layerRel(subtype, name) : biRel(subtype, name);
    }

    private String layerRel(String subtype, String name) {
        if ("table".equals(subtype)) {
            Matcher m = name == null ? null : TABLE_NAME.matcher(name);
            if (m == null || !m.matches()) {
                throw new DrishtiException(ErrorCode.ARTIFACT_INVALID, "'" + name + "' is not a table name (<domain>.<name>: lower case, letters, digits and underscores)");
            }
            return m.group(1) + "/" + m.group(2) + ".table.yaml";
        }
        Matcher m = name == null ? null : MODEL_NAME.matcher(name);
        if (m == null || !m.matches()) {
            throw new DrishtiException(ErrorCode.ARTIFACT_INVALID, "'" + name + "' is not a model name (lower case, letters, digits, underscores, hyphens; a domain before a dot)");
        }
        String file = m.group(2) + ".model.yaml";
        if (m.group(1) != null) {
            return m.group(1) + "/" + file;
        }
        if (Files.isDirectory(tables)) {
            try (var s = Files.list(tables)) {
                for (Path d : s.filter(Files::isDirectory).sorted().toList()) {
                    if (Files.isRegularFile(d.resolve(file))) {
                        return d.getFileName() + "/" + file;
                    }
                }
            } catch (IOException e) {
                // an unreadable folder holds nothing: the default domain is used
            }
        }
        return DEFAULT_DOMAIN + "/" + file;
    }

    /**
     * Resolves a path recorded in an archive back under its area, refusing anything that would leave it. Only Drishti's own areas
     * ({@code installed}, {@code uploads-bi}, {@code uploads-tables}) can be restored into: an operator's folder is never written.
     */
    public Path resolve(String area, String rel) {
        Path root = switch (area) {
            case "installed" -> installed;
            case "uploads-bi" -> uploadsBi;
            case "uploads-tables" -> uploadsTables;
            default -> throw new DrishtiException(ErrorCode.ARTIFACT_INVALID, "unknown area '" + area + "' in the archive record");
        };
        if (root == null) {
            throw new DrishtiException(ErrorCode.ARTIFACT_INVALID, "area '" + area + "' has no folder");
        }
        Path p = root.resolve(rel).normalize();
        if (!p.startsWith(root) || p.equals(root)) {
            throw new DrishtiException(ErrorCode.ARTIFACT_INVALID, "the archive record points outside " + area + ": " + rel);
        }
        return p;
    }
}
