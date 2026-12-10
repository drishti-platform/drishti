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

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.extension.Extensions;
import com.ash.drishtiplatform.framework.module.runtime.Contributions;
import com.ash.drishtiplatform.api.engine.Health;
import jakarta.servlet.ServletException;
import java.io.IOException;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The module call guard (docs/architecture/MICROKERNEL.md section 3): the one place a call from the kernel into a module's code is bounded for
 * errors. What a module contributes is seen through a guarded view; a fault (an error of the Java runtime, not an exception) is counted per
 * (module, surface); a surface that faults repeatedly is taken out ({@code FAILED}) and refuses its calls until the cool-down has passed, then
 * one call is tried again. No call is interrupted, abandoned or moved to another thread; nothing here starts a thread or takes a lock.
 */
public final class ModuleCallGuard implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(ModuleCallGuard.class);
    private static final int WORDS_MAX = 300;
    private static final long EMPTY = Long.MIN_VALUE;

    /** The guard's settings ({@code drishti.modules.guard.*}). */
    public record Settings(int faults, Duration window, Duration coolDown, Duration slowCall) {

        /** 3 faults in 60 s, a cool-down of 5 min, a call is slow after 30 s. */
        public static Settings defaults() {
            return new Settings(3, Duration.ofSeconds(60), Duration.ofMinutes(5), Duration.ofSeconds(30));
        }

        /** Read from the environment ({@code null}: the defaults); {@code faults} is held between 1 and 16. */
        public static Settings of(org.springframework.core.env.Environment env) {
            Settings d = defaults();
            if (env == null) {
                return d;
            }
            int faults = Math.max(1, Math.min(16, env.getProperty("drishti.modules.guard.faults", Integer.class, d.faults())));
            return new Settings(faults, env.getProperty("drishti.modules.guard.window", Duration.class, d.window()),
                    env.getProperty("drishti.modules.guard.cool-down", Duration.class, d.coolDown()),
                    env.getProperty("drishti.modules.guard.slow-call", Duration.class, d.slowCall()));
        }
    }

    /** What a refused or faulted call answers: status 500/503, the DRS code, the sentence. */
    public record Fault(int status, String code, String words) {
    }

    /** The guard's own exception (so a caller can tell it from a module's own DrishtiException). */
    public static final class Refused extends DrishtiException {

        private static final long serialVersionUID = 1L;
        private final transient Fault fault;

        Refused(ErrorCode code, Fault fault, Throwable cause) {
            super(code, fault.words(), cause);
            this.fault = fault;
        }

        /** The answer: status, code and sentence. */
        public Fault fault() {
            return fault;
        }
    }

    /** A call into a module that may throw anything. */
    @FunctionalInterface
    public interface Body {
        Object run() throws Throwable;
    }

    /** A request handed on to a module's route. */
    @FunctionalInterface
    public interface RouteBody {
        void run() throws IOException, ServletException;
    }

    /**
     * The calls inside each module (i9f MM06 fix D1): every call through the guard is counted in and out, so a remove waits for the kernel's
     * calls into the module (its proxies, {@link #run}, {@link #route}) as well as for requests; {@code enter} false refuses the call (the
     * module is being removed). The kernel's {@code ModuleTraffic}.
     */
    public interface Counter {
        /** Counts a call in: false (not counted) when the module's gate is closed. */
        boolean enter(String module);

        /** Counts a call out. */
        void exit(String module);
    }

    private static final Counter UNCOUNTED = new Counter() {
        @Override
        public boolean enter(String module) {
            return true;
        }

        @Override
        public void exit(String module) {
        }
    };

    /** failedWords null: every surface of the module answers again. */
    @FunctionalInterface
    public interface Listener {
        void changed(String module, String failedWords);
    }

    private record Key(String module, Contributions.Surface surface) {
    }

    private static final class State {
        final LongAdder calls = new LongAdder();
        final LongAdder faults = new LongAdder();
        final LongAdder refused = new LongAdder();
        final LongAdder slow = new LongAdder();
        final AtomicLongArray recent;
        final AtomicInteger next = new AtomicInteger();
        final AtomicBoolean trial = new AtomicBoolean();
        volatile boolean open;
        volatile long untilNanos;
        volatile String lastWords;
        volatile String cause;
        volatile boolean outOfMemory;
        volatile Instant since;
        volatile Instant until;

        State(int faults) {
            recent = new AtomicLongArray(faults);
            clear();
        }

        void clear() {
            for (int i = 0; i < recent.length(); i++) {
                recent.set(i, EMPTY);
            }
        }
    }

    private final Settings settings;
    private final LongSupplier nanos;
    private final Clock wall;
    private final DateTimeFormatter time;
    private final Map<Key, State> states = new ConcurrentHashMap<>();
    private final Map<String, String> prefixes = new ConcurrentHashMap<>();
    private final Map<Class<?>, Contributions.Surface> surfaceOf = new ConcurrentHashMap<>();
    private volatile Listener listener;
    private volatile Counter counter = UNCOUNTED;
    private final Runnable outRule;

    public ModuleCallGuard(Settings settings) {
        this(settings, System::nanoTime, Clock.system(java.time.ZoneId.systemDefault()));
    }

    ModuleCallGuard(Settings settings, LongSupplier nanos, Clock wall) {
        this.settings = settings;
        this.nanos = nanos;
        this.wall = wall;
        this.time = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(wall.getZone());
        this.outRule = Extensions.out((owner, type) -> {
            Contributions.Surface s = surfaceOf.get(type);
            return s != null && refused(owner, s).isPresent();
        });
    }

    /** The counter of the calls inside each module (the kernel's {@code ModuleTraffic}); null: none. */
    public ModuleCallGuard count(Counter c) {
        this.counter = c == null ? UNCOUNTED : c;
        return this;
    }

    /** The one listener (the module runtime's setters). */
    public void listen(Listener l) {
        this.listener = l;
    }

    // ---------------------------------------------------------------- views

    /** A guarded view of a module's object: the same interfaces, every call through the guard. */
    public <T> T guard(String module, Contributions.Surface surface, Class<T> type, T target) {
        return view(module, surface, type, target, true);
    }

    private <T> T view(String module, Contributions.Surface surface, Class<T> type, T target, boolean top) {
        if (target == null) {
            return null;
        }
        if (!type.isInterface()) {
            throw new IllegalArgumentException(type.getName() + " is not an interface");
        }
        Key key = new Key(module, surface);
        states.computeIfAbsent(key, k -> new State(settings.faults()));
        if (top) {
            surfaceOf.put(type, surface);
        }
        List<Class<?>> interfaces = new ArrayList<>();
        interfaces.add(type);
        for (Class<?> i : org.springframework.util.ClassUtils.getAllInterfacesForClass(target.getClass())) {
            if (Modifier.isPublic(i.getModifiers()) && !interfaces.contains(i)) {
                interfaces.add(i);
            }
        }
        ClassLoader loader = target.getClass().getClassLoader() != null ? target.getClass().getClassLoader() : type.getClassLoader();
        Handler handler = new Handler(module, surface, key, target);
        Object proxy;
        try {
            proxy = Proxy.newProxyInstance(loader, interfaces.toArray(new Class<?>[0]), handler);
        } catch (IllegalArgumentException e) {
            proxy = Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, handler);
        }
        return type.cast(proxy);
    }

    /** The module's own object behind a view, else the object itself. */
    public static Object unwrap(Object o) {
        if (o != null && Proxy.isProxyClass(o.getClass()) && Proxy.getInvocationHandler(o) instanceof Handler h) {
            return h.target;
        }
        return o;
    }

    private final class Handler implements InvocationHandler {
        final String module;
        final Contributions.Surface surface;
        final Key key;
        final Object target;

        Handler(String module, Contributions.Surface surface, Key key, Object target) {
            this.module = module;
            this.surface = surface;
            this.key = key;
            this.target = target;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            if (method.getDeclaringClass() == Object.class) {
                return switch (method.getName()) {
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    default -> "guarded " + target.getClass().getName();
                };
            }
            boolean exempt = "close".equals(method.getName()) && method.getParameterCount() == 0;
            Object result = boundary(key, method.getDeclaringClass().getSimpleName() + "." + method.getName(), exempt, false, () -> {
                try {
                    return method.invoke(target, args);
                } catch (InvocationTargetException e) {
                    throw e.getCause() == null ? e : e.getCause();
                }
            });
            Class<?> returns = method.getReturnType();
            if (result != null && returns.isInterface() && (returns.getName().startsWith("com.ash.drishtiplatform.api.kernel.") || returns.getName().startsWith("com.ash.drishtiplatform.api.analytics.")) && unwrap(result) == result) {
                @SuppressWarnings("unchecked")
                Class<Object> kind = (Class<Object>) returns;
                return view(module, surface, kind, result, false);
            }
            return result;
        }
    }

    // ---------------------------------------------------------------- calls

    /** A call whose caller cannot throw a checked exception: runtime exceptions as they are, a fault as {@link Refused}. */
    public <T> T run(String module, Contributions.Surface surface, String what, Supplier<T> body) {
        try {
            @SuppressWarnings("unchecked")
            T t = (T) boundary(new Key(module, surface), what, false, false, body::get);
            return t;
        } catch (RuntimeException e) {
            throw e;
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }

    /** A request handed on to a module's route: empty when it ended, the answer when the guard refused or counted a fault. */
    public Optional<Fault> route(String module, String what, RouteBody body) throws IOException, ServletException {
        try {
            boundary(new Key(module, Contributions.Surface.ROUTE), what, false, true, () -> {
                body.run();
                return null;
            });
            return Optional.empty();
        } catch (Refused r) {
            return Optional.of(r.fault());
        } catch (IOException | ServletException | RuntimeException e) {
            throw e;
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }

    /** The only place that catches what a module's code throws. */
    private Object boundary(Key k, String what, boolean exempt, boolean route, Body body) throws Throwable {
        Counter c = route ? UNCOUNTED : counter;                          // a request is counted by the gate filter, until its answer completes
        if (!exempt && !c.enter(k.module())) {
            throw new Refused(ErrorCode.MODULE_OFF, new Fault(404, ErrorCode.MODULE_OFF.code(), "the module '" + k.module() + "' is being removed from"
                    + " this server: new calls are refused while the calls already inside finish"), null);
        }
        try {
            return counted(k, what, exempt, route, body);
        } finally {
            if (!exempt) {
                c.exit(k.module());
            }
        }
    }

    private Object counted(Key k, String what, boolean exempt, boolean route, Body body) throws Throwable {
        State s = states.computeIfAbsent(k, x -> new State(settings.faults()));
        s.calls.increment();
        boolean trial = false;
        if (!exempt && s.open) {
            if (nanos.getAsLong() < s.untilNanos || !s.trial.compareAndSet(false, true)) {
                s.refused.increment();
                throw new Refused(ErrorCode.MODULE_FAILED, failedFault(k, s), null);
            }
            trial = true;
        }
        long t0 = nanos.getAsLong();
        Object result;
        try {
            result = body.run();
        } catch (Throwable t) {
            slow(s, t0);
            Error error = faultOf(t, route);
            if (error == null) {
                if (trial) {
                    recover(k, s);
                }
                throw t;
            }
            throw fault(k, s, what, error, trial);
        }
        slow(s, t0);
        if (trial) {
            recover(k, s);
        }
        return result;
    }

    private void slow(State s, long t0) {
        if (nanos.getAsLong() - t0 > settings.slowCall().toNanos()) {
            s.slow.increment();
        }
    }

    /** The error that makes this throw a fault, or null: an exception is never one; a servlet failure counts through its cause. */
    private static Error faultOf(Throwable t, boolean route) {
        if (t instanceof Error e) {
            return e;
        }
        if (route && t instanceof ServletException) {
            Throwable c = t.getCause();
            for (int i = 0; i < 8 && c != null; i++, c = c.getCause()) {
                if (c instanceof Error e) {
                    return e;
                }
            }
        }
        return null;
    }

    private Refused fault(Key k, State s, String what, Error error, boolean trial) {
        long now = nanos.getAsLong();
        s.faults.increment();
        s.lastWords = words(error);
        // every fault is told once with its stack (the trip below only names the last): a class that failed to initialise answers the same
        // NoClassDefFoundError afterwards, and only the first fault shows why
        LOG.warn("module {}: fault in a call of its {} ({}): {}", k.module(), surfaceWords(k.surface()), what, s.lastWords, error);
        boolean vm = error instanceof VirtualMachineError && !(error instanceof StackOverflowError);
        if (error instanceof OutOfMemoryError) {
            s.outOfMemory = true;
        }
        boolean trip = vm || trial || (!s.open && counted(s, now));
        if (trip) {
            String cause = error instanceof OutOfMemoryError ? "out of memory in a call"
                    : vm ? "an error of the virtual machine (" + error.getClass().getSimpleName() + ") in a call"
                    : settings.faults() + " faults in " + settings.window().toSeconds() + " s, the last " + s.lastWords;
            trip(k, s, now, cause);
        }
        if (vm) {
            return new Refused(ErrorCode.MODULE_FAILED, failedFault(k, s), error);
        }
        return new Refused(ErrorCode.MODULE_FAULT, new Fault(500, ErrorCode.MODULE_FAULT.code(),
                "the module '" + k.module() + "' failed in a call of its " + surfaceWords(k.surface()) + " (" + what + "): " + s.lastWords), error);
    }

    /** Writes the fault time into the ring; true when the last {@code faults} faults are all within the window. */
    private boolean counted(State s, long now) {
        int n = s.recent.length();
        s.recent.set(Math.floorMod(s.next.getAndIncrement(), n), now);
        long oldest = Long.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            long t = s.recent.get(i);
            if (t == EMPTY) {
                return false;
            }
            oldest = Math.min(oldest, t);
        }
        return now - oldest < settings.window().toNanos();
    }

    private void trip(Key k, State s, long now, String cause) {
        Instant since = wall.instant();
        s.since = since;
        s.until = since.plus(settings.coolDown());
        s.untilNanos = now + settings.coolDown().toNanos();
        s.cause = cause;
        s.trial.set(false);
        s.clear();
        s.open = true;
        LOG.warn("module {}: its {} are out since {}: {}", k.module(), surfaceWords(k.surface()), time.format(since), cause);
        tell(k.module());
    }

    private void recover(Key k, State s) {
        s.open = false;
        s.trial.set(false);
        s.outOfMemory = false;
        s.clear();
        LOG.info("module {}: its {} answer again", k.module(), surfaceWords(k.surface()));
        tell(k.module());
    }

    private void tell(String module) {
        Listener l = listener;
        if (l == null) {
            return;
        }
        List<String> reasons = reasons(module);
        try {
            l.changed(module, reasons.isEmpty() ? null : String.join(" | ", reasons));
        } catch (RuntimeException e) {
            LOG.warn("module {}: the guard's listener failed: {}", module, e.toString());
        }
    }

    // ---------------------------------------------------------------- reads

    /** Present while the surface refuses (a pure read). */
    public Optional<Fault> refused(String module, Contributions.Surface surface) {
        State s = states.get(new Key(module, surface));
        if (s == null || !s.open || !(nanos.getAsLong() < s.untilNanos || s.trial.get())) {
            return Optional.empty();
        }
        return Optional.of(failedFault(new Key(module, surface), s));
    }

    private Fault failedFault(Key k, State s) {
        Instant since = s.since;
        Instant until = s.until;
        return new Fault(503, ErrorCode.MODULE_FAILED.code(), "the module '" + k.module() + "' is failed: its " + surfaceWords(k.surface())
                + " are out since " + (since == null ? "?" : time.format(since)) + " (" + s.cause + "); one call is tried again at "
                + (until == null ? "?" : time.format(until)));
    }

    /** Registers the API prefix ({@code /api/v1/<prefix>}) of a module; the returned action withdraws it. */
    public Runnable routes(String module, String apiPrefix) {
        states.computeIfAbsent(new Key(module, Contributions.Surface.ROUTE), k -> new State(settings.faults()));
        prefixes.put(apiPrefix, module);
        return () -> prefixes.remove(apiPrefix, module);
    }

    /** The module a path belongs to: the longest registered prefix that equals the path or is followed by '/' or '.'. */
    public Optional<String> moduleOfPath(String path) {
        String best = null;
        for (String p : prefixes.keySet()) {
            if (path.startsWith(p) && (path.length() == p.length() || path.charAt(p.length()) == '/' || path.charAt(p.length()) == '.')
                    && (best == null || p.length() > best.length())) {
                best = p;
            }
        }
        return best == null ? Optional.empty() : Optional.of(prefixes.get(best));
    }

    private List<Key> keysOf(String module) {
        return states.keySet().stream().filter(k -> k.module().equals(module)).sorted(Comparator.comparingInt(k -> k.surface().ordinal())).toList();
    }

    private List<String> reasons(String module) {
        List<String> out = new ArrayList<>();
        boolean oom = false;
        for (Key k : keysOf(module)) {
            State s = states.get(k);
            if (s != null && s.open) {
                out.add(surfaceWords(k.surface()) + " failed: " + s.cause + "; calls are refused until " + (s.until == null ? "?" : time.format(s.until))
                        + ", then one call is tried");
                oom |= s.outOfMemory;
            }
        }
        if (oom) {
            out.add("out of memory met in a call of " + module + "; the cause may be elsewhere");
        }
        return out;
    }

    /** The module's health as the guard sees it: null when nothing of it is failed, DOWN when every surface is, else DEGRADED. */
    public Health health(String module, Instant at) {
        List<String> reasons = reasons(module);
        if (reasons.isEmpty()) {
            return null;
        }
        List<Key> keys = keysOf(module);
        boolean all = keys.stream().allMatch(k -> states.get(k) != null && states.get(k).open);
        return all ? Health.down(at, reasons.toArray(new String[0])) : Health.degraded(at, reasons);
    }

    /** One map per surface the module registered: the counters and the state. */
    public List<Map<String, Object>> describe(String module) {
        List<Map<String, Object>> out = new ArrayList<>();
        long now = nanos.getAsLong();
        for (Key k : keysOf(module)) {
            State s = states.get(k);
            if (s == null) {
                continue;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("surface", surfaceWords(k.surface()));
            m.put("state", !s.open ? "ok" : now >= s.untilNanos && s.trial.get() ? "trying" : "failed");
            m.put("calls", s.calls.sum());
            m.put("faults", s.faults.sum());
            m.put("refused", s.refused.sum());
            m.put("slow", s.slow.sum());
            m.put("since", s.open && s.since != null ? s.since.toString() : null);
            m.put("until", s.open && s.until != null ? s.until.toString() : null);
            m.put("last", s.lastWords);
            out.add(m);
        }
        return out;
    }

    /** The module left: its state and prefixes go. */
    public void forget(String module) {
        states.keySet().removeIf(k -> k.module().equals(module));
        prefixes.values().removeIf(module::equals);
    }

    @Override
    public void close() {
        outRule.run();
        states.clear();
        prefixes.clear();
        surfaceOf.clear();
    }

    private static String surfaceWords(Contributions.Surface s) {
        return switch (s) {
            case ROUTE -> "routes";
            case KIND_PROVIDER -> "kinds";
            case FUNCTION -> "functions";
            case SPI -> "extensions";
            case GLOSSARY -> "vocabulary";
            case AI_TOOL -> "AI tools";
            default -> s.name().toLowerCase(java.util.Locale.ROOT);
        };
    }

    private static String words(Throwable error) {
        String w = error.getClass().getName() + (error.getMessage() == null ? "" : ": " + error.getMessage());
        return w.length() > WORDS_MAX ? w.substring(0, WORDS_MAX) : w;
    }
}
