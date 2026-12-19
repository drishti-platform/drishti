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

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.hot.HotMapping;
import com.ash.drishtiplatform.api.hot.HotView;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** An entry never releases its mappings under a reader still inside its view: the release runs when the view reports the last reader gone. */
@Tag("kernel")
class HotEntryUnmapTest {

    /** A view that defers its unmap while a reader is inside, as the module matrices do. */
    static final class DeferringView implements HotView {
        final AtomicInteger readers = new AtomicInteger();
        private boolean closing;
        private Runnable after;

        @Override
        public synchronized void close() {
            closing = true;
        }

        @Override
        public synchronized void closeThen(Runnable afterUnmap) {
            closing = true;
            if (readers.get() == 0) {
                afterUnmap.run();
            } else {
                after = afterUnmap;
            }
        }

        void enter() {
            readers.incrementAndGet();
        }

        void leave() {
            Runnable run = null;
            synchronized (this) {
                if (readers.decrementAndGet() == 0 && closing) {
                    run = after;
                    after = null;
                }
            }
            if (run != null) {
                run.run();
            }
        }
    }

    private static HotEntry entry(DeferringView view, AtomicInteger released) {
        List<HotMapping> maps = List.of(new HotMapping(ByteBuffer.allocate(8), released::incrementAndGet));
        return new HotEntry("m", "t", LocalDate.of(2026, 12, 18), "v", Path.of("x.hot"), "d", 8, view, maps, null, Map.of());
    }

    @Test
    void mappingsAreNotReleasedWhileAReaderIsInside() {
        DeferringView view = new DeferringView();
        AtomicInteger released = new AtomicInteger();
        HotEntry e = entry(view, released);
        view.enter();
        e.unmap();
        assertThat(released.get()).as("a reader is inside: nothing released").isZero();
        view.leave();
        assertThat(released.get()).as("the last reader left: released once").isEqualTo(1);
        e.unmap();
        assertThat(released.get()).as("unmap is idempotent").isEqualTo(1);
    }

    @Test
    void mappingsAreReleasedAtOnceWithNoReader() {
        AtomicInteger released = new AtomicInteger();
        entry(new DeferringView(), released).unmap();
        assertThat(released.get()).isEqualTo(1);
    }
}
