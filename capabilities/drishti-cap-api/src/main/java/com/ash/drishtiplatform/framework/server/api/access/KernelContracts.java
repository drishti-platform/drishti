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
package com.ash.drishtiplatform.framework.server.api.access;

import com.ash.drishtiplatform.api.kernel.preview.ActionContract;
import com.ash.drishtiplatform.api.kernel.preview.ReadContract;
import com.ash.drishtiplatform.framework.registry.ModuleManifest;
import com.ash.drishtiplatform.framework.server.genui.GenUiDeclarations;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/**
 * The kernel's published contracts for user administration (KV-D1 sections 3, 6 and 7, amended 12-29): the reads {@code kernel.users},
 * {@code kernel.roles}, {@code kernel.role-requests} and the actions {@code kernel.users.*}, read once from {@code kernel-contracts.yaml} beside
 * this class with the same readers as a module's {@code reads:} and {@code actions:}, so a contract that cannot stand stops the start. They
 * belong to the core module (always on): the contracts' {@code requires} decide who is offered them.
 */
@Component
public class KernelContracts implements GenUiDeclarations {

    /** The resource the contracts are read from. */
    static final String RESOURCE = "kernel-contracts.yaml";

    private final List<ActionContract> actions;
    private final List<ReadContract> reads;
    private final List<com.ash.drishtiplatform.api.kernel.preview.NoticeContract> notices;

    public KernelContracts() {
        Map<String, Object> doc = read();
        this.actions = ActionContract.listOf(doc.get("actions"), RESOURCE);
        this.reads = ReadContract.listOf(doc.get("reads"), RESOURCE);
        this.notices = com.ash.drishtiplatform.api.kernel.preview.NoticeContract.listOf(doc.get("notices"), RESOURCE);
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> read() {
        try (InputStream in = KernelContracts.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException("the kernel's contracts are missing: " + RESOURCE);
            }
            Object doc = new Yaml(new SafeConstructor(new LoaderOptions())).load(in);
            return doc instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public String module() {
        return ModuleManifest.CORE;
    }

    @Override
    public String tablePrefix() {
        return "kernel";
    }

    @Override
    public List<ActionContract> actions() {
        return actions;
    }

    @Override
    public List<ReadContract> reads() {
        return reads;
    }

    @Override
    public List<com.ash.drishtiplatform.api.kernel.preview.NoticeContract> notices() {
        return notices;
    }
}
