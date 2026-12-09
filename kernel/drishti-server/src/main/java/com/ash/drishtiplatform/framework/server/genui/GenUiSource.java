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

import com.ash.drishtiplatform.framework.rachana.DrishtiRachana;
import com.ash.drishtiplatform.rachana.lib.Library;
import com.ash.drishtiplatform.rachana.lib.LibraryRef;
import com.ash.drishtiplatform.rachana.lib.LibrarySet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Function;

/**
 * Where the catalogue reads its fragments: every fragment Drishti can compose with, unfiltered, with the pack and module that own it
 * (null for platform vocabulary). A source says nothing about who may see what; {@link GenUiVisibility} does, per request.
 */
public interface GenUiSource {

    /**
     * One fragment as the source holds it.
     *
     * @param library        the first path part of the id: a Rachana library, {@code kit} (the UI kit), {@code site}, or the pack's name
     * @param name           the fragment's name
     * @param major          its major version
     * @param origin         {@code library} (platform and site vocabulary), {@code pack} or {@code module} (a pack a module owns)
     * @param pack           the owning pack, or null
     * @param module         the module that owns that pack, or null
     * @param libraryVersion the library's version, or empty
     * @param ref            how a Sutra names it in a {@code use:} (the kit's plain {@code name@N}, a library's {@code lib/name@N})
     * @param doc            its {@code doc:} block
     * @param text           its whole file text
     */
    record Raw(String library, String name, int major, String origin, String pack, String module, String libraryVersion, String ref,
            Map<String, Object> doc, String text) {
    }

    /** Every fragment now. */
    List<Raw> fragments();

    /** A value that changes whenever {@link #fragments} would answer differently (cheap to compute). */
    String fingerprint();

    /** Drishti's: the UI kit, site and pack fragments of the block library and the Rachana libraries, packs mapped to the modules that own them. */
    static GenUiSource live(Function<String, String> moduleOfPack) {
        return new GenUiSource() {
            @Override
            public List<Raw> fragments() {
                List<Raw> out = new ArrayList<>();
                var lib = DrishtiRachana.blocks();
                for (var b : lib.blocks()) {
                    if (!b.fragment()) {
                        continue;
                    }
                    boolean kit = lib.fromKit(b);
                    int slash = b.name().indexOf('/');
                    if (kit || slash < 0) {
                        out.add(new Raw(kit ? "kit" : "site", b.name(), b.version(), "library", null, null, "", b.ref(), b.doc(), b.text()));
                    } else {
                        String pack = b.name().substring(0, slash);
                        String module = moduleOfPack.apply(pack);
                        out.add(new Raw(pack, b.name().substring(slash + 1), b.version(), module == null ? "pack" : "module", pack, module, "",
                                b.ref(), b.doc(), b.text()));
                    }
                }
                LibrarySet set = DrishtiRachana.libraries();
                TreeSet<String> seen = new TreeSet<>();
                for (LibraryRef r : set.resolver().list()) {
                    if (!seen.add(r.name())) {
                        continue;
                    }
                    Library l;
                    try {
                        l = set.load(r.name(), Integer.parseInt(r.version().substring(0, r.version().indexOf('.'))));
                    } catch (RuntimeException e) {
                        continue;                                    // a library that does not load offers nothing; its use reports it
                    }
                    for (String f : l.fragmentNames()) {
                        for (int major : l.majors(f)) {
                            l.fragment(f, major).ifPresent(b -> out.add(new Raw(l.name(), f, major, "library", null, null, l.version(),
                                    l.name() + "/" + f + "@" + major, b.doc(), b.text())));
                        }
                    }
                }
                return out;
            }

            @Override
            public String fingerprint() {
                int h = System.identityHashCode(DrishtiRachana.libraries());
                for (var b : DrishtiRachana.blocks().blocks()) {
                    h = 31 * h + b.ref().hashCode() * 17 + b.text().hashCode();
                }
                return Integer.toHexString(h);
            }
        };
    }
}
