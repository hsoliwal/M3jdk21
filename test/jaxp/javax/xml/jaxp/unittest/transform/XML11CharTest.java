/* SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary Verify Xalan's XML 1.1 character classes, names and dynamic element names
 * @modules java.xml/com.sun.org.apache.xml.internal.utils
 * @run main transform.XML11CharTest
 */
package transform;

import com.sun.org.apache.xml.internal.utils.XML11Char;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.function.IntPredicate;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;
import org.w3c.dom.Document;
import org.xml.sax.InputSource;

public class XML11CharTest {
    public static void main(String[] args) throws Exception {
        for (int c = 0; c <= Character.MAX_CODE_POINT; c++) {
            checkCharacter(c);
        }
        for (int c : new int[] {0x110000, 0x110001, Integer.MAX_VALUE}) {
            checkCharacter(c);
        }
        for (int c : new int[] {-1, -65536, Integer.MIN_VALUE}) {
            checkNegative(c);
        }
        String[] pieces = {"", "a", "0", "-", ":", "_", "\u00b7", "\u0301", "\u0085",
                "\ufffe", "\ud800", "\udc00", "\ud800\udc00", "\udb7f\udfff", "\udb80\udc00"};
        for (String first : pieces) {
            for (String second : pieces) {
                for (String third : pieces) {
                    checkName(first + second + third);
                }
            }
        }
        checkTransform();
    }

    // NameStartChar and NameChar in XML 1.1 productions 4 and 4a.
    private static boolean nameStart(int c) {
        return c == ':' || c == '_' || between(c, 'A', 'Z') || between(c, 'a', 'z')
                || between(c, 0xc0, 0xd6) || between(c, 0xd8, 0xf6) || between(c, 0xf8, 0x2ff)
                || between(c, 0x370, 0x37d) || between(c, 0x37f, 0x1fff)
                || between(c, 0x200c, 0x200d) || between(c, 0x2070, 0x218f)
                || between(c, 0x2c00, 0x2fef) || between(c, 0x3001, 0xd7ff)
                || between(c, 0xf900, 0xfdcf) || between(c, 0xfdf0, 0xfffd)
                || between(c, 0x10000, 0xeffff);
    }

    private static boolean nameChar(int c) {
        return nameStart(c) || c == '-' || c == '.' || between(c, '0', '9') || c == 0xb7
                || between(c, 0x300, 0x36f) || between(c, 0x203f, 0x2040);
    }

    private static boolean between(int c, int low, int high) {
        return low <= c && c <= high;
    }

    private static void checkCharacter(int c) {
        boolean valid = between(c, 1, 0xd7ff) || between(c, 0xe000, 0xfffd)
                || between(c, 0x10000, 0x10ffff);
        boolean restricted = between(c, 1, 8) || between(c, 11, 12) || between(c, 14, 31)
                || between(c, 0x7f, 0x84) || between(c, 0x86, 0x9f);
        boolean space = c == 9 || c == 10 || c == 13 || c == 32 || c == 0x85 || c == 0x2028;
        boolean content = valid && !restricted && c != 10 && c != 13 && c != '<' && c != '&' && c != ']';
        if (XML11Char.isXML11Space(c) != space || XML11Char.isXML11Valid(c) != valid
                || XML11Char.isXML11Invalid(c) == valid || XML11Char.isXML11ValidLiteral(c) != (valid && !restricted)
                || XML11Char.isXML11Content(c) != content
                || XML11Char.isXML11InternalEntityContent(c) != (content || restricted)
                || XML11Char.isXML11NameStart(c) != nameStart(c) || XML11Char.isXML11Name(c) != nameChar(c)
                || XML11Char.isXML11NCNameStart(c) != (c != ':' && nameStart(c))
                || XML11Char.isXML11NCName(c) != (c != ':' && nameChar(c))
                || XML11Char.isXML11NameHighSurrogate(c) != between(c, 0xd800, 0xdb7f)) {
            throw new AssertionError("Unexpected XML 1.1 character class at U+" + Integer.toHexString(c));
        }
    }

    private static void checkNegative(int c) {
        IntPredicate[] tableChecks = {XML11Char::isXML11Space, XML11Char::isXML11Valid,
                XML11Char::isXML11Invalid, XML11Char::isXML11ValidLiteral, XML11Char::isXML11Content,
                XML11Char::isXML11InternalEntityContent, XML11Char::isXML11NameStart, XML11Char::isXML11Name,
                XML11Char::isXML11NCNameStart, XML11Char::isXML11NCName};
        for (IntPredicate check : tableChecks) {
            try {
                check.test(c);
                throw new AssertionError("Negative index accepted: " + c);
            } catch (ArrayIndexOutOfBoundsException expected) {
                // Both the historical Xalan and Xerces tables reject negative indices.
            }
        }
        if (XML11Char.isXML11NameHighSurrogate(c)) {
            throw new AssertionError("Negative high surrogate: " + c);
        }
    }

    private static boolean ncName(String s) {
        return !s.isEmpty() && nameStart(s.codePointAt(0)) && s.indexOf(':') < 0
                && s.codePoints().allMatch(XML11CharTest::nameChar);
    }

    private static void checkName(String s) {
        boolean token = !s.isEmpty() && s.codePoints().allMatch(XML11CharTest::nameChar);
        boolean name = token && nameStart(s.codePointAt(0));
        int colon = s.indexOf(':');
        boolean qName = colon < 0 ? ncName(s) : ncName(s.substring(0, colon)) && ncName(s.substring(colon + 1));
        if (XML11Char.isXML11ValidName(s) != name || XML11Char.isXML11ValidNCName(s) != ncName(s)
                || XML11Char.isXML11ValidNmtoken(s) != token || XML11Char.isXML11ValidQName(s) != qName) {
            throw new AssertionError("Unexpected XML 1.1 name classification: " + s);
        }
    }

    private static void checkTransform() throws Exception {
        String source = "<?xml version='1.1'?><root>a\u0085b\u2028c&#x1;</root>";
        String stylesheet = """
                <xsl:stylesheet version="1.0" xmlns:xsl="http://www.w3.org/1999/XSL/Transform">
                  <xsl:output method="xml" version="1.1"/>
                  <xsl:param name="target"/>
                  <xsl:template match="/">
                    <xsl:element name="{$target}" namespace="urn:example"><xsl:value-of select="root"/></xsl:element>
                  </xsl:template>
                </xsl:stylesheet>
                """;
        Transformer transformer = TransformerFactory.newDefaultInstance()
                .newTransformer(new StreamSource(new StringReader(stylesheet)));
        String name = "\u03b1\u0301";
        transformer.setParameter("target", name);
        StringWriter serialized = new StringWriter();
        transformer.transform(new StreamSource(new StringReader(source)), new StreamResult(serialized));
        Document doc = DocumentBuilderFactory.newDefaultNSInstance().newDocumentBuilder()
                .parse(new InputSource(new StringReader(serialized.toString())));
        if (!"1.1".equals(doc.getXmlVersion()) || !name.equals(doc.getDocumentElement().getLocalName())
                || !"urn:example".equals(doc.getDocumentElement().getNamespaceURI())
                || !"a\nb\nc\u0001".equals(doc.getDocumentElement().getTextContent())) {
            throw new AssertionError(serialized.toString());
        }
        transformer.setParameter("target", "a:b:c");
        try {
            transformer.transform(new StreamSource(new StringReader(source)), new StreamResult(new StringWriter()));
            throw new AssertionError("Invalid dynamic QName was accepted");
        } catch (TransformerException expected) {
            // Dynamic element names are checked by Xalan's XML11Char.
        }
    }
}
