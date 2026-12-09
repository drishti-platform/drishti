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

import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.Provenance;
import com.ash.drishtiplatform.framework.common.JsonCodec;
import com.ash.drishtiplatform.framework.engine.ViewPipeline;
import com.ash.drishtiplatform.rachana.view.PanelData;
import com.ash.drishtiplatform.rachana.view.ViewModel;
import com.ash.drishtiplatform.rachana.model.Sutra;
import com.ash.drishtiplatform.rachana.SutraException;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * The {@code metric} panel: one large formatted, toned figure with an optional change, unit and caption. Checked through the
 * real pipeline with a Sutra and a document the test supplies, and through the parser for what the grammar accepts.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.sources.plugins.demo.settings.ticking=false",
        "drishti.packs.enabled=trading,counterparty-risk"})
class MetricPanelTest {

    @Autowired ViewPipeline pipeline;
    @Autowired JsonCodec codec;

    /** Problems as Drishti's API answers them ({@code DrishtiRachana.drs}: the edge's one mapping of Rachana's codes). */
    private static java.util.List<com.ash.drishtiplatform.rachana.SutraProblem> answered(java.util.List<com.ash.drishtiplatform.rachana.SutraProblem> problems) {
        return com.ash.drishtiplatform.framework.rachana.DrishtiRachana.drs(problems);
    }

    /** The codes a panel that does not parse is refused with, as Drishti answers them. */
    private static java.util.List<String> refusal(String panel) {
        try {
            sutra(panel);
        } catch (SutraException e) {
            return answered(e.problems()).stream().map(com.ash.drishtiplatform.rachana.SutraProblem::code).toList();
        }
        throw new AssertionError("accepted: " + panel);
    }

    private static Sutra sutra(String panel) {
        return com.ash.drishtiplatform.framework.rachana.DrishtiRachana.parser().parse("""
                rachana: 1.2
                sutra: metric-demo
                version: 1
                match: { kind: trade }
                title: { pill: Trade, id: $.tradeId }
                panels:
                  - %s
                """.formatted(panel), "metric-demo.sutra.yaml", "test");
    }

    private static final String FULL = "{ id: mtm, kind: metric, title: MTM, value: $.mtm, fmt: signed0, tone: sign, label: USD,"
            + " delta: $.chg, deltaFmt: pct2, unit: USD, caption: 'of ${$.tradeId}' }";

    private ViewModel.PanelView panel(String panel, String json, UnaryOperator<DataNode> redact, java.util.function.Predicate<String> may) {
        EntityDocument doc = new EntityDocument(EntityRef.of("trade", "MX-20000001"), codec.read(json),
                new Provenance("test", 1, Instant.now(), false));
        return pipeline.preview(Optional.of(sutra(panel)), doc, com.ash.drishtiplatform.framework.engine.ViewerContext.of(redact, may)).panels().get(0);
    }

    private ViewModel.PanelView panel(String json) {
        return panel(FULL, json, UnaryOperator.identity(), k -> true);
    }

    private static PanelData.Metric metric(ViewModel.PanelView p) {
        return (PanelData.Metric) p.data();
    }

    @Test
    void showsOneFormattedTonedFigureWithItsChangeUnitAndCaption() {
        var p = panel("{\"tradeId\":\"MX-1\",\"mtm\":-1250,\"chg\":0.0123}");
        assertThat(p.kind()).isEqualTo("metric");
        var m = metric(p);
        assertThat(m.value().text()).isEqualTo("−1,250");
        assertThat(m.value().tone()).isEqualTo("neg");
        assertThat(m.value().label()).isEqualTo("USD");
        assertThat(m.delta().text()).isEqualTo("1.23%");
        assertThat(m.delta().tone()).isEqualTo("pos");                      // the change's own tone: sign by default
        assertThat(m.unit()).isEqualTo("USD");
        assertThat(m.caption()).isEqualTo("of MX-1");
        assertThat(p.empty()).isFalse();
        assertThat(p.error()).isNull();
    }

    @Test
    void theChangeTakesItsOwnToneAndIsOptional() {
        var own = panel("{ id: m, kind: metric, title: M, value: $.mtm, delta: $.chg, deltaFmt: pct2, deltaTone: bad }",
                "{\"mtm\":5,\"chg\":-0.5}", UnaryOperator.identity(), k -> true);
        assertThat(metric(own).delta().tone()).isEqualTo("bad");
        var none = panel("{ id: m, kind: metric, title: M, value: $.mtm }", "{\"mtm\":5}", UnaryOperator.identity(), k -> true);
        assertThat(metric(none).delta()).isNull();
        assertThat(metric(none).unit()).isNull();
        assertThat(metric(none).caption()).isNull();
        var absent = panel("{\"tradeId\":\"X\",\"mtm\":5}");
        assertThat(metric(absent).delta()).isNull();                         // a change the document lacks is not shown, not an error
        assertThat(absent.error()).isNull();
    }

    @Test
    void aMissingFigureIsAnEmptyPanelNotAnError() {
        var p = panel("{\"tradeId\":\"MX-1\"}");
        assertThat(p.empty()).isTrue();
        assertThat(p.error()).isNull();
    }

    @Test
    void aMaskedFigureShowsTheMaskAndNoTone() {
        UnaryOperator<DataNode> mask = n -> DataNode.of(Map.of("tradeId", "MX-1", "mtm", DataNode.masked(), "chg", DataNode.masked()));
        var p = panel(FULL, "{\"tradeId\":\"MX-1\",\"mtm\":-1250,\"chg\":0.5}", mask, k -> true);
        assertThat(metric(p).value().text()).isEqualTo(DataNode.MASK);
        assertThat(metric(p).value().tone()).isNull();
        assertThat(metric(p).delta().text()).isEqualTo(DataNode.MASK);
        assertThat(p.error()).isNull();
    }

    @Test
    void aSourceTheUserMayNotOpenShowsNoAccessAndNoValue() {
        var p = panel("{ id: m, kind: metric, title: M, source: \"link('USD-SOFR', 'curve')\", value: $.name }",
                "{\"tradeId\":\"MX-1\"}", UnaryOperator.identity(), k -> !"curve".equals(k));
        assertThat(p.denied()).isEqualTo("no access to curve");
        assertThat(p.data()).isNull();
        assertThat(p.empty()).isTrue();
    }

    @Test
    void theGrammarAcceptsTheOptionsAndRejectsTheRest() {
        assertThat(sutra(FULL).panels().get(0).kind().id()).isEqualTo("metric");
        assertThat(refusal("{ id: m, kind: metric, title: M }")).contains("DRS-2022");
        assertThat(refusal("{ id: m, kind: metric, value: $.a, rows: $.b }")).contains("DRS-2023");
        assertThat(refusal("{ id: m, kind: metric, value: $.a, caption: [x, y] }")).contains("DRS-2029");
        // value and delta are expressions, compiled and checked when the Sutra loads
        var el = new com.ash.drishtiplatform.rachana.SutraExpressions(new com.ash.drishtiplatform.rachana.el.ElCompiler());
        assertThat(answered(el.check(sutra("{ id: m, kind: metric, value: '$.a +* 2' }")))).extracting("code").contains("DRS-2101");
        assertThat(answered(el.check(sutra("{ id: m, kind: metric, value: $.a, delta: '$.b +* 2' }")))).extracting("code").contains("DRS-2101");
        assertThat(answered(el.check(sutra(FULL)))).isEmpty();
    }
}
