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
package com.ash.drishtiplatform.framework.it;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.fields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * Structural rules: one-way module dependencies, a Spring-free plugin SPI, constructor injection. The lake is Drishti Lake, a product with
 * its own packages ({@code com.ash.drishtiplatform.lake}: the loader, the Delta, Iceberg and files stores, the in-memory lake, the inbox, the read API),
 * imported here with Drishti's so the rules between the two sides are checked where both are on the class path.
 */
@AnalyzeClasses(packages = {"com.ash.drishtiplatform.framework", "com.ash.drishtiplatform.api", "com.ash.drishtiplatform.lake"}, importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureRulesTest {

    @ArchTest
    static final ArchRule apiIsSpringFree = noClasses()
            .that().resideInAPackage("com.ash.drishtiplatform.api..")
            .should().dependOnClassesThat().resideInAPackage("org.springframework..");

    @ArchTest
    static final ArchRule apiDependsOnNothingInternal = noClasses()
            .that().resideInAPackage("com.ash.drishtiplatform.api..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "com.ash.drishtiplatform.framework.common..", "com.ash.drishtiplatform.framework.rachana..", "com.ash.drishtiplatform.framework.engine..",
                    "com.ash.drishtiplatform.framework.server..");

    @ArchTest
    static final ArchRule lowerLayersDoNotSeeEngine = noClasses()
            .that().resideInAnyPackage("com.ash.drishtiplatform.framework.common..", "com.ash.drishtiplatform.framework.diskcache..", "com.ash.drishtiplatform.framework.messaging..",
                    "com.ash.drishtiplatform.framework.rachana..", "com.ash.drishtiplatform.framework.inference..", "com.ash.drishtiplatform.framework.graph..", "com.ash.drishtiplatform.framework.identity..")
            .should().dependOnClassesThat().resideInAnyPackage("com.ash.drishtiplatform.framework.engine..", "com.ash.drishtiplatform.framework.server..");

    /** The folded modules keep their direction as packages of drishti-common (module walls became these rules, 2.9.11.i4). */
    @ArchTest
    static final ArchRule commonSeesNeitherTheDiskCacheNorTheMessagingBase = noClasses()
            .that().resideInAPackage("com.ash.drishtiplatform.framework.common..")
            .should().dependOnClassesThat().resideInAnyPackage("com.ash.drishtiplatform.framework.diskcache..", "com.ash.drishtiplatform.framework.messaging..");

    @ArchTest
    static final ArchRule theDiskCacheIsPlainJava = noClasses()
            .that().resideInAPackage("com.ash.drishtiplatform.framework.diskcache..")
            .should().dependOnClassesThat().resideInAnyPackage("com.ash.drishtiplatform.framework.messaging..", "com.ash.drishtiplatform.framework.common..", "org.springframework..");

    @ArchTest
    static final ArchRule engineDoesNotSeeServer = noClasses()
            .that().resideInAPackage("com.ash.drishtiplatform.framework.engine..")
            .should().dependOnClassesThat().resideInAPackage("com.ash.drishtiplatform.framework.server..");

    /** The engine host is plain Java behind ports (docs/architecture/ENGINES_IN_DRISHTI.md): no server class, no Spring, no connector. */
    @ArchTest
    static final ArchRule engineHostDependsOnPortsOnly = noClasses()
            .that().resideInAPackage("com.ash.drishtiplatform.framework.enginehost..")
            .should().dependOnClassesThat().resideInAnyPackage("com.ash.drishtiplatform.framework.server..", "org.springframework..", "com.ash.drishtiplatform.framework.engine..",
                    "com.ash.drishtiplatform.framework.connectors..");

    /**
     * Drishti Jobs is kernel, beneath every capability: the facts it needs (node name, owner, pause ledger, audit, business date, load-ready
     * events) come in through its ports. Of Spring it uses the cron parser only.
     */
    @ArchTest
    static final ArchRule jobsDependOnPortsOnly = noClasses()
            .that().resideInAPackage("com.ash.drishtiplatform.framework.jobs..")
            .should().dependOnClassesThat().resideInAnyPackage("com.ash.drishtiplatform.framework.server..", "com.ash.drishtiplatform.framework.engine..",
                    "com.ash.drishtiplatform.framework.enginehost..", "com.ash.drishtiplatform.framework.compute..", "com.ash.drishtiplatform.framework.identity..",
                    "com.ash.drishtiplatform.framework.packs..", "com.ash.drishtiplatform.framework.net..", "com.ash.drishtiplatform.framework.connectors..",
                    "org.springframework.context..", "org.springframework.beans..", "org.springframework.boot..", "org.springframework.web..");

    /** Nothing beneath Drishti Jobs sees it: common, Rachana and the SPI know nothing of the scheduler. */
    @ArchTest
    static final ArchRule nothingBeneathSeesJobs = noClasses()
            .that().resideInAnyPackage("com.ash.drishtiplatform.framework.common..", "com.ash.drishtiplatform.framework.rachana..", "com.ash.drishtiplatform.api..")
            .should().dependOnClassesThat().resideInAPackage("com.ash.drishtiplatform.framework.jobs..");

    /** Drishti*net's core (membership, the cluster key, digests, routing) knows nothing of Spring, the engine or the server: the server wires it in. */
    @ArchTest
    static final ArchRule netCoreDependsOneWay = noClasses()
            .that().resideInAPackage("com.ash.drishtiplatform.framework.net..")
            .should().dependOnClassesThat().resideInAnyPackage("com.ash.drishtiplatform.framework.engine..", "com.ash.drishtiplatform.framework.server..", "org.springframework..",
                    "com.ash.drishtiplatform.framework.identity..", "com.ash.drishtiplatform.framework.rachana..", "com.ash.drishtiplatform.framework.packs..");

    /**
     * The table layer (drishti-tables, docs/architecture/ARCHITECTURE.md §28 Q30) depends one way: on Rachana (paths and expressions) and the pivot engine
     * (the function catalogue, the compiler), never on BI or anything else of the server, and it is plain Java (the server wires it in).
     * BI depends on the layer, never the reverse.
     */
    @ArchTest
    static final ArchRule tablesDependOnRachanaAndTheEngineNeverOnBi = noClasses()
            .that().resideInAPackage("com.ash.drishtiplatform.framework.tables..")
            .should().dependOnClassesThat().resideInAnyPackage("com.ash.drishtiplatform.framework.server..", "com.ash.drishtiplatform.framework.engine..", "com.ash.drishtiplatform.framework.compute..",
                    "com.ash.drishtiplatform.framework.identity..", "com.ash.drishtiplatform.framework.packs..", "com.ash.drishtiplatform.ai..", "org.springframework..")
            .because("the table layer is beneath BI: BI reads tables and models, the layer never reads BI (docs/architecture/ARCHITECTURE.md §28)");

    /** Nothing beneath the table layer sees it: Rachana, the pivot engine, the SPI and common know nothing of tables. */
    @ArchTest
    static final ArchRule nothingBeneathTheTableLayerSeesIt = noClasses()
            .that().resideInAnyPackage("com.ash.drishtiplatform.framework.rachana..", "com.ash.drishtiplatform.engines.analytics..", "com.ash.drishtiplatform.api..", "com.ash.drishtiplatform.framework.common..")
            .should().dependOnClassesThat().resideInAPackage("com.ash.drishtiplatform.framework.tables..")
            .because("the layer depends on Rachana and the engine, never the reverse");

    /** The in-memory lake is plain Java: no Spring, nothing of the server (the server wires it in, server.memlake). */
    @ArchTest
    static final ArchRule memoryLakeIsPlainJava = noClasses()
            .that().resideInAPackage("com.ash.drishtiplatform.lake.memory..")
            .should().dependOnClassesThat().resideInAnyPackage("com.ash.drishtiplatform.framework.server..", "org.springframework..");

    /** The data inbox is plain Java and never names the server (DATA_LAKE_GUIDE.md): the server wires it in, server.dataload. */
    @ArchTest
    static final ArchRule dataInboxIsPlainJava = noClasses()
            .that().resideInAPackage("com.ash.drishtiplatform.lake.inbox..")
            .should().dependOnClassesThat().resideInAnyPackage("com.ash.drishtiplatform.framework.server..", "org.springframework..");

    /**
     * The data inbox never writes a table itself: only the product's loader does (com.ash.drishtiplatform.lake.load, started as a child process). No lake engine,
     * no table format, no storage of its own.
     */
    @ArchTest
    static final ArchRule dataInboxWritesNoTable = noClasses()
            .that().resideInAPackage("com.ash.drishtiplatform.lake.inbox..")
            .should().dependOnClassesThat().resideInAnyPackage("com.ash.drishtiplatform.lake.delta..", "com.ash.drishtiplatform.lake.iceberg..", "com.ash.drishtiplatform.lake.io..",
                    "com.ash.drishtiplatform.lake.memory..", "io.delta..", "org.apache.iceberg..", "org.apache.parquet..", "org.apache.arrow..");

    /** The lake core: the lake configuration and the lake file access, two packages of the product (lake-config, lake-io) that do not know each other. */
    @ArchTest
    static final ArchRule lakeConfigurationAndFileAccessStayApart = noClasses()
            .that().resideInAPackage("com.ash.drishtiplatform.lake.config..")
            .should().dependOnClassesThat().resideInAPackage("com.ash.drishtiplatform.lake.io..");

    @ArchTest
    static final ArchRule lakeFileAccessDoesNotReadTheLakeFiles = noClasses()
            .that().resideInAPackage("com.ash.drishtiplatform.lake.io..")
            .should().dependOnClassesThat().resideInAPackage("com.ash.drishtiplatform.lake.config..");

    /** The engine and the packs read the lake configuration only, never the lake files themselves. */
    @ArchTest
    static final ArchRule engineAndPacksReachNoLakeFile = noClasses()
            .that().resideInAnyPackage("com.ash.drishtiplatform.framework.engine..", "com.ash.drishtiplatform.framework.packs..")
            .should().dependOnClassesThat().resideInAnyPackage("com.ash.drishtiplatform.lake.io..", "com.ash.drishtiplatform.lake.delta..",
                    "com.ash.drishtiplatform.lake.iceberg..", "com.ash.drishtiplatform.lake.load..", "com.ash.drishtiplatform.lake.inbox..", "com.ash.drishtiplatform.lake.memory..");

    /** Loading the lakes (the product's lake-load): the loader sees neither the inbox nor the in-memory lake, and the in-memory lake neither. */
    @ArchTest
    static final ArchRule theLoaderSeesNeitherTheInboxNorTheMemoryLake = noClasses()
            .that().resideInAPackage("com.ash.drishtiplatform.lake.load..")
            .should().dependOnClassesThat().resideInAnyPackage("com.ash.drishtiplatform.lake.inbox..", "com.ash.drishtiplatform.lake.memory..");

    @ArchTest
    static final ArchRule theMemoryLakeLoadsNothing = noClasses()
            .that().resideInAPackage("com.ash.drishtiplatform.lake.memory..")
            .should().dependOnClassesThat().resideInAnyPackage("com.ash.drishtiplatform.lake.inbox..", "com.ash.drishtiplatform.lake.load..");

    @ArchTest
    static final ArchRule lakeReadersDoNotSeeTheMemoryLake = noClasses()
            .that().resideInAnyPackage("com.ash.drishtiplatform.lake.io..", "com.ash.drishtiplatform.lake.delta..", "com.ash.drishtiplatform.lake.iceberg..",
                    "com.ash.drishtiplatform.framework.plugin.lake..", "com.ash.drishtiplatform.framework.plugin.iceberg..", "com.ash.drishtiplatform.api..")
            .should().dependOnClassesThat().resideInAPackage("com.ash.drishtiplatform.lake.memory..");

    // ------------------------------------------------------------------------------------------------ Drishti and Drishti Lake (G4 rehearsal)

    /** The product does not know its host: nothing of com.ash.drishtiplatform.lake depends on a class of Drishti (the host wires it in: lake-host). */
    @ArchTest
    static final ArchRule theLakeProductKnowsNoDrishti = noClasses()
            .that().resideInAPackage("com.ash.drishtiplatform.lake..")
            .should().dependOnClassesThat().resideInAPackage("com.ash.drishtiplatform.framework..")
            .because("Drishti Lake is a product with its own repository: the host gives it a catalog and settings, the product never names the host");

    /**
     * The Delta, Iceberg and Iceberg-external source plugins read through the product's public read API only (com.ash.drishtiplatform.lake.read, the runtime com.ash.drishtiplatform.lake and the
     * SPI): no table-layer class, and no Delta Kernel, Iceberg, Parquet or Hadoop type (the product's tables are its own; there is no Hadoop engine).
     */
    @ArchTest
    static final ArchRule sourcePluginsReadThroughThePublicReadApi = noClasses()
            .that().resideInAnyPackage("com.ash.drishtiplatform.framework.plugin.lake..", "com.ash.drishtiplatform.framework.plugin.iceberg..", "com.ash.drishtiplatform.framework.plugin.icebergext..")
            .should().dependOnClassesThat().resideInAnyPackage("com.ash.drishtiplatform.lake.delta..", "com.ash.drishtiplatform.lake.iceberg..", "com.ash.drishtiplatform.lake.io..",
                    "com.ash.drishtiplatform.lake.load..", "com.ash.drishtiplatform.lake.inbox..", "com.ash.drishtiplatform.lake.files..", "io.delta..", "org.apache.iceberg..",
                    "org.apache.parquet..", "org.apache.hadoop..");

    private static final java.util.Set<String> LAKE_PUBLIC = java.util.Set.of("com.ash.drishtiplatform.lake", "com.ash.drishtiplatform.lake.config", "com.ash.drishtiplatform.lake.contract",
            "com.ash.drishtiplatform.lake.inbox", "com.ash.drishtiplatform.lake.load", "com.ash.drishtiplatform.lake.memory", "com.ash.drishtiplatform.lake.memory.store", "com.ash.drishtiplatform.lake.postgres.connect", "com.ash.drishtiplatform.lake.read", "com.ash.drishtiplatform.lake.spi");

    /**
     * Drishti imports only Drishti Lake's public packages (the surface of its java/api-surface.txt: com.ash.drishtiplatform.lake, config, contract, inbox, load,
     * memory, memory.store, postgres.connect, read, spi; the test kit com.ash.drishtiplatform.lake.tck is test support). A Lake release can change anything else with no surface diff.
     * No exceptions: a host writes rows through the loader (LakeLoad, here LakeRowsLoad), reads files beside the tables through LakeStorage, and maps a
     * failed read from LakeException with LakeError.UNREADABLE.
     */
    @ArchTest
    static final ArchRule drishtiImportsOnlyLakesPublicPackages = noClasses()
            .that().resideOutsideOfPackages("com.ash.drishtiplatform.lake..")
            .should().dependOnClassesThat(com.tngtech.archunit.base.DescribedPredicate.describe("are in a non-public package of Drishti Lake",
                    (com.tngtech.archunit.core.domain.JavaClass t) -> t.getPackageName().startsWith("com.ash.drishtiplatform.lake.")
                            && !LAKE_PUBLIC.contains(t.getPackageName()) && !t.getPackageName().startsWith("com.ash.drishtiplatform.lake.tck")))
            .allowEmptyShould(true);

    /** The one runtime of the process lives in lake-host (DrishtiLake): the engine and the packs never build or hold a lake runtime themselves. */
    @ArchTest
    static final ArchRule onlyTheLakeHostBuildsTheRuntime = noClasses()
            .that().resideOutsideOfPackages("com.ash.drishtiplatform.framework.lakehost..", "com.ash.drishtiplatform.framework.server..", "com.ash.drishtiplatform.lake..", "com.ash.drishtiplatform.framework.testkit..")
            .and().resideOutsideOfPackages("com.ash.drishtiplatform.framework.plugin.lake..", "com.ash.drishtiplatform.framework.plugin.iceberg..", "com.ash.drishtiplatform.framework.plugin.icebergext..")
            .should().callMethodWhere(com.tngtech.archunit.core.domain.JavaCall.Predicates.target(
                    com.tngtech.archunit.base.DescribedPredicate.describe("is LakeRuntime.fromProcess or LakeRuntime.builder",
                            (com.tngtech.archunit.core.domain.AccessTarget.CodeUnitCallTarget t) -> t.getOwner().getFullName().equals("com.ash.drishtiplatform.lake.LakeRuntime")
                                    && (t.getName().equals("fromProcess") || t.getName().equals("builder")))))
            .allowEmptyShould(true);

    /**
     * The native BLAS binding is drishti-math's alone (HIGH_PERFORMANCE_NATIVE.md section 6.3): every caller uses its ArrayBlas seam, so the binding
     * can change there alone and nothing here can reach native code around its guards.
     */
    @ArchTest
    static final ArchRule onlyDrishtiMathNamesTheNativeBinding = noClasses()
            .should().dependOnClassesThat().resideInAnyPackage("org.bytedeco..", "dev.ludovic.netlib..");

    @ArchTest
    static final ArchRule controllersOnlyInServer = noClasses()
            .that().resideOutsideOfPackages("com.ash.drishtiplatform.framework.server..", "com.ash.drishtiplatform.banking..")
            .should().beAnnotatedWith("org.springframework.web.bind.annotation.RestController")
            .allowEmptyShould(true);

    // ------------------------------------------------------------------------------------------------ domain modules (KERNEL_AND_MODULES.md section 21.4)

    /** The core never imports a domain: nothing outside a domain's packages depends on one inside them (the SPIs go the other way). */
    @ArchTest
    static final ArchRule coreNeverImportsADomain = noClasses()
            .that().resideOutsideOfPackages("com.ash.drishtiplatform.banking..", "com.ash.drishtiplatform.framework.economy..")
            .should().dependOnClassesThat().resideInAnyPackage("com.ash.drishtiplatform.banking..", "com.ash.drishtiplatform.framework.economy..")
            .because("the core knows no industry: a domain registers with the core through its SPIs (docs/architecture/KERNEL_AND_MODULES.md)");

    /** Only drishti-registry reads the access model (KERNEL_AND_MODULES.md section 19.6): every other class asks the AccessRegistry. */
    @ArchTest
    static final ArchRule onlyTheRegistryReadsTheAccessModel = noClasses()
            .that().resideOutsideOfPackage("com.ash.drishtiplatform.framework.registry..")
            .should().dependOnClassesThat().haveFullyQualifiedName("com.ash.drishtiplatform.framework.registry.YamlAccessStore")
            .orShould().dependOnClassesThat().haveFullyQualifiedName("com.ash.drishtiplatform.framework.registry.AccessModel")
            .because("the access model (module manifests, config/modules, config/access) has one reader: a database store and a remote registry "
                    + "replace it behind the same interfaces");

    /** The registry is plain Java: nothing of Drishti, no Spring (it becomes a service of its own later). */
    @ArchTest
    static final ArchRule registryIsPlainJava = noClasses()
            .that().resideInAPackage("com.ash.drishtiplatform.framework.registry..")
            // common.resolution and common.support are the plugin API's plain-Java helpers (module homes, switches), in drishti-common since i10 W3: the registry may use them
            .should().dependOnClassesThat(com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage("org.springframework..", "com.ash.drishtiplatform.framework.server..",
                    "com.ash.drishtiplatform.framework.engine..", "com.ash.drishtiplatform.framework.packs..")
                    .or(com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage("com.ash.drishtiplatform.framework.common..")
                            .and(com.tngtech.archunit.core.domain.JavaClass.Predicates.resideOutsideOfPackages("com.ash.drishtiplatform.framework.common.resolution..",
                                    "com.ash.drishtiplatform.framework.common.support.."))));

    @ArchTest
    static final ArchRule noFieldInjection = fields()
            .should().notBeAnnotatedWith("org.springframework.beans.factory.annotation.Autowired")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule noSerializable = noClasses()
            .that().areNotEnums().and().areNotAssignableTo(Throwable.class)
            .and().areNotAnnotatedWith(jakarta.persistence.Embeddable.class)   // JPA requires composite keys to be Serializable
            .and().doNotHaveFullyQualifiedName("com.ash.drishtiplatform.framework.identity.db.OverrideEntity$Key")   // an @IdClass key: JPA requires it Serializable too
            .and().areNotAssignableTo("org.apache.iceberg.io.FileIO")            // Iceberg requires its FileIO (and the client supplier it holds) to be Serializable
            .and().areNotAssignableTo("org.apache.iceberg.util.SerializableSupplier")
            .and().areNotAssignableTo("com.fasterxml.jackson.databind.module.SimpleModule")         // Jackson's extension points are Serializable by their base classes
            .and().areNotAssignableTo("com.fasterxml.jackson.databind.AnnotationIntrospector")
            .and().areNotAssignableTo("com.fasterxml.jackson.databind.ser.BeanSerializerModifier")
            .and().areNotAssignableTo("com.fasterxml.jackson.databind.ser.BeanPropertyWriter")
            .should().implement(java.io.Serializable.class)
            .allowEmptyShould(true);

    /**
     * Every temporary file or folder of the server is made by TempFiles (one per-process folder, cleaned up), never by the JDK directly. Drishti's
     * own classes only: the product's (com.ash.drishtiplatform.lake) have their own TempFiles ({@code com.ash.drishtiplatform.lake.common}) and their own gate in Drishti Lake.
     */
    @ArchTest
    static final ArchRule temporaryFilesComeFromTempFiles = noClasses()
            .that().resideInAPackage("com.ash.drishtiplatform.framework..")
            .and().doNotHaveFullyQualifiedName("com.ash.drishtiplatform.framework.common.TempFiles")
            .and().resideOutsideOfPackage("com.ash.drishtiplatform.framework.testkit..")
            .should().callMethodWhere(com.tngtech.archunit.core.domain.JavaCall.Predicates.target(
                    com.tngtech.archunit.base.DescribedPredicate.describe("is Files.createTempFile, Files.createTempDirectory or File.createTempFile",
                            (com.tngtech.archunit.core.domain.AccessTarget.CodeUnitCallTarget t) -> (t.getOwner().isEquivalentTo(java.nio.file.Files.class)
                                    || t.getOwner().isEquivalentTo(java.io.File.class)) && t.getName().startsWith("createTemp"))));

    // ------------------------------------------------------------------------------------------------ Drishti Tools: one copy of each shared job

    /** Hashes are Drishti Tools' {@code Hashes} ({@code MessageDigest.isEqual}, the constant-time compare, is not a digest and stays allowed). */
    @ArchTest
    static final ArchRule noMessageDigestOutsideTools = noClasses()
            .that().resideInAPackage("com.ash.drishtiplatform.framework..")
            .should().callMethodWhere(com.tngtech.archunit.core.domain.JavaCall.Predicates.target(
                    com.tngtech.archunit.base.DescribedPredicate.describe("is MessageDigest.getInstance",
                            (com.tngtech.archunit.core.domain.AccessTarget.CodeUnitCallTarget t) ->
                                    t.getOwner().isEquivalentTo(java.security.MessageDigest.class) && t.getName().equals("getInstance"))))
            .because("a digest is tools-codec's Hashes (docs/architecture/TEST_HARNESS.md, Gate 4 fixes: F9)");

    /** Every HTTP client starts in {@code DrishtiTools.httpBuilder}: the site proxy and the TLS settings are applied in that one place. */
    @ArchTest
    static final ArchRule httpClientsStartInDrishtiTools = noClasses()
            .that().resideInAPackage("com.ash.drishtiplatform.framework..")
            .and().doNotHaveFullyQualifiedName("com.ash.drishtiplatform.api.pluginkit.DrishtiTools")
            .should().callMethodWhere(com.tngtech.archunit.core.domain.JavaCall.Predicates.target(
                    com.tngtech.archunit.base.DescribedPredicate.describe("is HttpClient.newBuilder or HttpClient.newHttpClient",
                            (com.tngtech.archunit.core.domain.AccessTarget.CodeUnitCallTarget t) ->
                                    t.getOwner().isEquivalentTo(java.net.http.HttpClient.class)
                                            && (t.getName().equals("newBuilder") || t.getName().equals("newHttpClient")))))
            .because("a client built elsewhere ignores the site's proxy and TLS settings");

    /** No class opens an {@code HttpURLConnection}: every outbound HTTP call is a JDK client built in {@code DrishtiTools.httpBuilder} (proxy and TLS in one place). */
    @ArchTest
    static final ArchRule noHttpUrlConnection = noClasses()
            .that().resideInAPackage("com.ash.drishtiplatform.framework..")
            .should().callMethodWhere(com.tngtech.archunit.core.domain.JavaCall.Predicates.target(
                    com.tngtech.archunit.base.DescribedPredicate.describe("is URL.openConnection",
                            (com.tngtech.archunit.core.domain.AccessTarget.CodeUnitCallTarget t) ->
                                    t.getOwner().isEquivalentTo(java.net.URL.class) && t.getName().equals("openConnection"))))
            .allowEmptyShould(true)
            .because("a connection opened with URL.openConnection ignores the site's proxy and TLS settings (docs/plans/ONE_WAY_AUDIT.md, F8)");

    /** Number text with separators is {@code NumberText.grouped}; a named format of a Sutra is Rachana's {@code Formats}. */
    @ArchTest
    static final ArchRule decimalFormatOnlyInNumberText = noClasses()
            .that().resideInAPackage("com.ash.drishtiplatform.framework..")
            .and().doNotHaveFullyQualifiedName("com.ash.drishtiplatform.api.text.NumberText")
            .should().callConstructor(java.text.DecimalFormat.class, String.class, java.text.DecimalFormatSymbols.class)
            .orShould().callConstructor(java.text.DecimalFormat.class, String.class)
            .because("one grouped-number helper (docs/plans/ONE_WAY_AUDIT.md, F6)");

    /** The jobs Rachana Core already does have no second class in Drishti. */
    @ArchTest
    static final ArchRule noCopyOfARachanaClass = noClasses()
            .that().haveSimpleName("RelativeDates").or().haveSimpleName("SourceFailures")
            .and().resideOutsideOfPackages("com.ash.drishtiplatform.rupaka.report", "com.ash.drishtiplatform.framework.server.model.mq")   // the BI report's and the model layer's own date words are a different class
            .should().resideInAPackage("com.ash.drishtiplatform.framework..")
            .allowEmptyShould(true)
            .because("Rachana Core's RelativeDates (com.ash.drishtiplatform.rachana.control) and SourceFailures (com.ash.drishtiplatform.rachana.bind) are the one copy (F6)");

    /** The shared jobs have one class each, in Drishti Tools: Drishti keeps no class of these names. */
    @ArchTest
    static final ArchRule noCopyOfAToolsClass = noClasses()
            .that().haveSimpleName("Hashes").or().haveSimpleName("CanonicalJson").or().haveSimpleName("CsvReader").or().haveSimpleName("CsvWriter")
            .or().haveSimpleName("TempFolder").or().haveSimpleName("BusinessCalendar").or().haveSimpleName("HostCalendars").or().haveSimpleName("RowFeed")
            .or().haveSimpleName("TlsHttp").or().haveSimpleName("TlsContexts").or().haveSimpleName("XlsxWriter")
            .should().resideInAPackage("com.ash.drishtiplatform.framework..")
            .allowEmptyShould(true)
            .because("tools-codec, tools-csv, tools-files, tools-net and tools-xlsx, Rachana Core's BusinessCalendar and Lake's RowFeed are the one copy");

    /**
     * The drishti-common layer reads no lake (the row feed is Drishti Lake's, used by the loaders). The one exception is the lake FILE's own model
     * ({@code lake.config}): the source roots (an unmanaged lake is a root) read it through lake-config, the one reader of a lake file.
     */
    @ArchTest
    static final ArchRule commonDoesNotDependOnTheLake = noClasses()
            .that().resideInAPackage("com.ash.drishtiplatform.framework.common..")
            .should().dependOnClassesThat(com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage("com.ash.drishtiplatform.lake..")
                    .and(com.tngtech.archunit.base.DescribedPredicate.not(com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage("com.ash.drishtiplatform.lake.config.."))));

    /** Zip writing: the archives that are written by the JDK's ZipOutputStream today; the list only shrinks (a new archive uses a tools writer). */
    @ArchTest
    static final ArchRule zipWritingOnlyWhereItIsToday = noClasses()
            .that().resideInAPackage("com.ash.drishtiplatform.framework..")
            .and().doNotHaveFullyQualifiedName("com.ash.drishtiplatform.framework.module.runtime.Dmod")
            .and().doNotHaveFullyQualifiedName("com.ash.drishtiplatform.framework.server.design.PackFragment")
            .and().doNotHaveFullyQualifiedName("com.ash.drishtiplatform.framework.server.modules.ModulePublicController")
            .and().doNotHaveFullyQualifiedName("com.ash.drishtiplatform.framework.server.collab.compliance.ExportService")
            .and().doNotHaveFullyQualifiedName("com.ash.drishtiplatform.framework.server.collab.compliance.ExportService$Sink")
            .should().callConstructor(java.util.zip.ZipOutputStream.class, java.io.OutputStream.class)
            .orShould().callConstructor(java.util.zip.ZipOutputStream.class, java.io.OutputStream.class, java.nio.charset.Charset.class);
}
