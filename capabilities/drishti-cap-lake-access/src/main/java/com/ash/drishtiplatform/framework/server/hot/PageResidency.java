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
package com.ash.drishtiplatform.framework.server.hot;

import com.ash.drishtiplatform.api.hot.HotMapping;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandleProxies;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.Optional;

/**
 * What RESIDENT means on this node (i12 hybrid memory design H3/H4): {@code lock} asks the OS to keep the pages (mlock through the foreign-function
 * API, found at run time as {@code FileMaps} finds {@code Arena}: Java 22 and later, an OS limit that allows it), {@code touch} reads every page
 * at promotion and a keeper re-touches them on a slow timer, {@code off} makes RESIDENT the same as MAPPED. Never a copy into the heap.
 */
interface PageResidency {

    /** The mode in force: {@code lock}, {@code touch} or {@code off}. */
    String mode();

    /** Why a requested mode is not the one in force (empty when it is). */
    Optional<String> note();

    /** Makes the mapping resident (idempotent); returns the bytes covered, or throws when the OS refuses (the caller demotes and reports). */
    long promote(HotMapping m);

    /** Lets the pages go. */
    void demote(HotMapping m);

    /** Re-reads the pages (touch) so the OS keeps them; a no-op for lock. */
    long retouch(HotMapping m);

    /**
     * The mode for a setting {@code auto|lock|touch|off} on this machine. The lock must be able to hold {@code maxMb} ({@code resident.max-mb}): where this
     * JVM, the OS or the process's limit forbids it, {@code lock} is refused in words (never silently weakened) and {@code auto} is touch with the reason.
     */
    static PageResidency choose(String setting, long maxMb) {
        return choose(setting, maxMb, LockLimit.ofThisProcess());
    }

    static PageResidency choose(String setting, long maxMb, java.util.OptionalLong lockable) {
        return switch (setting) {
            case "off" -> new Off();
            case "touch" -> new Touch(Optional.empty());
            default -> {
                Lock lock = Lock.probe();
                String why = lock.refusal != null ? lock.refusal : LockLimit.tooLow(lockable, maxMb).orElse(null);
                if (why == null) {
                    yield lock;
                }
                if (setting.equals("lock")) {
                    throw new IllegalStateException("drishti.hot.resident.mode=lock cannot be used: " + why + " (use auto or touch, or raise the limit to at least"
                            + " resident.max-mb: LimitMEMLOCK= in the systemd unit, --ulimit memlock= in Docker, or the capability CAP_IPC_LOCK)");
                }
                yield new Touch(Optional.of("lock not used: " + why));
            }
        };
    }

    /** Pre-touch and re-touch. */
    final class Touch implements PageResidency {
        private final Optional<String> note;

        Touch(Optional<String> note) {
            this.note = note;
        }

        @Override
        public String mode() {
            return "touch";
        }

        @Override
        public Optional<String> note() {
            return note;
        }

        @Override
        public long promote(HotMapping m) {
            return retouch(m);
        }

        @Override
        public void demote(HotMapping m) {
            // nothing is held: the OS may drop the pages
        }

        @Override
        public long retouch(HotMapping m) {
            ByteBuffer b = m.buffer().duplicate();
            long sink = 0;
            for (int i = 0; i < b.limit(); i += 4096) {
                sink += b.get(i);
            }
            Touch.last = sink;                                      // keeps the reads from being optimised away
            return b.limit();
        }

        private static volatile long last;
    }

    /** No residency: RESIDENT is MAPPED. */
    final class Off implements PageResidency {
        @Override
        public String mode() {
            return "off";
        }

        @Override
        public Optional<String> note() {
            return Optional.empty();
        }

        @Override
        public long promote(HotMapping m) {
            return 0;
        }

        @Override
        public void demote(HotMapping m) {
        }

        @Override
        public long retouch(HotMapping m) {
            return 0;
        }
    }

    /** mlock / munlock through java.lang.foreign, all by reflection (still by reflection; calling it directly is plan item J6). */
    final class Lock implements PageResidency {
        final String refusal;
        private final PageCall mlock;
        private final PageCall munlock;
        private final Method ofBuffer;

        /** {@code int mlock(const void *addr, size_t len)} and munlock as a plain Java call: it declares no Throwable, so a Java Error is never caught here. */
        public interface PageCall {
            int call(Object segment, long bytes);
        }

        private Lock(String refusal, PageCall mlock, PageCall munlock, Method ofBuffer) {
            this.refusal = refusal;
            this.mlock = mlock;
            this.munlock = munlock;
            this.ofBuffer = ofBuffer;
        }

        static Lock probe() {
            if (Runtime.version().feature() < 22) {
                return new Lock("Java " + Runtime.version().feature() + " has no final foreign-function API (Java 22 or later is needed)", null, null, null);
            }
            if (System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win")) {
                return new Lock("page locking on Windows is not used (touch is)", null, null, null);
            }
            try {
                Class<?> linkerC = Class.forName("java.lang.foreign.Linker");
                Class<?> symC = Class.forName("java.lang.foreign.SymbolLookup");
                Class<?> fdC = Class.forName("java.lang.foreign.FunctionDescriptor");
                Class<?> layoutC = Class.forName("java.lang.foreign.MemoryLayout");
                Class<?> valueC = Class.forName("java.lang.foreign.ValueLayout");
                Class<?> segC = Class.forName("java.lang.foreign.MemorySegment");
                Class<?> optC = Class.forName("java.lang.foreign.Linker$Option");
                Object linker = linkerC.getMethod("nativeLinker").invoke(null);
                Object lookup = linkerC.getMethod("defaultLookup").invoke(linker);
                Object jInt = valueC.getField("JAVA_INT").get(null);
                Object jLong = valueC.getField("JAVA_LONG").get(null);
                Object addr = valueC.getField("ADDRESS").get(null);
                Method find = symC.getMethod("find", String.class);
                Method of = fdC.getMethod("of", layoutC, java.lang.reflect.Array.newInstance(layoutC, 0).getClass());
                Method down = linkerC.getMethod("downcallHandle", segC, fdC, java.lang.reflect.Array.newInstance(optC, 0).getClass());
                Object[] noOpts = (Object[]) java.lang.reflect.Array.newInstance(optC, 0);
                PageCall[] hs = new PageCall[2];
                String[] names = {"mlock", "munlock"};
                for (int i = 0; i < 2; i++) {
                    Optional<?> sym = (Optional<?>) find.invoke(lookup, names[i]);
                    if (sym.isEmpty()) {
                        return new Lock("this C library has no " + names[i], null, null, null);
                    }
                    Object layouts = java.lang.reflect.Array.newInstance(layoutC, 2);
                    java.lang.reflect.Array.set(layouts, 0, addr);
                    java.lang.reflect.Array.set(layouts, 1, jLong);
                    Object fd = of.invoke(null, jInt, layouts);
                    hs[i] = MethodHandleProxies.asInterfaceInstance(PageCall.class, (MethodHandle) down.invoke(linker, sym.get(), fd, noOpts));
                }
                return new Lock(null, hs[0], hs[1], segC.getMethod("ofBuffer", java.nio.Buffer.class));
            } catch (ReflectiveOperationException | RuntimeException e) {
                return new Lock("the foreign-function API could not be used: " + e, null, null, null);
            }
        }

        @Override
        public String mode() {
            return "lock";
        }

        @Override
        public Optional<String> note() {
            return Optional.empty();
        }

        @Override
        public long promote(HotMapping m) {
            call(mlock, m, "mlock");
            return m.buffer().limit();
        }

        @Override
        public void demote(HotMapping m) {
            try {
                call(munlock, m, "munlock");
            } catch (RuntimeException ignored) {
                // already unmapped or never locked
            }
        }

        @Override
        public long retouch(HotMapping m) {
            return 0;                                               // locked pages stay
        }

        private void call(PageCall h, HotMapping m, String what) {
            try {
                Object seg = ofBuffer.invoke(null, m.buffer());
                int rc = h.call(seg, m.buffer().limit());
                if (rc != 0) {
                    throw new IllegalStateException(what + " refused by the OS (rc " + rc + "): the locked-memory limit (ulimit -l) is below the size of the hot files");
                }
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(what + " failed: " + e, e);
            }
        }
    }
}
