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
package com.ash.drishti.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** A live object that the module host's rule says is out is skipped by {@code of} and {@code with}, and is back when the rule says so. */
@Tag("kernel")
class ExtensionsOutTest {

    interface Figure {
    }

    @Test
    void anObjectThatIsOutIsSkippedUntilTheRuleSaysOtherwise() {
        Figure mine = new Figure() { };
        Figure fixed = new Figure() { };
        AtomicBoolean out = new AtomicBoolean(true);
        Runnable withdraw = Extensions.add(Figure.class, "outtest", mine);
        Runnable remove = Extensions.out((owner, type) -> out.get() && "outtest".equals(owner) && type == Figure.class);
        try {
            assertThat(Extensions.of(Figure.class)).doesNotContain(mine);
            assertThat(Extensions.with(List.of(fixed), Figure.class)).containsExactly(fixed);
            assertThat(Extensions.describe("outtest")).containsExactly("outtest: Figure");
            out.set(false);
            assertThat(Extensions.of(Figure.class)).contains(mine);
            assertThat(Extensions.with(List.of(fixed), Figure.class)).containsExactly(fixed, mine);
            out.set(true);
            assertThat(Extensions.of(Figure.class)).doesNotContain(mine);
            remove.run();
            assertThat(Extensions.of(Figure.class)).contains(mine);
        } finally {
            remove.run();
            withdraw.run();
        }
    }
}
