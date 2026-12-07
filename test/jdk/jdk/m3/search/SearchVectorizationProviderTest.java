/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test id=default
 * @summary Without jdk.incubator.vector, VectorUtil in jdk.m3.search uses Lucene's default
 *          vectorization provider, computes exact results and serves a KNN search
 * @modules jdk.m3.search/org.apache.lucene.util:open
 * @run main/othervm --add-modules jdk.m3.search
 *      --add-opens jdk.m3.search/org.apache.lucene.util=ALL-UNNAMED
 *      SearchVectorizationProviderTest default
 */

/*
 * @test id=incubator
 * @summary With --add-modules jdk.incubator.vector, which Lucene's own warning advises, VectorUtil
 *          in jdk.m3.search falls back to the default vectorization provider instead of failing
 *          with LinkageError, because the module does not carry PanamaVectorizationProvider
 * @requires vm.compiler2.enabled & !vm.graal.enabled
 * @modules jdk.incubator.vector jdk.m3.search/org.apache.lucene.util:open
 * @run main/othervm --add-modules jdk.m3.search,jdk.incubator.vector
 *      --add-opens jdk.m3.search/org.apache.lucene.util=ALL-UNNAMED
 *      SearchVectorizationProviderTest incubator
 */

import java.io.IOException;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.stream.IntStream;
import org.apache.lucene.document.Document;
import org.apache.lucene.document.Field.Store;
import org.apache.lucene.document.KnnFloatVectorField;
import org.apache.lucene.document.StringField;
import org.apache.lucene.index.DirectoryReader;
import org.apache.lucene.index.IndexWriter;
import org.apache.lucene.index.IndexWriterConfig;
import org.apache.lucene.index.StoredFields;
import org.apache.lucene.index.VectorSimilarityFunction;
import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.KnnFloatVectorQuery;
import org.apache.lucene.search.ScoreDoc;
import org.apache.lucene.store.ByteBuffersDirectory;
import org.apache.lucene.store.Directory;
import org.apache.lucene.util.VectorUtil;

/**
 * jdk.m3.search carries Lucene's main sources but not its multi-release Java 20+ Panama
 * vectorization provider. VectorizationProvider must then select the default (scalar) provider,
 * with or without the jdk.incubator.vector module, instead of failing VectorUtil's class
 * initialization with LinkageError. The first VectorUtil call runs the lookup; the test checks
 * the selected implementation, the single warning the lookup logs, exact results on integer-valued
 * vectors, and a KNN search over an HNSW graph.
 */
public class SearchVectorizationProviderTest {
    private static final String PROVIDER = "org.apache.lucene.internal.vectorization.VectorizationProvider";
    private static final String DEFAULT_SUPPORT = "org.apache.lucene.internal.vectorization.DefaultVectorUtilSupport";
    private static final List<LogRecord> RECORDS = new CopyOnWriteArrayList<>();
    private static final int DOCS = 200;

    public static void main(String[] args) throws Exception {
        boolean incubator = switch (args[0]) {
            case "default" -> false;
            case "incubator" -> true;
            default -> throw new IllegalArgumentException(args[0]);
        };
        expect(incubator, ModuleLayer.boot().findModule("jdk.incubator.vector").isPresent());
        Logger.getLogger("").addHandler(new ProviderRecords());
        IntStream.of(1, 7, 16, 33, 67, 1024).forEach(SearchVectorizationProviderTest::checkArithmetic);
        expect(DEFAULT_SUPPORT, implClass());
        List<String> warnings = warnings();
        expect(1, warnings.size());
        expect(incubator, warnings.get(0).contains("PanamaVectorizationProvider"));
        knnSearch();
        System.out.println(args[0] + ": " + implClass() + "; warning: " + warnings.get(0));
    }

    /** Every fallback of VectorizationProvider.lookup logs exactly one warning. */
    private static List<String> warnings() {
        return RECORDS.stream().filter(r -> r.getLevel() == Level.WARNING).map(LogRecord::getMessage).toList();
    }

    /** Integer-valued vectors keep every sum exact, so the results do not depend on the provider. */
    private static void checkArithmetic(int dim) {
        float[] a = floats(dim, i -> i % 7 - 3);
        float[] b = floats(dim, i -> (i * 5) % 11 - 5);
        expect((float) dot(a, b), VectorUtil.dotProduct(a, b));
        expect((float) (dot(a, a) - 2 * dot(a, b) + dot(b, b)), VectorUtil.squareDistance(a, b));
        expect((float) (dot(a, b) / Math.sqrt(dot(a, a) * dot(b, b))), VectorUtil.cosine(a, b));
        byte[] x = bytes(dim, i -> (i * 37) % 255 - 127);
        byte[] y = bytes(dim, i -> (i * 91) % 253 - 126);
        float[] fx = floats(dim, i -> x[i]);
        float[] fy = floats(dim, i -> y[i]);
        expect((int) dot(fx, fy), VectorUtil.dotProduct(x, y));
        expect((int) (dot(fx, fx) - 2 * dot(fx, fy) + dot(fy, fy)), VectorUtil.squareDistance(x, y));
        expect((float) (dot(fx, fy) / Math.sqrt(dot(fx, fx) * dot(fy, fy))), VectorUtil.cosine(x, y));
    }

    /** Points (i, 1) on a line: the three nearest to (42, 1) are 42, then 41 and 43 (equal score, doc order). */
    private static void knnSearch() throws IOException {
        try (Directory d = new ByteBuffersDirectory()) {
            try (IndexWriter w = new IndexWriter(d, new IndexWriterConfig())) {
                w.addDocuments(IntStream.range(0, DOCS).mapToObj(SearchVectorizationProviderTest::vectorDoc).toList());
            }
            try (DirectoryReader r = DirectoryReader.open(d)) {
                ScoreDoc[] top = new IndexSearcher(r).search(new KnnFloatVectorQuery("v", new float[] {42, 1}, 3), 3).scoreDocs;
                StoredFields stored = r.storedFields();
                expect(List.of("42", "41", "43"), Arrays.stream(top).map(sd -> id(stored, sd)).toList());
                expect(1f, top[0].score);
            }
        }
    }

    private static Document vectorDoc(int i) {
        Document doc = new Document();
        doc.add(new StringField("id", Integer.toString(i), Store.YES));
        doc.add(new KnnFloatVectorField("v", new float[] {i, 1}, VectorSimilarityFunction.EUCLIDEAN));
        return doc;
    }

    private static String id(StoredFields stored, ScoreDoc sd) {
        try {
            return stored.document(sd.doc).get("id");
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    /** VectorUtil.IMPL is the VectorUtilSupport the provider returned (package opened by the run line). */
    private static String implClass() throws ReflectiveOperationException {
        Field impl = VectorUtil.class.getDeclaredField("IMPL");
        impl.setAccessible(true);
        return impl.get(null).getClass().getName();
    }

    private static double dot(float[] a, float[] b) {
        return IntStream.range(0, a.length).mapToDouble(i -> (double) a[i] * b[i]).sum();
    }

    private static float[] floats(int dim, java.util.function.IntToDoubleFunction f) {
        float[] v = new float[dim];
        IntStream.range(0, dim).forEach(i -> v[i] = (float) f.applyAsDouble(i));
        return v;
    }

    private static byte[] bytes(int dim, java.util.function.IntUnaryOperator f) {
        byte[] v = new byte[dim];
        IntStream.range(0, dim).forEach(i -> v[i] = (byte) f.applyAsInt(i));
        return v;
    }

    /** Collects the records of VectorizationProvider's logger, a system or an application logger. */
    private static final class ProviderRecords extends Handler {
        @Override public void publish(LogRecord record) {
            if (PROVIDER.equals(record.getLoggerName())) {
                RECORDS.add(record);
            }
        }
        @Override public void flush() {}
        @Override public void close() {}
    }

    private static void expect(Object expected, Object actual) {
        if (!expected.equals(actual)) {
            throw new AssertionError("expected " + expected + ", got " + actual);
        }
    }
}
