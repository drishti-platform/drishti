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
package com.ash.drishtiplatform.framework.common.resolution;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.common.resolution.PackResolver.Layer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The module resources' tie rule (KERNEL_AND_MODULES.md 18.3, i9e phase 0 decision Q2): names unique across layers, the shipped file read
 * and the site's copy reported; the engine files merged key over key in the order module default, site; a module that is off brings
 * nothing; the upgrade report says identical or different.
 */
@Tag("kernel")
class ModuleResourcesTest {

    @TempDir
    Path tmp;

    private Path write(Path p, String text) throws IOException {
        Files.createDirectories(p.getParent());
        Files.writeString(p, text);
        return p;
    }

    private ConfigResolution resolve(Predicate active) {
        Path config = tmp.resolve("config");
        Path site = config.resolve("packs");
        ModuleHomes homes = ModuleHomes.of(List.of(ModuleHomes.development(tmp.resolve("modules/banking").toAbsolutePath()),
                ModuleHomes.development(tmp.resolve("modules/sample").toAbsolutePath())));
        return ConfigResolution.build(new ResolutionSettings(site, site.resolve("none"), site.resolve("core"), tmp.resolve("modules"), List.of(), homes,
                ModuleResources.dirsOf(config)), active::on);
    }

    interface Predicate {
        boolean on(String id);
    }

    private void modules() throws IOException {
        write(tmp.resolve("modules/banking/module.yaml"), "id: banking\nversion: 1.0.0\n");
        write(tmp.resolve("modules/sample/module.yaml"), "id: sample\nversion: 0.1.0\n");
    }

    @Test
    void aSiteCopyOfAModuleFileIsNotReadAndIsReportedWithBothPaths() throws IOException {
        modules();
        Path shipped = write(tmp.resolve("modules/banking/lenses/risk.yaml"), "lens: risk\n");
        Path same = write(tmp.resolve("config/lenses/banking/risk.yaml"), "lens: risk\n");
        Path edited = write(tmp.resolve("modules/banking/lenses/trading.yaml"), "lens: trading\n");
        Path editedSite = write(tmp.resolve("config/lenses/banking/trading.yaml"), "lens: trading\ntitle: ours\n");
        Path added = write(tmp.resolve("config/lenses/site/ours.yaml"), "lens: ours\n");
        ConfigResolution r = resolve(id -> true);
        ModuleResources.Result res = r.resources();
        assertThat(res.find("lenses", "risk.yaml")).get().satisfies(l -> {
            assertThat(l.layer()).isEqualTo(Layer.MODULE);
            assertThat(l.module()).isEqualTo("banking");
            assertThat(l.path()).isEqualTo(shipped.toAbsolutePath().normalize());
        });
        assertThat(res.find("lenses", "ours.yaml")).get().extracting(ModuleResources.Located::layer).isEqualTo(Layer.SITE);
        assertThat(res.all("lenses")).extracting(ModuleResources.Located::name).containsExactly("ours.yaml", "risk.yaml", "trading.yaml");
        assertThat(r.problems()).anySatisfy(p -> assertThat(p).startsWith("DRS-1044").contains(same.toAbsolutePath().normalize().toString())
                .contains(shipped.toAbsolutePath().normalize().toString()).contains("override folder as banking/lenses/risk.yaml"));
        assertThat(res.why("lenses", "risk.yaml")).contains("module:banking").contains("not read (DRS-1044)");
        assertThat(res.upgrade()).containsExactlyInAnyOrder(
                same.toAbsolutePath().normalize() + ": identical: safe to delete (the module banking ships it at " + shipped.toAbsolutePath().normalize() + ")",
                editedSite.toAbsolutePath().normalize() + ": different: move to the override folder as banking/lenses/trading.yaml (drishti.overrides.dir), "
                        + "then delete it; the module's " + edited.toAbsolutePath().normalize() + " is read until then");
        assertThat(added).exists();
    }

    @Test
    void aModuleThatIsOffBringsNothingAndItsNamesAreListedOff() throws IOException {
        modules();
        write(tmp.resolve("modules/sample/feeds/reference.yaml"), "title: Reference\n");
        write(tmp.resolve("modules/sample/feeds/reference.md"), "# Reference\n");
        ModuleResources.Result res = resolve(id -> !id.equals("sample")).resources();
        assertThat(res.all("feeds")).isEmpty();
        assertThat(res.off().get("feeds")).containsEntry("reference.yaml", "sample").containsEntry("reference.md", "sample");
        assertThat(res.why("feeds", "reference.yaml")).endsWith("its module sample is off");
        assertThat(resolve(id -> true).resources().find("feeds", "reference.yaml")).isPresent();
    }

    @Test
    void engineFilesMergeModuleDefaultThenSite() throws IOException {
        modules();
        Path dflt = write(tmp.resolve("modules/banking/engines/var.yaml"), "drishti:\n  engines:\n    var:\n      enabled: true\n");
        Path site = write(tmp.resolve("config/engines/var.yaml"), "drishti:\n  engines:\n    var:\n      enabled: false\n");
        write(tmp.resolve("config/engines/pivot.yaml"), "drishti: {}\n");
        ConfigResolution r = resolve(id -> true);
        assertThat(r.resources().layers("engines", "var.yaml")).extracting(ModuleResources.Located::path)
                .containsExactly(dflt.toAbsolutePath().normalize(), site.toAbsolutePath().normalize());
        assertThat(r.resources().find("engines", "var.yaml")).get().extracting(ModuleResources.Located::layer).isEqualTo(Layer.SITE);
        assertThat(r.resources().clashes()).isEmpty();
        assertThat(r.problems()).isEmpty();
        assertThat(r.resources().upgrade()).isEmpty();
    }

    @Test
    void theSameNameTwiceInOneLayerIsReadFromNeither() throws IOException {
        modules();
        write(tmp.resolve("modules/banking/homes/trader.home.yaml"), "home: trader\n");
        write(tmp.resolve("modules/sample/homes/trader.home.yaml"), "home: trader\n");
        write(tmp.resolve("config/homes/a/x.panels.yaml"), "panels: {}\n");
        write(tmp.resolve("config/homes/b/x.panels.yaml"), "panels: {}\n");
        ConfigResolution r = resolve(id -> true);
        assertThat(r.resources().all("homes")).isEmpty();
        assertThat(r.problems()).filteredOn(p -> p.contains("in two places")).hasSize(2);
    }

    @Test
    void eachKindReadsOnlyItsOwnFilesAtItsDepth() throws IOException {
        modules();
        write(tmp.resolve("config/feeds/deep/nested.yaml"), "x: 1\n");        // feeds: only the folder's own files
        write(tmp.resolve("config/feeds/world.yaml"), "x: 1\n");
        write(tmp.resolve("config/rupaka/README.md"), "# BI\n");
        write(tmp.resolve("config/rupaka/reports/banking/desk.report.yaml"), "x: 1\n");
        write(tmp.resolve("config/rupaka/reports/wrong.python.yaml"), "x: 1\n");
        write(tmp.resolve("modules/banking/tables/trades.table.yaml"), "x: 1\n");
        write(tmp.resolve("modules/banking/rupaka/reports/wall.report.yaml"), "x: 1\n");
        ModuleResources.Result res = resolve(id -> true).resources();
        assertThat(res.all("feeds")).extracting(ModuleResources.Located::rel).containsExactly("world.yaml");
        assertThat(res.all("rupaka")).extracting(ModuleResources.Located::rel).containsExactly("reports/banking/desk.report.yaml", "reports/wall.report.yaml");
        assertThat(res.all("tables")).extracting(ModuleResources.Located::origin).containsExactly("module:banking");
    }

    @Test
    void theKindsAreTheLayoutFilesList() {
        assertThat(ModuleResources.names()).containsExactly("lenses", "homes", "feeds", "tables", "rupaka", "reports", "lakes", "engines", "acceptance");
        assertThat(ModuleLayout.CONTENT).contains("homes", "reports", "lenses", "engines", "lakes", "rupaka", "tables", "feeds");
        assertThat(ModuleResources.KINDS).allSatisfy(k -> assertThat(ModuleLayout.CONTENT).contains(k.module().split("/")[0]));
        assertThat(ModuleResources.kind("engines")).get().extracting(ModuleResources.Kind::rule).isEqualTo(ModuleResources.Rule.MERGE);
    }

    @Test
    void aSeparateSiteFolderAndTheReleaseFolderAreTwoLayers() throws IOException {
        Path release = tmp.resolve("release/config");
        Path siteDir = tmp.resolve("etc/drishti");
        Map<String, ModuleResources.Dirs> dirs = ModuleResources.dirs(k -> switch (k) {
            case "drishti.config.dir" -> release.toString();
            case "drishti.site.dir" -> siteDir.toString();
            default -> null;
        });
        assertThat(dirs.get("tables")).isEqualTo(new ModuleResources.Dirs(siteDir.resolve("tables").toAbsolutePath().normalize(),
                release.resolve("tables").toAbsolutePath().normalize()));
        assertThat(dirs.get("lenses").site()).isEqualTo(release.resolve("lenses").toAbsolutePath().normalize());   // the readers' one folder today
        assertThat(dirs.get("engines").site()).isEqualTo(siteDir.resolve("engines").toAbsolutePath().normalize());
        write(release.resolve("tables/core/a.table.yaml"), "x: 1\n");
        write(siteDir.resolve("tables/core/a.table.yaml"), "x: 2\n");
        ModuleResources.Result res = ModuleResources.resolve(dirs, Map.of(), id -> true);
        assertThat(res.find("tables", "a.table.yaml")).get().extracting(ModuleResources.Located::layer).isEqualTo(Layer.KERNEL);
        assertThat(res.upgrade()).singleElement().asString().contains("different: the release's");
    }
}
