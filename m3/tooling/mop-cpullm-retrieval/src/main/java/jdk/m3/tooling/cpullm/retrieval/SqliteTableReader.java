// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.retrieval;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Read-only scanner of one rowid table in an SQLite 3 database file (documented file format: header, table
 * b-tree pages 0x05/0x0D, record format, overflow chains). Rows come back in rowid order with SQLite storage
 * classes mapped to the Python {@code sqlite3} values: INTEGER to {@link Long}, REAL to {@link Double}, TEXT
 * (UTF-8 databases only) to {@link String}, BLOB to {@code byte[]}, NULL to {@code null}.
 *
 * <p>A database whose {@code -wal} file still holds frames is rejected (the owner's writer closes its connection,
 * which checkpoints and removes the WAL).
 */
public final class SqliteTableReader {
    private final byte[] db;
    private final int pageSize;
    private final int usable;

    /**
     * @param file database file
     * @throws IOException on I/O failure or an unsupported file
     */
    public SqliteTableReader(Path file) throws IOException {
        db = Files.readAllBytes(file);
        if (db.length < 100 || !new String(db, 0, 15, StandardCharsets.US_ASCII).equals("SQLite format 3")) {
            throw new IOException("not an SQLite 3 database: " + file);
        }
        Path wal = Path.of(file + "-wal");
        if (Files.exists(wal) && Files.size(wal) > 32) {
            throw new IOException("WAL file with frames present (not checkpointed): " + wal);
        }
        int ps = u16(16);
        pageSize = ps == 1 ? 65536 : ps;
        usable = pageSize - (db[20] & 0xff);
        if (u32(56) != 1) {
            throw new IOException("only UTF-8 databases are supported");
        }
    }

    private int u16(int off) {
        return ((db[off] & 0xff) << 8) | (db[off + 1] & 0xff);
    }

    private int u32(int off) {
        return ((db[off] & 0xff) << 24) | ((db[off + 1] & 0xff) << 16) | ((db[off + 2] & 0xff) << 8) | (db[off + 3] & 0xff);
    }

    private int pageOffset(int page) {
        return (page - 1) * pageSize;
    }

    /** varint at {@code off}: returns {value, length}. */
    private long[] varint(int off) {
        long v = 0;
        for (int i = 0; i < 8; i++) {
            int b = db[off + i] & 0xff;
            v = (v << 7) | (b & 0x7f);
            if ((b & 0x80) == 0) {
                return new long[] {v, i + 1};
            }
        }
        v = (v << 8) | (db[off + 8] & 0xff);
        return new long[] {v, 9};
    }

    /**
     * @param table table name (as in {@code sqlite_schema.name})
     * @return rows in rowid order, each the list of column values
     * @throws IOException when the table is missing
     */
    public List<List<Object>> rows(String table) throws IOException {
        for (List<Object> r : scan(1)) {
            if ("table".equals(r.get(0)) && table.equals(r.get(1))) {
                return scan(((Long) r.get(3)).intValue());
            }
        }
        throw new IOException("no such table: " + table);
    }

    private List<List<Object>> scan(int root) {
        List<List<Object>> out = new ArrayList<>();
        walk(root, out);
        return out;
    }

    private void walk(int page, List<List<Object>> out) {
        int base = pageOffset(page);
        int hdr = page == 1 ? base + 100 : base;
        int type = db[hdr] & 0xff;
        int cells = u16(hdr + 3);
        if (type == 0x05) {
            for (int i = 0; i < cells; i++) {
                int cell = base + u16(hdr + 12 + 2 * i);
                walk(u32(cell), out);
            }
            walk(u32(hdr + 8), out);
        } else if (type == 0x0D) {
            for (int i = 0; i < cells; i++) {
                out.add(record(base + u16(hdr + 8 + 2 * i)));
            }
        } else {
            throw new IllegalStateException("not a table b-tree page: " + page + " type " + type);
        }
    }

    private List<Object> record(int cell) {
        long[] p = varint(cell);
        long payload = p[0];
        long[] rid = varint(cell + (int) p[1]);
        int start = cell + (int) p[1] + (int) rid[1];
        byte[] data = payload(start, (int) payload);
        List<Object> cols = new ArrayList<>();
        int off = 0;
        long[] hs = varintIn(data, 0);
        int headerEnd = (int) hs[0];
        int h = (int) hs[1];
        int body = headerEnd;
        while (h < headerEnd) {
            long[] st = varintIn(data, h);
            h += (int) st[1];
            long t = st[0];
            int len;
            Object v;
            if (t == 0) {
                v = null;
                len = 0;
            } else if (t >= 1 && t <= 6) {
                len = t == 5 ? 6 : t == 6 ? 8 : (int) t == 4 ? 4 : (int) t;
                if (t == 4) {
                    len = 4;
                }
                long x = data[body] < 0 ? -1L : 0L;
                for (int i = 0; i < len; i++) {
                    x = (x << 8) | (data[body + i] & 0xff);
                }
                v = x;
            } else if (t == 7) {
                len = 8;
                long x = 0;
                for (int i = 0; i < 8; i++) {
                    x = (x << 8) | (data[body + i] & 0xff);
                }
                v = Double.longBitsToDouble(x);
            } else if (t == 8 || t == 9) {
                len = 0;
                v = t == 8 ? 0L : 1L;
            } else if (t >= 12 && t % 2 == 0) {
                len = (int) ((t - 12) / 2);
                byte[] b = new byte[len];
                System.arraycopy(data, body, b, 0, len);
                v = b;
            } else if (t >= 13) {
                len = (int) ((t - 13) / 2);
                v = new String(data, body, len, StandardCharsets.UTF_8);
            } else {
                throw new IllegalStateException("reserved serial type " + t);
            }
            cols.add(v);
            body += len;
            off++;
        }
        return cols;
    }

    private static long[] varintIn(byte[] d, int off) {
        long v = 0;
        for (int i = 0; i < 8; i++) {
            int b = d[off + i] & 0xff;
            v = (v << 7) | (b & 0x7f);
            if ((b & 0x80) == 0) {
                return new long[] {v, i + 1};
            }
        }
        v = (v << 8) | (d[off + 8] & 0xff);
        return new long[] {v, 9};
    }

    /** Payload bytes of a table leaf cell, following the overflow chain (file format 1.6). */
    private byte[] payload(int start, int size) {
        int x = usable - 35;
        byte[] out = new byte[size];
        if (size <= x) {
            System.arraycopy(db, start, out, 0, size);
            return out;
        }
        int m = ((usable - 12) * 32 / 255) - 23;
        int k = m + ((size - m) % (usable - 4));
        int local = k <= x ? k : m;
        System.arraycopy(db, start, out, 0, local);
        int copied = local;
        int next = u32(start + local);
        while (copied < size && next != 0) {
            int po = pageOffset(next);
            int n = Math.min(usable - 4, size - copied);
            System.arraycopy(db, po + 4, out, copied, n);
            copied += n;
            next = u32(po);
        }
        return out;
    }
}
