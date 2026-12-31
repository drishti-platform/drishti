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
package com.ash.drishtiplatform.framework.server.dataload;

import com.ash.drishtiplatform.framework.common.sources.ContractUploads;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * The upload door's archive check ({@link ContractUploads.ArchiveCheck}) as Drishti Lake's own: the loaders' listing, name guard and caps
 * ({@code lake.archive.*}), through Lake's public {@code ArchiveCheck}. Nothing here defines a cap. The stored part keeps its own name;
 * Lake is given the person's file name, whose ending says what kind of archive the part is. Lake decides what is a refusal: a refusal past
 * a cap is too large ({@code ACT-413}); any other refusal (corrupt data, an entry named as a path out, a link) is not acceptable
 * ({@code ACT-415}). A failure Lake does not call a refusal means the check could not run: it is thrown as a server error, never answered
 * as the person's fault.
 *
 * <p>The bean exists only when the Lake on the class path carries that check (Lake 0.11.3 and later); until then the door's hook is
 * {@link ContractUploads.ArchiveCheck#NONE}. It is reached by name until this build pins that Lake, then called directly.
 */
public final class LakeArchiveHook implements ContractUploads.ArchiveCheck {

    /** Lake's public check of a stored archive. */
    static final String LAKE_CHECK = "com.ash.drishtiplatform.lake.load.ArchiveCheck";
    /** The endings Lake reads as archives (zip, xlsx, tar, tar.gz or tgz, tar.zip, gz, zst); any other file is not asked. */
    static final List<String> ENDINGS = List.of(".zip", ".xlsx", ".tar", ".tgz", ".gz", ".zst");

    /** Lake's check of {@code file} read as the archive {@code name} names: throws the refusal, in Lake's words. */
    interface Checker {
        void check(Path file, String name) throws IOException;
    }

    private final Checker checker;
    private final Predicate<Throwable> refused;
    private final Function<Throwable, Optional<String>> cap;

    LakeArchiveHook(Checker checker, Predicate<Throwable> refused, Function<Throwable, Optional<String>> cap) {
        this.checker = checker;
        this.refused = refused;
        this.cap = cap;
    }

    /** Whether Lake reads a file of this name as an archive. */
    static boolean archive(String name) {
        String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
        return ENDINGS.stream().anyMatch(n::endsWith);
    }

    @Override
    public Refusal check(Path file, String name) {
        if (!archive(name)) {
            return null;
        }
        try {
            checker.check(file, name);
            return null;
        } catch (IOException e) {
            if (!refused.test(e)) {
                throw new IllegalStateException("the archive check could not run on '" + name + "': " + e.getClass().getSimpleName(), e);
            }
            String words = String.valueOf(e.getMessage()).replace(file.toString(), name);
            return new Refusal(cap.apply(e).isPresent(), words);
        }
    }

    /** The hook over a class with Lake's public check's static methods, reached by name; {@code settings} reads {@code lake.archive.*}. */
    static LakeArchiveHook over(Class<?> lake, Function<String, String> settings) throws ReflectiveOperationException {
        Method check = lake.getMethod("check", Path.class, String.class, Function.class);
        Method refused = lake.getMethod("refused", Throwable.class);
        Method cap = lake.getMethod("cap", Throwable.class);
        return new LakeArchiveHook((file, name) -> {
            try {
                check.invoke(null, file, name, settings);
            } catch (InvocationTargetException t) {
                if (t.getCause() instanceof IOException io) {
                    throw io;
                }
                throw new IllegalStateException("the archive check failed", t.getCause());
            } catch (IllegalAccessException t) {
                throw new IllegalStateException(t);
            }
        }, t -> {
            try {
                return Boolean.TRUE.equals(refused.invoke(null, t));
            } catch (ReflectiveOperationException x) {
                return false;
            }
        }, t -> {
            try {
                return ((Optional<?>) cap.invoke(null, t)).map(String::valueOf);
            } catch (ReflectiveOperationException x) {
                return Optional.empty();
            }
        });
    }

    /** The hook, when Lake carries its public check. */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = LAKE_CHECK)
    static class Wiring {

        @Bean
        ContractUploads.ArchiveCheck lakeArchiveCheck(Environment env) throws ReflectiveOperationException {
            return over(Class.forName(LAKE_CHECK), env::getProperty);
        }
    }
}
