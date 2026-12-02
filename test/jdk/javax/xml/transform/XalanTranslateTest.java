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
        // Exercise every UTF-16 unit directly, including units which cannot occur in XML.
        for (int i = Character.MIN_VALUE; i <= Character.MAX_VALUE; i++) {
            String s = String.valueOf((char)i);
            check(BasisLibrary.translateF(s, s+s, "AB"), "A");
            check(BasisLibrary.translateF("q"+s, s, ""), i=='q' ? "" : "q");
            check(BasisLibrary.translateF("q", "q", s), s);
        }
        check(BasisLibrary.translateF("\ud83d\ude00", "\ude00\ud83d", "ab"), "ba");
    }
}
