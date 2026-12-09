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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.kernel.api.services.InlineRequest;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

/** The runtime end to end with a module built in the test: load, list, route, unload with the leak check; and every refusal. */
@Tag("kernel")
class ModuleRuntimeTest {

    @TempDir
    Path tmp;

    private Path modules() {
        return tmp.resolve("modules");
    }

    private ModuleRuntime runtime(KernelFacts facts, List<String> events) {
        ModuleHost host = new ModuleHost() {
            @Override
            public void event(String name, String module) {
                events.add(name + " " + module);
            }
        };
        return new ModuleRuntime(facts, null, ModuleRuntime.class.getClassLoader(), host);
    }

    /** The module folders {@code modules/<id>/<version>/} the test modules were installed into, as discovery takes them. */
    private List<Path> dirs() {
        List<Path> out = new ArrayList<>();
        if (!Files.isDirectory(modules())) {
            return out;
        }
        try (java.util.stream.Stream<Path> ids = Files.list(modules()).sorted()) {
            for (Path id : ids.toList()) {
                try (java.util.stream.Stream<Path> versions = Files.list(id).sorted()) {
                    versions.filter(v -> Files.isRegularFile(v.resolve("module.yaml"))).forEach(out::add);
                }
            }
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        return out;
    }

    private ModuleHealth only(ModuleRuntime rt, String id) {
        return rt.health(id).orElseThrow();
    }

    @Test
    void noModulesChangesNothing() throws Exception {
        ModuleRuntime rt = runtime(KernelFacts.ofKernel(), new ArrayList<>());
        assertThat(rt.start(List.of(tmp.resolve("absent")), id -> true)).isEmpty();
        Files.createDirectories(modules());
        assertThat(rt.start(dirs(), id -> true)).isEmpty();
        assertThat(rt.routes().snapshot().routes()).isEmpty();
        rt.close();
    }

    @Test
    void loadRouteUnloadLeakFree() throws Exception {
        new TestModule("hello").install(tmp, modules());
        List<String> events = new ArrayList<>();
        try (AnnotationConfigApplicationContext kernel = new AnnotationConfigApplicationContext()) {
            kernel.refresh();
            ModuleRuntime rt = new ModuleRuntime(KernelFacts.ofKernel(), kernel, ModuleRuntime.class.getClassLoader(), new ModuleHost() {
                @Override
                public void event(String name, String module) {
                    events.add(name + " " + module);
                }
            });
            List<ModuleHealth> rows = rt.start(dirs(), id -> true);
            assertThat(rows).extracting(ModuleHealth::state).containsExactly(ModuleHealth.State.LOADED);
            assertThat(only(rt, "hello").notes()).anyMatch(n -> n.startsWith("unsigned"));
            assertThat(events).containsExactly("module.started hello");

            boolean[] withdrawn = {false};
            inspect(rt, kernel, withdrawn);
            ModuleRuntime.UnloadReport r = rt.unload("hello", true);
            assertThat(r.failures()).isEmpty();
            assertThat(r.leakFree()).isTrue();
            assertThat(r.steps()).hasSize(7);
            assertThat(withdrawn[0]).isTrue();
            assertThat(rt.contributions().of("hello")).isEmpty();
            assertThat(rt.loaded("hello")).isEmpty();
            assertThat(rt.routes().lookup("/m/hello/greet/world").orElseThrow().status()).isEqualTo(404);
            assertThat(rt.routes().lookup("/api/v1/hello/x").orElseThrow().status()).isEqualTo(404);
            assertThat(only(rt, "hello").state()).isEqualTo(ModuleHealth.State.OFF);
            assertThat(events).containsExactly("module.started hello", "module.leaving hello", "module.stopped hello");
        }
    }

    /** Looks at the loaded module in a frame of its own, so nothing of the module stays reachable from the test once it returns. */
    private static void inspect(ModuleRuntime rt, AnnotationConfigApplicationContext kernel, boolean[] withdrawn) throws Exception {
        // the class loader: own classes, the kernel API shared, kernel internals hidden
        LoadedModule m = rt.loaded("hello").orElseThrow();
        assertThat(m.context().getParent()).isSameAs(kernel);
        assertThat(m.context().getBean("greeting")).isEqualTo("hello from hello");
        assertThat(m.context().getBean(InlineRequest.class).view()).containsEntry("id", "hello");      // one InlineRequest class: the kernel's
        assertThat(((Supplier<?>) m.context().getBean("greeter")).get()).isEqualTo("greeter of hello");
        assertThat(m.loader().loadClass("test.hello.Greeter").getClassLoader()).isSameAs(m.loader());
        assertThatThrownBy(() -> m.loader().loadClass(ModuleRuntime.class.getName())).isInstanceOf(ClassNotFoundException.class);
        assertThat(m.loader().loadClass("java.util.List")).isSameAs(List.class);

        // the live route table
        RouteTable.Match page = rt.routes().lookup("/m/hello/greet/world?x=1").orElseThrow();
        assertThat(page.status()).isEqualTo(200);
        assertThat(page.params()).containsEntry("name", "world");
        assertThat(page.route().function()).isEqualTo("HELLO");
        assertThat(rt.routes().lookup("/hello-short").orElseThrow().route().id()).isEqualTo("greet");
        assertThat(rt.routes().lookup("/m/hello/old").orElseThrow().status()).isEqualTo(308);
        assertThat(rt.routes().lookup("/api/v1/hello/var/desk").orElseThrow().params()).containsEntry("rest", "var/desk");
        assertThat(rt.routes().lookup("/m/other/x")).isEmpty();

        // a host contribution from the module's loader, withdrawn at step 4
        rt.contributions().add("hello", Contributions.Surface.SPI, "greeter", m.loader(), () -> withdrawn[0] = true);
        assertThat(rt.contributions().byLoader(m.loader())).hasSize(1);
    }

    @Test
    void aModuleWithNoPartPlacedHereIsNotLoaded() throws Exception {
        new TestModule("hello").install(tmp, modules());
        try (AnnotationConfigApplicationContext kernel = new AnnotationConfigApplicationContext()) {
            kernel.refresh();
            ModuleRuntime rt = new ModuleRuntime(KernelFacts.ofKernel(), kernel, ModuleRuntime.class.getClassLoader(), new ModuleHost() {
                @Override
                public boolean placedHere(DmodManifest manifest) {
                    return false;
                }
            });
            List<ModuleHealth> rows = rt.start(dirs(), id -> true);
            assertThat(rows).singleElement().satisfies(h -> {
                assertThat(h.state()).isEqualTo(ModuleHealth.State.NOT_PLACED);
                assertThat(h.reason()).contains("placement.yaml");
            });
            assertThat(rt.loaded("hello")).isEmpty();
            rt.close();
        }
    }

    @Test
    void theGuardFailsAndRecoversALoadedModuleOnly() {
        new TestModule("hello").install(tmp, modules());
        ModuleRuntime rt = runtime(KernelFacts.ofKernel(), new ArrayList<>());
        rt.start(dirs(), id -> true);
        List<String> notes = only(rt, "hello").notes();
        rt.failed("hello", "w");
        ModuleHealth h = only(rt, "hello");
        assertThat(h.state()).isEqualTo(ModuleHealth.State.FAILED);
        assertThat(h.check()).isEqualTo("GUARD");
        assertThat(h.reason()).isEqualTo("w");
        assertThat(h.notes()).isEqualTo(notes);
        rt.failed("hello", "w2");
        assertThat(only(rt, "hello").reason()).isEqualTo("w2");
        rt.recovered("hello");
        assertThat(only(rt, "hello").state()).isEqualTo(ModuleHealth.State.LOADED);
        assertThat(only(rt, "hello").reason()).isNull();
        rt.failed("unknown", "w");
        assertThat(rt.health("unknown")).isEmpty();
        rt.unload("hello", true);
        rt.failed("hello", "w");
        assertThat(only(rt, "hello").state()).isEqualTo(ModuleHealth.State.OFF);
        rt.close();
    }

    /**
     * i9f MM06 review U2, U3 and U4: a hot unload whose leak check runs later answers at once with the check pending (the caller runs it with
     * no lock held); a leaked loader names the live thread that holds it; a JVM that ignores {@code System.gc()} gives no verdict (no strike);
     * forgetting a module tells the host {@code module.removed} (placement forgets it).
     */
    @Test
    void theLeakCheckRunsAfterTheUnloadAndNamesWhatHoldsTheLoader() throws Exception {
        new TestModule("hello").install(tmp, modules());
        List<String> events = new ArrayList<>();
        ModuleRuntime rt = runtime(KernelFacts.ofKernel(), events);
        rt.start(dirs(), id -> true);
        ClassLoader held = rt.loaded("hello").orElseThrow().loader();
        Thread holder = Thread.ofPlatform().daemon(true).name("left-behind").unstarted(() -> {
            try {
                Thread.sleep(60_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        holder.setContextClassLoader(held);
        holder.start();
        try {
            long t0 = System.nanoTime();
            ModuleRuntime.UnloadReport r = rt.unloadLater("hello");
            assertThat(java.time.Duration.ofNanos(System.nanoTime() - t0)).as("no collection was asked under the runtime's monitor")
                    .isLessThan(java.time.Duration.ofSeconds(5));
            assertThat(r.leakFree()).as("not checked yet").isNull();
            assertThat(r.pending()).isNotNull();
            assertThat(r.steps()).anyMatch(s -> s.contains("runs after the change"));
            held = null;
            assertThat(r.pending().verdict(3)).as("a thread still holds it").isFalse();
            assertThat(r.pending().words()).contains("held by thread 'left-behind' (its context class loader)");
            assertThat(new LeakCheck("x", getClass().getClassLoader(), () -> true).verdict(3)).as("System.gc() disabled: not checked").isNull();
        } finally {
            holder.interrupt();
            holder.join(10_000);
        }
        rt.forget("hello");
        assertThat(events).contains("module.removed hello");
        rt.close();
    }

    @Test
    void loadAndUnloadManyTimesWithoutLeaking() {
        new TestModule("hello").install(tmp, modules());
        ModuleRuntime rt = runtime(KernelFacts.ofKernel(), new ArrayList<>());
        rt.start(dirs(), id -> true);
        for (int i = 0; i < 5; i++) {
            ModuleRuntime.UnloadReport r = rt.unload("hello", true);
            assertThat(r.leakFree()).as("round " + i).isTrue();
            assertThat(rt.routes().lookup("/m/hello/greet/a").orElseThrow().status()).isEqualTo(404);
            rt.start(dirs(), id -> true);
            assertThat(rt.routes().lookup("/m/hello/greet/a").orElseThrow().status()).isEqualTo(200);
        }
        rt.close();
    }

    @Test
    void contentOnlyModuleAndDependencyOrder() {
        TestModule base = new TestModule("base");
        base.java = false;
        base.install(tmp, modules());
        TestModule app = new TestModule("app");
        app.requires = "base: \">=1.0 <2.0\"";
        app.functions = "[{word: APP}]";
        app.install(tmp, modules());
        List<String> events = new ArrayList<>();
        ModuleRuntime rt = runtime(KernelFacts.ofKernel(), events);
        rt.start(dirs(), id -> true);
        assertThat(events).containsExactly("module.started base", "module.started app");
        assertThat(rt.loaded("base").orElseThrow().loader()).isNull();
        assertThatThrownBy(() -> rt.unload("base", true)).hasMessageContaining("required by app 1.0.0");
        rt.close();
        assertThat(rt.health()).allMatch(h -> h.state() == ModuleHealth.State.OFF);
    }

    @Test
    void switchedOffIsNotARefusal() {
        new TestModule("hello").install(tmp, modules());
        ModuleRuntime rt = runtime(KernelFacts.ofKernel(), new ArrayList<>());
        rt.start(dirs(), id -> false);
        assertThat(only(rt, "hello").state()).isEqualTo(ModuleHealth.State.OFF);
        assertThat(rt.routes().lookup("/m/hello/greet/a")).isEmpty();
    }

    // ---- refusals: each leaves the module absent, with plain words

    private ModuleHealth refused(KernelFacts facts, String id) {
        ModuleRuntime rt = runtime(facts, new ArrayList<>());
        rt.start(dirs(), x -> true);
        ModuleHealth h = only(rt, id);
        assertThat(h.state()).as(h.line()).isEqualTo(ModuleHealth.State.REFUSED);
        assertThat(rt.loaded(id)).isEmpty();
        assertThat(rt.routes().snapshot().of(id)).isEmpty();
        return h;
    }

    @Test
    void refusesAChangedFile() throws Exception {
        Path dir = new TestModule("hello").install(tmp, modules());
        Files.writeString(dir.resolve("data/needs.yaml"), "needs: []\n");
        ModuleHealth h = refused(KernelFacts.ofKernel(), "hello");
        assertThat(h.check()).isEqualTo("V2");
        assertThat(h.reason()).contains("file data/needs.yaml changed");
    }

    @Test
    void refusesAFileNotInTheHashList() throws Exception {
        Path dir = new TestModule("hello").install(tmp, modules());
        Files.writeString(dir.resolve("extra.txt"), "x");
        assertThat(refused(KernelFacts.ofKernel(), "hello").reason()).contains("extra.txt is not in the hash list");
    }

    @Test
    void refusesAnExecutable() {
        TestModule t = new TestModule("hello");
        t.extraFiles.put("python/tool.exe", "MZ");
        t.install(tmp, modules());
        assertThat(refused(KernelFacts.ofKernel(), "hello").reason()).contains("python/tool.exe is an executable");
    }

    @Test
    void refusesADeclaredCommandLineFileThePackageDoesNotHold() {
        TestModule t = new TestModule("hello");
        t.extraManifest = "cli: [cli/hellocli.py]\n";
        t.install(tmp, modules());
        ModuleHealth h = refused(KernelFacts.ofKernel(), "hello");
        assertThat(h.check()).isEqualTo("V2");
        assertThat(h.reason()).contains("cli names cli/hellocli.py, which is not a .py file under cli/");
    }

    @Test
    void acceptsADeclaredCommandLineFileThePackageHolds() {
        TestModule t = new TestModule("hello");
        t.extraManifest = "cli: [cli/hellocli.py]\n";
        t.extraFiles.put("cli/hellocli.py", "def register(groups, srv, ctx):\n    pass\n");
        t.install(tmp, modules());
        ModuleRuntime rt = runtime(KernelFacts.ofKernel(), new ArrayList<>());
        rt.start(dirs(), x -> true);
        assertThat(only(rt, "hello").state()).isEqualTo(ModuleHealth.State.LOADED);
    }

    @Test
    void refusesBundledKernelApiClasses() {
        TestModule t = new TestModule("hello");
        t.extraJarClasses.put("com/ash/drishtiplatform/api/kernel/api/Fake.java", "package com.ash.drishtiplatform.api.kernel.api; public class Fake {}");
        t.install(tmp, modules());
        assertThat(refused(KernelFacts.ofKernel(), "hello").reason()).contains("bundles kernel API classes");
    }

    @Test
    void refusesTheWrongKernelRange() {
        TestModule t = new TestModule("hello");
        t.kernel = ">=2.0";
        t.install(tmp, modules());
        ModuleHealth h = refused(KernelFacts.ofKernel(), "hello");
        assertThat(h.check()).isEqualTo("V3");
        assertThat(h.reason()).contains("built for kernel API >=2.0; this kernel has " + KernelFacts.kernelApiVersion());
    }

    @Test
    void refusesMissingAndRefusedDependenciesAndCycles() {
        TestModule a = new TestModule("a");
        a.requires = "b: \">=1.0\"";
        a.functions = "[{word: AA}]";
        a.install(tmp, modules());
        TestModule b = new TestModule("b");
        b.requires = "a: \">=1.0\"";
        b.functions = "[{word: BB}]";
        b.install(tmp, modules());
        TestModule c = new TestModule("c");
        c.requires = "nowhere: \">=1.2\"";
        c.functions = "[{word: CC}]";
        c.install(tmp, modules());
        TestModule d = new TestModule("d");
        d.requires = "c: \"*\"";
        d.functions = "[{word: DD}]";
        d.install(tmp, modules());
        ModuleRuntime rt = runtime(KernelFacts.ofKernel(), new ArrayList<>());
        rt.start(dirs(), x -> true);
        assertThat(only(rt, "a").reason()).contains("cycle");
        assertThat(only(rt, "b").reason()).contains("cycle");
        assertThat(only(rt, "c").reason()).contains("needs nowhere >=1.2; it is not installed");
        assertThat(only(rt, "d").reason()).contains("requires c, which is refused");
        assertThat(rt.health()).allMatch(h -> h.state() == ModuleHealth.State.REFUSED && "V4".equals(h.check()));
    }

    @Test
    void refusesAnUnlicensedModule() {
        new TestModule("hello").install(tmp, modules());
        ModuleHealth h = refused(KernelFacts.ofKernel().withLicence(f -> false), "hello");
        assertThat(h.reason()).contains("the licence does not include hello");
    }

    @Test
    void refusesAClaimClashAndAReservedAlias() {
        TestModule one = new TestModule("one");
        one.functions = "[{word: SAME}]";
        one.install(tmp, modules());
        TestModule two = new TestModule("two");
        two.functions = "[{word: SAME}]";
        two.install(tmp, modules());
        TestModule three = new TestModule("three");
        three.functions = "[{word: THREE}]";
        three.alias = "/admin/x";
        three.install(tmp, modules());
        ModuleRuntime rt = runtime(KernelFacts.ofKernel(), new ArrayList<>());
        rt.start(dirs(), x -> true);
        assertThat(only(rt, "one").state()).isEqualTo(ModuleHealth.State.LOADED);
        assertThat(only(rt, "two").reason()).contains("function SAME is claimed by one");
        assertThat(only(rt, "three").reason()).contains("alias /admin/x is a reserved name");
        rt.close();
    }

    @Test
    void refusesAnUnreadableManifestAndUnknownFields() {
        TestModule t = new TestModule("hello");
        t.extraManifest = "colour: blue\n";
        t.install(tmp, modules());
        ModuleHealth h = refused(KernelFacts.ofKernel(), "hello");
        assertThat(h.check()).isEqualTo("V1");
        assertThat(h.reason()).contains("unknown field `colour`");
    }

    @Test
    void refusesUnsatisfiableNeedsAndOverBudgetWhenStrict() {
        new TestModule("hello").install(tmp, modules());
        assertThat(refused(KernelFacts.ofKernel().withKnownKinds(Set.of("trade")), "hello").reason())
                .contains("needs kind greeting, which no module or the kernel provides");
        assertThat(refused(KernelFacts.ofKernel().withBudget(32, true), "hello").reason()).contains("needs 64 MB; 32 MB");
        ModuleRuntime warned = runtime(KernelFacts.ofKernel().withBudget(32, false), new ArrayList<>());
        warned.start(dirs(), x -> true);
        assertThat(only(warned, "hello").notes()).anyMatch(n -> n.startsWith("warning:"));
        warned.close();
    }

    @Test
    void refusesAModuleWhoseClassesDoNotLoad() {
        TestModule t = new TestModule("hello");
        t.spring = "test.hello.Missing";
        t.install(tmp, modules());
        ModuleHealth h = refused(KernelFacts.ofKernel(), "hello");
        assertThat(h.check()).isEqualTo("START");
        assertThat(h.reason()).contains("did not start: class test.hello.Missing");
        assertThatThrownBy(() -> DmodManifest.read(new java.io.ByteArrayInputStream("format: 2\n".getBytes()), "x"))
                .hasMessageContaining("`format` must be 1");
    }

    @Test
    void unpackRefusesAPathLeavingTheFolder() throws Exception {
        Path evil = tmp.resolve("evil.dmod");
        try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(Files.newOutputStream(evil))) {
            z.putNextEntry(new java.util.zip.ZipEntry("../outside.txt"));
            z.write(1);
            z.closeEntry();
        }
        assertThatThrownBy(() -> Dmod.unpack(evil, tmp.resolve("in"))).hasMessageContaining("leaves the module folder");
        assertThat(tmp.resolve("outside.txt")).doesNotExist();
    }

    @Test
    void versionRangesAndRouteTemplates() {
        assertThat(VersionRange.parse(">=1.0 <2.0").contains("1.10.3")).isTrue();
        assertThat(VersionRange.parse(">=1.0 <2.0").contains("2.0")).isFalse();
        assertThat(VersionRange.parse("1.4").contains("1.4.0")).isTrue();
        assertThat(VersionRange.parse("*").contains("0.0.1")).isTrue();
        assertThatThrownBy(() -> VersionRange.parse(">=x")).isInstanceOf(IllegalArgumentException.class);
        assertThat(RouteTable.match("/var/{scope...}", "/var")).containsEntry("scope", "");
        assertThat(RouteTable.match("/var/{scope...}", "/var/desk/rates")).containsEntry("scope", "desk/rates");
        assertThat(RouteTable.match("/v/{c}", "/v")).isNull();
        assertThat(RouteTable.match("/v/{c}", "/v/a/b")).isNull();
    }
}
