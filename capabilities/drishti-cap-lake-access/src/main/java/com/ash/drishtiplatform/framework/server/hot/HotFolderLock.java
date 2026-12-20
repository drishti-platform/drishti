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

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;

/**
 * One hot folder belongs to one hot memory for as long as it lives: an exclusive lock of the operating system on {@value #FILE} in the folder. A second
 * one, in another process or in this one, is refused in words; two would delete each other's files. The file says who holds it. The lock goes when it is
 * closed, and with its process however that ends; the file stays and is taken again.
 */
final class HotFolderLock implements AutoCloseable {

    static final String FILE = "hot.lock";

    /** Past any text the file holds: where a lock also stops readers (Windows), the owner's line can still be read. */
    private static final long POSITION = Long.MAX_VALUE - 1;

    private final FileChannel channel;

    private HotFolderLock(FileChannel channel) {
        this.channel = channel;
    }

    /** Takes {@code folder} for {@code node}, or refuses naming the folder, its owner and what to set. */
    static HotFolderLock take(Path folder, String node) throws IOException {
        Path file = folder.resolve(FILE);
        FileChannel ch = FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE);
        boolean ours = false;
        try {
            FileLock lock;
            try {
                lock = ch.tryLock(POSITION, 1, false);
            } catch (OverlappingFileLockException e) {
                lock = null;                                        // held in this very process
            } catch (IOException e) {
                throw new HotPathRefused("the hot folder " + folder + " cannot be locked (" + e.getMessage() + "): set drishti.hot.dir to a folder on a local disk");
            }
            if (lock == null) {
                throw new HotPathRefused("the hot folder " + folder + " is in use by " + owner(file) + ": two servers never share one, they would delete each "
                        + "other's files. Set drishti.hot.dir to a folder of its own for this server, or give each node its own name (drishti.net.node-id)");
            }
            ch.truncate(0);
            ch.write(ByteBuffer.wrap(("node " + node + ", process " + ProcessHandle.current().pid() + ", since " + Instant.now() + "\n").getBytes(StandardCharsets.UTF_8)), 0);
            ours = true;
            return new HotFolderLock(ch);
        } finally {
            if (!ours) {
                ch.close();
            }
        }
    }

    private static String owner(Path file) {
        try {
            String s = Files.readString(file).trim();
            return s.isEmpty() ? "another server" : s;
        } catch (IOException e) {
            return "another server";
        }
    }

    /** Gives the folder up (closing the file releases its lock). */
    @Override
    public void close() throws IOException {
        channel.close();
    }
}
