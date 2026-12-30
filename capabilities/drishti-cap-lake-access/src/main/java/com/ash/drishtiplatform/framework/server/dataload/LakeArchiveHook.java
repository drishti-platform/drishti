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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * The upload door's archive check ({@link ContractUploads.ArchiveCheck}) as Drishti Lake's own: the loaders' listing, name guard and caps
 * ({@code lake.archive.*}), through Lake's public {@code ArchiveCheck}. Nothing here defines a cap. Lake decides an archive's kind by its
 * name, so the stored part is checked through a link named with the upload's ending (removed after). A refusal past a cap is too large
 * ({@code ACT-413}); any other refusal (an entry named as a path out, a link, an unreadable archive) is not acceptable ({@code ACT-415}).
 *
 * <p>The bean exists only when the Lake on the class path carries that check (Lake 0.11.3 and later); until then the door's hook is
 * {@link ContractUploads.ArchiveCheck#NONE}. It is reached by name until this build pins that Lake, then called directly.
 */
public final class LakeArchiveHook implements ContractUploads.ArchiveCheck {

    /** Lake's public check of a stored archive. */
    static final String LAKE_CHECK = "com.ash.drishtiplatform.lake.load.ArchiveCheck";
    /** The endings Lake checks as archives. */
    static final List<String> ENDINGS = List.of(".zip", ".xlsx", ".gz", ".tgz", ".tar");

    /** Lake's check: throws the refusal, in Lake's words. */
    interface Checker {
        void check(Path file) throws IOException;
    }

    private final Checker checker;
    private final Function<Throwable, Optional<String>> cap;

    LakeArchiveHook(Checker checker, Function<Throwable, Optional<String>> cap) {
        this.checker = checker;
        this.cap = cap;
    }

    @Override
    public Refusal check(Path file, String ending) throws IOException {
        String e = ending == null ? "" : ending.toLowerCase(Locale.ROOT);
        if (!ENDINGS.contains(e)) {
            return null;
        }
        Path named = file.resolveSibling(file.getFileName() + "-check" + e);
        Files.deleteIfExists(named);
        Files.createLink(named, file);
        try {
            checker.check(named);
            return null;
        } catch (IOException refused) {
            boolean tooLarge = cap.apply(refused).isPresent();
            String words = String.valueOf(refused.getMessage()).replace(named.toString(), file.getFileName().toString());
            return new Refusal(tooLarge, words);
        } finally {
            Files.deleteIfExists(named);
        }
    }

    /** The hook, when Lake carries its public check. */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = LAKE_CHECK)
    static class Wiring {

        @Bean
        ContractUploads.ArchiveCheck lakeArchiveCheck(Environment env) throws ReflectiveOperationException {
            Class<?> lake = Class.forName(LAKE_CHECK);
            Method check = lake.getMethod("check", Path.class, Function.class);
            Method cap = lake.getMethod("cap", Throwable.class);
            Function<String, String> settings = env::getProperty;
            return new LakeArchiveHook(file -> {
                try {
                    check.invoke(null, file, settings);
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
                    return ((Optional<?>) cap.invoke(null, t)).map(String::valueOf);
                } catch (ReflectiveOperationException x) {
                    return Optional.empty();
                }
            });
        }
    }
}
