/*
 * Copyright (c) 2026, Hitesh Soliwal and contributors. All rights reserved.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 * This code is free software; you can redistribute it and/or modify it
 * under the terms of the GNU General Public License version 2 only, as
 * published by the Free Software Foundation.
 *
 * This code is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License
 * version 2 for more details (a copy is included in the LICENSE file that
 * accompanied this code).
 *
 * You should have received a copy of the GNU General Public License version
 * 2 along with this work; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin St, Fifth Floor, Boston, MA 02110-1301 USA.
 *
 * Please contact Oracle, 500 Oracle Parkway, Redwood Shores, CA 94065 USA
 * or visit www.oracle.com if you need additional information or have any
 * questions.
 */

/*
 * @test
 * @summary The default file directory and vector search of Lucene in jdk.m3.search work, with and
 *          without the incubating vector module; messages name the module that carries Lucene
 * @modules java.logging jdk.m3.search
 * @run main/othervm --add-modules jdk.m3.search LuceneDirectoryTest
 * @run main/othervm --add-modules jdk.m3.search,jdk.incubator.vector LuceneDirectoryTest
 */

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.apache.lucene.analysis.standard.StandardAnalyzer;
import org.apache.lucene.document.Document;
import org.apache.lucene.document.Field;
import org.apache.lucene.document.KnnFloatVectorField;
import org.apache.lucene.document.StringField;
import org.apache.lucene.document.TextField;
import org.apache.lucene.index.DirectoryReader;
import org.apache.lucene.index.IndexWriter;
import org.apache.lucene.index.IndexWriterConfig;
import org.apache.lucene.index.Term;
import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.KnnFloatVectorQuery;
import org.apache.lucene.search.PhraseQuery;
import org.apache.lucene.search.Query;
import org.apache.lucene.search.TermQuery;
import org.apache.lucene.store.Directory;
import org.apache.lucene.store.FSDirectory;
import org.apache.lucene.store.MMapDirectory;
import org.apache.lucene.util.ClasspathResourceLoader;

public class LuceneDirectoryTest {
    public static void main(String[] args) throws Exception {
        List<String> warnings = new ArrayList<>();
        Logger lucene = Logger.getLogger("org.apache.lucene");
        lucene.addHandler(new Handler() {
            @Override public void publish(LogRecord record) { warnings.add(record.getMessage()); }
            @Override public void flush() {}
            @Override public void close() {}
        });
        try (Directory files = FSDirectory.open(Path.of("index"));
             Directory mapped = new MMapDirectory(Path.of("mapped"))) {
            checkSearch(files);
            checkSearch(mapped);
        }
        expect(true, MMapDirectory.UNMAP_SUPPORTED);
        // No advice to add a module that Lucene in this module cannot use
        expect(List.of(), warnings);
        try {
            new ClasspathResourceLoader(LuceneDirectoryTest.class).openResource("missing").close();
            throw new AssertionError("a missing resource was opened");
        } catch (IOException expected) {
            String module = "'" + ClasspathResourceLoader.class.getModule().getName() + "'";
            expect(true, expected.getMessage().contains(module));
        }
    }

    private static void checkSearch(Directory directory) throws IOException {
        IndexWriterConfig config = new IndexWriterConfig(new StandardAnalyzer())
                .setOpenMode(IndexWriterConfig.OpenMode.CREATE);
        try (IndexWriter writer = new IndexWriter(directory, config)) {
            for (int i = 0; i < 100; i++) {
                Document document = new Document();
                document.add(new StringField("id", "" + i, Field.Store.YES));
                document.add(new TextField("text", "quick brown fox " + i, Field.Store.NO));
                document.add(new KnnFloatVectorField("vector", new float[] {i, 1, 2}));
                writer.addDocument(document);
                if (i % 30 == 0) {
                    writer.commit();
                }
            }
            writer.deleteDocuments(new Term("id", "7"));
            writer.forceMerge(1);
        }
        try (DirectoryReader reader = DirectoryReader.open(directory)) {
            expect(99, reader.numDocs());
            IndexSearcher searcher = new IndexSearcher(reader);
            expect(99, searcher.count(new PhraseQuery("text", "brown", "fox")));
            expect("42", nearest(searcher, new TermQuery(new Term("text", "42"))));
            float[] vector = {42, 1, 2};
            expect("42", nearest(searcher, new KnnFloatVectorQuery("vector", vector, 1)));
        }
    }

    private static String nearest(IndexSearcher searcher, Query query) throws IOException {
        int document = searcher.search(query, 1).scoreDocs[0].doc;
        return searcher.storedFields().document(document).get("id");
    }

    private static void expect(Object expected, Object actual) {
        if (!expected.equals(actual)) {
            throw new AssertionError("expected " + expected + ", got " + actual);
        }
    }
}
