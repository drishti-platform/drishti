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
import com.ash.drishtiplatform.api.kernel.security.Principal;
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
    private final com.ash.drishtiplatform.framework.server.tables.TablesService tables;

    /** The instance as the viewer may use it ({@link GenUiVisibility#rachana}), or null: the instance now for everyone. */
    private final java.util.function.Function<Principal, com.ash.drishtiplatform.rachana.Rachana> asCaller;

    public GenUiBoardView(ViewPipeline pipeline, Entitlements entitlements, JsonCodec codec) {
        this(pipeline, entitlements, codec, null);
    }

    /** With the tables catalogue, so a board's tables can be named by the kinds they are rooted in (the view audit's subject). */
    public GenUiBoardView(ViewPipeline pipeline, Entitlements entitlements, JsonCodec codec, com.ash.drishtiplatform.framework.server.tables.TablesService tables) {
        this(pipeline, entitlements, codec, tables, null);
    }

    /**
     * Each board compiled for its viewer ({@code asCaller}, {@link GenUiVisibility#rachana}; null: the instance now for everyone): a function,
     * host kind, library or fragment they may not use does not compile for them.
     */
    public GenUiBoardView(ViewPipeline pipeline, Entitlements entitlements, JsonCodec codec, com.ash.drishtiplatform.framework.server.tables.TablesService tables,
            java.util.function.Function<Principal, com.ash.drishtiplatform.rachana.Rachana> asCaller) {
        this.asCaller = asCaller;
        this.pipeline = pipeline;
        this.entitlements = entitlements;
        this.codec = codec;
        this.tables = tables;
    }

    /**
     * The kinds the named tables are rooted in, as {@code who} sees the catalogue (a table they may not read names none), in the order of the tables, once each.
     * Empty without a catalogue or without tables.
     */
    java.util.List<String> kinds(Principal who, java.util.List<String> names) {
        if (tables == null || names == null || names.isEmpty()) {
            return java.util.List.of();
        }
        Map<String, String> kindOf = new java.util.HashMap<>();
        for (com.ash.drishtiplatform.framework.server.tables.TablesService.Visible v : tables.visibleTables(entitlements.viewer(who))) {
            if (v.kind() != null) {
                kindOf.put(v.def().name(), v.kind());
            }
        }
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
        for (String n : names) {
            String k = kindOf.get(n);
            if (k != null) {
                out.add(k);
            }
        }
        return java.util.List.copyOf(out);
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
            SutraParser parser = asCaller == null ? DrishtiRachana.parser() : asCaller.apply(who).parser();
            sutra = parser.parse(GenUiCheck.asScreen(text, root), SutraParser.STUDIO, "genui");
        } catch (SutraException e) {                          // no compiler words: the board may name what this viewer may not use
            throw new GenUiException(422, "RGK-172", "the board's Sutra does not compile for you on this server");
        } catch (RuntimeException e) {
            throw new GenUiException(422, "RGK-172", "the board's text could not be read as a Sutra");
        }
        return viewOf(who, board, sutra);
    }

    /**
     * The view of an already compiled Sutra for {@code who} (an application's page, compiled as a page of its application), over an empty
     * document named {@code ref}, restricted as any view is.
     */
    public ViewModel viewOf(Principal who, String ref, Sutra sutra) {
        EntityDocument doc = new EntityDocument(EntityRef.of(KIND, ref), codec.read("{}"), new Provenance("generated board " + ref, 0, Instant.now(), false));
        return entitlements.restrict(who, pipeline.builtPreview(Optional.of(sutra), doc, entitlements.viewer(who), ControlValues.of(Map.of())).view());
    }
}
