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
package com.ash.drishtiplatform.framework.server.model.mq;

/**
 * A model bound to one reader: what it is, how its requests run, the reader's side of the checks, their security as the plan and its signature see it,
 * and the generation of the model's data (null: answers are not cached, as in the tests of the engine).
 */
public record MqBound(ModelView view, MqRunner runner, MqValidator.Context context, SecuritySignature.Reader security, java.util.function.LongSupplier generation,
        Envelope envelope, java.util.function.Function<java.time.LocalDate, Long> generationAt) {

    public MqBound(ModelView view, MqRunner runner, MqValidator.Context context) {
        this(view, runner, context, readerOf(context), null, null, null);
    }

    public MqBound(ModelView view, MqRunner runner, MqValidator.Context context, SecuritySignature.Reader security, java.util.function.LongSupplier generation) {
        this(view, runner, context, security, generation, null, null);
    }

    public MqBound(ModelView view, MqRunner runner, MqValidator.Context context, SecuritySignature.Reader security, java.util.function.LongSupplier generation,
            Envelope envelope) {
        this(view, runner, context, security, generation, envelope, null);
    }

    /** The same reader, limited to what a published consumer can ask (section 5.3: no read on the model). */
    public MqBound within(Envelope e) {
        return new MqBound(view, runner, context, security, generation, e, generationAt);
    }

    /**
     * The generation an answer's cache entry is keyed by: for an answer as of a date, that date's generation only (wave B, back-dated refresh: a load
     * for another date leaves it); else the model's.
     */
    public long generationFor(boolean immutable, ModelQuery q) {
        if (immutable && q.time().asOf() != null && generationAt != null) {
            return generationAt.apply(q.time().asOf());
        }
        return generation.getAsLong();
    }

    /** The reader's security signature on this model (opaque). */
    public String signature() {
        return SecuritySignature.of(view.flat(), security, personal());
    }

    /**
     * The model reads answers asked as the reader (unbuilt or other-model sources), or a personal table: its signature, and its row part, are the
     * reader's own.
     */
    public boolean personal() {
        return !view.unbuilt().isEmpty() || !ModelSources.aliases(view).isEmpty() || DatasetScope.readsPersonal(view.flat());
    }

    /** The security a context stands for, when it comes without the catalogue's own (the tests of the engine). */
    public static SecuritySignature.Reader readerOf(MqValidator.Context ctx) {
        return new SecuritySignature.Reader(String.valueOf(ctx.attributes().getOrDefault("name", java.util.List.of(""))), ctx.enforce(), ctx.roles(), ctx.attributes(),
                ctx.masks(), java.util.Set.of(), java.util.Set.of());
    }
}
