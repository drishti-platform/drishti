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
package com.ash.drishtiplatform.framework.server.edition;

import com.ash.drishtiplatform.framework.engine.command.Mnemonics;
import com.ash.drishtiplatform.framework.packs.edition.Edition;
import com.ash.drishtiplatform.framework.packs.edition.Editions;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * The distribution's filter (docs/architecture/KERNEL_AND_MODULES.md) as beans: the {@link Edition} itself (read once at start, from the
 * distribution's property layer and the site's overrides) and {@link EditionCommands}, the commands it shows people. Drishti All: both
 * answer "allowed" everywhere.
 */
@Configuration(proxyBeanMethods = false)
public class EditionConfiguration {

    @Bean
    public Edition edition(Environment env) {
        return Editions.of(env);
    }

    @Bean
    public EditionContext editionContext(Edition edition, Environment env, com.ash.drishtiplatform.framework.registry.AccessRegistry access,
            org.springframework.beans.factory.ObjectProvider<LensFiles> lensFiles) {
        // the lenses offered (LENSES.md): drishti.lenses, "default" being every lens of the modules that are on; a lens whose modules are
        // off, or a name nothing knows, is left out: never a failed start, but an ERROR in the log and a red line on Admin → Health
        return new EditionContext(edition, new LensMemo(env, access, lensFiles));
    }

    /** The lenses resolved once per state of the access registry (a module loaded, switched on or off); a new problem logged as an ERROR. */
    static final class LensMemo implements java.util.function.Supplier<LensOffer> {
        private final Environment env;
        private final com.ash.drishtiplatform.framework.registry.AccessRegistry access;
        private final org.springframework.beans.factory.ObjectProvider<LensFiles> lensFiles;
        private Object seen;
        private LensOffer offer;

        LensMemo(Environment env, com.ash.drishtiplatform.framework.registry.AccessRegistry access, org.springframework.beans.factory.ObjectProvider<LensFiles> lensFiles) {
            this.env = env;
            this.access = access;
            this.lensFiles = lensFiles;
        }

        @Override
        public synchronized LensOffer get() {
            Object now = access.lenses();                              // a new list for each new state of the registry
            if (offer == null || now != seen) {
                LensOffer next = lensOffer(env, access, lensFiles.getIfAvailable());
                if (offer == null || !next.problems().equals(offer.problems())) {
                    next.problems().forEach(p -> System.getLogger(EditionConfiguration.class.getName()).log(System.Logger.Level.ERROR, p));
                }
                if (offer == null || !next.notices().equals(offer.notices())) {      // a listed lens whose module is off or not installed
                    next.notices().forEach(p -> System.getLogger(EditionConfiguration.class.getName()).log(System.Logger.Level.WARNING, p));
                }
                offer = next;
                seen = now;
            }
            return offer;
        }
    }

    /** At the end of the start (every module loaded): the lenses resolved once, so a lens that cannot be offered is in the start-up log. */
    @Bean
    public org.springframework.context.ApplicationListener<org.springframework.boot.context.event.ApplicationReadyEvent> lensesAtStart(EditionContext context) {
        return e -> System.getLogger(EditionConfiguration.class.getName()).log(System.Logger.Level.INFO, "lenses offered: {0}", context.lensNames());
    }

    /** {@code drishti.lenses} against the access registry and the lens files (the one resolution's {@code lenses}). */
    static LensOffer lensOffer(Environment env, com.ash.drishtiplatform.framework.registry.AccessRegistry access, LensFiles lensFiles) {
        java.util.List<String> configured = Editions.lensNames(env);
        return LensOffer.of(configured, new LensOffer.Catalogue() {
            @Override
            public java.util.List<String> offered() {
                return access.lenses().stream().map(com.ash.drishtiplatform.framework.registry.Lens::id).toList();
            }

            @Override
            public boolean declared(String name) {
                return access.lensDeclared(name);
            }

            @Override
            public java.util.List<String> files() {
                return lensFiles == null ? java.util.List.of() : lensFiles.files().keySet().stream().toList();
            }

            @Override
            public boolean fileModuleOn(String name) {
                String module = lensFiles == null ? null : lensFiles.files().get(name);
                return module == null || module.isEmpty() || access.moduleOn(module);
            }

            @Override
            public boolean moduleInstalled(String id) {
                // the modules that are here: the registry's (on or off), and every module the boot read from the module homes (one a
                // distribution does not carry is still installed)
                return access.modules().stream().anyMatch(s -> s.id().equals(id))
                        || com.ash.drishtiplatform.framework.packs.distribution.Distributions.known(env).containsKey(id);
            }

            @Override
            public boolean offDefault(String name) {
                java.util.Map<String, Object> f = lensFiles == null ? null : lensFiles.lens(name);
                return f != null && "false".equalsIgnoreCase(String.valueOf(f.get("offered-by-default")));
            }
        });
    }

    @Bean
    public EditionCommands editionCommands(EditionContext context, Mnemonics mnemonics) {
        return new EditionCommands(context, mnemonics);
    }

    @Bean
    public EditionBi editionBi(EditionContext context) {
        return new EditionBi(context);
    }
}
