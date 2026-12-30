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
package com.ash.drishtiplatform.framework.server.api.admin;

import com.ash.drishtiplatform.api.kernel.preview.ActionContract;
import com.ash.drishtiplatform.api.kernel.preview.ReadContract;
import com.ash.drishtiplatform.api.kernel.services.Kernel;
import com.ash.drishtiplatform.framework.registry.ModuleManifest;
import com.ash.drishtiplatform.framework.server.collab.ModuleNotices;
import com.ash.drishtiplatform.framework.server.genui.GenUiDeclarations;
import com.ash.drishtiplatform.framework.server.modules.host.ModuleNoticesDoor;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/**
 * The kernel's published administration contracts beyond users (KV-D1 section 6, KG-2 fix 16: full scope in S16): {@code admin-contracts.yaml}
 * (tables {@code kernel.*}: tokens, modules, packs, caches, memory, health, members, audit, sessions) and {@code loads-contracts.yaml} (tables
 * {@code loads.*} and the actions {@code loads.*}), each read once with the same readers as a module's {@code actions:} and {@code reads:}, so a
 * contract that cannot stand stops the start. They belong to the core (always on): the contracts' {@code requires} decide who is offered them.
 * Also the door through which a started Java module raises its own notices (drishti-api {@code preview.Notices}).
 */
@Configuration(proxyBeanMethods = false)
public class AdminContracts {

    /** The resource of the administration contracts. */
    static final String ADMIN = "admin-contracts.yaml";
    /** The resource of the data-load contracts. */
    static final String LOADS = "loads-contracts.yaml";

    /** One resource of contracts, as a module's manifest declares them. */
    record Declared(String tablePrefix, List<ActionContract> actions, List<ReadContract> reads) implements GenUiDeclarations {
        @Override
        public String module() {
            return ModuleManifest.CORE;
        }
    }

    /** The contracts of one resource beside this class, read and checked. */
    static Declared read(String resource, String prefix) {
        Map<String, Object> doc = load(resource);
        return new Declared(prefix, ActionContract.listOf(doc.get("actions"), resource), ReadContract.listOf(doc.get("reads"), resource));
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> load(String resource) {
        try (InputStream in = AdminContracts.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("the kernel's contracts are missing: " + resource);
            }
            Object doc = new Yaml(new SafeConstructor(new LoaderOptions())).load(in);
            return doc instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Bean
    GenUiDeclarations kernelAdminDeclarations() {
        return read(ADMIN, "kernel");
    }

    @Bean
    GenUiDeclarations kernelLoadsDeclarations() {
        return read(LOADS, "loads");
    }

    /**
     * Each started Java module's {@code Notices}: the kernel's one notice service ({@link ModuleNotices}) with the module's id, so it raises only
     * the kinds its own manifest declares. A refusal carries the code and words of the service, with the status a REST door would answer.
     */
    @Bean
    ModuleNoticesDoor moduleNoticesDoor(ObjectProvider<ModuleNotices> notices) {
        return module -> (kind, to, fields) -> {
            ModuleNotices n = notices.getIfAvailable();
            if (n == null) {
                throw new Kernel.Refused(503, "ACT-503", "this server keeps no notices");
            }
            try {
                return n.raise(module, kind, to, fields).map(x -> x.seq());
            } catch (ModuleNotices.Refused e) {
                throw new Kernel.Refused(status(e.code()), e.code(), e.getMessage());
            }
        };
    }

    /** The HTTP status of an {@code ACT-} code ({@code ACT-429}: 429). */
    static int status(String code) {
        try {
            return Integer.parseInt(code.substring(code.indexOf('-') + 1));
        } catch (RuntimeException e) {
            return 422;
        }
    }

    static <T> Optional<T> opt(ObjectProvider<T> p) {
        return Optional.ofNullable(p.getIfAvailable());
    }
}
