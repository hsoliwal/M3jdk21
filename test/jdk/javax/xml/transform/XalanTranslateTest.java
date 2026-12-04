/*
 * Copyright (c) 2026, the M3JDK contributors.
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Check compiled XSLT and XPath translate, including duplicate mappings and UTF-16 units
 * @modules java.xml/com.sun.org.apache.xalan.internal.xsltc.runtime
 * @run main XalanTranslateTest
 */
import com.sun.org.apache.xalan.internal.xsltc.runtime.BasisLibrary;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.transform.Templates;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;
import javax.xml.xpath.XPathFactory;
import org.xml.sax.InputSource;

public class XalanTranslateTest {
    private static final String SHEET = """
            <xsl:stylesheet version="1.0" xmlns:xsl="http://www.w3.org/1999/XSL/Transform">
              <xsl:output method="text"/>
              <xsl:param name="v"/><xsl:param name="f"/><xsl:param name="t"/>
              <xsl:template match="/"><xsl:value-of select="translate($v,$f,$t)"/></xsl:template>
            </xsl:stylesheet>
            """;

    private static void check(String actual, String expected) {
        if (!expected.equals(actual)) {
            throw new AssertionError("Expected [" + expected + "], got [" + actual + "]");
        }
    }

    public static void main(String[] args) throws Exception {
        String[][] cases = {
            {"", "", "", ""}, {"abc", "", "", "abc"}, {"abc", "a", "xy", "xbc"},
            {"aba", "a", "a", "aba"}, {"q", "p", "x", "q"}, {"abacad", "a", "", "bcd"},
            {"abcabc", "abac", "xyz", "xyxy"}, {"aaa", "aa", "bc", "bbb"},
            {"abc123", "1234", "", "abc"}, {"Aé台Ω", "台ΩA", "Zß", "éZß"},
            {"a@ᤀ", "a@", "हث", "हثᤀ"}, {"abcdefghijklmnop", "xyz", "•ß", "abcdefghijklmnop"}
        };
        var templates = TransformerFactory.newDefaultInstance().newTemplates(
                new StreamSource(new StringReader(SHEET)));
        for (String[] row : cases) {
            String direct = BasisLibrary.translateF(row[0], row[1], row[2]);
            check(direct, row[3]);
            if (!row[0].isEmpty() && row[0] == direct) {
                throw new AssertionError("Nonempty translated value reused the original String object");
            }
            var transformer = templates.newTransformer();
            transformer.setParameter("v", row[0]);
            transformer.setParameter("f", row[1]);
            transformer.setParameter("t", row[2]);
            var writer = new StringWriter();
            transformer.transform(new StreamSource(new StringReader("<e/>")), new StreamResult(writer));
            check(writer.toString(), row[3]);
            var xpath = XPathFactory.newDefaultInstance().newXPath();
            xpath.setXPathVariableResolver(name -> switch (name.getLocalPart()) {
                case "v" -> row[0]; case "f" -> row[1]; case "t" -> row[2];
                default -> throw new AssertionError(name);
            });
            check(xpath.evaluate("translate($v,$f,$t)", new InputSource(new StringReader("<e/>"))), row[3]);
        }
        boolean canonicalEmpty = new StringBuilder().toString() == "";
        for (String value : new String[] {"", new String(""), "aaa"}) {
            String translated = BasisLibrary.translateF(value, "a", "");
            if (!translated.isEmpty() || (translated == "") != canonicalEmpty) {
                throw new AssertionError("Empty-result identity differs from the runtime builder");
            }
        }
        // A long map may use a negative character filter; equal low bits still require an exact match.
        for (int n : new int[] {31, 32, 255, 256, 257}) {
            String from = "a".repeat(n - 2) + "Ωb";
            String to = "A".repeat(n - 2) + "Ω";
            check(BasisLibrary.translateF("abΩš".repeat(8), from, to), "AΩš".repeat(8));
        }
        checkSingletonLengths();
        checkConcurrentTranslations();
        checkVirtualThreadResults();
        checkInterleavedParser(templates);
        // Exercise every UTF-16 unit directly, including units which cannot occur in XML.
        for (int i = Character.MIN_VALUE; i <= Character.MAX_VALUE; i++) {
            String s = String.valueOf((char)i);
            check(BasisLibrary.translateF(s, s+s, "AB"), "A");
            check(BasisLibrary.translateF("q"+s, s, ""), i=='q' ? "" : "q");
            check(BasisLibrary.translateF("q", "q", s), s);
        }
        check(BasisLibrary.translateF("\ud83d\ude00", "\ude00\ud83d", "ab"), "ba");
    }

    private static void checkSingletonLengths() {
        for (int length : new int[] {1, 16, 127, 128, 129, 140, 255, 256, 257,
                                     1024, 2047, 2048, 2049, 4096, 8192, 8193}) {
            String value = "aΩ-".repeat((length + 2) / 3).substring(0, length);
            String retained = BasisLibrary.translateF(value, "Ω", "-");
            check(BasisLibrary.translateF(value, "Ω", ""), value.replace("Ω", ""));
            check(BasisLibrary.translateF("-".repeat(length), "-", ""), "");
            String late = "a".repeat(length - 1) + "-";
            check(BasisLibrary.translateF(late, "-", ""), late.substring(0, length - 1));
            check(BasisLibrary.translateF(value, "-", "Ω"), value.replace('-', 'Ω'));
            check(retained, value.replace('Ω', '-'));
        }
    }

    private static String referenceTranslate(String value, String from, String to) {
        var output = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char unit = value.charAt(i);
            int index = from.indexOf(unit);
            if (index == -1) {
                output.append(unit);
            } else if (index < to.length()) {
                output.append(to.charAt(index));
            }
        }
        return output.toString();
    }

    private static void checkConcurrentTranslations() throws Exception {
        int workers = 4;
        var start = new CountDownLatch(1);
        var tasks = new ArrayList<Future<?>>();
        try (var pool = Executors.newFixedThreadPool(workers)) {
            for (int i = 0; i < workers; i++) {
                final char tag = (char) ('A' + i);
                tasks.add(pool.submit(() -> {
                    start.await();
                    // Include isolated high and low surrogates. Every worker uses distinct input.
                    String unit = tag + "\ud800-\udc00";
                    for (int pass = 0; pass < 8; pass++) {
                        for (int length : new int[] {128, 129, 2048, 2049}) {
                            String value = unit.repeat((length + 3) / 4).substring(0, length);
                            String saved = BasisLibrary.translateF(value, "-", String.valueOf(tag));
                            check(BasisLibrary.translateF(value, "\ud800", ""),
                                    referenceTranslate(value, "\ud800", ""));
                            check(BasisLibrary.translateF(value, "\udc00-", "x"),
                                    referenceTranslate(value, "\udc00-", "x"));
                            // A later translation on the same thread must preserve the saved result.
                            check(saved, referenceTranslate(value, "-", String.valueOf(tag)));
                        }
                    }
                    return null;
                }));
            }
            start.countDown();
            for (var task : tasks) {
                task.get();
            }
        }
    }

    private static void checkVirtualThreadResults() throws Exception {
        try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
            var tasks = new ArrayList<Future<?>>();
            for (int i = 0; i < 32; i++) {
                char tag = (char) ('A' + i);
                tasks.add(threads.submit(() -> {
                    String original = tag + "-Ω-";
                    String saved = BasisLibrary.translateF(original, "-", "_");
                    String larger = original.repeat(128);
                    check(BasisLibrary.translateF(larger, "-", ""), larger.replace("-", ""));
                    check(BasisLibrary.translateF(original, "Ω", "?"), tag + "-?-");
                    check(saved, tag + "_Ω_");
                    return null;
                }));
            }
            for (var task : tasks) {
                task.get();
            }
        }
    }

    private static void checkInterleavedParser(Templates templates) throws Exception {
        String first = "a-Ω".repeat(50);
        String last = "x-中".repeat(1024);
        var reader = XMLInputFactory.newDefaultFactory().createXMLStreamReader(
                new StringReader("<root><v>" + first + "</v><v>" + last + "</v></root>"));
        try {
            reader.nextTag();
            reader.nextTag();
            String parsed = reader.getElementText();
            check(parsed, first);
            // Keep the stream reader open while a compiled transform runs on this thread.
            var transformer = templates.newTransformer();
            transformer.setParameter("v", parsed);
            transformer.setParameter("f", "-");
            transformer.setParameter("t", "");
            var output = new StringWriter();
            transformer.transform(new StreamSource(new StringReader("<e/>")), new StreamResult(output));
            reader.nextTag();
            check(reader.getElementText(), last);
            if (reader.nextTag() != XMLStreamConstants.END_ELEMENT) throw new AssertionError("open root");
            check(output.toString(), first.replace("-", ""));
        } finally {
            reader.close();
        }
    }
}
