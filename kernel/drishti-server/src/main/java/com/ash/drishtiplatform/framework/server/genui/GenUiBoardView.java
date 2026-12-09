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
package com.ash.drishtiplatform.framework.server.genui;

import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.Provenance;
import com.ash.drishtiplatform.framework.common.JsonCodec;
import com.ash.drishtiplatform.framework.engine.ViewPipeline;
import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import com.ash.drishtiplatform.framework.rachana.DrishtiRachana;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.rachana.SutraException;
import com.ash.drishtiplatform.rachana.control.ControlValues;
import com.ash.drishtiplatform.rachana.model.Sutra;
import com.ash.drishtiplatform.rachana.parse.SutraParser;
import com.ash.drishtiplatform.rachana.view.ViewModel;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import org.yaml.snakeyaml.nodes.Node;

/**
 * A board's ViewModel for the console's page ({@code GET /boards/{id}/view}): the stored Sutra text compiled by the same {@link ViewPipeline} as every
 * Drishti screen, as the reader ({@link Entitlements#viewer}: their row rules and masks on every table, links the reader may not open left out) and
 * then restricted as any view is. The board names no entity, so the document is an empty one of the kind {@code genui-board}; every figure comes from
 * the tables the Sutra names. Nothing is kept: the text is compiled again on every read.
 */
public final class GenUiBoardView {

    /** The kind of the empty document a board is drawn over (it names no entity). */
    static final String KIND = "genui-board";

    private final ViewPipeline pipeline;
    private final Entitlements entitlements;
    private final JsonCodec codec;

    public GenUiBoardView(ViewPipeline pipeline, Entitlements entitlements, JsonCodec codec) {
        this.pipeline = pipeline;
        this.entitlements = entitlements;
        this.codec = codec;
    }

    /**
     * The board's view for {@code who}.
     *
     * @throws GenUiException 422 {@code RGK-172} when the text no longer compiles as a Sutra
     */
    public ViewModel view(Principal who, String board, String text) {
        Sutra sutra;
        try {
            Node root = GenUiYaml.compose(text);
            sutra = DrishtiRachana.parser().parse(GenUiCheck.asScreen(text, root), SutraParser.STUDIO, "genui");
        } catch (SutraException e) {
            throw new GenUiException(422, "RGK-172", "the board's Sutra no longer compiles: " + e.getMessage());
        } catch (RuntimeException e) {
            throw new GenUiException(422, "RGK-172", "the board's text could not be read as a Sutra");
        }
        EntityDocument doc = new EntityDocument(EntityRef.of(KIND, board), codec.read("{}"), new Provenance("generated board " + board, 0, Instant.now(), false));
        return entitlements.restrict(who, pipeline.builtPreview(Optional.of(sutra), doc, entitlements.viewer(who), ControlValues.of(Map.of())).view());
    }
}
