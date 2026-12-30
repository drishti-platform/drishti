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
package com.ash.drishtiplatform.framework.graph;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.EntityRef;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

/** A graph field scoped to some kinds ({@code from}, a pack's {@code scope: pack}) links from their documents only. */
@Tag("kernel")
class ReferenceCatalogScopeTest {

    /** What the pack loader writes for world-economy's {@code JURISDICTION: { kind: jurisdiction, scope: pack }}, bound as the server binds it. */
    static ReferenceCatalog catalog() {
        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().addFirst(new MapPropertySource("packs", Map.of(
                "drishti.graph.fields.JURISDICTION.scoped.world-economy.kind", "jurisdiction",
                "drishti.graph.fields.JURISDICTION.scoped.world-economy.label", "Country",
                "drishti.graph.fields.JURISDICTION.scoped.world-economy.from[0]", "party",
                "drishti.graph.fields.JURISDICTION.scoped.world-economy.from[1]", "election",
                "drishti.graph.fields.LEI_GROUP.kind", "lei-group")));
        return new ReferenceCatalog(GraphProperties.of(env));
    }

    @Test
    void aScopedFieldLinksFromItsOwnKindsOnly() {
        ReferenceCatalog c = catalog();
        DataNode doc = DataNode.of(Map.of("JURISDICTION", "JUR-ARG", "LEI_GROUP", "HWUPKR0MPOU8FGXBT394"));
        assertThat(c.discover(doc, EntityRef.of("party", "PRTY-1"))).extracting(l -> l.target().kind())
                .containsExactlyInAnyOrder("jurisdiction", "lei-group");
        assertThat(c.discover(doc, EntityRef.of("lei-entity", "HWUPKR0MPOU8FGXBT394"))).extracting(l -> l.target().kind())
                .containsExactly("lei-group");                                       // gleif's US-CA is data, not a jurisdiction link
        assertThat(c.kindOfField("JURISDICTION", "election")).contains("jurisdiction");
        assertThat(c.kindOfField("JURISDICTION", "lei-entity")).isEmpty();
        assertThat(c.kindOfField("JURISDICTION")).contains("jurisdiction");          // no kind known: the field's kind
        assertThat(c.kindOfField("LEI_GROUP", "anything")).contains("lei-group");     // unscoped: every kind
    }

    /** Two packs' own definitions of one field name (a pack name may hold underscores) beside a definition for every kind. */
    @Test
    void theOwnPacksDefinitionWinsThenTheOneForEveryKind() {
        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().addFirst(new MapPropertySource("packs", Map.of(
                "drishti.graph.fields.COUNTERPARTY_ID.scoped.sa_cva_py.kind", "cva-exposures",
                "drishti.graph.fields.COUNTERPARTY_ID.scoped.sa_cva_py.from[0]", "bacva-capital",
                "drishti.graph.fields.COUNTERPARTY_ID.scoped.large_exposures_py.kind", "le-counterparties",
                "drishti.graph.fields.COUNTERPARTY_ID.scoped.large_exposures_py.from[0]", "le-exposures",
                "drishti.graph.fields.COUNTERPARTY_ID.kind", "party")));
        ReferenceCatalog c = new ReferenceCatalog(GraphProperties.of(env));
        assertThat(c.kindOfField("COUNTERPARTY_ID", "bacva-capital")).contains("cva-exposures");
        assertThat(c.kindOfField("COUNTERPARTY_ID", "le-exposures")).contains("le-counterparties");
        assertThat(c.kindOfField("COUNTERPARTY_ID", "trade")).contains("party");
        assertThat(c.kindOfField("COUNTERPARTY_ID")).contains("party");
        assertThat(c.kinds()).containsExactly("cva-exposures", "le-counterparties", "party");
        assertThat(c.fieldsNaming("le-counterparties")).containsExactly("COUNTERPARTY_ID");
        assertThat(c.discover(DataNode.of(Map.of("COUNTERPARTY_ID", "CP-001")), EntityRef.of("le-exposures", "LEE-1")))
                .extracting(l -> l.target().kind()).containsExactly("le-counterparties");
    }
}
