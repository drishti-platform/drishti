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

package com.ash.drishtiplatform.framework.rachana;

import com.ash.drishtiplatform.rachana.lib.LibrarySet;
import java.util.List;
import java.util.TreeSet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The ONE writer of {@link DrishtiRachana#libraries(LibrarySet)}: it resolves the libraries at start and again when the installed modules'
 * library names change. One synchronized method does both, reading the names fresh inside the lock, so two listeners firing at once cannot
 * leave an older set written last. A failed re-resolve keeps the previous set (one WARN); the first resolve fails loudly, as it always did.
 * The listener is registered before the first resolve (a change between start and registration is not lost) and closed with the context.
 */
final class LibraryResolution implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(LibraryResolution.class);

    private final LibraryProperties props;
    private final ModuleLibraryNames named;
    private List<String> last;
    private AutoCloseable handle;
    private boolean closed;
    private final java.util.function.Consumer<String> warn;

    LibraryResolution(LibraryProperties props, ModuleLibraryNames named) {
        this(props, named, LOG::warn);
    }

    /** @param warn where the one WARN line per unresolved name goes (the log; a test passes its own) */
    LibraryResolution(LibraryProperties props, ModuleLibraryNames named, java.util.function.Consumer<String> warn) {
        this.props = props;
        this.named = named;
        this.warn = warn;
        if (named != null) {
            try {
                handle = named.onChange(this::onChange);
            } catch (Exception e) {
                throw new IllegalStateException("the module library names cannot be watched: " + e.getMessage(), e);
            }
        }
        try {
            resolve(true);
        } catch (RuntimeException e) {
            close();
            throw e;
        }
    }

    private void onChange() {
        try {
            resolve(false);
        } catch (RuntimeException e) {
            warn.accept("the libraries were not re-resolved, the previous set stays: " + e.getMessage());
        }
    }

    private synchronized void resolve(boolean first) {
        if (closed) {
            return;
        }
        List<String> names = named == null ? List.of() : List.copyOf(new TreeSet<>(named.names()));
        if (!first && names.equals(last)) {
            return;
        }
        LibrarySet set = DrishtiLibraries.of(props, names);
        for (String n : names) {
            if (set.resolver().resolve(n, "").isEmpty()) {
                warn.accept("a module names the library " + n + " (module.yaml libraries:) and no library of that name is installed here");
            }
        }
        DrishtiRachana.libraries(set);
        last = names;
    }

    @Override
    public synchronized void close() {
        closed = true;
        if (handle != null) {
            try {
                handle.close();
            } catch (Exception ignored) {
                // the registry is going away with the context
            }
            handle = null;
        }
    }
}
