/* SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary Check XML 1.1 QName components and surrogate pairs at namespace boundaries
 * @library /javax/xml/jaxp/unittest
 * @modules java.xml/com.sun.org.apache.xml.internal.utils
 *          java.xml/com.sun.org.apache.xerces.internal.util
 * @run main transform.XML11QNameRangeTest
 */
package transform;

import com.sun.org.apache.xml.internal.utils.XML11Char;
import java.io.StringReader;
import java.util.Random;
import javax.xml.transform.Templates;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMResult;
import javax.xml.transform.stream.StreamSource;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

public class XML11QNameRangeTest {
    private static boolean referenceNCName(String name) {
        return com.sun.org.apache.xerces.internal.util.XML11Char.isXML11ValidNCName(name);
    }

    private static void check(String name) {
        int colon = name.indexOf(':');
        boolean expected = colon < 0 ? referenceNCName(name)
                : referenceNCName(name.substring(0, colon)) && referenceNCName(name.substring(colon + 1));
        if (XML11Char.isXML11ValidQName(name) != expected
                || XML11Char.isXML11ValidNCName(name) != referenceNCName(name)) {
            throw new AssertionError("QName or NCName mismatch for " + name.codePoints().boxed().toList());
        }
    }

    public static void main(String[] args) throws Exception {
        for (String name : new String[] {"", ":", "a", "a:", ":a", "::", "a:b:c", "1:a", "a:1"}) {
            check(name);
        }
        for (int c = 0; c <= Character.MAX_VALUE; c++) {
            String s = String.valueOf((char) c);
            check(s + ":x");
            check("p:" + s);
            check("p" + s + ":x" + s);
        }
        for (int high : new int[] {0xd800, 0xd87f, 0xdb7e, 0xdb7f, 0xdb80, 0xdbff}) {
            for (int low : new int[] {0xdc00, 0xdc01, 0xdfff}) {
                String pair = new String(new char[] {(char) high, (char) low});
                check(pair + ":" + pair);
                check("p" + pair + ":x" + pair);
                check("p" + (char) high + ":" + (char) low + "x");
                check("p:" + (char) high);
                check((char) low + ":x");
            }
        }
        char[] alphabet = {'a', '_', '0', '-', ':', '\u0300', '\u00b7', '\ud800', '\udb7f', '\udb80', '\udc00', '\udfff'};
        Random random = new Random(0x11c01aL);
        for (int trial = 0; trial < 8192; trial++) {
            char[] units = new char[random.nextInt(20)];
            for (int i = 0; i < units.length; i++) {
                units[i] = alphabet[random.nextInt(alphabet.length)];
            }
            check(new String(units));
        }
        try {
            XML11Char.isXML11ValidQName(null);
            throw new AssertionError("Null QName accepted");
        } catch (NullPointerException expected) { }
        try {
            XML11Char.isXML11ValidNCName(null);
            throw new AssertionError("Null NCName accepted");
        } catch (NullPointerException expected) { }
        checkDynamicNames();
    }

    private static void checkDynamicNames() throws Exception {
        String stylesheet = """
                <xsl:stylesheet version="1.0" xmlns:xsl="http://www.w3.org/1999/XSL/Transform">
                  <xsl:param name="target"/>
                  <xsl:template match="/"><xsl:element name="{$target}" namespace="urn:qname"/></xsl:template>
                </xsl:stylesheet>
                """;
        Templates compiled = TransformerFactory.newDefaultInstance().newTemplates(
                new StreamSource(new StringReader(stylesheet)));
        for (String name : new String[] {"p:Name", "p:\u03b1\u0300", "bareName"}) {
            DOMResult result = transform(compiled, name);
            Element element = ((Document) result.getNode()).getDocumentElement();
            if (!name.substring(name.indexOf(':') + 1).equals(element.getLocalName())
                    || !"urn:qname".equals(element.getNamespaceURI())) {
                throw new AssertionError("Incorrect dynamic element for " + name);
            }
        }
        for (String name : new String[] {"p:", "p:1name", "p:a:b", "1p:ok"}) {
            try {
                transform(compiled, name);
                throw new AssertionError("Invalid dynamic QName accepted: " + name);
            } catch (TransformerException expected) { }
        }
    }

    private static DOMResult transform(Templates compiled, String name) throws TransformerException {
        Transformer transformer = compiled.newTransformer();
        transformer.setParameter("target", name);
        DOMResult result = new DOMResult();
        transformer.transform(new StreamSource(new StringReader("<r/>")), result);
        return result;
    }
}
