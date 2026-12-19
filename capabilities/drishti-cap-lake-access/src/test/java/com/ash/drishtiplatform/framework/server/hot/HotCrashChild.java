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

import com.ash.drishtiplatform.api.hot.HotBuilder;
import com.ash.drishtiplatform.api.hot.HotInputs;
import com.ash.drishtiplatform.api.hot.HotMapper;
import com.ash.drishtiplatform.api.hot.HotSpec;
import com.ash.drishtiplatform.api.hot.HotView;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.concurrent.Executors;

/**
 * The child process of {@link HotCrashDrillTest} (i12 H13): a real hot memory over a real hot folder that stops at a chosen point and tells the parent
 * by creating {@code <signal>/ready}; the parent then kills it with {@code kill -9} by its exact PID. Arguments: mode, hot folder, lake folder,
 * signal folder. The stamp of a date is the text of {@code <signal>/stamp} (default 1), so the parent moves the "store" between runs.
 */
public final class HotCrashChild {

    static final LocalDate D0 = LocalDate.of(2026, 12, 16);
    static final String MAGIC = "DRILLHOT";
    static final int PAYLOAD = 256 * 1024;

    /** The test builder: header, the stamp byte repeated, footer with the length; {@code open} refuses a file that is not whole. */
    public static final class DrillBuilder implements HotBuilder {
        /** Where to stop, or null: "build" (halfway through writing the temporary file) or "open" (after the rename, before the swap). */
        final String pauseAt;
        final Path signal;
        final String pauseStamp;

        public DrillBuilder(String pauseAt, Path signal, String pauseStamp) {
            this.pauseAt = pauseAt;
            this.signal = signal;
            this.pauseStamp = pauseStamp;
        }

        @Override
        public String formatId() {
            return "drill-1";
        }

        @Override
        public String inputsDigest(HotInputs in) {
            return "d" + in.dayStamps().get("t");
        }

        @Override
        public void build(HotInputs in, Path out) throws IOException {
            if ("full".equals(in.dayStamps().get("t"))) {
                throw new IOException("No space left on device");
            }
            byte[] all = whole(Byte.parseByte(in.dayStamps().get("t")));
            try (var ch = Files.newOutputStream(out, StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
                ch.write(all, 0, all.length / 2);
                ch.flush();
                if ("build".equals(pauseAt) && in.dayStamps().get("t").equals(pauseStamp)) {
                    stop();
                }
                ch.write(all, all.length / 2, all.length - all.length / 2);
            }
        }

        @Override
        public HotView open(Path file, HotMapper mapper) throws IOException {
            if ("open".equals(pauseAt) && Files.exists(signal.resolve("stamp")) && Files.readString(signal.resolve("stamp")).trim().equals(pauseStamp)) {
                stop();
            }
            ByteBuffer b = mapper.map(file).buffer();
            return new Drill(b);
        }

        private void stop() throws IOException {
            Files.writeString(signal.resolve("ready"), "x");
            try {
                Thread.sleep(Long.MAX_VALUE);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /** The whole file of a stamp. */
    static byte[] whole(byte stamp) {
        byte[] b = new byte[MAGIC.length() * 2 + 4 + PAYLOAD];
        byte[] m = MAGIC.getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(m, 0, b, 0, m.length);
        java.util.Arrays.fill(b, m.length, m.length + PAYLOAD, stamp);
        ByteBuffer.wrap(b).putInt(m.length + PAYLOAD, PAYLOAD);
        System.arraycopy(m, 0, b, m.length + PAYLOAD + 4, m.length);
        return b;
    }

    /** A hot file that is whole: it reads back its stamp, and a torn file is refused in words. */
    public static final class Drill implements HotView {
        final ByteBuffer buf;
        public final int stamp;

        Drill(ByteBuffer b) throws IOException {
            int need = MAGIC.length() * 2 + 4 + PAYLOAD;
            if (b.capacity() != need) {
                throw new IOException("hot file is torn: " + b.capacity() + " bytes, expected " + need);
            }
            byte[] head = new byte[MAGIC.length()];
            b.duplicate().get(head);
            byte[] foot = new byte[MAGIC.length()];
            b.duplicate().position(MAGIC.length() + PAYLOAD + 4).get(foot);
            if (!MAGIC.equals(new String(head, StandardCharsets.US_ASCII)) || !MAGIC.equals(new String(foot, StandardCharsets.US_ASCII))
                    || b.duplicate().order(java.nio.ByteOrder.BIG_ENDIAN).getInt(MAGIC.length() + PAYLOAD) != PAYLOAD) {
                throw new IOException("hot file is torn: header or footer missing");
            }
            this.buf = b;
            this.stamp = b.get(MAGIC.length());
            for (int i = 0; i < PAYLOAD; i += 4096) {
                if (b.get(MAGIC.length() + i) != stamp) {
                    throw new IOException("hot file is torn: payload differs at " + i);
                }
            }
        }

        @Override
        public void close() {
        }
    }

    /** True when {@code f} is a whole drill file. */
    static boolean whole(Path f) {
        try {
            byte[] b = Files.readAllBytes(f);
            new Drill(ByteBuffer.wrap(b));
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    static HotMemoryService service(Path hot, Path lake, Path signal, String pauseAt, String pauseStamp, int resident, int window, java.util.function.Consumer<String> audit)
            throws IOException {
        Map<String, String> cfg = Map.of("drishti.hot.resident-dates", "" + resident, "drishti.hot.window-dates", "" + window, "drishti.hot.resident.mode", "off",
                "drishti.hot.cleanup.grace", "0s");
        HotMemoryService svc = new HotMemoryService(HotConfig.from(cfg::get, hot), new HotPaths(hot, List.of(lake)), HotMappers.files(), (spec, d) -> {
            Path s = signal.resolve("stamp");
            return new HotInputs(spec.target(), d, Map.of("t", Files.exists(s) ? Files.readString(s).trim() : "1"), Map.of());
        }, Executors.newFixedThreadPool(2), Clock.systemUTC(), audit);
        svc.register(new HotSpec("drill", "mod", List.of("t"), new DrillBuilder(pauseAt, signal, pauseStamp), OptionalInt.empty(), OptionalInt.empty(), false));
        return svc;
    }

    /** The service the parent uses after the kill: same folder, same target, no pause. */
    static HotMemoryService recovered(Path hot, Path lake, Path signal, java.util.function.Consumer<String> audit) throws IOException {
        return service(hot, lake, signal, null, "", 1, 2, audit);
    }

    public static void main(String[] args) throws Exception {
        String mode = args[0];
        Path hot = Path.of(args[1]);
        Path lake = Path.of(args[2]);
        Path signal = Path.of(args[3]);
        switch (mode) {
            case "build" -> {                                       // killed halfway through writing the first file of a date
                HotMemoryService svc = service(hot, lake, signal, "build", "1", 1, 2, l -> { });
                svc.lease("drill", D0, "").close();
            }
            case "swap-writing" -> {                                // a date is served; its store changes; killed halfway through writing the replacement
                HotMemoryService svc = service(hot, lake, signal, "build", "2", 1, 2, l -> { });
                svc.lease("drill", D0, "").close();
                Files.writeString(signal.resolve("stamp"), "2");
                svc.warm("drill", D0, "").join();
            }
            case "swap-renamed" -> {                                // the replacement is renamed into place; killed before the entry is swapped
                HotMemoryService svc = service(hot, lake, signal, "open", "2", 1, 2, l -> { });
                svc.lease("drill", D0, "").close();
                Files.writeString(signal.resolve("stamp"), "2");
                svc.warm("drill", D0, "").join();
            }
            case "sweep-start" -> {                                 // stale .part files and legacy names are being deleted at start
                HotMemoryService svc = service(hot, lake, signal, null, "", 1, 2, l -> {
                    if (l.contains("hot clean-up deleted")) {
                        sleepAfterSignal(signal);
                    }
                });
                svc.start();
            }
            case "sweep-roll" -> {                                  // four dates are hot; the window moves to one; killed in the middle of the clean-up
                boolean[] armed = {false};
                HotMemoryService svc = service(hot, lake, signal, null, "", 1, 1, l -> {
                    if (armed[0] && l.contains("hot clean-up deleted")) {
                        sleepAfterSignal(signal);
                    }
                });
                for (int i = 0; i < 4; i++) {
                    svc.lease("drill", D0.minusDays(i), "").close();
                }
                svc.heldDates(spec -> List.of(D0));
                svc.roll("drill").join();
                armed[0] = true;
                svc.sweep();
            }
            default -> throw new IllegalArgumentException(mode);
        }
        Files.writeString(signal.resolve("finished"), "x");         // reached only when no kill came: the drill is then a failure
    }

    private static void sleepAfterSignal(Path signal) {
        try {
            Files.writeString(signal.resolve("ready"), "x");
            Thread.sleep(Long.MAX_VALUE);
        } catch (IOException | InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
