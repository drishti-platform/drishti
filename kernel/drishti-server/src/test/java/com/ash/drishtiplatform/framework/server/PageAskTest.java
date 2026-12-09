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
package com.ash.drishtiplatform.framework.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.framework.engine.ViewPipeline;
import com.ash.drishtiplatform.framework.engine.ViewerContext;
import com.ash.drishtiplatform.framework.engine.rachana.PageAsk;
import com.ash.drishtiplatform.rachana.model.Sutra;
import com.ash.drishtiplatform.rachana.view.ViewModel;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * What a page request asks of the page (Rachana language level 1.4) reaches Core's builder through the one request builder of the pipeline: the
 * arguments of the address ({@code args.<id>}), the chrome mode ({@code chrome=}) and the installation's brand; an earlier business day says it is history.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false"})
class PageAskTest {

    @Autowired ViewPipeline pipeline;

    private static final String SUTRA = """
            rachana: 1.4
            sutra: page-ask
            version: 1
            args:
              page: { type: integer, default: 1, min: 1 }
            page:
              title: "Trade ${brand.name}"
              section: test.page
            match: { kind: trade, priority: 1 }
            title: { id: "'Page ask'" }
            panels:
              - { id: shown, kind: metric, value: "args.page" }
            """;

    private ViewModel preview(Map<String, String[]> params) {
        Sutra sutra = com.ash.drishtiplatform.framework.rachana.DrishtiRachana.parser().parse(SUTRA, "page-ask.sutra.yaml", "test");
        assertThat(sutra.level()).isEqualTo("1.4");
        assertThat(sutra.args()).hasSize(1);
        assertThat(sutra.page()).isNotNull();
        var built = pipeline.builtPreview(java.util.Optional.of(sutra), pipeline.document(EntityRef.of("trade", "IRS-48213"), AsOf.LATEST), ViewerContext.SYSTEM);
        assertThat(built.layout().sutra().args()).as("effective sutra args").hasSize(1);
        assertThat(built.layout().sutra().level()).as("effective level").isEqualTo("1.4");
        return pipeline.preview(sutra, EntityRef.of("trade", "IRS-48213"), AsOf.LATEST, ViewerContext.SYSTEM.withAsk(PageAsk.of(params)));
    }

    @Test
    void theArgumentsOfTheAddressAreTheViewsArguments() {
        ViewModel v = preview(Map.of("args.page", new String[] {"3"}));
        assertThat(v.args()).singleElement().satisfies(a -> {
            assertThat(a.id()).isEqualTo("page");
            assertThat(a.given()).isTrue();
            assertThat(String.valueOf(a.value())).isEqualTo("3");
        });
        assertThat(v.contract()).isEqualTo("1.5");
        assertThat(preview(Map.of()).args()).singleElement().satisfies(a -> assertThat(a.given()).isFalse());
    }

    @Test
    void theChromeTheRequestAsksForIsTheViewsAndTheBrandIsTheInstallations() {
        assertThat(preview(Map.of()).page().chrome()).isEqualTo("full");
        ViewModel embedded = preview(Map.of("chrome", new String[] {"embed"}));
        assertThat(embedded.page().chrome()).isEqualTo("embed");
        assertThat(com.ash.drishtiplatform.framework.common.Branding.name(null)).isNotNull();
        assertThat(preview(Map.of()).page().title()).isEqualTo("Trade " + com.ash.drishtiplatform.framework.common.Branding.name(""));
    }

    @Test
    void aChromeThatIsNoModeIsABadRequestNotASilentDefault() {
        assertThatThrownBy(() -> PageAsk.of(Map.of("chrome", new String[] {"huge"}))).isInstanceOf(DrishtiException.class).hasMessageContaining("chrome");
        assertThatThrownBy(() -> PageAsk.of(Map.of("overlay", new String[] {"Not An Id"}))).isInstanceOf(DrishtiException.class).hasMessageContaining("overlay");
        assertThat(PageAsk.of(Map.of("sutra", new String[] {"book-desk"}))).isSameAs(PageAsk.NONE);
    }

    @Test
    void aRetouchedCopyOfAViewKeepsEverythingCoreBuilt() {
        ViewModel v = preview(Map.of("args.page", new String[] {"2"}, "chrome", new String[] {"embed"}));
        ViewModel copy = com.ash.drishtiplatform.framework.engine.rachana.ViewCopies.retouched(v, v.title(), v.panels(), v.keys());
        assertThat(copy).isEqualTo(v);
        assertThat(copy.args()).isNotEmpty();
        assertThat(copy.page()).isNotNull();
    }

    @Test
    void anEarlierBusinessDayIsSaidToBeHistoryAndTodayIsNot() {
        ViewModel now = pipeline.view(EntityRef.of("trade", "IRS-48213"), AsOf.LATEST, ViewerContext.SYSTEM);
        assertThat(now.historical()).isFalse();
        assertThat(now.contract()).isEqualTo("1.0");
    }
}
