/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary FSDirectory.open in jdk.m3.search selects MMapDirectory, which writes, reads and
 *          searches an index through Lucene's MappedByteBuffer index input
 * @modules jdk.m3.search
 * @run main/othervm --add-modules jdk.m3.search SearchMMapDirectoryTest
 */

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;
import org.apache.lucene.analysis.standard.StandardAnalyzer;
import org.apache.lucene.document.Document;
import org.apache.lucene.document.Field;
import org.apache.lucene.document.StringField;
import org.apache.lucene.document.TextField;
import org.apache.lucene.index.DirectoryReader;
import org.apache.lucene.index.IndexWriter;
import org.apache.lucene.index.IndexWriterConfig;
import org.apache.lucene.index.Term;
import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.ScoreDoc;
import org.apache.lucene.search.TermQuery;
import org.apache.lucene.store.Directory;
import org.apache.lucene.store.FSDirectory;
import org.apache.lucene.store.IOContext;
import org.apache.lucene.store.IndexInput;
import org.apache.lucene.store.MMapDirectory;

/**
 * jdk.m3.search carries Lucene's main sources but not its multi-release Java 19+ memory-segment
 * provider, so MMapDirectory must use the MappedByteBuffer index input instead of failing class
 * initialization. FSDirectory.open selects MMapDirectory (64-bit, unmap supported); an index of
 * two segments is written, re-opened and searched, also with 1 KiB chunks (multi-buffer inputs).
 */
public class SearchMMapDirectoryTest {
    private static final int DOCS = 3_000;
    private static final int FIZZ = 1_000;

    public static void main(String[] args) throws IOException {
        Path dir = Files.createTempDirectory(Path.of("."), "mmap");
        try (Directory d = FSDirectory.open(dir)) {
            expect(MMapDirectory.class, d.getClass());
            expect(true, MMapDirectory.UNMAP_SUPPORTED);
            write(d);
            search(d);
            String input = inputClass(d);
            expect(true, input.startsWith("org.apache.lucene.store.ByteBufferIndexInput$"));
            System.out.println("FSDirectory.open -> " + d.getClass().getName() + ", " + input);
        }
        try (Directory small = new MMapDirectory(dir, 1L << 10)) {
            search(small);
        }
    }

    /** Two commits, so the reader opens two segments. */
    private static void write(Directory d) throws IOException {
        try (IndexWriter w = new IndexWriter(d, new IndexWriterConfig(new StandardAnalyzer()))) {
            w.addDocuments(IntStream.range(0, DOCS / 2).mapToObj(SearchMMapDirectoryTest::doc).toList());
            w.commit();
            w.addDocuments(IntStream.range(DOCS / 2, DOCS).mapToObj(SearchMMapDirectoryTest::doc).toList());
        }
    }

    private static Document doc(int i) {
        Document doc = new Document();
        doc.add(new StringField("id", Integer.toString(i), Field.Store.YES));
        doc.add(new TextField("body", (i % 3 == 0 ? "fizz " : "") + "document " + i, Field.Store.NO));
        return doc;
    }

    private static void search(Directory d) throws IOException {
        try (DirectoryReader r = DirectoryReader.open(d)) {
            IndexSearcher s = new IndexSearcher(r);
            expect(2, r.leaves().size());
            expect(DOCS, r.maxDoc());
            expect(FIZZ, s.count(new TermQuery(new Term("body", "fizz"))));
            ScoreDoc[] top = s.search(new TermQuery(new Term("id", "2999")), 1).scoreDocs;
            expect(1, top.length);
            expect("2999", s.storedFields().document(top[0].doc).get("id"));
        }
    }

    private static String inputClass(Directory d) throws IOException {
        List<String> segments = Arrays.stream(d.listAll()).filter(n -> n.startsWith("segments_")).toList();
        expect(1, segments.size());
        try (IndexInput in = d.openInput(segments.get(0), IOContext.READONCE)) {
            return in.getClass().getName();
        }
    }

    private static void expect(Object expected, Object actual) {
        if (!expected.equals(actual)) {
            throw new AssertionError("expected " + expected + ", got " + actual);
        }
    }
}
