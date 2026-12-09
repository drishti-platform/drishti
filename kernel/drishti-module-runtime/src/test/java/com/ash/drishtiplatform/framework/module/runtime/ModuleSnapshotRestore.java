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

import com.ash.drishtiplatform.framework.common.resolution.ModuleHomes;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/**
 * The process's module snapshot restored after each test that boots modules in the JVM (i9f MM05b, KERNEL_AND_MODULES.md 4.2): the holder
 * is one per JVM and every Spring context of a test fork reads it, so a test that publishes (a {@code LaunchRoots.bootModules}, a
 * {@code ModuleBoot.remember}) or swaps would leave every cached context of its fork on its own modules, often a deleted {@code @TempDir}.
 * Before each test the snapshot is noted; after it, when the version moved, the noted value is restored ({@link ModuleSnapshots#restore}: at
 * a new version, the listeners told and waited for, so the next test starts on the value it would have had). A test that boots in
 * {@code @BeforeAll} is not covered: boot in the test or in {@code @BeforeEach}. The guard {@code ModuleSnapshotRestoreGuardTest} holds
 * that every such test carries it: {@code @ExtendWith(ModuleSnapshotRestore.class)}.
 */
public final class ModuleSnapshotRestore implements BeforeEachCallback, AfterEachCallback {

    private static final ExtensionContext.Namespace NS = ExtensionContext.Namespace.create(ModuleSnapshotRestore.class);

    /** The value noted before a test (the holder may be empty: null). */
    private record Noted(ModuleHomes.Snapshot snapshot) {
    }

    @Override
    public void beforeEach(ExtensionContext context) {
        context.getStore(NS).put(Noted.class, new Noted(ModuleSnapshots.process().current().orElse(null)));
    }

    @Override
    public void afterEach(ExtensionContext context) throws Exception {
        Noted noted = context.getStore(NS).remove(Noted.class, Noted.class);
        if (noted == null) {
            return;
        }
        ModuleSnapshots writer = ModuleSnapshots.process();
        long was = noted.snapshot() == null ? 0 : noted.snapshot().version();
        if (writer.holder().version() == was) {
            return;                                                          // nothing published or swapped: nothing to restore
        }
        List<String> failed = writer.restore(noted.snapshot()).notified().get(60, TimeUnit.SECONDS);
        if (!failed.isEmpty()) {
            throw new IllegalStateException("the module snapshot was restored, but these listeners failed on it: " + failed);
        }
    }
}
