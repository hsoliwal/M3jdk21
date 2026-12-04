/* SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary Preserve Xalan's XML 1.0 character classes and QName behavior
 * @modules java.xml/com.sun.org.apache.xml.internal.utils
 * @run main transform.XML10CharTest
 */
package transform;

import com.sun.org.apache.xml.internal.utils.XMLChar;
import java.io.StringReader;
import java.io.StringWriter;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.function.IntPredicate;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;
import org.w3c.dom.Element;
import org.xml.sax.InputSource;
import org.xml.sax.SAXParseException;
import org.xml.sax.helpers.DefaultHandler;

public class XML10CharTest {
    // SHA-256 of the eight character-class bits for every BMP code unit in the original table.
    private static final String BMP_SHA256 =
            "754fed0597aba0409e1dd21d6fae1cb18c494ca186f7fd8a4d4b20caf11f3df6";

    private static int flags(int c) {
        return (XMLChar.isValid(c) ? 1 : 0) | (XMLChar.isSpace(c) ? 2 : 0)
                | (XMLChar.isNameStart(c) ? 4 : 0) | (XMLChar.isName(c) ? 8 : 0)
                | (XMLChar.isPubid(c) ? 16 : 0) | (XMLChar.isContent(c) ? 32 : 0)
                | (XMLChar.isNCNameStart(c) ? 64 : 0) | (XMLChar.isNCName(c) ? 128 : 0);
    }

    private static void require(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
    }

    public static void main(String[] args) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        for (int c = 0; c <= Character.MAX_CODE_POINT; c++) {
            int actual = flags(c);
            if (c <= Character.MAX_VALUE) {
                digest.update((byte) actual);
            } else if (actual != (1 | 32)) {
                throw new AssertionError("Supplementary flags at " + Integer.toHexString(c));
            }
            boolean valid = c == 9 || c == 10 || c == 13 || c >= 32 && c <= 0xd7ff
                    || c >= 0xe000 && c <= 0xfffd || c >= 0x10000;
            boolean space = c == 9 || c == 10 || c == 13 || c == 32;
            if (((actual & 1) != 0) != valid || XMLChar.isInvalid(c) == valid
                    || ((actual & 2) != 0) != space) {
                throw new AssertionError("XML 1.0 character or whitespace at " + Integer.toHexString(c));
            }
        }
        require(BMP_SHA256.equals(HexFormat.of().formatHex(digest.digest())), "BMP class fingerprint");
        for (int c : new int[] {0x110000, Integer.MAX_VALUE}) {
            require(flags(c) == 0 && XMLChar.isInvalid(c), "outside Unicode");
        }
        IntPredicate[] predicates = {XMLChar::isValid, XMLChar::isInvalid, XMLChar::isSpace,
                XMLChar::isContent, XMLChar::isNameStart, XMLChar::isName, XMLChar::isPubid,
                XMLChar::isNCNameStart, XMLChar::isNCName};
        for (IntPredicate predicate : predicates) {
            for (int c : new int[] {-1, Integer.MIN_VALUE}) {
                try {
                    predicate.test(c);
                    throw new AssertionError("Expected negative index failure");
                } catch (ArrayIndexOutOfBoundsException expected) {
                    // Preserve the original negative-input behavior.
                }
            }
        }
        for (String name : new String[] {"a", "_", "a0", "\u00e9", "a\u0301", "p:name"}) {
            require(XMLChar.isValidName(name) && XMLChar.isValidQName(name), "valid name " + name);
        }
        for (String name : new String[] {"", "1a", ":", ":a", "a:", "a:b:c", "\u0301a",
                "\ud800", "\udc00", "a\ud800\udc00", "\udc00\ud800"}) {
            require(!XMLChar.isValidQName(name), "invalid QName " + name);
        }
        require(XMLChar.isValidName(":") && !XMLChar.isValidNCName(":"), "Name / NCName");
        require(XMLChar.isValidNmtoken("1-") && !XMLChar.isValidName("1-"), "Nmtoken");
        checkJaxp();
    }

    private static void checkJaxp() throws Exception {
        String xml = "<?xml version='1.0'?><r xmlns:p='urn:xml10'><p:item>\ud83d\ude00</p:item></r>";
        DocumentBuilder builder = DocumentBuilderFactory.newDefaultNSInstance().newDocumentBuilder();
        builder.setErrorHandler(new DefaultHandler() {
            @Override public void fatalError(SAXParseException error) throws SAXParseException {
                throw error;
            }
        });
        Element root = builder.parse(new InputSource(new StringReader(xml))).getDocumentElement();
        require(root.getElementsByTagNameNS("urn:xml10", "item").getLength() == 1, "namespace-aware parse");
        for (String invalid : new String[] {"<1bad/>", "<r>" + (char) 0 + "</r>"}) {
            try {
                builder.parse(new InputSource(new StringReader(invalid)));
                throw new AssertionError("Invalid XML document accepted");
            } catch (SAXParseException expected) {
                // Invalid XML 1.0 name or character.
            }
        }
        String stylesheet = """
                <xsl:stylesheet version="1.0" xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
                                xmlns:p="urn:xml10">
                  <xsl:template match="/">
                    <result><xsl:value-of select="/r/p:item"/></result>
                  </xsl:template>
                </xsl:stylesheet>
                """;
        var transformer = TransformerFactory.newDefaultInstance()
                .newTransformer(new StreamSource(new StringReader(stylesheet)));
        var output = new StringWriter();
        transformer.transform(new StreamSource(new StringReader(xml)), new StreamResult(output));
        Element result = builder.parse(new InputSource(new StringReader(output.toString()))).getDocumentElement();
        require("result".equals(result.getTagName()) && "\ud83d\ude00".equals(result.getTextContent()),
                "transformed supplementary character");
    }
}
