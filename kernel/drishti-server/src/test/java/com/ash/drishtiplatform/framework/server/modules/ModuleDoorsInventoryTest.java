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
package com.ash.drishtiplatform.framework.server.modules;

import com.ash.drishtiplatform.framework.server.ServerSources;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.common.resolution.SwitchSnapshot;
import com.ash.drishtiplatform.framework.engine.command.Suggestion;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.identity.PreferenceStore;
import com.ash.drishtiplatform.framework.identity.RoleDefinition;
import com.ash.drishtiplatform.framework.identity.SwitchLedger;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.module.runtime.ModuleCandidate;
import com.ash.drishtiplatform.framework.module.runtime.ModuleRuntime;
import com.ash.drishtiplatform.framework.module.runtime.ModuleWord;
import com.ash.drishtiplatform.framework.registry.AccessRegistry;
import com.ash.drishtiplatform.framework.registry.EmbeddedAccessRegistry;
import com.ash.drishtiplatform.framework.registry.Subject;
import com.ash.drishtiplatform.framework.registry.YamlAccessStore;
import com.ash.drishtiplatform.framework.server.genui.GenUiVisibility;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.security.PackAccess;
import com.ash.drishtiplatform.framework.server.security.RoleCatalog;
import com.ash.drishtiplatform.framework.server.security.SecurityProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.env.MockEnvironment;

/**
 * The doors inventory of module entitlement (i9f module model, section 3.3; MM10 step 1, written before any door is wired).
 *
 * <p>Every door a module's content is reached through is listed in {@link Door}; each has a probe that asks it as a person who holds no
 * grant for the module (and as one who does, and as an administrator, so a door that refuses everyone fails too). A probe answers
 * {@code null} when the door held, else what leaked. Three guards keep the list true: every {@link Door} has a probe; every surface a
 * fixture module can contribute maps to a door (a new kind of surface fails here until it has one); every server class that asks the
 * registry about modules is classified as a door (with its probe) or as not one (with the reason), so a new asker fails here.
 */
@Tag("kernel")
class ModuleDoorsInventoryTest {

    /** The fixture module's id and what names it: none of what a person without the grant gets may contain the id. */
    static final String ID = "quasar";

    /** Every door of section 3.3. */
    enum Door {
        /** {@code /api/v1/<prefix>/} of the module, no function of it. */
        API_PREFIX,
        /** A function's API under the prefix. */
        API_FUNCTION,
        /** {@code /m/<id>/api/}, the module's own address for its API. */
        API_MODULE_PATH,
        /** A document the API makes ({@code .xlsx}). */
        EXPORT,
        /** An API call with a token of the person (the token's owner's roles). */
        TOKEN,
        /** An API call from an embedded application (the embed token carries its owner's roles). */
        EMBED,
        /** A kind of the module's packs: record, view, list, search. */
        KIND_OPEN,
        /** A view, a pivot, a BI query over the module's kinds ({@code requireOpen}). */
        VIEW_PIVOT_BI,
        /** The type-ahead's kinds. */
        TYPEAHEAD,
        /** A link to a record of the module's kinds, a key, a title cell: disabled with the reason, not followed. */
        LINK,
        /** A function word the person types (and the type-ahead of words). */
        WORD,
        /** A lens that needs the module. */
        LENS,
        /** {@code GET /api/v1/modules}, which the console builds its menus, switcher, search, Help, Home cards and asset gate from. */
        MODULES_LIST,
        /** {@code POST /api/v1/modules/word}: the word MODULE and MODULE &lt;id&gt;. */
        WORD_ENDPOINT,
        /** {@code GET /api/v1/modules/{id}/commands}. */
        COMMANDS_ENDPOINT,
        /** The GenUI and MCP tool lists, a fragment of the module's pack. */
        GENUI,
        /** A pack's console parts and files ({@code /api/v1/packs/{name}/console}, {@code /api/v1/me/console}) and the pack lists. */
        PACK_CONSOLE,
        /** The commands list ({@code FunctionsController}): a command is listed when its kind may be opened. */
        FUNCTIONS_LIST,
        /** A share or a mention of a record of the module's kinds: delivered only to people who can reach it. */
        SHARE_REACH,
        /** Schedules, alerts, monitors, live streams, reports: run as their owner, at run time, through the owner's viewer. */
        RUN_AS_OWNER,
        /** A Home that needs the module. */
        HOME,
        /** {@code /public/about}, {@code /public/modules/*}: they name what is installed, so they answer a service identity or a session only. */
        PUBLIC
    }

    /** The surfaces a module's manifest can contribute, each with the doors that reach it: a key not here is a surface without a door. */
    static final Map<String, List<Door>> SURFACES = Map.of(
            "packages", List.of(),                                          // code: reached only through the surfaces below
            "engines", List.of(Door.API_FUNCTION),                          // an engine runs behind its function's API
            "packs", List.of(Door.KIND_OPEN, Door.VIEW_PIVOT_BI, Door.TYPEAHEAD, Door.LINK, Door.GENUI, Door.PACK_CONSOLE, Door.FUNCTIONS_LIST, Door.SHARE_REACH,
                    Door.RUN_AS_OWNER),
            "connectors", List.of(Door.KIND_OPEN),                          // a connector's data is read as the kinds it feeds
            "api", List.of(Door.API_PREFIX, Door.API_MODULE_PATH, Door.EXPORT, Door.TOKEN, Door.EMBED),
            "functions", List.of(Door.WORD, Door.API_FUNCTION, Door.WORD_ENDPOINT, Door.COMMANDS_ENDPOINT));

    /**
     * Every file of the server that asks the registry about modules, and why that is a door (its probe) or not. A new asker is not here
     * until someone decides which.
     */
    static final Map<String, String> ASKERS = Map.ofEntries(
            Map.entry("modules/ModuleGateFilter.java", "door: API_PREFIX, API_FUNCTION, API_MODULE_PATH, EXPORT, TOKEN, EMBED"),
            Map.entry("modules/ModuleAdminController.java", "door: MODULES_LIST (and the admin API, which the administrator only holds)"),
            Map.entry("modules/ModuleWordController.java", "door: WORD_ENDPOINT, COMMANDS_ENDPOINT"),
            Map.entry("modules/ModuleActivation.java", "not a door: the effective set (entitled and active) the listing doors read; it never decides access"),
            Map.entry("modules/ModuleSetCoordinator.java", "not a door: the module set's add and remove, reached only through ModuleSetController (administrators, permission modules:install)"),
            Map.entry("genui/GenUiVisibility.java", "door: GENUI"),
            Map.entry("genui/GenUiConfiguration.java", "door: GENUI (the Access of the visibility)"),
            Map.entry("genui/GenUiAskCard.java", "door: GENUI (the card of the Ask loop reads the same visibility)"),
            Map.entry("security/CommandSwitches.java", "not a door: the administrator's function switches, asked by word"),
            Map.entry("modules/ModuleSwitchLedger.java", "not a door: carries the ledger's rows to the registry"),
            Map.entry("modules/RequiredModules.java", "not a door: the application's required modules, read by the entitlement and activation rules"),
            Map.entry("modules/ModuleConfiguration.java", "not a door: what loads at the start"),
            Map.entry("modules/ModuleHostConfiguration.java", "not a door: the module host's wiring"),
            Map.entry("engines/EngineConfiguration.java", "not a door: which engines start (their API is the API door)"),
            Map.entry("edition/EditionConfiguration.java", "not a door: which edition's parts start"),
            Map.entry("bindings/BindingsConfiguration.java", "not a door: the data needs of functions (the answer is the function's)"),
            Map.entry("placement/PlacementConfiguration.java", "not a door: where compute runs"),
            Map.entry("dataload/DataLoadConfiguration.java", "not a door: which packs load at the start"),
            Map.entry("sources/SourceSystemsWiring.java", "not a door: source systems switch with their module"),
            Map.entry("switches/SwitchesConfiguration.java", "not a door: wires the function switches"),
            Map.entry("lifecycle/ResolutionFollower.java", "not a door: follows the switch ledger at run time"),
            Map.entry("api/HealthController.java", "not a door: counts modules on, names none to a person"),
            Map.entry("api/PublicAboutController.java", "door: PUBLIC (module ids only to a service identity or a session)"),
            Map.entry("modules/ModulePublicController.java", "door: PUBLIC (/public/modules/* need the service identity or a session; /api/v1/net is the cluster's)"),
            Map.entry("api/SutraLibraryController.java", "door: GENUI (asks GenUiVisibility)"),
            Map.entry("console/ConsoleAnswers.java", "not a door: /api/v1/console/bootstrap is for the service identity only (requireService)"),
            Map.entry("doors/ModuleDoors.java", "not a door: the doors table (S15) lists each module's ways in for a person from the MODULE word's own answer (ModuleWordController.mineOf) and the Homes HomeController offers; it opens nothing and grants nothing"),
            Map.entry("home/HomeController.java", "door: HOME (a Home's modules through Entitlements.mayModule)"),
            Map.entry("home/HomeTables.java", "door: HOME (the launch bar offers a mnemonic only when the registry lets the person run it)"),
            Map.entry("home/HomeConfiguration.java", "not a door: hands the module registry to the Home tables"),
            Map.entry("security/Entitlements.java", "the decision's one caller in the server: mayOpen, mayReach, reachState, mayPack, mayModule, subject"),
            Map.entry("enginehost/ModuleEnginesCheck.java", "not a door: checks the engines a module brings at the start"),
            Map.entry("lifecycle/LifecycleConfiguration.java", "not a door: pack lifecycles follow module switches"),
            Map.entry("lifecycle/ModuleLifecycles.java", "not a door: pack lifecycles follow module switches"),
            Map.entry("modules/host/ModuleWiring.java", "not a door: wires a module's surfaces at load (its routes are the API doors)"),
            Map.entry("modules/ModuleClusterView.java", "not a door: Admin -> Modules (administrators only)"),
            Map.entry("modules/ModuleNode.java", "not a door: the node's module host"),
            Map.entry("modules/ModuleSets.java", "not a door: the node's module set service (add and remove), reached only through ModuleSetCoordinator"),
            Map.entry("modules/ModuleAccessRows.java", "not a door: the one writer of module access rows (Admin's Access tab and a hot add); it asks the registry for a grant's closure"),
            Map.entry("security/SecurityConfiguration.java", "not a door: hands the registry to Entitlements"),
            Map.entry("api/admin/AdminActionHandlers.java", "not a door: the module switch and access actions check a module id exists and name it in the summary; the change is ModuleAdminController's, an administrator's"),
            Map.entry("api/admin/AdminReadProviders.java", "not a door: the read kernel.modules lists Admin, Modules' switches to an administrator only (AdminOnly)"),
            Map.entry("genui/GenUiServiceConfiguration.java", "not a door: reads the notice kinds the installed modules' manifests declare; a notice reaches only its addressed people"));

    static final Principal ANALYST = new Principal("ann", List.of("analyst"));
    static final Principal OUTSIDER = new Principal("carl", List.of("contractor"));
    static final Principal ADMIN = new Principal("root", List.of("admin"));
    static final ObjectMapper JSON = new ObjectMapper();

    @TempDir
    Path dir;

    /** Everything a probe asks, built over one registry with the grant {@code quasar -> role analyst}. */
    final class Fixture {
        final EmbeddedAccessRegistry registry;
        final Entitlements entitlements;
        final PackAccess packs = mock(PackAccess.class);
        final ModuleConfiguration.Started started = new ModuleConfiguration.Started(Map.of(ID, true));

        Fixture() throws IOException {
            Path jar = dir.resolve("jar");
            write(jar.resolve(YamlAccessStore.MANIFEST), MANIFEST);
            write(jar.resolve(YamlAccessStore.LENSES), "lenses:\n  - {id: quasar-lens, title: Quasar lens, modules: [quasar]}\n");
            ClassLoader cl = new URLClassLoader(new URL[] {jar.toUri().toURL()}, null);
            registry = new EmbeddedAccessRegistry(new YamlAccessStore(dir.resolve("config/modules"), dir.resolve("config/access"), cl), id -> null,
                    Clock.fixed(Instant.parse("2026-12-06T12:00:00Z"), ZoneOffset.UTC));
            registry.liveGrants(() -> List.of(new SwitchSnapshot.Entry("module", ID, "role:analyst", true, "test", "root", 1, "n-1", null)));
            when(packs.ownerOf("QSRKIND")).thenReturn("quasar-pack");
            when(packs.ownedKinds()).thenReturn(Set.of("QSRKIND"));
            when(packs.kindAllowed(anyString(), anyString())).thenReturn(true);
            when(packs.isEnabled(anyString())).thenReturn(true);
            when(packs.kindAssigned(anyString(), anyString())).thenReturn(true);
            when(packs.effective(anyString())).thenReturn(Set.of("quasar-pack", "quasar-fragments"));
            RoleCatalog roles = mock(RoleCatalog.class);
            for (String r : List.of("analyst", "contractor", "admin")) {
                when(roles.find(r)).thenReturn(Optional.of(new RoleDefinition(r, "", List.of("*"), false, false, false, "admin".equals(r), false, false,
                        false, false, true, null, "")));
            }
            entitlements = entitlements(roles);
        }

        /** The one place the doors' collaborators are built (the wiring of the entitlement check changes only this). */
        Entitlements entitlements(RoleCatalog roles) {
            SecurityProperties props = new SecurityProperties(true, null, null, null, null, null, null, null, null, null, null, null, null);
            Entitlements e = new Entitlements(props, packs, roles);
            e.modules(registry);
            return e;
        }

        ModuleGateFilter gate() {
            return new ModuleGateFilter(registry, id -> true, () -> null, entitlements::subject, () -> null);
        }

        Subject subject(Principal p) {
            return entitlements.subject(p);
        }

        ModuleAdminController admin() {
            @SuppressWarnings("unchecked")
            ObjectProvider<SwitchLedger> ledger = mock(ObjectProvider.class);
            return new ModuleAdminController(registry, started, entitlements, mock(AuditLog.class), ledger);
        }

        ModuleWordController wordController() {
            ModuleNode node = mock(ModuleNode.class);
            when(node.runtime()).thenReturn(mock(ModuleRuntime.class));
            ModuleCandidate c = mock(ModuleCandidate.class);
            when(c.id()).thenReturn(ID);
            when(c.manifest()).thenReturn(mock(com.ash.drishtiplatform.framework.module.runtime.DmodManifest.class));
            when(c.words()).thenReturn(List.of("QSR"));
            when(node.runtime().candidate(ID)).thenReturn(Optional.of(c));
            return new ModuleWordController(node, registry, new ModuleActivation(registry, mock(PreferenceStore.class), new MockEnvironment(), entitlements, mock(AuditLog.class), null), entitlements);
        }

        GenUiVisibility visibility() throws Exception {
            var cfg = Class.forName("com.ash.drishtiplatform.framework.server.genui.GenUiConfiguration").getDeclaredConstructor();
            cfg.setAccessible(true);
            var m = Class.forName("com.ash.drishtiplatform.framework.server.genui.GenUiConfiguration").getDeclaredMethod("genUiVisibility", AccessRegistry.class,
                    PackAccess.class, Entitlements.class, ObjectProvider.class, com.ash.drishtiplatform.framework.rachana.LibraryProperties.class);
            m.setAccessible(true);
            return (GenUiVisibility) m.invoke(cfg.newInstance(), registry, packs, entitlements, mock(ObjectProvider.class),
                    com.ash.drishtiplatform.framework.rachana.LibraryProperties.defaults());
        }
    }

    static final String MANIFEST = """
            module:
              id: quasar
              domain: quasar
              title: Quasar Studio
              contributes:
                packages: [com.example.quasar]
                engines: [quasar-engine]
                packs: [quasar-pack, quasar-fragments]
                connectors: [quasar-feed]
                api: [/api/v1/quasar, /m/quasar/api]
                functions:
                  - {word: QSR, api: [/api/v1/quasar/run]}
            """;

    @FunctionalInterface
    interface Probe {
        /** Null when the door held; else what leaked. */
        String leak(Fixture f) throws Exception;
    }

    /** Door by door: the person without the grant is refused and says nothing of the module; the entitled person and the administrator are not. */
    Map<Door, Probe> probes() {
        Map<Door, Probe> p = new java.util.EnumMap<>(Door.class);
        p.put(Door.API_PREFIX, f -> api(f, "/api/v1/quasar/browse", OUTSIDER, ANALYST, ADMIN));
        p.put(Door.API_FUNCTION, f -> api(f, "/api/v1/quasar/run/now", OUTSIDER, ANALYST, ADMIN));
        p.put(Door.API_MODULE_PATH, f -> api(f, "/m/quasar/api/thing", OUTSIDER, ANALYST, ADMIN));
        p.put(Door.EXPORT, f -> api(f, "/api/v1/quasar/report.xlsx", OUTSIDER, ANALYST, ADMIN));
        p.put(Door.TOKEN, f -> api(f, "/api/v1/quasar/run/now", new Principal("carl", List.of("contractor")), ANALYST, ADMIN));
        p.put(Door.EMBED, f -> api(f, "/api/v1/quasar/run/now", new Principal("carl", List.of("contractor"), "an-app"),
                new Principal("ann", List.of("analyst"), "an-app"), ADMIN));
        p.put(Door.KIND_OPEN, f -> held(!f.entitlements.mayOpen(OUTSIDER, "QSRKIND"), "mayOpen of a kind of the module")
                + control(f.entitlements.mayOpen(ANALYST, "QSRKIND") && f.entitlements.mayOpen(ADMIN, "QSRKIND"), "mayOpen"));
        p.put(Door.VIEW_PIVOT_BI, f -> {
            try {
                f.entitlements.requireOpen(OUTSIDER, "QSRKIND");
                return "requireOpen let the person open a kind of the module";
            } catch (DrishtiException e) {
                f.entitlements.requireOpen(ANALYST, "QSRKIND");
                f.entitlements.requireOpen(ADMIN, "QSRKIND");
                return null;
            }
        });
        p.put(Door.TYPEAHEAD, f -> {
            List<Suggestion> in = List.of(new Suggestion("kind", "QSRKIND", "QSRKIND", "1", "a", "b", "c"));
            return held(f.entitlements.filter(OUTSIDER, in).isEmpty(), "the type-ahead's kinds")
                    + control(f.entitlements.filter(ANALYST, in).size() == 1, "the type-ahead");
        });
        p.put(Door.LINK, f -> {
            String src = source("security/Entitlements.java");
            return held(src.contains("mayOpenKind(p, i.link().kind())") && src.contains("mayOpenKind(p, k.link().kind())") && !f.entitlements.mayOpenKind(OUTSIDER, "QSRKIND"),
                    "a link to a kind of the module (restrict follows mayOpenKind)");
        });
        p.put(Door.WORD, f -> held(!f.registry.functionAllowed(f.subject(OUTSIDER), "QSR"), "functionAllowed of a word of the module")
                + control(f.registry.functionAllowed(f.subject(ANALYST), "QSR") && f.registry.functionAllowed(f.subject(ADMIN), "QSR"), "functionAllowed"));
        p.put(Door.LENS, f -> held(f.registry.lensesFor(f.subject(OUTSIDER)).isEmpty(), "a lens that needs the module")
                + control(f.registry.lensesFor(f.subject(ANALYST)).size() == 1 && f.registry.lensesFor(f.subject(ADMIN)).size() == 1, "lensesFor"));
        p.put(Door.MODULES_LIST, f -> {
            String out = JSON.writeValueAsString(f.admin().mine(OUTSIDER)).toLowerCase(java.util.Locale.ROOT);
            String mine = JSON.writeValueAsString(f.admin().mine(ANALYST)).toLowerCase(java.util.Locale.ROOT);
            return held(!out.contains(ID), "GET /api/v1/modules names the module to the person: " + out)
                    + control(mine.contains(ID) && JSON.writeValueAsString(f.admin().mine(ADMIN)).toLowerCase(java.util.Locale.ROOT).contains(ID), "GET /api/v1/modules");
        });
        p.put(Door.WORD_ENDPOINT, f -> {
            ModuleWordController c = f.wordController();
            String list = JSON.writeValueAsString(c.word(OUTSIDER, new ModuleWordController.WordIn("MODULE"))).toLowerCase(java.util.Locale.ROOT);
            String one = String.valueOf(c.word(OUTSIDER, new ModuleWordController.WordIn("MODULE " + ID)).get("text"));
            return held(!list.contains(ID), "the word MODULE lists the module: " + list)
                    + held(one.equals(ModuleWord.none(ID)), "the word MODULE <id> says: " + one);
        });
        p.put(Door.COMMANDS_ENDPOINT, f -> {
            ModuleWordController c = f.wordController();
            try {
                c.commands(OUTSIDER, ID);
                return "the module's commands were given to the person";
            } catch (DrishtiException e) {
                return held(e.getMessage().contains(ModuleWord.none(ID)) && e.errorCode() == ErrorCode.MODULE_OFF, "the refusal is not the one sentence: " + e.getMessage())
                        + control(!c.commands(ANALYST, ID).isEmpty(), "the commands");
            }
        });
        p.put(Door.GENUI, f -> {
            GenUiVisibility v = f.visibility();
            return held(!v.sees(OUTSIDER, "quasar-fragments", ID), "GenUI shows a fragment of the module's pack")
                    + control(v.sees(ANALYST, "quasar-fragments", ID) && v.sees(ADMIN, "quasar-fragments", ID), "GenUI");
        });
        p.put(Door.PACK_CONSOLE, f -> held(!f.entitlements.mayPack(OUTSIDER, "quasar-pack") && !f.entitlements.mayPack(OUTSIDER, "quasar-fragments"), "mayPack of a pack of the module")
                + control(f.entitlements.mayPack(ANALYST, "quasar-pack") && f.entitlements.mayPack(ADMIN, "quasar-pack") && f.entitlements.mayPack(OUTSIDER, "a-core-pack"), "mayPack")
                + held(source("api/CatalogController.java").contains("entitlements.mayPack(who, p.name())"), "the pack list does not ask mayPack"));
        p.put(Door.FUNCTIONS_LIST, f -> held(source("switches/FunctionsController.java").contains("entitlements.mayOpenKind(p, c.kind())") && !f.entitlements.mayOpenKind(OUTSIDER, "QSRKIND"),
                "the commands list shows a command of the module (it lists by mayOpenKind)"));
        p.put(Door.SHARE_REACH, f -> held(!f.entitlements.mayReach(OUTSIDER, "QSRKIND") && !"ok".equals(f.entitlements.reachState(OUTSIDER, "QSRKIND")),
                "a share or a mention reaches a person without the module")
                + control(f.entitlements.mayReach(ANALYST, "QSRKIND") && "ok".equals(f.entitlements.reachState(ANALYST, "QSRKIND")), "mayReach"));
        p.put(Door.RUN_AS_OWNER, f -> held(!f.entitlements.viewer(OUTSIDER).mayOpen("QSRKIND"), "a run as an owner without the module opens its kind")
                + control(f.entitlements.viewer(ANALYST).mayOpen("QSRKIND") && f.entitlements.viewer(ADMIN).mayOpen("QSRKIND"), "the viewer"));
        p.put(Door.HOME, f -> held(!f.entitlements.mayModule(OUTSIDER, ID) && source("home/HomeController.java").contains("entitlements.mayModule(p, m)"),
                "a Home that needs the module is offered")
                + control(f.entitlements.mayModule(ANALYST, ID) && f.entitlements.mayModule(ADMIN, ID), "mayModule"));
        p.put(Door.PUBLIC, f -> publicDoor(f));
        return p;
    }

    /** What names the installed modules is not for anyone who merely reaches the port. */
    private String publicDoor(Fixture f) throws Exception {
        SecurityProperties props = new SecurityProperties(true, null, null, null, null, null, null, null, null, null, null, null, null);
        com.ash.drishtiplatform.framework.server.security.TokenFilter tf = new com.ash.drishtiplatform.framework.server.security.TokenFilter(props, mock(com.ash.drishtiplatform.framework.server.security.TokenVerifier.class));
        String out = "";
        for (String path : List.of("/public/modules/manifests", "/public/modules/console", "/public/modules/console/" + ID + "/1.0.0")) {
            org.springframework.mock.web.MockHttpServletRequest rq = new org.springframework.mock.web.MockHttpServletRequest("GET", path);
            rq.setRequestURI(path);
            rq.setServletPath(path);
            org.springframework.mock.web.MockHttpServletResponse rs = new org.springframework.mock.web.MockHttpServletResponse();
            org.springframework.mock.web.MockFilterChain chain = new org.springframework.mock.web.MockFilterChain();
            tf.doFilter(rq, rs, chain);
            out += held(rs.getStatus() == 401 && chain.getRequest() == null, path + " answered a caller with no credential (" + rs.getStatus() + ")");
        }
        @SuppressWarnings("unchecked")
        ObjectProvider<Object> none = mock(ObjectProvider.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<ModuleConfiguration.Started> started = mock(ObjectProvider.class);
        when(started.getIfAvailable()).thenReturn(f.started);
        @SuppressWarnings({"unchecked", "rawtypes"})
        com.ash.drishtiplatform.framework.server.api.PublicAboutController about = new com.ash.drishtiplatform.framework.server.api.PublicAboutController(mock(com.ash.drishtiplatform.framework.common.Branding.class),
                (ObjectProvider) none, props, (ObjectProvider) none, mock(com.ash.drishtiplatform.framework.server.edition.EditionContext.class, org.mockito.Mockito.RETURNS_DEEP_STUBS),
                (ObjectProvider) none, started, (ObjectProvider) none, (ObjectProvider) none, new MockEnvironment());
        String anonymous = JSON.writeValueAsString(about.about(null)).toLowerCase(java.util.Locale.ROOT);
        String signedIn = JSON.writeValueAsString(about.about(ANALYST)).toLowerCase(java.util.Locale.ROOT);
        out += held(!anonymous.contains(ID) && !anonymous.contains("\"modules\""), "/public/about names the modules to a caller with no credential");
        out += control(signedIn.contains(ID), "/public/about (the signed-in caller)");
        org.springframework.mock.web.MockHttpServletRequest rq = new org.springframework.mock.web.MockHttpServletRequest("GET", "/public/about");
        rq.setRequestURI("/public/about");
        rq.setServletPath("/public/about");
        org.springframework.mock.web.MockFilterChain chain = new org.springframework.mock.web.MockFilterChain();
        tf.doFilter(rq, new org.springframework.mock.web.MockHttpServletResponse(), chain);
        out += held(chain.getRequest() != null && chain.getRequest().getAttribute(Principal.ATTRIBUTE) == null, "/public/about is open for the server picker, with no person");
        return out;
    }

    /** {@code ""} when the check holds, else the words (so probes add up). */
    private static String held(boolean ok, String leak) {
        return ok ? "" : leak + "; ";
    }

    /** A door that refuses everyone is as wrong as one that refuses no one. */
    private static String control(boolean ok, String door) {
        return ok ? "" : door + " refuses a person who is entitled; ";
    }

    /** The gate's verdict for each person: 403 DRS-1027 without a word of the module for the outsider, nothing for the others. */
    private static String api(Fixture f, String path, Principal outsider, Principal entitled, Principal admin) {
        ModuleGateFilter g = f.gate();
        Optional<ModuleGateFilter.Refusal> r = g.verdict(path, outsider);
        String out = "";
        if (r.isEmpty()) {
            out += path + " answers the person without the grant; ";
        } else {
            ModuleGateFilter.Refusal x = r.get();
            out += held(x.status() == 403 && "DRS-1027".equals(x.code()), path + " refuses with " + x.status() + " " + x.code() + ", not 403 DRS-1027");
            out += held(!(x.title() + " " + x.detail() + " " + x.value()).toLowerCase(java.util.Locale.ROOT).contains(ID), path + " names the module in its refusal: " + x.detail());
        }
        out += control(g.verdict(path, entitled).isEmpty(), path + " (the entitled person)");
        out += control(g.verdict(path, admin).isEmpty(), path + " (the administrator)");
        return out;
    }

    @TestFactory
    Stream<DynamicTest> everyDoorHoldsForAPersonWithoutTheGrant() throws Exception {
        Fixture f = new Fixture();
        Map<Door, Probe> probes = probes();
        return Stream.of(Door.values()).map(d -> DynamicTest.dynamicTest(d.name(), () -> {
            String leak = probes.get(d).leak(f);
            assertThat(leak).as("door " + d + ": " + d.name()).isNullOrEmpty();
        }));
    }

    @Test
    void everyDoorHasAProbe() {
        assertThat(probes().keySet()).containsExactlyInAnyOrder(Door.values());
    }

    @Test
    void everySurfaceAModuleCanContributeReachesADoorOfTheList() throws Exception {
        Map<?, ?> m = new YAMLMapper().readValue(MANIFEST, Map.class);
        Map<?, ?> contributes = (Map<?, ?>) ((Map<?, ?>) m.get("module")).get("contributes");
        for (Object key : contributes.keySet()) {
            assertThat(SURFACES).as("the fixture module contributes '" + key + "': name the doors that reach it").containsKey(String.valueOf(key));
        }
        // and the doors the surfaces name are all in the list
        SURFACES.values().forEach(doors -> assertThat(doors).isSubsetOf(Door.values()));
        // every door is reached from some surface or is a door of the module list itself
        Set<Door> reached = new java.util.HashSet<>(List.of(Door.MODULES_LIST, Door.LENS, Door.HOME, Door.PUBLIC));   // reached by the module's presence, not one surface
        SURFACES.values().forEach(reached::addAll);
        assertThat(reached).containsAll(List.of(Door.values()));
    }

    @Test
    void everyServerClassThatAsksTheRegistryAboutModulesIsClassified() throws IOException {
        List<String> unknown = new ArrayList<>();
        {
            for (Path p : ServerSources.files()) {
                String text = Files.readString(p, StandardCharsets.UTF_8);
                String rel = ServerSources.relative(p);
                boolean asks = text.contains("AccessRegistry") || text.contains(".moduleOn(") || text.contains("moduleOfApi(")
                        || text.matches("(?s).*(ModuleConfiguration\\.Started|\\bModuleNode\\b|\\bModuleRuntime\\b|moduleOfPack\\(|moduleOfFunction\\().*");
                if (asks && !ASKERS.containsKey(rel)) {
                    unknown.add(rel);
                }
            }
        }
        assertThat(unknown).as("a class asks the registry about modules and no door says so: decide whether it is a door (add its probe) or not").isEmpty();
        for (String known : ASKERS.keySet()) {
            assertThat(ServerSources.resolve(known)).as("classified but gone: " + known).exists();
        }
    }

    @Test
    void theAdminApiWritesTheRowsTheRegistryReadsAndOnlyForAnAdministrator() throws Exception {
        Fixture f = new Fixture();
        SwitchLedger ledger = mock(SwitchLedger.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<SwitchLedger> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(ledger);
        AuditLog audit = mock(AuditLog.class);
        ModuleAdminController c = new ModuleAdminController(f.registry, f.started, f.entitlements, audit, provider);
        RoleCatalog roles = mock(RoleCatalog.class);
        when(roles.get()).thenReturn(Set.of("analyst", "contractor", "admin"));
        List<Object> told = new ArrayList<>();
        c.roles(roles, told::add);
        org.mockito.ArgumentCaptor<java.util.Collection<SwitchLedger.Change>> rows = org.mockito.ArgumentCaptor.forClass(java.util.Collection.class);

        Map<String, Object> out = c.change(new ModuleAdminController.Change(ID, true, "the desk needs it", "role:analyst"), ADMIN);
        org.mockito.Mockito.verify(ledger).set(rows.capture(), org.mockito.ArgumentMatchers.eq("the desk needs it"), org.mockito.ArgumentMatchers.eq("root"));
        assertThat(rows.getValue()).containsExactly(new SwitchLedger.Change("module", ID, "role:analyst", true));
        assertThat(out.get("access")).isEqualTo("granted");
        org.mockito.Mockito.verify(audit).record(org.mockito.ArgumentMatchers.eq("root"), org.mockito.ArgumentMatchers.eq("module-grant"),
                org.mockito.ArgumentMatchers.eq("module/" + ID), org.mockito.ArgumentMatchers.contains("role:analyst"));
        assertThat(told).hasSize(1);

        c.change(new ModuleAdminController.Change(ID, false, "contractors leave", "role:contractor"), ADMIN);
        org.mockito.Mockito.verify(audit).record(org.mockito.ArgumentMatchers.eq("root"), org.mockito.ArgumentMatchers.eq("module-deny"),
                org.mockito.ArgumentMatchers.eq("module/" + ID), org.mockito.ArgumentMatchers.contains("role:contractor"));

        assertThat(org.assertj.core.api.Assertions.catchThrowable(() -> c.change(new ModuleAdminController.Change(ID, true, "x", "role:analyst"), ANALYST)))
                .as("only an administrator").isInstanceOf(DrishtiException.class);
        assertThat(org.assertj.core.api.Assertions.catchThrowable(() -> c.change(new ModuleAdminController.Change(ID, true, "x", "role:nobody"), ADMIN)))
                .as("a role nobody defined makes a dead row").hasMessageContaining("no role 'nobody'");
        assertThat(org.assertj.core.api.Assertions.catchThrowable(() -> c.change(new ModuleAdminController.Change(ID, true, " ", "role:analyst"), ADMIN)))
                .as("a reason is required").isInstanceOf(DrishtiException.class);
        assertThat(org.assertj.core.api.Assertions.catchThrowable(() -> c.change(new ModuleAdminController.Change(ID, true, "x", "analyst"), ADMIN)))
                .as("the grantee is a role").isInstanceOf(DrishtiException.class);
    }

    @Test
    void aSubjectIsMadeInOnePlaceOnly() throws IOException {
        List<String> others = new ArrayList<>();
        {
            for (Path p : ServerSources.files()) {
                if (Files.readString(p, StandardCharsets.UTF_8).contains("new Subject(") || Files.readString(p, StandardCharsets.UTF_8).contains("new com.ash.drishtiplatform.framework.registry.Subject(")) {
                    others.add(ServerSources.relative(p));
                }
            }
        }
        assertThat(others).as("the person as the registry asks is Entitlements.subject(Principal): an administrator by role, never through an embed token").containsExactly("security/Entitlements.java");
    }

    private static String source(String rel) throws IOException {
        return Files.readString(ServerSources.resolve(rel), StandardCharsets.UTF_8);
    }

    private static void write(Path f, String text) throws IOException {
        Files.createDirectories(f.getParent());
        Files.writeString(f, text, StandardCharsets.UTF_8);
    }
}
