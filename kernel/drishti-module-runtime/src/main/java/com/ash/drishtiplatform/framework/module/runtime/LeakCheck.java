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

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.CachedIntrospectionResults;
import org.springframework.core.ResolvableType;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.util.ReflectionUtils;

/**
 * The class-loader leak check (KERNEL_AND_MODULES.md sections 4.4 and 4.10): after an unload, the module's loader must be collectable.
 * The check holds only a weak reference, clears the shared libraries' class caches for the loader, then asks for collection a bounded
 * number of times. A loader still reachable is a leak: a hot unload is refused and the next rolling restart is the way out.
 */
public final class LeakCheck {

    private static final Logger LOG = LoggerFactory.getLogger(LeakCheck.class);

    private final WeakReference<ClassLoader> ref;
    private final String module;
    private final java.util.function.BooleanSupplier gcDisabled;
    private volatile List<String> holders = List.of();

    public LeakCheck(String module, ClassLoader loader) {
        this(module, loader, LeakCheck::explicitGcDisabled);
    }

    /** As above, with the answer to "does {@code System.gc()} do nothing here" ({@code -XX:+DisableExplicitGC}): a test's own. */
    LeakCheck(String module, ClassLoader loader, java.util.function.BooleanSupplier gcDisabled) {
        this.module = module;
        this.ref = new WeakReference<>(loader);
        this.gcDisabled = gcDisabled;
    }

    /** The module this check is about. */
    public String module() {
        return module;
    }

    /**
     * True when this JVM ignores {@code System.gc()} ({@code -XX:+DisableExplicitGC}): the check cannot ask for a collection, so a loader
     * still reachable proves nothing (the same reading as the admission signals'). False on a JVM that does not answer.
     */
    public static boolean explicitGcDisabled() {
        try {
            com.sun.management.HotSpotDiagnosticMXBean hs = java.lang.management.ManagementFactory.getPlatformMXBean(
                    com.sun.management.HotSpotDiagnosticMXBean.class);
            return hs != null && "true".equals(hs.getVMOption("DisableExplicitGC").getValue());
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * The check's verdict (i9f MM06 fix U4): true when the loader was collected within the attempts, false when it is still reachable (a
     * leak: {@link #words()} names the live threads that hold it), null when it was not checked because this JVM ignores
     * {@code System.gc()} (no strike: nothing was proven). Run with no lock held: it may take seconds.
     */
    public Boolean verdict(int attempts) {
        if (gcDisabled.getAsBoolean()) {
            return ref.get() == null ? Boolean.TRUE : null;
        }
        boolean gone = collected(attempts);
        if (!gone) {
            holders = holders();
        }
        return gone;
    }

    /**
     * The live threads that hold the loader (spec 2.4, "what holds it"): a thread whose class the loader defined, or whose context class
     * loader it is. Other holders (a static of a kernel library, a JDBC driver registration) are not named here; Health says so.
     */
    List<String> holders() {
        ClassLoader l = ref.get();
        if (l == null) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (Thread t : Thread.getAllStackTraces().keySet()) {
            boolean own = t.getClass().getClassLoader() == l;
            boolean context = t.getContextClassLoader() == l;
            if (own || context) {
                out.add("thread '" + t.getName() + "'" + (own ? " (a class of the module)" : " (its context class loader)"));
            }
        }
        l = null;
        java.util.Collections.sort(out);
        return List.copyOf(out);
    }

    /**
     * Clears the shared libraries' caches that may hold the loader's classes (Spring's introspection, reflection and annotation caches).
     * The CGLIB class cache of {@code @Configuration} classes is never filled for a module: its loader is a {@code SmartClassLoader} that
     * marks its classes reloadable, so Spring generates their proxies uncached.
     */
    /** A record of the kernel's own, whose methods replace the JDK's one-slot caches of the last record type seen. */
    private record Probe(Probe other) {
    }

    /**
     * The JDK keeps, per shared method handle of a record's generated {@code equals}, {@code hashCode} and {@code toString}, the last
     * adaptation to a record component's type in a soft cache: a module's record type would stay there (softly) until memory runs low.
     * Making the same methods for the kernel's own record puts the kernel's type in that slot instead.
     */
    static void releaseRecordMethodCaches() {
        try {
            java.lang.invoke.MethodHandles.Lookup l = java.lang.invoke.MethodHandles.lookup();
            java.lang.invoke.MethodHandle getter = l.findGetter(Probe.class, "other", Probe.class);
            java.lang.runtime.ObjectMethods.bootstrap(l, "equals", java.lang.invoke.MethodType.methodType(boolean.class, Probe.class, Object.class),
                    Probe.class, "other", getter);
            java.lang.runtime.ObjectMethods.bootstrap(l, "hashCode", java.lang.invoke.MethodType.methodType(int.class, Probe.class), Probe.class,
                    "other", getter);
            java.lang.runtime.ObjectMethods.bootstrap(l, "toString", java.lang.invoke.MethodType.methodType(String.class, Probe.class), Probe.class,
                    "other", getter);
        } catch (Throwable e) {
            LOG.debug("the record methods' caches were not replaced: {}", e.toString());
        }
    }

    public static void clearSharedCaches(ClassLoader loader) {
        releaseRecordMethodCaches();
        CachedIntrospectionResults.clearClassLoader(loader);
        ReflectionUtils.clearCache();
        AnnotationUtils.clearCache();
        ResolvableType.clearCache();
        com.fasterxml.jackson.databind.type.TypeFactory.defaultInstance().clearCache();   // Jackson's shared type cache (a module's REST answers)
        // the @Bean method caches of configuration-class proxies: soft, so only memory pressure would free them; emptied for the loader
        for (String field : new String[] {"beanNameCache", "scopedProxyCache"}) {
            try {
                Field f = Class.forName("org.springframework.context.annotation.BeanAnnotationHelper").getDeclaredField(field);
                f.setAccessible(true);
                ((Map<?, ?>) f.get(null)).keySet().removeIf(k -> k instanceof Method m && m.getDeclaringClass().getClassLoader() == loader);
            } catch (ReflectiveOperationException | RuntimeException e) {
                LOG.debug("Spring's {} could not be emptied for {}: {}", field, loader, e.toString());
            }
        }
        // the bridge-method cache: soft and never cleared by Spring; a public module class over a package-private base has visibility
        // bridges, and a bean's annotation scan caches them (key Method or MethodClassKey, value Method); emptied for the loader
        try {
            Field f = Class.forName("org.springframework.core.BridgeMethodResolver").getDeclaredField("cache");
            f.setAccessible(true);
            ((Map<?, ?>) f.get(null)).entrySet().removeIf(e -> heldBy(e.getKey(), loader) || heldBy(e.getValue(), loader));
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOG.debug("Spring's bridge-method cache could not be emptied for {}: {}", loader, e.toString());
        }
    }

    /** True when a cache key or value (a method, a class, or a key object made of them) belongs to the loader. */
    private static boolean heldBy(Object o, ClassLoader loader) {
        if (o instanceof Method m) {
            return m.getDeclaringClass().getClassLoader() == loader;
        }
        if (o instanceof Class<?> c) {
            return c.getClassLoader() == loader;
        }
        if (o == null || o.getClass().getClassLoader() == loader) {
            return o != null;
        }
        if (o.getClass().getName().equals("org.springframework.core.MethodClassKey")) {
            for (Field k : o.getClass().getDeclaredFields()) {
                try {
                    k.setAccessible(true);
                    Object v = k.get(o);
                    if ((v instanceof Method || v instanceof Class<?>) && heldBy(v, loader)) {
                        return true;
                    }
                } catch (ReflectiveOperationException | RuntimeException e) {
                    return false;
                }
            }
        }
        return false;
    }

    /** True when the loader was collected within the attempts. */
    public boolean collected(int attempts) {
        List<byte[]> pressure = new ArrayList<>();
        for (int i = 0; i < attempts && ref.get() != null; i++) {
            System.gc();
            if (ref.get() == null) {
                break;
            }
            try {
                Thread.sleep(Math.min(1000L, 25L * (i + 1)));   // a stopping engine's last tasks finish within seconds
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
            if (i > attempts / 2) {
                pressure.add(new byte[1 << 20]);              // soft references go under a little pressure
            }
        }
        pressure.clear();
        return ref.get() == null;
    }

    /** The words of a failed check, with what holds the loader when a live thread does. */
    public String words() {
        List<String> h = holders;
        return module + ": its class loader is still reachable after the unload (a leak); the next rolling restart removes it"
                + (h.isEmpty() ? " (no live thread holds it: a static, a cache or a registration of a shared library does)"
                        : "; held by " + String.join(", ", h));
    }
}
