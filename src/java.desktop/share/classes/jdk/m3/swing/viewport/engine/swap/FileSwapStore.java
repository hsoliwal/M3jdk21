/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 *
 * Dual-licensed by the rights holder's decision of 2026-10-13: you may use this file under the
 * Eclipse Public License 2.0 (https://www.eclipse.org/legal/epl-2.0/) or the Apache License 2.0
 * (https://www.apache.org/licenses/LICENSE-2.0).
 */
package jdk.m3.swing.viewport.engine.swap;

import java.io.*;
import java.lang.ref.Cleaner;
import java.lang.ref.WeakReference;
import java.nio.*;
import java.nio.file.*;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

import jdk.m3.swing.viewport.engine.PackedHeapGrowth;

/**
 * Java {@link SwapStore} for desktop SWT: the fail-closed backend when the Synexia JNI SQLite
 * store is absent (SWT ships no native swap library). Session-scoped: one temporary file, read
 * and written with {@link RandomAccessFile}, which an interrupt does not close; on Unix it has
 * no name while it is open, elsewhere it is deleted at close or, without one, when the store is
 * collected or the JVM ends. The OS page cache is the second-level cache. Record bytes move
 * through {@link SwapPageBinaryOps#copy} (Java ops, or a native candidate under Java parity
 * checking, see {@link SwapPageBinaryOpsSelector}).
 *
 * <p>Ids come from {@link #reserve(int)}: {@code (sequence << 32) | (block << 5) | class}, so a
 * record's location is in its id and no per-record heap index exists. Space is recycled through
 * power-of-two block classes (32-byte blocks) on int stacks (MapDB {@code StoreDirect} free-list
 * pattern); the sequence makes every id unique, so a recycled block never revives a stale id.
 * Each region starts with a 16-byte header: id (8), length (4), class (4). Records are immutable;
 * an exact duplicate write is idempotent and conflicting bytes fail before any mutation.</p>
 */
public final class FileSwapStore implements SwapStore {
	static final int BLOCK_SHIFT = 5, CLASS_BITS = 5, HEADER = 16, MAX_BLOCKS = 1 << (31 - CLASS_BITS);

    private final RandomAccessFile data;
    private final NamedFile named;
	private final SwapPageBinaryOps ops;
	private final int [][] free = new int [27][];
	private final int [] freeCount = new int [27];
	private final Map<String, Head> heads = new HashMap<> ();
	private final ByteBuffer header = ByteBuffer.allocate (HEADER);
    private byte [] scratch = new byte [4096];
	private int nextBlock, sequence;
	private long live, fileBytes, reused;

	public FileSwapStore (Path file, SwapPageBinaryOps ops) throws IOException {
        this (file, Objects.requireNonNull (ops, "ops"),
                file.getFileSystem ().supportedFileAttributeViews ().contains ("posix"));
    }

    /**
     * With {@code posix} the file is for its owner only and has no name while it is open, as on
     * Unix; without, as elsewhere, it keeps its name until close, the collection of the store or
     * the end of the JVM.
     *
     * @throws IOException if the file is there already, or cannot be created or opened
     */
    FileSwapStore (Path file, SwapPageBinaryOps ops, boolean posix) throws IOException {
		this.ops = Objects.requireNonNull (ops, "ops");
        // The records are application data, and the directory is usually shared by all users.
        FileAttribute<?> [] ownerOnly = {};
        if (posix) {
            ownerOnly = new FileAttribute<?> [] {PosixFilePermissions.asFileAttribute (
                    PosixFilePermissions.fromString ("rw-------"))};
        }
        Files.createFile (file, ownerOnly); // refuses an existing file or link
        // The store is shared: an interrupt of one reader must not close it for the others,
        // as it would close a FileChannel.
        RandomAccessFile opened = null;
        NamedFile kept = null;
        try {
            opened = new RandomAccessFile (file.toFile (), "rw");
            if (ownerOnly.length > 0) {
                Files.delete (file); // as DELETE_ON_CLOSE does on Unix
            } else {
                kept = new NamedFile (this, opened, file); // can fail too, with an Error
            }
        } catch (Throwable e) { // an Error too: the file must not stay; rethrown as it was
            try {
                if (opened != null) {
                    opened.close ();
                }
                Files.deleteIfExists (file);
            } catch (IOException again) {
                e.addSuppressed (again);
            }
            throw e;
        }
        data = opened;
        named = kept;
	}

	/** A store in {@code java.io.tmpdir} using the selected page ops; deleted on close. */
	public static FileSwapStore temporary () throws IOException {
		Path dir = Paths.get (System.getProperty ("java.io.tmpdir"));
		return new FileSwapStore (dir.resolve ("swt-swap-" + ProcessHandle.current ().pid () + "-" + System.nanoTime () + ".swap"),
				SwapPageBinaryOpsSelector.select (null));
	}

	private static int classOf (int bytes) {
		int blocks = (bytes + (1 << BLOCK_SHIFT) - 1) >>> BLOCK_SHIFT;
		return 32 - Integer.numberOfLeadingZeros (Math.max (1, blocks) - 1);
	}

	private static long offset (long id) {
		return (long) (((int) id) >>> CLASS_BITS) << BLOCK_SHIFT;
	}

	private static int capacityOf (long id) {
		return (1 << (((int) id) & ((1 << CLASS_BITS) - 1)) << BLOCK_SHIFT) - HEADER;
	}

	/** Allocates space for a record of {@code length} bytes and returns its unique id. */
	public synchronized long reserve (int length) throws IOException {
		if (length < 0 || length > maxRecordBytes ()) throw new IOException ("record length " + length);
		int cls = classOf (length + HEADER);
		int block;
		if (freeCount [cls] > 0) {
			block = free [cls] [--freeCount [cls]];
			reused++;
		} else {
			if (nextBlock > MAX_BLOCKS - (1 << cls)) throw new IOException ("swap file full (2 GiB)");
			block = nextBlock;
			nextBlock += 1 << cls;
		}
		sequence = sequence == Integer.MAX_VALUE ? 1 : sequence + 1;
		return ((long) sequence << 32) | ((long) block << CLASS_BITS) | cls;
	}

	/** Returns a record's space; its id reads as absent afterwards. */
	public synchronized void release (long id) throws IOException {
		SwapStore.requireId (id);
		if (!matches (id)) return;
		int cls = ((int) id) & ((1 << CLASS_BITS) - 1);
		writeHeader (offset (id), 0L, 0, cls);
		int [] stack = free [cls];
		if (stack == null) stack = free [cls] = new int [16];
		if (freeCount [cls] == stack.length) stack = free [cls] = Arrays.copyOf (stack, PackedHeapGrowth.capacity (stack.length, stack.length + 1, 4));
		stack [freeCount [cls]++] = ((int) id) >>> CLASS_BITS;
		live--;
	}

	private boolean matches (long id) throws IOException {
		if (offset (id) >= (long) nextBlock << BLOCK_SHIFT) return false;
		readHeader (offset (id));
		return header.getLong (0) == id;
	}

	private void readHeader (long at) throws IOException {
        data.seek (at);
        for (int n = 0; n < HEADER;) {
            int got = data.read (header.array (), n, HEADER - n);
            if (got < 0) {
                header.putLong (0, 0L);
                return;
            }
            n += got;
        }
	}

	private void writeHeader (long at, long id, int length, int cls) throws IOException {
        header.putLong (0, id).putInt (8, length).putInt (12, cls);
        data.seek (at);
        data.write (header.array (), 0, HEADER);
	}

	@Override
	public synchronized byte [] read (long id) throws IOException {
		SwapStore.requireId (id);
		if (!matches (id)) return null;
		int length = header.getInt (8);
        byte [] in = scratch (length);
        data.seek (offset (id) + HEADER);
        for (int n = 0; n < length;) {
            int got = data.read (in, n, length - n);
            if (got < 0) {
                throw new EOFException ("swap record truncated");
            }
            n += got;
        }
        byte [] out = new byte [length];
        ops.copy (ByteBuffer.wrap (in, 0, length), ByteBuffer.wrap (out));
		return out;
	}

    private byte [] scratch (int length) {
        if (scratch.length < length) {
            scratch = new byte [PackedHeapGrowth.capacity (scratch.length, length, 1)];
        }
        return scratch;
    }

	@Override
	public synchronized void write (Map<Long, byte []> records, Publication publication) throws IOException {
		Objects.requireNonNull (records, "records");
		if (records.size () > maxBatchRecords ()) throw new IOException ("batch too large");
		List<Long> fresh = new ArrayList<> ();
		for (Map.Entry<Long, byte []> e : records.entrySet ()) {
			long id = e.getKey ();
			SwapStore.requireId (id);
			byte [] bytes = Objects.requireNonNull (e.getValue (), "record bytes");
			if (bytes.length > capacityOf (id)) throw new IOException ("record " + id + " exceeds its reservation");
			byte [] existing = read (id);
			if (existing == null) fresh.add (id);
			else if (!Arrays.equals (existing, bytes)) throw new IOException ("conflicting bytes for record " + id);
		}
		if (publication != null) checkPublication (publication);
		for (long id : fresh) {
			byte [] bytes = records.get (id);
            byte [] out = scratch (bytes.length);
            ops.copy (ByteBuffer.wrap (bytes), ByteBuffer.wrap (out, 0, bytes.length));
            long at = offset (id) + HEADER;
            data.seek (at);
            data.write (out, 0, bytes.length);
			writeHeader (offset (id), id, bytes.length, ((int) id) & ((1 << CLASS_BITS) - 1));
			fileBytes = Math.max (fileBytes, at + bytes.length);
			live++;
		}
		if (publication != null) {
			Head current = head (publication.name ());
			heads.put (publication.name (), new Head (current.revision () + 1, publication.recordId ()));
		}
	}

	private void checkPublication (Publication p) throws IOException {
		if (head (p.name ()).revision () != p.expectedRevision ()) throw new IOException ("stale publication " + p.name ());
	}

	@Override
	public synchronized Head head (String name) {
		Head h = heads.get (SwapStore.requireName (name));
		return h == null ? new Head (0, -1) : h;
	}

	@Override
	public synchronized long [] ids (long afterExclusive, int limit) throws IOException {
		long [] all = new long [16];
		int n = 0;
		for (int block = 0; block < nextBlock;) {
			readHeader ((long) block << BLOCK_SHIFT);
			long id = header.getLong (0);
			int cls = header.getInt (12);
			if (id > afterExclusive && ((int) id) >>> CLASS_BITS == block) {
				if (n == all.length) all = Arrays.copyOf (all, n * 2);
				all [n++] = id;
			}
			block += 1 << Math.max (0, Math.min (cls, 26));
		}
		Arrays.sort (all, 0, n);
		return Arrays.copyOf (all, Math.min (n, Math.max (0, limit)));
	}

	@Override
	public synchronized long count () {
		return live;
	}

	/** Highest file offset written (bytes). */
	public synchronized long fileBytes () {
		return fileBytes;
	}

	public synchronized long reusedRegions () {
		return reused;
	}

	public String opsId () {
		return ops.id ();
	}

	@Override
	public int maxRecordBytes () {
		return (1 << 26) - HEADER;
	}

	@Override
	public int maxBatchBytes () {
		return 1 << 28;
	}

	@Override
	public int maxBatchRecords () {
		return 1 << 16;
	}

	@Override
	public synchronized void close () throws IOException {
        if (named == null) {
            data.close ();
        } else {
            named.close ();
        }
	}

    /**
     * The file of a store that keeps its name while it is open. It goes at close or, without
     * one, when the store is collected (a cleaner closes and deletes it) or when the JVM ends
     * (one hook closes each store still in use, which waits for a call in progress, and deletes
     * the file of a store whose cleaner has not run). All three go through {@link #release},
     * which leaves OPEN only after the file is closed and deleted: whoever comes second waits
     * for the first and then does nothing, so the hook waits for a cleaner at work, and a file
     * that is not in OPEN is done with.
     */
    private static final class NamedFile extends WeakReference<FileSwapStore> {
        private static final Set<NamedFile> OPEN = ConcurrentHashMap.newKeySet ();

        static {
            try {
                Thread hook = new Thread (null, NamedFile::deleteAll, "FileSwapStore files", 0,
                        false);
                hook.setContextClassLoader (null);
                Runtime.getRuntime ().addShutdownHook (hook);
            } catch (IllegalStateException | SecurityException e) {
                // The JVM ends already, or may not add a hook: no delete at the end of the JVM.
            }
        }

        // One public-API cleaner, initialized only for stores that keep their file name.
        private static final Cleaner CLEANER = Cleaner.create ();

        private final RandomAccessFile data;
        private final Path name;
        private final Cleaner.Cleanable cleanable;

        NamedFile (FileSwapStore store, RandomAccessFile data, Path name) {
            super (store);
            this.data = data;
            this.name = name;
            // The action refers to this weak reference, not to the store.
            cleanable = CLEANER.register (store, this::collected);
            try {
                OPEN.add (this); // last: a file in OPEN has its cleaner
            } catch (Throwable e) {
                // An add can fail after it put the file in OPEN. The store deletes the file
                // itself, and no hook or cleaner may delete that name again later.
                OPEN.remove (this);
                throw e;
            }
        }

        /**
         * Closes the file, deletes it and then takes it out of OPEN, each step also when the one
         * before fails; does nothing if the file is out of OPEN already. The lock of the store,
         * when a caller holds it, is taken before this one, never after.
         */
        synchronized void release () throws IOException {
            if (!OPEN.contains (this)) {
                return;
            }
            try {
                data.close ();
            } finally {
                try {
                    Files.deleteIfExists (name);
                } finally {
                    OPEN.remove (this);
                }
            }
        }

        /** The close of the store: the file goes, and the cleaner has nothing left to do. */
        void close () throws IOException {
            try {
                release ();
            } finally {
                cleanable.clean ();
            }
        }

        /** The action of the cleaner, when the store was collected without a close. */
        private void collected () {
            try {
                release ();
            } catch (IOException e) {
                // The close or the delete failed, and nothing refers to the file any more.
            }
        }

        private static void deleteAll () {
            for (NamedFile file : List.copyOf (OPEN)) { // a cleaner may take files out meanwhile
                try {
                    FileSwapStore store = file.get ();
                    if (store != null) {
                        store.close ();
                    }
                    file.release (); // a store that is gone, or one still being made
                } catch (IOException | RuntimeException e) {
                    // This file stays; the others are still deleted.
                }
            }
        }
    }
}
