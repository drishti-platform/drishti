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
package com.ash.drishti.server.design;

import com.ash.drishti.api.EntityDocument;
import com.ash.drishti.api.EntityHit;
import com.ash.drishti.api.EntityRef;
import com.ash.drishti.api.PackData;
import com.ash.drishti.common.JsonCodec;
import com.ash.drishti.common.PackSamples;
import com.ash.drishti.engine.source.SourceRouter;
import com.ash.drishti.kernel.api.security.Principal;
import com.ash.drishti.packs.Pack;
import com.ash.drishti.packs.PackRegistry;
import com.ash.drishti.rachana.SutraMatcher;
import com.ash.drishti.rachana.SutraRegistry;
import com.ash.drishti.server.security.Entitlements;
import com.ash.rachana.model.Sutra;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * A sample for a Design that edits a pack's Sutra and has none, so the designer draws at once instead of saying "Nothing to draw yet".
 * First the pack's own samples, from the folder its {@code pack.yaml} names ({@link PackData}; a module's {@code testdata/<pack>/samples}, or
 * the pack of its {@code extends:} lineage when it has none): the first record of the Sutra's kind that its {@code match} holds for. An installed
 * module brings no test data, so then, second, the first record of that kind in the lake that the signed-in person may read (the normal read
 * path: the right to open the kind and their row rule), kept as a reference, so it is read again with their rights and masks.
 * The Sutra's pack is the folder its file is in ({@code <pack>/sutras/...}); a Sutra of the site's own folder has no pack samples.
 * Reads stop at the first match. Stateless and thread-safe.
 */
@Service
public class PackSamplePicker {

    private static final Logger LOG = LoggerFactory.getLogger(PackSamplePicker.class);
    /** The name a picked sample is kept under: the workbench recognises it and says where it came from. */
    public static final String PREFIX = "pack sample ";
    /** How many lake records are looked at, at most, for the first the person may read and the match holds for. */
    static final int LAKE_LOOK = 50;
    private static final Duration FETCH = Duration.ofSeconds(10);

    /** The record picked: its kind, id and JSON text; {@code json} is null for a lake record (kept as a reference to it). */
    public record Picked(String kind, String id, String json) {

        /** Whether this is a lake record kept as a reference, not a pack sample document. */
        public boolean ref() {
            return json == null;
        }

        /** The sample's name in the Design. */
        public String name() {
            return ref() ? kind + " " + id : PREFIX + id;
        }
    }

    private final SutraRegistry sutras;
    private final SutraMatcher matcher;
    private final JsonCodec codec;
    private final PackRegistry packs;
    private final SourceRouter router;
    private final Entitlements entitlements;

    public PackSamplePicker(SutraRegistry sutras, SutraMatcher matcher, JsonCodec codec, PackRegistry packs, SourceRouter router,
            Entitlements entitlements) {
        this.sutras = sutras;
        this.matcher = matcher;
        this.codec = codec;
        this.packs = packs;
        this.router = router;
        this.entitlements = entitlements;
    }

    private Sutra sutraOf(String base) {
        if (base == null || base.lastIndexOf('@') <= 0) {
            return null;
        }
        int at = base.lastIndexOf('@');
        try {
            return sutras.get(base.substring(0, at), Integer.parseInt(base.substring(at + 1))).orElse(null);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** The first pack sample the base Sutra ({@code name@version}) matches; empty when there is none or the base is not a pack's. */
    public Optional<Picked> pick(String base) {
        Sutra s = sutraOf(base);
        Path samples = s == null ? null : sutras.fileOf(base).flatMap(this::samplesOf).orElse(null);
        if (samples == null) {
            return Optional.empty();
        }
        String kind = s.match().kind();
        try {
            return PackSamples.first(samples, kind, doc -> {
                try {
                    return doc.isObject() && matcher.matches(s, codec.read(doc.toString()));
                } catch (RuntimeException e) {
                    return false;                          // an imperfect record is not a sample to show
                }
            }).map(e -> new Picked(kind, e.getKey(), e.getValue()));
        } catch (IOException e) {
            LOG.warn("cannot read the pack samples of {} in {}: {}", base, samples, e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * The pack's own first matching sample, else (an install: no test data) the first record of the Sutra's kind in the lake that this person may
     * read and the Sutra's match holds for, as a reference; empty when there is none.
     */
    public Optional<Picked> pick(String base, Principal who) {
        Optional<Picked> own = pick(base);
        return own.isPresent() ? own : readable(base, who);
    }

    /** The first record of the base Sutra's kind that {@code who} may open and see under their row rule, and the Sutra's match holds for. */
    public Optional<Picked> readable(String base, Principal who) {
        Sutra s = sutraOf(base);
        if (s == null || who == null || s.match() == null || s.match().kind() == null || !entitlements.mayOpen(who, s.match().kind())) {
            return Optional.empty();
        }
        String kind = s.match().kind();
        try {
            for (EntityHit h : router.search(kind, "", LAKE_LOOK, FETCH)) {
                EntityDocument doc;
                try {
                    doc = router.fetch(EntityRef.of(kind, h.ref().id())).get(FETCH.toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS);
                } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) {
                    continue;                              // an unreadable record is not a sample to show
                }
                if (doc == null || doc.data() == null || !entitlements.mayView(who, kind, doc.data())) {
                    continue;
                }
                try {
                    if (matcher.matches(s, doc.data())) {
                        return Optional.of(new Picked(kind, h.ref().id(), null));
                    }
                } catch (RuntimeException e) {
                    // an imperfect record: the next one
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException e) {
            LOG.warn("cannot read {} records for the sample of {}: {}", kind, base, e.getMessage());
        }
        return Optional.empty();
    }

    /**
     * The samples folder of the pack a Sutra file is in ({@code <pack>/sutras/...}), when the pack names one that is there; a pack with none of
     * its own (a source system's pack, which brings screens for another pack's kind) reads the folder of the pack it {@code extends:}.
     */
    Optional<Path> samplesOf(Path sutraFile) {
        for (Path p = sutraFile.toAbsolutePath().normalize().getParent(); p != null && p.getParent() != null; p = p.getParent()) {
            if (p.getFileName() != null && "sutras".equals(p.getFileName().toString())) {
                return samplesFrom(p.getParent(), new HashSet<>());
            }
        }
        return Optional.empty();
    }

    private Optional<Path> samplesFrom(Path packDir, Set<Path> seen) {
        if (!seen.add(packDir.toAbsolutePath().normalize())) {
            return Optional.empty();
        }
        Pack loaded = packs.packs().stream().filter(x -> x.dir() != null && x.dir().toAbsolutePath().normalize().equals(packDir.toAbsolutePath().normalize()))
                .findFirst().orElse(null);
        Optional<Path> own = loaded != null ? loaded.samplesDir() : PackData.read(packDir).samplesDir();
        if (own.isPresent()) {
            return own;
        }
        for (String base : loaded != null ? loaded.parents() : PackData.parents(packDir)) {
            Pack parent = packs.packs().stream().filter(x -> x.name().equals(base)).findFirst().orElse(null);
            Path dir = parent != null ? parent.dir() : packDir.resolveSibling(base);
            if (Files.isDirectory(dir)) {
                Optional<Path> inBase = samplesFrom(dir, seen);
                if (inBase.isPresent()) {
                    return inBase;
                }
            }
        }
        return Optional.empty();
    }
}
