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
package com.ash.drishtiplatform.framework.engine.source;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.Subscription;

/**
 * What is laid over a source's document at read time (ADMIN_GUIDE.md › The design and its reasons, section 5.2): write-back's overlays and Drishti-owned values, applied
 * by the router on every read route: every document it reads ({@link SourceRouter#fetch}, {@link SourceRouter#documents}) and every live
 * tick, and as sparse cells ({@link #overrides}) on the routes that read columns, vectors or files, so a view, a table, a search, a BI
 * total and an engine's input all see the same corrected value. {@link #revision} joins the kind's data version, so what was cached from
 * the source's values is not served once a change is applied or withdrawn. {@link #watch} tells a live view that a change was applied to its
 * record, so it reads it again (with the viewer's masks, as every rebuild is). {@link #NONE} as long as write-back is off.
 */
public interface DocumentLayer {

    DocumentLayer NONE = new DocumentLayer() {
        @Override
        public EntityDocument apply(EntityDocument doc, AsOf asOf) {
            return doc;
        }

        @Override
        public Subscription watch(EntityRef ref, Runnable changed) {
            return Subscription.NONE;
        }

        @Override
        public boolean active() {
            return false;
        }
    };

    /** The document with what is laid over it for the as-of read; the same document when nothing is. */
    EntityDocument apply(EntityDocument doc, AsOf asOf);

    /** Calls {@code changed} whenever a change to {@code ref} is applied, until closed. */
    Subscription watch(EntityRef ref, Runnable changed);

    /** True when changes can be applied (write-back on): a view of a record that no source streams stays open for them. */
    boolean active();

    /**
     * The values laid over the kind's records for the as-of read, as sparse cells: only the records that have any, only the {@code paths}
     * asked ({@code null}: every path), one indexed read of the kind's rows (cached until a change of the kind is applied or withdrawn).
     * {@link Overrides#NONE} when nothing is.
     */
    default Overrides overrides(String kind, java.util.Collection<String> paths, AsOf asOf) {
        return Overrides.NONE;
    }

    /**
     * The kind's write-back revision: read from the Drishti database, so every node of a cluster says the same and a restart keeps it; it
     * moves when a change of the kind is applied or withdrawn. Empty when nothing was ever written to the kind.
     */
    default String revision(String kind) {
        return "";
    }
}
