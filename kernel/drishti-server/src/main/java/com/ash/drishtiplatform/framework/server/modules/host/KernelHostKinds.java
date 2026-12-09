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
package com.ash.drishtiplatform.framework.server.modules.host;

import com.ash.drishtiplatform.framework.rachana.DrishtiRachana;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * The host kinds of the kernel's own tool surfaces (Rachana language level 1.4, SPEC 2.11.12), declared at {@value #RESOURCE} in the manifest format
 * a module uses ({@code kinds:}): the BI report, the designer and the pivot workbench, which a Sutra of ours may place and the console draws.
 * They join the {@code drishti} profile while the server runs (the group of a kind, {@code bi} or {@code pivot}, is its owner, as a module's id is
 * for its kinds) and leave when it stops. A generated Sutra may not write one (RGK-134).
 */
@Component
public class KernelHostKinds {

    /** Where the kernel declares its host kinds. */
    static final String RESOURCE = "META-INF/drishti/kernel-host-kinds.yaml";

    /** The kinds are the process's, and two servers can share one process (a test's two contexts): the first joins them, the last takes them out. */
    private static final Object LOCK = new Object();
    private static final List<Runnable> LEAVE = new ArrayList<>();
    private static int users;
    private static final java.util.Set<String> REGISTERED = new java.util.LinkedHashSet<>();

    private boolean joined;

    /** The kinds joining the profile; a file that is not found or a manifest Core refuses stops the start (a defect of the product). */
    @PostConstruct
    void join() {
        synchronized (LOCK) {
            if (users == 0 || !present()) {                       // or the profile was reset under a running server (a test starting clean): the kinds join afresh
                int before = users;
                users = 1;
                try {
                    register();
                } catch (RuntimeException e) {
                    users = before;
                    throw e;
                }
            } else {
                users++;
            }
            joined = true;
        }
    }

    private static boolean present() {
        java.util.Set<String> now = new java.util.HashSet<>();
        DrishtiRachana.hostKinds().forEach(k -> now.add(k.kind()));
        return now.containsAll(REGISTERED);
    }

    private static void register() {
        LEAVE.clear();
        REGISTERED.clear();
        try (InputStream in = KernelHostKinds.class.getClassLoader().getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException(RESOURCE + " is missing from the server");
            }
            Map<String, List<Map<String, Object>>> byGroup = new LinkedHashMap<>();
            for (Map<String, Object> k : ModuleHostKinds.read(in)) {
                String kind = String.valueOf(k.get("kind"));
                REGISTERED.add(kind);
                byGroup.computeIfAbsent(kind.substring(0, Math.max(0, kind.indexOf('.'))), g -> new ArrayList<>()).add(k);
            }
            byGroup.forEach((group, kinds) -> LEAVE.add(DrishtiRachana.addHostKinds(group, kinds)));
        } catch (IOException e) {
            throw new UncheckedIOException(RESOURCE + " does not read", e);
        }
    }

    /** The kinds leave with the server. */
    @PreDestroy
    void leave() {
        synchronized (LOCK) {
            if (!joined) {
                return;
            }
            joined = false;
            if (users > 0 && --users == 0) {
                LEAVE.forEach(Runnable::run);
                LEAVE.clear();
                REGISTERED.clear();
            }
        }
    }
}
