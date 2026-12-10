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
package com.ash.drishtiplatform.framework.server.live;

import com.ash.drishtiplatform.rachana.live.spi.LiveStream;
import java.util.List;

/**
 * A kind's {@code live:} binding as a live table's stream (LIVE_TABLES 1.2, i8 step 2): every change of the kind, whole, as the router
 * delivers it (the Kafka plug-in and every other live connector unchanged); a deletion by the record's id, at the record's {@code rowVersion} when it carries one; a binding whose broker is
 * absent is {@code paused} with its reason, never an error.
 */
public final class KindStream implements LiveStream {

    /** The other Drishti*net members' changes of the kind (as one audience sees them there); closing the handle stops them. */
    @FunctionalInterface
    public interface Peers {
        AutoCloseable subscribe(java.util.function.Consumer<com.ash.drishtiplatform.api.EntityDocument> listener);
    }

    private final String kind;
    private final KindBindings bindings;
    private final List<String> key;
    private final Peers peers;
    private final String version;

    public KindStream(String kind, KindBindings bindings, List<String> key) {
        this(kind, bindings, key, null, null);
    }

    /** With the other members' changes merged in (null: this node's only). */
    public KindStream(String kind, KindBindings bindings, List<String> key, Peers peers) {
        this(kind, bindings, key, peers, null);
    }

    /**
     * With the table's {@code rowVersion} column (null: none declared): a deletion that carries the record is told at that column's value
     * (the Rachana 1.6.1 resume contract, PROTOCOL 16); a deletion without the record is told without a version, and the engine keeps the
     * key out at the version of the row it held.
     */
    public KindStream(String kind, KindBindings bindings, List<String> key, Peers peers, String version) {
        this.kind = kind;
        this.bindings = bindings;
        this.key = List.copyOf(key);
        this.peers = peers;
        this.version = version == null || version.isBlank() ? null : version;
    }

    /** The deletion's version: the value of the {@code rowVersion} column of the record it carries, else null (not known). */
    Object deletedVersion(com.ash.drishtiplatform.api.EntityDocument d) {
        if (version == null || d.data() == null) {
            return null;
        }
        Object u = d.data().unwrap();
        return u instanceof java.util.Map<?, ?> m ? m.get(version) : null;
    }

    @Override
    public AutoCloseable subscribe(Listener l) {
        java.util.function.Consumer<com.ash.drishtiplatform.api.EntityDocument> each = d -> {
            if (d.deleted()) {
                l.delete(KindRows.key(d.ref().id()), deletedVersion(d), null);
            } else {
                l.upsert(KindRows.row(d, key), null);
            }
        };
        AutoCloseable mine = bindings.subscribe(kind, each);
        AutoCloseable theirs = peers == null ? null : peers.subscribe(each);
        AutoCloseable h = theirs == null ? mine : () -> {
            try {
                theirs.close();
            } finally {
                mine.close();
            }
        };
        List<String> paused = bindings.paused(kind);
        if (!paused.isEmpty()) {
            l.state(false, String.join("; ", paused));
        }
        return h;
    }
}
