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
package com.ash.drishtiplatform.framework.diskcache;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiPredicate;
import java.util.stream.Stream;
import org.rocksdb.CompactionStyle;
import org.rocksdb.CompressionType;
import org.rocksdb.Options;
import org.rocksdb.ReadOptions;
import org.rocksdb.RocksDB;
import org.rocksdb.RocksDBException;
import org.rocksdb.RocksIterator;
import org.rocksdb.WriteBatch;
import org.rocksdb.WriteOptions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A sorted key-value store on local disk (RocksDB) for data built from other data and rebuilt at will: one folder, written
 * once by one builder, then read by any number of threads, then deleted whole. Nothing is ever dropped while it is open
 * (unlike {@link DiskCache}, which drops its oldest files past a budget), so a reader sees everything written; there is no
 * write-ahead log (after a crash the folder is deleted and built again). Keys are UTF-8 strings, read back in their sort order.
 *
 * <p>Writes are batched ({@link #put}, then {@link #finish}); reads ({@link #get}, {@link #scan}) are for after {@link #finish}.
 * {@link #close} closes it and deletes its folder once no read is running. Folders are named and made here only ({@link #createNew}); a
 * store is opened at most once per process, and making one never empties a folder.
 */
public final class SortedStore implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(SortedStore.class);
    private static final int BATCH = 10_000;

    static {
        RocksLibrary.load();   // once per JVM, one caller at a time (RocksLibrary)
    }

    private final Path dir;
    private final Path key;
    private final Options options;
    private final RocksDB db;
    private final WriteOptions write = new WriteOptions().setDisableWAL(true);
    private WriteBatch batch = new WriteBatch();
    private int batched;
    private final AtomicInteger readers = new AtomicInteger();
    private volatile boolean closing;
    private boolean closed;

    private SortedStore(Path dir, Path key, Options options, RocksDB db) {
        this.dir = dir;
        this.key = key;
        this.options = options;
        this.db = db;
    }

    /**
     * The real paths of the stores open in this process (added when opened, removed when released): a store is never opened twice in one
     * process, and {@link #inUse} answers for these without touching their {@code LOCK} file.
     */
    private static final java.util.Set<Path> OPEN = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** This process's start time in base 36: the middle part of every folder name {@link #createNew} gives. */
    private static final String STARTED = Long.toString(java.lang.management.ManagementFactory.getRuntimeMXBean().getStartTime(), 36);
    /** The last part of every folder name {@link #createNew} gives (package-private: tests force a repeat). */
    static final java.util.concurrent.atomic.AtomicLong SEQUENCE = new java.util.concurrent.atomic.AtomicLong();
    /** Times {@link #inUse} asked the operating system's lock (package-private: tests check that a store open here is never probed). */
    static final AtomicInteger PROBES = new AtomicInteger();
    private static final int NAME_TRIES = 100;

    /**
     * A new, empty store in a folder of its own under {@code root}, named {@code <prefix>-<process start>-<sequence>}. The folder is made
     * atomically: when a folder of that name exists (another process, or a repeat), the next sequence number is taken. No folder is deleted.
     */
    public static SortedStore createNew(Path root, String prefix) throws IOException {
        Files.createDirectories(root);
        for (int i = 0; i < NAME_TRIES; i++) {
            Path dir = root.resolve(prefix + "-" + STARTED + "-" + SEQUENCE.incrementAndGet());
            try {
                Files.createDirectory(dir);
            } catch (java.nio.file.FileAlreadyExistsException taken) {
                continue;
            }
            return openNew(dir);
        }
        throw new IOException("cannot make a new sorted store folder under " + root + ": " + NAME_TRIES + " names in a row are taken");
    }

    /** A new, empty store in {@code dir}, which must not exist or be empty: a folder holding files is refused, never emptied. */
    public static SortedStore create(Path dir) throws IOException {
        Files.createDirectories(dir);
        try (Stream<Path> files = Files.list(dir)) {
            if (files.findAny().isPresent()) {
                throw new IOException("cannot make a sorted store at " + dir + ": the folder holds files");
            }
        }
        return openNew(dir);
    }

    private static SortedStore openNew(Path dir) throws IOException {
        Path key = key(dir);
        if (!OPEN.add(key)) {
            throw new IOException("cannot make a sorted store at " + dir + ": a store is open there in this process");
        }
        Options o = new Options().setCreateIfMissing(true).setCompressionType(CompressionType.LZ4_COMPRESSION)
                .setWriteBufferSize(64L * 1024 * 1024).setCompactionStyle(CompactionStyle.LEVEL).setLevelCompactionDynamicLevelBytes(true);
        try {
            return new SortedStore(dir, key, o, RocksDB.open(o, dir.toString()));
        } catch (RocksDBException | RuntimeException e) {
            o.close();
            OPEN.remove(key);
            throw new IOException("cannot open a sorted store at " + dir + ": " + e.getMessage(), e);
        }
    }

    /** A store written earlier (kept across a restart), or null when {@code dir} holds none that opens or this process has it open already. */
    public static SortedStore open(Path dir) {
        if (!Files.isDirectory(dir)) {
            return null;
        }
        Path key = key(dir);
        if (!OPEN.add(key)) {
            LOG.debug("sorted store {}: not opened, it is open in this process already", dir);
            return null;
        }
        Options o = new Options().setCreateIfMissing(false).setCompressionType(CompressionType.LZ4_COMPRESSION)
                .setCompactionStyle(CompactionStyle.LEVEL).setLevelCompactionDynamicLevelBytes(true);
        try {
            return new SortedStore(dir, key, o, RocksDB.open(o, dir.toString()));
        } catch (RocksDBException | RuntimeException e) {
            o.close();
            OPEN.remove(key);
            return null;
        }
    }

    /**
     * Records that this process opens a RocksDB folder that is not a sorted store (a {@link DiskCache} generation), so {@link #inUse} answers for
     * it without touching its {@code LOCK} file. Call before RocksDB opens it; false when it is open in this process already.
     */
    static boolean claim(Path dir) {
        return OPEN.add(key(dir));
    }

    /** The end of a {@link #claim}: call once RocksDB has closed the folder (before deleting it). */
    static void unclaim(Path dir) {
        OPEN.remove(key(dir));
    }

    /** The name a folder is known by in {@link #OPEN}: its real path when it exists, else its absolute path. */
    private static Path key(Path dir) {
        try {
            return dir.toRealPath();
        } catch (IOException e) {
            return dir.toAbsolutePath().normalize();
        }
    }

    /** Adds one entry (batched: visible to readers after {@link #finish}). */
    public void put(String key, byte[] value) {
        try {
            batch.put(key.getBytes(StandardCharsets.UTF_8), value);
            if (++batched >= BATCH) {
                flushBatch();
            }
        } catch (RocksDBException e) {
            throw new UncheckedIOException(new IOException("sorted store " + dir + ": " + e.getMessage(), e));
        }
    }

    /** Writes what is batched and flushes it to files (there is no write-ahead log): the store is ready to read and outlives a restart. */
    public void finish() {
        try {
            flushBatch();
            try (org.rocksdb.FlushOptions f = new org.rocksdb.FlushOptions().setWaitForFlush(true)) {
                db.flush(f);
            }
        } catch (RocksDBException e) {
            throw new UncheckedIOException(new IOException("sorted store " + dir + ": " + e.getMessage(), e));
        }
    }

    private void flushBatch() throws RocksDBException {
        if (batched > 0) {
            db.write(write, batch);
            batch.close();
            batch = new WriteBatch();
            batched = 0;
        }
    }

    /** The value of {@code key}, or null. */
    public byte[] get(String key) {
        if (!enter()) {
            return null;
        }
        try {
            return db.get(key.getBytes(StandardCharsets.UTF_8));
        } catch (RocksDBException e) {
            throw new UncheckedIOException(new IOException("sorted store " + dir + ": " + e.getMessage(), e));
        } finally {
            leave();
        }
    }

    /**
     * Every entry whose key starts with {@code prefix}, in key order, until {@code visit} answers false. Returns how many
     * entries were visited.
     */
    public int scan(String prefix, BiPredicate<String, byte[]> visit) {
        if (!enter()) {
            return 0;
        }
        int n = 0;
        byte[] p = prefix.getBytes(StandardCharsets.UTF_8);
        try (ReadOptions ro = new ReadOptions().setPrefixSameAsStart(false); RocksIterator it = db.newIterator(ro)) {
            for (it.seek(p); it.isValid(); it.next()) {
                byte[] k = it.key();
                if (!startsWith(k, p)) {
                    break;
                }
                n++;
                if (!visit.test(new String(k, StandardCharsets.UTF_8), it.value())) {
                    break;
                }
            }
            return n;
        } finally {
            leave();
        }
    }

    private static boolean startsWith(byte[] k, byte[] p) {
        if (k.length < p.length) {
            return false;
        }
        for (int i = 0; i < p.length; i++) {
            if (k[i] != p[i]) {
                return false;
            }
        }
        return true;
    }

    /** The bytes its files take on disk. */
    public long sizeOnDisk() {
        try (Stream<Path> files = Files.walk(dir)) {
            return files.filter(Files::isRegularFile).mapToLong(f -> {
                try {
                    return Files.size(f);
                } catch (IOException e) {
                    return 0;
                }
            }).sum();
        } catch (IOException e) {
            return 0;
        }
    }

    public Path dir() {
        return dir;
    }

    private boolean enter() {
        readers.incrementAndGet();
        if (closing) {
            leave();
            return false;
        }
        return true;
    }

    private void leave() {
        if (readers.decrementAndGet() == 0 && closing) {
            release();
        }
    }

    /** Closes the store and keeps its folder (a server stopping: the next start may serve it again). */
    public void closeKeepingFiles() {
        keep = true;
        close();
    }

    private volatile boolean keep;

    /** Closes the store and deletes its folder, now or when the last running read finishes. */
    @Override
    public void close() {
        closing = true;
        if (readers.get() == 0) {
            release();
        }
    }

    private synchronized void release() {
        if (closed || readers.get() > 0) {
            return;
        }
        closed = true;
        batch.close();
        write.close();
        db.close();
        options.close();
        OPEN.remove(key);
        if (keep) {
            return;
        }
        try {
            deleteFolder(dir);
        } catch (IOException e) {
            LOG.warn("sorted store {}: its folder could not be deleted: {}", dir, e.toString());
        }
    }

    /**
     * Whether a store in {@code dir} is open, in this process or another. A store this process has open is known without touching its
     * {@code LOCK} file (RocksDB's lock is an fcntl lock: a probe from the same process would succeed, and closing the probe's file would drop
     * RocksDB's lock). For any other folder the lock is probed ({@link java.nio.channels.FileChannel#tryLock} sees another process's fcntl
     * lock on Linux and macOS). A folder without a {@code LOCK} file, or whose lock is free, is not in use.
     */
    public static boolean inUse(Path dir) {
        // the order matters: the LOCK file is looked at first, then the stores open here. A store being opened in this process is in the
        // open set before RocksDB makes its LOCK file, so a LOCK file seen here that is not in the set afterwards is never one of this
        // process's stores: the probe below (whose close would drop RocksDB's lock) runs only for another process's folder
        Path lock = dir.resolve("LOCK");
        boolean locked = Files.isRegularFile(lock);
        if (OPEN.contains(key(dir))) {
            return true;
        }
        if (!locked) {
            return false;
        }
        PROBES.incrementAndGet();
        try (java.nio.channels.FileChannel ch = java.nio.channels.FileChannel.open(lock, java.nio.file.StandardOpenOption.WRITE)) {
            java.nio.channels.FileLock l = ch.tryLock();
            if (l == null) {
                return true;
            }
            l.release();
            return false;
        } catch (java.nio.channels.OverlappingFileLockException e) {
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /** Deletes a store's folder (all of it); nothing when it does not exist. */
    public static void deleteFolder(Path dir) throws IOException {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> files = Files.walk(dir)) {
            for (Path f : files.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(f);
            }
        }
    }
}
